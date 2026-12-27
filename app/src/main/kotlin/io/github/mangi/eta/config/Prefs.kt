package io.github.mangi.eta.config

import android.content.Context
import android.content.SharedPreferences
import io.github.libxposed.service.XposedService
import io.github.mangi.eta.agent.context.PersonalSearchTools
import io.github.mangi.eta.agent.model.AgentFileToolCatalog
import io.github.mangi.eta.agent.model.AgentPhoneToolCatalog
import io.github.mangi.eta.agent.model.AgentTerminalToolCatalog
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.StartupConversationMode
import org.json.JSONArray
import org.json.JSONObject

/**
 * 模块配置中枢。
 *
 * - Hook 进程（system_server / SystemUI / Google / 识屏与系统记忆等）在模块加载时调用
 *   [attachRemote]，缓存框架提供的只读 [SharedPreferences]；之后所有拦截回调用 [isEnabled]
 *   读取当前进程持有的 remote preferences。
 * - Fta Runtime 自己消费的开关保存在 App 私有配置中，不依赖 Xposed Service。
 * - Hook 消费的开关通过 [remotePreferencesForUi] 写入 RemotePreferences；
 *   XposedService 未就绪时不提供本地假 fallback。
 *
 * 基于 libxposed API 102 的 [io.github.libxposed.api.XposedInterface.getRemotePreferences]
 * 与 service 102 的 [XposedService.getRemotePreferences]，两端共用同一 group。
 */
internal object Prefs {

    /** 远程配置组名，UI 写入与 Hook 读取必须一致。 */
    const val GROUP = "eta_prefs"

    private const val LOCAL_AGENT_GROUP = "eta_agent_preferences"

