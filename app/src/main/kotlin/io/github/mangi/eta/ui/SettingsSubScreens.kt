package io.github.mangi.eta.ui

import io.github.mangi.eta.agent.virtualdisplay.VirtualDisplayTuning

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AccessibilityProtectionClient
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.mind.MindMarkdownStructuredCodec
import io.github.mangi.eta.data.mind.MindSettings
import io.github.mangi.eta.data.mind.MindVaultRepository
import io.github.mangi.eta.data.mind.MindVolume
import io.github.mangi.eta.data.model.ImageGenSettings
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.StartupConversationMode
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.repository.ImageGenSettingsRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.update.AppLatestRelease
import io.github.mangi.eta.data.update.AppUpdateChecker
import io.github.mangi.eta.data.update.AppUpdateDownloader
import io.github.mangi.eta.data.update.UpdateCheckRateLimitedException
import io.github.mangi.eta.ui.app.EnhancementSettingsHistory
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.rememberAutoUpdateEnabled
import io.github.mangi.eta.ui.components.rememberSymbolVector
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.screens.imagegen.shortName
import io.github.mangi.eta.ui.screens.tools.AppInspectEntryPreference
import io.github.mangi.eta.ui.screens.tools.ApprovalModeQuickCard
import io.github.mangi.eta.ui.screens.tools.GuardSettingsQuickCard
import io.github.mangi.eta.ui.screens.tools.LocalToolProfileQuickCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.AutoBrightness
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.HtmlViewer
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.Mic
import top.yukonga.miuix.kmp.icon.symbol.MindMap
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.Schedule
import top.yukonga.miuix.kmp.icon.symbol.SecurityCheck
import top.yukonga.miuix.kmp.icon.symbol.SharedMembers
import top.yukonga.miuix.kmp.icon.symbol.Store
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.AndroidAccessibilitySuite
import top.yukonga.miuix.kmp.icon.symbol.Tune

/**
 * 设置二级页：AI 辅助。
 *
 * 从原设置主屏抽出的默认思考开关、思考深度选择与标题/输入预测入口。
 */
