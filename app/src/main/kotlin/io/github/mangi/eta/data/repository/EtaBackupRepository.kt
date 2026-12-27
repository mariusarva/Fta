package io.github.mangi.eta.data.repository

import android.content.Context
import androidx.room.withTransaction
import io.github.mangi.eta.data.db.ConversationCategoryEntity
import io.github.mangi.eta.data.db.ConversationContextCheckpointEntity
import io.github.mangi.eta.data.db.ConversationEntity
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.ConversationStateEntity
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.McpServerEntity
import io.github.mangi.eta.data.db.ProjectEntity
import io.github.mangi.eta.data.db.ProviderEntity
import io.github.mangi.eta.data.db.ProviderModelEntity
import io.github.mangi.eta.data.db.ProviderWithModelsSeed
import io.github.mangi.eta.data.db.ScheduledTaskEntity
import io.github.mangi.eta.data.db.ScheduledTaskRunEntity
import io.github.mangi.eta.data.db.SkillRegistryEntity
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AssistantOverlaySettings
import io.github.mangi.eta.data.model.ConversationTitleSettings
import io.github.mangi.eta.data.model.ImageGenSettings
import io.github.mangi.eta.data.model.ProviderAuthModes
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.model.SubagentSettings
import io.github.mangi.eta.data.model.WebToolsSettings
import io.github.mangi.eta.agent.scheduler.ScheduledTaskAlarmScheduler
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.core.safeStackTrace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import java.io.InputStream
import java.io.OutputStream

/** Fta 用户数据备份；旧备份没有角色字段时保留设备上的角色库。 */
@Serializable
internal data class EtaBackupDocument(
    val format: String = FORMAT,
    val schemaVersion: Int = SCHEMA_VERSION,
    val exportedAt: Long,
    val providers: List<EtaBackupProvider> = emptyList(),
    val catalogRevision: Int = 0,
    val selectedProviderId: String? = null,
    val selectedModelId: String? = null,
    val conversations: List<ConversationEntity> = emptyList(),
    /** 会话分类；旧版备份没有这个字段，恢复后分类列表为空，会话回落默认分类。 */
    val conversationCategories: List<ConversationCategoryEntity> = emptyList(),
    /** 项目（含指令与工作目录）；旧版备份没有该字段，恢复后项目列表为空，会话回落时间分组。 */
    val projects: List<ProjectEntity> = emptyList(),
    val messages: List<ConversationMessageEntity> = emptyList(),
    val contextCheckpoints: List<ConversationContextCheckpointEntity> = emptyList(),
    val conversationState: ConversationStateEntity? = null,
    val memoryMd: String = "",
    val roleplay: CharacterBackupData? = null,
    /** 定时任务（含运行记录）。 */
    val scheduledTasks: List<ScheduledTaskEntity> = emptyList(),
    val scheduledTaskRuns: List<ScheduledTaskRunEntity> = emptyList(),
    /** 技能启用状态（技能文件本身在 files/skills，全量包才带）。 */
    val skills: List<SkillRegistryEntity> = emptyList(),
    /** MCP 服务器配置；凭据不进备份，恢复后需重新授权。 */
    val mcpServers: List<McpServerEntity> = emptyList(),
    /** 语音、朗读、助手浮窗等设置。 */
    val speechSettings: SpeechSettings? = null,
    val assistantOverlaySettings: AssistantOverlaySettings? = null,
    /** 会话自动标题（含所用模型与推理强度）。 */
    val conversationTitleSettings: ConversationTitleSettings? = null,
    /** 联网工具设置（不含凭据）。 */
    val webToolsSettings: WebToolsSettings? = null,
    /** 生图设置（不含加密凭据）。 */
    val imageGenSettings: ImageGenSettings? = null,
    /** Subagent 模型与推理强度。 */
    val subagentSettings: SubagentSettings? = null,
    /** 外观与交互设置（主题、界面风格、聊天背景等）。 */
    val appearanceSettings: AppearanceSettings? = null,
) {
    companion object {
        const val FORMAT = "eta-backup"
        // 旧版会把未知原生 Provider 当作 OpenAI-compatible，必须通过备份版本阻止错误恢复。
        // v5：新增定时任务、技能、MCP、语音设置；旧版文件缺这些字段，按空处理即可。
        // v6：新增项目表；旧版文件缺 projects 字段，按空处理，会话的 projectId 回落未分组。
        // v7：备份围绕「项目」重组——导出不再写已废弃的会话分类，恢复忽略旧分类字段；
        //     新增联网工具/生图/Subagent/外观设置；会话恢复时清空 categoryId。
        const val SCHEMA_VERSION = 7
    }
}

