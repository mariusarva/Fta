package io.github.mangi.eta.agent.model.provider.openai

import org.json.JSONArray
import org.json.JSONObject
import io.github.mangi.eta.agent.model.ChatToolCallHistory
import io.github.mangi.eta.agent.model.providerMessageText
import io.github.mangi.eta.agent.model.provider.AgentModelClient

/** 将 Fta 会话消息投影为 OpenAI-compatible 请求所需的系统指令结构。 */
internal object OpenAiRequestMessages {
    fun forChatCompletions(
        source: JSONArray,
        mistralToolIds: Boolean = false,
        toolResultImages: Map<String, List<AgentModelClient.ModelImage>> = emptyMap(),
    ): JSONArray {
        val system = collectInstructions(source, SYSTEM_ROLES)
        val copied = JSONArray().also { messages ->
            for (index in 0 until source.length()) {
                val item = source.opt(index)
                messages.put(if (item is JSONObject) JSONObject(item.toString()) else item)
            }
        }
        // system 合并前保留原始边界，不能把跨消息的工具结果误配为完整批次。
        ChatToolCallHistory.repairCompleteBatches(copied)
        normalizeToolCallArguments(copied)
        if (mistralToolIds) normalizeToolCallIdsAlnum9(copied)
        val resolvedToolImages = HashMap<JSONObject, List<AgentModelClient.ModelImage>>()
        for (index in 0 until copied.length()) {
            val message = copied.optJSONObject(index) ?: continue
            if (message.optString("role") != "tool") continue
            val images = toolImagesFor(message, toolResultImages)
            if (images.isNotEmpty()) resolvedToolImages[message] = images
        }
        val output = JSONArray()
        if (system.isNotBlank()) {
            output.put(JSONObject().put("role", "system").put("content", system))
        }
        fun cleaned(message: JSONObject): JSONObject = message.apply {
            remove("_eta_context_summary")
            remove("_eta_compacted_users")
            remove("_eta_summary_through_user")
            remove("_eta_compaction_archive_id")
            remove("_eta_compaction_prompt")
            remove("_eta_observation")
            remove("_eta_steering")
            remove("_eta_message_id")
            remove("_eta_character_profile")
            remove("_eta_assistant_screen_context")
            // 兜底：绕过历史构造直接进来的消息也去掉空 reasoning_content。
            if (optString("reasoning_content").isBlank()) remove("reasoning_content")
        }
        var index = 0
        while (index < copied.length()) {
            val raw = copied.opt(index)
            if (raw !is JSONObject) {
                index++
                continue
            }
            val message = cleaned(raw)
            if (message.optString("role") in SYSTEM_ROLES) {
                index++
                continue
            }
            if (message.optString("role") != "tool") {
                output.put(message)
                index++
                continue
            }
            // 连续工具结果批次之后统一追加一条附图片 user 消息（上游 50486a19b 语义）。
            val batchImages = mutableListOf<AgentModelClient.ModelImage>()
            while (index < copied.length()) {
                val toolRaw = copied.optJSONObject(index) ?: break
                if (toolRaw.optString("role") != "tool") break
                val toolMessage = cleaned(toolRaw)
                val images = resolvedToolImages[toolMessage].orEmpty()
                if (toolMessage.optString("content").isBlank() && images.isNotEmpty()) {
                    toolMessage.put("content", "(see attached image)")
                }
                images.filterTo(batchImages) { it.reference.isNotBlank() }
                output.put(toolMessage)
                index++
            }
            if (batchImages.isNotEmpty()) output.put(serializeToolResultImagesUser(batchImages))
        }
        return output
    }

    private fun toolImagesFor(
        message: JSONObject,
        toolResultImages: Map<String, List<AgentModelClient.ModelImage>>,
    ): List<AgentModelClient.ModelImage> {
        if (toolResultImages.isEmpty()) return emptyList()
        val messageId = message.optString("_eta_message_id")
        val callId = message.optString("tool_call_id")
        if (messageId.isNotBlank()) {
            val byMessage = toolResultImages[messageId]
            if (!byMessage.isNullOrEmpty()) return byMessage
        }
        return toolResultImages[callId].orEmpty()
    }

    private fun serializeToolResultImagesUser(images: List<AgentModelClient.ModelImage>): JSONObject {
        val parts = JSONArray()
            .put(JSONObject().put("type", "text").put("text", "Attached image(s) from tool result:"))
        images.forEach { image ->
            parts.put(
                JSONObject()
                    .put("type", "image_url")
                    .put("image_url", JSONObject().put("url", image.reference)),
            )
        }
        return JSONObject()
            .put("role", "user")
            .put("content", parts)
    }

    fun responsesInstructions(source: JSONArray): String =
        collectInstructions(source, RESPONSES_INSTRUCTION_ROLES)

    private fun collectInstructions(source: JSONArray, roles: Set<String>): String =
        buildList {
            for (index in 0 until source.length()) {
                val message = source.optJSONObject(index) ?: continue
                if (message.optString("role") !in roles) continue
                providerMessageText(message.opt("content"))
                    .trim()
                    .takeIf(String::isNotEmpty)
                    ?.let(::add)
            }
        }.joinToString("\n\n")

    /** 空/缺失的 tool_calls.arguments 统一补成 "{}"，否则 OpenAI 兼容端直接 400。 */
    private fun normalizeToolCallArguments(messages: JSONArray) {
        for (index in 0 until messages.length()) {
            val message = messages.optJSONObject(index) ?: continue
            if (message.optString("role") != "assistant") continue
            val calls = message.optJSONArray("tool_calls") ?: continue
            for (callIndex in 0 until calls.length()) {
                val call = calls.optJSONObject(callIndex) ?: continue
                val function = call.optJSONObject("function") ?: continue
                if (function.optString("arguments").isBlank()) function.put("arguments", "{}")
            }
        }
    }

    /** Mistral 要求工具调用 id 为 9 位字母数字；按原 id 哈希稳定映射，并同步改写 tool 消息引用。 */
    private fun normalizeToolCallIdsAlnum9(messages: JSONArray) {
        val mapping = HashMap<String, String>()
        fun mapped(original: String): String = mapping.getOrPut(original) {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(original.toByteArray()).take(5)
                .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
            digest.take(9).uppercase()
        }
        for (index in 0 until messages.length()) {
            val message = messages.optJSONObject(index) ?: continue
            when (message.optString("role")) {
                "assistant" -> {
                    val calls = message.optJSONArray("tool_calls") ?: continue
                    for (callIndex in 0 until calls.length()) {
                        val call = calls.optJSONObject(callIndex) ?: continue
                        val id = call.optString("id").takeIf(String::isNotBlank) ?: continue
                        call.put("id", mapped(id))
                    }
                }
                "tool" -> {
                    val id = message.optString("tool_call_id").takeIf(String::isNotBlank) ?: continue
                    message.put("tool_call_id", mapped(id))
                }
            }
        }
    }

    private val SYSTEM_ROLES = setOf("system")
    private val RESPONSES_INSTRUCTION_ROLES = setOf("system", "developer")
}
