package io.github.mangi.eta.ui.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.chatGlassPopupVisuals
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentOrchestrator
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.data.model.TtsProvider
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import io.github.mangi.eta.ui.components.AdaptiveTopAppBar
import io.github.mangi.eta.ui.components.AgentTopBarChatHeader
import io.github.mangi.eta.ui.components.ChatImagePreviewHost
import io.github.mangi.eta.ui.components.ConversationSidePaneScaffold
import io.github.mangi.eta.ui.components.EtaTopLayer
import io.github.mangi.eta.ui.components.LocalChatImagePreviewer
import io.github.mangi.eta.ui.components.MiuixBackButton
import io.github.mangi.eta.ui.components.MiuixTopBarBackdrop
import io.github.mangi.eta.ui.components.RoleplayChatUi
import io.github.mangi.eta.ui.components.captureGlassBackdrop
import io.github.mangi.eta.ui.components.coui.CouiBackButton
import io.github.mangi.eta.ui.components.coui.CouiBackdropContent
import io.github.mangi.eta.ui.components.coui.CouiFixedTopBar
import io.github.mangi.eta.ui.components.coui.CouiMenu
import io.github.mangi.eta.ui.components.coui.CouiMenuItem
import io.github.mangi.eta.ui.components.coui.CouiPageColors
import io.github.mangi.eta.ui.components.coui.CouiPageDefaults
import io.github.mangi.eta.ui.components.coui.CouiText
import io.github.mangi.eta.ui.components.coui.CouiTopAppBarIconButton
import io.github.mangi.eta.ui.components.coui.ProvideCouiMaterial
import io.github.mangi.eta.ui.components.coui.couiMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberCouiMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberCouiPageBackdrop
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.miuixProgressiveTopBarBackdrop
import io.github.mangi.eta.ui.components.rememberGlassBackdrop
import io.github.mangi.eta.data.model.ChatBackgroundType
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.chat.shell.ChatBackgroundLayer
import io.github.mangi.eta.ui.components.chat.shell.ChatShellMode
import io.github.mangi.eta.ui.components.chat.shell.FlatCircleIconButton
import io.github.mangi.eta.ui.components.chat.shell.FlatTopBarContainer
import io.github.mangi.eta.ui.components.chat.shell.LocalChatShellMode
import io.github.mangi.eta.ui.components.chat.shell.rememberFlatChatPalette
import io.github.mangi.eta.ui.layout.rememberIsWideScreen
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.suqi8.coui.kmp.basic.Scaffold as CouiLayoutScaffold
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.TopAppBarDefaults
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.More
import io.github.suqi8.coui.kmp.theme.COUITheme as CouiTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassSurface
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.NewMessage
import top.yukonga.miuix.kmp.icon.symbol.Sidebar
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Tune
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.Notes
import io.github.mangi.eta.ui.components.rememberConversationPaneState

/**
 * Agent App 统一壳层。
 *
 * - 负责全局 Scaffold、状态栏/横向安全边距、顶层工具栏。
 * - 首页工具栏只保留历史入口与溢出菜单，保持聊天舞台干净。
 * - 非首页子路由统一提供返回按钮与标题，避免每个页面各自像独立设置页。
 * - Settings 由标准二级页骨架自己提供 TopAppBar，壳层在此路由不重复绘制。
 */
