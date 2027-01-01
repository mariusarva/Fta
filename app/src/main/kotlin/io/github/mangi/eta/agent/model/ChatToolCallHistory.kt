package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/** Chat 请求副本中的 ID 修复不回写持久历史，只接受完整且无歧义的工具交换。 */
internal object ChatToolCallHistory {
    fun referencedIds(messages: JSONArray): Set<String> = buildSet {
        for (index in 0 until messages.length()) {
            val message = messages.optJSONObject(index) ?: continue
            when (message.optString("role")) {
                "assistant" -> {
                    val calls = message.optJSONArray("tool_calls") ?: continue
                    for (callIndex in 0 until calls.length()) {
                        calls.optJSONObject(callIndex)?.nonBlankString("id")?.let(::add)
                    }
                }
                "tool" -> message.nonBlankString("tool_call_id")?.let(::add)
            }
        }
    }

    fun repairCompleteBatches(messages: JSONArray) {
        val reservedIds = referencedIds(messages).toMutableSet()
        val seenCallIds = mutableSetOf<String>()
        for (index in 0 until messages.length()) {
            val message = messages.optJSONObject(index) ?: continue
            if (message.optString("role") != "assistant") continue
            val calls = message.optJSONArray("tool_calls") ?: continue
            val pairs = completeBatch(messages, index, calls)
            pairs?.forEachIndexed { callIndex, pair ->
                if (pair.id in seenCallIds) {
                    val base = "call_eta_history_${index}_$callIndex"
                    var replacement = base
                    var suffix = 1
                    while (!reservedIds.add(replacement)) replacement = "${base}_${suffix++}"
                    pair.call.put("id", replacement)
                    pair.result.put("tool_call_id", replacement)
                }
            }
            // 歧义批次保持原样，其已有 ID 仍不能与后续可修复批次重用。
            for (callIndex in 0 until calls.length()) {
                calls.optJSONObject(callIndex)?.nonBlankString("id")?.let(seenCallIds::add)
            }
        }
    }

    private fun completeBatch(
        messages: JSONArray,
        assistantIndex: Int,
        calls: JSONArray,
    ): List<CallResultPair>? {
        if (calls.length() == 0) return null
        val callsById = linkedMapOf<String, JSONObject>()
        for (index in 0 until calls.length()) {
            val call = calls.optJSONObject(index) ?: return null
            val id = call.nonBlankString("id") ?: return null
            if (callsById.put(id, call) != null) return null
        }
        val resultsById = mutableMapOf<String, JSONObject>()
        var index = assistantIndex + 1
        while (index < messages.length()) {
            val result = messages.optJSONObject(index) ?: break
            if (result.optString("role") != "tool") break
            val id = result.nonBlankString("tool_call_id") ?: return null
            if (id !in callsById || resultsById.put(id, result) != null) return null
            index++
        }
        if (callsById.keys != resultsById.keys) return null
        return callsById.map { (id, call) -> CallResultPair(id, call, resultsById.getValue(id)) }
    }

    private fun JSONObject.nonBlankString(key: String): String? =
        (opt(key) as? String)?.takeIf { it.isNotBlank() }

    private data class CallResultPair(
        val id: String,
        val call: JSONObject,
        val result: JSONObject,
    )

    fun referencedIds(messages: List<AgentMessage>): Set<String> = buildSet {
        messages.forEach { message ->
            when (message) {
                is AgentMessage.Assistant -> message.blocks
                    .filterIsInstance<AgentAssistantBlock.ToolCall>()
                    .mapNotNull { it.id.takeIf(String::isNotBlank) }
                    .forEach(::add)
                is AgentMessage.ToolResult -> message.toolCallId.takeIf(String::isNotBlank)?.let(::add)
                is AgentMessage.System,
                is AgentMessage.User,
                -> Unit
            }
        }
    }

    fun repairCompleteBatches(messages: List<AgentMessage>): List<AgentMessage> {
        if (messages.isEmpty()) return messages
        val reservedIds = referencedIds(messages).toMutableSet()
        val seenCallIds = mutableSetOf<String>()
        val updated = messages.toMutableList()
        var changed = false

        for (index in updated.indices) {
            val message = updated[index] as? AgentMessage.Assistant ?: continue
            val calls = message.blocks.filterIsInstance<AgentAssistantBlock.ToolCall>()
            if (calls.isEmpty()) continue
            val batch = completeBatch(updated, index, calls)
            if (batch != null) {
                val idRemap = mutableMapOf<String, String>()
                batch.forEachIndexed { callIndex, pair ->
                    if (pair.id in seenCallIds) {
                        val base = "call_eta_history_${index}_$callIndex"
                        var replacement = base
                        var suffix = 1
                        while (!reservedIds.add(replacement)) replacement = "${base}_${suffix++}"
                        idRemap[pair.id] = replacement
                    }
                }
                if (idRemap.isNotEmpty()) {
                    changed = true
                    updated[index] = message.copy(
                        blocks = message.blocks.map { block ->
                            if (block is AgentAssistantBlock.ToolCall) {
                                val renamed = idRemap[block.id]
                                if (renamed != null) block.copy(id = renamed) else block
                            } else {
                                block
                            }
                        },
                    )
                    batch.forEach { pair ->
                        val renamed = idRemap[pair.id]
                        if (renamed != null) {
                            val resultMessage = updated[pair.resultIndex] as AgentMessage.ToolResult
                            updated[pair.resultIndex] = resultMessage.copy(toolCallId = renamed)
                        }
                    }
                }
            }
            // 歧义批次保持原样，其已有 ID 仍不能与后续可修复批次重用。
            (updated[index] as AgentMessage.Assistant).blocks
                .filterIsInstance<AgentAssistantBlock.ToolCall>()
                .mapNotNull { it.id.takeIf(String::isNotBlank) }
                .forEach(seenCallIds::add)
        }
        return if (changed) updated.toList() else messages
    }

    private fun completeBatch(
        messages: List<AgentMessage>,
        assistantIndex: Int,
        calls: List<AgentAssistantBlock.ToolCall>,
    ): List<MessageCallResultPair>? {
        val callIds = linkedSetOf<String>()
        for (call in calls) {
            val id = call.id.takeIf(String::isNotBlank) ?: return null
            if (!callIds.add(id)) return null
        }
        val resultIndexById = mutableMapOf<String, Int>()
        var cursor = assistantIndex + 1
        while (cursor < messages.size) {
            val result = messages[cursor] as? AgentMessage.ToolResult ?: break
            val id = result.toolCallId.takeIf(String::isNotBlank) ?: return null
            if (id !in callIds || resultIndexById.put(id, cursor) != null) return null
            cursor++
        }
        if (callIds != resultIndexById.keys) return null
        return callIds.map { id -> MessageCallResultPair(id = id, resultIndex = resultIndexById.getValue(id)) }
    }

    private data class MessageCallResultPair(
        val id: String,
        val resultIndex: Int,
    )
}
