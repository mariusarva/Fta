package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.provider.AssistantStopReason
import org.json.JSONArray
import org.json.JSONObject

/**
 * 旧 JSON 消息（JSONObject/JSONArray）与统一 AgentMessage 模型层之间的双向兼容桥。
 *
 * 仅供后续分层迁移阶段调用；不修改既有 AgentConversationCodec 的对外签名与调用方。
 */
internal object AgentMessageCodecCompat {

    private const val KEY_MESSAGE_ID = "_eta_message_id"
    private const val KEY_ORIGIN = "_eta_origin"
    private const val KEY_SCREEN_CONTEXT = "_eta_screen_context"
    private const val KEY_CHARACTER_PERSONA = "_eta_character_persona"
    private const val KEY_TOOL_NAME = "_eta_tool_name"

    fun fromJsonArray(messages: JSONArray): List<AgentMessage> = buildList {
        for (index in 0 until messages.length()) {
            val item = messages.optJSONObject(index) ?: continue
            fromJsonObject(item)?.let(::add)
        }
    }

    private val legacyJson = java.util.WeakHashMap<AgentMessage, JSONObject>()

    fun fromJsonObject(message: JSONObject): AgentMessage? {
        val parsed = when (message.optString("role").trim().lowercase()) {
            "system", "developer" -> parseSystem(message)
            "user" -> parseUser(message)
            "assistant" -> parseAssistant(message)
            "tool", "function" -> parseToolResult(message)
            else -> null
        }
        if (parsed != null) {
            synchronized(legacyJson) { legacyJson[parsed] = JSONObject(message.toString()) }
        }
        return parsed
    }

    fun assistantFromJsonObject(message: JSONObject): AgentMessage.Assistant {
        val parsed = fromJsonObject(message)
        if (parsed is AgentMessage.Assistant) return parsed
        throw IllegalArgumentException(
            "期望 assistant 消息，实际 role=${message.optString("role")}",
        )
    }

    fun toJsonArray(messages: List<AgentMessage>): JSONArray =
        JSONArray().also { array -> messages.forEach { array.put(toJsonObject(it)) } }

    fun toJsonObject(message: AgentMessage): JSONObject {
        synchronized(legacyJson) {
            legacyJson[message]?.let { return JSONObject(it.toString()) }
        }
        return when (message) {
        is AgentMessage.System -> JSONObject()
            .put("role", "system")
            .put("content", message.content)
            .also { target ->
                if (message.messageId.isNotBlank()) target.put(KEY_MESSAGE_ID, message.messageId)
                if (message.isCharacterPersona) target.put(KEY_CHARACTER_PERSONA, true)
            }

        is AgentMessage.User -> JSONObject()
            .put("role", "user")
            .put("content", userContentToJson(message))
            .also { target ->
                if (message.messageId.isNotBlank()) target.put(KEY_MESSAGE_ID, message.messageId)
                if (message.origin != AgentUserTurnOrigin.PROMPT) target.put(KEY_ORIGIN, message.origin.name)
                if (message.screenContext.isNotBlank()) target.put(KEY_SCREEN_CONTEXT, message.screenContext)
            }

        is AgentMessage.Assistant -> JSONObject()
            .put("role", "assistant")
            .put("content", message.textContent.ifEmpty { JSONObject.NULL })
            .also { target ->
                if (message.messageId.isNotBlank()) target.put(KEY_MESSAGE_ID, message.messageId)
                if (message.reasoningContent.isNotBlank()) {
                    target.put("reasoning_content", message.reasoningContent)
                }
                val calls = assistantToolCallsToJson(message)
                if (calls.length() > 0) target.put("tool_calls", calls)
                if (message.rawStopReason.isNotBlank()) target.put("finish_reason", message.rawStopReason)
                message.summaryMeta?.let { meta ->
                    target.put("_eta_context_summary", true)
                    if (meta.compactedUserTurns > 0) target.put("_eta_compacted_users", meta.compactedUserTurns)
                    if (meta.summaryThroughUserTurn > 0) {
                        target.put("_eta_summary_through_user", meta.summaryThroughUserTurn)
                    }
                    if (meta.archiveId.isNotBlank()) target.put("_eta_compaction_archive_id", meta.archiveId)
                }
            }

        is AgentMessage.ToolResult -> JSONObject()
            .put("role", "tool")
            .put("tool_call_id", message.toolCallId)
            .put("content", message.content)
            .also { target ->
                if (message.messageId.isNotBlank()) target.put(KEY_MESSAGE_ID, message.messageId)
                if (message.toolName.isNotBlank()) target.put(KEY_TOOL_NAME, message.toolName)
            }
        }
    }