@Composable
internal fun AiAssistSettingsPage(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val enhancementHistory = remember(context.applicationContext) { EnhancementSettingsHistory(context) }
    val agentPrefs = remember { Prefs.localAgentPreferences() }

    val initialProviders = remember { ProviderRepository.cachedProviders() }
    val initialProviderId = remember { RuntimeConfigRepository.cachedSelectedProviderId() }
    val initialModelId = remember { RuntimeConfigRepository.cachedSelectedModelId() }
    val providers by ProviderRepository.providersFlow().collectAsState(initial = initialProviders)
    val selectedProviderId by RuntimeConfigRepository.selectedProviderIdFlow()
        .collectAsState(initial = initialProviderId)
    val selectedModelId by RuntimeConfigRepository.selectedModelIdFlow()
        .collectAsState(initial = initialModelId)
    val pickerState = remember(providers, selectedProviderId, selectedModelId) {
        AgentModelPickerProjector.project(providers, selectedProviderId, selectedModelId)
    }
    val effectivePrimary = remember(providers, pickerState.selectedModel?.id) {
        providers.enabledModel(pickerState.selectedModel?.id)
    }
    val effectiveCapabilities = remember(effectivePrimary) {
        effectivePrimary?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
    }
    val effortOptions = remember(effectiveCapabilities) {
        effectiveCapabilities?.selectableEfforts
            ?.filter { it != ReasoningEffort.OFF }
            .orEmpty()
    }
    val providerDefaultLabel = stringResource(R.string.conversation_title_settings_reasoning_provider_default)
    val effortLabels = remember(effortOptions, providerDefaultLabel) {
        effortOptions.map { effort ->
            when (effort) {
                ReasoningEffort.DEFAULT -> providerDefaultLabel
                else -> effort.displayName
            }
        }
    }
    val defaultThinkingKey = Prefs.Keys.AGENT_THINKING_ENABLED
    val defaultThinkingFallback = Prefs.Keys.BOOLEAN_DEFAULTS.getValue(defaultThinkingKey)
    var defaultThinkingEnabled by remember(agentPrefs) {
        mutableStateOf(
            agentPrefs?.getBoolean(defaultThinkingKey, defaultThinkingFallback)
                ?: enhancementHistory.checked(defaultThinkingKey, defaultThinkingFallback),
        )
    }
    var savedDefaultEffort by remember(agentPrefs) {
        mutableStateOf(Prefs.defaultReasoningEffort(agentPrefs))
    }
    DisposableEffect(agentPrefs) {
        val targetPrefs = agentPrefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
            when (key) {
                defaultThinkingKey -> {
                    defaultThinkingEnabled = changedPrefs.getBoolean(defaultThinkingKey, defaultThinkingFallback)
                }
                Prefs.Keys.AGENT_DEFAULT_REASONING_EFFORT -> {
                    savedDefaultEffort = Prefs.defaultReasoningEffort(changedPrefs)
                }
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val effectiveSelectedEffort = remember(effectiveCapabilities, savedDefaultEffort) {
        effectiveCapabilities?.normalize(savedDefaultEffort) ?: ReasoningEffort.DEFAULT
    }
    val selectedEffortIndex = remember(effortOptions, effectiveSelectedEffort) {
        effortOptions.indexOf(effectiveSelectedEffort).takeIf { it >= 0 } ?: 0
    }
    val onDefaultEffortSelect: (Int) -> Unit = { index ->
        val chosen = effortOptions.getOrNull(index)
        val targetPrefs = agentPrefs
        if (chosen != null && targetPrefs != null) {
            if (putStringSync(targetPrefs, Prefs.Keys.AGENT_DEFAULT_REASONING_EFFORT, chosen.wireValue)) {
                savedDefaultEffort = chosen
            } else {
                Toast.makeText(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val defaultEffortTitle = stringResource(R.string.settings_default_reasoning_effort)
    val defaultEffortUnsupported = stringResource(R.string.conversation_title_settings_reasoning_unsupported)
    val defaultEffortEnabled = agentPrefs != null && defaultThinkingEnabled && effortOptions.size > 1

    MiuixScaffoldPage(
        title = stringResource(R.string.settings_sub_ai_assist),
        onBack = onBack,
    ) {
        item(key = "ai_assist_group") {
            SettingsGroupCard {
                SwitchPref(
                    context = context,
                    prefs = agentPrefs,
                    title = stringResource(R.string.ui_deep_thinking_enabled_by_default_c032d6),
                    key = Prefs.Keys.AGENT_THINKING_ENABLED,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Ai),
                    history = enhancementHistory,
                )
                if (effortOptions.size > 1) {
                    GlassDropdownPreference(
                        title = defaultEffortTitle,
                        items = effortLabels,
                        selectedIndex = selectedEffortIndex,
                        backdrop = currentGlassOverlayBackdrop(),
                        enabled = defaultEffortEnabled,
                        onSelectedIndexChange = onDefaultEffortSelect,
                        startAction = {
                            SettingsIcon(
                                icon = rememberSymbolVector(MiuixIcons.Symbol.Tune),
                                enabled = defaultEffortEnabled,
                            )
                        },
                    )
                } else {
                    BasicComponent(
                        title = defaultEffortTitle,
                        summary = defaultEffortUnsupported,
                        startAction = {
                            SettingsIcon(
                                icon = rememberSymbolVector(MiuixIcons.Symbol.Tune),
                                enabled = false,
                            )
                        },
                        enabled = false,
                    )
                }
                ArrowPreference(
                    title = stringResource(R.string.conversation_title_settings_title),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Ai)) },
                    onClick = { onNavigate(AppRoute.ConversationTitleSettings) },
                )
                ArrowPreference(
                    title = stringResource(R.string.input_prediction_title),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Ai)) },
                    onClick = { onNavigate(AppRoute.InputPredictionSettings) },
                )
            }
        }
    }
}

