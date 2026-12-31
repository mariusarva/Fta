package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.model.provider.AgentModelClient.ConversationMessage
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.data.model.ModelReasoningCapabilities
import io.github.mangi.eta.data.model.ProviderTypes
import io.github.mangi.eta.data.model.ReasoningEffort
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.provider.AgentProviderClient
import io.github.mangi.eta.agent.model.provider.ProviderEvent
import io.github.mangi.eta.agent.model.provider.ProviderRequest
import io.github.mangi.eta.agent.model.provider.ProviderResponse
import io.github.mangi.eta.agent.model.provider.openai.OpenAiChatCompletionsProvider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InputPredictionGeneratorTest {
    private val assets = RuntimeEnvironment.getApplication().assets
    private val prompt = assets.open("prompt_suggestion.txt").bufferedReader().use { it.readText() }
    private val config = AgentModelClient.ModelConfig(
        baseUrl = "https://fixture.invalid/v1", apiKey = "fixture", model = "small",
        systemPrompt = "", hostedWebSearchEnabled = true,
    )
    private val requests = mutableListOf<ProviderRequest>()
    private var reply = assistantMessage("""{"suggestion":"怎么复现？"}""")
    private val generator = InputPredictionGenerator(assets) {
        object : AgentProviderClient by OpenAiChatCompletionsProvider {
            override fun complete(
                request: ProviderRequest,
                runController: AgentRunController,
                onEvent: (ProviderEvent) -> Unit,
            ): ProviderResponse {
                requests += request
                return ProviderResponse(AgentMessageCodecCompat.assistantFromJsonObject(reply))
            }
        }
    }

    private fun assistantMessage(content: String, finishReason: String = "stop"): JSONObject =
        JSONObject()
            .put("role", "assistant")
            .put("content", content)
            .put("finish_reason", finishReason)

    private fun JSONArray.toPairs(): List<Pair<String, String>> =
        (0 until length()).map { index ->
            val item = optJSONObject(index)!!
            item.optString("role") to item.optString("content")
        }

    @Test
    fun usesOnlyConversationTextAndAppendsOriginalPromptOnce() = runBlocking {
        val files = listOf(AgentFileReference("log.txt", "/private/log.txt", AgentFileReferenceKind.File))
        val supplement = AgentFileReferencePromptCodec.format("只看最新一条", files)
        val userMessages = mapOf(
            "u" to AgentComposerMessageCodec.format("分析日志", files, listOf(AgentExplicitSkillInvocation("debug"))),
            "s" to supplement,
        )
        val history = listOf(
            ConversationMessage("system", "系统指令"),
            ConversationMessage("assistant", "已有摘要", contextSummary = true),
            ConversationMessage("user", "<explicit_skill>内部指令</explicit_skill>\n\n分析日志", messageId = "u"),
            ConversationMessage("assistant", reasoningContent = "推理", toolCallsJson = """[{"id":"c1"}]"""),
            ConversationMessage("tool", "工具结果", toolCallId = "c1"),
            ConversationMessage("user", "用户补充指令：$supplement\n\n继续执行", messageId = "s"),
            ConversationMessage("user", "内部收尾提醒", messageId = "missing"),
            ConversationMessage("user", contentJson = """[{"type":"text","text":"先别改代码"},{"type":"image_url","image_url":{"url":"data:image/png;base64,AA=="}}]"""),
            ConversationMessage("assistant", "可能是缓存问题", reasoningContent = "分析过程"),
        )
        assertEquals("怎么复现？", generator.generate(config, history, "可能是缓存问题", userMessages))
        val request = requests.single()
        assertFalse(request.effectiveConfig.hostedWebSearchEnabled)
        assertEquals(listOf(
            "assistant" to "已有摘要",
            "user" to "分析日志",
            "user" to "只看最新一条",
            "user" to "先别改代码",
            "assistant" to "可能是缓存问题",
            "user" to prompt,
        ), AgentMessageCodecCompat.toJsonArray(request.messages).toPairs())
    }

    @Test
    fun keepsSupplementsWithTheirOriginalQuestionWhenFittingTheModelWindow() = runBlocking {
        val log = "日志内容".repeat(2_000)
        suspend fun predict(window: Int, messageId: String): String? {
            val history = listOf(
                ConversationMessage("user", messageId = "user-run"),
                ConversationMessage("assistant", "定位到缓存问题"),
                ConversationMessage("user", messageId = messageId),
            )
            val users = mapOf("user-run" to log, messageId to "怎么修复？")
            return generator.generate(config.copy(contextWindow = window), history, "检查缓存", users)
        }
        assertNull(predict(4_096, "user-run-supplement-1"))
        assertTrue(requests.isEmpty())

        val latest = listOf(
            "user" to "怎么修复？",
            "assistant" to "检查缓存",
            "user" to prompt,
        )
        predict(4_096, "user-next")
        assertEquals(latest, AgentMessageCodecCompat.toJsonArray(requests.single().messages).toPairs())
        predict(16_384, "user-run-supplement-1")
        assertEquals(
            listOf("user" to log, "assistant" to "定位到缓存问题") + latest,
            AgentMessageCodecCompat.toJsonArray(requests.last().messages).toPairs(),
        )
    }

    @Test
    fun keepsTheFullReplyWhenTheSummaryDoesNotFit() = runBlocking {
        val summary = ConversationMessage("assistant", "历史摘要".repeat(2_000), contextSummary = true)
        generator.generate(config, listOf(summary), "完整回复", emptyMap())
        assertEquals(listOf(
            "assistant" to "完整回复", "user" to prompt,
        ), AgentMessageCodecCompat.toJsonArray(requests.single().messages).toPairs())
    }

    @Test
    fun reasoningBudgetLeavesRoomForTheAnswer() = runBlocking {
        val reasoning = config.copy(
            providerType = ProviderTypes.GEMINI, model = "gemini-2.5-pro",
            contextWindow = 16_384, maxOutputTokens = 16_384, reasoningEffort = ReasoningEffort.HIGH,
            reasoningCapabilities = ModelReasoningCapabilities(
                supportedEfforts = listOf(ReasoningEffort.HIGH), supportsBudget = true, maxBudgetTokens = 32_768,
            ),
        )
        generator.generate(reasoning, listOf(ConversationMessage("user", "分析日志")), "发现异常", emptyMap())
        val request = requests.single()
        val output = request.effectiveConfig.maxOutputTokens ?: 0
        val budget = request.effectiveConfig.reasoningCapabilities?.maxBudgetTokens ?: 0
        assertTrue(output > 0)
        assertTrue(budget in 1 until output)
    }

    @Test
    fun onlyReturnsCompleteSingleLineSuggestions() = runBlocking {
        suspend fun predict(): String? = generator.generate(config, emptyList(), "完整回复", emptyMap())

        reply = assistantMessage("""{"suggestion":"怎么复现？"}""").put("refusal", "拒绝")
        assertNull(predict())
        reply = assistantMessage("""{"suggestion":"怎么复现？"}""", finishReason = "length")
        assertNull(predict())
        val limit = "🙂".repeat(240)
        reply = assistantMessage("""{"suggestion":"$limit"}""")
        assertEquals(limit, predict())
        for (raw in listOf(
            """{"suggestion":null}""", """{"suggestion":" "}""", """{"suggestion":"$limit!"}""",
            """{"suggestion":"a\nb"}""", "invalid",
        )) {
            reply = assistantMessage(raw)
            assertNull(raw, predict())
        }
    }

    @Test
    fun acceptsFencedOrPrefixedSuggestionJson() = runBlocking {
        suspend fun predict(): String? = generator.generate(config, emptyList(), "完整回复", emptyMap())
        for (raw in listOf(
            "```json\n{\"suggestion\":\"怎么复现？\"}\n```",
            "结果如下：\n```json\n{\"suggestion\":\"怎么复现？\"}\n```\n以上。",
            "```\n{\"suggestion\":\"怎么复现？\",\"confidence\":0.8}\n```",
        )) {
            reply = assistantMessage(raw)
            assertEquals(raw, "怎么复现？", predict())
        }
    }
}
