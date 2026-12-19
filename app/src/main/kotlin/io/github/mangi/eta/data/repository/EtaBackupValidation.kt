package io.github.mangi.eta.data.repository

import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.db.ConversationStateEntity
import io.github.mangi.eta.data.model.ProviderAuthModes

/**
 * 校验结果：既是给 UI 看的摘要，也是恢复阶段「哪些可以安全跳过 / 自动修复」的清单。
 *
 * 设计原则：只有**结构性**问题才拒绝整包（format、版本、会话 ID 重复等）；
 * 内容层面的瑕疵（悬空模型、消息序号冲突、重复 ID、孤儿消息、超长记忆）
 * 一律降级为「跳过 + 记录警告」，让用户至少能拿回其余数据。
 */
internal data class EtaBackupPlan(
    val summary: EtaBackupSummary,
    val warnings: List<String>,
    val conversationIds: Set<String>,
    /** 每个会话已占用的最大 sortIndex，恢复时冲突项从 max+1 往后排。 */
    val nextSortIndex: Map<String, Int>,
    /** 认证方式不受支持、恢复时会被跳过的 provider。 */
    val skippedProviderIds: Set<String>,
    /** 超过上限、恢复时会被截断的 MEMORY.md。 */
    val memoryMd: String,
    /** 需要写入修剪后 revisionsJson 的会话（键为会话 ID）。 */
    val prunedRevisions: Map<String, String> = emptyMap(),
    /** 备份里可恢复的项目 ID；不在其中的会话 projectId 恢复时清空。 */
    val projectIds: Set<String> = emptySet(),
)

internal object EtaBackupValidation {
    /** MEMORY.md 允许的上限；超出截断而不是整包拒绝。 */
    const val MEMORY_LIMIT_BYTES = 4 * 1024 * 1024