/** 设置二级页：工具与执行。 */
@Composable
internal fun ToolExecSettingsPage(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val enhancementHistory = remember(context.applicationContext) { EnhancementSettingsHistory(context) }
    val agentPrefs = remember { Prefs.localAgentPreferences() }
    val imageGenSettings by remember { ImageGenSettingsRepository.settingsFlow() }
        .collectAsState(initial = ImageGenSettings())

    MiuixScaffoldPage(
        title = stringResource(R.string.settings_sub_tool_exec),
        onBack = onBack,
    ) {
        item(key = "tool_exec_group_tools_title") {
            SmallTitle(stringResource(R.string.tool_exec_group_tools))
        }
        item(key = "tool_exec_group") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.settings_tools_list),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.DigitalStatistics)) },
                    onClick = { onNavigate(AppRoute.Tools) },
                )
                ArrowPreference(
                    title = stringResource(R.string.web_tools_settings_title),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn)) },
                    onClick = { onNavigate(AppRoute.WebToolsSettings) },
                )
                ArrowPreference(
                    title = stringResource(R.string.connector_center_title),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn)) },
                    onClick = { onNavigate(AppRoute.ConnectorCenter) },
                )
                ArrowPreference(
                    title = stringResource(R.string.route_mcp_servers),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.MindMap)) },
                    onClick = { onNavigate(AppRoute.McpServers) },
                )
                ArrowPreference(
                    title = stringResource(R.string.image_gen_settings_title),
                    summary = if (imageGenSettings.enabled) {
                        stringResource(R.string.ui_misc_enabled_with_value, imageGenSettings.backend.shortName())
                    } else {
                        stringResource(R.string.ui_misc_not_enabled)
                    },
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Image)) },
                    onClick = { onNavigate(AppRoute.ImageGenSettings) },
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_linux_tool_environment_314d22),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Store)) },
                    onClick = { onNavigate(AppRoute.LinuxEnvironment) },
                )
            }
        }
        item(key = "tool_exec_group_runtime_title") {
            SmallTitle(stringResource(R.string.tool_exec_group_runtime))
        }
        item(key = "tool_exec_group_runtime") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.tool_exec_entry_runtime),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Tune)) },
                    onClick = { onNavigate(AppRoute.ToolExecRuntime) },
                )
            }
        }
        item(key = "tool_exec_group_device_title") {
            SmallTitle(stringResource(R.string.tool_exec_group_device))
        }
        item(key = "tool_exec_group_device") {
            SettingsGroupCard {
                AppInspectEntryPreference(
                    onOpenSettings = { onNavigate(AppRoute.AppInspectSettings) },
                )
                ArrowPreference(
                    title = stringResource(R.string.tool_exec_entry_magpie),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.MindMap)) },
                    onClick = { onNavigate(AppRoute.Magpie) },
                )
                SwitchPref(
                    context = context,
                    prefs = agentPrefs,
                    title = stringResource(R.string.settings_virtual_display_title),
                    key = Prefs.Keys.AGENT_VIRTUAL_DISPLAY_ENABLED,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Layers),
                    history = enhancementHistory,
                )
                VirtualDisplayTuningRows(onNavigate = onNavigate)
                ArrowPreference(
                    title = stringResource(R.string.capability_enhancements),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.SecurityCheck)) },
                    onClick = { onNavigate(AppRoute.SystemEnhance) },
                )
            }
        }
    }
}

@Composable
private fun VirtualDisplayTuningRows(
    onNavigate: (AppRoute) -> Unit,
) {
    val prefs = Prefs.localAgentPreferences()
    val resolution = Prefs.getLocalString(
        Prefs.Keys.AGENT_VIRTUAL_DISPLAY_RESOLUTION,
        VirtualDisplayTuning.RESOLUTION_MAIN,
        prefs,
    )
    val refresh = Prefs.getLocalString(
        Prefs.Keys.AGENT_VIRTUAL_DISPLAY_REFRESH,
        VirtualDisplayTuning.REFRESH_MAIN,
        prefs,
    )
    val preview = Prefs.getLocalString(
        Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PREVIEW,
        VirtualDisplayTuning.PREVIEW_BALANCED,
        prefs,
    )
    ArrowPreference(
        title = "虚拟屏调优",
        summary = "${VirtualDisplayTuning.resolutionLabel(resolution)} · " +
            "${VirtualDisplayTuning.refreshLabel(refresh)} · " +
            VirtualDisplayTuning.previewLabel(preview),
        startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Tune)) },
        onClick = { onNavigate(AppRoute.VirtualDisplayTuning) },
    )
}

