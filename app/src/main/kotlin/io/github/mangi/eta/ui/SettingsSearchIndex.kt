package io.github.mangi.eta.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.navigation.AppRoute

/**
 * 设置页的可搜索入口。
 *
 * 索引所有主屏可跳转条目、5 组二级页入口以及二级页内部子项：
 * 子项点一下进入其父二级页（或直达页面），开关类子项也指向父页，方便搜到后定位到所在页。
 *
 * [keywords] 放用户可能想到但标题里没有的说法（英文名、别名、旧叫法），
 * 中文标题本身会参与匹配，不需要重复列一遍。
 */
@Immutable
internal data class SettingsSearchEntry(
    @StringRes val titleRes: Int,
    @StringRes val groupRes: Int,
    val route: SettingsSearchRoute,
    val keywords: List<String> = emptyList(),
)

/** 搜索结果的跳转目标；用封闭类型避免把 AppRoute 全量搬进来。 */
@Immutable
internal sealed interface SettingsSearchRoute {
    data class Navigate(val route: AppRoute) : SettingsSearchRoute
    data object CheckForUpdate : SettingsSearchRoute
    data object StarOnGitHub : SettingsSearchRoute
}

/**
 * 设置页搜索索引。
 *
 * 新增设置入口时在这里补一条，否则搜不到（这是纯数据表，不会因为漏加而崩溃）。
 */
internal object SettingsSearchIndex {

