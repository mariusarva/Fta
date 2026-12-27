package io.github.mangi.eta.data.repository

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import androidx.room.withTransaction
import io.github.mangi.eta.agent.scheduler.ScheduledTaskAlarmScheduler
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.db.ConversationContextCheckpointEntity
import io.github.mangi.eta.data.db.ConversationDao
import io.github.mangi.eta.data.db.ConversationEntity
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.McpServerEntity
import io.github.mangi.eta.data.db.ProjectEntity
import io.github.mangi.eta.data.db.ProviderEntity
import io.github.mangi.eta.data.db.RuntimeArchiveEventEntity
import io.github.mangi.eta.data.db.RuntimeArchiveRunEntity
import io.github.mangi.eta.data.db.RuntimeInFlightEventEntity
import io.github.mangi.eta.data.db.RuntimeInFlightRunEntity
import io.github.mangi.eta.data.db.RuntimeResultEntity
import io.github.mangi.eta.data.db.ScheduledTaskEntity
import io.github.mangi.eta.data.db.ScheduledTaskRunEntity
import io.github.mangi.eta.data.db.SkillRegistryEntity
import io.github.mangi.eta.data.db.TokenUsageEntity
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AssistantOverlaySettings
import io.github.mangi.eta.data.model.ConversationTitleSettings
import io.github.mangi.eta.data.model.ImageGenSettings
import io.github.mangi.eta.data.model.ProviderAuthModes
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.model.SubagentSettings
import io.github.mangi.eta.data.model.WebToolsSettings
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.decodeToSequence

/** 模块备份（`eta-module-backup` v1）里可勾选的数据单元。 */
@Serializable
internal data class EtaModuleSelection(
    val projectIds: Set<String> = emptySet(),
    val ungrouped: Boolean = false,
    val providers: Boolean = true,
    val roleplay: Boolean = true,
    val memory: Boolean = true,
    val skills: Boolean = true,
    val mcp: Boolean = true,
    val scheduled: Boolean = true,
    val settings: Boolean = true,
    val runtime: Boolean = true,
    val tokenUsage: Boolean = true,
    val skillFiles: Boolean = true,
    val promptSnapshots: Boolean = true,
    val workflow: Boolean = true,
    val kb: Boolean = true,
    val generatedImages: Boolean = true,
    val attachments: Boolean = true,
    val chatBackgrounds: Boolean = true,
    val notificationHistory: Boolean = true,
    val browserData: Boolean = true,
    val uiPrefs: Boolean = true,
    val diagnostics: Boolean = false,
    val credentials: Boolean = false,
) {
    /** 全选：含 diagnostics / credentials；projectIds 由调用方填全部项目 id。 */
    fun selectAll(): EtaModuleSelection = copy(
        ungrouped = true,
        providers = true,
        roleplay = true,
        memory = true,
        skills = true,
        mcp = true,
        scheduled = true,
        settings = true,
        runtime = true,
        tokenUsage = true,
        skillFiles = true,
        promptSnapshots = true,
        workflow = true,
        kb = true,
        generatedImages = true,
        attachments = true,
        chatBackgrounds = true,
        notificationHistory = true,
        browserData = true,
        uiPrefs = true,
        diagnostics = true,
        credentials = true,
    )

    /** 全不选：所有布尔置 false，项目集合清空。 */
    fun selectNone(): EtaModuleSelection = EtaModuleSelection(
        projectIds = emptySet(),
        ungrouped = false,
        providers = false,
        roleplay = false,
        memory = false,
        skills = false,
        mcp = false,
        scheduled = false,
        settings = false,
        runtime = false,
        tokenUsage = false,
        skillFiles = false,
        promptSnapshots = false,
        workflow = false,
        kb = false,
        generatedImages = false,
        attachments = false,
        chatBackgrounds = false,
        notificationHistory = false,
        browserData = false,
        uiPrefs = false,
        diagnostics = false,
        credentials = false,
    )

    fun isFileUnitSelected(unitId: String): Boolean = when (unitId) {
        "skillFiles" -> skillFiles
        "promptSnapshots" -> promptSnapshots
        "workflow" -> workflow
        "kb" -> kb
        "generatedImages" -> generatedImages
        "attachments" -> attachments
        "chatBackgrounds" -> chatBackgrounds
        "notificationHistory" -> notificationHistory
        "browserData" -> browserData
        "uiPrefs" -> uiPrefs
        "diagnostics" -> diagnostics
        "credentials" -> credentials
        else -> false
    }

    /** 读取任意单元（含 projects / ungrouped 与 12 个文件单元）的勾选态。 */
    fun isUnitSelected(unitId: String): Boolean = when (unitId) {
        "projects" -> projectIds.isNotEmpty()
        "ungrouped" -> ungrouped
        "providers" -> providers
        "roleplay" -> roleplay
        "memory" -> memory
        "skills" -> skills
        "mcp" -> mcp
        "scheduled" -> scheduled
        "settings" -> settings
        "runtime" -> runtime
        "tokenUsage" -> tokenUsage
        else -> isFileUnitSelected(unitId)
    }

    /** 写入任意单元的勾选态；projects 勾选时按 [allProjectIds] 全选，取消时清空。 */
    fun withUnitSelected(
        unitId: String,
        checked: Boolean,
        allProjectIds: Set<String> = emptySet(),
    ): EtaModuleSelection = when (unitId) {
        "projects" -> copy(projectIds = if (checked) allProjectIds else emptySet())
        "ungrouped" -> copy(ungrouped = checked)
        "providers" -> copy(providers = checked)
        "roleplay" -> copy(roleplay = checked)
        "memory" -> copy(memory = checked)
        "skills" -> copy(skills = checked)
        "mcp" -> copy(mcp = checked)
        "scheduled" -> copy(scheduled = checked)
        "settings" -> copy(settings = checked)
        "runtime" -> copy(runtime = checked)
        "tokenUsage" -> copy(tokenUsage = checked)
        "skillFiles" -> copy(skillFiles = checked)
        "promptSnapshots" -> copy(promptSnapshots = checked)
        "workflow" -> copy(workflow = checked)
        "kb" -> copy(kb = checked)
        "generatedImages" -> copy(generatedImages = checked)
        "attachments" -> copy(attachments = checked)
        "chatBackgrounds" -> copy(chatBackgrounds = checked)
        "notificationHistory" -> copy(notificationHistory = checked)
        "browserData" -> copy(browserData = checked)
        "uiPrefs" -> copy(uiPrefs = checked)
        "diagnostics" -> copy(diagnostics = checked)
        "credentials" -> copy(credentials = checked)
        else -> this
    }

    /** 已选计数：勾选的项目数 + 勾选的全局单元数（含未分组与 12 个文件单元）。 */
    fun checkedUnitCount(): Int = projectIds.size + listOf(
        ungrouped,
        providers,
        roleplay,
        memory,
        skills,
        mcp,
        scheduled,
        settings,
        runtime,
        tokenUsage,
        skillFiles,
        promptSnapshots,
        workflow,
        kb,
        generatedImages,
        attachments,
        chatBackgrounds,
        notificationHistory,
        browserData,
        uiPrefs,
        diagnostics,
        credentials,
    ).count { it }

    companion object {
        /** 恢复默认：与 [EtaModuleSelection] 默认值一致（diagnostics / credentials 关闭、无项目）。 */
        fun defaults(): EtaModuleSelection = EtaModuleSelection()
    }
}