    suspend fun validate(staged: EtaBackupJsonStreams.StagedDocument): EtaBackupPlan {
        val header = staged.header
        val warnings = mutableListOf<String>()
        val skippedProviders = validateHeader(header, warnings)
        val conversationIds = mutableSetOf<String>()
        val revisionConversationIds = mutableSetOf<String>()
        val bindingIds = mutableSetOf<String>()
        val projectIds = linkedSetOf<String>()
        val duplicateProjectIds = mutableSetOf<String>()
        header.projects.forEach { project ->
            if (project.id.isNotBlank() && !projectIds.add(project.id)) duplicateProjectIds += project.id
        }
        if (duplicateProjectIds.isNotEmpty()) {
            warnings += "${duplicateProjectIds.size} 个项目 ID 重复，恢复时只保留最后一个"
        }
        var orphanProjectConversationCount = 0
        try {
            staged.conversations { row ->
                if (row.projectId != null && row.projectId !in projectIds) orphanProjectConversationCount++
                if (row.id.isBlank() || !conversationIds.add(row.id)) {
                    throw EtaBackupException(
                        AppStrings.get(
                            R.string.backup_err_invalid_conversation_id,
                            "备份中的会话存在重复或无效 ID",
                        ),
                    )
                }
                if (row.revisionsJson.isNotBlank()) revisionConversationIds += row.id
                CharacterBackupTransfer.validateBindings(listOf(row)).forEach { bindingIds += it.characterId }
            }
            if (orphanProjectConversationCount > 0) {
                warnings += "$orphanProjectConversationCount 个会话所属项目不在备份中，恢复后归入未分组"
            }
            if (header.conversationState != null && header.conversationState.selectedConversationId !in conversationIds) {
                // 选中会话丢了不影响数据本身，退化为不选中即可。
                warnings += "备份中记录的当前会话已不存在，恢复后不自动打开任何会话"
            }
            val messageIds = mutableSetOf<String>()
            val messagePositions = mutableSetOf<Pair<String, Int>>()
            val revisionMessageTypes = mutableMapOf<String, MutableMap<String, String>>()
            val nextSortIndex = mutableMapOf<String, Int>()
            var messageCount = 0
            var duplicateIdCount = 0
            var duplicateOrderCount = 0
            var orphanMessageCount = 0
            staged.messages { row ->
                if (row.conversationId !in conversationIds) {
                    orphanMessageCount++
                    return@messages
                }
                if (row.id.isBlank() || !messageIds.add(row.id)) {
                    duplicateIdCount++
                    return@messages
                }
                if (!messagePositions.add(row.conversationId to row.sortIndex)) {
                    duplicateOrderCount++
                }
                nextSortIndex[row.conversationId] =
                    maxOf(nextSortIndex[row.conversationId] ?: 0, row.sortIndex + 1)
                if (row.conversationId in revisionConversationIds) {
                    revisionMessageTypes.getOrPut(row.conversationId) { mutableMapOf() }[row.id] = row.type
                }
                messageCount++
            }
            if (orphanMessageCount > 0) warnings += "$orphanMessageCount 条消息找不到所属会话，恢复时跳过"
            if (duplicateIdCount > 0) warnings += "$duplicateIdCount 条消息 ID 重复，恢复时只保留第一条"
            if (duplicateOrderCount > 0) warnings += "$duplicateOrderCount 条消息序号冲突，恢复时自动顺延重排"
            val prunedRevisions = mutableMapOf<String, String>()
            staged.conversations { row ->
                val types = revisionMessageTypes[row.id].orEmpty()
                // 库里存在指向已删除消息的悬空关联，直接校验会 require 失败并拒绝整包，
                // 这里先修剪，再按修剪后的内容校验。
                val (pruned, removed) = CharacterBackupTransfer.pruneRevisions(row.revisionsJson, types)
                if (removed > 0) {
                    prunedRevisions[row.id] = pruned
                    warnings += "会话「${row.title}」有 $removed 条正文关联指向已删除的消息，恢复时已修剪"
                }
                CharacterBackupTransfer.validateRevisions(row.copy(revisionsJson = pruned), types)
            }
            var duplicateCheckpointCount = 0
            var orphanCheckpointCount = 0
            val checkpointConversations = mutableSetOf<String>()
            staged.checkpoints { row ->
                if (row.conversationId !in conversationIds) {
                    orphanCheckpointCount++
                    return@checkpoints
                }
                if (!checkpointConversations.add(row.conversationId)) duplicateCheckpointCount++
            }
            if (orphanCheckpointCount > 0) warnings += "$orphanCheckpointCount 条上下文检查点找不到所属会话，恢复时跳过"
            if (duplicateCheckpointCount > 0) warnings += "$duplicateCheckpointCount 条上下文检查点重复，恢复时只保留最后一条"
            header.roleplay?.let { CharacterBackupTransfer.validate(it, bindingIds) }

            val memory = clampMemory(header.memoryMd, warnings)
            val summary = EtaBackupSummary(
                providerCount = header.providers.size - skippedProviders.size,
                modelCount = header.providers.filterNot { it.provider.id in skippedProviders }
                    .sumOf { it.models.size },
                conversationCount = conversationIds.size,
                messageCount = messageCount,
                memoryBytes = memory.toByteArray(Charsets.UTF_8).size,
                characterCount = header.roleplay?.characters?.size ?: 0,
                projectCount = projectIds.size,
                droppedFields = staged.unknownFields,
                warnings = warnings.toList(),
            )
            return EtaBackupPlan(
                summary = summary,
                warnings = warnings.toList(),
                conversationIds = conversationIds,
                nextSortIndex = nextSortIndex,
                skippedProviderIds = skippedProviders,
                memoryMd = memory,
                prunedRevisions = prunedRevisions,
                projectIds = projectIds,
            )
        } catch (failure: IllegalArgumentException) {
            if (failure is EtaBackupException) throw failure
            throw EtaBackupException(
                AppStrings.get(
                    R.string.backup_err_invalid_records_or_characters,
                    "备份中的记录或角色数据无效",
                ),
                failure,
            )
        }
    }

