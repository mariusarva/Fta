package io.github.mangi.eta.agent.model

import android.content.res.AssetManager
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.provider.AgentProviderClient
import io.github.mangi.eta.agent.model.provider.ProviderClientFactory
import io.github.mangi.eta.agent.model.provider.ProviderRequest
import io.github.mangi.eta.agent.model.provider.ProviderRequestPurpose

internal class InputPredictionGenerator(
    assets: AssetManager,
    private val providerFor: (AgentModelClient.ModelConfig) -> AgentProviderClient = ProviderClientFactory::getClient,
) {
    private val prompt by lazy {
        assets.open("prompt_suggestion.txt").bufferedReader().use { it.readText() }
    }

    suspend fun generate(
        config: AgentModelClient.ModelConfig,
        history: List<AgentModelClient.ConversationMessage>,
        assistantReply: String,
        userMessages: Map<String, String>,
    ): String? = withContext(Dispatchers.IO) {
        val window = config.knownContextWindow
        val requestConfig: AgentModelClient.ModelConfig
        val inputBudget: Int
        if (window == null) {
            requestConfig = config
            inputBudget = UNKNOWN_WINDOW_INPUT_TOKENS
        } else {
            // 思考和正文共用输出额度，目录中的输出上限可能与整个窗口一样大。
            // 预测是短文本，思考预算也要封顶，避免网关按超大 max_tokens 做计费预检报 429。
            val reasoning = config.effectiveReasoningEffort.enablesReasoning
            val limit = minOf(window / 2, config.knownMaxOutputTokens ?: window)
            val outputTokens = if (reasoning) minOf(limit, MAX_REASONING_OUTPUT_TOKENS) else minOf(limit, MAX_ANSWER_TOKENS)
            inputBudget = (window * CONTEXT_USAGE_RATIO).toInt() - outputTokens
            val capabilities = config.reasoningCapabilities
            val requestCapabilities = if (reasoning && capabilities != null) {
                // 部分协议还会单独发送思考预算，须在协议收紧输出后给正文留出空间。
                val output = minOf(outputTokens, (window - inputBudget).coerceAtLeast(1))
                val budget = output - minOf(MAX_ANSWER_TOKENS, output / 2)
                capabilities.copy(maxBudgetTokens = minOf(capabilities.maxBudgetTokens ?: budget, budget))
            } else capabilities
            requestConfig = config.copy(maxOutputTokens = outputTokens, reasoningCapabilities = requestCapabilities)
        }
        val messages = buildMessages(
            history, assistantReply, userMessages, inputBudget,
            window, config.knownMaxOutputTokens,
        ) ?: return@withContext null
        AndroidAgentLogger.info("input_prediction request msgs=${messages.length()} model=${requestConfig.model}")
        val raw = providerFor(requestConfig).completeToolFreeText(
            ProviderRequest(
                config = requestConfig,
                messages = AgentMessageCodecCompat.fromJsonArray(messages),
                tools = emptyList(),
                purpose = ProviderRequestPurpose.INPUT_PREDICTION,
            ),
            timeoutMs = 15_000L,
        )
        AndroidAgentLogger.info("input_prediction response null=${raw == null} len=${raw?.length ?: -1}")
        raw?.let(::decodeSuggestion)
    }

    private fun buildMessages(
        history: List<AgentModelClient.ConversationMessage>,
        assistantReply: String,
        userMessages: Map<String, String>,
        inputBudget: Int,
        window: Int?,
        knownMaxOutputTokens: Int?,
    ): JSONArray? {
        var tokens = 0
        // 记录每轮起点和此前的用量，超窗时只移除完整的前缀。
        val turnStarts = mutableListOf(0 to 0)
        val messages = mutableListOf<JSONObject>()
        var lastAssistantText: String? = null
        var afterReply = false
        for (item in history) {
            when (item.role) {
                "user" -> {
                    // 有消息 ID 时只取气泡原文，避免传入展开后的技能或内部指令。
                    val text = if (item.messageId.isBlank()) {
                        AgentConversationCodec.extractPlainText(item)
                            .removeSuffix(AgentConversationCodec.IMAGE_OMITTED_TEXT)
                    } else {
                        userMessages[item.messageId] ?: continue
                    }
                    val request = AgentComposerMessageCodec.parse(text).request
                    if (request.isBlank()) continue
                    // 工具调用前的正文和运行中的补充输入都属于当前轮。
                    if (afterReply && "-supplement-" !in item.messageId) turnStarts += messages.size to tokens
                    messages += AgentConversationCodec.userTextMessage(request)
                    tokens += estimateTokens(request)
                    afterReply = false
                }
                "assistant" -> {
                    val text = AgentConversationCodec.extractPlainText(item)
                    if (text.isBlank()) continue
                    messages += JSONObject().put("role", "assistant").put("content", text)
                    lastAssistantText = text
                    tokens += estimateTokens(text)
                    if (item.contextSummary) turnStarts += messages.size to tokens
                    afterReply = !item.contextSummary && item.toolCallsJson.isBlank()
                }
            }
        }
        // 轮末压缩可能只留下摘要，仍需保留刚刚展示的完整回复。
        if (lastAssistantText?.trim() != assistantReply.trim()) {
            messages += JSONObject().put("role", "assistant").put("content", assistantReply)
            tokens += estimateTokens(assistantReply)
        }
        messages += AgentConversationCodec.userTextMessage(prompt)
        tokens += estimateTokens(prompt)
        val start = turnStarts.firstOrNull { (index, skipped) ->
            index < messages.lastIndex && tokens - skipped <= inputBudget
        }?.first
        if (start == null) {
            AndroidAgentLogger.info(
                "input_prediction skip reason=trim_null budget=$inputBudget window=$window maxOut=$knownMaxOutputTokens tokens=$tokens msgs=${messages.size} turns=${turnStarts.size}"
            )
            return null
        }
        return JSONArray().also { array ->
            messages.subList(start, messages.size).forEach { array.put(it) }
        }
    }

    @Serializable
    private data class Prediction(val suggestion: String?)

    private companion object {
        const val CONTEXT_USAGE_RATIO = 0.85
        const val UNKNOWN_WINDOW_INPUT_TOKENS = 2_048
        const val MAX_ANSWER_TOKENS = 1_024
        const val MAX_REASONING_OUTPUT_TOKENS = 4_096

        // 每条消息给角色标记留出余量，中文和表情按英文字符比例估算会低估用量。
        fun estimateTokens(text: String): Int {
            var ascii = 0
            var other = 0
            for (char in text) {
                when {
                    char.code < 128 -> ascii++
                    char.isHighSurrogate() -> other += 2
                    else -> other++
                }
            }
            return 4 + (ascii + 2) / 3 + other
        }

        private val suggestionJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        /** 去掉 ```json 围栏与前后缀旁白，只取第一个完整的 JSON 对象。 */
        fun extractSuggestionJson(raw: String): String? {
            val body = raw.trim()
            if (body.isEmpty()) return null
            val start = body.indexOf('{')
            val end = body.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return body.substring(start, end + 1)
        }

        fun decodeSuggestion(raw: String): String? {
            val payload = extractSuggestionJson(raw)
            if (payload == null) {
                logDecodeFail(raw)
                return null
            }
            val text = try {
                suggestionJson.decodeFromString<Prediction>(payload).suggestion
            } catch (_: SerializationException) {
                logDecodeFail(raw)
                return null
            } catch (_: IllegalArgumentException) {
                logDecodeFail(raw)
                return null
            }
            if (text == null || text.isBlank() || text.codePointCount(0, text.length) > 240 ||
                text.any { it.isISOControl() || it == '\u2028' || it == '\u2029' }
            ) {
                logDecodeFail(raw)
                return null
            }
            val trimmed = text.trim()
            AndroidAgentLogger.info("input_prediction decoded len=${trimmed.length}")
            return trimmed
        }

        private fun logDecodeFail(raw: String) {
            val preview = raw.take(200).replace('\n', ' ').replace('\r', ' ')
            AndroidAgentLogger.info("input_prediction decode_fail raw=$preview")
        }
    }
}
