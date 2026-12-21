package io.github.mangi.eta.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import io.github.mangi.eta.agent.voice.AssistantRoleHelper
import io.github.mangi.eta.agent.voice.AssistantRoleStatus
import io.github.mangi.eta.agent.voice.DefaultAssistantOwner
import io.github.mangi.eta.config.PowerAssistantTarget
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.ModuleConfig
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.data.model.ImageGenSettings
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.StartupConversationMode
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.repository.ImageGenSettingsRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.update.AppLatestRelease
import io.github.mangi.eta.data.update.AppUpdateChecker
import io.github.mangi.eta.ui.app.EnhancementSettingsHistory
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.LanguagePreference
import io.github.mangi.eta.ui.components.rememberAutoUpdateEnabled
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.StatusWarning
import io.github.mangi.eta.ui.components.coui.CouiConfirmDialog
import io.github.mangi.eta.ui.components.coui.CouiDropdownPreference
import io.github.mangi.eta.ui.components.coui.CouiPageBottomSpacer
import io.github.mangi.eta.ui.components.coui.CouiPageDefaults
import io.github.mangi.eta.ui.components.coui.CouiPreference
import io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup
import io.github.mangi.eta.ui.components.coui.CouiScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiSettingsIcon
import io.github.mangi.eta.ui.components.coui.CouiSwitchPreference
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.screens.imagegen.shortName
import io.github.suqi8.coui.kmp.theme.COUITheme as CouiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.Favorites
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
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Security1
import top.yukonga.miuix.kmp.icon.symbol.SharedMembers
import top.yukonga.miuix.kmp.icon.symbol.Store
import top.yukonga.miuix.kmp.icon.symbol.SystemUpdate
import top.yukonga.miuix.kmp.icon.symbol.Talkback
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Tune

private object SettingsIconColors {
    val Blue = Color(0xFF4285F4)
    val Green = StatusSuccess
    val Orange = Color(0xFFFA7B17)
    val Yellow = StatusWarning
    val Purple = Color(0xFF9C27B0)
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        content()
    }
}

