package io.github.mangi.eta.agent.tool

import io.github.mangi.eta.agent.model.AgentDeviceConsolidatedToolCatalog
import org.json.JSONObject

/**
 * 设备聚合入口 → 原工具名 / 原参数的还原。
 *
 * [AgentDeviceConsolidatedToolCatalog] 把 23 个设备工具压成 `device_info` / `device_control` 两个入口；
 * 执行前必须把 `(入口, action)` 还原成旧工具名，并恢复旧工具期望的参数名，
 * 否则 `AgentStructuredDeviceTools` 里那些按旧字段取值的分支会静默拿到空值。
 *
 * 两条硬规则：
 * 1. `media_control` 与 `app_state_control` 自身就读 `args["action"]`，与入口的 `action` 撞名，
 *    因此聚合层用 `sub_action` 承载它们的子动作，还原时写回 `action`。
 * 2. 其余工具的参数名与聚合层保持一致（`target`/`enabled`/`percent`/`seconds`/`mode`/`stream`/
 *    `namespace`/`key`/`value`/`package_name`/`user_id`/`limit`），无需搬动。
 */
internal object AgentDeviceToolArgs {

    /** action → 原工具名。未命中返回 null，调用方按「非聚合入口」处理。 */
    private val INFO_ACTIONS: Map<String, String> = mapOf(
        "device_state" to "get_device_state",
        "display" to "get_display_state",
        "sound" to "get_sound_state",
        "flashlight" to "get_flashlight",
        "hotspot" to "get_hotspot",
        "setting" to "get_setting",
        "app" to "inspect_app",
        "status" to "device_status",
        "network" to "network_info",
        "memory" to "top_memory_apps",
        "storage" to "top_storage_apps",
    )

    private val CONTROL_ACTIONS: Map<String, String> = mapOf(
        "brightness" to "set_brightness",
        "screen_timeout" to "set_screen_timeout",
        "sound_mode" to "set_sound_mode",
        "do_not_disturb" to "set_do_not_disturb",
        "volume" to "set_volume",
        "media" to "media_control",
        "flashlight" to "set_flashlight",
        "hotspot" to "set_hotspot",
        "state" to "set_device_state",
        "setting" to "set_setting",
        "app_state" to "app_state_control",
    )

    /** 自身读 `args["action"]` 的旧工具：子动作从 `sub_action` 搬回 `action`。 */
    private val SUB_ACTION_TOOLS: Set<String> = setOf("media_control", "app_state_control")

    fun isConsolidated(toolName: String): Boolean =
        toolName == "device_info" || toolName == "device_control"

    /** 解析出要执行的原工具名；未命中返回 null。 */
    fun resolveToolName(toolName: String, args: JSONObject): String? {
        val action = args.optString("action").trim().lowercase()
        return when (toolName) {
            "device_info" -> INFO_ACTIONS[action.ifBlank { "device_state" }]
            "device_control" -> CONTROL_ACTIONS[action.ifBlank { "brightness" }]
            else -> null
        }
    }

    /**
     * 还原旧工具期望的参数。返回新对象，不改调用方传入的 args。
     * [resolvedName] 必须是 [resolveToolName] 的结果（旧工具名）。
     */
    fun restoreArguments(resolvedName: String, args: JSONObject): JSONObject {
        val out = JSONObject(args.toString())
        if (resolvedName in SUB_ACTION_TOOLS) {
            val sub = out.optString("sub_action").trim()
            if (sub.isNotEmpty()) {
                out.put("action", sub)
            } else {
                out.remove("action") // 入口名占了 action，清掉避免误读成入口 action
            }
            out.remove("sub_action")
        } else {
            // 非子动作工具：action 是入口自己的，旧工具不认，去掉以免污染
            out.remove("action")
        }
        // 空串参数清掉，避免旧工具把 "" 当成有效值（例如 target="" 会被当成未知开关）
        val keys = out.keys().asSequence().toList()
        keys.forEach { k ->
            if (out.opt(k) is String && (out.optString(k).isEmpty())) out.remove(k)
        }
        return out
    }
}