@Composable
internal fun AgentAppShell(
    currentRoute: AppRoute?,
    isCurrentRoute: Boolean,
    conversationPaneState: ConversationPaneUiState?,
    isConversationPaneOpen: Boolean,
    /** 首页当前页索引：0=对话页。只有对话页右滑才打开侧栏。 */
    homePageIndex: Int = 0,
    onBack: () -> Unit,
    onOpenConversationPane: () -> Unit,
    onDismissConversationPane: () -> Unit,
    onSearchConversations: (String) -> Unit,
    onNewConversation: () -> Unit,
    /** 新建纯聊天会话：不向模型声明任何工具。 */
    onNewChatOnlyConversation: () -> Unit = onNewConversation,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    /** 删除当前正在查看的对话（溢出菜单项）。无当前会话时空操作。 */
    onDeleteCurrentConversation: () -> Unit = {},
    onSelectConversation: (String) -> Unit,
    onConversationTogglePin: (ConversationSummaryUi) -> Unit,
    onConversationRename: (ConversationSummaryUi) -> Unit,
    onConversationExport: (ConversationSummaryUi) -> Unit,
    onConversationDelete: (ConversationSummaryUi) -> Unit,
    onOpenPromptStudio: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenScheduledTasks: () -> Unit = {},
    onFilterCategory: (String?) -> Unit = {},
    onCreateCategory: (String) -> Unit = {},
    onRenameCategory: (String, String) -> Unit = { _, _ -> },
    onDeleteCategory: (String) -> Unit = {},
    onMoveCategory: (String, Int) -> Unit = { _, _ -> },
    onDeleteConversations: (List<String>) -> Unit = {},
    onMoveConversationsToCategory: (List<String>, String?) -> Unit = { _, _ -> },
    onNewConversationInCategory: (String?) -> Unit = {},
    onCreateProject: () -> Unit = {},
    onProjectNewConversation: (String) -> Unit = {},
    onProjectEdit: (String) -> Unit = {},
    onProjectDelete: (String) -> Unit = {},
    onProjectMove: (String, Int) -> Unit = { _, _ -> },
    onConversationMoveToProject: (ConversationSummaryUi) -> Unit = {},
    onConversationRemoveFromProject: (ConversationSummaryUi) -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenMcpServers: () -> Unit = {},
    onOpenCategories: () -> Unit = {},
    onOpenSettingsRoute: (AppRoute) -> Unit = {},
    onPickCharacterForNewConversation: (() -> Unit)? = null,
    selectedCharacter: RoleplayChatUi? = null,
    onOpenCharacters: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenModelProviders: () -> Unit,
    modifier: Modifier = Modifier,
    homeTitle: String? = null,
    homeCharacter: RoleplayChatUi? = null,
    homeModelPickerState: AgentModelPickerUiState? = null,
    isHomeStreaming: Boolean = false,
    hasPermissionAttention: Boolean = false,
    onHomeModelSelected: (String) -> Unit = {},
    onOpenCharacter: () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val uiStyle = LocalUiStyle.current
    // 侧栏抽屉的单一状态源：由 AppShell 持有并交给 Scaffold，避免外部布尔值与内部拖拽状态互相打架。
    val conversationPaneDrawerState = rememberConversationPaneState(initialOpen = isConversationPaneOpen)
    val pageContent: @Composable () -> Unit = {
        when (uiStyle) {
            AppearanceUiStyle.COUI -> {
                val dark = CouiTheme.isDark
                val colors = CouiPageDefaults.themeColors()
                val backdrop = rememberCouiPageBackdrop(colors.background)
                CouiLayoutScaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = colors.background,
                    contentWindowInsets = WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                    topBar = {
                        when (currentRoute) {
                            AppRoute.Settings -> Unit
                            AppRoute.Home -> CouiFixedTopBar(backdrop, colors.background) {
                                val windowSize = LocalWindowInfo.current.containerDpSize
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .windowInsetsPadding(WindowInsets.safeDrawing.only(
                                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                                        ))
                                        .padding(horizontal = TopAppBarDefaults.horizontalPadding(
                                            windowSize.width, windowSize.height,
                                        ))
                                        .heightIn(min = TopAppBarDefaults.CollapsedHeight),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CouiTopAppBarIconButton(
                                        icon = rememberSymbolVector(MiuixIcons.Symbol.Notes),
                                        contentDescription = stringResource(R.string.action_conversation_history),
                                        onClick = onOpenConversationPane,
                                    )
                                    // 左右各留 12dp：标题再长也不让胶囊贴到两边的图标键上。
                                    // 胶囊自身仍然按内容伸缩，这里只是把可用宽度收窄。
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        // 高度改成 heightIn(min) 而不是固定 40dp：
                                        // COUI 下两行（标题 + 模型名）一旦字号或字体度量偏大就会被裁，
                                        // 而 MIUIX 分支没有固定高度，所以只有 COUI 看着「字显示不全」。
                                        // 与两侧圆键对齐：固定 40dp 高（不再随内容撑高），
                                        // 同一张 card 底、不加描边——之前那圈 0.5dp divider 就是「背景不一致」的来源。
                                        // A 方案（已发布）：heightIn(min=40dp) 让大度量字体能撑高几 dp，
                                        // 优先保证字形完整；不 clip，溢出也不切字。
                                        Box(
                                            modifier = Modifier
                                                .heightIn(min = 40.dp)
                                                .background(colors.card, RoundedCornerShape(50))
                                                .padding(horizontal = 14.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (homeModelPickerState != null) {
                                                AgentTopBarChatHeader(
                                                    conversationTitle = homeTitle,
                                                    character = homeCharacter,
                                                    state = homeModelPickerState,
                                                    isStreaming = isHomeStreaming,
                                                    onModelSelected = onHomeModelSelected,
                                                    onOpenCharacter = onOpenCharacter,
                                                )
                                            } else {
                                                CouiText(titleForRoute(currentRoute), maxLines = 1)
                                            }
                                        }
                                    }
                                    CouiTopBarOverflowMenu(
                                        dark = dark,
                                        colors = colors,
                                        onNewConversation = onNewConversation,
                                        onNewChatOnlyConversation = onNewChatOnlyConversation,
                                        onOpenTerminal = onOpenTerminal,
                                        onOpenBrowser = onOpenBrowser,
                                        onDeleteCurrentConversation = onDeleteCurrentConversation,
                                    )
                                }
                            }
                            else -> ProvideCouiMaterial(backdrop) {
                                SmallTopAppBar(
                                    title = titleForRoute(currentRoute),
                                    navigationIcon = { CouiBackButton(onClick = onBack) },
                                    color = colors.background,
                                )
                            }
                        }
                    },
                ) { padding ->
                    CouiBackdropContent(backdrop) { content(padding) }
                }
            }
            AppearanceUiStyle.MIUIX -> {
                // 首页顶栏高度固定，不参与折叠；未绑定顶栏的滚动行为会吞掉聊天列表的单向滑动。
                val scrollBehavior = if (currentRoute is AppRoute.Home) null else MiuixScrollBehavior()
                val pageBackdrop = rememberGlassBackdrop()
                val chatBg = LocalAppearanceSettings.current.chatBackground
                val hasCustomHomeBg = currentRoute is AppRoute.Home && chatBg.type != ChatBackgroundType.NONE
                Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = if (hasCustomHomeBg) Color.Transparent else MiuixTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                    topBar = {
                        if (currentRoute !is AppRoute.Settings) {
                            AgentTopBar(
                                route = currentRoute,
                                isCurrentRoute = isCurrentRoute,
                                scrollBehavior = scrollBehavior,
                                backdrop = pageBackdrop,
                                onBack = onBack,
                                onOpenConversationPane = onOpenConversationPane,
                                onNewConversation = onNewConversation,
                                onNewChatOnlyConversation = onNewChatOnlyConversation,
                                onOpenTerminal = onOpenTerminal,
                                onOpenBrowser = onOpenBrowser,
                                onDeleteCurrentConversation = onDeleteCurrentConversation,
                                homeTitle = homeTitle,
                                homeCharacter = homeCharacter,
                                homeModelPickerState = homeModelPickerState,
                                isHomeStreaming = isHomeStreaming,
                                onHomeModelSelected = onHomeModelSelected,
                                onOpenCharacter = onOpenCharacter,
                            )
                        }
                    },
                ) { padding ->
                    CompositionLocalProvider(LocalGlassPageBackdrop provides pageBackdrop) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .captureGlassBackdrop(pageBackdrop)
                                .then(
                                    if (scrollBehavior != null) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                                    else Modifier,
                                ),
                        ) {
                            content(padding)
                        }
                    }
                }
                }
            }
        }
    }

    val shellContent: @Composable () -> Unit = {
        if (conversationPaneState != null && currentRoute is AppRoute.Home) {
            ConversationSidePaneScaffold(
                state = conversationPaneState,
                visible = isConversationPaneOpen,
                paneState = conversationPaneDrawerState,
                swipeToOpen = homePageIndex == 0,
                backHandlerEnabled = isCurrentRoute,
                onOpen = onOpenConversationPane,
                onDismiss = onDismissConversationPane,
                onSearchChange = onSearchConversations,
                onNewConversation = onNewConversation,
                onConversationSelected = onSelectConversation,
                onConversationTogglePin = onConversationTogglePin,
                onConversationRename = onConversationRename,
                onConversationExport = onConversationExport,
                onConversationDelete = onConversationDelete,
                onOpenSettings = onOpenSettings,
                onOpenModelProviders = onOpenModelProviders,
                onOpenPromptStudio = onOpenPromptStudio,
                onOpenSkills = onOpenSkills,
                onOpenScheduledTasks = onOpenScheduledTasks,
                onFilterCategory = onFilterCategory,
                onCreateCategory = onCreateCategory,
                onRenameCategory = onRenameCategory,
                onDeleteCategory = onDeleteCategory,
                onMoveCategory = onMoveCategory,
                onDeleteConversations = onDeleteConversations,
                onMoveConversationsToCategory = onMoveConversationsToCategory,
                onNewConversationInCategory = onNewConversationInCategory,
                onCreateProject = onCreateProject,
                onProjectNewConversation = onProjectNewConversation,
                onProjectEdit = onProjectEdit,
                onProjectDelete = onProjectDelete,
                onProjectMove = onProjectMove,
                onConversationMoveToProject = onConversationMoveToProject,
                onConversationRemoveFromProject = onConversationRemoveFromProject,
                onOpenMemory = onOpenMemory,
                onOpenMcpServers = onOpenMcpServers,
                onOpenCategories = onOpenCategories,
                onOpenSettingsRoute = onOpenSettingsRoute,
                onPickCharacterForNewConversation = onPickCharacterForNewConversation,
                selectedCharacter = selectedCharacter,
                onOpenCharacters = onOpenCharacters,
                onOpenPermissions = onOpenPermissions,
                activeModelLabel = homeModelPickerState?.selectedModel?.displayName,
                hasPermissionAttention = hasPermissionAttention,
            ) {
                pageContent()
            }
        } else {
            pageContent()
        }
    }

    if (LocalChatImagePreviewer.current != null) {
        Box(modifier = modifier.fillMaxSize()) {
            shellContent()
        }
    } else {
        ChatImagePreviewHost(modifier = modifier) {
            shellContent()
        }
    }
}