/** MIUIX 风格的可折叠分组标题：整行可点，右侧箭头表示展开状态。 */
@Composable
private fun SettingsGroupHeaderMiuix(
    title: String,
    collapsed: Boolean,
    onToggle: () -> Unit,
) {
    // 分组标题自己排版而不用 SmallTitle：默认字号 13sp 太细太小，
    // 在设置页这种一级导航上不够显眼，改成 17sp / SemiBold 并统一左右留白。
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 20.dp, top = 18.dp, bottom = 8.dp)
            .clickable(role = Role.Button, onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
            style = MiuixTheme.textStyles.body1,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Icon(
            imageVector = if (collapsed) rememberSymbolVector(MiuixIcons.Symbol.ChevronForward) else rememberSymbolVector(MiuixIcons.Symbol.ExpandList),
            contentDescription = if (collapsed) "展开" else "收起",
            modifier = Modifier.size(20.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun SettingsIcon(
    icon: ImageVector,
    enabled: Boolean = true,
) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier
            .padding(end = 8.dp)
            .size(24.dp),
        tint = if (enabled) {
            MiuixTheme.colorScheme.onBackground
        } else {
            MiuixTheme.colorScheme.disabledOnSecondaryVariant
        },
    )
}

private data class SettingsSystemStatus(
    val overlayGranted: Boolean = false,
    val accessibilityGranted: Boolean = false,
    val accessibilityProtectionEnabled: Boolean = false,
    val assistantRoleStatus: AssistantRoleStatus = AssistantRoleStatus(isDefaultAssistant = false),
)

@Volatile
private var cachedSettingsSystemStatus: SettingsSystemStatus? = null

/**
 * 模块配置界面。
 *
 * 开关默认值由 [Prefs.Keys.BOOLEAN_DEFAULTS] 统一定义。Fta Runtime 自己消费的开关写入
 * App 本地配置；仅 Hook 消费的开关通过 RemotePreferences 提交到 LSPosed。
 */
@Composable
internal fun SettingsScreen(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    SettingsPageContent(context = context, onNavigate = onNavigate, onBack = onBack)
}

@Composable
private fun SettingsPageContent(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val enhancementHistory = remember(context.applicationContext) { EnhancementSettingsHistory(context) }
    var hasConnectedFramework by remember { mutableStateOf(enhancementHistory.hasConnected) }

    // 悬浮窗与无障碍状态走异步查询，避免首帧进入设置页时在主线程触发同步 Binder IPC。
    var systemStatus by remember {
        mutableStateOf(cachedSettingsSystemStatus ?: SettingsSystemStatus())
    }
    val overlayGranted = systemStatus.overlayGranted
    val accessibilityGranted = systemStatus.accessibilityGranted
    val accessibilityProtectionEnabled = systemStatus.accessibilityProtectionEnabled
    val assistantRoleStatus = systemStatus.assistantRoleStatus
    var accessibilityProtectionPending by remember { mutableStateOf(false) }

    // 关于组：版本信息与更新检查。结果对话框在列表外渲染，状态需要页面级 owner。
    val appVersionName = BuildConfig.VERSION_NAME
    val appVersionSummary = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    // 设置搜索：两种 UI 样式共用同一个查询串。
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    val openUrl: (String) -> Unit = { url ->
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
    // 自动检测更新开关：默认开，写入独立 prefs（eta_auto_update）
    val (autoUpdateEnabled, onAutoUpdateToggle) = rememberAutoUpdateEnabled()
    var checkingUpdate by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppLatestRelease?>(null) }
    var retainedUpdate by remember { mutableStateOf<AppLatestRelease?>(null) }
    if (availableUpdate != null) retainedUpdate = availableUpdate
    var updateDownloading by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf<io.github.mangi.eta.data.update.AppUpdateDownloader.Progress?>(null) }
    var updateDownloadError by remember { mutableStateOf<String?>(null) }
    var updateDownloadJob by remember { mutableStateOf<Job?>(null) }
    val startUpdateDownload: (AppLatestRelease) -> Unit = { release ->
        if (!updateDownloading) {
            updateDownloading = true
            updateDownloadError = null
            updateProgress = io.github.mangi.eta.data.update.AppUpdateDownloader.Progress(0L, 0L, 0)
            updateDownloadJob?.cancel()
            updateDownloadJob = coroutineScope.launch {
                try {
                    val apk = withContext(Dispatchers.IO) {
                        io.github.mangi.eta.data.update.AppUpdateDownloader.download(
                            context.applicationContext, release.version,
                        ) { p -> updateProgress = p }
                    }
                    updateDownloading = false
                    updateDownloadJob = null
                    updateProgress = null
                    availableUpdate = null
                    io.github.mangi.eta.data.update.AppUpdateDownloader.install(context, apk)
                } catch (c: kotlinx.coroutines.CancellationException) {
                    updateDownloading = false
                    updateDownloadJob = null
                    updateProgress = null
                    // 取消下载不关弹窗，留在原地可重新点「下载」；断点文件保留供下次续传。
                } catch (t: Throwable) {
                    updateDownloading = false
                    updateDownloadJob = null
                    updateProgress = null
                    updateDownloadError = t.message ?: "下载失败"
                }
            }
        }
    }
    val cancelUpdateDownload: () -> Unit = {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        updateDownloading = false
        updateProgress = null
        updateDownloadError = null
    }
    val checkForUpdate: () -> Unit = {
        if (!checkingUpdate) {
            checkingUpdate = true
            coroutineScope.launch {
                val outcome = runCatching {
                    withContext(Dispatchers.IO) { AppUpdateChecker.fetchLatest() }
                }
                val release = outcome.getOrNull()
                checkingUpdate = false
                when {
                    release == null && outcome.exceptionOrNull() is io.github.mangi.eta.data.update.UpdateCheckRateLimitedException ->
                        Toast.makeText(
                            context.applicationContext,
                            context.getString(R.string.update_err_rate_limited),
                            Toast.LENGTH_SHORT,
                        ).show()
                    release == null -> Toast.makeText(
                        context.applicationContext,
                        context.getString(R.string.ui_update_check_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                    AppUpdateChecker.isNewer(release.version, appVersionName) -> availableUpdate = release
                    else -> Toast.makeText(
                        context.applicationContext,
                        context.getString(R.string.ui_update_already_latest),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    // Provider / Model 选中状态展示
    val initialProviders = remember { ProviderRepository.cachedProviders() }
    val initialProviderId = remember { RuntimeConfigRepository.cachedSelectedProviderId() }
    val initialModelId = remember { RuntimeConfigRepository.cachedSelectedModelId() }
    val providers by ProviderRepository.providersFlow().collectAsState(initial = initialProviders)
    val selectedProviderId by RuntimeConfigRepository.selectedProviderIdFlow()
        .collectAsState(initial = initialProviderId)
    val selectedModelId by RuntimeConfigRepository.selectedModelIdFlow()
        .collectAsState(initial = initialModelId)
    val selectedProvider = remember(providers, selectedProviderId) {
        providers.find { it.id == selectedProviderId }
    }
    val selectedModel = remember(selectedProvider, selectedModelId) {
        selectedProvider?.models?.find { it.id == selectedModelId }
    }
    val providerSummary = selectedProvider?.let { provider ->
        val providerDisplayName = BuiltinProviders.defaultNameRes(provider.id, provider.name)?.let { stringResource(it) } ?: provider.name
        "$providerDisplayName / ${selectedModel?.displayName ?: stringResource(R.string.settings_model_not_selected)}"
    } ?: stringResource(R.string.settings_not_configured)

    // prefs 绑定到 XposedService：service 到达时切换到 RemotePreferences（跨进程提交到
    // LSPosed 数据库）；未就绪时保持 null，UI 禁止修改。
    var prefs by remember {
        mutableStateOf(Prefs.cachedRemotePreferencesForUi(EtaApp.serviceInstance))
    }
    val agentPrefs = remember { Prefs.localAgentPreferences() }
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
    var startupConversationMode by remember(agentPrefs) {
        mutableStateOf(Prefs.startupConversationMode(agentPrefs))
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
    var powerAssistantTarget by remember(prefs) {
        mutableStateOf(prefs?.let(Prefs::powerAssistantTarget) ?: enhancementHistory.powerTarget())
    }
    var assistantRefreshJob by remember { mutableStateOf<Job?>(null) }
    val scheduleAssistantRoleRefresh: () -> Unit = {
        assistantRefreshJob?.cancel()
        assistantRefreshJob = coroutineScope.launch {
            val status = withContext(Dispatchers.IO) { AssistantRoleHelper.queryStatus(context) }
            val next = systemStatus.copy(assistantRoleStatus = status)
            cachedSettingsSystemStatus = next
            systemStatus = next
            delay(450L)
            val delayedStatus = withContext(Dispatchers.IO) { AssistantRoleHelper.queryStatus(context) }
            val settled = systemStatus.copy(assistantRoleStatus = delayedStatus)
            cachedSettingsSystemStatus = settled
            systemStatus = settled
        }
    }
    LaunchedEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scheduleAssistantRoleRefresh()
            }
        }
        val registered = withContext(Dispatchers.IO) {
            runCatching {
                resolver.registerContentObserver(
                    Settings.Secure.getUriFor(ModuleConfig.SECURE_ASSISTANT),
                    false,
                    observer,
                )
                resolver.registerContentObserver(
                    Settings.Secure.getUriFor(ModuleConfig.SECURE_VOICE_INTERACTION_SERVICE),
                    false,
                    observer,
                )
                true
            }.getOrDefault(false)
        }
        try {
            awaitCancellation()
        } finally {
            assistantRefreshJob?.cancel()
            if (registered) {
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { resolver.unregisterContentObserver(observer) }
                }
            }
        }
    }
    val syncPowerTargetAfterManualAssistantChange: (AssistantRoleStatus) -> Unit = { updated ->
        val targetPrefs = prefs
        val autoConfigDefault = Prefs.Keys.BOOLEAN_DEFAULTS.getValue(Prefs.Keys.ASSISTANT_AUTO_CONFIG)
        if (targetPrefs != null &&
            targetPrefs.getBoolean(Prefs.Keys.ASSISTANT_AUTO_CONFIG, autoConfigDefault)
        ) {
            val mappedTarget = when (updated.owner) {
                DefaultAssistantOwner.ETA -> PowerAssistantTarget.ETA
                DefaultAssistantOwner.GEMINI -> PowerAssistantTarget.GEMINI
                DefaultAssistantOwner.OTHER,
                DefaultAssistantOwner.NONE -> PowerAssistantTarget.OEM
            }
            if (powerAssistantTarget != mappedTarget &&
                putStringSync(
                    prefs = targetPrefs,
                    key = Prefs.Keys.POWER_KEY_ASSISTANT_TARGET,
                    value = mappedTarget.persistedValue,
                )
            ) {
                powerAssistantTarget = mappedTarget
                enhancementHistory.recordCommittedTarget(mappedTarget)
            }
        }
    }
    var ownerBeforeAssistantSettings by remember { mutableStateOf<DefaultAssistantOwner?>(null) }
    val openAssistantSettings: () -> Unit = {
        val currentStatus = AssistantRoleHelper.queryStatus(context)
        val next = systemStatus.copy(assistantRoleStatus = currentStatus)
        cachedSettingsSystemStatus = next
        systemStatus = next
        if (AssistantRoleHelper.openSystemSettings(context)) {
            ownerBeforeAssistantSettings = currentStatus.owner
        } else {
            Toast.makeText(context, context.getString(R.string.settings_open_assistant_failed), Toast.LENGTH_SHORT).show()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val refreshSystemStatuses: (Boolean) -> Unit = { checkAssistantTransition ->
        coroutineScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                SettingsSystemStatus(
                    overlayGranted = android.provider.Settings.canDrawOverlays(context),
                    accessibilityGranted = isAgentAccessibilityEnabled(context),
                    accessibilityProtectionEnabled = AccessibilityProtectionClient.isEnabled(context),
                    assistantRoleStatus = AssistantRoleHelper.queryStatus(context),
                )
            }
            cachedSettingsSystemStatus = snapshot
            systemStatus = snapshot
            if (checkAssistantTransition) {
                val previousOwner = ownerBeforeAssistantSettings
                if (previousOwner != null) {
                    ownerBeforeAssistantSettings = null
                    if (snapshot.assistantRoleStatus.owner != previousOwner) {
                        syncPowerTargetAfterManualAssistantChange(snapshot.assistantRoleStatus)
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        refreshSystemStatuses(false)
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSystemStatuses(true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(prefs) {
        val targetPrefs = prefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
            when (key) {
                Prefs.Keys.POWER_KEY_ASSISTANT_TARGET,
                Prefs.Keys.POWER_KEY_TAKEOVER -> {
                    powerAssistantTarget = Prefs.powerAssistantTarget(changedPrefs)
                    scheduleAssistantRoleRefresh()
                }
                Prefs.Keys.ASSISTANT_AUTO_CONFIG -> {
                    scheduleAssistantRoleRefresh()
                }
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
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
    val powerAssistantTargets = PowerAssistantTarget.entries
    val powerAssistantItems = powerAssistantTargets.map { target -> target.displayName() }
    val onPowerTargetSelect: (Int) -> Unit = { index ->
        val target = powerAssistantTargets.getOrNull(index)
        val targetPrefs = prefs
        if (target != null && targetPrefs != null) {
            if (putStringSync(
                    prefs = targetPrefs,
                    key = Prefs.Keys.POWER_KEY_ASSISTANT_TARGET,
                    value = target.persistedValue,
                )
            ) {
                powerAssistantTarget = target
                enhancementHistory.recordCommittedTarget(target)
                scheduleAssistantRoleRefresh()
            } else {
                Toast.makeText(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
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

    // 分组折叠状态：分组 id 集合存在本地偏好里，杀进程/重启后保持。
    var collapsedSettingsGroups by remember(agentPrefs) {
        mutableStateOf(
            agentPrefs?.getStringSet(Prefs.Keys.AGENT_SETTINGS_COLLAPSED_GROUPS, emptySet())
                ?: emptySet(),
        )
    }
    val onToggleSettingsGroup: (String) -> Unit = { groupId ->
        val next = if (groupId in collapsedSettingsGroups) {
            collapsedSettingsGroups - groupId
        } else {
            collapsedSettingsGroups + groupId
        }
        collapsedSettingsGroups = next
        agentPrefs?.edit()?.putStringSet(Prefs.Keys.AGENT_SETTINGS_COLLAPSED_GROUPS, next)?.apply()
    }

    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> {
            val pageColors = CouiPageDefaults.themeColors()

            CouiScaffoldPage(
                title = stringResource(R.string.ui_set_up_7debf9),
                onBack = onBack,
                overlay = {
                    val activeUpdate = availableUpdate ?: retainedUpdate
                    val p = updateProgress
                    val fraction = p?.takeIf { it.total > 0 }
                        ?.let { (it.downloaded.toFloat() / it.total.toFloat()).coerceIn(0f, 1f) }
                    io.github.suqi8.coui.kmp.overlay.OverlayProgressDialog(
                        show = availableUpdate != null,
                        progress = fraction ?: 0f,
                        title = stringResource(R.string.ui_update_available_title),
                        summary = activeUpdate?.let { update ->
                            val versionLine = stringResource(
                                R.string.ui_update_available_message, update.version, appVersionName,
                            )
                            val detail = when {
                                updateDownloadError != null -> "下载失败：$updateDownloadError"
                                fraction != null -> "正在下载 ${(fraction * 100).toInt()}%\n${(p!!.downloaded / 1048576)} / ${(p.total / 1048576)} MB"
                                updateDownloading -> "正在下载…\n${(p?.downloaded ?: 0L) / 1048576} MB"
                                else -> "点「立即更新」直接下载安装包，优先走 CNB 通道，失败回退 GitHub 镜像。"
                            }
                            "$versionLine\n$detail"
                        },
                        cancelAction = io.github.suqi8.coui.kmp.layout.DialogButtonBarAction(
                            text = if (updateDownloading) "取消下载" else "取消",
                            onClick = {
                                if (updateDownloading) cancelUpdateDownload() else availableUpdate = null
                            },
                        ),
                        onDismissRequest = {
                            if (updateDownloading) cancelUpdateDownload() else availableUpdate = null
                        },
                        onDismissFinished = { if (availableUpdate == null) retainedUpdate = null },
                    )
                },
            ) {
                // 设置页用的是 ColumnScope 版 CouiScaffoldPage（不支持 search 参数），
                // 搜索框自己放在页面顶部；有查询时只渲染命中项，点一下跳对应页面。
                CouiSettingsSearchField(
                    query = settingsQuery,
                    onQueryChange = { settingsQuery = it },
                    hint = stringResource(R.string.settings_search_hint),
                )
                if (settingsQuery.isNotBlank()) {
                    val resolved = { id: Int -> context.getString(id) }
                    val matched = SettingsSearchIndex.search(settingsQuery, resolved)
                    if (matched.isEmpty()) {
                        ListEmptyState(
                            title = context.getString(R.string.settings_search_empty),
                            summary = settingsQuery.trim(),
                        )
                    } else {
                        CouiPreferenceGroup(title = context.getString(R.string.settings_search_hint)) {
                            matched.forEach { entry ->
                                item {
                                    CouiPreference(
                                        title = context.getString(entry.titleRes),
                                        summary = context.getString(entry.groupRes),
                                        icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Search), SettingsIconColors.Blue) },
                                        onClick = {
                                            settingsQuery = ""
                                            when (val target = entry.route) {
                                                is SettingsSearchRoute.Navigate -> onNavigate(target.route)
                                                SettingsSearchRoute.CheckForUpdate -> checkForUpdate()
                                                SettingsSearchRoute.StarOnGitHub ->
                                                    openUrl("https://github.com/mariusarva/Fta")
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else {
                CouiPreferenceGroup(
                    title = stringResource(R.string.settings_group_model_chat),
                    collapsible = true,
                    collapsed = collapsedSettingsGroups.contains("model_chat"),
                    onToggleCollapse = { onToggleSettingsGroup("model_chat") },
                ) {
                    item {
                        CouiPreference(
                            title = stringResource(R.string.ui_model_provider_e8c7f5),
                            summary = providerSummary,
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.CloudFill), SettingsIconColors.Blue) },
                            onClick = { onNavigate(AppRoute.ModelProviders) },
                        )
                    }
                    item {
                        SwitchPref(
                            context = context,
                            prefs = agentPrefs,
                            title = stringResource(R.string.ui_deep_thinking_enabled_by_default_c032d6),
                            key = Prefs.Keys.AGENT_THINKING_ENABLED,
                            icon = rememberSymbolVector(MiuixIcons.Symbol.Ai),
                            iconTint = SettingsIconColors.Blue,
                        )
                    }
                    if (effortOptions.size > 1) {
                        item {
                            CouiDropdownPreference(
                                title = defaultEffortTitle,
                                items = effortLabels,
                                selectedIndex = selectedEffortIndex,
                                onSelectedIndexChange = onDefaultEffortSelect,
                                icon = {
                                    CouiSettingsIcon(
                                        icon = rememberSymbolVector(MiuixIcons.Symbol.Tune),
                                        tint = SettingsIconColors.Blue,
                                        enabled = defaultEffortEnabled,
                                    )
                                },
                                enabled = defaultEffortEnabled,
                            )
                        }
                    } else {
                        item {
                            CouiPreference(
                                title = defaultEffortTitle,
                                summary = defaultEffortUnsupported,
                                icon = {
                                    CouiSettingsIcon(
                                        icon = rememberSymbolVector(MiuixIcons.Symbol.Tune),
                                        tint = SettingsIconColors.Blue,
                                        enabled = false,
                                    )
                                },
                                enabled = false,
                                showChevron = false,
                            )
                        }
                    }
                    item {
                        SwitchPref(
                            context = context,
                            prefs = agentPrefs,
                            title = stringResource(R.string.settings_auto_compaction),
                            key = Prefs.Keys.AGENT_AUTO_COMPACTION_ENABLED,
                            icon = rememberSymbolVector(MiuixIcons.Symbol.Layers),
                            iconTint = SettingsIconColors.Blue,
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.conversation_title_settings_title),
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Ai), SettingsIconColors.Blue) },
                            onClick = { onNavigate(AppRoute.ConversationTitleSettings) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = "提示词与工具边界",
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Edit), SettingsIconColors.Yellow) },
                            onClick = { onNavigate(AppRoute.PromptStudio) },
                        )
                    }
                }

                CouiPreferenceGroup(
                    title = stringResource(R.string.settings_group_capabilities),
                    collapsible = true,
                    collapsed = collapsedSettingsGroups.contains("capabilities"),
                    onToggleCollapse = { onToggleSettingsGroup("capabilities") },
                ) {
                    item {
                        CouiPreference(
                            title = stringResource(R.string.route_skills),
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.Contacts),
                                    SettingsIconColors.Green,
                                )
                            },
                            onClick = { onNavigate(AppRoute.Skills) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = "知识库",
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.Book),
                                    SettingsIconColors.Green,
                                )
                            },
                            onClick = { onNavigate(AppRoute.Knowledge) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = "主动助手",
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.Notifications),
                                    SettingsIconColors.Blue,
                                )
                            },
                            onClick = { onNavigate(AppRoute.ProactiveAssistant) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.route_mcp_servers),
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.MindMap),
                                    SettingsIconColors.Blue,
                                )
                            },
                            onClick = { onNavigate(AppRoute.McpServers) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.ui_misc_route_subagents),
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.SharedMembers), SettingsIconColors.Blue) },
                            onClick = { onNavigate(AppRoute.Subagents) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.route_scheduled_tasks),
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.Schedule),
                                    SettingsIconColors.Blue,
                                )
                            },
                            onClick = { onNavigate(AppRoute.ScheduledTasks) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.ui_memory_b55ff5),
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.Book),
                                    SettingsIconColors.Orange,
                                )
                            },
                            onClick = { onNavigate(AppRoute.Memory) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.conversation_dock_characters),
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.Contacts),
                                    SettingsIconColors.Orange,
                                )
                            },
                            onClick = { onNavigate(AppRoute.Characters) },
                        )
                    }
                }

                CouiPreferenceGroup(
                    title = stringResource(R.string.settings_group_tools_exec),
                    collapsible = true,
                    collapsed = collapsedSettingsGroups.contains("tools"),
                    onToggleCollapse = { onToggleSettingsGroup("tools") },
                ) {
                    item {
                        CouiPreference(
                            title = stringResource(R.string.settings_tools_list),
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.DigitalStatistics), SettingsIconColors.Green) },
                            onClick = { onNavigate(AppRoute.Tools) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.web_tools_settings_title),
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn),
                                    SettingsIconColors.Blue,
                                )
                            },
                            onClick = { onNavigate(AppRoute.WebToolsSettings) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.connector_center_title),
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn),
                                    SettingsIconColors.Blue,
                                )
                            },
                            onClick = { onNavigate(AppRoute.ConnectorCenter) },
                        )
                    }
                    item {
                        val imageGenSettings by remember { ImageGenSettingsRepository.settingsFlow() }
                            .collectAsState(initial = ImageGenSettings())
                        CouiPreference(
                            title = stringResource(R.string.image_gen_settings_title),
                            value = if (imageGenSettings.enabled) imageGenSettings.backend.shortName() else stringResource(R.string.ui_misc_not_enabled),
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.Image),
                                    SettingsIconColors.Orange,
                                )
                            },
                            onClick = { onNavigate(AppRoute.ImageGenSettings) },
                        )
                    }
                    item {
                        SwitchPref(
                            context = context,
                            prefs = agentPrefs,
                            title = stringResource(R.string.settings_virtual_display_title),
                            key = Prefs.Keys.AGENT_VIRTUAL_DISPLAY_ENABLED,
                            icon = rememberSymbolVector(MiuixIcons.Symbol.Layers),
                            iconTint = SettingsIconColors.Blue,
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.ui_linux_tool_environment_314d22),
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.Store),
                                    SettingsIconColors.Orange,
                                )
                            },
                            onClick = { onNavigate(AppRoute.LinuxEnvironment) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.capability_enhancements),
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Security1), SettingsIconColors.Blue) },
                            onClick = { onNavigate(AppRoute.SystemEnhance) },
                        )
                    }
                }

                CouiPreferenceGroup(
                    title = stringResource(R.string.settings_group_permissions_alive),
                    collapsible = true,
                    collapsed = collapsedSettingsGroups.contains("permissions"),
                    onToggleCollapse = { onToggleSettingsGroup("permissions") },
                ) {
                    item {
                        CouiPreference(
                            title = stringResource(R.string.ui_floating_window_permissions_076b77),
                            value = stringResource(
                                if (overlayGranted) R.string.status_authorized else R.string.status_unauthorized,
                            ),
                            valueColor = if (overlayGranted) pageColors.summary else CouiTheme.colorScheme.error,
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Layers), SettingsIconColors.Blue) },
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
                    }
                    val accEnabled = accessibilityGranted || AgentAccessibilityService.isAvailable()
                    item {
                        CouiPreference(
                            title = stringResource(R.string.ui_accessibility_enhancement_tools_8fd257),
                            value = stringResource(
                                if (accEnabled) R.string.status_enabled else R.string.status_disabled,
                            ),
                            valueColor = if (accEnabled) pageColors.summary else pageColors.accent,
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.Talkback),
                                    SettingsIconColors.Blue,
                                )
                            },
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }
                            },
                        )
                    }
                    if (prefs != null || hasConnectedFramework) {
                        item {
                            CouiSwitchPreference(
                                title = stringResource(R.string.ui_enforce_accessibility_55e838),
                                checked = accessibilityProtectionEnabled,
                                onCheckedChange = onAccessibilityProtectionToggle,
                                icon = {
                                    CouiSettingsIcon(
                                        icon = rememberSymbolVector(MiuixIcons.Symbol.Security1),
                                        tint = SettingsIconColors.Blue,
                                        enabled = prefs != null && !accessibilityProtectionPending,
                                    )
                                },
                                enabled = prefs != null && !accessibilityProtectionPending,
                            )
                        }
                    }
                }

                CouiPreferenceGroup(
                    title = stringResource(R.string.settings_group_appearance),
                    collapsible = true,
                    collapsed = collapsedSettingsGroups.contains("appearance"),
                    onToggleCollapse = { onToggleSettingsGroup("appearance") },
                ) {
                    item {
                        CouiPreference(
                            title = stringResource(R.string.appearance_title),
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Theme), SettingsIconColors.Orange) },
                            onClick = { onNavigate(AppRoute.AppearanceSettings) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.token_usage_title),
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.DigitalStatistics), SettingsIconColors.Purple) },
                            onClick = { onNavigate(AppRoute.TokenUsage) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.app_icon_settings_title),
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Favorites), SettingsIconColors.Yellow) },
                            onClick = { onNavigate(AppRoute.AppIconSettings) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.speech_settings_title),
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Mic), SettingsIconColors.Blue) },
                            onClick = { onNavigate(AppRoute.SpeechSettings) },
                        )
                    }
                    item {
                        LanguagePreference(
                            iconTint = SettingsIconColors.Blue,
                            startAction = {
                                CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn), SettingsIconColors.Blue)
                            },
                        )
                    }
                    item {
                        SwitchPref(
                            context = context,
                            prefs = agentPrefs,
                            title = stringResource(R.string.settings_keep_screen_on),
                            key = Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED,
                            icon = rememberSymbolVector(MiuixIcons.Symbol.DisplayBrightness),
                            iconTint = SettingsIconColors.Orange,
                        )
                    }
                    item {
                        // 启动行为：新建对话 / 上次对话。
                        CouiDropdownPreference(
                            title = startupConversationTitle,
                            items = startupConversationLabels,
                            selectedIndex = startupConversationModes
                                .indexOf(startupConversationMode).coerceAtLeast(0),
                            onSelectedIndexChange = onStartupConversationModeSelect,
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.Messages),
                                    SettingsIconColors.Green,
                                )
                            },
                        )
                    }
                }

                CouiPreferenceGroup(
                    title = stringResource(R.string.settings_group_account_data),
                    collapsible = true,
                    collapsed = collapsedSettingsGroups.contains("account_data"),
                    onToggleCollapse = { onToggleSettingsGroup("account_data") },
                ) {
                    item {
                        CouiPreference(
                            title = "GitHub 账号",
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Profile), SettingsIconColors.Blue) },
                            onClick = { onNavigate(AppRoute.GitHubAccount) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.data_backup_title),
                            icon = {
                                CouiSettingsIcon(
                                    rememberSymbolVector(MiuixIcons.Symbol.File),
                                    SettingsIconColors.Blue,
                                )
                            },
                            onClick = { onNavigate(AppRoute.DataBackup) },
                        )
                    }
                }

                CouiPreferenceGroup(
                    title = stringResource(R.string.settings_group_diagnostics),
                    collapsible = true,
                    collapsed = collapsedSettingsGroups.contains("diagnostics"),
                    onToggleCollapse = { onToggleSettingsGroup("diagnostics") },
                ) {
                    item {
                        CouiPreference(
                            title = "功能自检",
                            summary = "逐项检查权限、Root、存储、数据库与日志",
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Ok), SettingsIconColors.Blue) },
                            onClick = { onNavigate(AppRoute.SelfCheck) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = "极致自动排查",
                            summary = "定时巡检，异常才提醒",
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Security1), SettingsIconColors.Orange) },
                            onClick = { onNavigate(AppRoute.DiagnosticsPatrol) },
                        )
                    }
                }

                CouiPreferenceGroup(
                    title = stringResource(R.string.ui_about_bed172),
                    collapsible = true,
                    collapsed = collapsedSettingsGroups.contains("about"),
                    onToggleCollapse = { onToggleSettingsGroup("about") },
                ) {
                    item {
                        CouiPreference(
                            title = stringResource(R.string.ui_about_version_title),
                            summary = appVersionSummary,
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Info), SettingsIconColors.Blue) },
                            showChevron = false,
                        )
                    }
                    item {
                        CouiSwitchPreference(
                            title = "自动检测更新",
                            summary = "启动时检查新版本（CNB 通道，不限次数）",
                            checked = autoUpdateEnabled,
                            onCheckedChange = onAutoUpdateToggle,
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.SystemUpdate), SettingsIconColors.Blue) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.ui_about_update_title),
                            summary = if (checkingUpdate) {
                                stringResource(R.string.ui_about_update_checking)
                            } else {
                                null
                            },
                            icon = {
                                CouiSettingsIcon(
                                    icon = rememberSymbolVector(MiuixIcons.Symbol.SystemUpdate),
                                    tint = SettingsIconColors.Green,
                                    enabled = !checkingUpdate,
                                )
                            },
                            enabled = !checkingUpdate,
                            onClick = checkForUpdate,
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.ui_about_github_star_title),
                            summary = stringResource(R.string.ui_about_github_star_hint),
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.HtmlViewer), SettingsIconColors.Blue) },
                            onClick = { openUrl("https://github.com/mariusarva/Fta") },
                        )
                    }
                }

                CouiPageBottomSpacer()
                }
            }
        }

        AppearanceUiStyle.MIUIX -> {
            MiuixScaffoldPage(
                title = stringResource(R.string.ui_set_up_7debf9),
                onBack = onBack,
                overlay = {
                    val activeUpdate = availableUpdate ?: retainedUpdate
                    GlassDialog(
                        show = availableUpdate != null,
                        backdrop = currentGlassOverlayBackdrop(),
                        title = stringResource(R.string.ui_update_available_title),
                        summary = activeUpdate?.let { update ->
                            stringResource(R.string.ui_update_available_message, update.version, appVersionName)
                        },
                        onDismissRequest = {
                            if (updateDownloading) {
                                cancelUpdateDownload()
                            } else {
                                availableUpdate = null
                            }
                        },
                        onDismissFinished = { if (availableUpdate == null) retainedUpdate = null },
                    ) {
                        val p = updateProgress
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
                        } else if (!updateDownloading) {
                            Spacer(Modifier.height(6.dp))
                        }
                        updateDownloadError?.let { message ->
                            Text(text = "下载失败：$message", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.error)
                        }
                        MiuixDialogActions(
                            confirmText = if (updateDownloading) "正在下载…" else stringResource(R.string.ui_update_go_download),
                            confirmEnabled = activeUpdate != null && !updateDownloading,
                            cancelText = if (updateDownloading) "取消下载" else "取消",
                            onCancel = {
                                if (updateDownloading) {
                                    cancelUpdateDownload()
                                } else {
                                    availableUpdate = null
                                }
                            },
                            onConfirm = {
                                val target = activeUpdate
                                if (target != null) startUpdateDownload(target)
                            },
                        )
                    }
                },
            ) {
                item(key = "settings_search") {
                    MiuixSettingsSearchBar(
                        query = settingsQuery,
                        onQueryChange = { settingsQuery = it },
                        hint = stringResource(R.string.settings_search_hint),
                    )
                }
                if (settingsQuery.isNotBlank()) {
                    // 搜索态只渲染命中项，点一下跳到对应页面。
                    val resolved = { id: Int -> context.getString(id) }
                    val matched = SettingsSearchIndex.search(settingsQuery, resolved)
                    if (matched.isEmpty()) {
                        item(key = "settings_search_empty") {
                            ListEmptyState(
                                title = context.getString(R.string.settings_search_empty),
                                summary = settingsQuery.trim(),
                            )
                        }
                    } else {
                        item(key = "settings_search_title") {
                            SmallTitle(context.getString(R.string.settings_search_hint))
                        }
                        item(key = "settings_search_results") {
                            SettingsGroupCard {
                                matched.forEach { entry ->
                                    ArrowPreference(
                                        title = context.getString(entry.titleRes),
                                        summary = context.getString(entry.groupRes),
                                        startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Search)) },
                                        onClick = {
                                            settingsQuery = ""
                                            when (val target = entry.route) {
                                                is SettingsSearchRoute.Navigate -> onNavigate(target.route)
                                                SettingsSearchRoute.CheckForUpdate -> checkForUpdate()
                                                SettingsSearchRoute.StarOnGitHub ->
                                                    openUrl("https://github.com/mariusarva/Fta")
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else {
                item(key = "section_model_chat_title") {
                    SettingsGroupHeaderMiuix(
                        title = stringResource(R.string.settings_group_model_chat),
                        collapsed = collapsedSettingsGroups.contains("model_chat"),
                        onToggle = { onToggleSettingsGroup("model_chat") },
                    )
                }
                if (!collapsedSettingsGroups.contains("model_chat")) {
                    item(key = "section_model_chat") {
                            SettingsGroupCard {
                            ArrowPreference(
                                title = stringResource(R.string.ui_model_provider_e8c7f5),
                                summary = providerSummary,
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.CloudFill)) },
                                onClick = { onNavigate(AppRoute.ModelProviders) },
                            )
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
                            SwitchPref(
                                context = context,
                                prefs = agentPrefs,
                                title = stringResource(R.string.settings_auto_compaction),
                                key = Prefs.Keys.AGENT_AUTO_COMPACTION_ENABLED,
                                icon = rememberSymbolVector(MiuixIcons.Symbol.Layers),
                                history = enhancementHistory,
                            )
                            ArrowPreference(
                                title = stringResource(R.string.conversation_title_settings_title),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Ai)) },
                                onClick = { onNavigate(AppRoute.ConversationTitleSettings) },
                            )
                            ArrowPreference(
                                title = "提示词与工具边界",
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Edit)) },
                                onClick = { onNavigate(AppRoute.PromptStudio) },
                            )
                            }
                    }
                }

                item(key = "section_capabilities_title") {
                    SettingsGroupHeaderMiuix(
                        title = stringResource(R.string.settings_group_capabilities),
                        collapsed = collapsedSettingsGroups.contains("capabilities"),
                        onToggle = { onToggleSettingsGroup("capabilities") },
                    )
                }
                if (!collapsedSettingsGroups.contains("capabilities")) {
                    item(key = "section_capabilities") {
                            SettingsGroupCard {
                            ArrowPreference(
                                title = stringResource(R.string.route_skills),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Contacts)) },
                                onClick = { onNavigate(AppRoute.Skills) },
                            )
                            ArrowPreference(
                                title = "知识库",
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Book)) },
                                onClick = { onNavigate(AppRoute.Knowledge) },
                            )
                            ArrowPreference(
                                title = "主动助手",
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Notifications)) },
                                onClick = { onNavigate(AppRoute.ProactiveAssistant) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.route_mcp_servers),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.MindMap)) },
                                onClick = { onNavigate(AppRoute.McpServers) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.ui_misc_route_subagents),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.SharedMembers)) },
                                onClick = { onNavigate(AppRoute.Subagents) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.route_scheduled_tasks),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Schedule)) },
                                onClick = { onNavigate(AppRoute.ScheduledTasks) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.ui_memory_b55ff5),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Book)) },
                                onClick = { onNavigate(AppRoute.Memory) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.conversation_dock_characters),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Contacts)) },
                                onClick = { onNavigate(AppRoute.Characters) },
                            )
                            }
                    }
                }

                item(key = "section_tools_title") {
                    SettingsGroupHeaderMiuix(
                        title = stringResource(R.string.settings_group_tools_exec),
                        collapsed = collapsedSettingsGroups.contains("tools"),
                        onToggle = { onToggleSettingsGroup("tools") },
                    )
                }
                if (!collapsedSettingsGroups.contains("tools")) {
                    item(key = "section_tools") {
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
                            val imageGenSettings by remember { ImageGenSettingsRepository.settingsFlow() }
                                .collectAsState(initial = ImageGenSettings())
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
                            SwitchPref(
                                context = context,
                                prefs = agentPrefs,
                                title = stringResource(R.string.settings_virtual_display_title),
                                key = Prefs.Keys.AGENT_VIRTUAL_DISPLAY_ENABLED,
                                icon = rememberSymbolVector(MiuixIcons.Symbol.Layers),
                                history = enhancementHistory,
                            )
                            ArrowPreference(
                                title = stringResource(R.string.ui_linux_tool_environment_314d22),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Store)) },
                                onClick = { onNavigate(AppRoute.LinuxEnvironment) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.capability_enhancements),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Security1)) },
                                onClick = { onNavigate(AppRoute.SystemEnhance) },
                            )
                            }
                    }
                }

                item(key = "section_permissions_title") {
                    SettingsGroupHeaderMiuix(
                        title = stringResource(R.string.settings_group_permissions_alive),
                        collapsed = collapsedSettingsGroups.contains("permissions"),
                        onToggle = { onToggleSettingsGroup("permissions") },
                    )
                }
                if (!collapsedSettingsGroups.contains("permissions")) {
                    item(key = "section_permissions") {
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
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Talkback)) },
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
                                            icon = rememberSymbolVector(MiuixIcons.Symbol.Security1),
                                            enabled = prefs != null && !accessibilityProtectionPending,
                                        )
                                    },
                                    enabled = prefs != null && !accessibilityProtectionPending,
                                )
                            }
                            }
                    }
                }

                item(key = "section_appearance_title") {
                    SettingsGroupHeaderMiuix(
                        title = stringResource(R.string.settings_group_appearance),
                        collapsed = collapsedSettingsGroups.contains("appearance"),
                        onToggle = { onToggleSettingsGroup("appearance") },
                    )
                }
                if (!collapsedSettingsGroups.contains("appearance")) {
                    item(key = "section_appearance") {
                            SettingsGroupCard {
                            ArrowPreference(
                                title = stringResource(R.string.appearance_title),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Theme)) },
                                onClick = { onNavigate(AppRoute.AppearanceSettings) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.token_usage_title),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.DigitalStatistics)) },
                                onClick = { onNavigate(AppRoute.TokenUsage) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.app_icon_settings_title),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Favorites)) },
                                onClick = { onNavigate(AppRoute.AppIconSettings) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.speech_settings_title),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Mic)) },
                                onClick = { onNavigate(AppRoute.SpeechSettings) },
                            )
                            LanguagePreference(
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn)) },
                            )
                            SwitchPref(
                                context = context,
                                prefs = agentPrefs,
                                title = stringResource(R.string.settings_keep_screen_on),
                                key = Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED,
                                icon = rememberSymbolVector(MiuixIcons.Symbol.DisplayBrightness),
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

                item(key = "section_account_data_title") {
                    SettingsGroupHeaderMiuix(
                        title = stringResource(R.string.settings_group_account_data),
                        collapsed = collapsedSettingsGroups.contains("account_data"),
                        onToggle = { onToggleSettingsGroup("account_data") },
                    )
                }
                if (!collapsedSettingsGroups.contains("account_data")) {
                    item(key = "section_account_data") {
                            SettingsGroupCard {
                            ArrowPreference(
                                title = "GitHub 账号",
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Profile)) },
                                onClick = { onNavigate(AppRoute.GitHubAccount) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.data_backup_title),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.File)) },
                                onClick = { onNavigate(AppRoute.DataBackup) },
                            )
                            }
                    }
                }

                item(key = "section_diagnostics_title") {
                    SettingsGroupHeaderMiuix(
                        title = stringResource(R.string.settings_group_diagnostics),
                        collapsed = collapsedSettingsGroups.contains("diagnostics"),
                        onToggle = { onToggleSettingsGroup("diagnostics") },
                    )
                }
                if (!collapsedSettingsGroups.contains("diagnostics")) {
                    item(key = "section_diagnostics") {
                            SettingsGroupCard {
                            ArrowPreference(
                                title = "功能自检",
                                summary = "逐项检查权限、Root、存储、数据库与日志",
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Ok)) },
                                onClick = { onNavigate(AppRoute.SelfCheck) },
                            )
                            ArrowPreference(
                                title = "极致自动排查",
                                summary = "定时巡检，异常才提醒",
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Security1)) },
                                onClick = { onNavigate(AppRoute.DiagnosticsPatrol) },
                            )
                            }
                    }
                }

                item(key = "section_about_title") {
                    SettingsGroupHeaderMiuix(
                        title = stringResource(R.string.ui_about_bed172),
                        collapsed = collapsedSettingsGroups.contains("about"),
                        onToggle = { onToggleSettingsGroup("about") },
                    )
                }
                if (!collapsedSettingsGroups.contains("about")) {
                    item(key = "section_about") {
                            SettingsGroupCard {
                            BasicComponent(
                                title = stringResource(R.string.ui_about_version_title),
                                summary = appVersionSummary,
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Info)) },
                            )
                            SwitchPreference(
                                title = "自动检测更新",
                                summary = "启动时检查新版本（CNB 通道，不限次数）",
                                checked = autoUpdateEnabled,
                                onCheckedChange = onAutoUpdateToggle,
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.SystemUpdate)) },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.ui_about_update_title),
                                summary = if (checkingUpdate) {
                                    stringResource(R.string.ui_about_update_checking)
                                } else {
                                    null
                                },
                                startAction = {
                                    SettingsIcon(
                                        icon = rememberSymbolVector(MiuixIcons.Symbol.SystemUpdate),
                                        enabled = !checkingUpdate,
                                    )
                                },
                                enabled = !checkingUpdate,
                                onClick = checkForUpdate,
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
            }
        }
    }
}

