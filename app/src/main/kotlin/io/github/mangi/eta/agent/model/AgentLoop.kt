package io.github.mangi.eta.agent.model

import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.format.CitationFormatter
import io.github.mangi.eta.agent.model.format.CitationSource
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.AgentTokenUsage
import io.github.mangi.eta.agent.roleplay.RoleplayRunContext
import io.github.mangi.eta.agent.subagent.AgentSubagentToolCatalog
import io.github.mangi.eta.agent.subagent.SubagentActivitySnapshot
import io.github.mangi.eta.agent.subagent.SubagentStepSnapshot
import io.github.mangi.eta.core.AppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.provider.AgentModelFailure
import io.github.mangi.eta.agent.model.provider.AgentModelRetry
import io.github.mangi.eta.agent.model.provider.AgentProviderClient
import io.github.mangi.eta.agent.model.provider.AssistantBlockKind
import io.github.mangi.eta.agent.model.provider.AssistantStopReason
import io.github.mangi.eta.agent.model.provider.ProviderEvent
import io.github.mangi.eta.agent.model.provider.ProviderRequest
import io.github.mangi.eta.agent.model.provider.ProviderRequestPurpose
import io.github.mangi.eta.agent.model.provider.ProviderResponse

/**
 * 单次 Agent run 的纯编排循环。
 *
 * 一次 assistant 响应及其完整工具批次构成一个 turn；
 * steering 只在 turn 结束后注入，不能用取消网络或关闭工具资源来模拟。循环不设置本地轮次上限，
 * 由模型自然结束、取消或错误终止。
 */
