package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.data.model.GeminiEndpointMode
import io.github.mangi.eta.data.model.ProviderTypes
import io.github.mangi.eta.data.model.OpenAiEndpointMode
import io.github.mangi.eta.data.provider.ProviderConnectionProfile
import io.github.mangi.eta.data.repository.LocalModelRepository
import kotlinx.coroutines.runBlocking

internal object ProviderClientFactory {

    private class BlockingLocalProvider(
        private val delegate: SuspendingAgentProviderClient,
    ) : AgentProviderClient {
        override val id: String get() = delegate.id
        override val capabilities: ProviderCapabilities get() = delegate.capabilities
        override fun complete(
            request: ProviderRequest,
            runController: AgentRunController,
            onEvent: (ProviderEvent) -> Unit,
        ): ProviderResponse = runBlocking { delegate.completeSuspend(request, runController, onEvent) }
    }

    fun getClient(config: AgentModelClient.ModelConfig): AgentProviderClient {
        if (config.providerId == LocalModelRepository.BUILTIN_PROVIDER_ID) {
            return BlockingLocalProvider(LiteRtLmAgentProvider)
        }
        if (config.providerId == LocalModelRepository.BUILTIN_GGUF_PROVIDER_ID) {
            return BlockingLocalProvider(LlamaCppAgentProvider)
        }
        if (config.providerId == LocalModelRepository.BUILTIN_MNN_PROVIDER_ID) {
            return BlockingLocalProvider(MnnAgentProvider)
        }
        ProviderConnectionProfile.forAuthMode(config.authMode)?.let { profile ->
            return when (profile.endpointMode) {
                OpenAiEndpointMode.RESPONSES -> OpenAiResponsesProvider
                else -> OpenAiChatCompletionsProvider
            }
        }
        return when (config.providerType) {
            ProviderTypes.OPENAI_COMPATIBLE -> when (config.openAiEndpointMode) {
                OpenAiEndpointMode.RESPONSES -> OpenAiResponsesProvider
                else -> OpenAiChatCompletionsProvider
            }
            ProviderTypes.ANTHROPIC -> AnthropicMessagesProvider
            ProviderTypes.GEMINI -> when (GeminiEndpointMode.normalize(config.geminiEndpointMode)) {
                GeminiEndpointMode.VERTEX_AI -> VertexGenerateContentProvider
                else -> GeminiInteractionsProvider
            }
            else -> error("不支持的 Provider 协议类型：${config.providerType}")
        }
    }
}