    /** 所有功能开关 key。默认值按功能风险独立定义。 */
    object Keys {
        /**
         * 以下 key 对应的功能（系统助手接管 / 一圈即搜）已整体移除：
         * hook 与设置 UI 都已删除，这里只为兼容旧配置读取与残留状态代码保留，
         * 不再产生任何行为。
         */
        @Deprecated("系统助手接管已移除")
        const val POWER_KEY_ASSISTANT_TARGET = "power_key_assistant_target"
        @Deprecated("系统助手接管已移除")
        const val POWER_KEY_TAKEOVER = "power_key_takeover"
        @Deprecated("系统助手接管已移除")
        const val ASSISTANT_AUTO_CONFIG = "assistant_auto_config"
        @Deprecated("一圈即搜已移除")
        const val GESTURE_BAR_CIRCLE_TO_SEARCH = "gesture_bar_circle_to_search"
        @Deprecated("一圈即搜已移除")
        const val DOUBLE_FINGER_CIRCLE_TO_SEARCH = "double_finger_circle_to_search"
        const val AGENT_TERMINAL_TOOLS = "agent_terminal_tools"
        const val AGENT_BROWSER_TOOLS = "agent_browser_tools"
        const val AGENT_DEVICE_DIRECT_TOOLS = "agent_device_direct_tools"
        const val AGENT_DEVICE_SENSITIVE_READ_TOOLS = "agent_device_sensitive_read_tools"
        const val AGENT_DEVICE_SENSITIVE_ACTION_TOOLS = "agent_device_sensitive_action_tools"
        const val AGENT_THINKING_ENABLED = "agent_thinking_enabled"
        const val AGENT_DEFAULT_REASONING_EFFORT = "agent_default_reasoning_effort"
        const val AGENT_AUTO_COMPACTION_ENABLED = "agent_auto_compaction_enabled"
        const val AGENT_COMPACTION_TRIGGER_RATIO = "agent_compaction_trigger_ratio"
        const val AGENT_SUBAGENT_ENABLED = "agent_subagent_enabled"
        const val AGENT_VIRTUAL_DISPLAY_ENABLED = "agent_virtual_display_enabled"
        const val AGENT_KEEP_SCREEN_ON_ENABLED = "agent_keep_screen_on_enabled"
        const val AGENT_MIND_ENABLED = "agent_mind_enabled"
        const val AGENT_MIND_MULTI_SOURCE_ENABLED = "agent_mind_multi_source_enabled"
        const val AGENT_MIND_PROACTIVE_NOTIFICATIONS_ENABLED = "agent_mind_proactive_notifications_enabled"
        const val AGENT_MIND_EXCLUDED_PACKAGES_JSON = "agent_mind_excluded_packages_json"
        /** 悬浮胶囊的窗口坐标；-1 表示尚未拖动过，使用默认居中。 */
        const val AGENT_CAPSULE_X = "agent_capsule_x"
        const val AGENT_CAPSULE_Y = "agent_capsule_y"
        /** 启动时进入新建对话（true）还是恢复上次会话（false）。旧键，保留兼容读取。 */
        const val AGENT_START_IN_NEW_CHAT = "agent_start_in_new_chat"
        /** 冷启动会话策略持久化值（new_conversation / resume_last）；缺省时回退 AGENT_START_IN_NEW_CHAT。 */
        const val STARTUP_CONVERSATION_MODE = "startup_conversation_mode"
        /** 新建对话默认方式：""=每次询问，direct=直接开始（带不带角色由角色区决定；旧值 character/plain 按 direct 兼容）。 */
        const val AGENT_NEW_CHAT_MODE = "agent_new_chat_mode"
        /** 任务列表 UI 状态（JSON：conversationId -> {expanded,compact,dismissed}）。 */
        const val AGENT_TASK_LIST_UI_STATE = "agent_task_list_ui_state"
        /** 设置页里被折叠的分组 id 集合（StringSet）。 */
        const val AGENT_SETTINGS_COLLAPSED_GROUPS = "agent_settings_collapsed_groups"
        /** 侧栏控制台被隐藏的入口 id 集合（StringSet）。 */
        const val AGENT_CONSOLE_HIDDEN_ITEMS = "agent_console_hidden_items"
        /** 侧栏控制台入口的自定义顺序（逗号分隔 id 串，空 = 默认顺序）。 */
        const val AGENT_CONSOLE_ORDER = "agent_console_order"
        /** Magpie 网关退出策略：none / kill / revive。 */
        const val AGENT_MAGPIE_EXIT_POLICY = "agent_magpie_exit_policy"
        /** Magpie 网关页三组折叠状态（StringSet，元素为组 id：install / access / runtime）。 */
        const val AGENT_MAGPIE_COLLAPSED_GROUPS = "agent_magpie_collapsed_groups"
        /** 侧栏会话分组被折叠的 section key 集合（StringSet）；默认展开。 */
        const val AGENT_SIDEBAR_COLLAPSED_SECTIONS = "agent_sidebar_collapsed_sections"
        /** 纯聊天模式：不向模型声明任何工具，只做文本对话。 */
        const val AGENT_CHAT_ONLY_MODE = "agent_chat_only_mode"
        /**
         * 工作目录绝对路径。空串表示用默认的 App 私有 workspace。
         *
         * 只影响「文件区」浏览和终端 user 身份的默认 cwd；
         * root 身份固定 /data/local/tmp/eta，不随此项变化。
         */
        const val AGENT_WORKSPACE_ROOT = "agent_workspace_root"
        /** 迁移成功后待删除的旧工作目录路径（空 = 没有待删）。持久化，重启/离开页面后仍可删。 */
        const val AGENT_WORKSPACE_OLD_ROOT = "agent_workspace_old_root"
        const val AGENT_RUNTIME_CONFIG_JSON = "agent_runtime_config_json"
        const val AGENT_DISABLED_TOOLS_JSON = "agent_disabled_tools_json"

        /** 应用运行时透视（app_inspect）开关与档位。 */
        const val AGENT_APP_INSPECT_ENABLED = "agent_app_inspect_enabled"
        const val AGENT_APP_INSPECT_TIER = "agent_app_inspect_tier"
        const val AGENT_APP_INSPECT_ADVANCED_RISK_ACCEPTED = "agent_app_inspect_advanced_risk_accepted"
        const val AGENT_APP_INSPECT_ALLOW_SECURE_WINDOW = "agent_app_inspect_allow_secure_window"
        const val AGENT_APP_INSPECT_REDACT_SENSITIVE_FIELDS = "agent_app_inspect_redact_sensitive_fields"
        const val AGENT_APP_INSPECT_BLOCKED_PACKAGES_JSON = "agent_app_inspect_blocked_packages_json"
        const val AGENT_APP_INSPECT_ALLOWED_PACKAGES_JSON = "agent_app_inspect_allowed_packages_json"

