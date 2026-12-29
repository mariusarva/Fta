package io.github.mangi.eta.agent.tool

import org.json.JSONArray
import org.json.JSONObject
import io.github.mangi.eta.agent.model.AgentTerminalToolCatalog
import io.github.mangi.eta.agent.model.AgentFileToolCatalog
import io.github.mangi.eta.agent.model.AgentPhoneToolCatalog
import io.github.mangi.eta.agent.context.PersonalSearchTools

internal enum class RootRequirement { NONE, PARTIAL, REQUIRED }
internal enum class LsposedRequirement { NONE, OPTIONAL, REQUIRED }

internal enum class ToolSystemAccess { NONE, NOTIFICATIONS, USAGE, LOCATION, CALENDAR_READ, CALENDAR_WRITE }

internal data class LocalToolRequirement(
    val rootRequirement: RootRequirement,
    val lsposedRequirement: LsposedRequirement = LsposedRequirement.NONE,
    val accessibility: Boolean = false,
    val systemAccess: ToolSystemAccess = ToolSystemAccess.NONE,
    val colorOs: Boolean = false,
    val gui: Boolean = false,
    val freshObservation: Boolean = false,
)

/** 展示、模型目录与执行边界共同使用的本地工具能力合同。未登记的工具不能发布。 */
internal object AgentToolRequirements {
    private val definitions = buildMap {
        fun register(root: RootRequirement, vararg names: String) {
            names.forEach { name ->
                check(put(name, LocalToolRequirement(root)) == null) { "Duplicate tool: $name" }
            }
        }
        register(
            RootRequirement.NONE,
            "get_current_context", "search_apps", "launch_app", "present_to_user", "open_uri", "browser_use", "web_search", "image_search", "fetch_url", "download_url",
            "observe_screen", "release_gui", "tap", "tap_area", "tap_element", "long_press",
            "long_press_element", "swipe", "scroll", "scroll_element", "type_text", "input_text",
            "replace_text", "clear_text", "set_clipboard", "get_clipboard", "paste_text",
            "wait", "wait_for_text", "wait_for_package", "open_system_panel",
            "set_alarm", "set_timer", "device_status", "inspect_app", "media_control", "set_volume",
            "search_notification_history", "recent_app_activity", "app_usage_summary",
            "get_current_location", "get_device_environment", "memory_get", "memory_write",
            "character_memory_get", "character_memory_write",
            "mind_read", "mind_update", "mind_write_brief", "mind_forget",
            "skills_list", "skills_read", "skills_read_resource", "skills_list_curated",
            "skills_inspect_github", "skills_install_from_github",
            // 收口后的两个入口：不依赖无障碍/root，漏注册会直接 Runtime 失败
            // （Missing tool requirements: skills_search）
            "skills_search", "skills_inspect",
            // GUI 聚合入口：screen 只读；pointer/element 需要无障碍（下面另有登记）
            "screen", "pointer", "element",
            // 第二批：input / clipboard（漏注册会 Missing tool requirements）
            "input", "clipboard",
            // 第三批：app / present
            "app", "present",
            // 第五批：calendar 内部全是 PARTIAL，alarm / note 内部是 REQUIRED + ColorOS，
            // 按各自最严档登记；calendar 单独放 PARTIAL 段

            "generate_image", "update_task_list", "goal_manage", "plan_manage",
            "connector_install", "connector_list", "connector_call",
            "kb_ingest", "kb_search", "kb_list", "kb_read_section", "kb_table_query", "kb_table_upsert",
        )
        register(
            RootRequirement.PARTIAL,
            // 减工具第四批：两个聚合入口。内部动作 root 要求不一（get_flashlight 是 NONE、
            // get_device_state 是 REQUIRED），统一按最严档登记，宁可多要 root 也不越权执行。
            "device_info", "device_control",
            // 日历组内部全是 PARTIAL
            "calendar",
            "app_functions", "press_key", "network_info", "get_setting", "recent_notifications",
            "search_personal_orders", "terminal", "terminal_job", "terminal_daemon", "read_file",
            "write_file", "list_directory", "read_image", "show_image", "edit_file", "stat_file", "glob_files", "grep_files",
        )
        register(
            RootRequirement.REQUIRED,
            "app_inspect",
            "top_memory_apps", "top_storage_apps", "wifi_credentials", "read_sms_code",
            "get_logcat", "set_setting", "set_device_state", "app_state_control",
            "list_alarms", "list_active_timers", "get_health_summary", "search_clipboard_history",
            "search_media", "search_audio", "search_recordings", "search_files",
            "search_calendar_events", "search_contacts", "search_call_history", "search_messages",
            "search_downloads", "search_notes", "search_coloros_recordings",
            "search_recording_summaries", "search_system_memories", "search_saved_places",
            "search_qq_chat_images", "search_wechat_chat_images",
        )
        PersonalSearchTools.names.forEach { put(it, LocalToolRequirement(RootRequirement.REQUIRED, colorOs = true)) }
        AgentPhoneToolCatalog.entries.forEach { entry ->
            put(entry.name, LocalToolRequirement(entry.root, colorOs = entry.colorOs,
                systemAccess = if (entry.name.contains("calendar")) {
                    if (entry.write) ToolSystemAccess.CALENDAR_WRITE else ToolSystemAccess.CALENDAR_READ
                } else ToolSystemAccess.NONE))
        }
        put("search_calendar_events", LocalToolRequirement(RootRequirement.PARTIAL, systemAccess = ToolSystemAccess.CALENDAR_READ))
        // 第五批聚合入口：必须在 AgentPhoneToolCatalog 循环之后覆盖，
        // 否则 calendar 会被 entry 循环里的 put 覆盖成某个子工具的档位。
        // calendar 内部含读与写，systemAccess 取 CALENDAR_WRITE 保守处理。
        put("calendar", LocalToolRequirement(RootRequirement.PARTIAL, systemAccess = ToolSystemAccess.CALENDAR_WRITE))
        // alarm 组内部档位不一致：create/list 走 DeviceCatalog（无 ColorOS 限制），
        // 只有 update_time / set_enabled / delete 走 PhoneToolCatalog 且标 ColorOS。
        // 合并入口不能一刀切标 colorOs —— 否则在小米等非 ColorOS 机上整个 alarm 消失，
        // 连本来可用的"定个闹钟"都没了。这里只要求 root，ColorOS 限制下沉到调用时判定。
        put("alarm", LocalToolRequirement(RootRequirement.REQUIRED))
        // note 组同样不能一刀切：search 走 NativePersonalQueries（内容提供者，不依赖 ColorOS），
        // 只有 read/create/delete 走 NoteOperations（ColorOS 便签）。整组标 colorOs 会让小米机上
        // 连"查便签"都消失。ColorOS 缺失时由 NoteOperations 自身返回业务错误。
        put("note", LocalToolRequirement(RootRequirement.REQUIRED))
        // personal_search 组：多数来源走 root 通道读库（REQUIRED），
        // 但组内也有不依赖 root 的（如 recent_notifications 走 PARTIAL）。
        // 按最严登记为 REQUIRED；不加 colorOs —— 组内只有部分来源限 ColorOS，
        // 一刀切会让非 ColorOS 机丢掉大部分检索能力（v1.2.15 的教训）。
        put("personal_search", LocalToolRequirement(RootRequirement.REQUIRED))
        // 活动与凭据组：组内含 wifi_credentials / read_sms_code / get_logcat（原 REQUIRED），
        // 以及 app_usage / recent_apps / health（原敏感读，多数也走 root）。
        // 统一按 REQUIRED 登记；不加 colorOs（组内仅部分来源依赖厂商，一刀切会误伤）。
        put("personal_activity", LocalToolRequirement(RootRequirement.REQUIRED))
        put("read_credentials", LocalToolRequirement(RootRequirement.REQUIRED))
        listOf(
            "observe_screen", "screen", "pointer", "element", "input", "app", "tap", "tap_area", "tap_element", "long_press",
            "long_press_element", "swipe", "scroll", "scroll_element", "type_text", "input_text",
            "replace_text", "clear_text", "paste_text", "press_key", "open_system_panel",
            "wait_for_text", "wait_for_package",
        ).forEach { name -> put(name, getValue(name).copy(accessibility = true)) }
        listOf(
            "observe_screen", "screen", "pointer", "element", "input", "clipboard", "app", "present", "launch_app", "present_to_user", "open_uri", "open_system_panel",
            "wait", "wait_for_text", "wait_for_package", "set_clipboard", "get_clipboard",
        ).forEach { name -> put(name, getValue(name).copy(gui = true)) }
        listOf(
            "tap", "tap_area", "tap_element", "long_press", "long_press_element", "swipe",
            "scroll", "scroll_element", "pointer", "element", "input", "type_text", "input_text", "replace_text", "clear_text",
            "paste_text", "press_key",
        ).forEach { name -> put(name, getValue(name).copy(gui = true, freshObservation = true)) }
        mapOf(
            "recent_notifications" to ToolSystemAccess.NOTIFICATIONS,
            "search_notification_history" to ToolSystemAccess.NOTIFICATIONS,
            "search_personal_orders" to ToolSystemAccess.NOTIFICATIONS,
            "recent_app_activity" to ToolSystemAccess.USAGE,
            "app_usage_summary" to ToolSystemAccess.USAGE,
            "get_current_location" to ToolSystemAccess.LOCATION,
        ).forEach { (name, access) -> put(name, getValue(name).copy(systemAccess = access)) }
        listOf(
            "search_notes", "search_coloros_recordings", "search_recording_summaries",
            "search_system_memories", "search_saved_places",
        ).forEach { name -> put(name, getValue(name).copy(colorOs = true)) }
        // 系统记忆优先使用 Hook 桥接，框架失联时仍有独立的 Root 快照来源。
        listOf("search_system_memories", "search_saved_places", "search_personal_orders").forEach { name ->
            put(name, getValue(name).copy(lsposedRequirement = LsposedRequirement.OPTIONAL))
        }
    }