/** 设置三级页：虚拟屏调优（分辨率、刷新率与预览档位）。 */
@Composable
internal fun VirtualDisplayTuningPage(
    onBack: () -> Unit,
) {
    var tick by remember { mutableStateOf(0) }
    val prefs = Prefs.localAgentPreferences()
    val resolution = remember(tick) {
        Prefs.getLocalString(Prefs.Keys.AGENT_VIRTUAL_DISPLAY_RESOLUTION, VirtualDisplayTuning.RESOLUTION_MAIN, prefs)
    }
    val refresh = remember(tick) {
        Prefs.getLocalString(Prefs.Keys.AGENT_VIRTUAL_DISPLAY_REFRESH, VirtualDisplayTuning.REFRESH_MAIN, prefs)
    }
    val preview = remember(tick) {
        Prefs.getLocalString(Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PREVIEW, VirtualDisplayTuning.PREVIEW_BALANCED, prefs)
    }
    MiuixScaffoldPage(
        title = "虚拟屏调优",
        onBack = onBack,
    ) {
        item(key = "virtual_display_tuning_group") {
            SettingsGroupCard {
                ArrowPreference(
                    title = "虚拟屏分辨率：${VirtualDisplayTuning.resolutionLabel(resolution)}",
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Layers)) },
                    onClick = {
                        prefs?.edit()?.putString(
                            Prefs.Keys.AGENT_VIRTUAL_DISPLAY_RESOLUTION,
                            VirtualDisplayTuning.cycleResolution(resolution),
                        )?.apply()
                        tick += 1
                    },
                )
                ArrowPreference(
                    title = "虚拟屏刷新率：${VirtualDisplayTuning.refreshLabel(refresh)}",
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Layers)) },
                    onClick = {
                        prefs?.edit()?.putString(
                            Prefs.Keys.AGENT_VIRTUAL_DISPLAY_REFRESH,
                            VirtualDisplayTuning.cycleRefresh(refresh),
                        )?.apply()
                        tick += 1
                    },
                )
                ArrowPreference(
                    title = "虚拟屏预览档位：${VirtualDisplayTuning.previewLabel(preview)}",
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Layers)) },
                    onClick = {
                        prefs?.edit()?.putString(
                            Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PREVIEW,
                            VirtualDisplayTuning.cyclePreview(preview),
                        )?.apply()
                        tick += 1
                    },
                )
            }
        }
        item(key = "virtual_display_tuning_hint") {
            SmallTitle("分辨率/刷新率越小越省电，默认跟随主屏；预览档位控制虚拟屏截图清晰度。")
        }
    }
}

/** 设置三级页：运行策略（工具档位与循环守卫）。 */
@Composable
internal fun ToolExecRuntimePage(
    onBack: () -> Unit,
) {
    MiuixScaffoldPage(
        title = stringResource(R.string.tool_exec_group_runtime),
        onBack = onBack,
    ) {
        item(key = "tool_exec_runtime_profile") { LocalToolProfileQuickCard() }
        item(key = "tool_exec_runtime_guard") { GuardSettingsQuickCard() }
    }
}

/** 设置二级页：Skills 与子代理。 */
@Composable
internal fun SkillsSubagentsPage(
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    MiuixScaffoldPage(
        title = stringResource(R.string.settings_sub_skills_subagents),
        onBack = onBack,
    ) {
        item(key = "skills_subagents_group") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.route_skills),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Contacts)) },
                    onClick = { onNavigate(AppRoute.Skills) },
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_misc_route_subagents),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.SharedMembers)) },
                    onClick = { onNavigate(AppRoute.Subagents) },
                )
            }
        }
    }
}

