package io.github.mangi.eta.agent.model.provider

import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.AgentRunController

/** 重试只包围模型请求；完整响应返回前不提交历史或执行本地工具。 */
internal class AgentModelRetry(
    private val waitBeforeRetry: (AgentRunController, Long) -> Unit = { controller, delay ->
        controller.awaitRetryDelay(delay)
    },
    private val maxRetries: Int = MAX_RETRIES,
) {
    data class Result(val round: Int, val response: ProviderResponse)

    fun complete(
        initialRound: Int,
        request: ProviderRequest,
        provider: AgentProviderClient,
        controller: AgentRunController,
        onEvent: (AgentEvent) -> Unit,
        onProviderEvent: (Int, ProviderEvent) -> Unit,
        discardAttemptReasoning: () -> Unit,
    ): Result {
        var round = initialRound
        var retries = 0
        while (true) {
            controller.throwIfCancelled()
            onEvent(AgentEvent.RoundStarted(round, request.messages.length()))
            var hostedToolStarted = false
            var callbackFailed = false
            try {
                val response = provider.complete(request, controller) { event ->
                    if (event is ProviderEvent.HostedToolStarted) hostedToolStarted = true
                    try {
                        onProviderEvent(round, event)
                    } catch (failure: Exception) {
                        callbackFailed = true
                        throw failure
                    }
                }
                return Result(round, response)
            } catch (failure: Exception) {
                controller.throwIfCancelled()
                if (callbackFailed || Thread.currentThread().isInterrupted) throw failure
                val classified = AgentModelFailure.transport(failure) ?: throw failure
                if (hostedToolStarted) throw AgentModelFailure(
                    classified.code, false, classified.message.orEmpty(), classified,
                )
                if (!classified.retryable) throw classified
                if (retries == maxRetries) {
                    throw AgentModelFailure(
                        classified.code, false,
                        "${classified.message} 已重试 $maxRetries 次仍未恢复，已保留此前完成的工具结果。",
                        classified,
                    )
                }
                retries += 1
                // 传输类（断连/超时/半截流）多数是网络切换，几百毫秒就能恢复：短退避、快重试。
                // HTTP 类（429/5xx）是服务端压力，退避要长，避免把限流放大。
                val transport = classified.code in TRANSPORT_RETRY_CODES
                val baseDelay = if (transport) TRANSPORT_BASE_DELAY_MS else BASE_DELAY_MS
                val capDelay = if (transport) TRANSPORT_MAX_DELAY_MS else MAX_DELAY_MS
                val delayMs = minOf(baseDelay shl (retries - 1), capDelay)
                onEvent(AgentEvent.ModelRetryScheduled(round, retries, maxRetries, delayMs.toInt(), classified.code))
                waitBeforeRetry(controller, delayMs)
                controller.throwIfCancelled()
                // 展示保留失败尝试，模型上下文与最终思考摘要只接纳成功尝试。
                discardAttemptReasoning()
                round += 1
            }
        }
    }

    companion object {
        private const val MAX_RETRIES = 8
        private const val BASE_DELAY_MS = 2_000L
        private const val MAX_DELAY_MS = 60_000L
        private const val TRANSPORT_BASE_DELAY_MS = 500L
        private const val TRANSPORT_MAX_DELAY_MS = 15_000L
        private val TRANSPORT_RETRY_CODES = setOf(
            "MODEL_CONNECTION_FAILED",
            "MODEL_TIMEOUT",
            "STREAM_INCOMPLETE",
        )
    }
}