@Composable
private fun CouiTopBarOverflowMenu(
    dark: Boolean,
    colors: CouiPageColors,
    onNewConversation: () -> Unit,
    /** 新建纯聊天会话：不向模型声明任何工具。 */
    onNewChatOnlyConversation: () -> Unit = onNewConversation,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDeleteCurrentConversation: () -> Unit = {},
) {
    var showMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var orchestratorEnabled by remember {
        mutableStateOf(Prefs.localAgentPreferences()?.getBoolean(AgentOrchestrator.PREF_KEY, false) == true)
    }
    val speechSettings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsState(initial = null)
    val hasSpeechPlayback = speechSettings?.let { it.tts != TtsProvider.NONE } == true
    val autoReadEnabled = speechSettings?.chatAutoSpeak == true
    val anchor = rememberCouiMenuAnchor()
    val appearance = LocalAppearanceSettings.current
    val themeModeText = stringResource(
        when (appearance.themeMode) {
            AppearanceThemeMode.SYSTEM -> R.string.appearance_theme_system
            AppearanceThemeMode.LIGHT -> R.string.appearance_theme_light
            AppearanceThemeMode.DARK -> R.string.appearance_theme_dark
        },
    )
    val themeModeIcon = when (appearance.themeMode) {
        AppearanceThemeMode.SYSTEM -> rememberSymbolVector(MiuixIcons.Symbol.DisplayBrightness)
        AppearanceThemeMode.LIGHT -> rememberSymbolVector(MiuixIcons.Symbol.DisplayBrightness)
        AppearanceThemeMode.DARK -> rememberSymbolVector(MiuixIcons.Symbol.Theme)
    }

    val newConversationText = stringResource(R.string.action_new_conversation)
    val chatOnlyText = stringResource(R.string.action_chat_only_conversation)
    val deleteCurrentText = stringResource(R.string.action_delete_current_conversation)
    val openTerminalText = stringResource(R.string.action_open_terminal)
    val openBrowserText = stringResource(R.string.action_open_browser)
    val twoPhaseText = stringResource(R.string.action_two_phase_orchestrator) +
        if (orchestratorEnabled) "：开" else "：关"
    val autoReadText = stringResource(
        if (autoReadEnabled) R.string.speech_disable_auto_read else R.string.speech_enable_auto_read,
    )
    val newChatIcon = rememberSymbolVector(MiuixIcons.Symbol.Location)
    val chatOnlyIcon = rememberSymbolVector(MiuixIcons.Symbol.Messages)
    val deleteCurrentIcon = rememberSymbolVector(MiuixIcons.Symbol.Delete)
    val openTerminalIcon = rememberSymbolVector(MiuixIcons.Symbol.Computer)
    val twoPhaseIcon = rememberSymbolVector(MiuixIcons.Symbol.Tune)
    val autoReadIcon = if (autoReadEnabled) {
        rememberSymbolVector(MiuixIcons.Symbol.VolumeUp)
    } else {
        rememberSymbolVector(MiuixIcons.Symbol.VolumeOff)
    }
    val openBrowserIcon = rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn)
    val menuItems = remember(
        newConversationText,
        chatOnlyText,
        deleteCurrentText,
        openTerminalText,
        openBrowserText,
        twoPhaseText,
        orchestratorEnabled,
        autoReadText,
        themeModeText,
        themeModeIcon,
        hasSpeechPlayback,
        autoReadEnabled,
        newChatIcon,
        chatOnlyIcon,
        deleteCurrentIcon,
        openTerminalIcon,
        twoPhaseIcon,
        autoReadIcon,
        openBrowserIcon,
    ) {
        buildList {
            add(CouiMenuItem(value = 0, text = newConversationText, icon = newChatIcon))
            // 纯聊天对话：新建一个不带任何工具的会话。
            add(CouiMenuItem(value = 4, text = chatOnlyText, icon = chatOnlyIcon))
            // 删除当前对话：放在「打开终端」之前。
            add(CouiMenuItem(value = 6, text = deleteCurrentText, icon = deleteCurrentIcon))
            add(CouiMenuItem(value = 1, text = openTerminalText, icon = openTerminalIcon))
            add(CouiMenuItem(value = 7, text = twoPhaseText, icon = twoPhaseIcon))
            if (hasSpeechPlayback) {
                add(
                    CouiMenuItem(
                        value = 3,
                        text = autoReadText,
                        icon = autoReadIcon,
                    ),
                )
            }
            add(CouiMenuItem(value = 5, text = themeModeText, icon = themeModeIcon))
            // 打开浏览器放最下方。
            add(CouiMenuItem(value = 2, text = openBrowserText, icon = openBrowserIcon))
        }
    }

    Box {
        CouiTopAppBarIconButton(
            icon = COUIIcons.More,
            contentDescription = stringResource(R.string.action_more),
            modifier = Modifier.couiMenuAnchor(anchor),
            dark = dark,
            colors = colors,
            onClick = {
                orchestratorEnabled =
                    Prefs.localAgentPreferences()?.getBoolean(AgentOrchestrator.PREF_KEY, false) == true
                anchor.open { showMenu = true }
            },
        )
        CouiMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
            items = menuItems,
            onItemClick = { item ->
                showMenu = false
                when (item.value) {
                    0 -> onNewConversation()
                    4 -> onNewChatOnlyConversation()
                    6 -> onDeleteCurrentConversation()
                    1 -> onOpenTerminal()
                    7 -> {
                        val next = !orchestratorEnabled
                        orchestratorEnabled = next
                        Prefs.localAgentPreferences()?.edit()
                            ?.putBoolean(AgentOrchestrator.PREF_KEY, next)?.apply()
                    }
                    2 -> onOpenBrowser()
                    3 -> speechSettings?.let { current ->
                        scope.launch {
                            SpeechSettingsRepository.save(current.copy(chatAutoSpeak = !current.chatAutoSpeak))
                        }
                    }
                    5 -> scope.launch {
                        AppearanceSettingsRepository.update { current ->
                            val next = when (current.themeMode) {
                                AppearanceThemeMode.SYSTEM -> AppearanceThemeMode.LIGHT
                                AppearanceThemeMode.LIGHT -> AppearanceThemeMode.DARK
                                AppearanceThemeMode.DARK -> AppearanceThemeMode.SYSTEM
                            }
                            current.copy(themeMode = next)
                        }
                    }
                }
            },
            anchor = anchor,
        )
    }
}