        /** 全部布尔开关及其默认值。 */
        val BOOLEAN_DEFAULTS: Map<String, Boolean> = mapOf(
            AGENT_TERMINAL_TOOLS to true,
            AGENT_BROWSER_TOOLS to true,
            AGENT_DEVICE_DIRECT_TOOLS to true,
            AGENT_DEVICE_SENSITIVE_READ_TOOLS to true,
            AGENT_DEVICE_SENSITIVE_ACTION_TOOLS to true,
            AGENT_THINKING_ENABLED to true,
            AGENT_AUTO_COMPACTION_ENABLED to true,
            AGENT_SUBAGENT_ENABLED to true,
            AGENT_VIRTUAL_DISPLAY_ENABLED to true,
            AGENT_KEEP_SCREEN_ON_ENABLED to true,
            AGENT_MIND_ENABLED to true,
            AGENT_MIND_MULTI_SOURCE_ENABLED to true,
            AGENT_MIND_PROACTIVE_NOTIFICATIONS_ENABLED to true,
            AGENT_START_IN_NEW_CHAT to false,
            AGENT_CHAT_ONLY_MODE to false,
            AGENT_APP_INSPECT_ENABLED to false,
            AGENT_APP_INSPECT_ADVANCED_RISK_ACCEPTED to false,
            AGENT_APP_INSPECT_ALLOW_SECURE_WINDOW to false,
            AGENT_APP_INSPECT_REDACT_SENSITIVE_FIELDS to true,
            // 已移除功能的历史默认值：仅残留代码读取，不再影响行为。
            POWER_KEY_TAKEOVER to false,
            ASSISTANT_AUTO_CONFIG to false,
            GESTURE_BAR_CIRCLE_TO_SEARCH to true,
            DOUBLE_FINGER_CIRCLE_TO_SEARCH to false,
        )

        /** 由 Fta Runtime 最终裁决、不要求 Xposed 框架在线的开关。 */
        val LOCAL_AGENT_KEYS: Set<String> = setOf(
            AGENT_TERMINAL_TOOLS,
            AGENT_BROWSER_TOOLS,
            AGENT_DEVICE_DIRECT_TOOLS,
            AGENT_DEVICE_SENSITIVE_READ_TOOLS,
            AGENT_DEVICE_SENSITIVE_ACTION_TOOLS,
            AGENT_THINKING_ENABLED,
            AGENT_AUTO_COMPACTION_ENABLED,
            AGENT_SUBAGENT_ENABLED,
            AGENT_VIRTUAL_DISPLAY_ENABLED,
            AGENT_KEEP_SCREEN_ON_ENABLED,
            AGENT_MIND_ENABLED,
            AGENT_MIND_MULTI_SOURCE_ENABLED,
            AGENT_MIND_PROACTIVE_NOTIFICATIONS_ENABLED,
            AGENT_START_IN_NEW_CHAT,
            AGENT_CHAT_ONLY_MODE,
            AGENT_APP_INSPECT_ENABLED,
            AGENT_APP_INSPECT_ADVANCED_RISK_ACCEPTED,
            AGENT_APP_INSPECT_ALLOW_SECURE_WINDOW,
            AGENT_APP_INSPECT_REDACT_SENSITIVE_FIELDS,
        )
    }

    /** Hook 进程缓存的只读 remote preferences，由 ModuleMain 在 onModuleLoaded 注入。 */
    @Volatile
    private var remote: SharedPreferences? = null

    @Volatile
    private var localAgent: SharedPreferences? = null

    /** App 进程调用：初始化不依赖 Xposed Service 的 Agent 配置。 */
    fun initLocal(context: Context) {
        if (localAgent == null) {
            synchronized(this) {
                if (localAgent == null) {
                    localAgent = context.applicationContext.getSharedPreferences(
                        LOCAL_AGENT_GROUP,
                        Context.MODE_PRIVATE,
                    ).also(::migrateLegacyGroupSwitchesIfNeeded)
                }
            }
        }
    }

    /** Hook 进程调用：缓存框架提供的只读 SharedPreferences。 */
    fun attachRemote(prefs: SharedPreferences?) {
        remote = prefs
    }

