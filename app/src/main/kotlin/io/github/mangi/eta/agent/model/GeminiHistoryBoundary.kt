package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Gemini 协议族（Interactions / Vertex）共用的历史起点判定。
 *
 * 与上游 v4.0.2 的 GeminiHistoryFormatter.findRunStartIndex 等价：
 * 显式 run start 优先；否则若尾部已有当轮原生回放助手，把起点锚定到它之前的用户消息，
 * 避免 steering 追加的用户消息把正在进行的工具调用链降级成纯文本历史。
 */
internal object GeminiHistoryBoundary {
    fun findRunStart(
        messages: JSONArray,
        assistantHasNativeReplay: (JSONObject) -> Boolean,
    ): Int {
        val runStartIndex = (0 until messages.length()).firstOrNull { index ->
            messages.optJSONObject(index)?.let(GeminiEphemeralState::isRunStart) == true
        } ?: -1

        // 若历史中已按同模型还原了连续的原生回放助手步骤（早于本轮 isRunStart），或压缩后无显式
        // isRunStart 但尾部已有原生回放助手，则将起点锚定在最早那段连续原生回放之前的用户消息，
        // 避免将已具备完整签名的上轮对话降级为纯文本而破坏跨轮前缀缓存（上游 50486a19b 语义）。
        val lastHistoryAssistant = (0 until messages.length()).lastOrNull { index ->
            val message = messages.optJSONObject(index) ?: return@lastOrNull false
            message.optString("role") == "assistant" && !assistantHasNativeReplay(message)
        } ?: -1
        val searchFrom = lastHistoryAssistant + 1
        val firstNativeAssistant = (searchFrom until messages.length()).firstOrNull { index ->
            val message = messages.optJSONObject(index) ?: return@firstOrNull false
            message.optString("role") == "assistant" && assistantHasNativeReplay(message)
        }
        if (firstNativeAssistant != null && (runStartIndex < 0 || firstNativeAssistant < runStartIndex)) {
            for (index in searchFrom until firstNativeAssistant) {
                val message = messages.optJSONObject(index) ?: continue
                if (message.optString("role") == "user" && !message.optBoolean("_eta_observation")) {
                    return index
                }
            }
            if (lastHistoryAssistant >= 0) return firstNativeAssistant
        }

        if (runStartIndex >= 0) return runStartIndex

        if (firstNativeAssistant != null) {
            for (index in searchFrom until firstNativeAssistant) {
                val message = messages.optJSONObject(index) ?: continue
                if (message.optString("role") == "user" && !message.optBoolean("_eta_observation")) {
                    return index
                }
            }
            if (lastHistoryAssistant >= 0) return firstNativeAssistant
        }

        return (messages.length() - 1 downTo 0).firstOrNull { index ->
            val message = messages.optJSONObject(index) ?: return@firstOrNull false
            message.optString("role") == "user" && !message.optBoolean("_eta_observation")
        } ?: messages.length()
    }
}