    fun fromConversationMessage(message: AgentModelClient.ConversationMessage): AgentMessage? =
        fromJsonObject(AgentConversationCodec.toJsonObject(message))

    fun toConversationMessage(message: AgentMessage): AgentModelClient.ConversationMessage =
        AgentConversationCodec.fromJsonObject(toJsonObject(message))

    private fun parseSystem(message: JSONObject): AgentMessage.System =
        AgentMessage.System(
            content = plainTextOf(message.opt("content")),
            messageId = message.optString(KEY_MESSAGE_ID),
            isCharacterPersona = message.optBoolean(KEY_CHARACTER_PERSONA),
        )

    private fun parseUser(message: JSONObject): AgentMessage.User {
        val rawContent = message.opt("content")
        val parts = when (rawContent) {
            is JSONArray -> userPartsFromArray(rawContent)
            is JSONObject -> userPartsFromObject(rawContent)
            is String -> listOf(AgentUserContentPart.Text(rawContent))
            else -> emptyList()
        }
        val origin = message.optString(KEY_ORIGIN)
            .let { name -> AgentUserTurnOrigin.entries.firstOrNull { it.name == name } }
            ?: AgentUserTurnOrigin.PROMPT
        return AgentMessage.User(
            parts = parts.ifEmpty { listOf(AgentUserContentPart.Text("")) },
            messageId = message.optString(KEY_MESSAGE_ID),
            origin = origin,
            structuredContent = rawContent is JSONArray || rawContent is JSONObject,
            screenContext = message.optString(KEY_SCREEN_CONTEXT),
        )
    }

    private fun userPartsFromArray(content: JSONArray): List<AgentUserContentPart> = buildList {
        for (index in 0 until content.length()) {
            val item = content.optJSONObject(index) ?: continue
            addAll(userPartsFromObject(item))
        }
    }

    private fun userPartsFromObject(item: JSONObject): List<AgentUserContentPart> {
        val type = item.optString("type").trim().lowercase()
        return when (type) {
            "text", "input_text", "output_text", "" ->
                if (item.has("text") || type.isNotEmpty()) {
                    listOf(AgentUserContentPart.Text(item.optString("text")))
                } else {
                    emptyList()
                }

            "image_url", "input_image", "image" -> listOf(imagePartOf(item))
            else -> if (item.has("source")) listOf(imagePartOf(item)) else emptyList()
        }
    }

    private fun imagePartOf(item: JSONObject): AgentUserContentPart.Image {
        val imageUrl = item.opt("image_url")
        val reference = when (imageUrl) {
            is JSONObject -> imageUrl.optString("url")
            is String -> imageUrl
            else -> item.optString("url").ifBlank { item.optString("image_url") }
        }
        val mimeType = item.optString("mime_type").ifBlank { item.optString("media_type") }
        if (reference.isNotBlank()) {
            return AgentUserContentPart.Image(reference = reference, mimeType = mimeType)
        }
        val source = item.optJSONObject("source")
        val sourceType = source?.optString("type").orEmpty().lowercase()
        val sourceMime = source?.optString("media_type").orEmpty().ifBlank { mimeType }
        return if (sourceType == "base64" && source != null) {
            val data = source.optString("data")
            AgentUserContentPart.Image(
                reference = "data:$sourceMime;base64,$data",
                mimeType = sourceMime,
            )
        } else {
            val sourceUrl = source?.optString("url").orEmpty()
            AgentUserContentPart.Image(reference = sourceUrl, mimeType = sourceMime)
        }
    }