@Serializable
internal data class EtaBackupProvider(
    val provider: ProviderEntity,
    val models: List<ProviderModelEntity> = emptyList(),
)

internal data class EtaBackupSummary(
    val providerCount: Int,
    val modelCount: Int,
    val conversationCount: Int,
    val messageCount: Int,
    val memoryBytes: Int,
    val characterCount: Int = 0,
    val projectCount: Int = 0,
    /** 全量包恢复后，私有文件已落暂存区，需要重启应用才生效。 */
    val pendingRestart: Boolean = false,
    /** 备份里存在、但当前版本不认识、恢复时被忽略的顶层字段。 */
    val droppedFields: List<String> = emptyList(),
    /** 恢复过程中自动跳过或修复的项目，直接展示给用户。 */
    val warnings: List<String> = emptyList(),
    /** 导出时因超长被占位替换的文本字段数。 */
    val skippedTextCount: Int = 0,
    /** 导出时因过大被剥离的图片数。 */
    val strippedImageCount: Int = 0,
)

internal class EtaBackupException(message: String, cause: Throwable? = null) :
    IllegalArgumentException(message, cause)

internal object EtaBackupRepository {
    private const val EXPORT_PAGE_SIZE = 64

    /** 每个定时任务最多带多少条运行记录进备份，避免备份被历史记录撑大。 */
    private const val SCHEDULED_RUN_LIMIT = 50

    /**
     * 备份时单条文本字段的上限（字符）。
     *
     * 分块文本还原要把整串拼进内存：CharArray 一份 + String 一份 = 体积两倍。
     * 本机 journal 单条有 26,385,680 字符（约 26MB），两份就是 100MB+，
     * 在 growth limit 只有 256MB 的设备上会直接
     * `Failed to allocate a 106396248 byte allocation with 82281480 free bytes`
     * ——这就是自动备份失败的现场。超限字段备份时跳过并记日志。
     */
    private const val BACKUP_TEXT_MAX_CHARS = 2_000_000

    /** journal 是运行时 transcript 缓存，备份时上限更低；对话内容本身在 messages 里。 */
    private const val BACKUP_JOURNAL_MAX_CHARS = 2_000_000

    /**
     * 单条内嵌图片的上限（字符）。超过就整条剥离，只保留 imageCount。
     *
     * base64 一张 150 KB 的图约 200,000 字符；本机 336 条图片消息共 62 M 字符，
     * 是备份体积的主要来源之一，阈值放在 200,000 能保住绝大多数缩略图。
     */
    private const val BACKUP_IMAGES_MAX_CHARS = 200_000

    /** 所有图片合计的字符预算；超出后剩余图片一律剥离，保证包体不会随图片无限膨胀。 */
    private const val BACKUP_IMAGES_TOTAL_CHARS = 24_000_000

    /** 超长文本被跳过时写入的占位，恢复后能看出是备份阶段截断的。 */
    private const val SKIPPED_TEXT_PLACEHOLDER = "[该字段在备份时超过长度上限，未包含正文]"

    /** 恢复时批量插入的消息条数；4 万条量级上单条 insert 的开销很明显。 */
    private const val RESTORE_MESSAGE_BATCH = 500

