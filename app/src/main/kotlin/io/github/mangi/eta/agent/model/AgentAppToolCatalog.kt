package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * 减工具第三批：应用启停 / 链接 / 系统面板 / 投屏 / 释放，6 个入口压成 2 个。
 *
 * | 新入口 | action | 原工具 |
 * |---|---|---|
 * | app | launch（默认） | launch_app |
 * |     | search | search_apps |
 * |     | uri | open_uri |
 * |     | panel | open_system_panel |
 * | present | show（默认） | present_to_user |
 * |         | release | release_gui |
 *
 * 旧名字不再进工具清单（[consolidatedNames] 会被从 JSONArray 里剔除），
 * 但 `AgentLocalTools` 的分发与 `ApprovalRules` 的解析仍认它们，保证历史会话可回放。
 *
 * `get_current_context` 不并入：它属于设备上下文，不是 GUI 操作。
 */
internal object AgentAppToolCatalog {

    /** 被合并掉的旧工具名：装配时从清单里剔除，模型不再看到。 */
    val consolidatedNames: Set<String> = setOf(
        "launch_app", "search_apps", "open_uri", "open_system_panel",
        "present_to_user", "release_gui",
    )

    fun appendTo(tools: JSONArray) {
        tools
            .put(appTool())
            .put(presentTool())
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

    private fun appTool(): JSONObject {
        val properties = JSONObject()
            .put("action", actionProperty("launch", "launch", "search", "uri", "panel"))
            .put(
                "package_name",
                JSONObject().put("type", "string")
                    .put("description", "launch: exact Android package name, e.g. com.tencent.mobileqq."),
            )
            .put(
                "app_name",
                JSONObject().put("type", "string")
                    .put("description", "launch: application display name, e.g. QQ. Fails with candidates when the match is ambiguous."),
            )
            .put(
                "display",
                JSONObject().put("type", "string")
                    .put("enum", JSONArray().put("auto").put("virtual").put("main"))
                    .put("description", "launch: auto (default, cross-app work prefers the background virtual display), virtual, or main (physical main screen)."),
            )
            .put(
                "query",
                JSONObject().put("type", "string")
                    .put("description", "search: app name or package substring."),
            )
            .put(
                "include_system",
                JSONObject().put("type", "boolean")
                    .put("description", "search: include system apps, default false."),
            )
            .put(
                "limit",
                JSONObject().put("type", "integer")
                    .put("description", "search: 1 to 20 results, default 10."),
            )
            .put(
                "uri",
                JSONObject().put("type", "string")
                    .put("description", "uri: a definitely valid URI the system can handle (https, tel, geo, app deep link). Never invent one."),
            )
            .put(
                "panel",
                JSONObject().put("type", "string")
                    .put("enum", JSONArray().put("notifications").put("quick_settings"))
                    .put("description", "panel: which system panel to open."),
            )
        return AgentToolSchema.function(
            name = "app",
            description = "Work with applications on the phone (actions: launch|search|uri|panel). search finds installed apps by name or package; launch starts one (package_name preferred, app_name allows a fuzzy match that fails with candidates when ambiguous; ok=true only means the request was submitted, launch_status=window_observed confirms a window was observed); uri hands a real URI to another app for handling; panel opens the notification shade or quick settings. Do not invent URIs.",
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun presentTool(): JSONObject {
        val properties = JSONObject()
            .put("action", actionProperty("show", "show", "release"))
            .put(
                "reason",
                JSONObject().put("type", "string")
                    .put("description", "show: optional short reason shown to the user, e.g. payment confirmation page."),
            )
        return AgentToolSchema.function(
            name = "present",
            description = "Move the prepared virtual-display screen to the physical main screen for the user (action=show), or release GUI control so other sessions can use the phone (action=release). Only show when the task reached a checkout / QR code / handover page or the user wants to look at that app; pure background queries do not need it. After release or after the user takes over, the old observation and coordinates are void.",
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun actionProperty(default: String, vararg actions: String): JSONObject =
        JSONObject()
            .put("type", "string")
            .put("description", "Action to perform; defaults to $default.")
            .put("enum", JSONArray().apply { actions.forEach { put(it) } })
}