    /** Hook 进程监听框架下发的配置变化；listener 必须由调用方在进程生命周期内强引用。 */
    fun registerRemoteListener(listener: SharedPreferences.OnSharedPreferenceChangeListener): Boolean {
        val preferences = remote ?: return false
        preferences.registerOnSharedPreferenceChangeListener(listener)
        return true
    }

    /**
     * 读取布尔开关。remote 不可用（框架未注入或调用失败）时回退各功能自己的默认值；
     * 默认值与设置页展示保持一致。
     */
    fun isEnabled(key: String): Boolean {
        val default = Keys.BOOLEAN_DEFAULTS[key] ?: true
        val preferences = if (key in Keys.LOCAL_AGENT_KEYS) localAgent ?: remote else remote
        return preferences?.getBoolean(key, default) ?: default
    }

    fun getLocalString(
        key: String,
        defaultValue: String,
        preferences: SharedPreferences? = localAgent,
    ): String = preferences?.getString(key, defaultValue) ?: defaultValue

    fun getString(key: String): String {
        return remote?.getString(key, "") ?: ""
    }

    /** 读取冷启动会话策略：优先新键，缺省兼容旧布尔开关（true→NEW_CONVERSATION，false→RESUME_LAST）。 */
    fun startupConversationMode(
        preferences: SharedPreferences? = localAgent ?: remote,
    ): StartupConversationMode {
        StartupConversationMode.fromStoredValue(
            preferences?.getString(Keys.STARTUP_CONVERSATION_MODE, null),
        )?.let { return it }
        val legacyStartInNewChat = runCatching { isEnabled(Keys.AGENT_START_IN_NEW_CHAT) }
            .getOrDefault(false)
        return if (legacyStartInNewChat) {
            StartupConversationMode.NEW_CONVERSATION
        } else {
            StartupConversationMode.RESUME_LAST
        }
    }

    /** 写入冷启动会话策略，并同步旧布尔开关，保证回退版本读取一致。 */
    fun setStartupConversationMode(mode: StartupConversationMode) {
        val preferences = localAgent ?: return
        preferences.edit()
            .putString(Keys.STARTUP_CONVERSATION_MODE, mode.persistedValue)
            .putBoolean(Keys.AGENT_START_IN_NEW_CHAT, mode == StartupConversationMode.NEW_CONVERSATION)
            .apply()
    }

    /** 上下文压缩触发比（百分比 50–98，默认 85）：估算或真实输入 token 达到上下文窗口该比例时压缩。 */
    fun compactionTriggerRatioPercent(): Int =
        runCatching { (localAgent ?: remote)?.getInt(Keys.AGENT_COMPACTION_TRIGGER_RATIO, 85) }.getOrNull() ?: 85

    /** 新建对话默认方式：""=每次询问，direct=直接开始（带不带角色由角色区决定；旧值 character/plain 一律归一到 direct）。 */
    fun newChatMode(preferences: SharedPreferences? = localAgent ?: remote): String {
        val raw = runCatching { preferences?.getString(Keys.AGENT_NEW_CHAT_MODE, "") }.getOrNull().orEmpty()
        return when (raw) {
            "character", "plain" -> "direct"
            else -> raw
        }
    }

    fun setNewChatMode(mode: String) {
        val preferences = localAgent ?: return
        preferences.edit().putString(Keys.AGENT_NEW_CHAT_MODE, mode).apply()
    }

    /** 任务列表 UI 状态：{ "<key>": {"expanded":bool,"compact":bool,"dismissed":bool} }。 */
    data class TaskListUiState(
        val expanded: Boolean = false,
        val compact: Boolean = false,
        val dismissed: Boolean = false,
    )

    fun taskListUiState(key: String): TaskListUiState {
        if (key.isBlank()) return TaskListUiState()
        val raw = runCatching { localAgent?.getString(Keys.AGENT_TASK_LIST_UI_STATE, "") }.getOrNull().orEmpty()
        if (raw.isBlank()) return TaskListUiState()
        return runCatching {
            JSONObject(raw).optJSONObject(key)?.let { o ->
                TaskListUiState(
                    expanded = o.optBoolean("expanded", false),
                    compact = o.optBoolean("compact", false),
                    dismissed = o.optBoolean("dismissed", false),
                )
            } ?: TaskListUiState()
        }.getOrDefault(TaskListUiState())
    }