@Serializable
internal data class EtaModuleSummary(
    val projectCount: Int = 0,
    val conversationCount: Int = 0,
    val messageCount: Int = 0,
    val providerCount: Int = 0,
    val characterCount: Int = 0,
    val taskCount: Int = 0,
    val mcpCount: Int = 0,
    val skillCount: Int = 0,
    val runtimeCount: Int = 0,
    val tokenUsageCount: Int = 0,
    val fileCount: Int = 0,
    val fileBytes: Long = 0L,
    val skippedTextCount: Int = 0,
    val strippedImageCount: Int = 0,
    val warnings: List<String> = emptyList(),
    val pendingRestart: Boolean = false,
)

@Serializable
internal data class EtaModuleManifest(
    val format: String = EtaModuleBackup.FORMAT,
    val schemaVersion: Int = EtaModuleBackup.SCHEMA_VERSION,
    val exportedAt: Long = 0L,
    val selection: EtaModuleSelection = EtaModuleSelection(),
    val counts: EtaModuleSummary = EtaModuleSummary(),
)

/** [EtaModuleBackup.inspect] 的结果：只读包内清单，不还原数据。 */
internal data class EtaModuleBackupInfo(
    val format: String,
    val schemaVersion: Int,
    val exportedAt: Long,
    val selection: EtaModuleSelection,
    val counts: EtaModuleSummary,
)

/** 按单元备份弹窗里的一个项目可选项。 */
internal data class EtaModuleProjectOption(
    val id: String,
    val name: String,
    val conversationCount: Int,
)

/** 按单元备份弹窗里的一个全局单元可选项。 */
internal data class EtaModuleUnitOption(
    val unitId: String,
    val defaultChecked: Boolean,
    val sensitive: Boolean,
)

/** 模块备份里的逻辑数据；字段名与 [EtaBackupDocument] 对齐，另加 runtime / tokenUsage。 */
@Serializable
internal data class EtaModuleBackupDocument(
    val format: String = EtaModuleBackup.FORMAT,
    val schemaVersion: Int = EtaModuleBackup.SCHEMA_VERSION,
    val exportedAt: Long = 0L,
    val projects: List<ProjectEntity> = emptyList(),
    val conversations: List<ConversationEntity> = emptyList(),
    val messages: List<ConversationMessageEntity> = emptyList(),
    val contextCheckpoints: List<ConversationContextCheckpointEntity> = emptyList(),
    val providers: List<EtaBackupProvider> = emptyList(),
    val catalogRevision: Int = 0,
    val selectedProviderId: String? = null,
    val selectedModelId: String? = null,
    val roleplay: CharacterBackupData? = null,
    val memoryMd: String = "",
    val skills: List<SkillRegistryEntity> = emptyList(),
    val mcpServers: List<McpServerEntity> = emptyList(),
    val scheduledTasks: List<ScheduledTaskEntity> = emptyList(),
    val scheduledTaskRuns: List<ScheduledTaskRunEntity> = emptyList(),
    val speechSettings: SpeechSettings? = null,
    val assistantOverlaySettings: AssistantOverlaySettings? = null,
    val conversationTitleSettings: ConversationTitleSettings? = null,
    val webToolsSettings: WebToolsSettings? = null,
    val imageGenSettings: ImageGenSettings? = null,
    val subagentSettings: SubagentSettings? = null,
    val appearanceSettings: AppearanceSettings? = null,
    val runtimeArchiveRuns: List<RuntimeArchiveRunEntity> = emptyList(),
    val runtimeArchiveEvents: List<RuntimeArchiveEventEntity> = emptyList(),
    val runtimeResults: List<RuntimeResultEntity> = emptyList(),
    val runtimeInFlightRuns: List<RuntimeInFlightRunEntity> = emptyList(),
    val runtimeInFlightEvents: List<RuntimeInFlightEventEntity> = emptyList(),
    val tokenUsage: List<TokenUsageEntity> = emptyList(),
)

/** 文件单元里的一个源根（目录或单文件），[zipPrefix] 决定包内相对路径。 */
internal data class ModuleFileRoot(
    val sourceRelative: String,
    val zipPrefix: String,
    val directory: Boolean,
)

internal data class ModuleFileUnit(
    val id: String,
    val roots: List<ModuleFileRoot>,
    val requiresRestart: Boolean = false,
)

/** 会话合并决策：跳过 / 覆盖 / 新增。纯函数，供单测。 */
internal data class ConversationMergePlan(
    val skippedIds: Set<String>,
    val replacedIds: Set<String>,
    val insertedIds: Set<String>,
) {
    val writableIds: Set<String> get() = replacedIds + insertedIds
}

internal fun planConversationMerge(
    localIds: Set<String>,
    incomingIds: Set<String>,
    overwrite: Boolean,
): ConversationMergePlan {
    val existing = incomingIds intersect localIds
    return ConversationMergePlan(
        skippedIds = if (overwrite) emptySet() else existing,
        replacedIds = if (overwrite) existing else emptySet(),
        insertedIds = incomingIds - existing,
    )
}

internal fun moduleFileUnits(): List<ModuleFileUnit> = listOf(
    ModuleFileUnit(
        id = "skillFiles",
        roots = listOf(
            ModuleFileRoot("files/skills", "skills", directory = true),
            ModuleFileRoot("files/skills-disabled", "skills-disabled", directory = true),
        ),
    ),
    ModuleFileUnit(
        id = "promptSnapshots",
        roots = listOf(ModuleFileRoot("files/prompt-snapshots", "prompt-snapshots", directory = true)),
    ),
    ModuleFileUnit(
        id = "workflow",
        roots = listOf(
            ModuleFileRoot("files/workflow-state", "workflow-state", directory = true),
            ModuleFileRoot("files/workflow", "workflow", directory = true),
        ),
    ),
    ModuleFileUnit(
        id = "kb",
        roots = listOf(ModuleFileRoot("files/kb", "kb", directory = true)),
    ),
    ModuleFileUnit(
        id = "generatedImages",
        roots = listOf(ModuleFileRoot("files/generated_images", "generated_images", directory = true)),
    ),
    ModuleFileUnit(
        id = "attachments",
        roots = listOf(ModuleFileRoot("files/agent-attachments", "agent-attachments", directory = true)),
    ),
    ModuleFileUnit(
        id = "chatBackgrounds",
        roots = listOf(ModuleFileRoot("files/chat_backgrounds", "chat_backgrounds", directory = true)),
    ),
    ModuleFileUnit(
        id = "notificationHistory",
        roots = listOf(
            ModuleFileRoot("databases/eta_notification_history.db", "", directory = false),
            ModuleFileRoot("databases/eta_notification_history.db-journal", "", directory = false),
            ModuleFileRoot("databases/eta_notification_history.db-wal", "", directory = false),
            ModuleFileRoot("databases/eta_notification_history.db-shm", "", directory = false),
        ),
        requiresRestart = true,
    ),
    ModuleFileUnit(
        id = "browserData",
        roots = listOf(
            "eta_browser_history",
            "eta_browser_bookmarks",
            "eta_browser_shortcuts",
            "eta_browser_search_engine",
            "eta_browser_external_browser",
            "eta_browser_prefs",
        ).map { ModuleFileRoot("shared_prefs/$it.xml", "", directory = false) },
        requiresRestart = true,
    ),
    ModuleFileUnit(
        id = "uiPrefs",
        roots = listOf(
            "eta_chat_drafts",
            "eta_input_bar",
            "eta_model_picker_groups",
            "eta_agent_preferences",
            "eta_connectors",
            "eta_token_pricing",
        ).map { ModuleFileRoot("shared_prefs/$it.xml", "", directory = false) },
        requiresRestart = true,
    ),
    ModuleFileUnit(
        id = "diagnostics",
        roots = listOf(
            ModuleFileRoot("files/logs", "logs", directory = true),
            ModuleFileRoot("files/crash_reports", "crash_reports", directory = true),
            ModuleFileRoot("files/diagnostics", "diagnostics", directory = true),
            ModuleFileRoot("files/backup-reports", "backup-reports", directory = true),
        ),
    ),
    ModuleFileUnit(
        id = "credentials",
        roots = listOf(
            "eta_mcp_secrets",
            "eta_image_gen_secrets",
            "eta_speech_secrets",
            "eta_github_account",
            "eta_root_access",
            "eta_test_consent",
        ).map { ModuleFileRoot("shared_prefs/$it.xml", "", directory = false) },
        requiresRestart = true,
    ),
)

