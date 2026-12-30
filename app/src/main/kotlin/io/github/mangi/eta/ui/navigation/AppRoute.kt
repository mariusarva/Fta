package io.github.mangi.eta.ui.navigation

import kotlinx.serialization.Serializable
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import top.yukonga.miuix.kmp.nav.core.NavKey

@Serializable
sealed interface AppRoute : NavKey {
    @Serializable
    data object Home : AppRoute

    @Serializable
    data class Browser(val sessionKey: String = BrowserSessionRegistry.MANUAL_SESSION_KEY) : AppRoute

    @Serializable
    data object Terminal : AppRoute

    @Serializable
    data object Tools : AppRoute

    @Serializable
    data object AppInspectSettings : AppRoute

    @Serializable
    data object WebToolsSettings : AppRoute

    @Serializable
    data object ConnectorCenter : AppRoute

    @Serializable
    data object ImageGenSettings : AppRoute

    @Serializable
    data object ImageGenGallery : AppRoute

    @Serializable
    /** 功能自检：逐项检查权限、Root、存储、数据库等运行时状态。 */
    data object SelfCheck : AppRoute

    /** Magpie AI 网关（KernelSU / Magisk 模块）控制面：状态、启停、日志、面板入口。 */
    @Serializable
    data object Magpie : AppRoute

    /** Magpie 运行日志单独一页，避免把长文本塞进设置列表。 */
    @Serializable
    data object MagpieLog : AppRoute

    /** 极致自动排查：定时巡检，异常才提醒。 */
    @Serializable
    data object DiagnosticsPatrol : AppRoute

    @Serializable
    data object Skills : AppRoute

    /** 技能市场：内置目录 + 从公开仓库安装技能。 */
    @Serializable
    data object SkillMarket : AppRoute

    @Serializable
    data object ScheduledTasks : AppRoute

    @Serializable
    data class ScheduledTaskDetail(val taskId: String) : AppRoute

    @Serializable
    data class ScheduledTaskEditor(
        val taskId: String? = null,
        val presetId: String? = null,
    ) : AppRoute

    @Serializable
    data object Subagents : AppRoute

    // 提示词 Studio：预设 / 自定义 / 版本历史 / 工具白名单 / 快照与完整性。
    @Serializable
    data object PromptPresets : AppRoute

    @Serializable
    data object PromptStudio : AppRoute

    @Serializable
    data object PromptEditor : AppRoute

    @Serializable
    data object PromptVersions : AppRoute

    @Serializable
    data object PromptTools : AppRoute

    @Serializable
    data object PromptSnapshots : AppRoute

    @Serializable
    data class PromptSnapshotDetail(val fileName: String) : AppRoute

    @Serializable
    data class PromptPresetEditor(val name: String? = null) : AppRoute

    @Serializable
    data object PromptIntegrity : AppRoute

    @Serializable
    data object PromptInjection : AppRoute

    @Serializable
    data object Knowledge : AppRoute

    @Serializable
    data object ProactiveAssistant : AppRoute

    @Serializable
    data object PromptEffective : AppRoute

    @Serializable
    data class PromptEffectiveItem(val segment: Int) : AppRoute

    @Serializable
    data object PromptToolGroups : AppRoute

    /** GitHub 账号：设备码授权 + 终端 git 同步 + 官方远程 MCP 自动注册。 */
    @Serializable
    data object GitHubAccount : AppRoute

    @Serializable
    data object ConversationTitleSettings : AppRoute

    @Serializable
    data object InputPredictionSettings : AppRoute

    @Serializable
    data object AssistantOverlaySettings : AppRoute

    @Serializable
    data object Characters : AppRoute

    @Serializable
    data class CharacterDetail(val characterId: String) : AppRoute

    @Serializable
    data class CharacterEditor(val characterId: String? = null) : AppRoute

    @Serializable
    data object CharacterPersona : AppRoute

    @Serializable
    data class CharacterMemory(val characterId: String) : AppRoute

    @Serializable
    data object Permissions : AppRoute

    @Serializable
    data object SystemEnhance : AppRoute

    @Serializable
    data object Settings : AppRoute

    /** 设置二级页：AI 辅助（思考开关、思考深度、标题与输入预测入口）。 */
    @Serializable
    data object AiAssistSettings : AppRoute

    /** 设置二级页：工具与执行。 */
    @Serializable
    data object ToolExecSettings : AppRoute

    /** 设置三级页：运行策略（工具档位 + 循环守卫）。 */
    @Serializable
    data object ToolExecRuntime : AppRoute

    /** 设置二级页：Skills 与子代理。 */
    @Serializable
    data object SkillsSubagents : AppRoute

    /** 设置二级页：知识库与记忆。 */
    @Serializable
    data object KnowledgeMemory : AppRoute

    /** 设置二级页：外观与图标。 */
    @Serializable
    data object AppearanceIcons : AppRoute

    /** 设置二级页：交互偏好。 */
    @Serializable
    data object InteractionPrefs : AppRoute

    /** 设置二级页：权限与保活。 */
    @Serializable
    data object PermissionsAlive : AppRoute

    /** 设置二级页：自检与巡检。 */
    @Serializable
    data object SelfCheckCenter : AppRoute

    /** 设置二级页：用量与空间。 */
    @Serializable
    data object UsageStorage : AppRoute

    /** 设置二级页：关于与更新。 */
    @Serializable
    data object AboutUpdate : AppRoute

    @Serializable
    data object TokenUsage : AppRoute

    @Serializable
    data object TokenPerformanceMonitor : AppRoute

    @Serializable
    data object AppearanceSettings : AppRoute

    @Serializable
    data object AppIconSettings : AppRoute

    @Serializable
    data object SpeechSettings : AppRoute

    @Serializable
    data object SpeechRecognition : AppRoute

    @Serializable
    data object SpeechSynthesis : AppRoute

    @Serializable
    data object SpeechOss : AppRoute

    @Serializable
    data object DataBackup : AppRoute

    /** 空间管理：只读总览 Fta 各模块占用与设备可用空间。 */
    @Serializable
    data object StorageUsage : AppRoute

    @Serializable
    data object Memory : AppRoute

    @Serializable
    data object LinuxEnvironment : AppRoute

    @Serializable
    data object SharedFolders : AppRoute

    @Serializable
    data object Workspace : AppRoute

    @Serializable
    data class LinuxFiles(val distribution: String) : AppRoute

    @Serializable
    data object ModelProviders : AppRoute

    @Serializable
    data object CommunityCatalog : AppRoute

    @Serializable
    data class CommunityCatalogProvider(val catalogId: String) : AppRoute

    @Serializable
    data object McpServers : AppRoute

    @Serializable
    data class McpServerDetail(val serverId: String) : AppRoute

    @Serializable
    data object McpServerHost : AppRoute

    @Serializable
    data object McpServerCalls : AppRoute

    @Serializable
    data class ModelProviderDetail(val providerId: String) : AppRoute

    @Serializable
    data class ModelProviderNew(val providerType: NewProviderType) : AppRoute
}

@Serializable
enum class NewProviderType { OpenAiCompatible, Anthropic, Gemini }
