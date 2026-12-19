package io.github.mangi.eta.agent.approval

import org.json.JSONObject

/**
 * 工具风险判定与硬红线。
 *
 * 判定原则：**宁可多问，不要漏问**。没被明确列进白名单的工具一律按写入处理，
 * 这样以后新增工具不会默认获得静默执行权。
 *
 * 硬红线用**正则精确匹配目标**，不能做子串包含：
 * `rm -rf /workspace/临时/x` 是正常清理，和 `rm -rf /` 完全不是一回事，
 * 用 `contains("rm -rf /")` 会把前者一起拦掉。
 */
internal object ApprovalRules {

    private val safeTools = setOf(
        "get_current_context", "device_status", "network_info", "search_apps",
        "observe_screen", "get_display_state", "get_sound_state", "get_device_state",
        "get_flashlight", "get_hotspot", "inspect_app", "stat_file", "get_page_info",
        "list_directory", "glob_files", "grep_files", "skills_list", "skills_read", "skills_search",
        "skills_list_curated", "tasks_list", "list_calendars", "read_calendar_event",
        "list_alarms", "list_active_timers", "get_readable", "find_elements", "get_text",
        "memory_get", "character_memory_get",
        // 目标与计划只改 App 内部状态，不碰设备；放进 SAFE 避免长任务被反复打断。
        "plan_manage", "update_task_list",
    )

    private val credentialTools = setOf(
        "wifi_credentials", "read_sms_code", "get_setting", "get_clipboard",
        "search_clipboard_history", "set_setting",
    )

    private val sensitiveReadTools = setOf(
        "get_logcat", "recent_notifications", "search_notification_history",
        "recent_app_activity", "app_usage_summary", "get_health_summary",
        "get_current_location", "read_image", "read_file",
        "search_media", "search_audio", "search_recordings", "search_files",
        "search_messages", "search_contacts", "search_call_history",
        "search_calendar_events", "search_downloads", "search_personal_orders",
        "search_qq_chat_images", "search_wechat_chat_images", "search_notes",
        "search_coloros_notes", "search_system_memories", "search_coloros_memories",
        "search_memory_collections", "search_bills", "search_flights", "search_hotels",
        "search_trains", "search_daily_events", "search_todos", "search_calendar_todos",
        "search_saved_places", "search_recording_summaries", "search_url",
        "top_memory_apps", "top_storage_apps",
    )

    private val destructiveTools = setOf(
        "delete_alarm", "delete_calendar_event", "delete_note", "tasks_delete",
        "force_stop", "freeze", "app_state_control",
    )

    private val systemTools = setOf(
        "terminal", "terminal_job", "terminal_daemon", "set_device_state",
        "open_system_panel", "set_alarm", "set_timer",
    )

    /**
     * 命中即拒绝、不给批准机会的硬红线。
     *
     * 全部用正则锚定**操作目标**，不做子串包含；误报会直接卡死正常任务。
     */
    private val redLinePatterns: List<Pair<Regex, String>> = listOf(
        // rm -rf /  或  rm -rf /*  ：目标必须正好是根目录
        Regex("""\brm\s+(?:-\S+\s+)*/(?=\s|$)""") to "尝试删除根目录",
        Regex("""\brm\s+(?:-\S+\s+)*/\*""") to "尝试删除根目录",
        // mkfs.ext4 /dev/block/...
        Regex("""\bmkfs(\.[a-z0-9]+)?\s""") to "尝试格式化分区",
        // dd 写块设备
        Regex("""\bdd\s+.*\bof=/dev/(block|sd|mmcblk)""") to "直接写块设备",
        // 卸载或清空 Fta 自身
        Regex("""\bpm\s+(uninstall|clear)\s+io\.github\.mangi\.eta\b""") to "尝试卸载或清空 Fta 自身",
    )

    fun assess(toolName: String, argumentsJson: String): ApprovalAssessment {
        // 聚合入口先按 action 解析成「等效的旧工具名」，再走原有分档：
        // 既不会整组掉进默认 SENSITIVE_WRITE，也不能借某个只读 action 混过审批。
        val effective = resolveConsolidated(toolName, argumentsJson)
        redLine(effective, argumentsJson)?.let { reason ->
            return ApprovalAssessment(ApprovalRisk.DESTRUCTIVE, reason, redLine = reason)
        }
        return when {
            effective == "connector_list" ->
                ApprovalAssessment(ApprovalRisk.SAFE, "只读列出连接器")
            effective == "connector_install" ->
                ApprovalAssessment(ApprovalRisk.SENSITIVE_WRITE, "安装外部 API 连接器")
            effective == "kb_ingest" || effective == "kb_table_upsert" ->
                ApprovalAssessment(ApprovalRisk.SAFE, "写入本地知识库")
            effective == "kb_search" || effective == "kb_list" ||
                effective == "kb_read_section" || effective == "kb_table_query" ->
                ApprovalAssessment(ApprovalRisk.SAFE, "检索本地知识库")
            effective == "connector_call" ->
                ApprovalAssessment(ApprovalRisk.CREDENTIAL, "调用外部 API（可能携带凭据）")
            effective.startsWith("mcp_") ->
                ApprovalAssessment(ApprovalRisk.CREDENTIAL, "调用外部 MCP 服务")
            effective in credentialTools ->
                ApprovalAssessment(ApprovalRisk.CREDENTIAL, "读取凭据或系统设置")
            // 追加目标预算等于放开 agent 的自主运行额度，必须用户点头；其余 goal_manage 操作放行。
            effective == "goal_manage" && argumentsJson.contains("round_budget") ->
                ApprovalAssessment(ApprovalRisk.SENSITIVE_WRITE, "追加目标轮次预算")
            effective in safeTools ->
                ApprovalAssessment(ApprovalRisk.SAFE, "只读查询")
            effective in sensitiveReadTools ->
                ApprovalAssessment(ApprovalRisk.SENSITIVE_READ, "读取个人数据")
            effective in destructiveTools ->
                ApprovalAssessment(ApprovalRisk.DESTRUCTIVE, "会删除或中断数据")
            effective in systemTools ->
                ApprovalAssessment(ApprovalRisk.SYSTEM, "系统级操作")
            else ->
                ApprovalAssessment(ApprovalRisk.SENSITIVE_WRITE, "会改变设备状态")
        }
    }