@Composable
private fun AssistantRoleStatus.displayValue(): String = when (owner) {
    DefaultAssistantOwner.ETA -> "Fta"
    DefaultAssistantOwner.GEMINI -> "Gemini"
    DefaultAssistantOwner.OTHER -> ownerLabel ?: stringResource(R.string.assistant_role_status_other)
    DefaultAssistantOwner.NONE -> stringResource(R.string.assistant_role_status_unset)
}

@Composable
private fun SwitchPref(
    context: Context,
    prefs: SharedPreferences?,
    title: String,
    summary: String? = null,
    key: String,
    icon: ImageVector,
    iconTint: Color = Color.Unspecified,
    history: EnhancementSettingsHistory = remember(context.applicationContext) {
        EnhancementSettingsHistory(context)
    },
) {
    val enabled = prefs != null
    val default = Prefs.Keys.BOOLEAN_DEFAULTS[key] ?: true
    var checked by remember(prefs, key) {
        mutableStateOf(prefs?.getBoolean(key, default) ?: history.checked(key, default))
    }
    DisposableEffect(prefs, key) {
        val targetPrefs = prefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, changedKey ->
            if (changedKey == key) {
                checked = changedPrefs.getBoolean(key, default)
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val onToggle: (Boolean) -> Unit = { value ->
        val targetPrefs = prefs
        if (targetPrefs != null) {
            if (putBooleanSync(targetPrefs, key, value)) {
                checked = value
                history.recordCommittedBoolean(key, value)
                if (key in Prefs.Keys.LOCAL_AGENT_KEYS) {
                    Prefs.reconcileAgentPreferences(EtaApp.serviceInstance)
                }
            } else {
                Toast.makeText(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> {
            CouiSwitchPreference(
                title = title,
                summary = summary,
                checked = checked,
                onCheckedChange = onToggle,
                icon = { CouiSettingsIcon(icon = icon, tint = iconTint, enabled = enabled) },
                enabled = enabled,
            )
        }
        AppearanceUiStyle.MIUIX -> {
            SwitchPreference(
                title = title,
                summary = summary,
                checked = checked,
                onCheckedChange = onToggle,
                startAction = {
                    SettingsIcon(icon = icon, enabled = enabled)
                },
                enabled = enabled,
            )
        }
    }
}

private fun putBooleanSync(
    prefs: SharedPreferences,
    key: String,
    value: Boolean,
): Boolean =
    runCatching { prefs.edit().putBoolean(key, value).commit() }.getOrDefault(false)

private fun putStringSync(
    prefs: SharedPreferences,
    key: String,
    value: String,
): Boolean =
    runCatching { prefs.edit().putString(key, value).commit() }.getOrDefault(false)

@Composable
private fun PowerAssistantTarget.displayName(): String =
    when (this) {
        PowerAssistantTarget.OEM -> stringResource(R.string.power_assistant_system_default)
        PowerAssistantTarget.GEMINI -> "Gemini"
        PowerAssistantTarget.ETA -> "Fta"
    }

private fun isAgentAccessibilityEnabled(context: Context): Boolean {
    val expected = ComponentName(
        context,
        AgentAccessibilityService::class.java,
    ).flattenToString()
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ).orEmpty()
    return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
}