@Composable
private fun AgentTopBar(
    route: AppRoute?,
    isCurrentRoute: Boolean,
    scrollBehavior: ScrollBehavior?,
    backdrop: Backdrop?,
    onBack: () -> Unit,
    onOpenConversationPane: () -> Unit,
    onNewConversation: () -> Unit,
    /** 新建纯聊天会话：不向模型声明任何工具。 */
    onNewChatOnlyConversation: () -> Unit = onNewConversation,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDeleteCurrentConversation: () -> Unit = {},
    homeTitle: String?,
    homeCharacter: RoleplayChatUi?,
    homeModelPickerState: AgentModelPickerUiState?,
    isHomeStreaming: Boolean,
    onHomeModelSelected: (String) -> Unit,
    onOpenCharacter: () -> Unit,
) {
    val isHome = route is AppRoute.Home
    if (isHome && homeModelPickerState != null) {
        HomeMiuixTopBar(
            backdrop = backdrop,
            isCurrentRoute = isCurrentRoute,
            onOpenConversationPane = onOpenConversationPane,
            onNewConversation = onNewConversation,
            onNewChatOnlyConversation = onNewChatOnlyConversation,
            onOpenTerminal = onOpenTerminal,
            onOpenBrowser = onOpenBrowser,
            onDeleteCurrentConversation = onDeleteCurrentConversation,
        ) {
            AgentTopBarChatHeader(
                conversationTitle = homeTitle,
                character = homeCharacter,
                state = homeModelPickerState,
                isStreaming = isHomeStreaming,
                onModelSelected = onHomeModelSelected,
                onOpenCharacter = onOpenCharacter,
            )
        }
        return
    }

    AdaptiveTopAppBar(
        title = titleForRoute(route),
        backdrop = backdrop,
        expandable = route !is AppRoute.Terminal && !rememberIsWideScreen(),
        scrollBehavior = scrollBehavior,
        navigationIcon = { MiuixBackButton(onClick = onBack) },
        actions = {},
    )
}

