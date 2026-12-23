package io.github.mangi.eta.ui.app

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.DeviceLocationProvider
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.CrashReportStore
import io.github.mangi.eta.core.CrashReportSummary
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.data.repository.EtaModuleBackup
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.AppearanceSettingsScreen
import io.github.mangi.eta.ui.screens.settings.TokenPerformanceMonitorScreen
import io.github.mangi.eta.ui.screens.settings.TokenUsageScreen
import io.github.mangi.eta.ui.screens.settings.AppIconSettingsScreen
import io.github.mangi.eta.ui.IncomingShareRequest
import io.github.mangi.eta.ui.SettingsScreen
import io.github.mangi.eta.ui.components.CharacterAvatar
import io.github.mangi.eta.ui.components.ApprovalPromptHost
import io.github.mangi.eta.ui.components.ChatImagePreviewHost
import io.github.mangi.eta.ui.components.SafeUriHandlerHost
import io.github.mangi.eta.ui.components.LocalChatImagePreviewer
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.RoleplayChatUi
import io.github.mangi.eta.ui.components.coui.CouiConfirmDialog
import io.github.mangi.eta.ui.components.coui.CouiInputDialog
import io.github.mangi.eta.ui.components.coui.CouiNoticeDialog
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.model.AgentHomeAction
import io.github.mangi.eta.ui.model.AgentMemoryAction
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.AgentSkillsAction
import io.github.mangi.eta.ui.model.AgentSystemEnhanceAction
import io.github.mangi.eta.ui.model.AgentToolsAction
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.LOCAL_NETWORK_PERMISSION_ITEM_ID
import io.github.mangi.eta.ui.model.PermissionHealthAction
import io.github.mangi.eta.ui.model.PermissionStatusUi
import io.github.mangi.eta.ui.model.roleplayChatUi
import io.github.mangi.eta.ui.navigation.AgentNavigator
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.pages.providers.CommunityCatalogProviderScreen
import io.github.mangi.eta.ui.pages.providers.CommunityCatalogScreen
import io.github.mangi.eta.ui.pages.providers.ModelProviderDetailScreen
import io.github.mangi.eta.ui.pages.providers.ModelProviderListScreen
import io.github.mangi.eta.ui.screens.backup.DataBackupScreen
import io.github.mangi.eta.ui.screens.browser.AgentBrowserActivity
import io.github.mangi.eta.ui.screens.characters.CharacterDetailScreen
import io.github.mangi.eta.ui.screens.characters.CharacterEditorScreen
import io.github.mangi.eta.ui.screens.characters.CharacterLibraryScreen
import io.github.mangi.eta.ui.screens.characters.CharacterMemoryScreen
import io.github.mangi.eta.ui.screens.characters.CharacterPersonaScreen
import io.github.mangi.eta.ui.screens.projects.MoveToProjectSheet
import io.github.mangi.eta.ui.screens.projects.ProjectEditorSheet
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.ui.model.ProjectSummaryUi
import io.github.mangi.eta.ui.screens.enhance.SystemEnhanceScreen
import io.github.mangi.eta.ui.screens.github.GitHubAccountScreen
import io.github.mangi.eta.ui.screens.connectors.ConnectorCenterScreen
import io.github.mangi.eta.ui.screens.home.AgentHomeScreen
import io.github.mangi.eta.ui.screens.imagegen.ImageGenGalleryScreen
import io.github.mangi.eta.ui.screens.imagegen.ImageGenSettingsScreen
import io.github.mangi.eta.ui.screens.market.SkillMarketScreen
import io.github.mangi.eta.ui.screens.magpie.MagpieLogScreen
import io.github.mangi.eta.ui.screens.magpie.MagpieScreen
import io.github.mangi.eta.ui.screens.mcp.McpServerDetailScreen
import io.github.mangi.eta.ui.screens.mcp.McpServersScreen
import io.github.mangi.eta.ui.screens.memory.AgentMemoryScreen
import io.github.mangi.eta.ui.screens.permissions.PermissionHealthScreen
import io.github.mangi.eta.ui.screens.prompts.PromptEditorScreen
import io.github.mangi.eta.ui.screens.prompts.PromptEffectiveScreen
import io.github.mangi.eta.ui.screens.prompts.PromptIntegrityScreen
import io.github.mangi.eta.ui.screens.knowledge.KnowledgeScreen
import io.github.mangi.eta.ui.screens.proactive.ProactiveAssistantScreen
import io.github.mangi.eta.ui.screens.prompts.PromptInjectionScreen
import io.github.mangi.eta.ui.screens.prompts.PromptPresetsScreen
import io.github.mangi.eta.ui.screens.prompts.PromptSnapshotDetailScreen
import io.github.mangi.eta.ui.screens.prompts.PromptSnapshotsScreen
import io.github.mangi.eta.ui.screens.prompts.PromptStudioScreen
import io.github.mangi.eta.ui.screens.prompts.PromptToolGroupsScreen
import io.github.mangi.eta.ui.screens.prompts.PromptToolsScreen
import io.github.mangi.eta.ui.screens.prompts.PromptVersionsScreen
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTaskDetailScreen
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTaskEditorScreen
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTasksScreen
import io.github.mangi.eta.ui.screens.selfcheck.DiagnosticsPatrolScreen
import io.github.mangi.eta.ui.screens.selfcheck.FeatureSelfCheckScreen
import io.github.mangi.eta.ui.screens.settings.AssistantOverlaySettingsScreen
import io.github.mangi.eta.ui.screens.settings.ConversationTitleSettingsScreen
import io.github.mangi.eta.ui.screens.skills.AgentSkillsScreen
import io.github.mangi.eta.ui.screens.subagent.SubagentSettingsScreen
import io.github.mangi.eta.ui.screens.terminal.LinuxEnvironmentScreen
import io.github.mangi.eta.ui.screens.terminal.LinuxFilesScreen
import io.github.mangi.eta.ui.screens.terminal.SharedFoldersScreen
import io.github.mangi.eta.ui.screens.terminal.TerminalEntryScreen
import io.github.mangi.eta.ui.screens.terminal.WorkspaceScreen
import io.github.mangi.eta.ui.screens.tools.AgentToolsScreen
import io.github.mangi.eta.ui.screens.tools.WebToolsSettingsScreen
import io.github.mangi.eta.ui.screens.voice.SpeechOssScreen
import io.github.mangi.eta.ui.screens.voice.SpeechRecognitionScreen
import io.github.mangi.eta.ui.screens.voice.SpeechSettingsScreen
import io.github.mangi.eta.ui.screens.voice.SpeechSynthesisScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.Messages
import io.github.mangi.eta.ui.screens.mcp.McpServerCallsScreen
import io.github.mangi.eta.ui.screens.mcp.McpServerHostScreen

/**
 * Agent App 根组件：持有本地导航栈，并把 Screen actions 交给 [AgentAppState]。
 */