    fun setTaskListUiState(key: String, expanded: Boolean, compact: Boolean, dismissed: Boolean) {
        if (key.isBlank()) return
        val preferences = localAgent ?: return
        runCatching {
            val raw = preferences.getString(Keys.AGENT_TASK_LIST_UI_STATE, "").orEmpty()
            val root = if (raw.isBlank()) {
                JSONObject()
            } else {
                runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
            }
            // 上限保护：条目过多时只保留当前 key，避免配置文件无限膨胀。
            if (root.length() > 120 && root.optJSONObject(key) == null) {
                root.keys().asSequence().toList().forEach { root.remove(it) }
            }
            val entry = root.optJSONObject(key) ?: JSONObject()
            entry.put("expanded", expanded)
            entry.put("compact", compact)
            entry.put("dismissed", dismissed)
            root.put(key, entry)
            preferences.edit().putString(Keys.AGENT_TASK_LIST_UI_STATE, root.toString()).apply()
        }
    }

    fun defaultReasoningEffort(
        preferences: SharedPreferences? = localAgent ?: remote,
    ): ReasoningEffort {
        val raw = runCatching {
            preferences?.getString(Keys.AGENT_DEFAULT_REASONING_EFFORT, null)
        }.getOrNull()
        val parsed = ReasoningEffort.fromWireValue(raw)
        return if (parsed != null && parsed != ReasoningEffort.OFF) parsed else ReasoningEffort.DEFAULT
    }


    /**
     * 用户自定义的工作目录绝对路径；空串表示用默认的 App 私有 workspace。
     *
     * 只影响「文件区」浏览与终端 user 身份的默认 cwd；root 身份固定
     * /data/local/tmp/eta，不随此项变化（`.busybox` 等运行时依赖在那里）。
     */
    @Deprecated("系统助手接管已移除")
    fun powerAssistantTarget(preferences: SharedPreferences?): PowerAssistantTarget {
        val persistedValue = runCatching {
            preferences?.getString(Keys.POWER_KEY_ASSISTANT_TARGET, null)
        }.getOrNull()
        val legacyDefault = Keys.BOOLEAN_DEFAULTS.getValue(Keys.POWER_KEY_TAKEOVER)
        val legacyTakeover = runCatching {
            preferences?.getBoolean(Keys.POWER_KEY_TAKEOVER, legacyDefault)
        }.getOrNull() ?: legacyDefault
        return PowerAssistantTarget.resolve(persistedValue, legacyTakeover)
    }

    fun workspaceRoot(preferences: SharedPreferences? = localAgent ?: remote): String =
        runCatching {
            preferences?.getString(Keys.AGENT_WORKSPACE_ROOT, null)
        }.getOrNull().orEmpty().trim()


    @Volatile
    private var cachedRemoteService: XposedService? = null

    @Volatile
    private var cachedRemotePrefs: SharedPreferences? = null

    /**
     * 仅从进程内缓存读取已绑定服务的 RemotePreferences，避免 UI 首帧在主线程触发同步 Binder。
     */
    fun cachedRemotePreferencesForUi(service: XposedService?): SharedPreferences? {
        if (service == null) return null
        return cachedRemotePrefs?.takeIf { cachedRemoteService === service }
    }

    /**
     * UI 进程获取可写的 RemotePreferences。
     *
     * [XposedService.getRemotePreferences] 的 commit 会同步等待 binder 提交到 LSPosed
     * 数据库，失败返回 false；service 未就绪时返回 null，让 UI 保持不可写。
     */
    fun remotePreferencesForUi(service: XposedService?): SharedPreferences? {
        if (service == null) {
            cachedRemoteService = null
            cachedRemotePrefs = null
            return null
        }
        cachedRemotePrefs?.takeIf { cachedRemoteService === service }?.let { return it }
        return runCatching { service.getRemotePreferences(GROUP) }
            .getOrNull()
            ?.also { resolved ->
                cachedRemoteService = service
                cachedRemotePrefs = resolved
            }
    }

    /** Fta 设置页与 Runtime 使用的本地 Agent 配置，不依赖 LSPosed。 */
    fun localAgentPreferences(): SharedPreferences? = localAgent

