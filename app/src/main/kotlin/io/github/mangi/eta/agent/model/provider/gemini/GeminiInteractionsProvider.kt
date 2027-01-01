package io.github.mangi.eta.agent.model.provider.gemini

import io.github.mangi.eta.agent.runtime.AgentRunController
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import io.github.mangi.eta.agent.model.provider.AgentHttpClient
import io.github.mangi.eta.agent.model.provider.AgentModelFailure
import io.github.mangi.eta.agent.model.provider.AgentProviderClient
import io.github.mangi.eta.agent.model.provider.EndpointKind
import io.github.mangi.eta.agent.model.provider.ProviderCapabilities
import io.github.mangi.eta.agent.model.provider.ProviderEvent
import io.github.mangi.eta.agent.model.provider.ProviderHttp
import io.github.mangi.eta.agent.model.provider.ProviderRequest
import io.github.mangi.eta.agent.model.provider.ProviderRequestHeaders
import io.github.mangi.eta.agent.model.provider.ProviderResponse
import io.github.mangi.eta.agent.model.provider.ProviderUrls
import io.github.mangi.eta.agent.model.AgentMessageTransforms
import io.github.mangi.eta.agent.model.AgentMessageCodecCompat
import io.github.mangi.eta.agent.model.toOpenAiJsonArray

internal object GeminiInteractionsProvider : AgentProviderClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override val id: String = "gemini_interactions"
    override val capabilities = ProviderCapabilities(
        endpoint = EndpointKind.GEMINI_INTERACTIONS,
        streamingText = true,
        streamingToolCalls = true,
        imageInput = true,
        toolResultImages = true,
        strictTools = false,
        parallelToolCalls = true,
    )

    override fun complete(
        request: ProviderRequest,
        runController: AgentRunController,
        onEvent: (ProviderEvent) -> Unit,
    ): ProviderResponse {
        val config = request.effectiveConfig
        val preparedMessages = AgentMessageTransforms.prepareForProvider(
            messages = request.messages,
            targetEndpoint = EndpointKind.GEMINI_INTERACTIONS,
            supportsImages = true,
            toolResultImages = request.toolResultImages,
        )
        val messagesJson = AgentMessageCodecCompat.toJsonArray(preparedMessages)
        val toolsJson = request.effectiveTools.toOpenAiJsonArray()
        val headers = Headers.Builder()
            .apply {
                if (config.apiKey.isNotBlank()) add("x-goog-api-key", config.apiKey)
                ProviderRequestHeaders.mergeInto(this, config.baseUrl, config.customHeaders, request.sessionId)
                set("Content-Type", "application/json; charset=utf-8")
                set("Accept", "text/event-stream")
            }.build()
        val httpRequest = Request.Builder().url(ProviderUrls.geminiInteractionsUrl(config.baseUrl))
            .headers(headers)
            .post(
                GeminiInteractionsRequest.build(
                    config = config,
                    messages = messagesJson,
                    tools = toolsJson,
                    purpose = request.purpose,
                    toolResultImages = request.toolResultImages,
                ).toString().toRequestBody(jsonMediaType),
            )
            .build()
        runController.throwIfCancelled()
        onEvent(ProviderEvent.RequestStarted)
        return ProviderHttp.execute(
            client = AgentHttpClient.modelClient(request.purpose),
            providerId = config.providerId,
            authMode = config.authMode,
            request = httpRequest,
            controller = runController,
        ) { response ->
            onEvent(ProviderEvent.ResponseHeaders(response.code))
            if (!response.isSuccessful) throw AgentModelFailure.http(
                response.code, response.peekBody(16_384).string(), includeParameterDetails = true,
            )
            val previousAssistant = (messagesJson.length() - 1 downTo 0).firstNotNullOfOrNull {
                messagesJson.optJSONObject(it)?.takeIf { message -> message.optString("role") == "assistant" }
            }
            val assistant = GeminiInteractionsStream(onEvent).read(response.body.byteStream(), runController)
            onEvent(ProviderEvent.Completed(assistant.optString("finish_reason")))
            ProviderResponse(assistantMessage = AgentMessageCodecCompat.assistantFromJsonObject(assistant))
        }
    }
}
