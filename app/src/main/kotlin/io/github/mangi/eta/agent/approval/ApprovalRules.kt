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
        "list_directory", "glob_files", "grep_files", "skills_list", "skills_read",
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
        redLine(toolName, argumentsJson)?.let { reason ->
            return ApprovalAssessment(ApprovalRisk.DESTRUCTIVE, reason, redLine = reason)
        }
        return when {
            toolName == "connector_list" ->
                ApprovalAssessment(ApprovalRisk.SAFE, "只读列出连接器")
            toolName == "connector_install" ->
                ApprovalAssessment(ApprovalRisk.SENSITIVE_WRITE, "安装外部 API 连接器")
            toolName == "kb_ingest" ->
                ApprovalAssessment(ApprovalRisk.SAFE, "写入本地知识库")
            toolName == "kb_search" || toolName == "kb_list" ->
                ApprovalAssessment(ApprovalRisk.SAFE, "检索本地知识库")
            toolName == "connector_call" ->
                ApprovalAssessment(ApprovalRisk.CREDENTIAL, "调用外部 API（可能携带凭据）")
            toolName.startsWith("mcp_") ->
                ApprovalAssessment(ApprovalRisk.CREDENTIAL, "调用外部 MCP 服务")
            toolName in credentialTools ->
                ApprovalAssessment(ApprovalRisk.CREDENTIAL, "读取凭据或系统设置")
            // 追加目标预算等于放开 agent 的自主运行额度，必须用户点头；其余 goal_manage 操作放行。
            toolName == "goal_manage" && argumentsJson.contains("round_budget") ->
                ApprovalAssessment(ApprovalRisk.SENSITIVE_WRITE, "追加目标轮次预算")
            toolName in safeTools ->
                ApprovalAssessment(ApprovalRisk.SAFE, "只读查询")
            toolName in sensitiveReadTools ->
                ApprovalAssessment(ApprovalRisk.SENSITIVE_READ, "读取个人数据")
            toolName in destructiveTools ->
                ApprovalAssessment(ApprovalRisk.DESTRUCTIVE, "会删除或中断数据")
            toolName in systemTools ->
                ApprovalAssessment(ApprovalRisk.SYSTEM, "系统级操作")
            else ->
                ApprovalAssessment(ApprovalRisk.SENSITIVE_WRITE, "会改变设备状态")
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
