package io.github.mangi.eta.agent.model

import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AppStrings
import org.json.JSONArray
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.provider.AgentModelFailure
import io.github.mangi.eta.agent.model.provider.AgentModelRetry
import io.github.mangi.eta.agent.model.provider.AgentProviderClient

/** 管理可替换的模型上下文；持久快照先提交，运行 transcript 始终追加。 */
internal class AgentContextSession(
    private val config: AgentModelClient.ModelConfig,
    private val messages: JSONArray,
    private val systemCount: Int,
    private val operationId: String,
    private val provider: AgentProviderClient,
    private val runController: AgentRunController,
    private val sensitiveIds: () -> Set<String>,
    private val onEvent: (AgentEvent) -> Unit,
    private val onContextSnapshot: (AgentContextSnapshot) -> Unit,
    private val transcriptSize: () -> Int = { 0 },
    private val roleplay: Boolean = false,
    private val mainToolsProvider: () -> JSONArray = { JSONArray() },
    private val mainSessionId: String = operationId,
    private val toolResultImagesProvider: () -> Map<String, List<AgentModelClient.ModelImage>> = ::emptyMap,
    private val messageProjector: ((JSONArray) -> JSONArray)? = null,
    private val enableCacheReuse: Boolean = false,
    private val onCompacted: () -> Unit = {},
    private val summaryRetry: AgentModelRetry = AgentContextSummarizer.defaultRetry(),
    private val onContextFoldAudit: (ContextFoldAuditEvent) -> Unit = {},
) {
    private val contextWindow = config.knownContextWindow
    private var inputTokens: Int? = null
    private var compacted = false
    private var compactedInThisRun = false
    private var consumedSupplementCount = 0
    private var consumedUserTurns = AgentMessageCodecCompat.fromJsonArray(messages)
        .drop(systemCount)
        .sumOf { message ->
            val raw = AgentMessageCodecCompat.toJsonObject(message)
            raw.optInt("_eta_compacted_users") + if (raw.optString("role") == "user") 1 else 0
        }
    private var committedSnapshot: AgentContextSnapshot? = null
    /** 成功压缩后抑制字符估算，等待下一次真实 usage 再判断，避免每轮重复压缩。 */
    private var estimateSuppressed = false
    /** 抑制生效时的消息条数基准：消息一变（新用户轮/新工具结果）就解除抑制，避免永久失效。 */
    private var estimateSuppressedAtCount = -1

    fun snapshot(): AgentContextSnapshot? = committedSnapshot

    fun observeInputTokens(tokens: Int?) {
        inputTokens = tokens?.takeIf { it >= 0 }
        if (inputTokens != null) {
            estimateSuppressed = false
            estimateSuppressedAtCount = -1
        }
    }

    fun userAppended() {
        consumedUserTurns++
        consumedSupplementCount++
        // 新的用户输入等于新的上下文，同 run 内也允许重新按阈值判定压缩。
        compactedInThisRun = false
    }

    private fun publishSnapshot(candidate: JSONArray = messages) {
        if (!compacted) return
        val snapshot = createSnapshot(candidate)
        snapshot.encode()
        onContextSnapshot(snapshot)
        committedSnapshot = snapshot
    }

    private fun createSnapshot(candidate: JSONArray): AgentContextSnapshot {
        val history = durableHistory(candidate)
        return AgentContextSnapshot(
            operationId = operationId,
            messages = history,
            coveredUserTurns = history.sumOf { it.compactedUserTurns },
            consumedUserTurns = consumedUserTurns,
            consumedSupplementCount = consumedSupplementCount,
            consumedTranscriptMessages = transcriptSize(),
        )
    }

    fun compact(force: Boolean = false, final: Boolean = false, retainRecentTail: Boolean = true) {
        val before = inputTokens
        // 同一轮里刚压完再压：输入没变、切分点没变，只会重跑一次必然失败的折叠。
        if (!force && compactedInThisRun) return
        // 上一次折叠后还没观测到真实 usage：消息没变就别重复折；消息变了（新轮次/新工具结果）恢复阈值判定。
        if (!force && compacted && inputTokens == null && estimateSuppressedAtCount == messages.length()) return
        if (SignedToolContext.hasPendingResponse(messages)) {
            if (force) {
                throw SignedToolContext.compactionFailure(messages)
            }
            return
        }
        // 抑制只覆盖「刚折完、消息未变」的那一次输入；一旦追加了新消息就恢复估算，避免永久不触发。
        if (estimateSuppressed && estimateSuppressedAtCount != messages.length()) estimateSuppressed = false
        // 恢复后的会话还没有观测到 inputTokens：按字符数保守估算，避免带着超大历史直接请求撞 400。
        val estimatedTokens = before ?: if (estimateSuppressed) null else estimateTokensFromMessages()
        val triggerRatio = Prefs.compactionTriggerRatioPercent().coerceIn(50, 98) / 100.0
        if (!force && (!config.autoCompactionEnabled || contextWindow == null || estimatedTokens == null ||
                estimatedTokens < contextWindow * triggerRatio)
        ) {
            try {
                publishSnapshot()
            } catch (failure: Exception) {
                runController.throwIfCancelled()
                if (!final) throw failure
                committedSnapshot = createSnapshot(messages)
                onEvent(
                    AgentEvent.ContextCompaction(
                        operationId = operationId,
                        phase = AgentEvent.ContextCompaction.PHASE_FAILED,
                        tokensBefore = before,
                        reasonCode = "CONTEXT_CHECKPOINT_FAILED",
                        errorDetail = "检查点写入失败",
                    )
                )
            }
            return
        }
        val operation = java.util.UUID.randomUUID().toString()
        onEvent(AgentEvent.ContextCompaction(operation, AgentEvent.ContextCompaction.PHASE_STARTED, before))
        val msgBefore = messages.length() - systemCount
        val charsBefore = messages.toString().length
        var foldId = ""
        val compactor = AgentContextCompactor(
            config = config,
            provider = provider,
            controller = runController,
            roleplay = roleplay,
            mainTools = mainToolsProvider(),
            mainSessionId = mainSessionId,
            mainToolResultImages = toolResultImagesProvider(),
            messageProjector = messageProjector,
            enableCacheReuse = enableCacheReuse,
            summaryRetry = summaryRetry,
        )
        try {
            // 压缩全程在副本上进行：compactor 只读取 messages，返回全新的候选数组。
            val outcome = compactor.compactWithOutcome(
                messages, systemCount, sensitiveIds(),
                retainRecentTail = retainRecentTail,
            )
            foldId = outcome.archiveId
            val candidate = outcome.messages
            runController.throwIfCancelled()
            val wasCompacted = compacted
            compacted = true
            try {
                publishSnapshot(candidate)
            } catch (failure: Throwable) {
                compacted = wasCompacted
                throw failure
            }
            // 原子替换：先保留旧内容，再整体写入；中途异常立即还原旧消息。
            replaceMessagesAtomically(candidate)
            compactedInThisRun = true
            inputTokens = null
            onCompacted()
            estimateSuppressed = true
            estimateSuppressedAtCount = messages.length()
            onEvent(
                AgentEvent.ContextCompaction(
                    operationId = operation,
                    phase = AgentEvent.ContextCompaction.PHASE_COMPLETED,
                    tokensBefore = before,
                    usage = outcome.usage,
                    archiveId = outcome.archiveId,
                    summaryText = outcome.summaryText,
                    coveredUserTurns = outcome.coveredUserTurns,
                ),
            )
            auditFold(
                kind = "context_fold",
                foldId = outcome.archiveId,
                msgBefore = msgBefore,
                msgAfter = candidate.length() - systemCount,
                charsBefore = charsBefore,
                charsAfter = candidate.toString().length,
            )
        } catch (failure: Throwable) {
            // 任何失败或取消（含 CancellationException）都保留原消息、还原压缩标记，
            // 并发出终态失败事件，避免 UI 停在「正在压缩」无法重试。
            val cancelled = failure is java.util.concurrent.CancellationException ||
                failure is io.github.mangi.eta.agent.runtime.AgentRunCancelledException ||
                runController.isCancelled
            val modelFailure = failure as? AgentModelFailure
            val reasonCode = when {
                cancelled -> "CONTEXT_CANCELLED"
                else -> modelFailure?.code ?: "CONTEXT_SUMMARY_FAILED"
            }
            auditFold(
                kind = "context_fold_failed",
                foldId = foldId,
                msgBefore = msgBefore,
                msgAfter = msgBefore,
                charsBefore = charsBefore,
                charsAfter = charsBefore,
                errorCode = reasonCode,
            )
            // 摘要重试耗尽后的降级：丢弃最旧一段可安全切分的历史，只保留尾部与最新用户请求。
            val degraded = if (!cancelled && !final && reasonCode.startsWith("CONTEXT_SUMMARY")) {
                val candidate = runCatching { compactor.degradeKeepTail(messages, systemCount) }.getOrNull()
                if (candidate != null) {
                    val tailMessages = candidate.length() - systemCount
                    val tailChars = candidate.toString().length
                    val replaced = runCatching {
                        val wasCompacted = compacted
                        compacted = true
                        try {
                            publishSnapshot(candidate)
                        } catch (snapshotFailure: Throwable) {
                            compacted = wasCompacted
                            throw snapshotFailure
                        }
                        replaceMessagesAtomically(candidate)
                    }.isSuccess
                    if (replaced) {
                        compactedInThisRun = true
                        inputTokens = null
                        onCompacted()
                        estimateSuppressed = true
                        estimateSuppressedAtCount = messages.length()
                        auditFold(
                            kind = "context_fold_degraded",
                            foldId = foldId,
                            msgBefore = msgBefore,
                            msgAfter = tailMessages,
                            charsBefore = charsBefore,
                            charsAfter = tailChars,
                            errorCode = reasonCode,
                        )
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            } else {
                false
            }
            val detail = when {
                cancelled -> AppStrings.get(R.string.ui_misc_compaction_interrupted, "上下文压缩已中断")
                degraded -> "摘要失败（$reasonCode），已降级为仅保留最近 ${messages.length() - systemCount} 条尾部消息"
                else -> modelFailure?.message ?: failure.message.orEmpty()
            }
            onEvent(
                AgentEvent.ContextCompaction(
                    operationId = operation,
                    phase = AgentEvent.ContextCompaction.PHASE_FAILED,
                    tokensBefore = before,
                    reasonCode = reasonCode,
                    errorDetail = detail,
                )
            )
            if (cancelled) throw failure
            if (degraded) return
            if (!final) throw failure
            // 已完成的回答仍成功交付；完整快照随终态 outbox 保存，不依赖先前检查点写入成功。
            committedSnapshot = createSnapshot(messages)
        }
    }

    /** 原子替换：先保留旧内容，再整体写入；中途异常立即还原旧消息。 */
    private fun replaceMessagesAtomically(candidate: JSONArray) {
        val previous = JSONArray()
        for (index in 0 until messages.length()) previous.put(messages.getJSONObject(index))
        try {
            while (messages.length() > 0) messages.remove(messages.length() - 1)
            for (index in 0 until candidate.length()) messages.put(candidate.getJSONObject(index))
        } catch (failure: Throwable) {
            while (messages.length() > 0) messages.remove(messages.length() - 1)
            for (index in 0 until previous.length()) messages.put(previous.getJSONObject(index))
            throw failure
        }
    }

    /** 压缩审计：任何写入失败都只吞掉自己，不影响压缩主链路。 */
    private fun auditFold(
        kind: String,
        foldId: String,
        msgBefore: Int,
        msgAfter: Int,
        charsBefore: Int,
        charsAfter: Int,
        errorCode: String? = null,
    ) {
        runCatching {
            onContextFoldAudit(
                ContextFoldAuditEvent(
                    kind = kind,
                    foldId = foldId,
                    msgBefore = msgBefore,
                    msgAfter = msgAfter,
                    charsBefore = charsBefore,
                    charsAfter = charsAfter,
                    errorCode = errorCode,
                ),
            )
        }
    }

    private fun estimateTokensFromMessages(): Int? {
        var cjk = 0
        var ascii = 0
        for (message in AgentMessageCodecCompat.fromJsonArray(messages).drop(systemCount)) {
            val raw = AgentMessageCodecCompat.toJsonObject(message)
            if (raw.optBoolean("_eta_observation")) continue
            val text = raw.optString("content") +
                raw.optString("reasoning_content") +
                raw.optString("tool_calls")
            for (ch in text) {
                val cp = ch.code
                val isCjk = (cp in 0x2E80..0x9FFF) || (cp in 0xF900..0xFAFF) ||
                    (cp in 0xFF00..0xFFEF) || (cp in 0x3000..0x303F)
                if (isCjk) cjk++ else ascii++
            }
        }
        if (cjk == 0 && ascii == 0) return null
        // CJK 约 1 字≈1 token；ASCII/代码约 4 字≈1 token，避免旧「字符÷2」把代码/英文高估一倍导致过早压缩
        return cjk + (ascii + 3) / 4
    }

    private fun durableHistory(source: JSONArray): List<AgentModelClient.ConversationMessage> {
        val durable = JSONArray()
        for (message in AgentMessageCodecCompat.fromJsonArray(source).drop(systemCount)) {
            val raw = AgentMessageCodecCompat.toJsonObject(message)
            if (!raw.optBoolean("_eta_observation")) durable.put(raw)
        }
        return AgentConversationCodec.transcript(durable, 0, sensitiveIds())
    }
}

/** 上下文折叠审计事件：由宿主落库到 runtime_archive_events.event_json。 */
internal data class ContextFoldAuditEvent(
    val kind: String,
    val foldId: String,
    val msgBefore: Int,
    val msgAfter: Int,
    val charsBefore: Int,
    val charsAfter: Int,
    val errorCode: String? = null,
)
