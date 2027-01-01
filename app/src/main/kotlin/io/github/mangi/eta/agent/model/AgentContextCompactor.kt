package io.github.mangi.eta.agent.model

import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.AgentTokenUsage
import io.github.mangi.eta.core.AppStrings
import org.json.JSONArray
import org.json.JSONObject
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.provider.AgentModelFailure
import io.github.mangi.eta.agent.model.provider.AgentModelRetry
import io.github.mangi.eta.agent.model.provider.AgentProviderClient
import io.github.mangi.eta.agent.model.provider.anthropic.AnthropicEphemeralState

/** 只在完整工具交换之间生成候选摘要；全部验证通过后由会话一次性提交。 */
internal class AgentContextCompactor(
    private val config: AgentModelClient.ModelConfig,
    private val provider: AgentProviderClient,
    private val controller: AgentRunController,
    private val roleplay: Boolean = false,
    private val mainTools: JSONArray? = null,
    private val mainSessionId: String? = null,
    private val mainToolResultImages: Map<String, List<AgentModelClient.ModelImage>> = emptyMap(),
    private val messageProjector: ((JSONArray) -> JSONArray)? = null,
    private val enableCacheReuse: Boolean = false,
    private val summaryRetry: AgentModelRetry = AgentContextSummarizer.defaultRetry(),
) {
    data class CompactionOutcome(
        val messages: JSONArray,
        val archiveId: String,
        val coveredUserTurns: Int,
        val summaryText: String,
        val usage: AgentTokenUsage?,
        val llmMs: Long,
    )

    private data class SplitPlan(
        val end: Int,
        val protectedUser: AgentMessage?,
        val hasRetainedTail: Boolean,
    )

    fun compact(
        messages: JSONArray,
        systemCount: Int,
        sensitiveIds: Set<String>,
        retainRecentTail: Boolean = true,
    ): JSONArray = compactWithOutcome(messages, systemCount, sensitiveIds, retainRecentTail).messages

    fun compactWithOutcome(
        messages: JSONArray,
        systemCount: Int,
        sensitiveIds: Set<String>,
        retainRecentTail: Boolean = true,
    ): CompactionOutcome {
        controller.throwIfCancelled()
        if (SignedToolContext.hasPendingResponse(messages)) {
            throw SignedToolContext.compactionFailure(messages)
        }
        val typedMessages = AgentMessageCodecCompat.fromJsonArray(messages)
        val history: List<AgentMessage> = typedMessages.drop(systemCount)
        val plan = selectSplitPlan(history, retainRecentTail)
        val end = plan.end
        val protectedUser: AgentMessage? = plan.protectedUser
        val foldedSlice = history.take(end)
        val source = JSONArray().also { array ->
            foldedSlice.filterNot { it === protectedUser }.forEach { message ->
                array.put(AgentMessageCodecCompat.toJsonObject(message))
            }
        }
        val durable = AgentConversationCodec.transcript(source, 0, sensitiveIds)
        if (durable.isEmpty()) {
            throw failure(
                "CONTEXT_NOT_COMPACTABLE",
                AppStrings.get(R.string.compactor_err_no_history, "没有可压缩的历史内容。"),
            )
        }
        val safe = durable.map { message ->
            val content = AgentConversationCodec.toJsonObject(message).opt("content")
            val text = if (content is JSONArray) buildString {
                for (index in 0 until content.length()) {
                    val part = content.optJSONObject(index) ?: continue
                    if (part.optString("type") in setOf("text", "input_text")) append(part.optString("text"))
                    else append("[图片观察已省略]")
                }
            } else message.content
            message.copy(content = text, contentJson = "", reasoningContent = "")
        }

        // 沿用当前会话前缀与工具目录发起摘要请求以复用缓存；不投影屏幕上下文与待消费截图。
        val mainPrefixMessages = if (enableCacheReuse) {
            val rawPrefix = JSONArray()
            for (index in 0 until systemCount) {
                rawPrefix.put(JSONObject(AgentMessageCodecCompat.toJsonObject(typedMessages[index]).toString()).apply {
                    remove("_eta_assistant_screen_context")
                })
            }
            for (index in 0 until end) {
                val item = history[index]
                if (isObservation(item)) continue
                rawPrefix.put(JSONObject(legacyJson(item).toString()).apply {
                    remove("_eta_assistant_screen_context")
                })
            }
            messageProjector?.invoke(rawPrefix) ?: rawPrefix
        } else {
            null
        }

        val prefixToolResultImages = if (mainPrefixMessages != null && mainToolResultImages.isNotEmpty()) {
            val activeKeys = hashSetOf<String>()
            AgentMessageCodecCompat.fromJsonArray(mainPrefixMessages)
                .filterIsInstance<AgentMessage.ToolResult>()
                .forEach { msg ->
                    if (msg.toolCallId.isNotBlank()) activeKeys += msg.toolCallId
                    if (msg.messageId.isNotBlank()) activeKeys += msg.messageId
                }
            mainToolResultImages.filterKeys { it in activeKeys }
        } else {
            emptyMap()
        }

        val summaryResult = AgentContextSummarizer(
            config = config,
            provider = provider,
            controller = controller,
            roleplay = roleplay,
            mainPrefixMessages = mainPrefixMessages,
            mainTools = mainTools,
            mainSessionId = mainSessionId,
            mainToolResultImages = prefixToolResultImages,
            hasProtectedUser = protectedUser != null,
            hasRetainedTail = plan.hasRetainedTail,
            modelRetry = summaryRetry,
        ).summarizeWithUsage(safe)

        val previousSummaries = foldedSlice.filter { isContextSummary(it) }
        val maxExistingArchiveSeq = previousSummaries.maxOfOrNull { item ->
            val rawId = archiveIdOf(item)
            ARCHIVE_ID_REGEX.find(rawId)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        } ?: 0
        val nextArchiveSeq = maxOf(maxExistingArchiveSeq, previousSummaries.size) + 1
        val archiveId = "fold-$nextArchiveSeq"
        val previousCovered = previousSummaries.sumOf { compactedUsersOf(it) }
        val covered = safe.sumOf { it.compactedUserTurns + if (it.role == "user") 1 else 0 }

        val archiveHeader = buildString {
            append("[Fta 上下文摘要 · 归档 ").append(archiveId)
            if (covered > 0) {
                append(" · 覆盖第 1–").append(covered).append(" 轮用户对话")
                if (previousCovered > 0 && covered > previousCovered) {
                    append("（本次新增第 ").append(previousCovered + 1).append("–").append(covered).append(" 轮）")
                }
            }
            append("：以下是此前历史的有损摘要。请据此直接继续执行其中『待解决与下一步』，不要重头再来；缺失步骤不代表未执行。")
            append("如需核对原文细节、完整命令输出、路径、标识或数值，可调用 ")
            append(AgentConversationToolCatalog.READ_HISTORY)
            append(" 按 query 检索或按 message_index 分页展开。]\n")
        }

        val result = mutableListOf<AgentMessage>()
        for (index in 0 until systemCount) result += typedMessages[index]
        result += AgentMessage.Assistant(
            blocks = listOf(AgentAssistantBlock.Text("$archiveHeader${summaryResult.summary}")),
            summaryMeta = AgentCompactionSummaryMeta(
                archiveId = archiveId,
                compactedUserTurns = covered,
                summaryThroughUserTurn = covered + if (protectedUser != null) 1 else 0,
            ),
        )
        protectedUser?.let { result += it }
        history.drop(end).forEach { message ->
            // 新摘要改变了前缀；旧 opaque items 不再代表同一份 Provider 上下文。
            val raw = AgentMessageCodecCompat.toJsonObject(message)
            val withoutResponsesItems = if (ResponsesEphemeralState.outputItems(raw) != null) {
                AgentConversationCodec.toJsonObject(AgentConversationCodec.fromJsonObject(raw))
            } else {
                raw
            }
            val stripped = GeminiEphemeralState.withoutState(
                AnthropicEphemeralState.withoutContentBlocks(withoutResponsesItems),
            )
            result += (AgentMessageCodecCompat.fromJsonObject(stripped) ?: message)
        }
        val resultJson = AgentMessageCodecCompat.toJsonArray(result)
        val beforeChars = messages.toString().length
        val afterChars = resultJson.toString().length
        val minSaving = maxOf(MIN_SAVING_CHARS, beforeChars / 1_000 * MIN_SAVING_PERMILLE)
        if (afterChars >= beforeChars || beforeChars - afterChars < minSaving) {
            throw failure(
                "CONTEXT_NO_REDUCTION",
                AppStrings.get(R.string.compactor_err_no_reduction, "摘要未能缩小上下文，原始上下文已保留。"),
            )
        }
        return CompactionOutcome(
            messages = resultJson,
            archiveId = archiveId,
            coveredUserTurns = covered,
            summaryText = summaryResult.summary,
            usage = summaryResult.usage,
            llmMs = summaryResult.llmMs,
        )
    }

    /**
     * 在保证工具配对闭合与角色交替的前提下选择折叠边界：
     * - 常规压缩优先保留最近一段完整热尾窗（≤ 15% 上下文窗口且 ≤ 20k tokens，且不超过待折叠历史的 40%），
     *   避免把刚刚读取的文件、命令输出和活跃轮次一刀压扁导致模型失忆；
     * - 只有尚未答完的活跃用户请求被切在折叠区间内时才单独抽出来作为 `protectedUser` 保留，
     *   已完整回答完毕的末轮用户消息不再悬空挂在摘要末尾。
     */
    private fun selectSplitPlan(
        history: List<AgentMessage>,
        retainRecentTail: Boolean,
    ): SplitPlan {
        val candidates = (1..history.size).filter { canSplitTyped(history, it) }
        if (candidates.isEmpty()) {
            throw failure(
                "CONTEXT_NOT_COMPACTABLE",
                AppStrings.get(R.string.compactor_err_no_complete_batch, "没有可安全压缩的完整历史批次。"),
            )
        }
        val latestUserIndex = history.indexOfLast {
            legacyRole(it) == "user" && !isObservation(it)
        }
        val lastMessage = history.lastOrNull()
        val lastJson = lastMessage?.let(::legacyJson)
        val latestUserSettled = latestUserIndex >= 0 &&
            lastJson != null &&
            lastJson.optString("role") == "assistant" &&
            AgentConversationCodec.parseToolCalls(lastJson).isEmpty() &&
            history.lastIndex > latestUserIndex

        val maxEnd = candidates.last()
        var chosenEnd = maxEnd
        if (retainRecentTail && candidates.size > 1) {
            val messageSizes = history.map(::estimateMessageChars)
            val totalFoldableChars = messageSizes.take(maxEnd).sum()
            val fixedTailChars = messageSizes.drop(maxEnd).sum()
            val keepTokens = config.knownContextWindow?.let { window ->
                minOf((window * TAIL_WINDOW_RATIO).toInt(), MAX_TAIL_TOKENS)
            } ?: DEFAULT_TAIL_TOKENS
            val maxTailChars = minOf(
                keepTokens * CHARS_PER_TOKEN,
                (totalFoldableChars * MAX_TAIL_FRACTION).toInt(),
            )
            val extraTailBudget = (maxTailChars - fixedTailChars).coerceAtLeast(0)
            if (extraTailBudget > 0) {
                var retainedChars = 0
                var prevSplit = maxEnd
                for (candidateIndex in candidates.lastIndex - 1 downTo 0) {
                    val split = candidates[candidateIndex]
                    for (i in split until prevSplit) {
                        retainedChars += messageSizes[i]
                    }
                    prevSplit = split
                    if (retainedChars > extraTailBudget) break
                    if (!hasCompactableNewContent(history.subList(0, split))) continue
                    val nextMessage = history[split]
                    val nextRole = legacyRole(nextMessage)
                    val nextIsTransient = isObservation(nextMessage)
                    val keepsRoleAlternation = when {
                        nextRole == "user" && !nextIsTransient -> true
                        !latestUserSettled && latestUserIndex in 0 until split &&
                            nextRole == "assistant" -> true
                        else -> false
                    }
                    if (keepsRoleAlternation) {
                        chosenEnd = split
                    }
                }
            }
        }

        // end 退化到 1 意味着只能折掉一条消息：省不出量，还必然触发 NO_REDUCTION 连续失败。
        if (chosenEnd <= 1) {
            throw failure(
                "CONTEXT_NOT_COMPACTABLE",
                AppStrings.get(R.string.compactor_err_no_complete_batch, "没有可安全压缩的完整历史批次。"),
            )
        }

        // 始终保留最近一条用户请求原文（即使已答完）：驱动任务的原始诉求不能只留在有损摘要里，
        // 否则压缩后模型缺少“我在干什么”的锚点。latestUserSettled 仍用于上面的角色交替判断。
        val protectedUser = if (latestUserIndex in 0 until chosenEnd) {
            history[latestUserIndex]
        } else {
            null
        }
        val hasRetainedTail = history.drop(chosenEnd).any { !isObservation(it) }
        return SplitPlan(
            end = chosenEnd,
            protectedUser = protectedUser,
            hasRetainedTail = hasRetainedTail,
        )
    }

    /**
     * 摘要重试耗尽后的降级：不生成摘要，直接丢弃最旧的一段可安全切分历史，只保留尾部与最新用户请求。
     * 返回 null 表示没有安全切分点（调用方保持原文并向上抛错）。
     */
    fun degradeKeepTail(
        messages: JSONArray,
        systemCount: Int,
        retainRatio: Double = DEGRADE_TAIL_RATIO,
    ): JSONArray? {
        val typedMessages = AgentMessageCodecCompat.fromJsonArray(messages)
        val history = typedMessages.drop(systemCount)
        if (history.isEmpty()) return null
        val candidates = (1 until history.size).filter { canSplitTyped(history, it) }
        if (candidates.isEmpty()) return null
        val sizes = history.map(::estimateMessageChars)
        val total = sizes.sum()
        if (total <= 0) return null
        val maxTailChars = (total * retainRatio).toInt().coerceAtLeast(1)
        val latestUserIndex = history.indexOfLast {
            legacyRole(it) == "user" && !isObservation(it)
        }
        val chosen = candidates.lastOrNull { split ->
            val tailChars = sizes.drop(split).sum()
            tailChars in 1..maxTailChars && (latestUserIndex < 0 || latestUserIndex >= split)
        } ?: return null
        val resultJson = AgentMessageCodecCompat.toJsonArray(
            buildList {
                for (index in 0 until systemCount) add(typedMessages[index])
                addAll(history.drop(chosen))
            },
        )
        return if (resultJson.toString().length < messages.toString().length) resultJson else null
    }

    private fun canSplitTyped(history: List<AgentMessage>, end: Int): Boolean {
        if (end <= 0 || end > history.size) return false
        if (history[end - 1] is AgentMessage.User || history.getOrNull(end) is AgentMessage.ToolResult) {
            return false
        }
        // 编排层 handoff_to_executor 等调用的 tool_calls 在持久历史里永远没有配对 tool 消息；
        // 孤儿调用不能参与 open 集，否则切分点从第 1 条之后全部失效，压缩只能退化成重摘要旧摘要。
        val answeredIds = history.asSequence()
            .filterIsInstance<AgentMessage.ToolResult>()
            .mapNotNull { it.toolCallId.takeIf(String::isNotBlank) }
            .toHashSet()
        val open = linkedSetOf<String>()
        history.take(end).forEach { message ->
            (message as? AgentMessage.Assistant)?.toolCalls.orEmpty().forEach { call ->
                if (call.id in answeredIds) open += call.id
            }
            if (message is AgentMessage.ToolResult) open.remove(message.toolCallId)
        }
        return open.isEmpty()
    }

    private fun hasCompactableNewContent(prefix: List<AgentMessage>): Boolean {
        val durable = prefix.filterNot(::isObservation)
        if (durable.isEmpty()) return false
        val summaryCount = durable.count(::isContextSummary)
        val nonSummaryCount = durable.size - summaryCount
        return nonSummaryCount > 0 || summaryCount > 1
    }

    private fun estimateMessageChars(message: AgentMessage): Int =
        AgentConversationCodec.transcript(
            JSONArray().put(AgentMessageCodecCompat.toJsonObject(message)),
            0,
        ).sumOf { AgentConversationCodec.toJsonObject(it).toString().length }

    private fun legacyJson(message: AgentMessage): JSONObject =
        AgentMessageCodecCompat.toJsonObject(message)

    private fun legacyRole(message: AgentMessage): String = legacyJson(message).optString("role")

    private fun isObservation(message: AgentMessage): Boolean =
        legacyJson(message).optBoolean("_eta_observation")

    private fun isContextSummary(message: AgentMessage): Boolean =
        legacyJson(message).optBoolean("_eta_context_summary")

    private fun compactedUsersOf(message: AgentMessage): Int =
        legacyJson(message).optInt("_eta_compacted_users")

    private fun archiveIdOf(message: AgentMessage): String =
        legacyJson(message).optString("_eta_compaction_archive_id")

    companion object {
        private val ARCHIVE_ID_REGEX = Regex("^fold-(\\d+)$")
        private const val TAIL_WINDOW_RATIO = 0.15
        private const val MAX_TAIL_TOKENS = 20_000
        private const val DEFAULT_TAIL_TOKENS = 12_000
        private const val CHARS_PER_TOKEN = 3
        private const val MAX_TAIL_FRACTION = 0.40
        private const val DEGRADE_TAIL_RATIO = 0.40
        // 只省几个字符等于没省，但用比例阈值又会误杀「大历史里省 5%」的有效折叠，故按绝对收益判定。
        private const val MIN_SAVING_CHARS = 4_096
        private const val MIN_SAVING_PERMILLE = 5

        fun canSplit(history: List<JSONObject>, end: Int): Boolean {
            if (end <= 0 || end > history.size) return false
            val last = history[end - 1]
            if (last.optString("role") == "user" || history.getOrNull(end)?.optString("role") == "tool") return false
            // 编排层 handoff_to_executor 等调用的 tool_calls 在持久历史里永远没有配对 tool 消息；
            // 孤儿调用不能参与 open 集，否则切分点从第 1 条之后全部失效，压缩只能退化成重摘要旧摘要。
            val answeredIds = history.asSequence()
                .filter { it.optString("role") == "tool" }
                .mapNotNull { it.optString("tool_call_id").takeIf(String::isNotBlank) }
                .toHashSet()
            val open = linkedSetOf<String>()
            history.take(end).forEach { message ->
                AgentConversationCodec.parseToolCalls(message).forEach { call ->
                    if (call.id in answeredIds) open += call.id
                }
                if (message.optString("role") == "tool") open.remove(message.optString("tool_call_id"))
            }
            return open.isEmpty()
        }

        fun failure(code: String, message: String) = AgentModelFailure(code, false, message)
    }
}