    /**
     * 首次升级优先把已有 RemotePreferences 值迁入本地；之后本地值是事实源，并在框架
     * 可用时回写远端，让仍在目标进程中组装请求的 Hook 入口拿到一致的初始配置。
     */
    fun reconcileAgentPreferences(service: XposedService?) {
        val local = localAgent ?: return
        val remotePreferences = remotePreferencesForUi(service) ?: return
        val localEditor = local.edit()
        val remoteEditor = remotePreferences.edit()
        var updateLocal = false
        var updateRemote = false

        Keys.LOCAL_AGENT_KEYS.forEach { key ->
            val default = Keys.BOOLEAN_DEFAULTS.getValue(key)
            when {
                local.contains(key) -> {
                    remoteEditor.putBoolean(key, local.getBoolean(key, default))
                    updateRemote = true
                }
                remotePreferences.contains(key) -> {
                    localEditor.putBoolean(key, remotePreferences.getBoolean(key, default))
                    updateLocal = true
                }
            }
        }
        when {
            local.contains(Keys.AGENT_DISABLED_TOOLS_JSON) -> {
                remoteEditor.putString(
                    Keys.AGENT_DISABLED_TOOLS_JSON,
                    local.getString(Keys.AGENT_DISABLED_TOOLS_JSON, "[]"),
                )
                updateRemote = true
            }
            remotePreferences.contains(Keys.AGENT_DISABLED_TOOLS_JSON) -> {
                localEditor.putString(
                    Keys.AGENT_DISABLED_TOOLS_JSON,
                    remotePreferences.getString(Keys.AGENT_DISABLED_TOOLS_JSON, "[]"),
                )
                updateLocal = true
            }
        }
        when {
            local.contains(Keys.AGENT_MIND_EXCLUDED_PACKAGES_JSON) -> {
                remoteEditor.putString(
                    Keys.AGENT_MIND_EXCLUDED_PACKAGES_JSON,
                    local.getString(Keys.AGENT_MIND_EXCLUDED_PACKAGES_JSON, "[]"),
                )
                updateRemote = true
            }
            remotePreferences.contains(Keys.AGENT_MIND_EXCLUDED_PACKAGES_JSON) -> {
                localEditor.putString(
                    Keys.AGENT_MIND_EXCLUDED_PACKAGES_JSON,
                    remotePreferences.getString(Keys.AGENT_MIND_EXCLUDED_PACKAGES_JSON, "[]"),
                )
                updateLocal = true
            }
        }
        if (updateLocal) localEditor.commit()
        if (updateRemote) runCatching { remoteEditor.commit() }
    }

    fun isMindEnabled(): Boolean = isEnabled(Keys.AGENT_MIND_ENABLED)

    fun isMindMultiSourceEnabled(): Boolean = isEnabled(Keys.AGENT_MIND_MULTI_SOURCE_ENABLED)

    fun isMindProactiveNotificationsEnabled(): Boolean =
        isEnabled(Keys.AGENT_MIND_PROACTIVE_NOTIFICATIONS_ENABLED)

    fun mindExcludedPackages(
        preferences: SharedPreferences? = localAgent ?: remote,
    ): Set<String> {
        val prefs = preferences ?: return DEFAULT_MIND_EXCLUDED_PACKAGES
        if (!prefs.contains(Keys.AGENT_MIND_EXCLUDED_PACKAGES_JSON)) {
            return DEFAULT_MIND_EXCLUDED_PACKAGES
        }
        val raw = runCatching {
            prefs.getString(Keys.AGENT_MIND_EXCLUDED_PACKAGES_JSON, null)
        }.getOrNull() ?: return DEFAULT_MIND_EXCLUDED_PACKAGES
        return runCatching {
            val array = JSONArray(raw)
            buildSet(array.length()) {
                for (index in 0 until array.length()) {
                    val pkg = array.optString(index).trim()
                    if (pkg.isNotEmpty()) add(pkg)
                }
            }
        }.getOrDefault(DEFAULT_MIND_EXCLUDED_PACKAGES)
    }