    val entries: List<SettingsSearchEntry> = listOf(
        // —— 模型与对话 ——
        SettingsSearchEntry(R.string.ui_model_provider_e8c7f5, R.string.settings_group_model_chat,
            SettingsSearchRoute.Navigate(AppRoute.ModelProviders),
            listOf("provider", "api", "模型", "服务商", "key")),
        SettingsSearchEntry(R.string.settings_sub_ai_assist, R.string.settings_group_model_chat,
            SettingsSearchRoute.Navigate(AppRoute.AiAssistSettings),
            listOf("ai", "assist", "辅助", "思考", "深度", "thinking", "effort")),
        SettingsSearchEntry(R.string.ui_deep_thinking_enabled_by_default_c032d6, R.string.settings_group_model_chat,
            SettingsSearchRoute.Navigate(AppRoute.AiAssistSettings),
            listOf("thinking", "思考", "默认启用思考")),
        SettingsSearchEntry(R.string.settings_default_reasoning_effort, R.string.settings_group_model_chat,
            SettingsSearchRoute.Navigate(AppRoute.AiAssistSettings),
            listOf("effort", "推理", "深度", "思考深度")),
        SettingsSearchEntry(R.string.conversation_title_settings_title, R.string.settings_group_model_chat,
            SettingsSearchRoute.Navigate(AppRoute.ConversationTitleSettings),
            listOf("title", "标题", "自动命名", "自动生成对话标题")),
        SettingsSearchEntry(R.string.input_prediction_title, R.string.settings_group_model_chat,
            SettingsSearchRoute.Navigate(AppRoute.InputPredictionSettings),
            listOf("prediction", "输入预测", "输入法")),
        SettingsSearchEntry(R.string.settings_row_prompt_boundary, R.string.settings_group_model_chat,
            SettingsSearchRoute.Navigate(AppRoute.PromptStudio),
            listOf("prompt", "提示词", "工具边界", "边界")),

        // —— 能力与工具 ——
        SettingsSearchEntry(R.string.settings_sub_tool_exec, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.ToolExecSettings),
            listOf("tool", "工具", "执行")),
        SettingsSearchEntry(R.string.tool_exec_entry_runtime, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.ToolExecRuntime),
            listOf("runtime", "policy", "运行策略", "工具档位", "循环守卫", "guard", "profile")),
        SettingsSearchEntry(R.string.settings_sub_skills_subagents, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.SkillsSubagents),
            listOf("skills", "subagent", "子代理", "子智能体")),
        SettingsSearchEntry(R.string.settings_sub_knowledge_memory, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.KnowledgeMemory),
            listOf("knowledge", "memory", "知识库", "记忆", "mind")),
        SettingsSearchEntry(R.string.tool_exec_entry_magpie, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.Magpie),
            listOf("magpie", "gateway", "网关")),
        SettingsSearchEntry(R.string.settings_row_proactive_assistant, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.ProactiveAssistant),
            listOf("proactive", "主动", "助手")),
        SettingsSearchEntry(R.string.route_scheduled_tasks, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.ScheduledTasks),
            listOf("schedule", "定时", "任务", "cron")),
        SettingsSearchEntry(R.string.conversation_dock_characters, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.Characters),
            listOf("character", "角色", "角色卡")),

        // 工具与执行二级页内部子项
        SettingsSearchEntry(R.string.settings_tools_list, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.Tools),
            listOf("tool", "工具", "列表")),
        SettingsSearchEntry(R.string.web_tools_settings_title, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.WebToolsSettings),
            listOf("web", "网页", "搜索")),
        SettingsSearchEntry(R.string.connector_center_title, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.ConnectorCenter),
            listOf("connector", "连接器", "中心")),
        SettingsSearchEntry(R.string.route_mcp_servers, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.McpServers),
            listOf("mcp", "服务器", "工具协议")),
        SettingsSearchEntry(R.string.image_gen_settings_title, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.ImageGenSettings),
            listOf("image", "画图", "生图", "绘图")),
        SettingsSearchEntry(R.string.ui_linux_tool_environment_314d22, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.LinuxEnvironment),
            listOf("linux", "终端", "环境", "debian")),
        SettingsSearchEntry(R.string.settings_virtual_display_title, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.ToolExecSettings),
            listOf("virtual display", "虚拟显示", "显示")),
        SettingsSearchEntry(R.string.capability_enhancements, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.SystemEnhance),
            listOf("enhance", "增强", "root", "系统")),
        // Skills / Subagents 保持直达；知识库 / Mind Studio 保持直达
        SettingsSearchEntry(R.string.route_skills, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.Skills),
            listOf("skill", "技能", "技能市场")),
        SettingsSearchEntry(R.string.ui_misc_route_subagents, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.Subagents),
            listOf("subagent", "子代理", "子智能体")),
        SettingsSearchEntry(R.string.settings_row_knowledge, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.Knowledge),
            listOf("knowledge", "知识库", "文档")),
        SettingsSearchEntry(R.string.mind_studio_title, R.string.settings_group_capabilities_tools,
            SettingsSearchRoute.Navigate(AppRoute.Memory),
            listOf("memory", "记忆", "memory.md", "mind")),

        // —— 界面与交互 ——
        SettingsSearchEntry(R.string.settings_sub_appearance_icons, R.string.settings_group_interface_interaction,
            SettingsSearchRoute.Navigate(AppRoute.AppearanceIcons),
            listOf("appearance", "icon", "外观", "图标", "主题")),
        SettingsSearchEntry(R.string.appearance_title, R.string.settings_group_interface_interaction,
            SettingsSearchRoute.Navigate(AppRoute.AppearanceIcons),
            listOf("appearance", "外观", "主题", "深色", "颜色")),
        SettingsSearchEntry(R.string.app_icon_settings_title, R.string.settings_group_interface_interaction,
            SettingsSearchRoute.Navigate(AppRoute.AppearanceIcons),
            listOf("icon", "图标", "快捷方式", "桌面", "shortcut", "launcher")),
        SettingsSearchEntry(R.string.settings_language, R.string.settings_group_interface_interaction,
            SettingsSearchRoute.Navigate(AppRoute.AppearanceIcons),
            listOf("language", "语言", "locale", "语言设置")),
        SettingsSearchEntry(R.string.speech_settings_title, R.string.settings_group_interface_interaction,
            SettingsSearchRoute.Navigate(AppRoute.SpeechSettings),
            listOf("speech", "语音", "朗读", "tts", "识别")),
        SettingsSearchEntry(R.string.settings_sub_interaction_prefs, R.string.settings_group_interface_interaction,
            SettingsSearchRoute.Navigate(AppRoute.InteractionPrefs),
            listOf("interaction", "交互", "偏好")),
        SettingsSearchEntry(R.string.settings_keep_screen_on, R.string.settings_group_interface_interaction,
            SettingsSearchRoute.Navigate(AppRoute.InteractionPrefs),
            listOf("keep screen on", "常亮", "屏幕")),
        SettingsSearchEntry(R.string.settings_startup_conversation, R.string.settings_group_interface_interaction,
            SettingsSearchRoute.Navigate(AppRoute.InteractionPrefs),
            listOf("startup", "启动对话", "新对话")),

        // —— 权限与诊断 ——
        SettingsSearchEntry(R.string.settings_sub_permissions_alive, R.string.settings_group_permissions_diagnostics,
            SettingsSearchRoute.Navigate(AppRoute.PermissionsAlive),
            listOf("permission", "权限", "保活", "overlay", "accessibility")),
        SettingsSearchEntry(R.string.ui_floating_window_permissions_076b77, R.string.settings_group_permissions_diagnostics,
            SettingsSearchRoute.Navigate(AppRoute.PermissionsAlive),
            listOf("overlay", "悬浮窗", "浮窗")),
        SettingsSearchEntry(R.string.ui_accessibility_enhancement_tools_8fd257, R.string.settings_group_permissions_diagnostics,
            SettingsSearchRoute.Navigate(AppRoute.PermissionsAlive),
            listOf("accessibility", "无障碍", "增强工具")),
        SettingsSearchEntry(R.string.ui_enforce_accessibility_55e838, R.string.settings_group_permissions_diagnostics,
            SettingsSearchRoute.Navigate(AppRoute.PermissionsAlive),
            listOf("accessibility protection", "无障碍保护", "强制")),
        SettingsSearchEntry(R.string.settings_sub_self_check_center, R.string.settings_group_permissions_diagnostics,
            SettingsSearchRoute.Navigate(AppRoute.SelfCheckCenter),
            listOf("selfcheck", "patrol", "自检", "巡检", "诊断")),
        SettingsSearchEntry(R.string.settings_row_self_check, R.string.settings_group_permissions_diagnostics,
            SettingsSearchRoute.Navigate(AppRoute.SelfCheckCenter),
            listOf("selfcheck", "自检", "检查")),
        SettingsSearchEntry(R.string.settings_row_diag_patrol, R.string.settings_group_permissions_diagnostics,
            SettingsSearchRoute.Navigate(AppRoute.SelfCheckCenter),
            listOf("patrol", "排查", "巡检", "诊断")),

        // —— 账号与关于 ——
        SettingsSearchEntry(R.string.settings_github_account, R.string.settings_group_account_about,
            SettingsSearchRoute.Navigate(AppRoute.GitHubAccount),
            listOf("github", "账号", "登录", "token")),
        SettingsSearchEntry(R.string.data_backup_title, R.string.settings_group_account_about,
            SettingsSearchRoute.Navigate(AppRoute.DataBackup),
            listOf("backup", "备份", "恢复", "导出", "导入")),
        SettingsSearchEntry(R.string.settings_sub_usage_storage, R.string.settings_group_account_about,
            SettingsSearchRoute.Navigate(AppRoute.UsageStorage),
            listOf("usage", "storage", "用量", "空间")),
        SettingsSearchEntry(R.string.token_usage_title, R.string.settings_group_account_about,
            SettingsSearchRoute.Navigate(AppRoute.UsageStorage),
            listOf("token", "用量", "统计")),
        SettingsSearchEntry(R.string.settings_row_storage_usage, R.string.settings_group_account_about,
            SettingsSearchRoute.Navigate(AppRoute.UsageStorage),
            listOf("storage", "空间", "磁盘", "占用")),
        SettingsSearchEntry(R.string.settings_sub_about_update, R.string.settings_group_account_about,
            SettingsSearchRoute.Navigate(AppRoute.AboutUpdate),
            listOf("about", "update", "关于", "更新", "版本")),
        SettingsSearchEntry(R.string.ui_about_version_title, R.string.settings_group_account_about,
            SettingsSearchRoute.Navigate(AppRoute.AboutUpdate),
            listOf("version", "版本", "版本信息")),
        SettingsSearchEntry(R.string.settings_auto_update_title, R.string.settings_group_account_about,
            SettingsSearchRoute.Navigate(AppRoute.AboutUpdate),
            listOf("auto update", "自动更新", "自动检测更新")),
        SettingsSearchEntry(R.string.ui_about_update_title, R.string.settings_group_account_about,
            SettingsSearchRoute.CheckForUpdate,
            listOf("update", "更新", "升级", "检查更新")),
        SettingsSearchEntry(R.string.ui_about_github_star_title, R.string.settings_group_account_about,
            SettingsSearchRoute.StarOnGitHub,
            listOf("star", "github", "收藏")),
    )

    /**
     * 按关键词过滤。
     *
     * 标题、分组名、[SettingsSearchEntry.keywords] 任一命中即保留；空查询返回全部。
     * 大小写不敏感，中文按字面子串匹配。
     */
    fun search(query: String, resolve: (Int) -> String): List<SettingsSearchEntry> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return entries
        val needle = trimmed.lowercase()
        return entries.filter { entry ->
            val haystacks = buildList {
                add(resolve(entry.titleRes))
                add(resolve(entry.groupRes))
                addAll(entry.keywords)
            }
            haystacks.any { it.lowercase().contains(needle) }
        }
    }
}
