package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * 减工具第四批（领域化）：设备状态与开关，16 个入口压成 2 个。
 *
 * 与前三批（按动作合并 GUI）不同，这批按**领域**收口：读归读、写归写，
 * 模型只需在两个入口里挑 action，不用记十几个工具名。
 *
 * | 新入口 | action | 原工具 |
 * |---|---|---|
 * | device_info | device_state（默认） | get_device_state |
 * |             | display | get_display_state |
 * |             | sound | get_sound_state |
 * |             | flashlight | get_flashlight |
 * |             | hotspot | get_hotspot |
 * |             | media | （无，走 device_control media=play/pause/next…） |
 * |             | setting | get_setting |
 * |             | app | inspect_app |
 * |             | status | device_status |
 * |             | network | network_info |
 * |             | memory / storage | top_memory_apps / top_storage_apps |
 * | device_control | brightness（默认） | set_brightness |
 * |                | screen_timeout | set_screen_timeout |
 * |                | sound_mode | set_sound_mode |
 * |                | do_not_disturb | set_do_not_disturb |
 * |                | volume | set_volume |
 * |                | media | media_control |
 * |                | flashlight | set_flashlight |
 * |                | hotspot | set_hotspot |
 * |                | state | set_device_state |
 * |                | setting | set_setting |
 * |                | app_state | app_state_control |
 *
 * 旧名字不再进工具清单（[consolidatedNames] 会被从 JSONArray 里剔除），
 * 但 `AgentLocalTools` 的分发与 `ApprovalRules` 的解析仍认它们，保证历史会话可回放。
 *
 * 注意：被合并的旧工具里 root 要求不同（get_flashlight 是 NONE，get_device_state 是 REQUIRED），
 * 所以两个新入口统一按各自最严的档位登记，见 AgentToolRequirements。
 */
internal object AgentDeviceConsolidatedToolCatalog {

    /** 被合并掉的旧工具名：装配时从清单里剔除，模型不再看到。 */
    val consolidatedNames: Set<String> = setOf(
        // device_info 组
        "get_device_state", "get_display_state", "get_sound_state", "get_flashlight", "get_hotspot",
        "get_setting", "inspect_app", "device_status", "network_info",
        "top_memory_apps", "top_storage_apps",
        // device_control 组
        "set_brightness", "set_screen_timeout", "set_sound_mode", "set_do_not_disturb",
        "set_volume", "media_control", "set_flashlight", "set_hotspot", "set_device_state",
        "set_setting", "app_state_control",
    )

    fun appendTo(tools: JSONArray) {
        tools
            .put(deviceInfoTool())
            .put(deviceControlTool())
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

    private fun deviceInfoTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                actionProperty(
                    "device_state",
                    "device_state", "display", "sound", "flashlight", "hotspot",
                    "setting", "app", "status", "network", "memory", "storage",
                ),
            )
            .put(
                "target",
                JSONObject().put("type", "string")
                    .put("description", "device_state: which system toggle to query, e.g. wifi, bluetooth, mobile_data, airplane_mode, location, nfc, battery_saver, auto_rotate, auto_brightness, dark_mode, night_light."),
            )
            .put(
                "namespace",
                JSONObject().put("type", "string")
                    .put("enum", JSONArray().put("system").put("secure").put("global"))
                    .put("description", "setting: settings namespace."),
            )
            .put(
                "key",
                JSONObject().put("type", "string")
                    .put("description", "setting: exact settings key."),
            )
            .put(
                "package_name",
                JSONObject().put("type", "string")
                    .put("description", "app: exact Android package name."),
            )
            .put(
                "user_id",
                JSONObject().put("type", "integer")
                    .put("description", "Android user id; other users or work profiles return USER_SCOPE_UNSUPPORTED."),
            )
            .put(
                "permission_offset",
                JSONObject().put("type", "integer")
                    .put("description", "app: offset into the requested permission list, default 0."),
            )
            .put(
                "permission_limit",
                JSONObject().put("type", "integer")
                    .put("description", "app: max permissions to return, default 100, max 200."),
            )
            .put(
                "limit",
                JSONObject().put("type", "integer")
                    .put("description", "memory / storage: max entries, default 10, max 30."),
            )
        return AgentToolSchema.function(
            name = "device_info",
            description = "Read device state without touching GUI (actions: device_state|display|sound|flashlight|hotspot|setting|app|status|network|memory|storage). All actions here are read-only: query current toggles, brightness and timeouts, volume and DND, flashlight and hotspot state, a single Settings value, an installed app's version and permissions, battery/memory/storage summary, current connectivity, and the top memory or storage consumers.",
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun deviceControlTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                actionProperty(
                    "brightness",
                    "brightness", "screen_timeout", "sound_mode", "do_not_disturb",
                    "volume", "media", "flashlight", "hotspot", "state", "setting", "app_state",
                ),
            )
            .put(
                "percent",
                JSONObject().put("type", "integer")
                    .put("description", "brightness: 0 to 100."),
            )
            .put(
                "seconds",
                JSONObject().put("type", "integer")
                    .put("description", "screen_timeout: 15 to 1800."),
            )
            .put(
                "mode",
                JSONObject().put("type", "string")
                    .put("description", "sound_mode: normal|silent|vibrate. do_not_disturb: off|priority|alarms|silent."),
            )
            .put(
                "stream",
                JSONObject().put("type", "string")
                    .put("description", "volume: media|alarm|ring|notification|voice_call|system."),
            )
            .put(
                "enabled",
                JSONObject().put("type", "boolean")
                    .put("description", "flashlight / hotspot / state: true to enable, false to disable."),
            )
            .put(
                "target",
                JSONObject().put("type", "string")
                    .put("description", "state: which system toggle to change, e.g. wifi, bluetooth, airplane_mode, location, dark_mode."),
            )
            .put(
                "sub_action",
                JSONObject().put("type", "string")
                    .put("description", "media: play|pause|play_pause|next|previous|stop. app_state: force_stop|freeze|unfreeze. 这两个动作的子动作放这里，因为 action 已被入口本身占用。"),
            )
            .put(
                "namespace",
                JSONObject().put("type", "string")
                    .put("enum", JSONArray().put("system").put("secure").put("global"))
                    .put("description", "setting: settings namespace."),
            )
            .put(
                "key",
                JSONObject().put("type", "string")
                    .put("description", "setting: exact settings key."),
            )
            .put(
                "value",
                JSONObject().put("type", "string")
                    .put("description", "setting: new value."),
            )
            .put(
                "package_name",
                JSONObject().put("type", "string")
                    .put("description", "app_state: exact Android package name."),
            )
            .put(
                "user_id",
                JSONObject().put("type", "integer")
                    .put("description", "Android user id; other users or work profiles return USER_SCOPE_UNSUPPORTED."),
            )
        return AgentToolSchema.function(
            name = "device_control",
            description = "Change device state directly without GUI (actions: brightness|screen_timeout|sound_mode|do_not_disturb|volume|media|flashlight|hotspot|state|setting|app_state). Writes are read back for verification; an asynchronous toggle that has not settled returns unconfirmed, so check the state instead of replaying the same call.",
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun actionProperty(default: String, vararg actions: String): JSONObject =
        JSONObject()
            .put("type", "string")
            .put("description", "Action to perform; defaults to $default.")
            .put("enum", JSONArray().apply { actions.forEach { put(it) } })
}