/** 设置二级页：知识库与记忆。 */
@Composable
internal fun KnowledgeMemoryPage(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    remember(context.applicationContext) {
        SettingsDataStore.init(context.applicationContext)
        true
    }
    val mindSettings by SettingsDataStore.mindSettingsFlow()
        .collectAsState(initial = MindSettings())
    val memoryEnabled by SettingsDataStore.memoryEnabledFlow()
        .collectAsState(initial = true)
    var activeFocusCount by remember {
        mutableStateOf(cachedSettingsSystemStatus?.activeFocusCount ?: 0)
    }
    LaunchedEffect(context) {
        val count = withContext(Dispatchers.IO) {
            runCatching {
                val focusSnap = MindVaultRepository.snapshot(context, MindVolume.FOCUS)
                MindMarkdownStructuredCodec.parse(focusSnap.content)
                    .findSection(MindMarkdownStructuredCodec.FOCUS_SECTION_ACTIVE)
                    ?.items
                    ?.size
                    ?: 0
            }.getOrDefault(0)
        }
        activeFocusCount = count
        val base = cachedSettingsSystemStatus ?: SettingsSystemStatus()
        cachedSettingsSystemStatus = base.copy(activeFocusCount = count)
    }
    val mindEntryBadge: String? = when {
        !mindSettings.enabled && !memoryEnabled ->
            stringResource(R.string.mind_settings_summary_disabled)
        mindSettings.enabled && activeFocusCount > 0 ->
            stringResource(R.string.mind_settings_badge_tracking, activeFocusCount)
        else -> null
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.settings_sub_knowledge_memory),
        onBack = onBack,
    ) {
        item(key = "knowledge_memory_group") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.settings_row_knowledge),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Book)) },
                    onClick = { onNavigate(AppRoute.Knowledge) },
                )
                ArrowPreference(
                    title = stringResource(R.string.mind_studio_title),
                    summary = stringResource(R.string.mind_settings_entry_summary),
                    endActions = {
                        if (mindEntryBadge != null) {
                            Text(
                                text = mindEntryBadge,
                                fontSize = MiuixTheme.textStyles.body2.fontSize,
                                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                            )
                        }
                    },
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Book)) },
                    onClick = { onNavigate(AppRoute.Memory) },
                )
            }
        }
    }
}

/** 设置二级页：交互偏好。 */
@Composable
internal fun InteractionPrefsPage(
    context: Context,
    onBack: () -> Unit,
) {
    val enhancementHistory = remember(context.applicationContext) { EnhancementSettingsHistory(context) }
    val agentPrefs = remember { Prefs.localAgentPreferences() }
    var startupConversationMode by remember(agentPrefs) {
        mutableStateOf(Prefs.startupConversationMode(agentPrefs))
    }
    DisposableEffect(agentPrefs) {
        val targetPrefs = agentPrefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
            when (key) {
                Prefs.Keys.STARTUP_CONVERSATION_MODE, Prefs.Keys.AGENT_START_IN_NEW_CHAT -> {
                    startupConversationMode = Prefs.startupConversationMode(changedPrefs)
                }
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val startupConversationModes = StartupConversationMode.entries
    val startupConversationLabels = listOf(
        stringResource(R.string.settings_startup_conversation_new),
        stringResource(R.string.settings_startup_conversation_resume),
    )
    val startupConversationTitle = stringResource(R.string.settings_startup_conversation)
    val onStartupConversationModeSelect: (Int) -> Unit = { index ->
        val chosen = startupConversationModes.getOrNull(index)
        if (chosen != null) {
            startupConversationMode = chosen
            Prefs.setStartupConversationMode(chosen)
        }
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.settings_sub_interaction_prefs),
        onBack = onBack,
    ) {
        item(key = "interaction_prefs_group") {
            SettingsGroupCard {
                SwitchPref(
                    context = context,
                    prefs = agentPrefs,
                    title = stringResource(R.string.settings_keep_screen_on),
                    key = Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.AutoBrightness),
                    history = enhancementHistory,
                )
                GlassDropdownPreference(
                    title = startupConversationTitle,
                    items = startupConversationLabels,
                    selectedIndex = startupConversationModes
                        .indexOf(startupConversationMode).coerceAtLeast(0),
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = onStartupConversationModeSelect,
                    startAction = {
                        SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Messages))
                    },
                )
            }
        }
    }
}

