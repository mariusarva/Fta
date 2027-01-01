package io.github.mangi.eta.ui.components

import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.Date
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.icon.symbol.GesturePassword
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.HapticIntensity
import top.yukonga.miuix.kmp.icon.symbol.HealthyPhoneUsage
import top.yukonga.miuix.kmp.icon.symbol.HtmlViewer
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.Keyboard
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.Maintenance
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.Mic
import top.yukonga.miuix.kmp.icon.symbol.MoreConnections
import top.yukonga.miuix.kmp.icon.symbol.MultiSelect
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.icon.symbol.MyDevice
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.OpenWithOtherApp
import top.yukonga.miuix.kmp.icon.symbol.Paste
import top.yukonga.miuix.kmp.icon.symbol.PasteEditPoint
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Replace
import top.yukonga.miuix.kmp.icon.symbol.Scan
import top.yukonga.miuix.kmp.icon.symbol.Schedule
import top.yukonga.miuix.kmp.icon.symbol.ScreenCapture
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.SearchDevice
import top.yukonga.miuix.kmp.icon.symbol.SecurityCheck
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.SharedMembers
import top.yukonga.miuix.kmp.icon.symbol.Store
import top.yukonga.miuix.kmp.icon.symbol.SwapSmallWindows
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.icon.symbol.Wlan