    /**
     * 聚合入口 → 等效旧工具名。未知名字原样返回。
     * GUI 组（screen/pointer/element/input/app/clipboard/present）先放好映射，
     * 目录合并前名字不会命中，属于「先铺地基」。
     */
    private fun resolveConsolidated(name: String, argumentsJson: String): String {
        val action = runCatching { org.json.JSONObject(argumentsJson).optString("action") }
            .getOrDefault("")
        return when (name) {
            "skills_search" -> "skills_list"
            "skills_inspect" -> if (action == "install") "skills_install_from_github" else "skills_read"
            "screen" -> "observe_screen"
            "pointer", "element" -> "tap_element"
            "input" -> if (action == "key") "press_key" else "type_text"
            "app" -> when (action) {
                "search" -> "search_apps"
                "uri" -> "open_uri"
                "panel" -> "open_system_panel"
                else -> "launch_app"
            }
            "clipboard" -> if (action == "set") "set_clipboard" else "get_clipboard"
            "present" -> if (action == "release") "release_gui" else "present_to_user"
            // 设备聚合入口：按 action 还原成旧工具名，沿用它原来的审批档位
            "device_info" -> when (action.ifBlank { "device_state" }) {
                "device_state" -> "get_device_state"
                "display" -> "get_display_state"
                "sound" -> "get_sound_state"
                "flashlight" -> "get_flashlight"
                "hotspot" -> "get_hotspot"
                "setting" -> "get_setting"
                "app" -> "inspect_app"
                "status" -> "device_status"
                "network" -> "network_info"
                "memory" -> "top_memory_apps"
                "storage" -> "top_storage_apps"
                else -> name
            }
            // 活动与凭据聚合入口：action → 旧工具名
            "personal_activity", "read_credentials" -> {
                val spec = io.github.mangi.eta.agent.model.AgentActivityCredentialCatalog.specOf(name)
                spec?.members?.get(action.ifBlank { spec.defaultSelector }) ?: name
            }
            // 个人检索聚合入口：source → 旧工具名
            "personal_search" -> {
                val spec = io.github.mangi.eta.agent.model.AgentPersonalSearchConsolidatedCatalog.spec
                spec.members[action.ifBlank { spec.defaultSource }] ?: name
            }
            // 个人域聚合入口：selector 直接就是旧工具名（calendar/alarm/note 三组）
            "calendar", "alarm", "note" -> {
                val spec = io.github.mangi.eta.agent.model.AgentPersonalDomainToolCatalog.specOf(name)
                val sel = action.ifBlank { spec?.defaultSelector.orEmpty() }
                spec?.members?.get(sel) ?: name
            }
            "device_control" -> when (action.ifBlank { "brightness" }) {
                "brightness" -> "set_brightness"
                "screen_timeout" -> "set_screen_timeout"
                "sound_mode" -> "set_sound_mode"
                "do_not_disturb" -> "set_do_not_disturb"
                "volume" -> "set_volume"
                "media" -> "media_control"
                "flashlight" -> "set_flashlight"
                "hotspot" -> "set_hotspot"
                "state" -> "set_device_state"
                "setting" -> "set_setting"
                "app_state" -> "app_state_control"
                else -> name
            }
            else -> name
        }
    }

    private fun redLine(toolName: String, argumentsJson: String): String? {
        if (toolName != "terminal" && toolName != "terminal_job" && toolName != "terminal_daemon") {
            return null
        }
        val command = runCatching {
            JSONObject(argumentsJson.ifBlank { "{}" }).optString("command", "")
        }.getOrNull().orEmpty()
        if (command.isBlank()) return null
        val normalized = command.lowercase().replace(Regex("\\s+"), " ")
        redLinePatterns.forEach { (pattern, reason) ->
            if (pattern.containsMatchIn(normalized)) return reason
        }
        return null
    }
}