@Composable
private fun HomeMiuixTopBar(
    backdrop: Backdrop?,
    isCurrentRoute: Boolean,
    onOpenConversationPane: () -> Unit,
    onNewConversation: () -> Unit,
    /** 新建纯聊天会话：不向模型声明任何工具。 */
    onNewChatOnlyConversation: () -> Unit = onNewConversation,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDeleteCurrentConversation: () -> Unit = {},
    centerContent: @Composable () -> Unit,
) {
    val surfaceColor = MiuixTheme.colorScheme.surface
    val progressiveSource = miuixProgressiveTopBarBackdrop(backdrop)
    val bandBrush = remember(surfaceColor) { GlassTopAppBarDefaults.bandBrush(surfaceColor) }
    var backgroundCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val progressiveBackdrop = if (progressiveSource != null) {
        rememberLayerBackdrop(onDrawUnderlay = {
            val coordinates = backgroundCoordinates?.takeIf { it.isAttached }
            with(progressiveSource) { drawBackdrop(this@rememberLayerBackdrop, coordinates) }
        })
    } else {
        null
    }
    val buttonBackdrop = progressiveBackdrop ?: backdrop
    val captureModifier = if (progressiveBackdrop != null) {
        Modifier
            .onGloballyPositioned { backgroundCoordinates = it }
            .layerBackdrop(progressiveBackdrop)
    } else {
        Modifier
    }

    MiuixTopBarBackdrop(
        progressiveBackdrop = progressiveSource,
        backgroundColor = surfaceColor,
        fallbackBrush = bandBrush,
        captureModifier = captureModifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                .height(60.dp)
                .pointerInput(Unit) {
                    detectTapGestures { }
                }
                .padding(horizontal = GlassTopAppBarDefaults.HorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(
                onClick = onOpenConversationPane,
                backdrop = buttonBackdrop,
            ) {
                Icon(
                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Sidebar),
                    modifier = Modifier.size(28.dp),
                    tint = MiuixTheme.colorScheme.onSurface,
                    contentDescription = stringResource(R.string.action_conversation_history),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                // 中间胶囊必须是玻璃，不是「半透明底色 + 描边」：
                // 两侧是 GlassIconButton（真玻璃面板），胶囊若用 surfaceContainerHigh 打底，
                // 材质、模糊与边缘光就对不上，一眼能看出是两块不同的东西。
                val capsuleShape = RoundedCornerShape(50)
                val capsuleGlass = glassSurface(
                    backdrop = buttonBackdrop,
                    visuals = GlassPopupDefaults.visuals(
                        material = GlassTopAppBarDefaults.buttonMaterial(),
                        stroke = GlassTopAppBarDefaults.buttonStroke(),
                        containerColor = GlassTopAppBarDefaults.buttonFill(),
                    ),
                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                )
                Box(
                    modifier = Modifier
                        .height(GlassTopAppBarDefaults.ButtonSize)
                        .then(capsuleGlass(capsuleShape))
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    centerContent()
                }
            }
            TopBarOverflowMenu(
                backdrop = buttonBackdrop,
                isCurrentRoute = isCurrentRoute,
                onNewConversation = onNewConversation,
                onNewChatOnlyConversation = onNewChatOnlyConversation,
                onOpenTerminal = onOpenTerminal,
                onOpenBrowser = onOpenBrowser,
                onDeleteCurrentConversation = onDeleteCurrentConversation,
            )
        }
    }
}