/** 设置二级页：权限与保活。 */
@Composable
internal fun PermissionsAlivePage(
    context: Context,
    onBack: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val enhancementHistory = remember(context.applicationContext) { EnhancementSettingsHistory(context) }
    var hasConnectedFramework by remember { mutableStateOf(enhancementHistory.hasConnected) }
    var systemStatus by remember {
        mutableStateOf(cachedSettingsSystemStatus ?: SettingsSystemStatus())
    }
    val overlayGranted = systemStatus.overlayGranted
    val accessibilityGranted = systemStatus.accessibilityGranted
    val accessibilityProtectionEnabled = systemStatus.accessibilityProtectionEnabled
    var accessibilityProtectionPending by remember { mutableStateOf(false) }
    var prefs by remember {
        mutableStateOf(Prefs.cachedRemotePreferencesForUi(EtaApp.serviceInstance))
    }

    val refreshSystemStatuses: () -> Unit = {
        coroutineScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                SettingsSystemStatus(
                    overlayGranted = Settings.canDrawOverlays(context),
                    accessibilityGranted = isAgentAccessibilityEnabled(context),
                    accessibilityProtectionEnabled = AccessibilityProtectionClient.isEnabled(context),
                    activeFocusCount = cachedSettingsSystemStatus?.activeFocusCount ?: 0,
                )
            }
            cachedSettingsSystemStatus = snapshot
            systemStatus = snapshot
        }
    }
    LaunchedEffect(context) {
        refreshSystemStatuses()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSystemStatuses()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        var lastService = EtaApp.serviceInstance
        val initialCached = Prefs.cachedRemotePreferencesForUi(lastService)
        if (initialCached != null) {
            prefs = initialCached
            hasConnectedFramework = true
        }
        val listener = object : EtaApp.ServiceStateListener {
            override fun onServiceStateChanged(service: io.github.libxposed.service.XposedService?) {
                if (service === lastService && prefs != null) return
                lastService = service
                coroutineScope.launch {
                    val resolvedPrefs = withContext(Dispatchers.IO) {
                        Prefs.remotePreferencesForUi(service).also { connected ->
                            if (connected != null) {
                                enhancementHistory.captureConnected(connected)
                            }
                            Prefs.reconcileAgentPreferences(service)
                            RuntimeConfigRepository.ensureDefaults(service)
                        }
                    }
                    prefs = resolvedPrefs
                    if (resolvedPrefs != null) {
                        hasConnectedFramework = true
                    }
                }
            }
        }
        EtaApp.addServiceStateListener(listener, notifyImmediately = initialCached == null)
        onDispose { EtaApp.removeServiceStateListener(listener) }
    }
    val onAccessibilityProtectionToggle: (Boolean) -> Unit = { enabled ->
        if (!accessibilityProtectionPending) {
            accessibilityProtectionPending = true
            AccessibilityProtectionClient.setEnabled(
                context = context,
                enabled = enabled,
            ) { result ->
                accessibilityProtectionPending = false
                val updated = systemStatus.copy(
                    accessibilityProtectionEnabled = result.enabled,
                    accessibilityGranted = isAgentAccessibilityEnabled(context),
                )
                cachedSettingsSystemStatus = updated
                systemStatus = updated
                val failureMessage = when (result.status) {
                    AccessibilityProtectionClient.ControlStatus.APPLIED -> null
                    AccessibilityProtectionClient.ControlStatus.UNAVAILABLE ->
                        context.getString(R.string.accessibility_protection_unavailable)
                    AccessibilityProtectionClient.ControlStatus.REJECTED ->
                        context.getString(R.string.accessibility_protection_rejected)
                }
                if (failureMessage != null) {
                    Toast.makeText(
                        context.applicationContext,
                        failureMessage,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.settings_sub_permissions_alive),
        onBack = onBack,
    ) {
        item(key = "permissions_alive_group") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.ui_floating_window_permissions_076b77),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Layers)) },
                    endActions = {
                        Text(
                            text = stringResource(
                                if (overlayGranted) R.string.status_authorized else R.string.status_unauthorized,
                            ),
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            color = if (overlayGranted) {
                                MiuixTheme.colorScheme.onSurfaceVariantActions
                            } else {
                                MiuixTheme.colorScheme.error
                            },
                        )
                    },
                    onClick = {
                        if (!overlayGranted) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            }
                        }
                    },
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_accessibility_enhancement_tools_8fd257),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.AndroidAccessibilitySuite)) },
                    endActions = {
                        val enabled = accessibilityGranted || AgentAccessibilityService.isAvailable()
                        Text(
                            text = stringResource(
                                if (enabled) R.string.status_enabled else R.string.status_disabled,
                            ),
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            color = if (enabled) {
                                MiuixTheme.colorScheme.onSurfaceVariantActions
                            } else {
                                MiuixTheme.colorScheme.primary
                            },
                        )
                    },
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                            )
                        }
                    },
                )
                if (prefs != null || hasConnectedFramework) {
                    SwitchPreference(
                        title = stringResource(R.string.ui_enforce_accessibility_55e838),
                        checked = accessibilityProtectionEnabled,
                        onCheckedChange = onAccessibilityProtectionToggle,
                        startAction = {
                            SettingsIcon(
                                icon = rememberSymbolVector(MiuixIcons.Symbol.SecurityCheck),
                                enabled = prefs != null && !accessibilityProtectionPending,
                            )
                        },
                        enabled = prefs != null && !accessibilityProtectionPending,
                    )
                }
            }
        }
    }
}