internal class AgentLoop(
    private val config: AgentModelClient.ModelConfig,
    private val messages: JSONArray,
    private val tools: JSONArray,
    private val provider: AgentProviderClient,
    private val toolExecutor: AgentModelClient.ToolExecutor,
    private val runController: AgentRunController,
    private val traceFormatter: AgentTraceFormatter,
    private val onEvent: (AgentEvent) -> Unit,
    private val toolsForRound: (() -> JSONArray)? = null,
    private val missingToolHint: ((String) -> String?)? = null,
    private val modelRetry: AgentModelRetry = AgentModelRetry(),
    private val sessionId: String = java.util.UUID.randomUUID().toString(),
    private val transcript: JSONArray = JSONArray(),
    private val systemCount: Int = 0,
    private val operationId: String = sessionId,
    private val onContextSnapshot: (AgentContextSnapshot) -> Unit = {},
    private val onTranscript: (List<AgentModelClient.ConversationMessage>) -> Unit = {},
    private val purpose: ProviderRequestPurpose = ProviderRequestPurpose.CHAT,
    private val roleplayContext: RoleplayRunContext? = null,
    initialSupplementIndex: Int = 0,
    /** 有序故障回退候选（按服务商列表顺序）；返回空表示关闭回退。 */
    private val fallbackCandidates: () -> List<Pair<AgentModelClient.ModelConfig, AgentProviderClient>> = { emptyList() },
    /** 循环守卫：软提醒 + 硬熔断，防止工具死循环空转。 */
    private val loopGuard: AgentLoopGuard? = AgentLoopGuard(AgentLoopGuard.fromPreferences()),
    /** 硬熔断时由宿主落盘待答确认卡（需要会话上下文）。 */
    private val onLoopGuardHardStop: ((AgentLoopGuard.GuardDecision.HardStop) -> String?)? = null,
    /** 双阶段编排：规划层只读 + handoff_to_executor → 执行层执行 + report_to_planner。 */
    private val orchestratorEnabled: Boolean = false,
    /** 上下文折叠审计（压缩成功/失败/降级），由宿主写入 runtime_archive_events。 */
    private val onContextFoldAudit: (ContextFoldAuditEvent) -> Unit = {},
    initialToolResultImages: Map<String, List<AgentModelClient.ModelImage>> = emptyMap(),
    private val sessionCache: AgentSessionContextCache? = null,
    private val replayOrigin: ProviderReplayOrigin = ProviderReplayOrigin.of(provider.capabilities.endpoint),
) {
    private var orchestratorMode: String = if (orchestratorEnabled) "planner" else "off"
    private var orchestratorCycle = 0
    private val orchestratorMaxCycles = AgentRoundBudget.fromPreferences().effectiveOrchestratorMaxCycles
    private var plannerMessagesBackup: JSONArray? = null
    private var orchestratorHandoffCall: AgentModelClient.ToolCall? = null
    private var orchestratorGoal: String = ""
    private var orchestratorSubagentId: String = ""
    private val orchestratorSteps = mutableListOf<SubagentStepSnapshot>()
    private val orchestratorPlanSteps = mutableListOf<String>()
    private var orchestratorTaskCompleted = 0
    private var orchestratorTaskFailed = false
    private var orchestratorTaskSeq = 0

    data class Result(
        val content: String,
        val reasoningContent: String,
        val sensitiveToolCallIds: Set<String>,
    )

    private data class ToolOutcome(
        val call: AgentModelClient.ToolCall,
        val result: AgentModelClient.ToolResult,
        val messageId: String = "",
    )

    private var availableToolNames = emptySet<String>()

    /** 已收口的旧工具名 → 现在该用的入口，只用于报错时提示，不参与分发。 */
    private val CONSOLIDATED_NAME_HINTS = mapOf(
        "observe_screen" to "screen（action=observe）",
        "wait_for_text" to "screen（action=wait_text）",
        "wait_for_package" to "screen（action=wait_package）",
        "wait" to "screen（action=wait）",
        "tap" to "pointer（action=tap）",
        "tap_area" to "pointer（action=tap_area）",
        "long_press" to "pointer（action=long_press）",
        "swipe" to "pointer（action=swipe）",
        "scroll" to "pointer（action=scroll）",
        "tap_element" to "element（action=tap）",
        "long_press_element" to "element（action=long_press）",
        "scroll_element" to "element（action=scroll）",
        "type_text" to "input（action=text）",
        "press_key" to "input（action=key）",
        "get_clipboard" to "clipboard（action=get）",
        "set_clipboard" to "clipboard（action=set）",
        "launch_app" to "app（action=launch）",
        "search_apps" to "app（action=search）",
        "open_uri" to "app（action=uri）",
        "open_system_panel" to "app（action=panel）",
        "present_to_user" to "present（action=show）",
        "release_gui" to "present（action=release）",
        "get_device_state" to "device_info（sub_action=get_device_state）",
        "get_display_state" to "device_info（sub_action=get_display_state）",
        "get_sound_state" to "device_info（sub_action=get_sound_state）",
        "get_flashlight" to "device_info（sub_action=get_flashlight）",
        "get_hotspot" to "device_info（sub_action=get_hotspot）",
        "get_setting" to "device_info（sub_action=get_setting）",
        "inspect_app" to "device_info（sub_action=inspect_app）",
        "device_status" to "device_info（sub_action=device_status）",
        "network_info" to "device_info（sub_action=network_info）",
        "top_memory_apps" to "device_info（sub_action=top_memory_apps）",
        "top_storage_apps" to "device_info（sub_action=top_storage_apps）",
        "set_brightness" to "device_control（sub_action=set_brightness）",
        "set_screen_timeout" to "device_control（sub_action=set_screen_timeout）",
        "set_sound_mode" to "device_control（sub_action=set_sound_mode）",
        "set_do_not_disturb" to "device_control（sub_action=set_do_not_disturb）",
        "set_volume" to "device_control（sub_action=set_volume）",
        "media_control" to "device_control（sub_action=media_control）",
        "set_flashlight" to "device_control（sub_action=set_flashlight）",
        "set_hotspot" to "device_control（sub_action=set_hotspot）",
        "set_device_state" to "device_control（sub_action=set_device_state）",
        "set_setting" to "device_control（sub_action=set_setting）",
        "app_state_control" to "device_control（sub_action=app_state_control）",
    )
    private val accumulatedReasoning = StringBuilder()
    private val thinkingBlockStartMs = mutableMapOf<Pair<Int, Int>, Long>()
    private val sensitiveToolCallIds = linkedSetOf<String>()
    private val toolBatchLock = Any()
    private val retainedToolResultImages = linkedMapOf<String, List<AgentModelClient.ModelImage>>().apply {
        putAll(initialToolResultImages)
    }
    private val turnMetrics = TurnMetricsAccumulator()
    /** 本轮从 fetch_url / web_search 工具结果里收集到的真实来源。 */
    private val fetchedWebSources = mutableListOf<CitationSource>()
    private val searchedWebSources = mutableListOf<CitationSource>()
    private var precedingTools: JSONArray? = null
    private val context = AgentContextSession(
        config, messages, systemCount, operationId, provider, runController,
        { sensitiveToolCallIds }, onEvent, onContextSnapshot, { transcript.length() },
        roleplay = roleplayContext != null,
        mainToolsProvider = { precedingTools ?: tools },
        mainSessionId = sessionId,
        toolResultImagesProvider = { retainedToolResultImages.toMap() },
        messageProjector = { source -> roleplayContext?.projectMessages(source) ?: source },
        enableCacheReuse = true,
        onCompacted = ::pruneOrphanedSessionState,
        onContextFoldAudit = onContextFoldAudit,
    )
    private var supplementIndex = initialSupplementIndex

    fun contextSnapshot(): AgentContextSnapshot? = context.snapshot()

    private fun appendMessage(message: JSONObject) {
        messages.put(message)
        transcript.put(message)
    }

    /** 工具截图按 append-only 保留（上游 50486a19b）：不再需要越过瞬态观察插队。 */
    private fun appendMessageBeforePendingObservation(message: JSONObject) {
        appendMessage(message)
    }

    private fun recordSessionAssistant(message: JSONObject) {
        val cache = sessionCache ?: return
        val messageId = message.optString("_eta_message_id")
        if (messageId.isBlank()) return
        val sidecar = AgentSessionContextCache.extractSidecar(message) ?: return
        val typed = AgentMessageCodecCompat.fromJsonArray(JSONArray().put(message))
            .filterIsInstance<AgentMessage.Assistant>()
            .firstOrNull() ?: return
        cache.recordAssistantSidecar(sessionId, typed.copy(messageId = messageId), sidecar, replayOrigin)
    }

    /** 上下文压缩后清理已从消息列表折叠出去的孤儿工具截图与会话缓存条目，仍在窗口内的前缀全部保留。 */
    private fun pruneOrphanedSessionState() {
        val activeToolKeys = hashSetOf<String>()
        val activeUserIds = hashSetOf<String>()
        val activeAssistantIds = hashSetOf<String>()
        for (index in 0 until messages.length()) {
            val message = messages.optJSONObject(index) ?: continue
            when (message.optString("role")) {
                "tool" -> {
                    val callId = message.optString("tool_call_id")
                    if (callId.isNotBlank()) activeToolKeys += callId
                    val id = message.optString("_eta_message_id")
                    if (id.isNotBlank()) activeToolKeys += id
                }
                "user" -> message.optString("_eta_message_id").takeIf(String::isNotBlank)?.let(activeUserIds::add)
                "assistant" -> message.optString("_eta_message_id").takeIf(String::isNotBlank)?.let(activeAssistantIds::add)
            }
        }
        retainedToolResultImages.keys.retainAll(activeToolKeys)
        sessionCache?.pruneSession(
            sessionId = sessionId,
            activeToolCallIds = activeToolKeys,
            activeUserMessageIds = activeUserIds,
            activeAssistantMessageIds = activeAssistantIds,
        )
    }

    private var publishedTranscriptSize = 0

    private fun publishTranscript() {
        if (publishedTranscriptSize == transcript.length()) return
        onTranscript(AgentConversationCodec.transcript(transcript, 0, sensitiveToolCallIds))
        publishedTranscriptSize = transcript.length()
    }

    fun compactOnly(): Result {
        context.compact(force = true)
        pruneOrphanedSessionState()
        return Result("", "", emptySet())
    }

    fun reasoningSnapshot(): String = accumulatedReasoning.toString().trim()

    fun sensitiveToolCallIdsSnapshot(): Set<String> = sensitiveToolCallIds.toSet()

    fun run(): Result {
        var round = 1
        val fallbackProgress = OrderedModelFallback.Progress()

        while (true) {
            runController.throwIfCancelled()
            if (purpose.allowsTools && orchestratorMode == "executor") {
                val steering = runController.pollSteeringMessage()
                if (steering != null) {
                    emitOrchestratorProgress(
                        round = round,
                        running = false,
                        currentAction = "用户中途插话，交回规划层",
                    )
                    orchestratorHandoffCall?.let { handoffCall ->
                        onEvent(
                            AgentEvent.ToolFinished(
                                round = round,
                                toolCallId = handoffCall.id,
                                name = AgentOrchestrator.HANDOFF_TOOL_NAME,
                                resultSummary = "用户中途插话，交回规划层",
                                imageCount = 0,
                                imageBytes = 0,
                                success = true,
                                command = orchestratorSnapshotJson(running = false),
                            )
                        )
                    }
                    restorePlannerMessages(
                        handoffResult = JSONObject()
                            .put("ok", true)
                            .put("status", "steering")
                            .put("summary", steering.text)
                            .toString(),
                    )
                    orchestratorMode = "planner"
                    val note = steering.text.trim().ifEmpty { "（用户补充了一张图片）" }
                    appendMessage(
                        AgentConversationCodec.userTextMessage(
                            "【用户中途插话】$note\n请规划层结合当前执行进度与用户补充指令重新决策；" +
                                "若继续执行可再次调用 ${AgentOrchestrator.HANDOFF_TOOL_NAME}。",
                        )
                    )
                    publishTranscript()
                    round += 1
                    continue
                }
            }
            if (purpose.allowsTools) appendPendingSteeringMessage()

            // 带签名的工具链沿用发出调用时的请求前缀，工具链完成后再刷新目录。
            val baseRoundTools = if (SignedToolContext.hasPendingResponse(messages)) {
                precedingTools ?: tools
            } else if (purpose.allowsTools) {
                toolsForRound?.invoke() ?: tools
            } else {
                JSONArray()
            }
            val roundTools = when (orchestratorMode) {
                "planner" -> AgentOrchestrator.filterPlannerTools(baseRoundTools)
                "executor" -> AgentOrchestrator.filterExecutorTools(baseRoundTools)
                else -> baseRoundTools
            }
            precedingTools = roundTools
            availableToolNames = (0 until roundTools.length()).mapNotNullTo(mutableSetOf()) { index ->
                roundTools.optJSONObject(index)?.optJSONObject("function")?.optString("name")
            }
            applyRoundToolCatalog()
            publishTranscript()
            if (purpose.allowsTools && orchestratorMode != "executor") {
                // 主动压缩失败不终止本轮：会话已发失败事件且保留原上下文，后续请求可重试或走溢出自救。
                try {
                    context.compact()
                    pruneOrphanedSessionState()
                } catch (failure: AgentModelFailure) {
                    runController.throwIfCancelled()
                }
            }
            var requestMessages = AssistantScreenContextProjection.project(
                roleplayContext?.projectMessages(messages) ?: messages,
            )
            var roundInputTokens: Int? = null
            var roundUsage: AgentTokenUsage? = null
            var stepStartedAtMs = monotonicNowMs()
            var firstTokenAtMs: Long? = null
            // 记录最后一个文本块的位置与长度：工具批次跑完后要用它把来源补发给 UI。
            var lastTextBlockIndex: Int? = null
            var lastTextBlockChars = 0
            val reasoningLengthBeforeRound = accumulatedReasoning.length
            // CONTEXT_OVERFLOW 每轮只做一次全量自救（压缩后重发本轮请求），避免无限重试。
            var overflowRecoveredThisRound = false
            var hostedToolStartedInAttempt = false
            var emittedBlockInAttempt = false
            fallbackProgress.roundStarted(round)
            val completedRound = run retryLoop@{
                while (true) {
                    hostedToolStartedInAttempt = false
                    emittedBlockInAttempt = false
                    try {
                        val primaryChoice = config to provider
                        var alternates: List<Pair<AgentModelClient.ModelConfig, AgentProviderClient>> = emptyList()
                        return@retryLoop OrderedModelFallback.run(
                            primary = primaryChoice,
                            trackedFailureType = AgentModelFailure::class.java,
                            progress = fallbackProgress,
                            eligibleRun = { !runController.isCancelled },
                            hasTranscript = { transcript.length() > 0 },
                            routeRequirements = { Unit },
                            loadCandidates = {
                                alternates = runCatching { fallbackCandidates() }.getOrElse { emptyList() }
                                alternates
                            },
                            onLookupFailure = { failure ->
                                io.github.mangi.eta.core.AndroidAgentLogger.warn(
                                    "Ordered fallback candidate lookup failed: ${failure.javaClass.simpleName}",
                                )
                            },
                            onFallback = { attempt ->
                                io.github.mangi.eta.core.AndroidAgentLogger.info(
                                    "Ordered model fallback: round=${attempt.previousRound} attempt=${attempt.index}/${attempt.count} kind=${attempt.failureKind}",
                                )
                            },
                            constrainAlternate = { it },
                            complete = { choice, _ ->
                        modelRetry.complete(
                            initialRound = round,
                            request = ProviderRequest(choice.first, AgentMessageCodecCompat.fromJsonArray(requestMessages), AgentToolDefinition.fromJsonArray(roundTools), sessionId, purpose, retainedToolResultImages.toMap()),
                            provider = choice.second,
                            controller = runController,
                            onEvent = { event ->
                                if (event is AgentEvent.RoundStarted) {
                                    roundInputTokens = null
                                    roundUsage = null
                                    stepStartedAtMs = monotonicNowMs()
                                    firstTokenAtMs = null
                                    lastTextBlockIndex = null
                                    lastTextBlockChars = 0
                                }
                                onEvent(event)
                            },
                            onProviderEvent = { attemptRound, providerEvent ->
                                // 流式期间也要能暂停：每个 provider 事件到达时先检查，
                                // 暂停后新的 token 不再被消费，直到恢复或取消。
                                runController.awaitIfPaused()
                                if (providerEvent is ProviderEvent.HostedToolStarted) {
                                    hostedToolStartedInAttempt = true
                                }
                                if (providerEvent is ProviderEvent.BlockStart ||
                                    (providerEvent is ProviderEvent.BlockDelta && providerEvent.delta.isNotEmpty())
                                ) {
                                    emittedBlockInAttempt = true
                                }
                                if (providerEvent is ProviderEvent.BlockDelta && providerEvent.delta.isNotEmpty()) {
                                    fallbackProgress.observeContent(providerEvent.delta.length)
                                }
                                if (!purpose.allowsTools && (providerEvent is ProviderEvent.HostedToolStarted ||
                                        providerEvent is ProviderEvent.BlockStart && providerEvent.kind == AssistantBlockKind.TOOL_CALL)) {
                                    throw AgentModelFailure(
                                        "REPLY_REWRITE_TOOL_CALL",
                                        false,
                                        AppStrings.get(
                                            R.string.loop_err_reply_rewrite_tool_call,
                                            "改写回复时模型请求了工具，已停止；原回复未改变。",
                                        ),
                                    )
                                }
                                if (providerEvent is ProviderEvent.RequestStarted) {
                                    stepStartedAtMs = monotonicNowMs()
                                    firstTokenAtMs = null
                                }
                                if (firstTokenAtMs == null &&
                                    providerEvent is ProviderEvent.BlockDelta &&
                                    providerEvent.delta.isNotEmpty()
                                ) {
                                    firstTokenAtMs = monotonicNowMs()
                                }
                                if (providerEvent is ProviderEvent.Usage) {
                                    roundUsage = providerEvent.usage
                                    roundInputTokens = providerEvent.contextInputTokens ?: roundInputTokens
                                }
                                if (providerEvent is ProviderEvent.BlockStart &&
                                    providerEvent.kind == AssistantBlockKind.THINKING
                                ) {
                                    thinkingBlockStartMs[attemptRound to providerEvent.index] = monotonicNowMs()
                                }
                                if (providerEvent is ProviderEvent.BlockDelta &&
                                    providerEvent.kind == AssistantBlockKind.THINKING
                                ) {
                                    thinkingBlockStartMs.putIfAbsent(attemptRound to providerEvent.index, monotonicNowMs())
                                    accumulatedReasoning.append(providerEvent.delta)
                                }
                                if (providerEvent is ProviderEvent.BlockDelta &&
                                    providerEvent.kind == AssistantBlockKind.TEXT
                                ) {
                                    if (lastTextBlockIndex != providerEvent.index) {
                                        lastTextBlockIndex = providerEvent.index
                                        lastTextBlockChars = 0
                                    }
                                    lastTextBlockChars += providerEvent.delta.length
                                }
                                if (providerEvent is ProviderEvent.BlockEnd &&
                                    providerEvent.kind == AssistantBlockKind.TEXT
                                ) {
                                    lastTextBlockIndex = providerEvent.index
                                    lastTextBlockChars = providerEvent.content.length
                                }
                                if (providerEvent !is ProviderEvent.Usage) {
                                    providerEvent.toAgentEvent(attemptRound)?.let(onEvent)
                                }
                            },
                            discardAttemptReasoning = { accumulatedReasoning.setLength(reasoningLengthBeforeRound) },
                        ).also { response ->
                            rejectContentFilter(response.response)
                            if (purpose == ProviderRequestPurpose.CHAT) validateChatResponse(response.response)
                        }
                            },
                        )
                    } catch (failure: AgentModelFailure) {
                        val canRecoverOverflow = failure.code == "CONTEXT_OVERFLOW" &&
                            purpose.allowsTools &&
                            config.autoCompactionEnabled &&
                            !overflowRecoveredThisRound &&
                            !hostedToolStartedInAttempt &&
                            !emittedBlockInAttempt &&
                            !SignedToolContext.hasPendingResponse(messages)
                        if (!canRecoverOverflow) throw failure
                        overflowRecoveredThisRound = true
                        accumulatedReasoning.setLength(reasoningLengthBeforeRound)
                        // 上下文溢出前尚未产生任何可见输出或远端托管工具副作用：允许做一次全力压缩自救，失败时透传原始溢出错误。
                        try {
                            context.compact(force = true, retainRecentTail = false)
                            pruneOrphanedSessionState()
                        } catch (_: Exception) {
                            runController.throwIfCancelled()
                            throw failure
                        }
                        requestMessages = AssistantScreenContextProjection.project(
                            roleplayContext?.projectMessages(messages) ?: messages,
                        )
                        continue
                    } finally {
                        // 工具截图在当前运行期按 append-only 保留，保护跨轮 Prompt Cache 前缀并保留视觉上下文。
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }
            val completedAtMs = monotonicNowMs()
            val stepLlmMs = (completedAtMs - stepStartedAtMs).coerceAtLeast(0L)
            val stepTtftMs = firstTokenAtMs?.let { (it - stepStartedAtMs).coerceAtLeast(0L) }
            val stepDecodeMs = firstTokenAtMs?.let { (completedAtMs - it).coerceAtLeast(0L) }
            context.observeInputTokens(roundInputTokens)
            round = completedRound.round
            val providerResponse = completedRound.response

            runController.throwIfCancelled()
            val assistantMessage = AgentMessageCodecCompat.toJsonObject(providerResponse.assistantMessage)
            val toolCalls = AgentConversationCodec.parseToolCalls(assistantMessage)
            if (!purpose.allowsTools && toolCalls.isNotEmpty()) {
                throw AgentModelFailure(
                    "REPLY_REWRITE_TOOL_CALL",
                    false,
                    AppStrings.get(
                        R.string.loop_err_reply_rewrite_tool_call,
                        "改写回复时模型请求了工具，已停止；原回复未改变。",
                    ),
                )
            }
            if (purpose == ProviderRequestPurpose.REPLY_REWRITE && providerResponse.stopReason != AssistantStopReason.END_TURN) {
                throw AgentModelFailure(
                    "REPLY_REWRITE_INCOMPLETE",
                    false,
                    AppStrings.get(
                        R.string.loop_err_reply_rewrite_incomplete,
                        "模型未返回完整的改写回复；原回复未改变。",
                    ),
                )
            }
            val assistantReasoning = assistantMessage.optString("reasoning_content")
            if (
                assistantReasoning.isNotBlank() &&
                accumulatedReasoning.length == reasoningLengthBeforeRound
            ) {
                accumulatedReasoning.append(assistantReasoning)
            }

            val assistantHistoryJson = AgentConversationCodec.assistantHistoryMessage(
                source = assistantMessage,
                toolCalls = toolCalls,
            ).put("_eta_message_id", "assistant-$operationId-$round")
            appendMessage(assistantHistoryJson)
            if (purpose.allowsTools) recordSessionAssistant(assistantHistoryJson)
            onEvent(
                AgentEvent.AssistantReceived(
                    round = round,
                    contentChars = assistantMessage.optString("content").length,
                    reasoningContent = assistantReasoning,
                    toolNames = toolCalls.map { it.name },
                )
            )
            val accumulatedUsage = turnMetrics.recordStep(
                stepLlmMs = stepLlmMs,
                stepTtftMs = stepTtftMs,
                stepDecodeMs = stepDecodeMs,
                stepUsage = roundUsage,
                stepPromptTokens = roundInputTokens,
            )
            if (!accumulatedUsage.isEmpty) {
                onEvent(AgentEvent.UsageReceived(round = round, usage = accumulatedUsage))
            }

            if (toolCalls.isNotEmpty()) {
                if (orchestratorMode == "planner") {
                    val handoff = toolCalls.firstOrNull { it.name == AgentOrchestrator.HANDOFF_TOOL_NAME }
                    if (handoff != null) {
                        val args = runCatching { JSONObject(handoff.argumentsJson) }.getOrDefault(JSONObject())
                        val goal = args.optString("goal").trim()
                        val plan = args.optString("plan").trim()
                        val stepsArr = args.optJSONArray("steps")
                        val steps = buildList {
                            if (stepsArr != null) {
                                for (i in 0 until stepsArr.length()) {
                                    val step = stepsArr.optString(i).trim()
                                    if (step.isNotEmpty()) add(step)
                                }
                            }
                        }
                        val verification = args.optString("verification").trim()
                        val replanArr = args.optJSONArray("replan_conditions")
                        val replanConditions = buildList {
                            if (replanArr != null) {
                                for (i in 0 until replanArr.length()) {
                                    val item = replanArr.optString(i).trim()
                                    if (item.isNotEmpty()) add(item)
                                }
                            }
                        }
                        orchestratorPlanSteps.clear()
                        orchestratorPlanSteps.addAll(steps)
                        orchestratorTaskCompleted = 0
                        orchestratorTaskFailed = false
                        orchestratorMode = "executor"
                        orchestratorCycle += 1
                        orchestratorHandoffCall = handoff
                        orchestratorGoal = goal.ifBlank { "执行任务" }
                        orchestratorSubagentId = "orchestrator-${operationId}-${orchestratorCycle}"
                        orchestratorSteps.clear()
                        onEvent(
                            AgentEvent.ToolStarted(
                                round = round,
                                toolCallId = handoff.id,
                                name = AgentOrchestrator.HANDOFF_TOOL_NAME,
                                argsPreview = orchestratorGoal,
                                command = null,
                            )
                        )
                        // 隔离执行层上下文：备份规划层消息，执行层只看系统提示与冻结方案。
                        val backup = JSONArray(messages.toString())
                        plannerMessagesBackup = backup
                        val systemMessages = JSONArray().also { systems ->
                            for (i in 0 until backup.length()) {
                                val msg = backup.optJSONObject(i) ?: continue
                                if (msg.optString("role") == "system") systems.put(msg)
                            }
                        }
                        while (messages.length() > 0) messages.remove(messages.length() - 1)
                        for (i in 0 until systemMessages.length()) messages.put(systemMessages.getJSONObject(i))
                        messages.put(
                            AgentConversationCodec.userTextMessage(
                                AgentOrchestrator.executorPrompt(goal, plan, steps, verification, replanConditions),
                            )
                        )
                        pushOrchestratorTaskList()
                        emitOrchestratorProgress(round, running = true, currentAction = "执行层开始执行")
                        toolCalls.filter { it.id != handoff.id }.forEach { other ->
                            appendMessage(
                                AgentConversationCodec.toolResultMessage(
                                    other,
                                    AgentModelClient.ToolResult(
                                        content = JSONObject()
                                            .put("ok", false)
                                            .put("code", "HANDOFF_TAKEOVER")
                                            .put("message", "已交给执行层接管（code=HANDOFF_TAKEOVER），本次调用未执行；本轮工具目录已切换为执行层全量工具，请按冻结方案继续。")
                                            .toString(),
                                    ),
                                )
                            )
                        }
                        publishTranscript()
                        round += 1
                        continue
                    }
                }
                if (orchestratorMode == "executor") {
                    val report = toolCalls.firstOrNull { it.name == AgentOrchestrator.REPORT_TOOL_NAME }
                    if (report != null) {
                        val args = runCatching { JSONObject(report.argumentsJson) }.getOrDefault(JSONObject())
                        val summary = args.optString("summary").trim().ifBlank { "执行完成" }
                        appendMessage(
                            AgentConversationCodec.toolResultMessage(
                                report,
                                AgentModelClient.ToolResult(
                                    content = JSONObject().put("ok", true).put("status", "reported").toString(),
                                ),
                            )
                        )
                        val reportStatus = args.optString("status").trim().ifBlank { "done" }
                        if (reportStatus == "blocked") {
                            orchestratorTaskFailed = true
                        } else {
                            orchestratorTaskCompleted = orchestratorPlanSteps.size
                        }
                        pushOrchestratorTaskList()
                        emitOrchestratorProgress(
                            round = round,
                            running = false,
                            currentAction = "执行层已汇报",
                            output = summary,
                            status = if (reportStatus == "blocked") SubagentActivitySnapshot.STATUS_FAILED else SubagentActivitySnapshot.STATUS_COMPLETED,
                        )
                        orchestratorHandoffCall?.let { handoffCall ->
                            onEvent(
                                AgentEvent.ToolFinished(
                                    round = round,
                                    toolCallId = handoffCall.id,
                                    name = AgentOrchestrator.HANDOFF_TOOL_NAME,
                                    resultSummary = summary.take(80),
                                    imageCount = 0,
                                    imageBytes = 0,
                                    success = reportStatus != "blocked",
                                    command = orchestratorSnapshotJson(running = false),
                                )
                            )
                        }
                        restorePlannerMessages(
                            handoffResult = JSONObject()
                                .put("ok", true)
                                .put("status", "reported")
                                .put("report_status", reportStatus)
                                .put("summary", summary)
                                .toString(),
                        )
                        publishTranscript()
                        if (orchestratorCycle < orchestratorMaxCycles) {
                            // 交回规划层复审：达标则直接回答，未达标可再派一次（最多 3 轮）。
                            orchestratorMode = "planner"
                            appendMessage(
                                AgentConversationCodec.userTextMessage(
                                    "【执行层汇报】status=$reportStatus\n$summary\n" +
                                        "请规划层复审：若已达标，直接用精炼中文向用户给出最终结论；" +
                                        "若未达标或需要补充，可修正方案后再次调用 ${AgentOrchestrator.HANDOFF_TOOL_NAME}" +
                                        "（剩余 ${orchestratorMaxCycles - orchestratorCycle} 次）。",
                                )
                            )
                            publishTranscript()
                            round += 1
                            continue
                        }
                        if (purpose.allowsTools) {
                            context.compact(final = true)
                            pruneOrphanedSessionState()
                        }
                        onEvent(AgentEvent.RunFinished(round = round, contentChars = summary.length))
                        return Result(
                            content = summary,
                            reasoningContent = reasoningSnapshot(),
                            sensitiveToolCallIds = sensitiveToolCallIds.toSet(),
                        )
                    }
                }
                val outcomes = executeToolBatch(round, toolCalls, providerResponse.stopReason)
                    .mapIndexed { index, outcome -> outcome.copy(messageId = "tool-$operationId-$round-$index") }
                val awaitingUser = outcomes.any { outcome ->
                    runCatching { JSONObject(outcome.result.content).optString("status") == "awaiting_user" }
                        .getOrDefault(false)
                }
                val guardDecision = if (!awaitingUser && purpose == ProviderRequestPurpose.CHAT) {
                    loopGuard?.onToolBatchCompleted(
                        round = round,
                        observations = outcomes.map { AgentLoopGuard.observeToolOutcome(it.call, it.result) },
                    )
                } else {
                    null
                }
                outcomes.forEachIndexed { index, outcome ->
                    collectLocalWebSources(outcome)
                    val isLastForSoftRemind = guardDecision is AgentLoopGuard.GuardDecision.SoftRemind &&
                        index == outcomes.lastIndex
                    if (isLastForSoftRemind) {
                        val reminder = guardDecision.reminderText
                        io.github.mangi.eta.core.AndroidAgentLogger.info(
                            "loop guard soft remind: code=${guardDecision.reasonCode}, round=$round",
                        )
                        // 软提醒仅注入模型请求消息尾部以保 KV Cache，不写入持久 transcript。
                        messages.put(
                            AgentConversationCodec.toolResultMessage(
                                outcome.call,
                                outcome.result.copy(content = outcome.result.content + reminder),
                            ).also { json ->
                                if (outcome.messageId.isNotBlank()) json.put("_eta_message_id", outcome.messageId)
                            }
                        )
                        transcript.put(AgentConversationCodec.toolResultMessage(outcome.call, outcome.result))
                    } else {
                        appendMessage(
                            AgentConversationCodec.toolResultMessage(outcome.call, outcome.result)
                                .also { json ->
                                    if (outcome.messageId.isNotBlank()) {
                                        json.put("_eta_message_id", outcome.messageId)
                                    }
                                }
                        )
                    }
                }
                publishTranscript()
                appendToolImages(round, outcomes)
                publishTranscript()
                if (guardDecision is AgentLoopGuard.GuardDecision.HardStop) {
                    val summary = guardDecision.userSummary
                    if (orchestratorMode == "executor") {
                        // 执行层被守卫拦下：不打断用户，改为向规划层汇报 blocked 交回复审。
                        orchestratorTaskFailed = true
                        pushOrchestratorTaskList()
                        emitOrchestratorProgress(
                            round = round,
                            running = false,
                            currentAction = "执行层被循环守卫暂停",
                            output = summary,
                            status = SubagentActivitySnapshot.STATUS_FAILED,
                        )
                        orchestratorHandoffCall?.let { handoffCall ->
                            onEvent(
                                AgentEvent.ToolFinished(
                                    round = round,
                                    toolCallId = handoffCall.id,
                                    name = AgentOrchestrator.HANDOFF_TOOL_NAME,
                                    resultSummary = "执行层被循环守卫暂停",
                                    imageCount = 0,
                                    imageBytes = 0,
                                    success = false,
                                    command = orchestratorSnapshotJson(running = false),
                                )
                            )
                        }
                        restorePlannerMessages(
                            handoffResult = JSONObject()
                                .put("ok", false)
                                .put("status", "blocked")
                                .put("code", guardDecision.reasonCode)
                                .put("summary", summary)
                                .toString(),
                        )
                        publishTranscript()
                        if (orchestratorCycle < orchestratorMaxCycles) {
                            orchestratorMode = "planner"
                            appendMessage(
                                AgentConversationCodec.userTextMessage(
                                    "【执行层汇报】status=blocked（${guardDecision.reasonCode}）\n$summary\n" +
                                        "请规划层复审并决定：直接向用户说明，或修正方案后再次调用 ${AgentOrchestrator.HANDOFF_TOOL_NAME}。",
                                )
                            )
                            publishTranscript()
                            round += 1
                            continue
                        }
                    }
                    io.github.mangi.eta.core.AndroidAgentLogger.warn(
                        "loop guard hard stop: code=${guardDecision.reasonCode}, round=$round",
                    )
                    val resumeDecision = onLoopGuardHardStop?.invoke(guardDecision)
                    if (resumeDecision != null && resumeDecision.contains("继续")) {
                        // 同 run 内继续：不新增 UI 消息，只在模型上下文里补一句用户已确认。
                        loopGuard?.reset()
                        context.userAppended()
                        messages.put(
                            AgentConversationCodec.userTextMessage(
                                "用户已确认：继续执行。请沿用当前进度与上下文继续处理，不要重复已经完成或已经验证过的操作。",
                            )
                        )
                        round += 1
                        continue
                    }
                    appendMessage(
                        JSONObject()
                            .put("role", "assistant")
                            .put("content", summary)
                            .put("_eta_message_id", "assistant-$operationId-guard-$round")
                    )
                    publishTranscript()
                    if (purpose.allowsTools) {
                        context.compact(final = true)
                        pruneOrphanedSessionState()
                    }
                    onEvent(AgentEvent.RunFinished(round = round, contentChars = summary.length))
                    return Result(
                        content = summary,
                        reasoningContent = reasoningSnapshot(),
                        sensitiveToolCallIds = sensitiveToolCallIds.toSet(),
                    )
                }
                round += 1
                continue
            }

            // 本轮用到了 fetch_url / web_search：把真实来源补挂到最后那个文本块上。
            // 工具结果要等批次执行完才知道，所以只能在这里补发一次 AssistantBlockEnd。
            if (lastTextBlockIndex != null && (fetchedWebSources.isNotEmpty() || searchedWebSources.isNotEmpty())) {
                val localSources = CitationFormatter.merge(fetchedWebSources, searchedWebSources)
                if (localSources.isNotEmpty()) {
                    onEvent(
                        AgentEvent.AssistantBlockEnd(
                            round = round,
                            kind = AgentEvent.AssistantBlockKind.TEXT,
                            index = lastTextBlockIndex!!,
                            contentChars = lastTextBlockChars,
                            sources = localSources,
                        ),
                    )
                }
                fetchedWebSources.clear()
                searchedWebSources.clear()
            }

            publishTranscript()

            // assistant 已自然结束时再检查 steering。这样补充消息不会丢掉刚完成的回答。
            if (purpose.allowsTools && appendPendingSteeringOrSeal()) {
                round += 1
                continue
            }

            val content = assistantMessage.optString("content").trim()
            if (content.isBlank() || content == "null") {
                val finishReason = assistantMessage.optString("finish_reason")
                val message = if (finishReason.isNotBlank()) {
                    AppStrings.get(
                        R.string.loop_err_empty_response_reason,
                        "模型接口第 %1\$d 轮返回为空：%2\$s",
                        round,
                        finishReason,
                    )
                } else {
                    AppStrings.get(
                        R.string.loop_err_empty_response,
                        "模型接口第 %1\$d 轮返回为空",
                        round,
                    )
                }
                error(message)
            }

            publishTranscript()
            if (purpose.allowsTools) {
                context.compact(final = true)
                pruneOrphanedSessionState()
            }
            val finalStopReason = if (providerResponse.stopReason == AssistantStopReason.OUTPUT_LIMIT) {
                "output_limit"
            } else {
                providerResponse.stopReason.name.lowercase()
            }
            onEvent(
                AgentEvent.RunFinished(
                    round = round,
                    contentChars = content.length,
                    stopReason = finalStopReason,
                ),
            )
            return Result(
                content = content,
                reasoningContent = reasoningSnapshot(),
                sensitiveToolCallIds = sensitiveToolCallIds.toSet(),
            )
        }
    }

    /**
     * 拒答或过滤会在流中途截断回复，半截正文、思考块和工具调用都不能进入上下文：
     * 带着被截断的签名块继续请求会被上游判定为改动了 thinking 块，同一会话随后每轮都会 400。
     * 因此不写入 history、不执行工具，直接结束本次运行，由用户改写请求或换模型。
     */
    private fun rejectContentFilter(response: ProviderResponse) {
        if (response.stopReason != AssistantStopReason.CONTENT_FILTER) return
        val explanation = AgentMessageCodecCompat.toJsonObject(response.assistantMessage).optJSONObject("stop_details")
            ?.let { details -> details.optString("explanation").takeUnless { details.isNull("explanation") } }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        throw AgentModelFailure(
            "MODEL_CONTENT_FILTER",
            false,
            if (explanation != null) {
                AppStrings.get(
                    R.string.loop_err_content_filter_detail,
                    "模型服务商拦截了本次回复，未完成的内容已丢弃。服务商说明：%1\$s请修改或删除触发拦截的请求后重试，或换用其他模型。",
                    explanation,
                )
            } else {
                AppStrings.get(
                    R.string.loop_err_content_filter,
                    "模型服务商拦截了本次回复，未完成的内容已丢弃。请修改或删除触发拦截的请求后重试，或换用其他模型。",
                )
            },
        )
    }

    private fun validateChatResponse(response: ProviderResponse) {
        val message = AgentMessageCodecCompat.toJsonObject(response.assistantMessage)
        if (AgentConversationCodec.parseToolCalls(message).isNotEmpty()) return
        val content = message.optString("content").trim()
        if (content.isNotBlank() && content != "null") return
        throw when (response.stopReason) {
            AssistantStopReason.OUTPUT_LIMIT ->
                AgentModelFailure(
                    "MODEL_OUTPUT_LIMIT",
                    false,
                    AppStrings.get(
                        R.string.loop_err_output_limit,
                        "模型输出额度已耗尽但未生成正文，请检查输出上限或降低思考强度。",
                    ),
                )
            else -> AgentModelFailure(
                "MODEL_EMPTY_RESPONSE",
                false,
                AppStrings.get(
                    R.string.loop_err_empty_model_response,
                    "模型未返回正文或工具调用，请检查服务商状态。",
                ),
            )
        }
    }

    private fun appendPendingSteeringMessage(): Boolean {
        val supplement = runController.pollSteeringMessage() ?: return false
        appendMessageBeforePendingObservation(steeringMessage(supplement))
        context.userAppended()
        turnMetrics.reset()
        return true
    }

    private fun appendPendingSteeringOrSeal(): Boolean {
        val supplement = runController.pollSteeringOrSeal() ?: return false
        appendMessageBeforePendingObservation(steeringMessage(supplement))
        context.userAppended()
        turnMetrics.reset()
        return true
    }

    /**
     * 从本地网页工具结果里抽真实来源。
     *
     * 只认 `fetch_url` 与 `web_search`，且必须 `ok=true`：失败结果里的 url 可能是
     * 模型编的或者是被拒的目标，不该出现在参考来源里。
     */
    private fun collectLocalWebSources(outcome: ToolOutcome) {
        val name = if (outcome.call.name == AgentToolLoadout.GATEWAY_TOOL_NAME) {
            AgentToolLoadout.unwrapCall(outcome.call.argumentsJson)?.first ?: outcome.call.name
        } else {
            outcome.call.name
        }
        if (name != "fetch_url" && name != "web_search") return
        val payload = runCatching { JSONObject(outcome.result.content) }.getOrNull() ?: return
        if (!payload.optBoolean("ok", false)) return
        if (name == "fetch_url") {
            val url = payload.optString("final_url").ifBlank { payload.optString("requested_url") }
            val title = if (payload.isNull("title")) "" else payload.optString("title")
            if (url.isNotBlank()) fetchedWebSources += CitationSource(url = url, title = title)
            return
        }
        val results = payload.optJSONArray("results") ?: return
        for (index in 0 until results.length()) {
            val item = results.optJSONObject(index) ?: continue
            val url = item.optString("url")
            val title = if (item.isNull("title")) "" else item.optString("title")
            if (url.isNotBlank()) searchedWebSources += CitationSource(url = url, title = title)
        }
    }

    private fun steeringPrompt(supplement: String): String {
        val text = supplement.trim()
        if (text.isNotEmpty()) {
            return "用户补充指令：$text\n\n请基于当前任务上下文继续执行，不要从头重复已经完成或已经验证过的操作。"
        }
        return "用户补充了一张图片，请结合它继续当前任务；不要从头重复已经完成或已经验证过的操作。"
    }

    private fun steeringMessage(supplement: AgentRunController.SteeringMessage): JSONObject {
        val prompt = steeringPrompt(supplement.text)
        val images = supplement.images.map { reference ->
            AgentModelClient.ModelImage(
                reference = reference,
                mimeType = "image/jpeg",
                bytes = reference.length,
                source = "user_steer",
            )
        }
        val message = if (images.isEmpty()) {
            AgentConversationCodec.userTextMessage(prompt)
        } else {
            AgentConversationCodec.userMessage(prompt, images)
        }
        return message
            .put("_eta_message_id", "user-$operationId-supplement-${++supplementIndex}")
            .put("_eta_steering", true)
    }

    private fun executeToolBatch(
        round: Int,
        toolCalls: List<AgentModelClient.ToolCall>,
        stopReason: AssistantStopReason,
    ): List<ToolOutcome> {
        if (stopReason != AssistantStopReason.TOOL_USE) {
            return toolCalls.map { call ->
                when (stopReason) {
                    AssistantStopReason.OUTPUT_LIMIT -> rejectedToolOutcome(
                        round, call, "TRUNCATED_TOOL_CALL",
                        "模型输出达到长度上限，工具参数可能不完整；本次调用未执行，请重新提交完整参数。",
                    )
                    else -> rejectedToolOutcome(
                        round, call, "UNEXPECTED_TOOL_CALL",
                        "模型在 ${stopReason.name} 终止状态下返回了工具调用；本批调用未执行，请重新规划。",
                    )
                }
            }
        }

        val outcomes = mutableListOf<ToolOutcome>()
        var index = 0
        while (index < toolCalls.size) {
            val current = toolCalls[index]
            if (current.name == AgentSubagentToolCatalog.TOOL_NAME && current.name in availableToolNames) {
                val parallelBatch = mutableListOf<AgentModelClient.ToolCall>()
                while (
                    index < toolCalls.size &&
                    toolCalls[index].name == AgentSubagentToolCatalog.TOOL_NAME &&
                    toolCalls[index].name in availableToolNames
                ) {
                    parallelBatch += toolCalls[index].copy(round = round)
                    index += 1
                }
                if (parallelBatch.size == 1) {
                    outcomes += executeTool(round, parallelBatch.single())
                } else {
                    outcomes += executeParallelBatch(
                        round = round,
                        calls = parallelBatch,
                        maxConcurrency = null,
                        cancelCode = "SUBAGENT_CANCELLED",
                    )
                }
            } else if (current.name in CONCURRENT_READ_ONLY_TOOLS && current.name in availableToolNames) {
                val readOnlyBatch = mutableListOf<AgentModelClient.ToolCall>()
                while (
                    index < toolCalls.size &&
                    toolCalls[index].name in CONCURRENT_READ_ONLY_TOOLS &&
                    toolCalls[index].name in availableToolNames
                ) {
                    readOnlyBatch += toolCalls[index].copy(round = round)
                    index += 1
                }
                val allDistinct = readOnlyBatch
                    .map { it.name to AgentLoopGuard.normalizeArgsSignature(it.argumentsJson) }
                    .distinct()
                    .size == readOnlyBatch.size
                if (readOnlyBatch.size == 1 || !allDistinct) {
                    readOnlyBatch.forEach { outcomes += executeTool(round, it) }
                } else {
                    outcomes += executeParallelBatch(
                        round = round,
                        calls = readOnlyBatch,
                        maxConcurrency = READ_ONLY_CONCURRENCY_LIMIT,
                        cancelCode = "TOOL_CANCELLED",
                    )
                }
            } else {
                outcomes += executeTool(round, current.copy(round = round))
                index += 1
            }
        }
        return outcomes
    }

    private fun executeParallelBatch(
        round: Int,
        calls: List<AgentModelClient.ToolCall>,
        maxConcurrency: Int?,
        cancelCode: String,
    ): List<ToolOutcome> {
        runController.throwIfCancelled()
        calls.forEach { toolCall ->
            synchronized(toolBatchLock) {
                onEvent(
                    AgentEvent.ToolStarted(
                        round = round,
                        toolCallId = toolCall.id,
                        name = toolCall.name,
                        argsPreview = traceFormatter.summarizeArguments(toolCall),
                        command = traceFormatter.displayCommand(toolCall),
                    ),
                )
            }
        }
        val semaphore = maxConcurrency?.let { Semaphore(permits = it) }
        val outcomes = runBlocking(Dispatchers.IO) {
            supervisorScope {
                calls.map { toolCall ->
                    async {
                        val runCall: suspend () -> ToolOutcome = {
                            val toolStartMs = monotonicNowMs()
                            val result = try {
                                toolExecutor.execute(toolCall)
                            } catch (throwable: Exception) {
                                if (runController.isCancelled) {
                                    AgentModelClient.ToolResult(
                                        content = JSONObject()
                                            .put("ok", false)
                                            .put("code", cancelCode)
                                            .put("message", "已停止")
                                            .toString(),
                                    )
                                } else {
                                    AgentModelClient.ToolResult(
                                        content = JSONObject()
                                            .put("ok", false)
                                            .put("code", "TOOL_ERROR")
                                            .put("message", throwable.message ?: throwable.javaClass.simpleName)
                                            .toString(),
                                    )
                                }
                            }
                            val elapsedMs = (monotonicNowMs() - toolStartMs).coerceAtLeast(0L)
                            synchronized(toolBatchLock) {
                                if (result.sensitive || AgentSensitiveToolPolicy.isSensitive(toolCall.name)) {
                                    sensitiveToolCallIds += toolCall.id
                                }
                                if (!runController.isCancelled) {
                                    turnMetrics.recordToolMs(elapsedMs)
                                    emitToolFinished(round, toolCall, result)
                                    emitUsageSnapshot(round)
                                }
                            }
                            ToolOutcome(toolCall, result)
                        }
                        if (semaphore != null) {
                            semaphore.withPermit { runCall() }
                        } else {
                            runCall()
                        }
                    }
                }.awaitAll()
            }
        }
        runController.throwIfCancelled()
        return outcomes
    }

    private fun executeTool(
        round: Int,
        toolCall: AgentModelClient.ToolCall,
    ): ToolOutcome {
        runController.throwIfCancelled()
        if (toolCall.name !in availableToolNames) {
            // 报错要能让模型自己改对：附上「旧名 → 新入口」的提示（本次实测 wait 就是这种情况），
            // 并列出本轮真正可用的工具名，避免模型反复发同一个错名字。
            val consolidationHint = CONSOLIDATED_NAME_HINTS[toolCall.name]?.let {
                "「${toolCall.name}」已合并到 $it；"
            }.orEmpty()
            val deferredHint = missingToolHint?.invoke(toolCall.name)
            return rejectedToolOutcome(
                round = round,
                toolCall = toolCall,
                code = "TOOL_NOT_AVAILABLE",
                message = deferredHint ?: AgentOrchestrator.unavailableToolMessage(
                    toolName = toolCall.name,
                    code = "TOOL_NOT_AVAILABLE",
                    availableNames = availableToolNames,
                    consolidationHint = consolidationHint,
                    mode = orchestratorMode,
                ),
            )
        }
        val roundCall = if (toolCall.round == round) toolCall else toolCall.copy(round = round)
        onEvent(
            AgentEvent.ToolStarted(
                round = round,
                toolCallId = roundCall.id,
                name = roundCall.name,
                argsPreview = traceFormatter.summarizeArguments(roundCall),
                command = traceFormatter.displayCommand(roundCall),
            )
        )

        val toolStartMs = monotonicNowMs()
        val result = try {
            toolExecutor.execute(roundCall)
        } catch (throwable: Exception) {
            runController.throwIfCancelled()
            AgentModelClient.ToolResult(
                content = JSONObject()
                    .put("ok", false)
                    .put("code", "TOOL_ERROR")
                    .put("message", throwable.message ?: throwable.javaClass.simpleName)
                    .toString(),
            )
        }
        turnMetrics.recordToolMs((monotonicNowMs() - toolStartMs).coerceAtLeast(0L))
        emitUsageSnapshot(round)
        if (result.sensitive || AgentSensitiveToolPolicy.isSensitive(roundCall.name)) {
            sensitiveToolCallIds += roundCall.id
        }

        emitToolFinished(round, roundCall, result)
        return ToolOutcome(roundCall, result)
    }

    private fun rejectedToolOutcome(
        round: Int,
        toolCall: AgentModelClient.ToolCall,
        code: String,
        message: String,
    ): ToolOutcome {
        onEvent(
            AgentEvent.ToolStarted(
                round = round,
                toolCallId = toolCall.id,
                name = toolCall.name,
                argsPreview = traceFormatter.summarizeArguments(toolCall),
                command = traceFormatter.displayCommand(toolCall),
            )
        )
        val result = AgentModelClient.ToolResult(
            content = JSONObject()
                .put("ok", false)
                .put("code", code)
                .put("message", message)
                .toString(),
            sensitive = AgentSensitiveToolPolicy.isSensitive(toolCall.name),
        )
        if (result.sensitive) sensitiveToolCallIds += toolCall.id
        emitToolFinished(round, toolCall, result)
        return ToolOutcome(toolCall, result)
    }

    /**
     * 把「本轮可用工具」目录块写进最后一条系统消息（贴在 systemCount 内，不新增消息，
     * 不破坏 systemCount 语义与缓存前缀）。目录没变时文本逐字节稳定。
     */
    private fun applyRoundToolCatalog() {
        if (!purpose.allowsTools || systemCount <= 0 || messages.length() == 0) return
        val index = (systemCount - 1).coerceAtMost(messages.length() - 1)
        if (index < 0) return
        val message = messages.optJSONObject(index) ?: return
        if (message.optString("role") != "system") return
        val content = stripRoundToolCatalog(message.optString("content"))
        if (availableToolNames.isEmpty()) {
            message.put("content", content)
            return
        }
        val block = AgentOrchestrator.roundToolCatalog(availableToolNames, orchestratorMode)
        message.put("content", if (content.isBlank()) block else "$content\n\n$block")
    }

    private fun stripRoundToolCatalog(content: String): String {
        val start = content.indexOf(AgentOrchestrator.ROUND_CATALOG_START)
        if (start < 0) return content
        val end = content.indexOf(AgentOrchestrator.ROUND_CATALOG_END, start)
        if (end < 0) return content
        return (content.substring(0, start) + content.substring(end + AgentOrchestrator.ROUND_CATALOG_END.length))
            .trim()
    }

    /** 把冻结方案的 steps 同步到实时任务清单（驱动底部 TaskProgressBar）。 */
    private fun pushOrchestratorTaskList() {
        if (orchestratorPlanSteps.isEmpty()) return
        val tasks = org.json.JSONArray()
        orchestratorPlanSteps.forEachIndexed { index, step ->
            val status = when {
                orchestratorTaskFailed && index == orchestratorTaskCompleted -> "failed"
                orchestratorTaskFailed -> if (index < orchestratorTaskCompleted) "completed" else "pending"
                index < orchestratorTaskCompleted -> "completed"
                index == orchestratorTaskCompleted -> "in_progress"
                else -> "pending"
            }
            tasks.put(
                JSONObject()
                    .put("id", "orch-step-${index + 1}")
                    .put("title", step)
                    .put("status", status)
            )
        }
        val args = JSONObject().put("tasks", tasks)
        orchestratorTaskSeq += 1
        val call = AgentModelClient.ToolCall(
            id = "orch-task-$operationId-$orchestratorTaskSeq",
            name = "update_task_list",
            argumentsJson = args.toString(),
        )
        runCatching { toolExecutor.execute(call) }
    }

    private fun orchestratorSnapshotJson(running: Boolean): String {
        val snapshot = SubagentActivitySnapshot(
            subagentId = orchestratorSubagentId,
            subagentType = "executor",
            description = orchestratorGoal,
            prompt = "",
            status = if (running) SubagentActivitySnapshot.STATUS_RUNNING else SubagentActivitySnapshot.STATUS_COMPLETED,
            currentAction = if (running) "执行中" else "已完成",
            steps = orchestratorSteps.toList(),
            totalToolSteps = orchestratorSteps.size,
        )
        return snapshot.encodeForWire()
    }

    private fun emitOrchestratorProgress(
        round: Int,
        running: Boolean,
        currentAction: String,
        output: String = "",
        status: String? = null,
    ) {
        val callId = orchestratorHandoffCall?.id ?: return
        val snapshot = SubagentActivitySnapshot(
            subagentId = orchestratorSubagentId,
            subagentType = "executor",
            description = orchestratorGoal,
            prompt = "",
            status = status ?: if (running) SubagentActivitySnapshot.STATUS_RUNNING else SubagentActivitySnapshot.STATUS_COMPLETED,
            currentAction = currentAction,
            steps = orchestratorSteps.toList(),
            output = output,
            totalToolSteps = orchestratorSteps.size,
        )
        onEvent(
            AgentEvent.SubagentProgress(
                round = round,
                toolCallId = callId,
                subagentId = orchestratorSubagentId,
                subagentType = "executor",
                snapshotJson = snapshot.encodeForWire(),
            )
        )
    }

    /** 把规划层消息备份恢复回来，并补上 handoff 工具结果，保证工具调用配对闭合。 */
    private fun restorePlannerMessages(handoffResult: String) {
        val backup = plannerMessagesBackup ?: return
        while (messages.length() > 0) messages.remove(messages.length() - 1)
        for (i in 0 until backup.length()) {
            messages.put(JSONObject(backup.getJSONObject(i).toString()))
        }
        val handoffCall = orchestratorHandoffCall
        if (handoffCall != null) {
            messages.put(
                AgentConversationCodec.toolResultMessage(
                    handoffCall,
                    AgentModelClient.ToolResult(content = handoffResult),
                )
            )
        }
        plannerMessagesBackup = null
        orchestratorHandoffCall = null
    }

    /** 每一步工具完成后立即刷新实时用量，不等下一轮模型响应。 */
    private fun emitUsageSnapshot(round: Int) {
        val usage = turnMetrics.snapshot()
        if (!usage.isEmpty) {
            onEvent(AgentEvent.UsageReceived(round = round, usage = usage))
        }
    }

    private fun emitToolFinished(
        round: Int,
        toolCall: AgentModelClient.ToolCall,
        result: AgentModelClient.ToolResult,
    ) {
        if (orchestratorMode == "executor" && toolCall.name != AgentOrchestrator.REPORT_TOOL_NAME) {
            val ok = traceFormatter.isSuccessResult(result)
            orchestratorSteps += SubagentStepSnapshot(
                id = toolCall.id,
                kind = SubagentStepSnapshot.KIND_TOOL,
                title = toolCall.name,
                detail = traceFormatter.summarizeResult(toolCall.name, result).take(120),
                status = if (ok) SubagentStepSnapshot.STATUS_SUCCESS else SubagentStepSnapshot.STATUS_FAILED,
                toolName = toolCall.name,
            )
            if (orchestratorPlanSteps.isNotEmpty() && orchestratorTaskCompleted < orchestratorPlanSteps.size) {
                orchestratorTaskCompleted += 1
                pushOrchestratorTaskList()
            }
            emitOrchestratorProgress(round, running = true, currentAction = "正在执行 ${toolCall.name}")
        }
        onEvent(
            AgentEvent.ToolFinished(
                round = round,
                toolCallId = toolCall.id,
                name = toolCall.name,
                resultSummary = traceFormatter.summarizeResult(toolCall.name, result),
                imageCount = result.images.size,
                imageBytes = result.images.sumOf { it.bytes },
                success = traceFormatter.isSuccessResult(result),
                command = result.command,
            )
        )
    }

    private fun appendToolImages(
        round: Int,
        outcomes: List<ToolOutcome>,
    ) {
        // 每个已完成结果立即落盘；图片观察仍统一放在完整工具批次之后。
        val imageOutcomes = outcomes.filter { outcome -> outcome.result.images.isNotEmpty() }
        if (imageOutcomes.isEmpty()) {
            return
        }

        // 工具截图按 append-only 保留并在同会话跨 Run 复用：既维持前缀稳定命中 Prompt Cache，又让模型可回看多页截图；
        // 持久化 transcript 仅保留轻文本，二进制图片独立存入有界会话缓存。
        if (provider.capabilities.toolResultImages) {
            imageOutcomes.forEach { outcome ->
                // 若服务商跨轮复用同一 toolCallId，改用唯一 messageId 避免覆盖前轮截图破坏前缀缓存。
                val imageKey = if (outcome.call.id in retainedToolResultImages && outcome.messageId.isNotBlank()) {
                    outcome.messageId
                } else {
                    outcome.call.id
                }
                retainedToolResultImages[imageKey] = outcome.result.images
                sessionCache?.recordToolImages(sessionId, imageKey, outcome.result.images)
            }
        } else {
            val toolNames = imageOutcomes.map { it.call.name }.distinct().joinToString(", ")
            messages.put(
                AgentConversationCodec.userMessage(
                    text = "Latest observation image(s) returned by tool(s): $toolNames.",
                    images = imageOutcomes.flatMap { it.result.images },
                ).put("_eta_observation", true)
            )
        }

        imageOutcomes.forEach { outcome ->
            onEvent(
                AgentEvent.ToolImagesAttached(
                    round = round,
                    toolName = outcome.call.name,
                    imageCount = outcome.result.images.size,
                    imageBytes = outcome.result.images.sumOf { it.bytes },
                )
            )
        }
    }

    private fun ProviderEvent.toAgentEvent(round: Int): AgentEvent? =
        when (this) {
            ProviderEvent.RequestStarted -> AgentEvent.ProviderRequestStarted(round)
            is ProviderEvent.ResponseHeaders -> AgentEvent.ProviderResponseStarted(round, httpCode)
            is ProviderEvent.BlockStart -> AgentEvent.AssistantBlockStart(
                round = round,
                kind = kind.toRuntimeKind(),
                index = index,
                blockId = blockId,
                name = name,
                startedAtEpochMs = if (kind == AssistantBlockKind.THINKING) System.currentTimeMillis() else null,
            )
            is ProviderEvent.BlockDelta -> AgentEvent.AssistantBlockDelta(
                round = round,
                kind = kind.toRuntimeKind(),
                index = index,
                deltaChars = delta.length,
                delta = delta,
            )
            is ProviderEvent.BlockEnd -> AgentEvent.AssistantBlockEnd(
                round = round,
                kind = kind.toRuntimeKind(),
                index = index,
                blockId = blockId,
                name = name,
                contentChars = content.length,
                sources = sources,
                replacementContent = content.takeIf { replaceContent },
                elapsedMs = if (kind == AssistantBlockKind.THINKING) {
                    thinkingBlockStartMs.remove(round to index)
                        ?.let { startedAt -> (monotonicNowMs() - startedAt).coerceAtLeast(0L) }
                } else {
                    null
                },
            )
            is ProviderEvent.Usage -> AgentEvent.UsageReceived(round = round, usage = usage)
            is ProviderEvent.HostedToolStarted -> AgentEvent.HostedToolStarted(
                round = round,
                toolCallId = id,
                name = name,
            )
            is ProviderEvent.HostedToolFinished -> AgentEvent.HostedToolFinished(
                round = round,
                toolCallId = id,
                name = name,
                success = success,
            )
            is ProviderEvent.Completed -> null
        }

    private fun AssistantBlockKind.toRuntimeKind(): AgentEvent.AssistantBlockKind =
        when (this) {
            AssistantBlockKind.TEXT -> AgentEvent.AssistantBlockKind.TEXT
            AssistantBlockKind.THINKING -> AgentEvent.AssistantBlockKind.THINKING
            AssistantBlockKind.TOOL_CALL -> AgentEvent.AssistantBlockKind.TOOL_CALL
        }

    private fun monotonicNowMs(): Long = System.nanoTime() / 1_000_000L

    private class TurnMetricsAccumulator {
        private var stepCount: Int = 0
        private var llmMs: Long = 0L
        private var toolMs: Long = 0L
        private var ttftMs: Long = 0L
        private var ttftSteps: Int = 0
        private var decodeMs: Long = 0L
        private var decodeTokens: Int = 0
        private var contextTokens: Int? = null
        private var inputTokens: Int? = null
        private var outputTokens: Int? = null
        private var reasoningTokens: Int? = null
        private var cachedTokens: Int? = null
        private var cacheWriteTokens: Int? = null

        fun reset() {
            stepCount = 0
            llmMs = 0L
            toolMs = 0L
            ttftMs = 0L
            ttftSteps = 0
            decodeMs = 0L
            decodeTokens = 0
            contextTokens = null
            inputTokens = null
            outputTokens = null
            reasoningTokens = null
            cachedTokens = null
            cacheWriteTokens = null
        }

        fun recordStep(
            stepLlmMs: Long,
            stepTtftMs: Long?,
            stepDecodeMs: Long?,
            stepUsage: AgentTokenUsage?,
            stepPromptTokens: Int? = null,
        ): AgentTokenUsage {
            stepCount += 1
            llmMs += stepLlmMs.coerceAtLeast(0L)
            if (stepTtftMs != null) {
                ttftMs += stepTtftMs.coerceAtLeast(0L)
                ttftSteps += 1
            }
            val stepOut = stepUsage?.outputTokens
            if (stepDecodeMs != null && stepOut != null && stepOut > 0) {
                decodeMs += stepDecodeMs.coerceAtLeast(0L)
                decodeTokens += stepOut
            }
            stepUsage?.contextTokens?.let { contextTokens = it }
            (stepPromptTokens ?: stepUsage?.inputTokens)?.let { inputTokens = (inputTokens ?: 0) + it }
            stepUsage?.outputTokens?.let { outputTokens = (outputTokens ?: 0) + it }
            stepUsage?.reasoningTokens?.let { reasoningTokens = (reasoningTokens ?: 0) + it }
            stepUsage?.cachedTokens?.let { cachedTokens = (cachedTokens ?: 0) + it }
            stepUsage?.cacheWriteTokens?.let { cacheWriteTokens = (cacheWriteTokens ?: 0) + it }
            return AgentTokenUsage(
                contextTokens = contextTokens,
                inputTokens = inputTokens,
                outputTokens = outputTokens,
                reasoningTokens = reasoningTokens,
                cachedTokens = cachedTokens,
                cacheWriteTokens = cacheWriteTokens,
                requestKind = AgentTokenUsage.REQUEST_KIND_CHAT,
                stepCount = stepCount.takeIf { it > 0 },
                llmMs = llmMs.takeIf { stepCount > 0 },
                toolMs = toolMs.takeIf { it > 0L },
                ttftMs = ttftMs.takeIf { ttftSteps > 0 },
                ttftSteps = ttftSteps.takeIf { it > 0 },
                decodeMs = decodeMs.takeIf { decodeTokens > 0 && it > 0L },
                decodeTokens = decodeTokens.takeIf { decodeMs > 0L && it > 0 },
            )
        }

        fun snapshot(): AgentTokenUsage = AgentTokenUsage(
            contextTokens = contextTokens,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            reasoningTokens = reasoningTokens,
            cachedTokens = cachedTokens,
            cacheWriteTokens = cacheWriteTokens,
            requestKind = AgentTokenUsage.REQUEST_KIND_CHAT,
            stepCount = stepCount.takeIf { it > 0 },
            llmMs = llmMs.takeIf { stepCount > 0 || it > 0L },
            toolMs = toolMs.takeIf { it > 0L },
            ttftMs = ttftMs.takeIf { ttftSteps > 0 },
            ttftSteps = ttftSteps.takeIf { it > 0 },
            decodeMs = decodeMs.takeIf { decodeTokens > 0 && it > 0L },
            decodeTokens = decodeTokens.takeIf { decodeMs > 0L && it > 0 },
        )

        fun recordToolMs(elapsedMs: Long) {
            toolMs += elapsedMs.coerceAtLeast(0L)
        }
    }

    internal companion object {
        const val READ_ONLY_CONCURRENCY_LIMIT = 3

        val CONCURRENT_READ_ONLY_TOOLS: Set<String> = setOf(
            "read_file",
            "stat_file",
            "list_directory",
            "glob_files",
            "grep_files",
            "memory_get",
            "get_current_context",
            "skills_list",
            "skills_read",
            "skills_read_resource",
            "device_info",
            "personal_search",
            "personal_activity",
            "web_search",
            "fetch_url",
        )
    }
}