@Composable
private fun FlatHomeTopBar(
    isCurrentRoute: Boolean,
    onOpenConversationPane: () -> Unit,
    onNewConversation: () -> Unit,
    onNewChatOnlyConversation: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDeleteCurrentConversation: () -> Unit = {},
    centerContent: @Composable () -> Unit,
) {
    val palette = rememberFlatChatPalette()
    FlatTopBarContainer(palette = palette) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                .height(60.dp)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = GlassTopAppBarDefaults.HorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlatCircleIconButton(
                onClick = onOpenConversationPane,
                contentDescription = stringResource(R.string.action_conversation_history),
                palette = palette,
            ) {
                Icon(
                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Sidebar),
                    modifier = Modifier.size(22.dp),
                    tint = palette.textPrimary,
                    contentDescription = null,
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .shadow(4.dp, RoundedCornerShape(50), clip = false, ambientColor = palette.shadowColor, spotColor = palette.shadowColor)
                        .clip(RoundedCornerShape(50))
                        .background(palette.surfaceElevated, RoundedCornerShape(50))
                        .border(0.5.dp, palette.borderSubtle, RoundedCornerShape(50))
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    centerContent()
                }
            }
            TopBarOverflowMenu(
                backdrop = null,
                isCurrentRoute = isCurrentRoute,
                onNewConversation = onNewConversation,
                onNewChatOnlyConversation = onNewChatOnlyConversation,
                onOpenTerminal = onOpenTerminal,
                onOpenBrowser = onOpenBrowser,
                onDeleteCurrentConversation = onDeleteCurrentConversation,
                flat = true,
            )
        }
    }
}