internal fun iconForTool(toolId: String): VariableSymbol = when (toolId) {
    "observe", "observe_screen", "screen" -> MiuixIcons.Symbol.Scan
    "click", "tap", "tap_element", "pointer" -> MiuixIcons.Symbol.HapticIntensity
    "element" -> MiuixIcons.Symbol.GesturePassword
    "tap_area" -> MiuixIcons.Symbol.Location
    "long_press", "long_press_element" -> MiuixIcons.Symbol.GesturePassword
    "swipe" -> MiuixIcons.Symbol.OpenWithOtherApp
    "scroll", "scroll_element" -> MiuixIcons.Symbol.SwapSmallWindows
    "clipboard", "paste_text" -> MiuixIcons.Symbol.PasteEditPoint
    "get_clipboard", "set_clipboard" -> MiuixIcons.Symbol.Paste
    "update_task_list" -> MiuixIcons.Symbol.MultiSelect
    "goal_manage" -> MiuixIcons.Symbol.MultiSelect
    "plan_manage" -> MiuixIcons.Symbol.SwapSmallWindows
    "connector_install", "connector_list", "connector_call" -> MiuixIcons.Symbol.GlobalVpn
    "kb_ingest", "kb_search", "kb_list", "kb_read_section", "kb_table_query", "kb_table_upsert" -> MiuixIcons.Symbol.Book
    "type_text", "input_text", "input" -> MiuixIcons.Symbol.Keyboard
    "replace_text" -> MiuixIcons.Symbol.Replace
    "clear_text" -> MiuixIcons.Symbol.Clear
    "wait", "wait_text", "wait_for_text", "wait_for_package" -> MiuixIcons.Symbol.Schedule
    "search_apps", "personal_search" -> MiuixIcons.Symbol.Search
    "get_current_context" -> MiuixIcons.Symbol.MyDevice
    "open_app", "launch_app", "app" -> MiuixIcons.Symbol.GridView
    "open_uri" -> MiuixIcons.Symbol.Forward
    "app_functions" -> MiuixIcons.Symbol.OpenWithOtherApp
    "use_tool" -> MiuixIcons.Symbol.OpenWithOtherApp
    "browser_use", "网页浏览", "網頁瀏覽", "Web browsing", "Browse web" -> MiuixIcons.Symbol.GlobalVpn
    "web_search", "web_search_call", "网页搜索", "網頁搜尋", "Web search" -> MiuixIcons.Symbol.Search
    "image_search", "搜图", "搜尋圖片", "Image search" -> MiuixIcons.Symbol.Image
    "download_url" -> MiuixIcons.Symbol.Download
    "browser_read" -> MiuixIcons.Symbol.Book
    "fetch_url" -> MiuixIcons.Symbol.Document
    "browser_interact" -> MiuixIcons.Symbol.HapticIntensity
    "browser_screenshot" -> MiuixIcons.Symbol.ScreenCapture
    "file_search", "file_search_call", "文件搜索", "檔案搜尋", "File search" -> MiuixIcons.Symbol.SearchDevice
    "code_interpreter", "code_interpreter_call", "代码执行", "程式碼執行", "Code execution", "Code interpreter" -> MiuixIcons.Symbol.Computer
    "computer", "computer_call", "计算机操作", "電腦操作", "Computer use" -> MiuixIcons.Symbol.Computer
    "image_generation", "image_generation_call", "generate_image", "图像生成", "影像生成", "圖片生成", "Image generation" -> MiuixIcons.Symbol.Image
    "mcp_call", "MCP 工具", "MCP tool" -> MiuixIcons.Symbol.MoreConnections
    "memory_get", "memory_write", "character_memory_get", "character_memory_write",
    "mind_read", "mind_update" ->
        MiuixIcons.Symbol.Ai
    "mind_write_brief" -> MiuixIcons.Symbol.Document
    "mind_forget" -> MiuixIcons.Symbol.Clear
    "release_gui" -> MiuixIcons.Symbol.MyDevice
    "present_to_user", "present" -> MiuixIcons.Symbol.Forward
    "press_key" -> MiuixIcons.Symbol.Keyboard
    "open_system_panel" -> MiuixIcons.Symbol.HtmlViewer
    "read_image", "show_image" -> MiuixIcons.Symbol.Image
    "skills_search", "skills_read", "skills_read_resource",
    "skills_inspect", "skills_read", "skills_read_resource",
    "skills_list", "skills_read", "skills_read_resource",
    "skills_list_curated", "skills_inspect_github", "skills_install_from_github",
        -> MiuixIcons.Symbol.MoreConnections
    "set_alarm", "set_timer", "list_alarms", "list_active_timers", "alarm" ->
        MiuixIcons.Symbol.Alarm
    "device_status", "set_device_state", "get_device_environment", "device_info", "device_control" ->
        MiuixIcons.Symbol.MyDevice
    "network_info", "wifi_credentials", "read_credentials" -> MiuixIcons.Symbol.Wlan
    "media_control" -> MiuixIcons.Symbol.Play
    "set_volume" -> MiuixIcons.Symbol.VolumeUp
    "top_memory_apps", "top_storage_apps" -> MiuixIcons.Symbol.Layers
    "read_sms_code" -> MiuixIcons.Symbol.Key
    "recent_notifications", "search_notification_history" -> MiuixIcons.Symbol.Notifications
    "get_setting", "set_setting" -> MiuixIcons.Symbol.Settings
    "inspect_app", "app_inspect", "app_state_control" -> MiuixIcons.Symbol.SecurityCheck
    "get_logcat" -> MiuixIcons.Symbol.File
    "get_current_location", "search_saved_places" -> MiuixIcons.Symbol.Location
    "get_health_summary" -> MiuixIcons.Symbol.HealthyPhoneUsage
    "recent_app_activity", "app_usage_summary", "personal_activity" -> MiuixIcons.Symbol.DigitalStatistics
    "search_calendar_events", "calendar" -> MiuixIcons.Symbol.Date
    "search_contacts" -> MiuixIcons.Symbol.Contacts
    "search_call_history" -> MiuixIcons.Symbol.Phone
    "search_messages" -> MiuixIcons.Symbol.Messages
    "search_media", "search_qq_chat_images", "search_wechat_chat_images" ->
        MiuixIcons.Symbol.Image
    "search_audio" -> MiuixIcons.Symbol.Music
    "search_recordings", "search_coloros_recordings", "search_recording_summaries" ->
        MiuixIcons.Symbol.Mic
    "search_files" -> MiuixIcons.Symbol.Folder
    "search_downloads" -> MiuixIcons.Symbol.Download
    "search_clipboard_history" -> MiuixIcons.Symbol.Paste
    "search_notes", "search_coloros_notes" -> MiuixIcons.Symbol.Notes
    "search_system_memories", "search_coloros_memories" -> MiuixIcons.Symbol.Ai
    "search_personal_orders" -> MiuixIcons.Symbol.Store
    "terminal", "terminal_job", "terminal_daemon", "run_command" -> MiuixIcons.Symbol.Computer
    "subagent", "subagent_profile" -> MiuixIcons.Symbol.SharedMembers
    "read_file", "stat_file" -> MiuixIcons.Symbol.File
    "write_file", "edit_file" -> MiuixIcons.Symbol.Edit
    "list_directory", "glob_files", "grep_files" -> MiuixIcons.Symbol.Folder
    else -> when {
        toolId in io.github.mangi.eta.agent.context.PersonalSearchTools.names -> MiuixIcons.Symbol.DigitalStatistics
        toolId in io.github.mangi.eta.agent.model.AgentPhoneToolCatalog.names -> when {
            "calendar" in toolId -> MiuixIcons.Symbol.Date
            "alarm" in toolId -> MiuixIcons.Symbol.Alarm
            "note" in toolId -> MiuixIcons.Symbol.Notes
            else -> MiuixIcons.Symbol.MyDevice
        }
        toolId.startsWith("mcp_") -> MiuixIcons.Symbol.MoreConnections
        else -> MiuixIcons.Symbol.Maintenance
    }
}