    suspend fun export(context: Context, output: OutputStream): EtaBackupSummary = withContext(Dispatchers.IO) {
        var phase = "prepare_export"
        try {
            val appContext = context.applicationContext
            CharacterRepository.initialize(appContext)
            val database = EtaDatabase.get(appContext)
            val settings = SettingsDataStore.settings()
            val catalogRevision = SettingsDataStore.officialModelCatalogRevision()
            val summary = EtaBackupJsonStreams.export(appContext, output, onPhase = { phase = it }) { writer ->
                database.withTransaction {
                    val dao = database.conversationDao()
                    val providers = database.providerDao().providers().map {
                        EtaBackupProvider(it.provider.withoutOAuthSecrets(), it.models)
                    }
                    val memory = AgentMemoryRepository.snapshot().content
                    writer.value("format", String.serializer(), EtaBackupDocument.FORMAT)
                    writer.value("schemaVersion", Int.serializer(), EtaBackupDocument.SCHEMA_VERSION)
                    writer.value("exportedAt", Long.serializer(), System.currentTimeMillis())
                    writer.value("providers", ListSerializer(EtaBackupProvider.serializer()), providers)
                    writer.value("catalogRevision", Int.serializer(), catalogRevision)
                    writer.value("selectedProviderId", String.serializer().nullable, settings.selectedProviderId)
                    writer.value("selectedModelId", String.serializer().nullable, settings.selectedModelId)
                    writer.value("conversationState", ConversationStateEntity.serializer().nullable, dao.state())
                    writer.value("memoryMd", String.serializer(), memory)
                    // 会话分类分组已改为项目：分类不再进导出，旧字段只在解码旧备份时保留。
                    // 项目必须排在会话前面：会话的 projectId 依赖它，旧版没有该字段时为空列表。
                    val exportedProjects = runCatching { database.projectDao().projects() }.getOrDefault(emptyList())
                    val exportedProjectCount = exportedProjects.size
                    writer.value(
                        "projects",
                        ListSerializer(ProjectEntity.serializer()),
                        exportedProjects,
                    )
                    val boundAvatars = linkedMapOf<String, String?>()
                    var conversationCount = 0
                    var messageCount = 0
                    var skippedTextCount = 0
                    var strippedImageCount = 0
                    var imagesChars = 0L
                    phase = "export_conversations"
                    writer.beginArray(EtaBackupJsonStreams.CONVERSATIONS)
                    exportRows({ dao.conversationEntityRowsPage(EXPORT_PAGE_SIZE, it) }) { raw ->
                        // 分类列已废弃，导出时清空，避免恢复端残留悬空分类归属。
                        val row = dao.restoreConversation(raw).copy(categoryId = null)
                        writer.record(ConversationEntity.serializer(), row)
                        CharacterBackupTransfer.avatarReference(row)?.let { (id, avatar) ->
                            if (id !in boundAvatars) boundAvatars[id] = avatar
                        }
                        conversationCount++
                    }
                    writer.endArray()
                    phase = "export_messages"
                    writer.beginArray(EtaBackupJsonStreams.MESSAGES)
                    exportRows({ dao.allMessageRowsPage(EXPORT_PAGE_SIZE, it) }) { raw ->
                        val restored = dao.restoreMessage(raw, textMaxChars = BACKUP_TEXT_MAX_CHARS)
                        // 超长字段在 restore 阶段被跳过时会变成空串，用户看不到任何提示。
                        // 这里换成占位文本，恢复后一眼能看出「这条是备份时截断的」。
                        var content = restored.content
                        if (content.isEmpty() && raw.content.isNotEmpty()) {
                            content = SKIPPED_TEXT_PLACEHOLDER
                            skippedTextCount++
                        }
                        var images = restored.imagesJson
                        if (images.isEmpty() && raw.imagesJson.isNotEmpty()) {
                            images = "[]"
                            strippedImageCount++
                        } else if (images.length > BACKUP_IMAGES_MAX_CHARS ||
                            imagesChars + images.length > BACKUP_IMAGES_TOTAL_CHARS
                        ) {
                            // 单条过大或总量超预算：整条剥离，只留 imageCount。
                            // 图片是备份体积的大头（本机 336 条消息共 62M 字符），必须有上限。
                            images = "[]"
                            strippedImageCount++
                        } else {
                            imagesChars += images.length
                        }
                        writer.record(
                            ConversationMessageEntity.serializer(),
                            restored.copy(content = content, imagesJson = images),
                        )
                        messageCount++
                    }
                    writer.endArray()
                    phase = "export_checkpoints"
                    writer.beginArray(EtaBackupJsonStreams.CHECKPOINTS)
                    exportRows({ dao.contextCheckpointRowsPage(EXPORT_PAGE_SIZE, it) }) { raw ->
                        writer.record(
                            ConversationContextCheckpointEntity.serializer(),
                            dao.restoreCheckpoint(raw, journalMaxChars = BACKUP_JOURNAL_MAX_CHARS),
                        )
                    }
                    writer.endArray()
                    phase = "export_roleplay"
                    val roleplay = CharacterBackupTransfer.snapshot(appContext, boundAvatars)
                    writer.value("roleplay", CharacterBackupData.serializer().nullable, roleplay)
                    // 定时任务、技能、MCP、语音设置：数量都很小，直接进 header。
                    phase = "export_scheduled"
                    val tasks = runCatching { database.scheduledTaskDao().allTasks() }.getOrDefault(emptyList())
                    val taskRuns = runCatching {
                        tasks.flatMap { task -> database.scheduledTaskDao().listRuns(task.id, SCHEDULED_RUN_LIMIT) }
                    }.getOrDefault(emptyList())
                    writer.value("scheduledTasks", ListSerializer(ScheduledTaskEntity.serializer()), tasks)
                    writer.value("scheduledTaskRuns", ListSerializer(ScheduledTaskRunEntity.serializer()), taskRuns)
                    phase = "export_skills"
                    val skills = runCatching { database.skillDao().registryEntries() }.getOrDefault(emptyList())
                    writer.value("skills", ListSerializer(SkillRegistryEntity.serializer()), skills)
                    phase = "export_mcp"
                    val mcpServers = runCatching { database.mcpServerDao().serverRows() }.getOrDefault(emptyList())
                    writer.value("mcpServers", ListSerializer(McpServerEntity.serializer()), mcpServers)
                    phase = "export_speech"
                    val speech = runCatching { SettingsDataStore.speechSettings() }.getOrNull()
                    val overlay = runCatching { SettingsDataStore.assistantOverlaySettings() }.getOrNull()
                    writer.value("speechSettings", SpeechSettings.serializer().nullable, speech)
                    writer.value(
                        "assistantOverlaySettings",
                        AssistantOverlaySettings.serializer().nullable,
                        overlay,
                    )
                    val titleSettings = runCatching { SettingsDataStore.conversationTitleSettings() }.getOrNull()
                    writer.value(
                        "conversationTitleSettings",
                        ConversationTitleSettings.serializer().nullable,
                        titleSettings,
                    )
                    phase = "export_settings"
                    val webToolsSettings = runCatching { SettingsDataStore.webToolsSettings() }.getOrNull()
                    val imageGenSettings = runCatching { SettingsDataStore.imageGenSettings() }.getOrNull()
                    val subagentSettings = runCatching { SettingsDataStore.subagentSettings() }.getOrNull()
                    val appearanceSettings = runCatching { SettingsDataStore.settings().appearance }.getOrNull()
                    writer.value("webToolsSettings", WebToolsSettings.serializer().nullable, webToolsSettings)
                    writer.value("imageGenSettings", ImageGenSettings.serializer().nullable, imageGenSettings)
                    writer.value("subagentSettings", SubagentSettings.serializer().nullable, subagentSettings)
                    writer.value("appearanceSettings", AppearanceSettings.serializer().nullable, appearanceSettings)
                    EtaBackupSummary(
                        providers.size,
                        providers.sumOf { it.models.size },
                        conversationCount,
                        messageCount,
                        memory.toByteArray(Charsets.UTF_8).size,
                        roleplay.characters.size,
                        projectCount = exportedProjectCount,
                        skippedTextCount = skippedTextCount,
                        strippedImageCount = strippedImageCount,
                    )
                }
            }
            BackupReports.record(appContext, "export", summary, mapOf("phase" to phase))
            summary
        } catch (failure: Throwable) {
            logFailure("export", phase, failure)
            BackupReports.failure(context.applicationContext, "export", phase, failure)
            throw failure
        }
    }