internal fun moduleFileUnitById(id: String): ModuleFileUnit? = moduleFileUnits().firstOrNull { it.id == id }

internal fun selectedModuleFileUnits(selection: EtaModuleSelection): List<ModuleFileUnit> =
    moduleFileUnits().filter { selection.isFileUnitSelected(it.id) }

/** 导出时包内条目路径：`files/<unitId>/<相对路径>`。 */
internal fun moduleFileEntryPath(unitId: String, root: ModuleFileRoot, relativeWithinRoot: String): String =
    if (root.zipPrefix.isEmpty()) {
        "files/$unitId/$relativeWithinRoot"
    } else {
        "files/$unitId/${root.zipPrefix}/$relativeWithinRoot"
    }

/**
 * 包内条目相对路径（相对 unit 目录）反解成相对 dataDir 的目标路径。
 * 认不出来或含路径穿越返回 null。
 */
internal fun moduleFileTargetRelativePath(unitId: String, packageRelativePath: String): String? {
    val unit = moduleFileUnitById(unitId) ?: return null
    if (packageRelativePath.isBlank() || packageRelativePath.startsWith("/")) return null
    if (packageRelativePath.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
    for (root in unit.roots) {
        if (root.directory) {
            if (root.zipPrefix.isEmpty()) continue
            val prefix = root.zipPrefix + "/"
            if (!packageRelativePath.startsWith(prefix)) continue
            val rest = packageRelativePath.removePrefix(prefix)
            if (rest.isNotEmpty()) return root.sourceRelative + "/" + rest
        } else {
            val fileName = root.sourceRelative.substringAfterLast('/')
            if (packageRelativePath == fileName) return root.sourceRelative
        }
    }
    return null
}

/**
 * 模块备份：`eta-module-backup` v1 zip。
 *
 * 包结构：
 * - `manifest.json`：format / schemaVersion / exportedAt / selection / counts；
 * - `backup.json`：逻辑数据（字段名同 EtaBackupDocument，另加 runtime / tokenUsage）；
 * - `files/<unitId>/<相对路径>`：按勾选单元落盘的私有文件。
 */
@OptIn(ExperimentalSerializationApi::class)
internal object EtaModuleBackup {
    const val FORMAT = "eta-module-backup"
    const val SCHEMA_VERSION = 1

    private const val ENTRY_MANIFEST = "manifest.json"
    private const val ENTRY_BACKUP = "backup.json"
    private const val FILES_PREFIX = "files"
    private const val STAGING_DIR_NAME = "module-restore-staging"
    private const val EXPORT_PAGE_SIZE = 64
    private const val MESSAGE_PAGE_SIZE = 256
    private const val RESTORE_MESSAGE_BATCH = 500
    private const val SCHEDULED_RUN_LIMIT = 50
    private const val MAX_BACKUP_BYTES = EtaBackupJsonStreams.MAX_BACKUP_BYTES
    private const val MANIFEST_MAX_BYTES = 1L * 1024L * 1024L
    private const val TEXT_MAX_CHARS = 2_000_000
    private const val JOURNAL_MAX_CHARS = 2_000_000
    private const val IMAGE_MAX_CHARS = 200_000
    private const val IMAGE_TOTAL_CHARS = 24_000_000
    private const val SKIPPED_TEXT_PLACEHOLDER = "[该字段在备份时超过长度上限，未包含正文]"

    /** 大数组走磁盘暂存的字段名。 */
    private val recordFields = setOf(
        "conversations",
        "messages",
        "contextCheckpoints",
        "runtimeArchiveRuns",
        "runtimeArchiveEvents",
        "runtimeResults",
        "runtimeInFlightRuns",
        "runtimeInFlightEvents",
        "tokenUsage",
    )

    private val knownFields: Set<String> = EtaModuleBackupDocument.serializer().descriptor.let { descriptor ->
        (0 until descriptor.elementsCount).mapTo(mutableSetOf(), descriptor::getElementName)
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = true }

    suspend fun exportSelected(
        context: Context,
        selection: EtaModuleSelection,
        output: OutputStream,
    ): EtaModuleSummary = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        CharacterRepository.initialize(appContext)
        AgentMemoryRepository.init(appContext)
        val database = EtaDatabase.get(appContext)
        val settings = SettingsDataStore.settings()
        val catalogRevision = SettingsDataStore.officialModelCatalogRevision()
        // 缓冲流自己持有引用：finish() 后必须 flush 缓冲，否则中央目录与 EOCD 丢失。
        val buffered = output.buffered()
        val zip = ZipOutputStream(buffered, Charsets.UTF_8)
        var summary = EtaModuleSummary()
        try {
            zip.putNextEntry(ZipEntry(ENTRY_BACKUP).apply { time = System.currentTimeMillis() })
            val writer = EtaBackupJsonStreams.DocumentWriter(zip)
            summary = database.withTransaction {
                writeLogical(
                    context = appContext,
                    database = database,
                    selection = selection,
                    selectedProviderId = settings.selectedProviderId,
                    selectedModelId = settings.selectedModelId,
                    catalogRevision = catalogRevision,
                    writer = writer,
                )
            }
            writer.finish()
            zip.closeEntry()

            summary = exportFiles(appContext, selection, zip, summary)

            val manifest = EtaModuleManifest(
                format = FORMAT,
                schemaVersion = SCHEMA_VERSION,
                exportedAt = System.currentTimeMillis(),
                selection = selection,
                counts = summary,
            )
            zip.putNextEntry(ZipEntry(ENTRY_MANIFEST).apply { time = System.currentTimeMillis() })
            zip.write(json.encodeToString(EtaModuleManifest.serializer(), manifest).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            runCatching { zip.closeEntry() }
            throw error
        } finally {
            runCatching { zip.finish() }
            runCatching { zip.flush() }
            runCatching { buffered.flush() }
        }
        summary
    }

    suspend fun inspect(context: Context, input: InputStream): EtaModuleBackupInfo = withContext(Dispatchers.IO) {
        val manifest = readManifestFromZip(input)
        EtaModuleBackupInfo(
            format = manifest.format,
            schemaVersion = manifest.schemaVersion,
            exportedAt = manifest.exportedAt,
            selection = manifest.selection,
            counts = manifest.counts,
        )
    }

    suspend fun importSelected(
        context: Context,
        input: InputStream,
        selection: EtaModuleSelection,
        overwrite: Boolean,
        onCommitted: () -> Unit = {},
    ): EtaModuleSummary = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val staging = File(appContext.cacheDir, STAGING_DIR_NAME)
        try {
            deleteRecursively(staging)
            if (!staging.mkdirs()) throw EtaBackupException("无法创建模块恢复暂存目录")
            unzipTo(input, staging)
            val manifestFile = File(staging, ENTRY_MANIFEST)
            if (!manifestFile.isFile) throw EtaBackupException("模块备份包缺少 manifest.json")
            val manifest = try {
                manifestFile.inputStream().use { json.decodeFromStream<EtaModuleManifest>(it) }
            } catch (failure: Exception) {
                throw EtaBackupException("模块备份清单无效", failure)
            }
            if (manifest.format != FORMAT) {
                throw EtaBackupException("不是 Fta 模块备份包（format=${manifest.format}）")
            }
            if (manifest.schemaVersion > SCHEMA_VERSION) {
                throw EtaBackupException("模块备份版本过新：${manifest.schemaVersion} > $SCHEMA_VERSION")
            }
            val backupFile = File(staging, ENTRY_BACKUP)
            if (!backupFile.isFile) throw EtaBackupException("模块备份包缺少 backup.json")
            val parsedDir = File(staging, "parsed")
            if (!parsedDir.mkdirs()) throw EtaBackupException("无法创建模块恢复解析目录")
            val document = splitDocument(backupFile, parsedDir)
            restore(appContext, staging, parsedDir, document, selection, overwrite, onCommitted)
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            AndroidAgentLogger.error("Module backup import failed: type=${failure.safeLogType()}")
            if (failure is EtaBackupException) throw failure
            throw EtaBackupException("模块备份恢复失败：${failure.message ?: failure.javaClass.simpleName}", failure)
        } finally {
            deleteRecursively(staging)
        }
    }

    private suspend fun writeLogical(
        context: Context,
        database: EtaDatabase,
        selection: EtaModuleSelection,
        selectedProviderId: String?,
        selectedModelId: String?,
        catalogRevision: Int,
        writer: EtaBackupJsonStreams.DocumentWriter,
    ): EtaModuleSummary {
        val dao = database.conversationDao()
        val boundAvatars = linkedMapOf<String, String?>()
        val conversationIds = linkedSetOf<String>()
        var conversationCount = 0
        var messageCount = 0
        var skippedTextCount = 0
        var strippedImageCount = 0
        var imagesChars = 0L

        writer.value("format", String.serializer(), FORMAT)
        writer.value("schemaVersion", Int.serializer(), SCHEMA_VERSION)
        writer.value("exportedAt", Long.serializer(), System.currentTimeMillis())

        val projects = if (selection.projectIds.isNotEmpty()) {
            runCatching { database.projectDao().projects() }.getOrDefault(emptyList())
                .filter { it.id in selection.projectIds }
        } else {
            emptyList()
        }
        writer.value("projects", ListSerializer(ProjectEntity.serializer()), projects)

        writer.beginArray("conversations")
        if (selection.projectIds.isNotEmpty()) {
            for (projectId in selection.projectIds) {
                exportRows({ dao.conversationsByProjectPage(projectId, EXPORT_PAGE_SIZE, it) }) { raw ->
                    val row = dao.restoreConversation(raw).copy(categoryId = null)
                    writer.record(ConversationEntity.serializer(), row)
                    conversationIds += row.id
                    CharacterBackupTransfer.avatarReference(row)?.let { (id, avatar) ->
                        if (id !in boundAvatars) boundAvatars[id] = avatar
                    }
                    conversationCount++
                }
            }
        }
        if (selection.ungrouped) {
            exportRows({ dao.conversationsUngroupedPage(EXPORT_PAGE_SIZE, it) }) { raw ->
                val row = dao.restoreConversation(raw).copy(categoryId = null)
                writer.record(ConversationEntity.serializer(), row)
                conversationIds += row.id
                CharacterBackupTransfer.avatarReference(row)?.let { (id, avatar) ->
                    if (id !in boundAvatars) boundAvatars[id] = avatar
                }
                conversationCount++
            }
        }
        writer.endArray()

        writer.beginArray("messages")
        for (conversationId in conversationIds) {
            exportRows({ dao.messagesByConversationPage(conversationId, EXPORT_PAGE_SIZE, it) }) { raw ->
                val restored = dao.restoreMessage(raw, textMaxChars = TEXT_MAX_CHARS)
                var content = restored.content
                if (content.isEmpty() && raw.content.isNotEmpty()) {
                    content = SKIPPED_TEXT_PLACEHOLDER
                    skippedTextCount++
                }
                var images = restored.imagesJson
                if (images.isEmpty() && raw.imagesJson.isNotEmpty()) {
                    images = "[]"
                    strippedImageCount++
                } else if (images.length > IMAGE_MAX_CHARS || imagesChars + images.length > IMAGE_TOTAL_CHARS) {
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
        }
        writer.endArray()

        writer.beginArray("contextCheckpoints")
        for (conversationId in conversationIds) {
            exportRows({ dao.checkpointsByConversationPage(conversationId, EXPORT_PAGE_SIZE, it) }) { raw ->
                writer.record(
                    ConversationContextCheckpointEntity.serializer(),
                    dao.restoreCheckpoint(raw, journalMaxChars = JOURNAL_MAX_CHARS),
                )
            }
        }
        writer.endArray()

        val providers = if (selection.providers) {
            runCatching { database.providerDao().providers() }.getOrDefault(emptyList())
                .map { EtaBackupProvider(it.provider.withoutOAuthSecrets(), it.models) }
        } else {
            emptyList()
        }
        writer.value("providers", ListSerializer(EtaBackupProvider.serializer()), providers)
        writer.value("catalogRevision", Int.serializer(), if (selection.providers) catalogRevision else 0)
        writer.value(
            "selectedProviderId",
            String.serializer().nullable,
            if (selection.providers) selectedProviderId else null,
        )
        writer.value(
            "selectedModelId",
            String.serializer().nullable,
            if (selection.providers) selectedModelId else null,
        )

        val roleplay = if (selection.roleplay) {
            runCatching { CharacterBackupTransfer.snapshot(context, boundAvatars) }.getOrNull()
        } else {
            null
        }
        writer.value("roleplay", CharacterBackupData.serializer().nullable, roleplay)

        val memory = if (selection.memory) {
            runCatching { AgentMemoryRepository.snapshot().content }.getOrDefault("")
        } else {
            ""
        }
        writer.value("memoryMd", String.serializer(), memory)

        val skills = if (selection.skills) {
            runCatching { database.skillDao().registryEntries() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        writer.value("skills", ListSerializer(SkillRegistryEntity.serializer()), skills)

        val mcpServers = if (selection.mcp) {
            runCatching { database.mcpServerDao().serverRows() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        writer.value("mcpServers", ListSerializer(McpServerEntity.serializer()), mcpServers)

        val tasks = if (selection.scheduled) {
            runCatching { database.scheduledTaskDao().allTasks() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val taskRuns = if (selection.scheduled) {
            runCatching {
                tasks.flatMap { task -> database.scheduledTaskDao().listRuns(task.id, SCHEDULED_RUN_LIMIT) }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        writer.value("scheduledTasks", ListSerializer(ScheduledTaskEntity.serializer()), tasks)
        writer.value("scheduledTaskRuns", ListSerializer(ScheduledTaskRunEntity.serializer()), taskRuns)

        val speech = if (selection.settings) runCatching { SettingsDataStore.speechSettings() }.getOrNull() else null
        val overlay = if (selection.settings) runCatching { SettingsDataStore.assistantOverlaySettings() }.getOrNull() else null
        val title = if (selection.settings) runCatching { SettingsDataStore.conversationTitleSettings() }.getOrNull() else null
        val webTools = if (selection.settings) runCatching { SettingsDataStore.webToolsSettings() }.getOrNull() else null
        val imageGen = if (selection.settings) runCatching { SettingsDataStore.imageGenSettings() }.getOrNull() else null
        val subagent = if (selection.settings) runCatching { SettingsDataStore.subagentSettings() }.getOrNull() else null
        val appearance = if (selection.settings) {
            runCatching { SettingsDataStore.settings().appearance }.getOrNull()
        } else {
            null
        }
        writer.value("speechSettings", SpeechSettings.serializer().nullable, speech)
        writer.value("assistantOverlaySettings", AssistantOverlaySettings.serializer().nullable, overlay)
        writer.value("conversationTitleSettings", ConversationTitleSettings.serializer().nullable, title)
        writer.value("webToolsSettings", WebToolsSettings.serializer().nullable, webTools)
        writer.value("imageGenSettings", ImageGenSettings.serializer().nullable, imageGen)
        writer.value("subagentSettings", SubagentSettings.serializer().nullable, subagent)
        writer.value("appearanceSettings", AppearanceSettings.serializer().nullable, appearance)

        val archived = if (selection.runtime) {
            runCatching { database.runtimeRunDao().archivedRuns() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        writer.beginArray("runtimeArchiveRuns")
        archived.forEach { writer.record(RuntimeArchiveRunEntity.serializer(), it.run) }
        writer.endArray()
        writer.beginArray("runtimeArchiveEvents")
        archived.forEach { seed ->
            seed.events.forEach { event -> writer.record(RuntimeArchiveEventEntity.serializer(), event) }
        }
        writer.endArray()

        val results = if (selection.runtime) {
            runCatching { database.runtimeRunDao().runtimeResults() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        writer.beginArray("runtimeResults")
        results.forEach { writer.record(RuntimeResultEntity.serializer(), it) }
        writer.endArray()

        val inFlight = if (selection.runtime) {
            runCatching { database.runtimeRunDao().inFlightRuns() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        writer.beginArray("runtimeInFlightRuns")
        inFlight.forEach { writer.record(RuntimeInFlightRunEntity.serializer(), it.run) }
        writer.endArray()
        writer.beginArray("runtimeInFlightEvents")
        inFlight.forEach { seed ->
            seed.events.forEach { event -> writer.record(RuntimeInFlightEventEntity.serializer(), event) }
        }
        writer.endArray()

        val tokenUsage = if (selection.tokenUsage) {
            runCatching { database.tokenUsageDao().allEntries() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        writer.beginArray("tokenUsage")
        tokenUsage.forEach { writer.record(TokenUsageEntity.serializer(), it) }
        writer.endArray()

        return EtaModuleSummary(
            projectCount = projects.size,
            conversationCount = conversationCount,
            messageCount = messageCount,
            providerCount = providers.size,
            characterCount = roleplay?.characters?.size ?: 0,
            taskCount = tasks.size,
            mcpCount = mcpServers.size,
            skillCount = skills.size,
            runtimeCount = archived.size + results.size + inFlight.size,
            tokenUsageCount = tokenUsage.size,
            skippedTextCount = skippedTextCount,
            strippedImageCount = strippedImageCount,
        )
    }

    private suspend fun exportFiles(
        context: Context,
        selection: EtaModuleSelection,
        zip: ZipOutputStream,
        summary: EtaModuleSummary,
    ): EtaModuleSummary {
        val dataDir = context.dataDir
        var fileCount = summary.fileCount
        var fileBytes = summary.fileBytes
        for (unit in selectedModuleFileUnits(selection)) {
            for (root in unit.roots) {
                val source = File(dataDir, root.sourceRelative)
                if (root.directory) {
                    if (!source.isDirectory) continue
                    val files = source.walkTopDown().filter { it.isFile }
                    for (file in files) {
                        currentCoroutineContext().ensureActive()
                        val relative = file.relativeTo(source).invariantSeparatorsPath
                        val written = writeFileEntry(zip, file, moduleFileEntryPath(unit.id, root, relative))
                        if (written >= 0) {
                            fileCount++
                            fileBytes += written
                        }
                    }
                } else {
                    if (!source.isFile) continue
                    val written = writeFileEntry(zip, source, moduleFileEntryPath(unit.id, root, source.name))
                    if (written >= 0) {
                        fileCount++
                        fileBytes += written
                    }
                }
            }
        }
        return summary.copy(fileCount = fileCount, fileBytes = fileBytes)
    }

    private fun writeFileEntry(zip: ZipOutputStream, file: File, entry: String): Long {
        val input = runCatching { file.inputStream() }.getOrNull() ?: return -1L
        return input.use { stream ->
            try {
                zip.putNextEntry(ZipEntry(entry).apply { time = file.lastModified() })
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 4)
                var total = 0L
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    zip.write(buffer, 0, count)
                    total += count
                }
                zip.closeEntry()
                total
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                AndroidAgentLogger.warn("Module backup skip file: type=${error.safeLogType()}")
                runCatching { zip.closeEntry() }
                -1L
            }
        }
    }

    private suspend fun readManifestFromZip(input: InputStream): EtaModuleManifest {
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory && entry.name == ENTRY_MANIFEST) {
                    val text = readBounded(zip, MANIFEST_MAX_BYTES).toString(Charsets.UTF_8)
                    val manifest = try {
                        json.decodeFromString<EtaModuleManifest>(text)
                    } catch (failure: Exception) {
                        throw EtaBackupException("模块备份清单无效", failure)
                    }
                    if (manifest.format != FORMAT) {
                        throw EtaBackupException("不是 Fta 模块备份包（format=${manifest.format}）")
                    }
                    if (manifest.schemaVersion > SCHEMA_VERSION) {
                        throw EtaBackupException("模块备份版本过新：${manifest.schemaVersion} > $SCHEMA_VERSION")
                    }
                    return manifest
                }
                zip.closeEntry()
            }
        }
        throw EtaBackupException("模块备份包缺少 manifest.json")
    }

    private fun readBounded(input: InputStream, limit: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > limit) throw EtaBackupException("模块备份清单超过大小上限")
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private suspend fun unzipTo(input: InputStream, staging: File) {
        val root = staging.canonicalFile
        var total = 0L
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                val target = File(staging, name).canonicalFile
                if (!target.path.startsWith(root.path + File.separator)) {
                    zip.closeEntry()
                    continue
                }
                target.parentFile?.mkdirs()
                target.outputStream().use { out ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 4)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_BACKUP_BYTES) throw EtaBackupException("模块备份包超过大小上限")
                        out.write(buffer, 0, count)
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun splitDocument(backupFile: File, directory: File): EtaModuleBackupDocument {
        val header = File(directory, "header.json")
        JsonReader(backupFile.reader(Charsets.UTF_8)).use { reader ->
            JsonWriter(header.writer(Charsets.UTF_8).buffered()).use { writer ->
                reader.beginObject()
                writer.beginObject()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    when {
                        name in recordFields -> {
                            if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                                JsonWriter(File(directory, "$name.json").writer(Charsets.UTF_8).buffered())
                                    .use { records -> copyValue(reader, records, 0) }
                            } else {
                                reader.skipValue()
                            }
                        }
                        name in knownFields -> {
                            writer.name(name)
                            copyValue(reader, writer, 0)
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                writer.endObject()
            }
        }
        return header.inputStream().use { json.decodeFromStream<EtaModuleBackupDocument>(it) }
    }

    private fun copyValue(reader: JsonReader, writer: JsonWriter, depth: Int) {
        if (depth > 128) throw EtaBackupException("模块备份中的 JSON 嵌套过深")
        when (reader.peek()) {
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                writer.beginArray()
                while (reader.hasNext()) copyValue(reader, writer, depth + 1)
                reader.endArray()
                writer.endArray()
            }
            JsonToken.BEGIN_OBJECT -> {
                reader.beginObject()
                writer.beginObject()
                while (reader.hasNext()) {
                    writer.name(reader.nextName())
                    copyValue(reader, writer, depth + 1)
                }
                reader.endObject()
                writer.endObject()
            }
            JsonToken.STRING -> writer.value(reader.nextString())
            JsonToken.NUMBER -> writer.value(BigDecimal(reader.nextString()))
            JsonToken.BOOLEAN -> writer.value(reader.nextBoolean())
            JsonToken.NULL -> {
                reader.nextNull()
                writer.nullValue()
            }
            else -> throw EtaBackupException("模块备份格式无效")
        }
    }

    private suspend inline fun <reified T> readRecords(
        directory: File,
        field: String,
        crossinline action: suspend (T) -> Unit,
    ) {
        val file = File(directory, "$field.json")
        if (!file.isFile) return
        file.inputStream().buffered().use { input ->
            for (row in json.decodeToSequence<T>(input, DecodeSequenceMode.ARRAY_WRAPPED)) {
                currentCoroutineContext().ensureActive()
                action(row)
            }
        }
    }

    private suspend fun restore(
        context: Context,
        staging: File,
        parsedDir: File,
        document: EtaModuleBackupDocument,
        selection: EtaModuleSelection,
        overwrite: Boolean,
        onCommitted: () -> Unit,
    ): EtaModuleSummary {
        val database = EtaDatabase.get(context)
        CharacterRepository.initialize(context)
        AgentMemoryRepository.init(context)
        val warnings = mutableListOf<String>()
        val oauthProviderIds = mutableSetOf<String>()
        val restoredProviderIds = mutableSetOf<String>()
        var avatarPaths = emptyMap<String, String>()
        if (selection.roleplay) {
            document.roleplay?.let { roleplay ->
                avatarPaths = CharacterBackupTransfer.restoreAssets(context, roleplay)
            }
        }
        val localCatalogRevision = SettingsDataStore.officialModelCatalogRevision()
        val restoredProjectIds = if (selection.projectIds.isNotEmpty()) {
            document.projects
                .filter { it.id.isNotBlank() && it.id in selection.projectIds }
                .mapTo(mutableSetOf()) { it.id }
        } else {
            emptySet()
        }

        var projectCount = 0
        var conversationCount = 0
        var messageCount = 0
        var providerCount = 0
        var characterCount = 0
        var taskCount = 0
        var mcpCount = 0
        var skillCount = 0
        var runtimeCount = 0
        var tokenUsageCount = 0
        var pendingRestart = false
        var summary = EtaModuleSummary()

        val cancellation = currentCoroutineContext()
        withContext(NonCancellable) {
            try {
                database.withTransaction {
                    cancellation.ensureActive()
                    val projectDao = database.projectDao()
                    if (restoredProjectIds.isNotEmpty()) {
                        document.projects.filter { it.id in restoredProjectIds }.forEach { project ->
                            projectDao.upsert(project)
                            projectCount++
                        }
                    }

                    val dao = database.conversationDao()
                    val localIds = dao.conversationIdentities().mapTo(mutableSetOf()) { it.id }
                    val incoming = mutableListOf<ConversationEntity>()
                    readRecords<ConversationEntity>(parsedDir, "conversations") { row ->
                        if (row.id.isBlank()) return@readRecords
                        val inProject = row.projectId != null && row.projectId in restoredProjectIds
                        val isUngrouped = row.projectId == null && selection.ungrouped
                        if (!inProject && !isUngrouped) return@readRecords
                        incoming += row
                    }
                    val mergePlan = planConversationMerge(
                        localIds = localIds,
                        incomingIds = incoming.mapTo(mutableSetOf()) { it.id },
                        overwrite = overwrite,
                    )
                    if (mergePlan.skippedIds.isNotEmpty()) {
                        warnings += "${mergePlan.skippedIds.size} 个会话已存在，按「不覆盖」跳过"
                    }
                    for (row in incoming) {
                        if (row.id in mergePlan.skippedIds) continue
                        val sanitized = row.copy(
                            categoryId = null,
                            projectId = row.projectId?.takeIf { it in restoredProjectIds },
                        )
                        if (row.id in mergePlan.replacedIds) {
                            dao.deleteMessagesByConversation(row.id)
                            dao.deleteCheckpointsByConversation(row.id)
                        }
                        dao.insertConversations(
                            listOf(CharacterBackupTransfer.remapConversation(sanitized, avatarPaths)),
                        )
                        conversationCount++
                    }

                    val writableIds = mergePlan.writableIds
                    val seenMessageIds = mutableSetOf<String>()
                    val positionCache = mutableMapOf<String, MutableSet<Int>>()
                    val messageBuffer = ArrayList<ConversationMessageEntity>(RESTORE_MESSAGE_BATCH)
                    readRecords<ConversationMessageEntity>(parsedDir, "messages") { row ->
                        if (row.conversationId !in writableIds) return@readRecords
                        if (row.id.isBlank() || !seenMessageIds.add(row.id)) return@readRecords
                        val positions = positionCache.getOrPut(row.conversationId) {
                            loadMessagePositions(dao, row.conversationId)
                        }
                        val adjusted = if (positions.add(row.sortIndex)) {
                            row
                        } else {
                            var next = (positions.maxOrNull() ?: -1) + 1
                            while (!positions.add(next)) next++
                            row.copy(sortIndex = next)
                        }
                        messageBuffer += adjusted
                        messageCount++
                        if (messageBuffer.size >= RESTORE_MESSAGE_BATCH) {
                            dao.insertMessages(messageBuffer.toList())
                            messageBuffer.clear()
                        }
                    }
                    if (messageBuffer.isNotEmpty()) {
                        dao.insertMessages(messageBuffer.toList())
                        messageBuffer.clear()
                    }

                    val clearedCheckpoints = mutableSetOf<String>()
                    readRecords<ConversationContextCheckpointEntity>(parsedDir, "contextCheckpoints") { row ->
                        if (row.conversationId !in writableIds) return@readRecords
                        if (clearedCheckpoints.add(row.conversationId)) {
                            dao.deleteCheckpointsByConversation(row.conversationId)
                        }
                        dao.insertContextCheckpoints(listOf(row))
                    }

                    if (selection.providers) {
                        val providerDao = database.providerDao()
                        readRecords<EtaBackupProvider>(parsedDir, "providers") { seed ->
                            val provider = seed.provider
                            if (provider.id.isBlank()) return@readRecords
                            if (ProviderAuthModes.isOAuth(provider.authMode)) {
                                oauthProviderIds += provider.id
                                providerDao.upsertProvider(
                                    provider.copy(
                                        authMode = ProviderAuthModes.API_KEY,
                                        apiKey = "",
                                        isEnabled = false,
                                    ),
                                )
                            } else {
                                providerDao.upsertProvider(provider.withoutOAuthSecrets())
                            }
                            providerDao.deleteModelsForProvider(provider.id)
                            if (seed.models.isNotEmpty()) providerDao.upsertModels(seed.models)
                            restoredProviderIds += provider.id
                            providerCount++
                        }
                    }

                    if (selection.roleplay) {
                        document.roleplay?.let { roleplay ->
                            val characterDao = database.characterDao()
                            roleplay.characters.forEach { character ->
                                characterDao.upsertCharacter(character.copy(avatarPath = avatarPaths[character.id]))
                                characterCount++
                            }
                            roleplay.persona?.let { characterDao.upsertPersona(it) }
                        }
                    }

                    if (selection.skills) {
                        val skillDao = database.skillDao()
                        readRecords<SkillRegistryEntity>(parsedDir, "skills") { row ->
                            if (row.skillId.isBlank()) return@readRecords
                            skillDao.upsertRegistryEntry(row)
                            skillCount++
                        }
                    }

                    if (selection.mcp) {
                        val mcpDao = database.mcpServerDao()
                        readRecords<McpServerEntity>(parsedDir, "mcpServers") { row ->
                            if (row.id.isBlank()) return@readRecords
                            val sanitized = if (selection.credentials) {
                                row
                            } else {
                                // 凭据不在包里：未勾选 credentials 时恢复的服务器先停用。
                                row.copy(enabled = false, toolsJson = "[]")
                            }
                            if (mcpDao.serverRowById(row.id) == null) {
                                mcpDao.insert(sanitized)
                            } else {
                                mcpDao.update(sanitized)
                            }
                            mcpCount++
                        }
                    }

                    if (selection.scheduled) {
                        val scheduledDao = database.scheduledTaskDao()
                        readRecords<ScheduledTaskEntity>(parsedDir, "scheduledTasks") { row ->
                            if (row.id.isBlank()) return@readRecords
                            scheduledDao.upsertTask(row)
                            taskCount++
                        }
                        readRecords<ScheduledTaskRunEntity>(parsedDir, "scheduledTaskRuns") { row ->
                            if (row.id.isBlank()) return@readRecords
                            if (scheduledDao.getRun(row.id) == null) scheduledDao.upsertRun(row)
                        }
                    }

                    if (selection.runtime) {
                        val runtimeDao = database.runtimeRunDao()
                        readRecords<RuntimeResultEntity>(parsedDir, "runtimeResults") { row ->
                            if (row.runId.isBlank()) return@readRecords
                            runtimeDao.upsertRuntimeResult(row)
                            runtimeCount++
                        }
                        readRecords<RuntimeArchiveRunEntity>(parsedDir, "runtimeArchiveRuns") { row ->
                            if (row.archiveRunId.isBlank()) return@readRecords
                            runtimeDao.upsertArchivedRun(row)
                            runtimeCount++
                        }
                        readRecords<RuntimeArchiveEventEntity>(parsedDir, "runtimeArchiveEvents") { row ->
                            if (row.archiveRunId.isBlank()) return@readRecords
                            runtimeDao.insertArchivedEventRow(row)
                        }
                        readRecords<RuntimeInFlightRunEntity>(parsedDir, "runtimeInFlightRuns") { row ->
                            if (row.runId.isBlank()) return@readRecords
                            runtimeDao.upsertInFlightRun(row)
                            runtimeCount++
                        }
                        readRecords<RuntimeInFlightEventEntity>(parsedDir, "runtimeInFlightEvents") { row ->
                            if (row.runId.isBlank()) return@readRecords
                            runtimeDao.insertInFlightEvent(row)
                        }
                    }

                    if (selection.tokenUsage) {
                        val tokenDao = database.tokenUsageDao()
                        readRecords<TokenUsageEntity>(parsedDir, "tokenUsage") { row ->
                            if (row.entryKey.isBlank()) return@readRecords
                            tokenDao.insertIgnore(row)
                            tokenUsageCount++
                        }
                    }
                }

                val filesSummary = restoreFiles(context, staging, selection, overwrite) {
                    pendingRestart = true
                }

                if (selection.settings) applyModuleSettings(document)
                if (selection.memory) AgentMemoryRepository.replaceAll(document.memoryMd)
                if (selection.roleplay) {
                    document.roleplay?.let { roleplay -> CharacterBackupTransfer.restoreMemories(context, roleplay) }
                }
                if (selection.providers) {
                    val localSettings = SettingsDataStore.settings()
                    val incomingProvider = document.selectedProviderId
                    if (localSettings.selectedProviderId.isNullOrBlank() ||
                        (incomingProvider != null && incomingProvider in restoredProviderIds)
                    ) {
                        SettingsDataStore.setSelection(incomingProvider, document.selectedModelId)
                    }
                    SettingsDataStore.setOfficialModelCatalogRevision(
                        maxOf(localCatalogRevision, document.catalogRevision),
                    )
                    ProviderRepository.ensureBuiltInsMerged()
                    ProviderRepository.repairSelection()
                }
                summary = EtaModuleSummary(
                    projectCount = projectCount,
                    conversationCount = conversationCount,
                    messageCount = messageCount,
                    providerCount = providerCount,
                    characterCount = characterCount,
                    taskCount = taskCount,
                    mcpCount = mcpCount,
                    skillCount = skillCount,
                    runtimeCount = runtimeCount,
                    tokenUsageCount = tokenUsageCount,
                    fileCount = filesSummary.fileCount,
                    fileBytes = filesSummary.fileBytes,
                    warnings = warnings,
                    pendingRestart = pendingRestart,
                )
                onCommitted()
                oauthProviderIds.forEach { ProviderCredentialRepository.forget(it) }
                if (selection.scheduled) ScheduledTaskAlarmScheduler.syncNextAlarm(context)
            } catch (failure: Throwable) {
                if (avatarPaths.isNotEmpty()) CharacterBackupTransfer.discardAssets(avatarPaths, failure)
                throw failure
            }
        }
        return summary
    }

    private suspend fun restoreFiles(
        context: Context,
        staging: File,
        selection: EtaModuleSelection,
        overwrite: Boolean,
        onRestartRequired: () -> Unit,
    ): EtaModuleSummary {
        val dataDir = context.dataDir
        var fileCount = 0
        var fileBytes = 0L
        for (unit in selectedModuleFileUnits(selection)) {
            val unitDir = File(staging, "$FILES_PREFIX/${unit.id}")
            if (!unitDir.isDirectory) continue
            val files = unitDir.walkTopDown().filter { it.isFile }.toList()
            for (file in files) {
                currentCoroutineContext().ensureActive()
                val relative = file.relativeTo(unitDir).invariantSeparatorsPath
                val targetRelative = moduleFileTargetRelativePath(unit.id, relative) ?: continue
                val target = File(dataDir, targetRelative)
                if (target.exists() && !overwrite) continue
                target.parentFile?.mkdirs()
                val input = runCatching { file.inputStream() }.getOrNull() ?: continue
                input.use { stream -> target.outputStream().use { out -> stream.copyTo(out) } }
                fileBytes += file.length()
                fileCount++
                if (unit.requiresRestart) onRestartRequired()
            }
        }
        return EtaModuleSummary(fileCount = fileCount, fileBytes = fileBytes)
    }

    private suspend fun applyModuleSettings(document: EtaModuleBackupDocument) {
        document.speechSettings?.let { SettingsDataStore.setSpeechSettings(it) }
        document.assistantOverlaySettings?.let { SettingsDataStore.setAssistantOverlaySettings(it) }
        document.conversationTitleSettings?.let { SettingsDataStore.setConversationTitleSettings(it) }
        document.webToolsSettings?.let { SettingsDataStore.setWebToolsSettings(it) }
        document.imageGenSettings?.let { SettingsDataStore.setImageGenSettings(it) }
        document.subagentSettings?.let { SettingsDataStore.setSubagentSettings(it) }
        document.appearanceSettings?.let { SettingsDataStore.setAppearanceSettings(it) }
    }

    private suspend fun loadMessagePositions(dao: ConversationDao, conversationId: String): MutableSet<Int> {
        val positions = mutableSetOf<Int>()
        var offset = 0
        while (true) {
            val page = dao.messagesByConversationPage(conversationId, MESSAGE_PAGE_SIZE, offset)
            page.forEach { positions += it.sortIndex }
            if (page.size < MESSAGE_PAGE_SIZE) return positions
            offset += page.size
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

    private fun deleteRecursively(directory: File) {
        if (directory.exists() && !directory.deleteRecursively()) {
            AndroidAgentLogger.warn("Module backup cleanup failed: type=IOException")
        }
    }

    // ---- UI helper：项目选项 / 单元选项 / 包内单元判定 ----

    /** 9 个带布尔开关的逻辑单元（不含 projects / ungrouped，也不含 12 个文件单元）。 */
    private val logicalUnitIds = listOf(
        "providers",
        "roleplay",
        "memory",
        "skills",
        "mcp",
        "scheduled",
        "settings",
        "runtime",
        "tokenUsage",
    )

    /**
     * 23 个全局单元：projects / ungrouped + 9 个逻辑单元 + 12 个文件单元。
     * defaultChecked 取 [EtaModuleSelection.defaults]；credentials 标敏感。
     */
    suspend fun unitOptions(): List<EtaModuleUnitOption> {
        val defaults = EtaModuleSelection.defaults()
        val options = mutableListOf<EtaModuleUnitOption>()
        options += EtaModuleUnitOption("projects", defaults.projectIds.isNotEmpty(), false)
        options += EtaModuleUnitOption("ungrouped", defaults.ungrouped, false)
        logicalUnitIds.forEach { unitId ->
            options += EtaModuleUnitOption(
                unitId = unitId,
                defaultChecked = defaults.isUnitSelected(unitId),
                sensitive = unitId == "credentials",
            )
        }
        moduleFileUnits().forEach { unit ->
            options += EtaModuleUnitOption(
                unitId = unit.id,
                defaultChecked = defaults.isFileUnitSelected(unit.id),
                sensitive = unit.id == "credentials",
            )
        }
        return options
    }

    /** 项目可选项：项目 id / 名称 / 该项目下会话数。 */
    suspend fun projectOptions(context: Context): List<EtaModuleProjectOption> = withContext(Dispatchers.IO) {
        val database = EtaDatabase.get(context.applicationContext)
        val conversationDao = database.conversationDao()
        database.projectDao().projects().map { project ->
            EtaModuleProjectOption(
                id = project.id,
                name = project.name,
                conversationCount = runCatching { conversationDao.conversationCountByProject(project.id) }
                    .getOrDefault(0),
            )
        }
    }

    /**
     * 包内非空单元 id（按固定顺序）。
     * 逻辑单元要求 selection 勾选且有计数；settings / memory / ungrouped 无计数，只看 selection。
     * 文件单元按 selection 判定（manifest 不记录逐单元文件数）。
     */
    fun presentUnits(info: EtaModuleBackupInfo): List<String> {
        val selection = info.selection
        val counts = info.counts
        val units = mutableListOf<String>()
        if (selection.projectIds.isNotEmpty() || counts.projectCount > 0 || counts.conversationCount > 0) {
            units += "projects"
        }
        if (selection.ungrouped) units += "ungrouped"
        if (selection.providers && counts.providerCount > 0) units += "providers"
        if (selection.roleplay && counts.characterCount > 0) units += "roleplay"
        if (selection.memory) units += "memory"
        if (selection.skills && counts.skillCount > 0) units += "skills"
        if (selection.mcp && counts.mcpCount > 0) units += "mcp"
        if (selection.scheduled && counts.taskCount > 0) units += "scheduled"
        if (selection.settings) units += "settings"
        if (selection.runtime && counts.runtimeCount > 0) units += "runtime"
        if (selection.tokenUsage && counts.tokenUsageCount > 0) units += "tokenUsage"
        moduleFileUnits().forEach { unit ->
            if (selection.isFileUnitSelected(unit.id)) units += unit.id
        }
        return units
    }
}