/** 设置二级页：自检与巡检。 */
@Composable
internal fun SelfCheckCenterPage(
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    MiuixScaffoldPage(
        title = stringResource(R.string.settings_sub_self_check_center),
        onBack = onBack,
    ) {
        item(key = "self_check_center_group") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.settings_row_self_check),
                    summary = stringResource(R.string.settings_row_self_check_summary),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Ok)) },
                    onClick = { onNavigate(AppRoute.SelfCheck) },
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_row_diag_patrol),
                    summary = stringResource(R.string.settings_row_diag_patrol_summary),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.SecurityCheck)) },
                    onClick = { onNavigate(AppRoute.DiagnosticsPatrol) },
                )
            }
        }
    }
}

/** 设置二级页：用量与空间。 */
@Composable
internal fun UsageStoragePage(
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    MiuixScaffoldPage(
        title = stringResource(R.string.settings_sub_usage_storage),
        onBack = onBack,
    ) {
        item(key = "usage_storage_group") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.token_usage_title),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.DigitalStatistics)) },
                    onClick = { onNavigate(AppRoute.TokenUsage) },
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_row_storage_usage),
                    summary = stringResource(R.string.settings_row_storage_summary),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.File)) },
                    onClick = { onNavigate(AppRoute.StorageUsage) },
                )
            }
        }
    }
}

/**
 * 设置更新检查/下载对话框的状态持有者。
 *
 * 设置主屏（搜索里的「检查更新」）与「关于与更新」二级页共用。
 */