    val toolNames: Set<String> get() = definitions.keys

    fun find(name: String): LocalToolRequirement? = definitions[PersonalSearchTools.canonical(name)]

    fun rootRequirement(name: String): RootRequirement =
        requireNotNull(find(name)) { "Missing tool requirements: $name" }.rootRequirement

    fun requiresAccessibility(name: String): Boolean = find(name)?.accessibility == true

    fun requiresGuiControl(name: String?): Boolean = name?.let(::find)?.gui == true

    fun requiresFreshObservation(name: String): Boolean = find(name)?.freshObservation == true

    fun hasForegroundIntentFallback(name: String?): Boolean = name == "set_alarm" || name == "set_timer"

    fun rootDenied(name: String, arguments: JSONObject, rootAvailable: Boolean): Boolean {
        if (rootAvailable) return false
        if (rootRequirement(name) == RootRequirement.REQUIRED) return true
        return when (name) {
            "press_key" -> arguments.optString("button").equals("PASTE", ignoreCase = true)
            "input" -> arguments.optString("action", "text") == "key" &&
                arguments.optString("button").equals("PASTE", ignoreCase = true)
            else -> false
        }
    }

    /** 复制后收窄，不能修改下一轮或另一个 run 共用的原始 Schema。 */
    fun project(tools: JSONArray, rootAvailable: Boolean): JSONArray = JSONArray().also { result ->
        for (index in 0 until tools.length()) {
            val original = tools.getJSONObject(index)
            val name = original.getJSONObject("function").getString("name")
            val requirement = rootRequirement(name)
            if (!rootAvailable && requirement == RootRequirement.REQUIRED) continue
            val tool = JSONObject(original.toString())
            if (!rootAvailable) projectUnprivileged(tool.getJSONObject("function"))
            result.put(tool)
        }
    }

    private fun projectUnprivileged(function: JSONObject) {
        val properties = function.getJSONObject("parameters").optJSONObject("properties")
        if (function.getString("name") in AgentFileToolCatalog.names + AgentTerminalToolCatalog.names) {
            properties?.optJSONObject("identity")?.put("enum", JSONArray().put("user"))
                ?.put("description", "显式选择宿主身份；当前可用 user（Fta App UID）。省略时沿用本次运行的默认身份。")
        }
        when (function.getString("name")) {
            "read_image", "show_image" -> properties?.getJSONObject("path")?.put("description",
                "当前应用有权读取的绝对图片路径、file URI 或已授权的 content URI。")
            "press_key" -> properties?.getJSONObject("button")?.let { button ->
                val values = button.getJSONArray("enum")
                button.put("enum", JSONArray().also { allowed ->
                    for (i in 0 until values.length()) {
                        val value = values.getString(i)
                        if (!value.equals("PASTE", ignoreCase = true)) allowed.put(value)
                    }
                })
                button.put("description", "无障碍支持的系统按键；输入文本请使用 input（action=text）。")
            }
            "search_personal_orders" -> function.put("description",
                "从用户已授权保存的通知历史检索外卖、购物、快递、票券和出行订单。")
        }
    }
}