@Composable
private fun TopBarOverflowMenu(
    backdrop: Backdrop?,
    isCurrentRoute: Boolean,
    onNewConversation: () -> Unit,
    /** 新建纯聊天会话：不向模型声明任何工具。 */
    onNewChatOnlyConversation: () -> Unit = onNewConversation,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDeleteCurrentConversation: () -> Unit = {},
    flat: Boolean = false,
) {
    var showMenu by remember { mutableStateOf(false) }
    var orchestratorEnabled by remember {
        mutableStateOf(Prefs.localAgentPreferences()?.getBoolean(AgentOrchestrator.PREF_KEY, false) == true)
    }
    LaunchedEffect(isCurrentRoute) {
        if (!isCurrentRoute) showMenu = false
    }
    val moreAnchor = rememberGlassPopupAnchor()
    val scope = rememberCoroutineScope()
    val speechSettings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsState(initial = null)
    val hasSpeechPlayback = speechSettings?.let { it.tts != TtsProvider.NONE } == true
    val autoReadEnabled = speechSettings?.chatAutoSpeak == true
    val appearance = LocalAppearanceSettings.current
    val themeModeText = stringResource(
        when (appearance.themeMode) {
            AppearanceThemeMode.SYSTEM -> R.string.appearance_theme_system
            AppearanceThemeMode.LIGHT -> R.string.appearance_theme_light
            AppearanceThemeMode.DARK -> R.string.appearance_theme_dark
        },
    )
    val themeModeIcon = when (appearance.themeMode) {
        AppearanceThemeMode.SYSTEM -> rememberSymbolVector(MiuixIcons.Symbol.DisplayBrightness)
        AppearanceThemeMode.LIGHT -> rememberSymbolVector(MiuixIcons.Symbol.DisplayBrightness)
        AppearanceThemeMode.DARK -> rememberSymbolVector(MiuixIcons.Symbol.Theme)
    }
    val chatOnlyText = stringResource(R.string.action_chat_only_conversation)
    val newConversationText = stringResource(R.string.action_new_conversation)
    val deleteCurrentText = stringResource(R.string.action_delete_current_conversation)
    val openTerminalText = stringResource(R.string.action_open_terminal)
    val openBrowserText = stringResource(R.string.action_open_browser)
    val twoPhaseText = stringResource(R.string.action_two_phase_orchestrator) +
        if (orchestratorEnabled) "：开" else "：关"
    val autoReadText = stringResource(
        if (autoReadEnabled) R.string.speech_disable_auto_read else R.string.speech_enable_auto_read,
    )
    val overlayBackdrop = currentGlassOverlayBackdrop() ?: backdrop

    val moreIcon: @Composable () -> Unit = {
        Icon(
            imageVector = rememberSymbolVector(MiuixIcons.Symbol.More),
            modifier = Modifier
                .size(if (flat) 22.dp else 28.dp)
                .glassPopupAnchorContent(moreAnchor),
            tint = MiuixTheme.colorScheme.onSurface,
            contentDescription = stringResource(R.string.action_more),
        )
    }
    if (flat) {
        val flatPalette = rememberFlatChatPalette()
        FlatCircleIconButton(
            onClick = {
                orchestratorEnabled =
                    Prefs.localAgentPreferences()?.getBoolean(AgentOrchestrator.PREF_KEY, false) == true
                showMenu = true
            },
            modifier = Modifier.glassPopupAnchor(
                anchor = moreAnchor,
                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                floating = true,
            ),
            contentDescription = stringResource(R.string.action_more),
            palette = flatPalette,
        ) {
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.More),
                modifier = Modifier
                    .size(22.dp)
                    .glassPopupAnchorContent(moreAnchor),
                tint = flatPalette.textPrimary,
                contentDescription = null,
            )
        }
    } else {
        GlassIconButton(
            onClick = {
                orchestratorEnabled =
                    Prefs.localAgentPreferences()?.getBoolean(AgentOrchestrator.PREF_KEY, false) == true
                showMenu = true
            },
            backdrop = backdrop,
            modifier = Modifier.glassPopupAnchor(
                anchor = moreAnchor,
                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                floating = true,
            ),
        ) {
            moreIcon()
        }
    }

    if (isCurrentRoute) {
        EtaTopLayer {
            GlassTransformPopup(
                show = showMenu,
                onDismissRequest = { showMenu = false },
                anchor = moreAnchor,
                backdrop = overlayBackdrop,
                visuals = chatGlassPopupVisuals(),
                anchorContent = {
                    Icon(
                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.More),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                },
            ) {
                GlassPopupItem(
                    text = newConversationText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.NewMessage),
                    onClick = {
                        showMenu = false
                        onNewConversation()
                    },
                )
                GlassPopupItem(
                    text = chatOnlyText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.NewMessage),
                    onClick = {
                        showMenu = false
                        onNewChatOnlyConversation()
                    },
                )
                GlassPopupItem(
                    text = deleteCurrentText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Delete),
                    onClick = {
                        showMenu = false
                        onDeleteCurrentConversation()
                    },
                )
                GlassPopupItem(
                    text = openTerminalText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Computer),
                    onClick = {
                        showMenu = false
                        onOpenTerminal()
                    },
                )
                if (hasSpeechPlayback) {
                    GlassPopupItem(
                        text = autoReadText,
                        icon = if (autoReadEnabled) rememberSymbolVector(MiuixIcons.Symbol.VolumeUp) else rememberSymbolVector(MiuixIcons.Symbol.VolumeOff),
                        onClick = {
                            showMenu = false
                            speechSettings?.let { current ->
                                scope.launch {
                                    SpeechSettingsRepository.save(current.copy(chatAutoSpeak = !current.chatAutoSpeak))
                                }
                            }
                        },
                    )
                }
                GlassPopupItem(
                    text = twoPhaseText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Tune),
                    onClick = {
                        showMenu = false
                        val next = !orchestratorEnabled
                        orchestratorEnabled = next
                        Prefs.localAgentPreferences()?.edit()
                            ?.putBoolean(AgentOrchestrator.PREF_KEY, next)?.apply()
                    },
                )
                GlassPopupItem(
                    text = themeModeText,
                    icon = rememberSymbolVector(
                        when (appearance.themeMode) {
                            AppearanceThemeMode.SYSTEM -> MiuixIcons.Symbol.Tune
                            AppearanceThemeMode.LIGHT -> MiuixIcons.Symbol.DisplayBrightness
                            AppearanceThemeMode.DARK -> MiuixIcons.Symbol.Theme
                        },
                    ),
                    onClick = {
                        showMenu = false
                        scope.launch {
                            AppearanceSettingsRepository.update { current ->
                                val next = when (current.themeMode) {
                                    AppearanceThemeMode.SYSTEM -> AppearanceThemeMode.LIGHT
                                    AppearanceThemeMode.LIGHT -> AppearanceThemeMode.DARK
                                    AppearanceThemeMode.DARK -> AppearanceThemeMode.SYSTEM
                                }
                                current.copy(themeMode = next)
                            }
                        }
                    },
                )
                // 打开浏览器放最下方。
                GlassPopupItem(
                    text = openBrowserText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn),
                    onClick = {
                        showMenu = false
                        onOpenBrowser()
                    },
                )
            }
        }
    }
}

