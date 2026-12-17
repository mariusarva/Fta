package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * 减工具第一批：观察 / 坐标手势 / 节点手势，13 个入口压成 3 个。
 *
 * | 新入口 | action | 原工具 |
 * |---|---|---|
 * | screen | observe(默认) | observe_screen |
 * |        | wait_text | wait_for_text |
 * |        | wait_package | wait_for_package |
 * |        | wait | wait |
 * | pointer | tap(默认) | tap |
 * |         | tap_area | tap_area |
 * |         | long_press | long_press |
 * |         | swipe | swipe |
 * |         | scroll | scroll |
 * | element | tap(默认) | tap_element |
 * |         | long_press | long_press_element |
 * |         | scroll | scroll_element |
 *
 * 旧名字**不再进工具清单**（[consolidatedNames] 会被从 JSONArray 里剔除），
 * 但 `AgentLocalTools` 的分发与 `ApprovalRules` 的解析仍认它们，保证历史会话可回放。
 */
internal object AgentScreenToolCatalog {

    /** 被合并掉的旧工具名：装配时从清单里剔除，模型不再看到。 */
    val consolidatedNames: Set<String> = setOf(
        "observe_screen", "wait_for_text", "wait_for_package", "wait",
        "tap", "tap_area", "long_press", "swipe", "scroll",
        "tap_element", "long_press_element", "scroll_element",
    )

    fun appendTo(tools: JSONArray) {
        tools
            .put(screenTool())
            .put(pointerTool())
            .put(elementTool())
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

    private fun screenTool(): JSONObject {
        val properties = JSONObject()
            .put("action", actionProperty("observe", "observe", "wait_text", "wait_package", "wait"))
            .put(
                "max_nodes",
                JSONObject().put("type", "integer")
                    .put("description", "observe: max UI nodes to include, default 1500."),
            )
            .put(
                "include_screenshot",
                JSONObject().put("type", "boolean")
                    .put("description", "observe: also capture a screenshot (needed for Canvas/map/image/QR content or when nodes are empty)."),
            )
            .put(
                "include_ui_tree",
                JSONObject().put("type", "boolean")
                    .put("description", "observe: include the UI tree alongside the screenshot; keep true whenever include_screenshot is true."),
            )
            .put(
                "text",
                JSONObject().put("type", "string")
                    .put("description", "wait_text: text to wait for."),
            )
            .put(
                "package_name",
                JSONObject().put("type", "string")
                    .put("description", "wait_package: application package to wait for."),
            )
            .put(
                "duration_ms",
                JSONObject().put("type", "integer")
                    .put("description", "wait: milliseconds to wait, 100-30000."),
            )
            .put(
                "timeout_ms",
                JSONObject().put("type", "integer")
                    .put("description", "wait_text/wait_package: timeout in milliseconds."),
            )
        return AgentToolSchema.function(
            name = "screen",
            description = "Inspect or wait for the screen (actions: observe|wait_text|wait_package|wait). observe reads the UI tree first and only adds a screenshot when nodes are empty, the target cannot be uniquely identified, or the content is Canvas/map/image/QR; console/shell output is not the screen. wait_text waits for text, wait_package waits for an app, wait is a plain delay. Re-observe after releasing GUI control or after any ACTION_OUTCOME_UNKNOWN / DIRECTION_MISMATCH.",
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun pointerTool(): JSONObject {
        val properties = JSONObject()
            .put("action", actionProperty("tap", "tap", "tap_area", "long_press", "swipe", "scroll"))
            .put("x", JSONObject().put("type", "integer"))
            .put("y", JSONObject().put("type", "integer"))
            .put("x1", JSONObject().put("type", "integer"))
            .put("y1", JSONObject().put("type", "integer"))
            .put("x2", JSONObject().put("type", "integer"))
            .put("y2", JSONObject().put("type", "integer"))
            .put("coordinate_space", AgentToolSchema.coordinateSpace())
            .put(
                "duration_ms",
                JSONObject().put("type", "integer")
                    .put("description", "long_press/swipe: gesture duration in milliseconds."),
            )
            .put(
                "direction",
                JSONObject().put("type", "string")
                    .put("description", "scroll: direction to show content, e.g. down shows what is below."),
            )
        return AgentToolSchema.function(
            name = "pointer",
            description = "Coordinate gestures on the current canvas (actions: tap|tap_area|long_press|swipe|scroll). Prefer element when a node can be identified. coordinate_space must be stated explicitly: normalized (0-999) for screenshot-based positioning, screen for coordinates taken from ui_nodes. Read the after field of the result before repeating a gesture.",
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun elementTool(): JSONObject {
        val properties = JSONObject()
            .put("action", actionProperty("tap", "tap", "long_press", "scroll"))
            .put(
                "node_id",
                JSONObject().put("type", "string")
                    .put("description", "Node id from a previous screen observation."),
            )
            .put(
                "observation_id",
                JSONObject().put("type", "string")
                    .put("description", "Observation the node came from; a mismatch means the node is stale and the screen must be observed again."),
            )
            .put(
                "direction",
                JSONObject().put("type", "string")
                    .put("description", "scroll: direction to show content, e.g. down shows what is below."),
            )
            .put(
                "duration_ms",
                JSONObject().put("type", "integer")
                    .put("description", "long_press: duration in milliseconds."),
            )
        return AgentToolSchema.function(
            name = "element",
            description = "Act on a specific UI node (actions: tap|long_press|scroll). Always pass the node_id together with the observation_id it came from; if the observation is stale the action fails instead of guessing coordinates. Falls back to pointer only when no unique node can be identified.",
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun actionProperty(default: String, vararg actions: String): JSONObject =
        JSONObject()
            .put("type", "string")
            .put("description", "Action to perform; defaults to $default.")
            .put("enum", JSONArray().apply { actions.forEach { put(it) } })
}
