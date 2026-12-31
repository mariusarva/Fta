package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.provider.AssistantStopReason
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentMessageCodecCompatTest {

    @Test
    fun userAndToolMessagesRoundTrip() {
        val legacy = JSONArray()
            .put(JSONObject().put("role", "system").put("content", "你是飞牛"))
            .put(JSONObject().put("role", "user").put("content", "看屏幕"))
            .put(
                JSONObject()
                    .put("role", "assistant")
                    .put("content", JSONObject.NULL)
                    .put("reasoning_content", "先想")
                    .put(
                        "tool_calls",
                        JSONArray().put(
                            JSONObject()
                                .put("id", "call-1")
                                .put("type", "function")
                                .put(
                                    "function",
                                    JSONObject().put("name", "screen").put("arguments", "{}"),
                                ),
                        ),
                    ),
            )
            .put(
                JSONObject()
                    .put("role", "tool")
                    .put("tool_call_id", "call-1")
                    .put("content", "{\"ok\":false}"),
            )

        val messages = AgentMessageCodecCompat.fromJsonArray(legacy)
        assertEquals(4, messages.size)
        assertTrue(messages[0] is AgentMessage.System)
        assertTrue(messages[1] is AgentMessage.User)
        val assistant = messages[2] as AgentMessage.Assistant
        assertEquals("先想", assistant.reasoningContent)
        assertEquals(AssistantStopReason.TOOL_USE, assistant.stopReason)
        assertEquals(1, assistant.toolCalls.size)
        val toolResult = messages[3] as AgentMessage.ToolResult
        assertEquals("call-1", toolResult.toolCallId)
        assertTrue(toolResult.isError)

        val reencoded = AgentMessageCodecCompat.toJsonArray(messages)
        val reparsed = AgentMessageCodecCompat.fromJsonArray(reencoded)
        assertEquals(4, reparsed.size)
        val reAssistant = reparsed[2] as AgentMessage.Assistant
        assertEquals("先想", reAssistant.reasoningContent)
        assertEquals("screen", reAssistant.toolCalls.single().name)
    }

    @Test
    fun conversationMessageBridgeKeepsIdentityAndSummary() {
        val legacy = AgentModelClient.ConversationMessage(
            role = "assistant",
            content = "摘要内容",
            messageId = "m-1",
            contextSummary = true,
            compactedUserTurns = 3,
            summaryThroughUserTurn = 2,
            compactionArchiveId = "arc-1",
        )
        val target = AgentMessageCodecCompat.fromConversationMessage(legacy)
        assertTrue(target is AgentMessage.Assistant)
        val assistant = target as AgentMessage.Assistant
        assertEquals("m-1", assistant.messageId)
        assertEquals("arc-1", assistant.summaryMeta?.archiveId)
        val back = AgentMessageCodecCompat.toConversationMessage(assistant)
        assertEquals("m-1", back.messageId)
        assertEquals(3, back.compactedUserTurns)
        assertTrue(back.contextSummary)
    }
}