@Composable
fun AgentAppRoot(
    assistantConversationKey: String? = null,
    requestedConversationId: String? = null,
    onRequestedConversationOpened: () -> Unit = {},
    requestedArchivedConversation: ArchivedConversationRequest? = null,
    onArchivedConversationOpened: () -> Unit = {},
    requestedScheduledTaskId: String? = null,
    onScheduledTaskOpened: () -> Unit = {},
    sharedContent: IncomingShareRequest? = null,
    onSharedContentAccepted: () -> Unit = {},
    openSpeechSettings: Boolean = false,
    openTerminal: Boolean = false,
    openMcpServerHost: Boolean = false,
    onTerminalOpened: () -> Unit = {},
    onSpeechSettingsOpened: () -> Unit = {},
    onMcpServerHostOpened: () -> Unit = {},
    onAssistantConversationOpened: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val uiScope = rememberCoroutineScope()
    val backStack = rememberNavBackStack<AppRoute>(AppRoute.Home)
    LaunchedEffect(openSpeechSettings) {
        if (openSpeechSettings) {
            if (backStack.lastOrNull() != AppRoute.SpeechSettings) backStack.add(AppRoute.SpeechSettings)
            onSpeechSettingsOpened()
        }
    }
    LaunchedEffect(openMcpServerHost) {
        if (openMcpServerHost) {
            if (backStack.lastOrNull() != AppRoute.McpServerHost) backStack.add(AppRoute.McpServerHost)
            onMcpServerHostOpened()
        }
    }
    LaunchedEffect(openTerminal) {
        if (openTerminal) {
            if (backStack.lastOrNull() != AppRoute.Terminal) backStack.add(AppRoute.Terminal)
            onTerminalOpened()
        }
    }
    val navigator = remember(backStack) { AgentNavigator(backStack) }
    var navigationResetKey by rememberSaveable { mutableIntStateOf(0) }
    val appViewModel = viewModel<AgentAppViewModel>(factory = AgentAppViewModel.Factory)
    val agentState = appViewModel.state
    // 崩溃自救：上次异常退出留下的未读报告，进 App 后提示一次（复制 / 分享 / 知道了）。
    var unreadCrash by remember { mutableStateOf<CrashReportSummary?>(null) }
    var retainedCrash by remember { mutableStateOf<CrashReportSummary?>(null) }
    if (unreadCrash != null) retainedCrash = unreadCrash
    LaunchedEffect(Unit) {
        unreadCrash = withContext(Dispatchers.IO) { CrashReportStore.peekUnreadCrash(context) }
    }
    LaunchedEffect(backStack.lastOrNull()) {
        backStack.lastOrNull()?.let { route ->
            CrashReportStore.recordRoute(route::class.simpleName.orEmpty())
        }
    }
    val skills = appViewModel.skills
    val skillMarketStore = remember(context) { SkillMarketStore(context, uiScope) }
    val memory = appViewModel.memory
    val permissionHealth = appViewModel.permissionHealth
    val configuration = LocalConfiguration.current
    val toolsState = remember(configuration) { buildToolsState(context) }
    val characterStore = viewModel<CharacterLibraryViewModel>().store
    val communityCatalogStore = viewModel<CommunityCatalogViewModel>().store
    val requestExecutionNotifications = rememberExecutionNotificationRequest()
    val requestLocalNetworkPermission = rememberLocalNetworkPermissionRequest(permissionHealth::refreshPermissionHealth)
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionHealth.refreshPermissionHealth()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                RootAccess.refresh(context)
                permissionHealth.refreshPermissionHealth()
                agentState.refreshRuntimeResults()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var conversationPaneOpen by rememberSaveable { mutableStateOf(false) }
    var conversationRenameTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    var projectEditorVisible by remember { mutableStateOf(false) }
    var projectEditorTarget by remember { mutableStateOf<Project?>(null) }
    var moveToProjectTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    var conversationDeleteTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    // 「用角色新建对话」：侧栏顶栏按钮触发，这里拉一次角色列表再弹选择框。
    var showNewChatChoice by remember { mutableStateOf(false) }
    var rememberNewChatChoice by remember { mutableStateOf(true) }
    var showCharacterPicker by remember { mutableStateOf(false) }
    var newChatModeState by remember { mutableStateOf(Prefs.newChatMode()) }
    var characterOptions by remember { mutableStateOf<List<io.github.mangi.eta.agent.roleplay.CharacterProfile>>(emptyList()) }
    var characterPickerLoading by remember { mutableStateOf(false) }
    var characterPickerError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(showCharacterPicker) {
        if (!showCharacterPicker) return@LaunchedEffect
        characterPickerLoading = true
        characterPickerError = null
        characterOptions = runCatching {
            io.github.mangi.eta.data.repository.CharacterRepository.list()
        }.onFailure { error ->
            // 以前这里直接 getOrDefault，读取失败与「真的没有角色」都显示空态，无法区分。
            characterPickerError = error.javaClass.simpleName + ": " + (error.message ?: "")
            AndroidAgentLogger.warn("character picker load_failed type=" + error.javaClass.simpleName)
        }.getOrDefault(emptyList())
        characterPickerLoading = false
        AndroidAgentLogger.info("character picker opened: count=" + characterOptions.size)
    }
    var conversationExportTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    // 顶栏「已选角色」胶囊要显示头像；从角色列表里取。启动时若已有选中的角色，
    // 这里补读一次列表（弹窗还没打开过时列表是空的），避免胶囊只显示名字没有头像。
    LaunchedEffect(agentState.characterForNewChat) {
        if (agentState.characterForNewChat == null || characterOptions.isNotEmpty()) return@LaunchedEffect
        characterOptions = runCatching {
            io.github.mangi.eta.data.repository.CharacterRepository.list()
        }.getOrDefault(emptyList())
    }
    val selectedCharacterAvatar = remember(agentState.characterForNewChat, characterOptions) {
        agentState.characterForNewChat?.first?.let { id ->
            characterOptions.firstOrNull { it.id == id }?.avatarPath
        }
    }
    var messageDeleteTarget by remember { mutableStateOf<MessageMutationTarget?>(null) }
    var messageRegenerateTarget by remember { mutableStateOf<MessageMutationTarget?>(null) }
    val conversationExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val target = conversationExportTarget
        conversationExportTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        uiScope.launch {
            try {
                val markdown = agentState.exportConversationMarkdown(target.id)
                    ?: error(resources.getString(R.string.conversation_export_failed))
                val output = context.contentResolver.openOutputStream(uri)
                    ?: error(resources.getString(R.string.conversation_export_failed))
                withContext(Dispatchers.IO) {
                    output.use { it.write(markdown.toByteArray(Charsets.UTF_8)) }
                }
                Toast.makeText(
                    context,
                    resources.getString(R.string.conversation_exported),
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                Toast.makeText(
                    context,
                    resources.getString(R.string.conversation_export_failed),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    LaunchedEffect(requestedConversationId) {
        val conversationId = requestedConversationId ?: return@LaunchedEffect
        agentState.selectConversation(conversationId)
        conversationPaneOpen = false
        navigator.popToHome()
        onRequestedConversationOpened()
    }

    LaunchedEffect(requestedArchivedConversation) {
        val request = requestedArchivedConversation ?: return@LaunchedEffect
        // 外部入口的结果要先导入归档才有会话；找不到时停在当前界面，不切到无关的会话。
        if (agentState.openArchivedConversation(request.source, request.conversationKey)) {
            conversationPaneOpen = false
            navigator.popToHome()
        }
        onArchivedConversationOpened()
    }

    LaunchedEffect(requestedScheduledTaskId) {
        val taskId = requestedScheduledTaskId ?: return@LaunchedEffect
        conversationPaneOpen = false
        navigator.push(AppRoute.ScheduledTaskDetail(taskId))
        onScheduledTaskOpened()
    }

    LaunchedEffect(assistantConversationKey) {
        val conversationKey = assistantConversationKey ?: return@LaunchedEffect
        val opened = agentState.openAssistantConversation(conversationKey)
        if (opened) {
            conversationPaneOpen = false
            // 接管落到主聊天舞台：与主界面同一页面、同一侧边对话列表，不再开独立对话页。
            navigator.popToHome()
        }
        onAssistantConversationOpened(opened)
    }

    LaunchedEffect(sharedContent) {
        val request = sharedContent ?: return@LaunchedEffect
        focusManager.clearFocus()
        conversationPaneOpen = false
        if (backStack.lastOrNull() != AppRoute.Home) {
            navigator.popToHome()
            navigationResetKey++
        }
        agentState.acceptSharedContent(request)
        onSharedContentAccepted()
    }

    fun pushRoute(
        route: AppRoute,
        restoreConversationPaneOnBack: Boolean = conversationPaneOpen,
    ) {
        conversationPaneOpen = restoreConversationPaneOnBack
        navigator.push(route)
    }

    fun popRoute() {
        if (!navigator.pop()) {
            (context as? Activity)?.finish()
        }
    }

    fun selectConversation(conversationId: String) {
        focusManager.clearFocus()
        agentState.selectConversation(conversationId)
        navigator.popToHome()
        conversationPaneOpen = false
    }

    /** 弹窗里选「带角色」：有已选角色就用它，否则走角色选择弹窗。 */
    fun createConversationWithCharacter() {
        showNewChatChoice = false
        val bound = agentState.characterForNewChat
        if (bound != null) {
            agentState.newConversationWithCharacter(
                bound.first,
                projectId = agentState.currentConversationProject?.id,
            )
            navigator.popToHome()
            conversationPaneOpen = false
        } else {
            showCharacterPicker = true
        }
    }

    /** 弹窗里选「不带角色」：纯聊天会话，不套任何角色卡。 */
    fun createConversationWithoutCharacter() {
        showNewChatChoice = false
        agentState.createConversationWithoutCharacter()
        navigator.popToHome()
        conversationPaneOpen = false
    }

    fun createConversation() {
        focusManager.clearFocus()
        // 冷启动时 characterOptions 恒为空，不能用它判断角色库是否为空；
        // 是否弹窗只看已记住的默认方式，未记住时照旧弹窗询问。
        when (Prefs.newChatMode()) {
            "character" -> {
                // 旧值兼容：character 等同「直接开始」，带不带角色由角色区唯一决定
                if (agentState.characterForNewChat != null) {
                    createConversationWithCharacter()
                } else {
                    createConversationWithoutCharacter()
                }
                return
            }
            "plain" -> {
                // 旧值兼容：plain 语义就是不带角色
                createConversationWithoutCharacter()
                return
            }
            "direct" -> {
                // 直接开始：按角色区当前选择分流
                if (agentState.characterForNewChat != null) {
                    createConversationWithCharacter()
                } else {
                    createConversationWithoutCharacter()
                }
                return
            }
            else -> showNewChatChoice = true
        }
    }

    fun openConversationBrowser() {
        focusManager.clearFocus()
        val sessionKey = agentState.conversationPaneState.selectedConversationId
            ?: BrowserSessionRegistry.MANUAL_SESSION_KEY
        context.startActivity(AgentBrowserActivity.createIntent(context, sessionKey))
    }

    @Composable
    fun RoutedShell(
        route: AppRoute,
        applyShellPadding: Boolean = true,
        content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
    ) {
        val isHome = route is AppRoute.Home
        val hasPermissionAttention = permissionHealth.permissionHealthState.items.any { item ->
            item.id in CorePermissionAttentionIds &&
                (item.status == PermissionStatusUi.Missing || item.status == PermissionStatusUi.Warning)
        }
        AgentAppShell(
            currentRoute = route,
            isCurrentRoute = backStack.lastOrNull() == route,
            conversationPaneState = agentState.conversationPaneState,
            isConversationPaneOpen = conversationPaneOpen,
            homePageIndex = agentState.chatPage,
            onBack = { popRoute() },
            onOpenConversationPane = { conversationPaneOpen = true },
            onDismissConversationPane = { conversationPaneOpen = false },
            onSearchConversations = { query -> agentState.updateSearchQuery(query) },
            onNewConversation = { createConversation() },
            onNewChatOnlyConversation = { agentState.createChatOnlyConversation() },
            onOpenTerminal = { pushRoute(AppRoute.Terminal) },
            onOpenBrowser = { openConversationBrowser() },
            onDeleteCurrentConversation = {
                agentState.conversationPaneState.selectedConversationId?.let { id ->
                    val summary = agentState.conversationPaneState.conversations
                        .firstOrNull { it.id == id }
                        ?: ConversationSummaryUi(
                            id = id,
                            title = agentState.currentConversationTitle.orEmpty(),
                            preview = "",
                            timeLabel = "",
                            mode = ConversationModeUi.Chat,
                            isActiveRun = agentState.homeState.isStreaming,
                        )
                    conversationDeleteTarget = summary
                }
            },
            onSelectConversation = { conversationId -> selectConversation(conversationId) },
            onConversationTogglePin = { conversation ->
                agentState.toggleConversationPin(conversation.id)
            },
            onConversationRename = { conversation ->
                conversationRenameTarget = conversation
            },
            onConversationExport = { conversation ->
                conversationExportTarget = conversation
                conversationExportLauncher.launch(
                    ConversationMarkdownExporter.defaultFileName(
                        title = conversation.title.ifBlank { conversation.preview },
                        fallback = resources.getString(R.string.conversation_export_default_name),
                    ),
                )
            },
            onConversationDelete = { conversation ->
                conversationDeleteTarget = conversation
            },
            onOpenPromptStudio = { pushRoute(AppRoute.PromptStudio) },
            onOpenSkills = { pushRoute(AppRoute.Skills) },
            onOpenScheduledTasks = { pushRoute(AppRoute.ScheduledTasks) },
            onFilterCategory = { agentState.setConversationCategoryFilter(it) },
            onCreateCategory = { agentState.createConversationCategory(it) },
            onRenameCategory = { id, name -> agentState.renameConversationCategory(id, name) },
            onDeleteCategory = { agentState.deleteConversationCategory(it) },
            onMoveCategory = { id, delta -> agentState.moveConversationCategory(id, delta) },
            onDeleteConversations = { ids -> agentState.deleteConversations(ids) },
            onMoveConversationsToCategory = { ids, categoryId ->
                agentState.moveConversationsToCategory(ids, categoryId)
            },
            onNewConversationInCategory = { categoryId -> agentState.createConversationInCategory(categoryId) },
            onCreateProject = {
                projectEditorTarget = null
                projectEditorVisible = true
            },
            onProjectNewConversation = { projectId -> agentState.createConversation(projectId) },
            onProjectEdit = { projectId ->
                projectEditorTarget = agentState.projects.firstOrNull { it.id == projectId }
                projectEditorVisible = projectEditorTarget != null
            },
            onProjectDelete = { projectId -> agentState.deleteProject(projectId) },
            onProjectMove = { projectId, delta -> agentState.moveProject(projectId, delta) },
            onConversationMoveToProject = { conversation -> moveToProjectTarget = conversation },
            onConversationRemoveFromProject = { conversation ->
                agentState.moveConversationsToProject(listOf(conversation.id), null)
            },
            onOpenSettingsRoute = { route -> pushRoute(route) },
            onOpenMemory = { pushRoute(AppRoute.Memory) },
            onOpenMcpServers = { pushRoute(AppRoute.McpServers) },
            onOpenCharacters = { pushRoute(AppRoute.Characters) },
            onPickCharacterForNewConversation = {
                AndroidAgentLogger.info("character picker requested")
                showCharacterPicker = true
            },
            selectedCharacter = agentState.characterForNewChat?.let { bound ->
                RoleplayChatUi(
                    characterName = bound.second,
                    avatarPath = selectedCharacterAvatar,
                    userName = "",
                )
            },
            onOpenPermissions = { pushRoute(AppRoute.Permissions) },
            onOpenSettings = { pushRoute(AppRoute.Settings) },
            onOpenModelProviders = { pushRoute(AppRoute.ModelProviders) },
            homeTitle = if (isHome) agentState.currentConversationTitle else null,
            homeCharacter = if (isHome) agentState.homeState.roleplayChatUi() else null,
            homeModelPickerState = if (isHome) agentState.modelPickerState else null,
            isHomeStreaming = isHome && agentState.homeState.isStreaming,
            hasPermissionAttention = isHome && hasPermissionAttention,
            onHomeModelSelected = agentState::selectModel,
            onOpenCharacter = {
                agentState.homeState.roleplay?.let { pushRoute(AppRoute.CharacterDetail(it.characterId)) }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (applyShellPadding) Modifier.padding(padding) else Modifier)
            ) {
                content(padding)
            }
        }
    }

    val swipeBackDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
        NavSwipeDirection.RightToLeft
    } else {
        NavSwipeDirection.LeftToRight
    }
    SafeUriHandlerHost {
    ApprovalPromptHost()
    ChatImagePreviewHost {
        val previewer = LocalChatImagePreviewer.current
        val activeRoute = backStack.lastOrNull()
        LaunchedEffect(activeRoute, navigationResetKey) {
            if (previewer?.request != null) {
                previewer.closeImmediately()
            }
        }
        key(navigationResetKey) {
            val activeSwipeDismiss = LocalAppearanceSettings.current.swipeDismissEnabled
                .let { enabled -> swipeBackDirection.takeIf { enabled } }
            NavDisplay(
                backStack = backStack,
                onBack = { popRoute() },
                effects = NavDisplayEffects(
                    cornerClipRadius = rememberNavSystemCornerRadius(),
                ),
            ) {
                    entry<AppRoute.Home>(swipeDismiss = activeSwipeDismiss) {
                        RoutedShell(route = AppRoute.Home, applyShellPadding = false) { shellPadding ->
                            AgentHomeScreen(
                                state = agentState.homeState,
                                modelPickerState = agentState.modelPickerState,
                                appState = agentState,
                                onNewChatOnlyConversation = { agentState.createChatOnlyConversation() },
                                onRestoreConversation = { id -> agentState.selectConversation(id) },
                                onOpenConversationPane = { conversationPaneOpen = true },
                                onOpenTokenUsage = { pushRoute(AppRoute.TokenUsage) },
                                currentPage = agentState.chatPage,
                                onPageChanged = { agentState.selectChatPage(it) },
                                isBranching = agentState.isBranchingCurrentConversation,
                                conversationKey = agentState.conversationPaneState.selectedConversationId,
                                topInset = shellPadding.calculateTopPadding(),
                                onAction = { action ->
                                    when (action) {
                                        is AgentHomeAction.ReasoningEffortChanged ->
                                            agentState.updateReasoningEffort(action.effort)
                                        AgentHomeAction.CompactContext -> agentState.compactCurrentContext()
                                        AgentHomeAction.LoadEarlierMessages -> agentState.loadEarlierMessages()
                                        is AgentHomeAction.HistoryViewportChanged -> agentState.updateHistoryViewport(action.atLatest)
                                        AgentHomeAction.RetryConversationLoad -> agentState.retryConversationLoad()
                                        is AgentHomeAction.ModelSelected -> agentState.selectModel(action.modelId)
                                        is AgentHomeAction.SubmitMessage -> { requestExecutionNotifications(); agentState.sendCurrentMessage(action.text) }
                                        is AgentHomeAction.InterruptAndSubmitMessage -> { requestExecutionNotifications(); agentState.interruptAndSendCurrentMessage(action.text) }
                                        is AgentHomeAction.SteerQueuedMessage -> { requestExecutionNotifications(); agentState.steerQueuedMessage(action.id) }
                                        is AgentHomeAction.RecallQueuedMessage -> agentState.recallQueuedMessage(action.id, action.currentDraftText)
                                        is AgentHomeAction.RemoveQueuedMessage -> agentState.removeQueuedMessage(action.id)
                                        AgentHomeAction.StopRun -> agentState.stopCurrentRun()
                                        AgentHomeAction.PauseRun -> agentState.pauseCurrentRun()
                                        AgentHomeAction.ResumeRun -> agentState.resumeCurrentRun()
                                        AgentHomeAction.InjectIntoRun -> agentState.injectIntoRun()
                                        is AgentHomeAction.ImageAttached -> agentState.attachImage(action.uri)
                                        is AgentHomeAction.RemoveImage -> agentState.removePendingImage(action.id)
                                        is AgentHomeAction.FilesAttached -> agentState.attachFiles(action.uris)
                                        is AgentHomeAction.FolderAttached -> agentState.attachFolder(action.uri)
                                        is AgentHomeAction.FilePathAttached -> agentState.attachFilePath(action.path)
                                        is AgentHomeAction.RemoveFileReference ->
                                            agentState.removePendingFileReference(action.id)
                                        is AgentHomeAction.EditMessage -> agentState.beginMessageEdit(action.id)
                                        AgentHomeAction.CancelMessageEdit -> agentState.cancelMessageEdit()
                                        is AgentHomeAction.DeleteMessage -> {
                                            agentState.messageRevisionImpact(action.id)?.let { impact ->
                                                messageDeleteTarget = MessageMutationTarget(action.id, impact.laterTurnCount)
                                            }
                                        }
                                        is AgentHomeAction.RegenerateMessage -> {
                                            val impact = agentState.messageRevisionImpact(action.id)
                                            val isRoleplayRewrite = agentState.homeState.roleplay != null &&
                                                agentState.homeState.messages.any { it.id == action.id && it is AgentMessageUi }
                                            if (isRoleplayRewrite || impact?.laterTurnCount == 0) {
                                                agentState.regenerateMessage(action.id)
                                            } else if (impact != null) {
                                                messageRegenerateTarget = MessageMutationTarget(action.id, impact.laterTurnCount)
                                            }
                                        }
                                        is AgentHomeAction.BranchConversation ->
                                            agentState.branchConversation(action.conversationId, action.messageId)
                                        is AgentHomeAction.SelectReplyCandidate -> agentState.selectReplyCandidate(action.id, action.index)
                                        AgentHomeAction.OpenTools -> pushRoute(AppRoute.Tools)
                                        AgentHomeAction.OpenSkills -> pushRoute(AppRoute.Skills)
                                        AgentHomeAction.OpenPermissions -> pushRoute(AppRoute.Permissions)
                                        AgentHomeAction.OpenSystemEnhance -> pushRoute(AppRoute.SystemEnhance)
                                        AgentHomeAction.OpenSettings -> pushRoute(AppRoute.Settings)
                                        AgentHomeAction.OpenBrowser -> openConversationBrowser()
                                        AgentHomeAction.ExpandRunTrace -> Unit
                                    }
                                },
                                isLoadingConversation = agentState.isLoadingConversation,
                                conversationLoadFailed = agentState.conversationLoadFailed,
                                historyLoadState = agentState.historyLoadState,
                                isDrawerOpen = conversationPaneOpen,
                            )
                        }
                    }
                    entry<AppRoute.Browser> { route ->
                        // 保留已保存路由的恢复入口；新打开操作直接进入原生浏览器窗口。
                        LaunchedEffect(route) {
                            context.startActivity(AgentBrowserActivity.createIntent(context, route.sessionKey))
                            backStack.remove(route)
                            if (backStack.isEmpty()) backStack.add(AppRoute.Home)
                        }
                    }
                    entry<AppRoute.Terminal>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) { requestExecutionNotifications() }
                        RoutedShell(route = AppRoute.Terminal) {
                            TerminalEntryScreen(
                                terminalStore = appViewModel.terminalStore,
                                consoleStore = appViewModel.consoleStore,
                                onOpenEnvironment = { pushRoute(AppRoute.LinuxEnvironment) },
                            )
                        }
                    }
                    entry<AppRoute.Tools>(swipeDismiss = activeSwipeDismiss) {
                        AgentToolsScreen(
                            state = toolsState,
                            onAction = { action ->
                                when (action) {
                                    AgentToolsAction.NavigateBack -> popRoute()
                                    AgentToolsAction.OpenBrowser -> openConversationBrowser()
                                    AgentToolsAction.OpenWebToolsSettings -> pushRoute(AppRoute.WebToolsSettings)
                                    AgentToolsAction.OpenImageGenSettings -> pushRoute(AppRoute.ImageGenSettings)
                                    AgentToolsAction.OpenEnhancements -> pushRoute(AppRoute.SystemEnhance)
                                    AgentToolsAction.OpenPermissions -> pushRoute(AppRoute.Permissions)
                                }
                            },
                        )
                    }
                    entry<AppRoute.WebToolsSettings>(swipeDismiss = activeSwipeDismiss) {
                        WebToolsSettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.ConnectorCenter>(swipeDismiss = activeSwipeDismiss) {
                        ConnectorCenterScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.ImageGenSettings>(swipeDismiss = activeSwipeDismiss) {
                        ImageGenSettingsScreen(
                            onBack = ::popRoute,
                            onOpenGallery = { pushRoute(AppRoute.ImageGenGallery) },
                        )
                    }
                    entry<AppRoute.ImageGenGallery>(swipeDismiss = activeSwipeDismiss) {
                        ImageGenGalleryScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.Subagents>(swipeDismiss = activeSwipeDismiss) {
                        SubagentSettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.GitHubAccount>(swipeDismiss = activeSwipeDismiss) {
                        GitHubAccountScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.PromptPresets>(swipeDismiss = activeSwipeDismiss) {
                        PromptPresetsScreen(
                            onBack = ::popRoute,
                            onEditPreset = { pushRoute(AppRoute.PromptPresetEditor(it)) },
                        )
                    }
                    entry<AppRoute.PromptStudio>(swipeDismiss = activeSwipeDismiss) {
                        PromptStudioScreen(onBack = ::popRoute, onNavigate = { pushRoute(it) })
                    }
                    entry<AppRoute.PromptEditor>(swipeDismiss = activeSwipeDismiss) {
                        PromptEditorScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.PromptVersions>(swipeDismiss = activeSwipeDismiss) {
                        PromptVersionsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.PromptTools>(swipeDismiss = activeSwipeDismiss) {
                        PromptToolsScreen(
                            onBack = ::popRoute,
                            onManageGroups = { pushRoute(AppRoute.PromptToolGroups) },
                        )
                    }
                    entry<AppRoute.PromptSnapshots>(swipeDismiss = activeSwipeDismiss) {
                        PromptSnapshotsScreen(
                            onBack = ::popRoute,
                            onOpen = { pushRoute(AppRoute.PromptSnapshotDetail(it)) },
                        )
                    }
                    entry<AppRoute.PromptSnapshotDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        PromptSnapshotDetailScreen(fileName = route.fileName, onBack = ::popRoute)
                    }
                    entry<AppRoute.PromptPresetEditor>(swipeDismiss = activeSwipeDismiss) {
                        PromptEditorScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.PromptIntegrity>(swipeDismiss = activeSwipeDismiss) {
                        PromptIntegrityScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.PromptInjection>(swipeDismiss = activeSwipeDismiss) {
                        PromptInjectionScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.Knowledge>(swipeDismiss = activeSwipeDismiss) {
                        KnowledgeScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.ProactiveAssistant>(swipeDismiss = activeSwipeDismiss) {
                        ProactiveAssistantScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.PromptEffective>(swipeDismiss = activeSwipeDismiss) {
                        PromptEffectiveScreen(
                            onBack = ::popRoute,
                            onOpenSegment = { pushRoute(AppRoute.PromptEffectiveItem(it)) },
                        )
                    }
                    entry<AppRoute.PromptEffectiveItem>(swipeDismiss = activeSwipeDismiss) {
                        PromptEffectiveScreen(onBack = ::popRoute, onOpenSegment = {})
                    }
                    entry<AppRoute.PromptToolGroups>(swipeDismiss = activeSwipeDismiss) {
                        PromptToolGroupsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.ConversationTitleSettings>(swipeDismiss = activeSwipeDismiss) {
                        ConversationTitleSettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.AssistantOverlaySettings>(swipeDismiss = activeSwipeDismiss) {
                        AssistantOverlaySettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.SelfCheck>(swipeDismiss = activeSwipeDismiss) {
                        FeatureSelfCheckScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.Magpie>(swipeDismiss = activeSwipeDismiss) {
                        MagpieScreen(onBack = ::popRoute, onOpenLog = { pushRoute(AppRoute.MagpieLog) })
                    }
                    entry<AppRoute.MagpieLog>(swipeDismiss = activeSwipeDismiss) {
                        MagpieLogScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.DiagnosticsPatrol>(swipeDismiss = activeSwipeDismiss) {
                        DiagnosticsPatrolScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.Skills>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            skills.refreshSkills()
                        }
                        AgentSkillsScreen(
                            state = skills.skillsState,
                            onAction = { action ->
                                when (action) {
                                    AgentSkillsAction.NavigateBack -> popRoute()
                                    is AgentSkillsAction.ImportZip -> skills.importSkillZip(action.uri)
                                    AgentSkillsAction.ConfirmZipReplacement -> skills.confirmSkillZipReplacement()
                                    AgentSkillsAction.CancelZipReplacement -> skills.cancelSkillZipReplacement()
                                    AgentSkillsAction.DismissNotice -> skills.dismissSkillNotice()
                                    is AgentSkillsAction.ToggleSkill -> skills.toggleSkill(action.skillId, action.enabled)
                                    is AgentSkillsAction.DeleteSkill -> skills.deleteSkill(action.skillId)
                                    is AgentSkillsAction.ReinstallBuiltin -> skills.reinstallBuiltin(action.skillId)
                                }
                            },
                            onOpenMarket = { pushRoute(AppRoute.SkillMarket) },
                        )
                    }
                    entry<AppRoute.SkillMarket>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            skillMarketStore.loadCatalog()
                        }
                        LaunchedEffect(skillMarketStore.installedVersion) {
                            if (skillMarketStore.installedVersion > 0) skills.refreshSkills()
                        }
                        SkillMarketScreen(
                            catalog = skillMarketStore.catalog,
                            loading = skillMarketStore.loading,
                            installingId = skillMarketStore.installingId,
                            notice = skillMarketStore.notice,
                            onBack = ::popRoute,
                            onInstall = skillMarketStore::install,
                            onDismissNotice = skillMarketStore::dismissNotice,
                            searchResults = skillMarketStore.searchResults,
                            searching = skillMarketStore.searching,
                            searchMode = skillMarketStore.searchMode,
                            searchNeedsAuth = skillMarketStore.searchNeedsAuth,
                            onSearch = skillMarketStore::search,
                            onClearSearch = skillMarketStore::clearSearch,
                            expanding = skillMarketStore.expanding,
                            expandedRepo = skillMarketStore.expandedRepo,
                            onExpand = skillMarketStore::expandRepository,
                        )
                    }
                    entry<AppRoute.Characters>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(backStack.lastOrNull() == AppRoute.Characters) {
                            if (backStack.lastOrNull() == AppRoute.Characters) characterStore.loadLibrary()
                        }
                        CharacterLibraryScreen(characterStore, { if (navigator.current() == AppRoute.Characters) pushRoute(it) }, ::popRoute)
                    }
                    entry<AppRoute.CharacterDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        LaunchedEffect(route.characterId, backStack.lastOrNull() == route) {
                            if (backStack.lastOrNull() == route) characterStore.loadDetail(route.characterId)
                        }
                        CharacterDetailScreen(route.characterId, characterStore, { if (navigator.current() == route) pushRoute(it) }, ::popRoute) { binding, greeting ->
                            if (navigator.current() == route) {
                                agentState.startCharacterConversation(
                                    binding,
                                    greeting,
                                    projectId = agentState.currentConversationProject?.id,
                                )
                                conversationPaneOpen = false
                                navigator.popToHome()
                                // 开始新故事直接呈现首页；重置导航呈现态，避免多层退栈扫过角色列表。
                                navigationResetKey++
                            }
                        }
                    }
                    entry<AppRoute.CharacterEditor>(swipeDismiss = activeSwipeDismiss) { route ->
                        LaunchedEffect(route.characterId, backStack.lastOrNull() == route) {
                            if (backStack.lastOrNull() == route) characterStore.loadEditor(route.characterId)
                        }
                        CharacterEditorScreen(route.characterId, characterStore, ::popRoute) { id ->
                            if (navigator.current() == route) navigator.replace(AppRoute.CharacterDetail(id))
                        }
                    }
                    entry<AppRoute.CharacterPersona>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(backStack.lastOrNull() == AppRoute.CharacterPersona) {
                            if (backStack.lastOrNull() == AppRoute.CharacterPersona) characterStore.loadPersona()
                        }
                        CharacterPersonaScreen(characterStore) {
                            if (navigator.current() == AppRoute.CharacterPersona) popRoute()
                        }
                    }
                    entry<AppRoute.CharacterMemory>(swipeDismiss = activeSwipeDismiss) { route ->
                        LaunchedEffect(route.characterId, backStack.lastOrNull() == route) {
                            if (backStack.lastOrNull() == route) characterStore.loadMemory(route.characterId)
                        }
                        CharacterMemoryScreen(route.characterId, characterStore, ::popRoute)
                    }
                    entry<AppRoute.Permissions>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            permissionHealth.refreshPermissionHealth()
                        }
                        PermissionHealthScreen(
                            state = permissionHealth.permissionHealthState,
                            onAction = { action ->
                                when (action) {
                                    PermissionHealthAction.NavigateBack -> popRoute()
                                    is PermissionHealthAction.OpenItemAction -> {
                                        when (action.itemId) {
                                            LOCAL_NETWORK_PERMISSION_ITEM_ID -> requestLocalNetworkPermission()
                                            "calendar" -> locationPermissionLauncher.launch(io.github.mangi.eta.agent.device.CalendarPermissions.requested)
                                            "notification_policy" -> context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                                            "accessibility" -> {
                                                runCatching {
                                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                                }
                                            }
                                            "overlay" -> {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(
                                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                            Uri.parse("package:${context.packageName}")
                                                        )
                                                    )
                                                }
                                            }
                                            "background" -> {
                                                if (RootAccess.isGranted && Build.MANUFACTURER.lowercase() in setOf("oppo", "realme", "oneplus")) {
                                                    uiScope.launch(Dispatchers.IO) {
                                                        BoundedRootCommandExecutor(AndroidAgentLogger).use {
                                                            it.execute(
                                                                "am start --user current -n " +
                                                                    "com.oplus.battery/com.oplus.powermanager.fuelgaue.PowerControlActivity " +
                                                                    "--es title Fta --es pkgName io.github.mangi.eta --es drainType APP",
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    runCatching {
                                                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                                    }
                                                }
                                            }
                                            "app_list" -> {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(
                                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                            Uri.parse("package:${context.packageName}")
                                                        )
                                                    )
                                                }
                                            }
                                            "location" -> {
                                                when (DeviceLocationProvider.accessState(context)) {
                                                    DeviceLocationProvider.AccessState.DENIED -> {
                                                        locationPermissionLauncher.launch(
                                                            arrayOf(
                                                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                            )
                                                        )
                                                    }
                                                    DeviceLocationProvider.AccessState.FOREGROUND_ONLY -> {
                                                        runCatching {
                                                            context.startActivity(
                                                                Intent(
                                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                                    Uri.parse("package:${context.packageName}")
                                                                )
                                                            )
                                                        }
                                                    }
                                                    DeviceLocationProvider.AccessState.DISABLED -> {
                                                        runCatching {
                                                            context.startActivity(
                                                                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                                            )
                                                        }
                                                    }
                                                    DeviceLocationProvider.AccessState.AVAILABLE -> {
                                                        permissionHealth.refreshPermissionHealth()
                                                    }
                                                }
                                            }
                                            "notification_history" -> {
                                                runCatching {
                                                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                                }
                                            }
                                            "usage_access" -> {
                                                runCatching {
                                                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                                }
                                            }
                                            "notifications" -> {
                                                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                                            }
                                            "root" -> pushRoute(AppRoute.SystemEnhance)
                                        }
                                    }
                                }
                            },
                        )
                    }
                    entry<AppRoute.SystemEnhance>(swipeDismiss = activeSwipeDismiss) {
                        SystemEnhanceScreen(
                            onAction = { action ->
                                when (action) {
                                    AgentSystemEnhanceAction.NavigateBack -> popRoute()
                                    AgentSystemEnhanceAction.RequestRoot -> { RootAccess.request(context) }
                                    AgentSystemEnhanceAction.RefreshRoot -> { RootAccess.refresh(context) }
                                }
                            },
                        )
                    }
                    entry<AppRoute.Workspace>(swipeDismiss = activeSwipeDismiss) {
                        WorkspaceScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.Settings>(swipeDismiss = activeSwipeDismiss) {
                        SettingsScreen(
                            context = context,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute
                        )
                    }
                    entry<AppRoute.SpeechSettings>(swipeDismiss = activeSwipeDismiss) {
                        SpeechSettingsScreen(
                            onBack = ::popRoute,
                            onNavigate = { route -> pushRoute(route) },
                        )
                    }
                    entry<AppRoute.SpeechRecognition>(swipeDismiss = activeSwipeDismiss) {
                        SpeechRecognitionScreen(
                            onBack = ::popRoute,
                            onOpenOss = { pushRoute(AppRoute.SpeechOss) },
                        )
                    }
                    entry<AppRoute.SpeechSynthesis>(swipeDismiss = activeSwipeDismiss) {
                        SpeechSynthesisScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.SpeechOss>(swipeDismiss = activeSwipeDismiss) {
                        SpeechOssScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.AppearanceSettings>(swipeDismiss = activeSwipeDismiss) {
                        AppearanceSettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.TokenUsage>(swipeDismiss = activeSwipeDismiss) {
                        TokenUsageScreen(
                            onBack = ::popRoute,
                            onOpenPerformanceMonitor = { pushRoute(AppRoute.TokenPerformanceMonitor) },
                        )
                    }
                    entry<AppRoute.TokenPerformanceMonitor>(swipeDismiss = activeSwipeDismiss) {
                        TokenPerformanceMonitorScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.AppIconSettings>(swipeDismiss = activeSwipeDismiss) {
                        AppIconSettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.DataBackup>(swipeDismiss = activeSwipeDismiss) {
                        DataBackupScreen(
                            context = context,
                            onBack = ::popRoute,
                            onExport = agentState::exportBackup,
                            onImport = agentState::importBackup,
                            onExportModuleBackup = { selection, output ->
                                EtaModuleBackup.exportSelected(context, selection, output)
                            },
                            onInspectModuleBackup = { input ->
                                EtaModuleBackup.inspect(context, input)
                            },
                            onImportModuleBackup = { input, selection, overwrite ->
                                EtaModuleBackup.importSelected(context, input, selection, overwrite)
                            },
                        )
                    }
                    entry<AppRoute.Memory>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            memory.refreshMemory()
                        }
                        AgentMemoryScreen(
                            state = memory.memoryState,
                            onAction = { action ->
                                when (action) {
                                    AgentMemoryAction.NavigateBack -> popRoute()
                                    is AgentMemoryAction.ToggleEnabled -> memory.setMemoryEnabled(action.enabled)
                                    is AgentMemoryAction.DraftChanged -> memory.updateMemoryDraft(action.content)
                                    AgentMemoryAction.Save -> memory.saveMemory()
                                    AgentMemoryAction.Clear -> memory.clearMemory()
                                    AgentMemoryAction.DismissNotice -> memory.dismissMemoryNotice()
                                }
                            },
                        )
                    }
                    entry<AppRoute.LinuxEnvironment>(swipeDismiss = activeSwipeDismiss) {
                        LinuxEnvironmentScreen(
                            context = context,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.SharedFolders>(swipeDismiss = activeSwipeDismiss) {
                        SharedFoldersScreen(
                            context = context,
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.LinuxFiles>(swipeDismiss = activeSwipeDismiss) { route ->
                        LinuxFilesScreen(
                            context = context,
                            distribution = route.distribution,
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.ModelProviders>(swipeDismiss = activeSwipeDismiss) {
                        ModelProviderListScreen(
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute
                        )
                    }
                    entry<AppRoute.CommunityCatalog>(swipeDismiss = activeSwipeDismiss) {
                        CommunityCatalogScreen(
                            store = communityCatalogStore,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.CommunityCatalogProvider>(swipeDismiss = activeSwipeDismiss) { route ->
                        CommunityCatalogProviderScreen(
                            catalogId = route.catalogId,
                            store = communityCatalogStore,
                            onImported = { providerId -> navigator.replace(AppRoute.ModelProviderDetail(providerId)) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.McpServers>(swipeDismiss = activeSwipeDismiss) {
                        McpServersScreen(
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.McpServerHost>(swipeDismiss = activeSwipeDismiss) {
                        McpServerHostScreen(
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.McpServerCalls>(swipeDismiss = activeSwipeDismiss) {
                        McpServerCallsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.McpServerDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        McpServerDetailScreen(
                            serverId = route.serverId,
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.ScheduledTasks>(swipeDismiss = activeSwipeDismiss) {
                        ScheduledTasksScreen(
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.ScheduledTaskDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        ScheduledTaskDetailScreen(
                            taskId = route.taskId,
                            onNavigate = { target -> pushRoute(target) },
                            onOpenRun = { run, task, isLive ->
                                val archiveKey = run.archiveConversationKey?.takeIf { it.isNotBlank() }
                                    ?: return@ScheduledTaskDetailScreen
                                uiScope.launch {
                                    val opened = agentState.openScheduledTaskRun(
                                        runId = run.id,
                                        archiveConversationKey = archiveKey,
                                        taskTitle = task.name,
                                        taskPrompt = task.prompt,
                                        isRunning = isLive,
                                    )
                                    if (opened) {
                                        focusManager.clearFocus()
                                        conversationPaneOpen = false
                                        navigator.popToHome()
                                        navigationResetKey++
                                    } else {
                                        Toast.makeText(
                                            context,
                                            resources.getString(R.string.ui_misc_scheduled_run_no_conversation),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.ScheduledTaskEditor>(swipeDismiss = activeSwipeDismiss) { route ->
                        ScheduledTaskEditorScreen(
                            taskId = route.taskId,
                            presetId = route.presetId,
                            onSaved = { savedId ->
                                if (route.taskId.isNullOrBlank()) {
                                    navigator.replace(AppRoute.ScheduledTaskDetail(savedId))
                                } else {
                                    popRoute()
                                }
                            },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.ModelProviderDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        ModelProviderDetailScreen(
                            providerId = route.providerId,
                            onBack = ::popRoute
                        )
                    }
                    entry<AppRoute.ModelProviderNew>(swipeDismiss = activeSwipeDismiss) { route ->
                        ModelProviderDetailScreen(
                            newType = route.providerType,
                            onBack = ::popRoute
                        )
                    }
            }
        }
    }
    }

    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> {
            val activeCrash = unreadCrash ?: retainedCrash
            CouiConfirmDialog(
                visible = unreadCrash != null,
                title = stringResource(R.string.crash_resume_dialog_title),
                message = activeCrash?.let { crash ->
                    stringResource(R.string.crash_resume_dialog_summary, crash.headline)
                },
                confirmText = stringResource(R.string.crash_action_copy),
                cancelText = stringResource(R.string.crash_resume_dismiss),
                onConfirm = {
                    val report = activeCrash
                    if (report != null) {
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                            ClipData.newPlainText("Fta Crash Report", report.reportText),
                        )
                        Toast.makeText(
                            context.applicationContext,
                            context.getString(R.string.crash_copied_toast),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    CrashReportStore.markUnreadCrashHandled(context)
                    unreadCrash = null
                },
                onDismissRequest = {
                    CrashReportStore.markUnreadCrashHandled(context)
                    unreadCrash = null
                },
                onDismissFinished = { if (unreadCrash == null) retainedCrash = null },
            )

            var retainedNotice by remember { mutableStateOf<String?>(null) }
            characterStore.notice?.let { retainedNotice = it }
            CouiNoticeDialog(
                visible = characterStore.notice != null,
                title = stringResource(R.string.conversation_dock_characters),
                message = characterStore.notice ?: retainedNotice,
                confirmText = stringResource(R.string.ui_misc_got_it),
                onDismissRequest = characterStore::dismissNotice,
                onDismissFinished = { if (characterStore.notice == null) retainedNotice = null },
            )

            var retainedRename by remember { mutableStateOf<ConversationSummaryUi?>(null) }
            conversationRenameTarget?.let { retainedRename = it }
            val activeRename = conversationRenameTarget ?: retainedRename
            val renameInputState = remember(activeRename?.id) {
                TextFieldState(activeRename?.title.orEmpty())
            }
            CouiInputDialog(
                visible = conversationRenameTarget != null,
                title = stringResource(R.string.conversation_rename_title),
                state = renameInputState,
                placeholder = stringResource(R.string.conversation_rename_hint),
                confirmText = stringResource(R.string.action_save),
                confirmEnabled = renameInputState.text.isNotBlank() && activeRename != null,
                onConfirm = {
                    activeRename?.let { conversation ->
                        agentState.renameConversation(conversation.id, renameInputState.text.toString())
                    }
                    conversationRenameTarget = null
                },
                onDismissRequest = { conversationRenameTarget = null },
                onDismissFinished = { if (conversationRenameTarget == null) retainedRename = null },
            )

            var retainedDelete by remember { mutableStateOf<ConversationSummaryUi?>(null) }
            conversationDeleteTarget?.let { retainedDelete = it }
            val activeDelete = conversationDeleteTarget ?: retainedDelete
            val deleteMessage = activeDelete?.let { conversation ->
                stringResource(
                    if (conversation.isActiveRun) R.string.conversation_stop_and_delete_message else R.string.conversation_delete_message,
                )
            }
            val deleteConfirmText = stringResource(
                if (activeDelete?.isActiveRun == true) R.string.conversation_stop_and_delete else R.string.action_delete,
            )
            CouiConfirmDialog(
                visible = conversationDeleteTarget != null,
                title = stringResource(R.string.conversation_delete_title),
                message = deleteMessage,
                confirmText = deleteConfirmText,
                confirmEnabled = activeDelete != null,
                destructive = true,
                onConfirm = {
                    activeDelete?.let { conversation ->
                        if ((backStack.lastOrNull() as? AppRoute.Browser)?.sessionKey == conversation.id) {
                            navigator.popToHome()
                        }
                        agentState.deleteConversation(conversation.id)
                    }
                    conversationDeleteTarget = null
                },
                onDismissRequest = { conversationDeleteTarget = null },
                onDismissFinished = { if (conversationDeleteTarget == null) retainedDelete = null },
            )

            var retainedMessageDelete by remember { mutableStateOf<MessageMutationTarget?>(null) }
            messageDeleteTarget?.let { retainedMessageDelete = it }
            val activeMessageDelete = messageDeleteTarget ?: retainedMessageDelete
            val messageDeleteSummary = activeMessageDelete?.let { target ->
                if (target.laterTurnCount == 0) {
                    stringResource(R.string.conversation_delete_message_body)
                } else {
                    pluralStringResource(
                        R.plurals.conversation_delete_later_turns,
                        target.laterTurnCount,
                        target.laterTurnCount,
                    )
                }
            }
            CouiConfirmDialog(
                visible = messageDeleteTarget != null,
                title = stringResource(R.string.conversation_delete_message_title),
                message = messageDeleteSummary,
                confirmText = stringResource(R.string.action_delete),
                confirmEnabled = activeMessageDelete != null,
                destructive = true,
                onConfirm = {
                    activeMessageDelete?.let { target ->
                        agentState.deleteMessageTurn(target.messageId)
                    }
                    messageDeleteTarget = null
                },
                onDismissRequest = { messageDeleteTarget = null },
                onDismissFinished = { if (messageDeleteTarget == null) retainedMessageDelete = null },
            )

            var retainedRegenerate by remember { mutableStateOf<MessageMutationTarget?>(null) }
            messageRegenerateTarget?.let { retainedRegenerate = it }
            val activeRegenerate = messageRegenerateTarget ?: retainedRegenerate
            val regenerateSummary = activeRegenerate?.let { target ->
                if (target.laterTurnCount == 0) {
                    stringResource(R.string.conversation_regenerate_current_turn)
                } else {
                    pluralStringResource(
                        R.plurals.conversation_regenerate_later_turns,
                        target.laterTurnCount,
                        target.laterTurnCount,
                    )
                }
            }
            CouiConfirmDialog(
                visible = messageRegenerateTarget != null,
                title = stringResource(R.string.conversation_regenerate_title),
                message = regenerateSummary,
                confirmText = stringResource(R.string.action_regenerate),
                confirmEnabled = activeRegenerate != null,
                destructive = true,
                onConfirm = {
                    activeRegenerate?.let { target ->
                        agentState.regenerateMessage(target.messageId)
                    }
                    messageRegenerateTarget = null
                },
                onDismissRequest = { messageRegenerateTarget = null },
                onDismissFinished = { if (messageRegenerateTarget == null) retainedRegenerate = null },
            )
        }
        AppearanceUiStyle.MIUIX -> {
            val sceneBackdrop = currentGlassOverlayBackdrop()
            val activeCrash = unreadCrash ?: retainedCrash
            GlassDialog(
                show = unreadCrash != null,
                backdrop = sceneBackdrop,
                title = stringResource(R.string.crash_resume_dialog_title),
                summary = activeCrash?.let { crash ->
                    stringResource(R.string.crash_resume_dialog_summary, crash.headline)
                },
                onDismissRequest = {
                    CrashReportStore.markUnreadCrashHandled(context)
                    unreadCrash = null
                },
                onDismissFinished = { if (unreadCrash == null) retainedCrash = null },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassDialogButton(
                        onClick = {
                            val report = activeCrash ?: return@GlassDialogButton
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                                ClipData.newPlainText("Fta Crash Report", report.reportText),
                            )
                            Toast.makeText(
                                context.applicationContext,
                                context.getString(R.string.crash_copied_toast),
                                Toast.LENGTH_SHORT,
                            ).show()
                            CrashReportStore.markUnreadCrashHandled(context)
                            unreadCrash = null
                        },
                        role = GlassDialogButtonRole.Normal,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.crash_action_copy),
                            style = MiuixTheme.textStyles.button,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GlassDialogButton(
                        onClick = {
                            val report = activeCrash ?: return@GlassDialogButton
                            val shareIntent = CrashReportStore.createShareDiagnosticIntent(context, report.reportText)
                            if (shareIntent != null) {
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(
                                            shareIntent,
                                            context.getString(R.string.crash_action_share),
                                        ),
                                    )
                                }.onFailure {
                                    Toast.makeText(
                                        context.applicationContext,
                                        context.getString(R.string.crash_share_failed),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            } else {
                                Toast.makeText(
                                    context.applicationContext,
                                    context.getString(R.string.crash_share_failed),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            CrashReportStore.markUnreadCrashHandled(context)
                            unreadCrash = null
                        },
                        role = GlassDialogButtonRole.Normal,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.crash_action_share),
                            style = MiuixTheme.textStyles.button,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GlassDialogButton(
                        onClick = {
                            CrashReportStore.markUnreadCrashHandled(context)
                            unreadCrash = null
                        },
                        role = GlassDialogButtonRole.Normal,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.crash_resume_dismiss),
                            style = MiuixTheme.textStyles.button,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            var retainedNotice by remember { mutableStateOf<String?>(null) }
            characterStore.notice?.let { retainedNotice = it }
            GlassDialog(
                show = characterStore.notice != null,
                backdrop = sceneBackdrop,
                title = stringResource(R.string.conversation_dock_characters),
                summary = retainedNotice,
                onDismissRequest = characterStore::dismissNotice,
                onDismissFinished = { if (characterStore.notice == null) retainedNotice = null },
            ) {
                GlassDialogButton(
                    onClick = characterStore::dismissNotice,
                    role = GlassDialogButtonRole.Normal,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.ui_misc_got_it),
                        style = MiuixTheme.textStyles.button,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            var retainedRename by remember { mutableStateOf<ConversationSummaryUi?>(null) }
            conversationRenameTarget?.let { retainedRename = it }
            val renameInputState = remember(retainedRename?.id) {
                TextFieldState(retainedRename?.title.orEmpty())
            }
            GlassDialog(
                show = conversationRenameTarget != null,
                backdrop = sceneBackdrop,
                title = stringResource(R.string.conversation_rename_title),
                onDismissRequest = { conversationRenameTarget = null },
                onDismissFinished = { if (conversationRenameTarget == null) retainedRename = null },
            ) {
                Column {
                    GlassTextField(
                        state = renameInputState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = stringResource(R.string.conversation_rename_hint),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    MiuixDialogActions(
                        confirmText = stringResource(R.string.action_save),
                        confirmEnabled = renameInputState.text.isNotBlank() && retainedRename != null,
                        onCancel = { conversationRenameTarget = null },
                        onConfirm = {
                            retainedRename?.let { conversation ->
                                agentState.renameConversation(conversation.id, renameInputState.text.toString())
                            }
                            conversationRenameTarget = null
                        },
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }

            var retainedDelete by remember { mutableStateOf<ConversationSummaryUi?>(null) }
            conversationDeleteTarget?.let { retainedDelete = it }
            val deleteMessage = stringResource(
                if (retainedDelete?.isActiveRun == true) {
                    R.string.conversation_stop_and_delete_message
                } else {
                    R.string.conversation_delete_message
                },
            )
            val deleteConfirmText = stringResource(
                if (retainedDelete?.isActiveRun == true) {
                    R.string.conversation_stop_and_delete
                } else {
                    R.string.action_delete
                },
            )
            GlassDialog(
                show = conversationDeleteTarget != null,
                backdrop = sceneBackdrop,
                title = stringResource(R.string.conversation_delete_title),
                summary = deleteMessage,
                onDismissRequest = { conversationDeleteTarget = null },
                onDismissFinished = { if (conversationDeleteTarget == null) retainedDelete = null },
            ) {
                MiuixDialogActions(
                    confirmText = deleteConfirmText,
                    destructive = true,
                    onCancel = { conversationDeleteTarget = null },
                    onConfirm = {
                        retainedDelete?.let { conversation ->
                            if ((backStack.lastOrNull() as? AppRoute.Browser)?.sessionKey == conversation.id) {
                                navigator.popToHome()
                            }
                            agentState.deleteConversation(conversation.id)
                        }
                        conversationDeleteTarget = null
                    },
                )
            }

            ProjectEditorSheet(
                show = projectEditorVisible,
                editingProject = projectEditorTarget,
                onDismiss = { projectEditorVisible = false },
                onSave = { draft ->
                    val editing = projectEditorTarget
                    if (editing == null) {
                        agentState.createProject(
                            name = draft.name,
                            workingDirKind = draft.workingDirKind,
                            workingDirPath = draft.workingDirPath,
                            createDirIfMissing = draft.createDirIfMissing,
                            openAfterCreate = false,
                        )
                    } else {
                        agentState.updateProject(
                            project = editing.copy(
                                name = draft.name.trim(),
                                workingDirKind = draft.workingDirKind,
                                workingDirPath = draft.workingDirPath,
                            ),
                            createDirIfMissing = draft.createDirIfMissing,
                        )
                    }
                    projectEditorVisible = false
                },
            )

            val moveTarget = moveToProjectTarget
            val projectSummaries = agentState.conversationPaneState.projects
            MoveToProjectSheet(
                show = moveTarget != null,
                projects = projectSummaries,
                currentProjectId = moveTarget?.projectId,
                canRemoveFromProject = moveTarget?.projectId != null,
                onDismiss = { moveToProjectTarget = null },
                onSelectProject = { projectId ->
                    moveTarget?.let { agentState.moveConversationsToProject(listOf(it.id), projectId) }
                    moveToProjectTarget = null
                },
                onRemoveFromProject = {
                    moveTarget?.let { agentState.moveConversationsToProject(listOf(it.id), null) }
                    moveToProjectTarget = null
                },
                onCreateProjectAndMove = {
                    projectEditorTarget = null
                    projectEditorVisible = true
                },
            )

            var retainedDeleteMessage by remember { mutableStateOf<MessageMutationTarget?>(null) }
            messageDeleteTarget?.let { retainedDeleteMessage = it }
            val deleteMessageSummary = retainedDeleteMessage?.let { target ->
                if (target.laterTurnCount == 0) {
                    stringResource(R.string.conversation_delete_message_body)
                } else {
                    pluralStringResource(
                        R.plurals.conversation_delete_later_turns,
                        target.laterTurnCount,
                        target.laterTurnCount,
                    )
                }
            }
            GlassDialog(
                show = messageDeleteTarget != null,
                backdrop = sceneBackdrop,
                title = stringResource(R.string.conversation_delete_message_title),
                summary = deleteMessageSummary,
                onDismissRequest = { messageDeleteTarget = null },
                onDismissFinished = { if (messageDeleteTarget == null) retainedDeleteMessage = null },
            ) {
                MiuixDialogActions(
                    confirmText = stringResource(R.string.action_delete),
                    destructive = true,
                    onCancel = { messageDeleteTarget = null },
                    onConfirm = {
                        retainedDeleteMessage?.let { target ->
                            // 没有后续轮次时只移除被点的这一条（旧实现会按用户轮次截断，误删上一条回答）；
                            // 有后续轮次时按轮次截断，与提示文案一致。
                            if (target.laterTurnCount == 0) {
                                agentState.deleteSingleMessage(target.messageId)
                            } else {
                                agentState.deleteMessageTurn(target.messageId)
                            }
                        }
                        messageDeleteTarget = null
                    },
                )
            }

            var retainedRegenerate by remember { mutableStateOf<MessageMutationTarget?>(null) }
            messageRegenerateTarget?.let { retainedRegenerate = it }
            val regenerateSummary = retainedRegenerate?.let { target ->
                if (target.laterTurnCount == 0) {
                    stringResource(R.string.conversation_regenerate_current_turn)
                } else {
                    pluralStringResource(
                        R.plurals.conversation_regenerate_later_turns,
                        target.laterTurnCount,
                        target.laterTurnCount,
                    )
                }
            }
            GlassDialog(
                show = messageRegenerateTarget != null,
                backdrop = sceneBackdrop,
                title = stringResource(R.string.conversation_regenerate_title),
                summary = regenerateSummary,
                onDismissRequest = { messageRegenerateTarget = null },
                onDismissFinished = { if (messageRegenerateTarget == null) retainedRegenerate = null },
            ) {
                MiuixDialogActions(
                    confirmText = stringResource(R.string.action_regenerate),
                    destructive = true,
                    onCancel = { messageRegenerateTarget = null },
                    onConfirm = {
                        retainedRegenerate?.let { target ->
                            agentState.regenerateMessage(target.messageId)
                        }
                        messageRegenerateTarget = null
                    },
                )
            }

        }
    }

    // 角色选择对话框：与界面风格无关，两种样式共用。
    //
    // 这里不能用 GlassDialog：它依赖 Miuix 的 glass overlay 宿主，放在 when (LocalUiStyle)
    // 新建会话先问一句：带角色还是不带角色。
    if (showNewChatChoice) {
        Dialog(
            onDismissRequest = { showNewChatChoice = false },
            properties = DialogProperties(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(io.github.mangi.eta.ui.components.opaqueThemedSurface())
                    .border(0.5.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                    .padding(18.dp),
            ) {
                Text(
                    text = "新建对话",
                    style = MiuixTheme.textStyles.title4,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (agentState.characterForNewChat != null) {
                        "当前默认角色：${agentState.characterForNewChat!!.second}"
                    } else {
                        "选一个角色进入剧情，或者开一个不套角色的普通对话。"
                    },
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(14.dp))
                NewChatChoiceRow(
                    title = "带角色",
                    subtitle = if (agentState.characterForNewChat != null) {
                        "用「${agentState.characterForNewChat!!.second}」开始"
                    } else {
                        "从角色库里挑一个"
                    },
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Contacts),
                    accent = MiuixTheme.colorScheme.primary,
                    onClick = {
                        if (rememberNewChatChoice) Prefs.setNewChatMode("direct")
                        newChatModeState = Prefs.newChatMode()
                        createConversationWithCharacter()
                    },
                )
                Spacer(Modifier.height(8.dp))
                NewChatChoiceRow(
                    title = "不带角色",
                    subtitle = "普通对话，不套角色卡",
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Messages),
                    accent = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    onClick = {
                        if (rememberNewChatChoice) {
                            agentState.setCharacterForNewChat(null, null)
                            Prefs.setNewChatMode("direct")
                        }
                        newChatModeState = Prefs.newChatMode()
                        createConversationWithoutCharacter()
                    },
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { rememberNewChatChoice = !rememberNewChatChoice }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "记住选择，下次不再询问",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (rememberNewChatChoice) "✓ 已开启" else "关",
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (rememberNewChatChoice) MiuixTheme.colorScheme.primary
                        else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (newChatModeState.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (agentState.characterForNewChat != null) {
                            "已记住：直接开始，带「${agentState.characterForNewChat!!.second}」。"
                        } else {
                            "已记住：直接开始，不带角色。"
                        },
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }

    // 之外时拿不到该宿主，弹窗会出现后立刻消失（表现为「点了没反应」）。
    // 改用系统 Dialog 窗口，与「会话分类」的对话框同一套做法。
    if (showCharacterPicker) {
        Dialog(
            onDismissRequest = { showCharacterPicker = false },
            properties = DialogProperties(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    // 弹窗底色必须不透明（否则透出下层）；走主题容器色合成，跟随 Monet。
                    .background(io.github.mangi.eta.ui.components.opaqueThemedSurface())
                    .border(0.5.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                    .padding(18.dp),
            ) {
                Text(
                    text = "新建对话的角色",
                    style = MiuixTheme.textStyles.title4,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when {
                        characterPickerLoading && characterOptions.isEmpty() -> "正在读取角色…"
                        characterPickerError != null -> "读取角色失败：" + characterPickerError
                        characterOptions.isEmpty() -> "还没有角色卡。"
                        agentState.characterForNewChat != null ->
                            "当前已选：${agentState.characterForNewChat!!.second}"
                        else -> "还没有选定角色，新建会话是普通对话。"
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (agentState.characterForNewChat != null) MiuixTheme.colorScheme.primary
                    else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "在下面选定角色（或「不使用角色」），决定「直接开始」时带不带角色。",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(10.dp))

                Text(
                    text = "新建对话默认方式",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(4.dp))
                listOf(
                    "" to "每次询问",
                    "direct" to "直接开始",
                ).forEach { (mode, label) ->
                    val picked = if (mode == "direct") {
                        newChatModeState == "direct"
                    } else {
                        newChatModeState.isEmpty()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (picked) MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)
                                else Color.Transparent,
                            )
                            .clickable {
                                Prefs.setNewChatMode(mode)
                                newChatModeState = Prefs.newChatMode()
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = MiuixTheme.textStyles.body2,
                            color = if (picked) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (picked) {
                            Text(
                                text = "✓ 已选",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (agentState.characterForNewChat == null) {
                                MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)
                            } else {
                                Color.Transparent
                            },
                        )
                        .clickable {
                            agentState.setCharacterForNewChat(null, null)
                            showCharacterPicker = false
                        }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "不使用角色",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (agentState.characterForNewChat == null) {
                        Text(
                            text = "✓ 已选",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    characterOptions.forEach { profile ->
                        val selected = agentState.characterForNewChat?.first == profile.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)
                                    else Color.Transparent,
                                )
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            1.dp,
                                            MiuixTheme.colorScheme.primary.copy(alpha = 0.55f),
                                            RoundedCornerShape(12.dp),
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable {
                                    agentState.setCharacterForNewChat(profile.id, profile.card.name)
                                    showCharacterPicker = false
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CharacterAvatar(
                                name = profile.card.name,
                                avatarPath = profile.avatarPath,
                                size = 40.dp,
                                shape = RoundedCornerShape(10.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.card.name,
                                    style = MiuixTheme.textStyles.body2,
                                    color = if (selected) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = profile.card.firstMessage.replace('\n', ' '),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (selected) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "✓ 已选",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.primary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 新建对话方式选择弹窗里的一行。 */
@Composable
private fun NewChatChoiceRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = accent,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val CorePermissionAttentionIds = setOf(
    "background",
    "overlay",
    "accessibility",
    "notifications",
)

private data class MessageMutationTarget(
    val messageId: String,
    val laterTurnCount: Int,
)