    fun syncMindPreferences(
        enabled: Boolean,
        multiSourceEnabled: Boolean,
        proactiveNotificationsEnabled: Boolean,
        excludedPackages: Set<String>,
    ) {
        val local = localAgent ?: return
        local.edit()
            .putBoolean(Keys.AGENT_MIND_ENABLED, enabled)
            .putBoolean(Keys.AGENT_MIND_MULTI_SOURCE_ENABLED, multiSourceEnabled)
            .putBoolean(Keys.AGENT_MIND_PROACTIVE_NOTIFICATIONS_ENABLED, proactiveNotificationsEnabled)
            .putString(
                Keys.AGENT_MIND_EXCLUDED_PACKAGES_JSON,
                JSONArray(excludedPackages.sorted()).toString(),
            )
            .apply()
    }

    /** 将运行时工具名映射为工具列表中的主开关标识，确保同一能力的不同动作变体受同一开关约束。 */
    fun canonicalToolSwitchId(toolName: String): String = when (toolName) {
        // 减工具聚合入口：旧工具名归到新入口的主开关，历史禁用项继续生效
        "observe_screen", "wait_for_text", "wait_for_package", "wait" -> "screen"
        "tap", "tap_area", "long_press", "swipe", "scroll" -> "pointer"
        "tap_element", "long_press_element", "scroll_element" -> "element"
        "type_text", "input_text", "replace_text", "clear_text", "paste_text", "press_key" -> "input"
        "get_clipboard", "set_clipboard" -> "clipboard"
        "launch_app", "search_apps", "open_uri", "open_system_panel" -> "app"
        "present_to_user", "release_gui" -> "present"
        "get_device_state", "get_display_state", "get_sound_state", "get_flashlight", "get_hotspot",
        "get_setting", "inspect_app", "device_status", "network_info",
        "top_memory_apps", "top_storage_apps" -> "device_info"
        "set_brightness", "set_screen_timeout", "set_sound_mode", "set_do_not_disturb",
        "set_volume", "media_control", "set_flashlight", "set_hotspot", "set_device_state",
        "set_setting", "app_state_control" -> "device_control"
        "list_calendars", "read_calendar_event", "create_calendar_event", "create_calendar_events",
        "update_calendar_event", "delete_calendar_event", "search_calendar_events" -> "calendar"
        "list_alarms", "list_active_timers", "set_alarm", "set_timer",
        "update_alarm_time", "set_alarm_enabled", "delete_alarm" -> "alarm"
        "search_notes", "read_note", "create_note", "delete_note" -> "note"
        // 个人检索组合并入口
        "search_bills", "search_todos", "search_calendar_todos", "search_memory_collections",
        "search_daily_events", "search_flights", "search_hotels", "search_trains",
        "search_system_memories", "search_media", "search_files",
        "search_clipboard_history", "search_audio", "search_recordings", "search_contacts",
        "search_call_history", "search_messages", "search_downloads",
        "search_coloros_recordings", "search_recording_summaries", "search_saved_places",
        "search_personal_orders", "search_qq_chat_images", "search_wechat_chat_images",
        "search_notification_history", "recent_notifications" -> "personal_search"
        "recent_app_activity", "app_usage_summary", "get_health_summary" -> "personal_activity"
        "wifi_credentials", "read_sms_code", "get_logcat" -> "read_credentials"
        "browser_read", "browser_interact", "browser_screenshot" -> "browser_use"
        "search_coloros_notes" -> "search_notes"
        "search_coloros_memories" -> "search_system_memories"
        else -> PersonalSearchTools.canonical(toolName)
    }

