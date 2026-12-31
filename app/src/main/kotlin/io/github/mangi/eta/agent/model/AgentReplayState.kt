package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.model.provider.EndpointKind

internal data class ProviderReplayOrigin(
    val endpoint: EndpointKind,
    val sourceType: String = "",
    val model: String = "",
) {
    fun isCompatibleWith(target: ProviderReplayOrigin): Boolean {
        if (endpoint != target.endpoint) return false
        if (sourceType.isNotBlank() && target.sourceType.isNotBlank() &&
            !sourceType.equals(target.sourceType, ignoreCase = true)
        ) {
            return false
        }
        if (model.isNotBlank() && target.model.isNotBlank() &&
            !model.trim().equals(target.model.trim(), ignoreCase = true)
        ) {
            return false
        }
        return true
    }

    companion object {
        fun of(endpoint: EndpointKind): ProviderReplayOrigin =
            ProviderReplayOrigin(endpoint = endpoint)
    }
}

/**
 * 协议专属单轮运行回放载荷。
 *
 * 全部采用深度不可变表示，公共编排层只识别签名锁与协议归属，不耦合任何具体协议的 JSON 结构。
 */
internal sealed interface ProviderReplayState {
    val origin: ProviderReplayOrigin
    val endpoint: EndpointKind
        get() = origin.endpoint
    val locksSignedToolChain: Boolean
        get() = false

    data class AnthropicSignedTurn(
        override val origin: ProviderReplayOrigin = ProviderReplayOrigin(EndpointKind.ANTHROPIC_MESSAGES),
        val hasToolCalls: Boolean = true,
    ) : ProviderReplayState {
        override val locksSignedToolChain: Boolean
            get() = hasToolCalls
    }

    data class OpenAiChatReasoning(
        val field: String? = null,
        val detailsJson: String? = null,
        val contentThinkingChunks: Boolean = false,
        override val origin: ProviderReplayOrigin = ProviderReplayOrigin(EndpointKind.CHAT_COMPLETIONS),
    ) : ProviderReplayState

    data class OpenAiResponses(
        val outputItemsJson: List<String>,
        override val origin: ProviderReplayOrigin = ProviderReplayOrigin(EndpointKind.RESPONSES),
    ) : ProviderReplayState

    data class GeminiInteractions(
        val stepsJson: List<String>,
        val hasFunctionCall: Boolean,
        override val origin: ProviderReplayOrigin = ProviderReplayOrigin(EndpointKind.GEMINI_INTERACTIONS),
    ) : ProviderReplayState {
        override val locksSignedToolChain: Boolean
            get() = hasFunctionCall
    }

    data class GeminiGenerateContent(
        val partsJson: List<String>,
        val hasFunctionCall: Boolean,
        val hasSignedFunctionCall: Boolean = false,
        override val origin: ProviderReplayOrigin = ProviderReplayOrigin(EndpointKind.GEMINI_GENERATE_CONTENT),
    ) : ProviderReplayState {
        override val locksSignedToolChain: Boolean
            get() = hasFunctionCall && hasSignedFunctionCall
    }

    data class VertexGenerateContent(
        val partsJson: List<String>,
        val hasFunctionCall: Boolean,
        override val origin: ProviderReplayOrigin = ProviderReplayOrigin(EndpointKind.VERTEX_GENERATE_CONTENT),
    ) : ProviderReplayState {
        override val locksSignedToolChain: Boolean
            get() = hasFunctionCall
    }
}
