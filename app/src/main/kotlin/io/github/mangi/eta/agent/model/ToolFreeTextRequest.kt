package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import io.github.mangi.eta.agent.model.provider.AgentProviderClient
import io.github.mangi.eta.agent.model.provider.AssistantBlockKind
import io.github.mangi.eta.agent.model.provider.AssistantStopReason
import io.github.mangi.eta.agent.model.provider.ProviderEvent
import io.github.mangi.eta.agent.model.provider.ProviderRequest
import io.github.mangi.eta.agent.model.provider.ProviderRequestPurpose

internal suspend fun AgentProviderClient.completeToolFreeText(
    request: ProviderRequest,
    timeoutMs: Long,
): String? = withTimeout(timeoutMs) {
    val controller = AgentRunController()
    // Provider 可能阻塞在 HTTP 流读取上，取消协程时也要中止底层连接。
    val work = async(Dispatchers.IO) {
        val response = complete(request, controller) { event ->
            if (event is ProviderEvent.HostedToolStarted ||
                (event is ProviderEvent.BlockStart && event.kind == AssistantBlockKind.TOOL_CALL)
            ) {
                throw IllegalStateException("unexpected_tool_call")
            }
        }
        if (response.stopReason != AssistantStopReason.END_TURN) {
            if (request.purpose == ProviderRequestPurpose.INPUT_PREDICTION) {
                AndroidAgentLogger.info(
                    "input_prediction skip reason=stop_reason value=${response.stopReason.name}"
                )
            }
            return@async null
        }
        val message = AgentMessageCodecCompat.toJsonObject(response.assistantMessage)
        if (request.purpose == ProviderRequestPurpose.INPUT_PREDICTION &&
            (message.optString("refusal").isNotBlank() ||
                message.optString("refusal_explanation").isNotBlank() ||
                (message.optJSONArray("tool_calls")?.length() ?: 0) > 0)
        ) {
            AndroidAgentLogger.info(
                "input_prediction skip reason=refusal toolCalls=${message.optJSONArray("tool_calls")?.length() ?: 0}"
            )
            return@async null
        }
        message.optString("content").also { content ->
            if (request.purpose == ProviderRequestPurpose.INPUT_PREDICTION && content.isBlank()) {
                AndroidAgentLogger.info("input_prediction skip reason=empty_content")
            }
        }
    }
    try {
        work.await()
    } catch (cancelled: CancellationException) {
        controller.cancel()
        throw cancelled
    }
}