    private fun parseAssistant(message: JSONObject): AgentMessage.Assistant {
        val blocks = mutableListOf<AgentAssistantBlock>()
        val reasoning = message.optString("reasoning_content")
        if (reasoning.isNotBlank()) {
            blocks += AgentAssistantBlock.Thinking(thinking = reasoning)
        }
        when (val rawContent = message.opt("content")) {
            is String -> if (rawContent.isNotEmpty()) {
                blocks += AgentAssistantBlock.Text(text = rawContent)
            }

            is JSONArray -> contentArrayBlocks(rawContent).forEach(blocks::add)
            else -> Unit
        }
        val toolCalls = AgentConversationCodec.parseToolCalls(message)
        toolCalls.forEach { call ->
            blocks += AgentAssistantBlock.ToolCall(
                id = call.id,
                name = call.name,
                argumentsJson = call.argumentsJson,
            )
        }
        val rawStopReason = message.optString("finish_reason").ifBlank { message.optString("stop_reason") }
        val stopReason = if (rawStopReason.isNotBlank()) {
            AssistantStopReason.fromWireValue(rawStopReason)
        } else if (toolCalls.isNotEmpty()) {
            AssistantStopReason.TOOL_USE
        } else {
            AssistantStopReason.END_TURN
        }
        val summaryMeta = if (message.optBoolean("_eta_context_summary")) {
            AgentCompactionSummaryMeta(
                archiveId = message.optString("_eta_compaction_archive_id"),
                compactedUserTurns = message.optInt("_eta_compacted_users"),
                summaryThroughUserTurn = message.optInt("_eta_summary_through_user"),
            )
        } else {
            null
        }
        return AgentMessage.Assistant(
            blocks = blocks,
            messageId = message.optString(KEY_MESSAGE_ID),
            stopReason = stopReason,
            rawStopReason = rawStopReason,
            summaryMeta = summaryMeta,
        )
    }

    private fun contentArrayBlocks(content: JSONArray): List<AgentAssistantBlock> = buildList {
        for (index in 0 until content.length()) {
            val item = content.optJSONObject(index) ?: continue
            when (item.optString("type").trim().lowercase()) {
                "thinking", "reasoning" -> {
                    val thinking = item.optString("thinking").ifBlank { item.optString("text") }
                    if (thinking.isNotEmpty()) {
                        add(
                            AgentAssistantBlock.Thinking(
                                thinking = thinking,
                                signature = item.optString("signature").takeIf { it.isNotBlank() },
                                redacted = item.optBoolean("redacted"),
                            ),
                        )
                    }
                }

                "tool_use" -> add(
                    AgentAssistantBlock.ToolCall(
                        id = item.optString("id"),
                        name = item.optString("name"),
                        argumentsJson = when (val input = item.opt("input")) {
                            null, JSONObject.NULL -> "{}"
                            is JSONObject -> input.toString()
                            is String -> input.ifBlank { "{}" }
                            else -> input.toString()
                        },
                    ),
                )

                else -> {
                    val text = item.optString("text")
                    if (text.isNotEmpty()) add(AgentAssistantBlock.Text(text = text))
                }
            }
        }
    }

    private fun parseToolResult(message: JSONObject): AgentMessage.ToolResult {
        val content = plainTextOf(message.opt("content"))
        return AgentMessage.ToolResult(
            toolCallId = message.optString("tool_call_id"),
            content = content,
            toolName = message.optString(KEY_TOOL_NAME),
            messageId = message.optString(KEY_MESSAGE_ID),
            isError = AgentMessage.isStructuredErrorPayload(content),
        )
    }

    private fun plainTextOf(value: Any?): String = when (value) {
        null, JSONObject.NULL -> ""
        is String -> value
        is JSONObject -> value.optString("text")
        is JSONArray -> buildString {
            for (index in 0 until value.length()) {
                val item = value.optJSONObject(index) ?: continue
                val text = item.optString("text")
                if (text.isNotEmpty()) {
                    if (isNotEmpty()) append('\n')
                    append(text)
                }
            }
        }

        else -> value.toString()
    }

    private fun userContentToJson(message: AgentMessage.User): Any {
        if (!message.usesStructuredWireContent) {
            return message.plainText()
        }
        val array = JSONArray()
        message.parts.forEach { part ->
            when (part) {
                is AgentUserContentPart.Text ->
                    array.put(JSONObject().put("type", "text").put("text", part.text))

                is AgentUserContentPart.Image -> array.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", part.reference)),
                )
            }
        }
        return array
    }

    private fun assistantToolCallsToJson(message: AgentMessage.Assistant): JSONArray =
        JSONArray().also { array ->
            message.blocks.filterIsInstance<AgentAssistantBlock.ToolCall>().forEach { call ->
                array.put(
                    JSONObject()
                        .put("id", call.id)
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject()
                                .put("name", call.name)
                                .put("arguments", call.argumentsJson),
                        ),
                )
            }
        }
}
