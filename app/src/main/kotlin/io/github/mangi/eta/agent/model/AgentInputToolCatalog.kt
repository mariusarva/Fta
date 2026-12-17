package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * 减工具第二批：输入 / 按键 / 剪贴板，4 个入口压成 2 个。
 *
 * | 新入口 | action | 原工具 |
 * |---|---|---|
 * | input | text（默认） | type_text |
 * |       | key | press_key |
 * | clipboard | get（默认） | get_clipboard |
 * |           | set | set_clipboard |
 *
 * 旧名字不再进工具清单（[consolidatedNames] 会被从 JSONArray 里剔除），
 * 但 `AgentLocalTools` 的分发与 `ApprovalRules` 的解析仍认它们，保证历史会话可回放。
 */
internal object AgentInputToolCatalog {

    /** 被合并掉的旧工具名：装配时从清单里剔除，模型不再看到。 */
    val consolidatedNames: Set<String> = setOf(
        "type_text", "press_key", "set_clipboard", "get_clipboard",
    )

    fun appendTo(tools: JSONArray) {
        tools
            .put(inputTool())
            .put(clipboardTool())
    }

    /** 从已装配的清单里删掉旧名字（保留顺序，不动其它工具）。 */
    fun removeConsolidated(tools: JSONArray) {
        val kept = JSONArray()
        for (i in 0 until tools.length()) {
            val item = tools.optJSONObject(i) ?: continue
            // 工具 schema 是 {"type":"function","function":{"name":...}}，name 在 function 子对象里
            val name = item.optJSONObject("function")?.optString("name").orEmpty()
            if (name.isEmpty() || name !in consolidatedNames) kept.put(item)
        }
        while (tools.length() > 0) tools.remove(tools.length() - 1)
        for (i in 0 until kept.length()) tools.put(kept.get(i))
    }

    private fun inputTool(): JSONObject {
        val properties = JSONObject()
            .put("action", actionProperty("text", "text", "key"))
            .put(
                "text",
                JSONObject().put("type", "string")
                    .put("description", "text: the text to write. Long text is pasted rather than typed char by char."),
            )
            .put(
                "mode",
                JSONObject().put("type", "string")
                    .put("enum", JSONArray().put("replace").put("append"))
                    .put("description", "text: replace clears the target field first; append inserts at the current caret. Defaults to replace."),
            )
            .put(
                "index",
                JSONObject().put("type", "integer")
                    .put("description", "text with mode=replace: input field index from a previous screen observation."),
            )
            .put(
                "observation_id",
                JSONObject().put("type", "string")
                    .put("description", "text with index: the observation the index came from; a mismatch means the node is stale."),
            )
            .put(
                "submit",
                JSONObject().put("type", "boolean")
                    .put("description", "text: press ENTER after writing (search or send)."),
            )
            .put(
                "button",
                JSONObject().put("type", "string")
                    .put("description", "key: system button name, e.g. back, home, recents, enter."),
            )
        return AgentToolSchema.function(
            name = "input",
            description = "Write text into the focused or an indexed input field, or press a system button (actions: text|key). text writes the string; index targets a specific field from a previous screen observation together with its observation_id; submit presses ENTER; key presses a hardware/system button. Chinese and long text can be passed directly, no clipboard detour needed.",
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun clipboardTool(): JSONObject {
        val properties = JSONObject()
            .put("action", actionProperty("get", "get", "set"))
            .put(
                "text",
                JSONObject().put("type", "string")
                    .put("description", "set: the text to place on the system clipboard."),
            )
        return AgentToolSchema.function(
            name = "clipboard",
            description = "Read or write the system clipboard (actions: get|set). get returns the current clipboard text; set replaces it with text. Prefer input for typing into fields.",
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun actionProperty(default: String, vararg actions: String): JSONObject =
        JSONObject()
            .put("type", "string")
            .put("description", "Action to perform; defaults to $default.")
            .put("enum", JSONArray().apply { actions.forEach { put(it) } })
}