internal class SettingsUpdateController(
    private val context: Context,
    val appVersionName: String,
    private val scope: CoroutineScope,
) {
    var checkingUpdate by mutableStateOf(false)
    var availableUpdate by mutableStateOf<AppLatestRelease?>(null)
    var retainedUpdate by mutableStateOf<AppLatestRelease?>(null)
    var updateDownloading by mutableStateOf(false)
    var updateProgress by mutableStateOf<AppUpdateDownloader.Progress?>(null)
    var updateDownloadError by mutableStateOf<String?>(null)
    private var updateDownloadJob: Job? = null

    fun checkForUpdate() {
        if (checkingUpdate) return
        checkingUpdate = true
        scope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) { AppUpdateChecker.fetchLatest() }
            }
            val release = outcome.getOrNull()
            checkingUpdate = false
            when {
                release == null && outcome.exceptionOrNull() is UpdateCheckRateLimitedException ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.update_err_rate_limited),
                        Toast.LENGTH_SHORT,
                    ).show()
                release == null -> Toast.makeText(
                    context,
                    context.getString(R.string.ui_update_check_failed),
                    Toast.LENGTH_SHORT,
                ).show()
                AppUpdateChecker.isNewer(release.version, appVersionName) -> {
                    availableUpdate = release
                    retainedUpdate = release
                }
                else -> Toast.makeText(
                    context,
                    context.getString(R.string.ui_update_already_latest),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun startUpdateDownload(release: AppLatestRelease) {
        if (updateDownloading) return
        updateDownloading = true
        updateDownloadError = null
        updateProgress = AppUpdateDownloader.Progress(0L, 0L, 0)
        updateDownloadJob?.cancel()
        updateDownloadJob = scope.launch {
            try {
                val apk = withContext(Dispatchers.IO) {
                    AppUpdateDownloader.download(context, release.version) { p -> updateProgress = p }
                }
                updateDownloading = false
                updateDownloadJob = null
                updateProgress = null
                availableUpdate = null
                AppUpdateDownloader.install(context, apk)
            } catch (c: CancellationException) {
                updateDownloading = false
                updateDownloadJob = null
                updateProgress = null
            } catch (t: Throwable) {
                updateDownloading = false
                updateDownloadJob = null
                updateProgress = null
                updateDownloadError = t.message ?: "下载失败"
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        updateDownloading = false
        updateProgress = null
        updateDownloadError = null
    }

    fun dismiss() {
        if (updateDownloading) cancelUpdateDownload() else availableUpdate = null
    }

    fun onDialogDismissFinished() {
        if (availableUpdate == null) retainedUpdate = null
    }
}

@Composable
internal fun rememberSettingsUpdateController(context: Context): SettingsUpdateController {
    val scope = rememberCoroutineScope()
    return remember(context.applicationContext, scope) {
        SettingsUpdateController(context.applicationContext, BuildConfig.VERSION_NAME, scope)
    }
}

@Composable
internal fun SettingsUpdateDialogHost(controller: SettingsUpdateController) {
    val activeUpdate = controller.availableUpdate ?: controller.retainedUpdate
    GlassDialog(
        show = controller.availableUpdate != null,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.ui_update_available_title),
        summary = activeUpdate?.let { update ->
            stringResource(R.string.ui_update_available_message, update.version, controller.appVersionName)
        },
        onDismissRequest = { controller.dismiss() },
        onDismissFinished = { controller.onDialogDismissFinished() },
    ) {
        val p = controller.updateProgress
        if (p != null) {
            val fraction = if (p.total > 0) (p.downloaded.toFloat() / p.total.toFloat()).coerceIn(0f, 1f) else null
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (fraction == null) "正在下载" else "正在下载 ${(fraction * 100).toInt()}%",
                        style = MiuixTheme.textStyles.footnote2,
                    )
                    Text(
                        text = if (fraction == null) "${(p.downloaded / 1048576)} MB"
                        else "${(p.downloaded / 1048576)} / ${(p.total / 1048576)} MB",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    progress = fraction,
                )
            }
        } else if (!controller.updateDownloading) {
            Spacer(Modifier.height(6.dp))
        }
        controller.updateDownloadError?.let { message ->
            Text(text = "下载失败：$message", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.error)
        }
        MiuixDialogActions(
            confirmText = if (controller.updateDownloading) "正在下载…" else stringResource(R.string.ui_update_go_download),
            confirmEnabled = activeUpdate != null && !controller.updateDownloading,
            cancelText = if (controller.updateDownloading) "取消下载" else "取消",
            onCancel = { controller.dismiss() },
            onConfirm = {
                val target = activeUpdate
                if (target != null) controller.startUpdateDownload(target)
            },
        )
    }
}

/** 设置二级页：关于与更新。 */
@Composable
internal fun AboutUpdatePage(
    context: Context,
    onBack: () -> Unit,
) {
    val appVersionSummary = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    val updateController = rememberSettingsUpdateController(context)
    val (autoUpdateEnabled, onAutoUpdateToggle) = rememberAutoUpdateEnabled()
    val openUrl: (String) -> Unit = { url ->
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.settings_sub_about_update),
        onBack = onBack,
        overlay = { SettingsUpdateDialogHost(updateController) },
    ) {
        item(key = "about_update_group") {
            SettingsGroupCard {
                BasicComponent(
                    title = stringResource(R.string.ui_about_version_title),
                    summary = appVersionSummary,
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Info)) },
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_auto_update_title),
                    summary = stringResource(R.string.settings_auto_update_summary),
                    checked = autoUpdateEnabled,
                    onCheckedChange = onAutoUpdateToggle,
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Update)) },
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_about_update_title),
                    summary = if (updateController.checkingUpdate) {
                        stringResource(R.string.ui_about_update_checking)
                    } else {
                        null
                    },
                    startAction = {
                        SettingsIcon(
                            icon = rememberSymbolVector(MiuixIcons.Symbol.Update),
                            enabled = !updateController.checkingUpdate,
                        )
                    },
                    enabled = !updateController.checkingUpdate,
                    onClick = { updateController.checkForUpdate() },
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_about_github_star_title),
                    summary = stringResource(R.string.ui_about_github_star_hint),
                    startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.HtmlViewer)) },
                    onClick = { openUrl("https://github.com/mariusarva/Fta") },
                )
            }
        }
    }
}
