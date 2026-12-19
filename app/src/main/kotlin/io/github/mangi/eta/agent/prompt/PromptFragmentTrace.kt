package io.github.mangi.eta.agent.prompt

import org.json.JSONObject

internal data class PromptFragmentTrace(
    val templateId: String,
    val templateName: String,
    val blockId: String,
    val title: String,
    val source: String,
    val scope: String,
    val position: PromptBlockPosition,
    val inheritance: PromptInheritance,
    val status: String,
    val content: String = "",
    val sourceCharacters: Int = content.length,
    val rawMode: Boolean = false,
    val depth: Int = PromptBlock.DEFAULT_DEPTH,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("template_id", templateId).put("template", templateName).put("block_id", blockId)
        .put("title", title).put("source", source).put("scope", scope).put("position", position.wireValue)
        .put("inheritance", inheritance.name).put("status", status).put("content", content)
        .put("source_chars", sourceCharacters)
        .apply { if (position == PromptBlockPosition.HISTORY_DEPTH) put("depth", depth) }
}