@Composable
private fun titleForRoute(route: AppRoute?): String = when (route) {
    is AppRoute.Home, is AppRoute.Browser -> ""
    is AppRoute.Terminal -> stringResource(R.string.route_terminal)
    is AppRoute.Tools -> stringResource(R.string.route_tools)
    is AppRoute.WebToolsSettings -> stringResource(R.string.web_tools_settings_title)
    is AppRoute.ConnectorCenter -> stringResource(R.string.connector_center_title)
    is AppRoute.ImageGenSettings -> stringResource(R.string.image_gen_settings_title)
    is AppRoute.ImageGenGallery -> stringResource(R.string.image_gen_gallery_title)
    is AppRoute.SelfCheck -> "功能自检"
    is AppRoute.Magpie -> "Magpie 网关"
    is AppRoute.MagpieLog -> "运行日志"
    is AppRoute.DiagnosticsPatrol -> "极致自动排查"
    is AppRoute.Skills -> stringResource(R.string.route_skills)
    is AppRoute.ScheduledTasks -> stringResource(R.string.route_scheduled_tasks)
    is AppRoute.ScheduledTaskDetail -> stringResource(R.string.route_scheduled_task_detail)
    is AppRoute.ScheduledTaskEditor -> stringResource(
        if (route.taskId.isNullOrBlank()) R.string.route_scheduled_task_new else R.string.route_scheduled_task_edit,
    )
    is AppRoute.SkillMarket -> stringResource(R.string.route_skill_market)
    is AppRoute.Subagents -> stringResource(R.string.ui_misc_route_subagents)
    is AppRoute.PromptPresets -> "提示词预设"
    is AppRoute.PromptStudio -> "提示词 Studio"
    is AppRoute.PromptEditor -> "编辑提示词"
    is AppRoute.PromptVersions -> "版本历史"
    is AppRoute.PromptTools -> "工具范围"
    is AppRoute.PromptSnapshots -> "提示词快照"
    is AppRoute.PromptSnapshotDetail -> "快照详情"
    is AppRoute.PromptPresetEditor -> "编辑预设"
    is AppRoute.PromptIntegrity -> "提示词完整性"
    is AppRoute.PromptInjection -> "提示词注入"
    is AppRoute.Knowledge -> "知识库"
    is AppRoute.ProactiveAssistant -> "主动助手"
    is AppRoute.PromptEffective -> "实际生效内容"
    is AppRoute.PromptEffectiveItem -> "分段详情"
    is AppRoute.PromptToolGroups -> "工具分组"
    is AppRoute.GitHubAccount -> "GitHub 账号"
    is AppRoute.ConversationTitleSettings -> stringResource(R.string.conversation_title_settings_title)
    is AppRoute.AssistantOverlaySettings -> stringResource(R.string.assistant_overlay_settings_title)
    is AppRoute.Characters -> stringResource(R.string.conversation_dock_characters)
    is AppRoute.CharacterDetail -> stringResource(R.string.ui_misc_route_character_detail)
    is AppRoute.CharacterEditor -> stringResource(R.string.ui_misc_route_character_editor)
    is AppRoute.CharacterPersona -> stringResource(R.string.ui_misc_route_character_persona)
    is AppRoute.CharacterMemory -> stringResource(R.string.ui_misc_route_character_memory)
    is AppRoute.Permissions -> stringResource(R.string.route_permissions)
    is AppRoute.SystemEnhance -> stringResource(R.string.route_system_enhancements)
    is AppRoute.Settings -> stringResource(R.string.route_settings)
    is AppRoute.SpeechSettings -> stringResource(R.string.speech_settings_title)
    is AppRoute.SpeechRecognition -> stringResource(R.string.speech_recognition_title)
    is AppRoute.SpeechSynthesis -> stringResource(R.string.speech_synthesis_title)
    is AppRoute.SpeechOss -> stringResource(R.string.speech_oss_title)
    is AppRoute.AppearanceSettings -> stringResource(R.string.appearance_title)
    is AppRoute.TokenUsage -> stringResource(R.string.token_usage_title)

    is AppRoute.TokenPerformanceMonitor -> stringResource(R.string.token_performance_monitor_title)
    is AppRoute.AppIconSettings -> stringResource(R.string.app_icon_settings_title)
    is AppRoute.DataBackup -> stringResource(R.string.data_backup_title)
    is AppRoute.Memory -> stringResource(R.string.route_memory)
    is AppRoute.LinuxEnvironment -> stringResource(R.string.route_linux_environment)
    is AppRoute.Workspace -> stringResource(R.string.capability_workspace)
    is AppRoute.SharedFolders -> stringResource(R.string.route_shared_folders)
    is AppRoute.LinuxFiles -> stringResource(R.string.route_linux_files)
    is AppRoute.ModelProviders -> stringResource(R.string.route_model_providers)
    is AppRoute.CommunityCatalog -> stringResource(R.string.catalog_i18n_title)
    is AppRoute.CommunityCatalogProvider -> stringResource(R.string.catalog_i18n_select_models)
    is AppRoute.McpServers -> stringResource(R.string.route_mcp_servers)
    is AppRoute.McpServerDetail -> stringResource(R.string.route_mcp_server_detail)
    is AppRoute.McpServerHost -> stringResource(R.string.mcp_host_title)
    is AppRoute.McpServerCalls -> stringResource(R.string.mcp_host_calls)
    is AppRoute.ModelProviderDetail -> stringResource(R.string.route_provider_details)
    is AppRoute.ModelProviderNew -> stringResource(R.string.route_new_provider)
    null -> stringResource(R.string.app_name)
}
