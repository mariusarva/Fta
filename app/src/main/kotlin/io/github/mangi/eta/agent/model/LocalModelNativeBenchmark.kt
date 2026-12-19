package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.AgentTokenUsage
import io.github.mangi.eta.data.repository.LocalModelPerformanceResult
import io.github.mangi.eta.data.repository.LocalModelRecord
import io.github.mangi.eta.data.repository.LocalModelRepository
import io.github.mangi.eta.data.repository.LocalModelRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/** 内置本地模型测速：发一条最小请求量首字/总耗时与 token 速率。 */
internal object LocalModelNativeBenchmark {
    suspend fun benchmark(
        record: LocalModelRecord,
        config: AgentModelClient.ModelConfig,
        provider: AgentProviderClient = ProviderClientFactory.getClient(config),
    ): LocalModelPerformanceResult {
        val expectedProvider = when (record.runtime) {
            LocalModelRuntime.BUILT_IN_LLAMA_CPP -> LocalModelRepository.BUILTIN_GGUF_PROVIDER_ID
            LocalModelRuntime.BUILT_IN_LITERT_LM -> LocalModelRepository.BUILTIN_PROVIDER_ID
            LocalModelRuntime.BUILT_IN_MNN -> LocalModelRepository.BUILTIN_MNN_PROVIDER_ID
            else -> error("该模型不是内置文本模型")
        }
        require(config.providerId == expectedProvider && config.model == record.id) {
            "测速模型绑定不一致，请重新接入该本地模型"
        }
        val request = ProviderRequest(
            config = config.copy(
                systemPrompt = "",
                supportsImageInput = false,
                hostedWebSearchEnabled = false,
                thinkingEnabled = false,
            ),
            messages = JSONArray().put(JSONObject().put("role", "user").put("content", "Reply with exactly: OK")),
            tools = JSONArray(),
            purpose = ProviderRequestPurpose.MEMORY_EXTRACTION,
            contextOutputTokenCeiling = 16,
        )
        return withTimeout(90_000) {
            coroutineScope {
                val controller = AgentRunController()
                try {
                    withContext(Dispatchers.IO) {
                        val started = System.nanoTime()
                        var usage: AgentTokenUsage? = null
                        val response = provider.complete(request, controller) { event ->
                            if (event is ProviderEvent.Usage) usage = event.usage
                        }
                        controller.throwIfCancelled()
                        require(response.assistantMessage.optString("content").isNotBlank()) {
                            "本地模型测速没有返回文本"
                        }
                        val elapsed = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
                        val tokens = usage?.outputTokens?.takeIf { it > 0 }
                        val metrics = usage?.localRuntime
                        LocalModelPerformanceResult(
                            latencyMs = elapsed,
                            completionTokens = tokens,
                            tokensPerSecond = metrics?.tokensPerSecond?.takeIf { it.isFinite() && it > 0 }
                                ?: tokens?.let { it.toDouble() * 1000.0 / elapsed },
                            requestedBackend = record.runtimeSettings.backend.name,
                            actualBackend = metrics?.backend?.name?.takeUnless { it == "UNKNOWN" },
                            firstTokenMs = metrics?.firstTokenMs,
                            prefillMs = metrics?.prefillMs,
                            decodeMs = metrics?.decodeMs,
                            engineLoadMs = metrics?.loadMs,
                        )
                    }
                } catch (failure: Exception) {
                    currentCoroutineContext().ensureActive()
                    throw failure
                } finally {
                    controller.cancel()
                }
            }
        }
    }
}