    fun disabledTools(preferences: SharedPreferences? = localAgent ?: remote): Set<String> {
        val raw = runCatching {
            preferences?.getString(Keys.AGENT_DISABLED_TOOLS_JSON, null)
        }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            buildSet(array.length()) {
                for (index in 0 until array.length()) {
                    val item = array.optString(index).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }.getOrDefault(emptySet())
    }

    fun isToolEnabledInSet(toolName: String, disabled: Set<String>): Boolean {
        if (disabled.isEmpty()) return true
        val canonical = canonicalToolSwitchId(toolName)
        return toolName !in disabled && canonical !in disabled
    }

    fun isToolEnabled(
        toolName: String,
        preferences: SharedPreferences? = localAgent ?: remote,
    ): Boolean = isToolEnabledInSet(toolName, disabledTools(preferences))

    fun setToolEnabled(
        toolName: String,
        enabled: Boolean,
        service: XposedService? = null,
    ): Boolean = setToolsEnabled(listOf(toolName), enabled, service)

    fun setToolsEnabled(
        toolNames: Collection<String>,
        enabled: Boolean,
        service: XposedService? = null,
    ): Boolean {
        val local = localAgent ?: return false
        val updated = disabledTools(local).toMutableSet()
        toolNames.forEach { rawName ->
            val canonical = canonicalToolSwitchId(rawName)
            if (enabled) {
                updated -= rawName
                updated -= canonical
            } else {
                updated += canonical
            }
        }
        val encoded = JSONArray(updated.sorted()).toString()
        val editor = local.edit().putString(Keys.AGENT_DISABLED_TOOLS_JSON, encoded)
        LEGACY_TOOL_GROUP_KEYS.forEach { key ->
            if (local.contains(key) && !local.getBoolean(key, true)) {
                editor.putBoolean(key, true)
            }
        }
        val committed = runCatching { editor.commit() }.getOrDefault(false)
        if (committed && service != null) {
            reconcileAgentPreferences(service)
        }
        return committed
    }

    private fun migrateLegacyGroupSwitchesIfNeeded(local: SharedPreferences) {
        if (local.contains(Keys.AGENT_DISABLED_TOOLS_JSON)) return
        val disabledLegacyGroups = LEGACY_TOOL_GROUP_KEYS.filter { key ->
            local.contains(key) && !local.getBoolean(key, true)
        }
        if (disabledLegacyGroups.isEmpty()) return
        val migratedDisabled = linkedSetOf<String>()
        if (Keys.AGENT_BROWSER_TOOLS in disabledLegacyGroups) {
            migratedDisabled += listOf("web_search", "fetch_url", "browser_use")
        }
        if (Keys.AGENT_TERMINAL_TOOLS in disabledLegacyGroups) {
            migratedDisabled += AgentTerminalToolCatalog.names
            migratedDisabled += AgentFileToolCatalog.names
            migratedDisabled += "read_image"
        }
        if (Keys.AGENT_DEVICE_DIRECT_TOOLS in disabledLegacyGroups) {
            migratedDisabled += AgentPhoneToolCatalog.direct
            migratedDisabled += listOf(
                "set_alarm", "set_timer", "device_status", "inspect_app",
                "network_info", "top_memory_apps", "top_storage_apps",
                "media_control", "set_volume",
            )
        }
        if (Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS in disabledLegacyGroups) {
            migratedDisabled += PersonalSearchTools.names
            migratedDisabled += AgentPhoneToolCatalog.reads
            migratedDisabled += listOf(
                "read_personal_item", "summarize_bills", "get_setting", "wifi_credentials",
                "recent_notifications", "search_notification_history", "recent_app_activity",
                "app_usage_summary", "get_current_location", "get_device_environment",
                "list_alarms", "list_active_timers", "search_clipboard_history",
                "get_health_summary", "read_sms_code", "get_logcat", "search_media",
                "search_audio", "search_recordings", "search_files", "search_calendar_events",
                "search_contacts", "search_call_history", "search_messages", "search_downloads",
                "search_notes", "search_coloros_recordings", "search_recording_summaries",
                "search_system_memories", "search_saved_places", "search_personal_orders",
                "search_qq_chat_images", "search_wechat_chat_images",
            )
        }
        if (Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS in disabledLegacyGroups) {
            migratedDisabled += AgentPhoneToolCatalog.writes
            migratedDisabled += listOf("set_setting", "set_device_state", "app_state_control")
        }
        val editor = local.edit()
            .putString(Keys.AGENT_DISABLED_TOOLS_JSON, JSONArray(migratedDisabled.sorted()).toString())
        disabledLegacyGroups.forEach { key -> editor.putBoolean(key, true) }
        runCatching { editor.commit() }
    }

    private val LEGACY_TOOL_GROUP_KEYS = listOf(
        Keys.AGENT_TERMINAL_TOOLS,
        Keys.AGENT_BROWSER_TOOLS,
        Keys.AGENT_DEVICE_DIRECT_TOOLS,
        Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS,
        Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS,
    )

    val DEFAULT_MIND_EXCLUDED_PACKAGES: Set<String> =
        io.github.mangi.eta.data.mind.MindSettings.DEFAULT_EXCLUDED_PACKAGES
}