    suspend fun import(
        context: Context,
        input: InputStream,
        onCommitted: () -> Unit = {},
        forgetCredentials: (String) -> Unit = ProviderCredentialRepository::forget,
    ): EtaBackupSummary = withContext(Dispatchers.IO) {
        var phase = "stage_import"
        try {
            val appContext = context.applicationContext
            EtaBackupJsonStreams.stage(appContext, input) { phase = it }.use { staged ->
                phase = "validate_import"
                val plan = EtaBackupValidation.validate(staged)
                val summary = plan.summary
                val document = staged.header
                val database = EtaDatabase.get(appContext)
                val previousMemory = AgentMemoryRepository.snapshot().content
                val previousRoleMemories = document.roleplay?.assets.orEmpty().associate {
                    it.characterId to CharacterMemoryRepository.snapshot(appContext, it.characterId).content
                }
                phase = "restore_assets"
                val avatarPaths = document.roleplay?.let { CharacterBackupTransfer.restoreAssets(appContext, it) }.orEmpty()
                val cancellation = currentCoroutineContext()
                // 认证方式不受支持的 provider 已在校验阶段标记，恢复时整条跳过。
                val restorableProviders = document.providers.filterNot { it.provider.id in plan.skippedProviderIds }
                val oauthProviders = restorableProviders.map { it.provider }
                    .filter { ProviderAuthModes.isOAuth(it.authMode) }
                val credentialIds = restorableProviders.mapTo(linkedSetOf()) { it.provider.id }
                // 显式检查原任务取消，使 Room 提交到凭据清理之间不留下被取消打断的空隙。
                withContext(NonCancellable) {
                    var memoryWriteStarted = false
                    try {
                        database.withTransaction {
                            cancellation.ensureActive()
                            phase = "restore_providers"
                            credentialIds += database.providerDao().providers().map { it.provider.id }
                            database.providerDao().replaceAll(restorableProviders.map {
                                ProviderWithModelsSeed(it.provider.awaitingCredentialCleanup(), it.models)
                            })
                            val dao = database.conversationDao()
                            phase = "clear_conversations"
                            dao.deleteMessages()
                            dao.deleteContextCheckpoints()
                            dao.deleteConversations()
                            dao.deleteState()
                            phase = "restore_categories"
                            // 会话分类分组已改为项目：旧分类表清空，旧备份里的 conversationCategories 忽略。
                            runCatching { dao.categories() }.getOrDefault(emptyList()).forEach { dao.deleteCategory(it.id) }
                            phase = "restore_projects"
                            // 项目是会话 projectId 的宿主；旧备份没有 projects 字段时清空后为空，
                            // 会话会回落时间分组，与以前行为一致。
                            val projectDao = database.projectDao()
                            projectDao.deleteAll()
                            val restorableProjects = document.projects
                                .filter { it.id.isNotBlank() }
                                .associateBy { it.id }
                                .values
                                .toList()
                            if (restorableProjects.isNotEmpty()) projectDao.insertAll(restorableProjects)
                            phase = "restore_conversations"
                            staged.conversations { row ->
                                cancellation.ensureActive()
                                val merged = plan.prunedRevisions[row.id]?.let { row.copy(revisionsJson = it) } ?: row
                                val sanitized = merged.copy(
                                    categoryId = null,
                                    projectId = merged.projectId?.takeIf { it in plan.projectIds },
                                )
                                dao.insertConversations(listOf(CharacterBackupTransfer.remapConversation(sanitized, avatarPaths)))
                            }
                            // 恢复阶段按校验阶段的同一规则过滤：孤儿消息、重复 ID 直接跳过，
                            // 序号冲突的从该会话最大序号往后顺延，不再让整包失败。
                            phase = "restore_messages"
                            val seenMessageIds = mutableSetOf<String>()
                            val usedPositions = mutableSetOf<Pair<String, Int>>()
                            val nextSortIndex = plan.nextSortIndex.toMutableMap()
                            val messageBuffer = ArrayList<ConversationMessageEntity>(RESTORE_MESSAGE_BATCH)
                            staged.messages { row ->
                                cancellation.ensureActive()
                                if (row.conversationId !in plan.conversationIds) return@messages
                                if (row.id.isBlank() || !seenMessageIds.add(row.id)) return@messages
                                val position = row.conversationId to row.sortIndex
                                val adjusted = if (usedPositions.add(position)) {
                                    row
                                } else {
                                    var next = nextSortIndex[row.conversationId] ?: (row.sortIndex + 1)
                                    while (!usedPositions.add(row.conversationId to next)) next++
                                    nextSortIndex[row.conversationId] = next + 1
                                    row.copy(sortIndex = next)
                                }
                                messageBuffer += adjusted
                                if (messageBuffer.size >= RESTORE_MESSAGE_BATCH) {
                                    dao.insertMessages(messageBuffer.toList())
                                    messageBuffer.clear()
                                }
                            }
                            if (messageBuffer.isNotEmpty()) {
                                dao.insertMessages(messageBuffer.toList())
                                messageBuffer.clear()
                            }
                            phase = "restore_checkpoints"
                            staged.checkpoints { row ->
                                cancellation.ensureActive()
                                if (row.conversationId !in plan.conversationIds) return@checkpoints
                                // @Upsert：同一会话多次出现时后写覆盖，等价于保留最后一条。
                                dao.insertContextCheckpoints(listOf(row))
                            }
                            document.conversationState
                                ?.takeIf { it.selectedConversationId in plan.conversationIds }
                                ?.let { dao.insertState(it) }
                            phase = "fast_forward_mind_watermarks"
                            database.mindDao().fastForwardRestoredConversations(System.currentTimeMillis())
                            phase = "restore_roleplay"
                            document.roleplay?.let { roleplay ->
                                database.characterDao().replaceAll(
                                    roleplay.characters.map { it.copy(avatarPath = avatarPaths[it.id]) }, roleplay.persona,
                                )
                            }
                            phase = "restore_memory"
                            cancellation.ensureActive()
                            memoryWriteStarted = true
                            AgentMemoryRepository.replaceAll(plan.memoryMd)
                            document.roleplay?.let { CharacterBackupTransfer.restoreMemories(appContext, it) }
                            cancellation.ensureActive()
                        }
                        // 定时任务 / 技能 / MCP / 语音设置：各自独立事务，
                        // 某一类失败不连累已恢复的会话数据，只把错误累积到日志。
                        restoreAuxiliary(appContext, database, document)
                    } catch (failure: Throwable) {
                        if (memoryWriteStarted) {
                            try { AgentMemoryRepository.replaceAll(previousMemory) } catch (restoreFailure: Throwable) {
                                failure.addSuppressed(restoreFailure)
                            }
                            previousRoleMemories.forEach { (id, content) ->
                                try { CharacterMemoryRepository.replaceAll(appContext, id, content) } catch (restoreFailure: Throwable) {
                                    failure.addSuppressed(restoreFailure)
                                }
                            }
                        }
                        CharacterBackupTransfer.discardAssets(avatarPaths, failure)
                        throw failure
                    }
                    onCommitted()
                    try {
                        phase = "clear_provider_credentials"
                        credentialIds.forEach(forgetCredentials)
                        phase = "activate_provider_connections"
                        database.withTransaction {
                            oauthProviders.forEach { provider ->
                                check(database.providerDao().activateRestoredOAuthProvider(
                                    provider.id, provider.authMode, provider.isEnabled,
                                ) == 1)
                            }
                        }
                    } catch (failure: Exception) {
                        throw IllegalStateException(
                            AppStrings.get(
                                R.string.backup_err_import_oauth_cleanup_incomplete,
                                "数据已导入，但订阅登录清理未完成。订阅连接保持停用，请重新选择登录方式并登录。",
                            ),
                            failure,
                        )
                    }
                    try {
                        phase = "restore_settings"
                        SettingsDataStore.setSelection(
                            document.selectedProviderId?.takeIf { it !in plan.skippedProviderIds },
                            document.selectedModelId?.takeIf { document.selectedProviderId !in plan.skippedProviderIds },
                        )
                        SettingsDataStore.setOfficialModelCatalogRevision(document.catalogRevision)
                        ProviderRepository.ensureBuiltInsMerged()
                        ProviderRepository.repairSelection()
                    } catch (failure: Exception) {
                        throw IllegalStateException(
                            AppStrings.get(
                                R.string.backup_err_import_default_model_incomplete,
                                "数据已导入，但默认模型设置未完全恢复，请重新选择服务商和模型。",
                            ),
                            failure,
                        )
                    }
                }
                BackupReports.record(appContext, "import", summary, mapOf("phase" to phase))
                summary
            }
        } catch (failure: Throwable) {
            logFailure("import", phase, failure)
            BackupReports.failure(context.applicationContext, "import", phase, failure)
            throw failure
        }
    }