    /** 超长记忆按 UTF-8 字节截断到上限，避免整包被一条记忆拖死。 */
    private fun clampMemory(memory: String, warnings: MutableList<String>): String {
        val bytes = memory.toByteArray(Charsets.UTF_8)
        if (bytes.size <= MEMORY_LIMIT_BYTES) return memory
        // 二分找最长合法前缀：按字符边界截断，不会切坏多字节字符。
        var low = 0
        var high = memory.length
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (memory.substring(0, mid).toByteArray(Charsets.UTF_8).size <= MEMORY_LIMIT_BYTES) {
                low = mid
            } else {
                high = mid - 1
            }
        }
        warnings += "MEMORY.md 超过 ${MEMORY_LIMIT_BYTES / (1024 * 1024)} MiB，恢复时已截断"
        return memory.substring(0, low)
    }

    /**
     * 头部校验。返回「认证方式不受支持、恢复时要跳过」的 provider ID。
     *
     * 只保留会破坏数据库一致性的结构性检查；其余降级为警告。
     */
    private fun validateHeader(document: EtaBackupDocument, warnings: MutableList<String>): Set<String> {
        if (document.format != EtaBackupDocument.FORMAT) {
            throw EtaBackupException(
                AppStrings.get(R.string.backup_err_not_eta_backup, "这不是 Fta 备份文件"),
            )
        }
        if (document.schemaVersion !in 1..EtaBackupDocument.SCHEMA_VERSION) {
            val message = if (document.schemaVersion > EtaBackupDocument.SCHEMA_VERSION) {
                "备份来自更新的 Fta 版本（v${document.schemaVersion}），当前最高支持 v${EtaBackupDocument.SCHEMA_VERSION}，请先升级 App"
            } else {
                "不支持的 Fta 备份版本：${document.schemaVersion}"
            }
            throw EtaBackupException(message)
        }
        if (document.catalogRevision < 0) {
            throw EtaBackupException(
                AppStrings.get(R.string.backup_err_invalid_catalog_revision, "备份中的模型目录版本无效"),
            )
        }
        val providerIds = document.providers.map { it.provider.id }
        if (providerIds.size != providerIds.toSet().size || providerIds.any(String::isBlank)) {
            throw EtaBackupException(
                AppStrings.get(R.string.backup_err_invalid_provider_id, "备份中的模型提供商存在重复或无效 ID"),
            )
        }
        val skipped = mutableSetOf<String>()
        val modelIds = mutableListOf<Pair<String, String>>()
        document.providers.forEach { provider ->
            val entity = provider.provider
            if (entity.authMode != ProviderAuthModes.API_KEY && !ProviderAuthModes.isOAuth(entity.authMode)) {
                skipped += entity.id
                warnings += "服务商「${entity.name}」的认证方式（${entity.authMode}）不受支持，已跳过"
                return@forEach
            }
            val ids = provider.models.map { it.id }
            if (ids.size != ids.toSet().size || ids.any(String::isBlank)) {
                throw EtaBackupException(
                    AppStrings.get(R.string.backup_err_invalid_model_id, "备份中的模型存在重复或无效 ID"),
                )
            }
            if (provider.models.any { it.providerId != entity.id }) {
                throw EtaBackupException(
                    AppStrings.get(R.string.backup_err_model_provider_mismatch, "备份中的模型与提供商不匹配"),
                )
            }
            provider.models.forEach { modelIds += it.id to entity.id }
        }
        if (modelIds.size != modelIds.map { it.first }.toSet().size) {
            throw EtaBackupException(
                AppStrings.get(R.string.backup_err_duplicate_model_id, "备份中的模型 ID 重复"),
            )
        }
        val selectableProviders = providerIds.filterNot { it in skipped }.toSet()
        val selectedProviderId = document.selectedProviderId?.takeIf { it in selectableProviders }
        if (document.selectedProviderId != null && selectedProviderId == null) {
            warnings += "备份中选中的服务商不可用，恢复后使用默认服务商"
        }
        val selectedModel = document.selectedModelId?.let { id -> modelIds.firstOrNull { it.first == id } }
        if (document.selectedModelId != null && selectedModel == null) {
            warnings += "备份中选中的模型不存在，恢复后使用默认模型"
        } else if (selectedModel != null && selectedModel.second != selectedProviderId) {
            warnings += "备份中选中的模型与服务商不匹配，恢复后使用默认模型"
        }
        if (document.conversationState != null &&
            document.conversationState.id != ConversationStateEntity.SINGLETON_ID
        ) {
            throw EtaBackupException(
                AppStrings.get(R.string.backup_err_invalid_conversation_state, "备份中的会话状态无效"),
            )
        }
        return skipped
    }
}