    suspend fun inspect(context: Context, input: InputStream): EtaBackupSummary = withContext(Dispatchers.IO) {
        EtaBackupJsonStreams.stage(context.applicationContext, input).use {
            EtaBackupValidation.validate(it).summary
        }
    }

    private suspend fun <T> exportRows(load: suspend (Int) -> List<T>, write: suspend (T) -> Unit) {
        var offset = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val page = load(offset)
            for (row in page) {
                currentCoroutineContext().ensureActive()
                write(row)
            }
            if (page.size < EXPORT_PAGE_SIZE) return
            offset += page.size
        }
    }

    private fun ProviderEntity.withoutOAuthSecrets(): ProviderEntity =
        if (authMode == ProviderAuthModes.API_KEY) this else copy(apiKey = "")

    private fun ProviderEntity.awaitingCredentialCleanup(): ProviderEntity =
        if (ProviderAuthModes.isOAuth(authMode)) {
            // 即使提交后进程中断，导入的相同 ID 也不能接上设备中尚未清除的旧授权。
            copy(authMode = ProviderAuthModes.API_KEY, apiKey = "", isEnabled = false)
        } else withoutOAuthSecrets()

    private fun logFailure(operation: String, phase: String, failure: Throwable) {
        if (failure is CancellationException) return
        AndroidAgentLogger.error("Agent backup failed: operation=$operation phase=$phase " +
            "type=${failure.safeLogType()}\n${failure.safeStackTrace()}")
    }

    /**
     * 恢复定时任务、技能、MCP、语音设置。
     *
     * 每一类各自独立事务：某一类失败只记录日志，不连累已经恢复的会话数据。
     * 旧版备份没有这些字段时全部为空列表/空值，跳过即可。
     */
    private suspend fun restoreAuxiliary(
        context: Context,
        database: EtaDatabase,
        document: EtaBackupDocument,
    ) {
        if (document.scheduledTasks.isNotEmpty() || document.scheduledTaskRuns.isNotEmpty()) {
            runCatching {
                database.withTransaction {
                    val dao = database.scheduledTaskDao()
                    dao.deleteAllRuns()
                    dao.deleteAllTasks()
                    document.scheduledTasks.forEach { dao.upsertTask(it) }
                    document.scheduledTaskRuns.forEach { dao.upsertRun(it) }
                }
                ScheduledTaskAlarmScheduler.syncNextAlarm(context)
            }.onFailure {
                AndroidAgentLogger.warn("Backup restore scheduled tasks skipped: type=${it.safeLogType()}")
            }
        }
        if (document.skills.isNotEmpty()) {
            runCatching {
                database.withTransaction { database.skillDao().replaceRegistry(document.skills) }
            }.onFailure {
                AndroidAgentLogger.warn("Backup restore skills skipped: type=${it.safeLogType()}")
            }
        }
        if (document.mcpServers.isNotEmpty()) {
            runCatching {
                database.withTransaction {
                    val dao = database.mcpServerDao()
                    dao.deleteAllRows()
                    // 凭据不进备份：恢复的服务器一律先停用，等用户重新授权。
                    document.mcpServers.forEach { row ->
                        dao.insert(row.copy(enabled = false, toolsJson = "[]"))
                    }
                }
            }.onFailure {
                AndroidAgentLogger.warn("Backup restore mcp skipped: type=${it.safeLogType()}")
            }
        }
        document.speechSettings?.let { settings ->
            runCatching { SettingsDataStore.setSpeechSettings(settings) }.onFailure {
                AndroidAgentLogger.warn("Backup restore speech skipped: type=${it.safeLogType()}")
            }
        }
        document.assistantOverlaySettings?.let { settings ->
            runCatching { SettingsDataStore.setAssistantOverlaySettings(settings) }.onFailure {
                AndroidAgentLogger.warn("Backup restore overlay skipped: type=${it.safeLogType()}")
            }
        }
        document.conversationTitleSettings?.let { settings ->
            runCatching { SettingsDataStore.setConversationTitleSettings(settings) }.onFailure {
                AndroidAgentLogger.warn("Backup restore title settings skipped: type=${it.safeLogType()}")
            }
        }
        document.webToolsSettings?.let { settings ->
            runCatching { SettingsDataStore.setWebToolsSettings(settings) }.onFailure {
                AndroidAgentLogger.warn("Backup restore web tools skipped: type=${it.safeLogType()}")
            }
        }
        document.imageGenSettings?.let { settings ->
            runCatching { SettingsDataStore.setImageGenSettings(settings) }.onFailure {
                AndroidAgentLogger.warn("Backup restore image gen skipped: type=${it.safeLogType()}")
            }
        }
        document.subagentSettings?.let { settings ->
            runCatching { SettingsDataStore.setSubagentSettings(settings) }.onFailure {
                AndroidAgentLogger.warn("Backup restore subagent settings skipped: type=${it.safeLogType()}")
            }
        }
        document.appearanceSettings?.let { settings ->
            runCatching { SettingsDataStore.setAppearanceSettings(settings) }.onFailure {
                AndroidAgentLogger.warn("Backup restore appearance skipped: type=${it.safeLogType()}")
            }
        }
    }
}
