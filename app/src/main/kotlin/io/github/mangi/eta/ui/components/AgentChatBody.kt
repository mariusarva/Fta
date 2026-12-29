package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.chat.LocalWorkflowScopeId
import io.github.mangi.eta.ui.components.chat.EmptyStateSuggestionCatalog
import io.github.mangi.eta.ui.components.chat.ProactiveLeadActionBlock
import io.github.mangi.eta.ui.components.chat.ProactiveOriginAndBriefSheet
import io.github.mangi.eta.ui.components.chat.ProactiveOriginMarker
import io.github.mangi.eta.ui.components.chat.QuietDeskFocusOverviewSheet
import io.github.mangi.eta.ui.components.chat.QuietDeskFocusSubtitle
import io.github.mangi.eta.ui.components.chat.QuietDeskNoteList
import java.util.Locale
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlin.math.abs
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import io.github.mangi.eta.ui.screens.terminal.WorkspacePanelContent
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import io.github.mangi.eta.R
import androidx.compose.foundation.text.input.rememberTextFieldState
import io.github.mangi.eta.ui.app.AgentAppState
import io.github.mangi.eta.ui.components.custom.CustomContinueHandler
import io.github.mangi.eta.ui.components.custom.LocalCustomComposer
import io.github.mangi.eta.ui.components.custom.LocalCustomContinue
import io.github.mangi.eta.agent.browser.BrowserSessionSnapshot
import io.github.mangi.eta.agent.imagegen.ImageGenToolCatalog
import io.github.mangi.eta.data.model.EmptyStateSuggestionMode
import io.github.mangi.eta.data.model.ChatBackgroundType
import io.github.mangi.eta.ui.components.chat.shell.ChatBackgroundLayer
import io.github.mangi.eta.ui.components.chat.shell.ChatSurfaceRole
import io.github.mangi.eta.ui.components.chat.shell.resolveChatControlSurfaceColor
import io.github.mangi.eta.agent.media.ToolImageActivityPayload
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.repository.ConversationBranchBoundary
import io.github.mangi.eta.ui.app.AgentConversationRevisionReducer
import io.github.mangi.eta.ui.layout.rememberFloatingBottomBarInsets
import io.github.mangi.eta.ui.components.composer.ComposerOverflowDockLayout
import io.github.mangi.eta.ui.components.composer.ComposerPanelMaxHeight
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import io.github.mangi.eta.ui.components.composer.ComposerPopupOverlay
import io.github.mangi.eta.ui.model.ComposerCallbacks
import io.github.mangi.eta.ui.model.ComposerUiState
import io.github.mangi.eta.ui.markdown.StreamingMarkdownStateCache
import io.github.mangi.eta.agent.ask.AskAnswer
import io.github.mangi.eta.agent.ask.PendingAsk
import io.github.mangi.eta.agent.ask.PendingAskStore
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentContextUsageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.ConversationHistoryLoadState
import io.github.mangi.eta.ui.model.MessageEditUiState
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.ui.model.PendingImageUi
import io.github.mangi.eta.ui.model.ProactiveConversationLeadUi
import io.github.mangi.eta.ui.model.ProactiveDispatchUi
import io.github.mangi.eta.ui.model.ProactiveHomeCallbacks
import io.github.mangi.eta.ui.model.QuietDeskFocusOverviewUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.model.QueuedMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolSummaryMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.branchMessageOutline
import io.github.mangi.eta.ui.model.latestContextUsage
import io.github.mangi.eta.ui.components.SpeechAutoReadAloud
import io.github.mangi.eta.ui.components.SpeechPlaybackHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.RectangleShape
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.zIndex
import kotlin.math.exp
import kotlin.math.min
import top.yukonga.miuix.kmp.symbol.VariableSymbol

/**
 * 聊天主体：消息流 + 底部输入框。
 *
 * AI 对话使用正向时间线：第一条消息从对话区顶部开始，后续回复顺序向下追加。
 * 空 assistant 占位不参与布局，避免刚发送时出现一个无内容消息节点。
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun AgentChatBody(
    messages: List<AgentChatMessageUi>,
    modelPickerState: AgentModelPickerUiState,
    isCompacting: Boolean,
    isBranching: Boolean,
    input: String,
    isStreaming: Boolean,
    reasoningEffort: ReasoningEffort,
    availableReasoningEfforts: List<ReasoningEffort>,
    pendingImages: List<PendingImageUi>,
    pendingFileReferences: List<PendingFileReferenceUi>,
    queuedMessages: List<QueuedMessageUi> = emptyList(),
    inputSyncVersion: Int = 0,
    focusInputOnSync: Boolean = true,
    messageEdit: MessageEditUiState?,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onCompactContext: () -> Unit,
    onOpenTokenUsage: () -> Unit = {},
    canCompactContext: Boolean,
    onModelSelected: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onInterruptAndSubmit: (String) -> Unit = onSubmit,
    onSteerQueuedMessage: (String) -> Unit = {},
    onRecallQueuedMessage: (String, String) -> Unit = { _, _ -> },
    onRemoveQueuedMessage: (String) -> Unit = {},
    onStop: () -> Unit,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    isRunPaused: Boolean = false,
    onInject: () -> Unit = {},
    onAttachImage: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onEditMessage: (String) -> Unit,
    onCancelMessageEdit: () -> Unit,
    onDeleteMessage: (String) -> Unit,
    onRegenerateMessage: (String) -> Unit,
    onBranchMessage: (String) -> Unit,
    onSelectReplyCandidate: (String, Int) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onRunTraceClick: () -> Unit,
    onOpenBrowser: () -> Unit,
    hasEarlierMessages: Boolean = false,
    messageStartIndex: Int = 0,
    historyLoadState: ConversationHistoryLoadState = ConversationHistoryLoadState.Idle,
    onLoadEarlierMessages: () -> Unit = {},
    onHistoryViewportChanged: (Boolean) -> Unit = {},
    proactiveLead: ProactiveConversationLeadUi? = null,
    quietDeskDispatches: List<ProactiveDispatchUi> = emptyList(),
    focusOverview: QuietDeskFocusOverviewUi = QuietDeskFocusOverviewUi(),
    proactiveCallbacks: ProactiveHomeCallbacks = ProactiveHomeCallbacks.Empty,
    isDrawerOpen: Boolean = false,
    composerState: ComposerUiState = ComposerUiState(),
    composerCallbacks: ComposerCallbacks = ComposerCallbacks.Empty,
    topInset: Dp = 0.dp,
    inputPrediction: String? = null,
    modifier: Modifier = Modifier,
    conversationId: String = "",
    /** 会话状态宿主：快捷菜单的「引用追问 / 在新对话中继续」需要它。 */
    appState: AgentAppState? = null,
    /** 新建纯聊天会话：三页 Pager 右页的入口按钮。 */
    onNewChatOnlyConversation: () -> Unit = {},
    /** 从纯聊天页滑回时恢复原会话。 */
    onRestoreConversation: (String) -> Unit = {},
    /** 当前页索引，与顶栏图标共享。 */
    currentPage: Int = 0,
    onPageChanged: (Int) -> Unit = {},
    /** 打开侧边工作台：文件浏览页左滑时用。 */
    onOpenConversationPane: () -> Unit = {},
    /** 当前会话是否为纯聊天会话。 */
    chatOnly: Boolean = false,
) {
    // 轮次导航读全库用户消息：消息本身是分页加载的，按已加载消息切轮次会让长会话少算前面的轮。
    val appContext = LocalContext.current.applicationContext
    var allTurns by remember(conversationId) { mutableStateOf<List<ChatTurnEntry>>(emptyList()) }
    LaunchedEffect(conversationId, isStreaming) {
        if (conversationId.isBlank()) return@LaunchedEffect
        val digests = withContext(Dispatchers.IO) {
            runCatching {
                io.github.mangi.eta.data.db.EtaDatabase.get(appContext)
                    .conversationDao()
                    .userMessageDigests(conversationId)
            }.getOrDefault(emptyList())
        }
        allTurns = digests.mapIndexed { index, digest ->
            ChatTurnEntry(
                index = index + 1,
                firstMessageId = digest.id,
                preview = digest.content.trim(),
                timestampMillis = digest.createdAt,
            )
        }
    }
    // 轮次横条在输入栏上方，点击某一轮时把目标 id 交给消息区执行跳转。
    var pendingJumpMessageId by remember(conversationId) { mutableStateOf<String?>(null) }
    val visibleMessages = remember(messages, messageEdit?.targetMessageId, messageEdit?.preserveFollowingMessages) {
        AgentConversationRevisionReducer.visibleMessagesForEdit(
            messages = messages,
            targetMessageId = messageEdit?.takeUnless { it.preserveFollowingMessages }?.targetMessageId,
        ).filterNot { message ->
            message is AgentMessageUi && message.content.isBlank()
        }
    }
    val startsAtTopForProactive = proactiveLead != null &&
        !isStreaming &&
        !hasEarlierMessages &&
        visibleMessages.none { it is UserMessageUi }
    val initialScrollIndex = remember {
        if (startsAtTopForProactive) {
            0
        } else {
            visibleMessages.toTimelineEntries().size +
                (if (proactiveLead != null && !hasEarlierMessages) 1 else 0)
        }
    }
    val scrollState = rememberLazyListState(initialFirstVisibleItemIndex = initialScrollIndex)
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val isKeyboardVisible = imeBottomPx > 0
    val browserSnapshot = LocalAgentBrowserSession.current?.snapshots?.collectAsState()?.value
        ?: BrowserSessionSnapshot()
    val contextUsage = remember(messages, modelPickerState.selectedModel) {
        latestContextUsage(messages, modelPickerState.selectedModel)
    }
    val currentBrowserMessageId = remember(
        visibleMessages,
        browserSnapshot.available,
        browserSnapshot.lastAgentRunId,
        browserSnapshot.lastAgentToolCallId,
    ) {
        val runId = browserSnapshot.lastAgentRunId
        val toolCallId = browserSnapshot.lastAgentToolCallId
        if (!browserSnapshot.available || runId == null || toolCallId == null) {
            null
        } else {
            visibleMessages.lastOrNull { message ->
                message is ToolActivityMessageUi &&
                    message.toolName == "browser_use" &&
                    message.id.startsWith("$runId-tool-") &&
                    message.id.endsWith("-$toolCallId")
            }?.id
        }
    }
    var sentFromKeyboard by remember { mutableStateOf(false) }
    var keepBottomAnchored by rememberSaveable { mutableStateOf(!startsAtTopForProactive) }

    LaunchedEffect(isStreaming) {
        if (isStreaming && sentFromKeyboard) {
            keyboard?.hide()
            sentFromKeyboard = false
        }
    }

    LaunchedEffect(isDrawerOpen) {
        if (isDrawerOpen) {
            keyboard?.hide()
        }
    }

    val compactionHistoryIndex = remember(appState?.homeState?.history) {
        extractCompactionHistoryIndex(appState?.homeState?.history.orEmpty())
    }
    CompositionLocalProvider(
        LocalCompactionHistorySummaries provides compactionHistoryIndex,
        LocalWorkflowScopeId provides conversationId,
    ) {
    SpeechPlaybackHost {
        SpeechAutoReadAloud(messages = messages, isStreaming = isStreaming)
        AgentChatScaffold(
            appState = appState,
            onNewChatOnlyConversation = onNewChatOnlyConversation,
            onRestoreConversation = onRestoreConversation,
            currentPage = currentPage,
            onPageChanged = onPageChanged,
            onOpenConversationPane = onOpenConversationPane,
            chatOnly = chatOnly,
            allTurns = allTurns,
            pendingJumpMessageId = pendingJumpMessageId,
            onJumpHandled = { pendingJumpMessageId = null },
            onJumpRequest = { pendingJumpMessageId = it },
            visibleMessages = visibleMessages,
            hasMessages = visibleMessages.isNotEmpty() || hasEarlierMessages,
            scrollState = scrollState,
            input = input,
            conversationId = conversationId,
            appContext = appContext,
            modelPickerState = modelPickerState,
            isCompacting = isCompacting,
            isBranching = isBranching,
            contextUsage = contextUsage,
            isStreaming = isStreaming,
            reasoningEffort = reasoningEffort,
            availableReasoningEfforts = availableReasoningEfforts,
            pendingImages = pendingImages,
            pendingFileReferences = pendingFileReferences,
            queuedMessages = queuedMessages,
            inputSyncVersion = inputSyncVersion,
            focusInputOnSync = focusInputOnSync,
            messageEdit = messageEdit,
            showEmptySuggestions = !isKeyboardVisible,
            keepBottomAnchored = keepBottomAnchored,
            onBottomAnchorChanged = { keepBottomAnchored = it },
            onSubmit = { text ->
                sentFromKeyboard = true
                // 发送即重新锚定底部：用户从历史上方直接发送时，同帧内 isStreaming 与
                // 新消息一起到位，立即回到底部并恢复后续的流式平滑跟底。
                keepBottomAnchored = true
                onSubmit(text)
            },
            onInterruptAndSubmit = { text ->
                sentFromKeyboard = true
                keepBottomAnchored = true
                onInterruptAndSubmit(text)
            },
            onSteerQueuedMessage = { id ->
                keepBottomAnchored = true
                onSteerQueuedMessage(id)
            },
            onRecallQueuedMessage = onRecallQueuedMessage,
            onRemoveQueuedMessage = onRemoveQueuedMessage,
            onReasoningEffortChange = onReasoningEffortChange,
            onCompactContext = onCompactContext,
            onOpenTokenUsage = onOpenTokenUsage,
            canCompactContext = canCompactContext,
            onModelSelected = onModelSelected,
            onStop = onStop,
            onPause = onPause,
            onResume = onResume,
            isRunPaused = isRunPaused,
            onInject = onInject,
            onAttachImage = onAttachImage,
            onRemoveImage = onRemoveImage,
            onAttachFiles = onAttachFiles,
            onAttachFolder = onAttachFolder,
            onAttachFilePath = onAttachFilePath,
            onRemoveFileReference = onRemoveFileReference,
            onEditMessage = onEditMessage,
            onCancelMessageEdit = onCancelMessageEdit,
            onDeleteMessage = onDeleteMessage,
            onRegenerateMessage = onRegenerateMessage,
            onBranchMessage = onBranchMessage,
            onSelectReplyCandidate = onSelectReplyCandidate,
            onSuggestionClick = onSuggestionClick,
            onRunTraceClick = onRunTraceClick,
            onOpenBrowser = onOpenBrowser,
            currentBrowserMessageId = currentBrowserMessageId,
            hasEarlierMessages = hasEarlierMessages,
            messageStartIndex = messageStartIndex,
            historyLoadState = historyLoadState,
            onLoadEarlierMessages = onLoadEarlierMessages,
            onHistoryViewportChanged = onHistoryViewportChanged,
            proactiveLead = proactiveLead,
            quietDeskDispatches = quietDeskDispatches,
            focusOverview = focusOverview,
            proactiveCallbacks = proactiveCallbacks,
            composerState = composerState,
            composerCallbacks = composerCallbacks,
            isDrawerOpen = isDrawerOpen,
            topInset = topInset,
            inputPrediction = inputPrediction,
            modifier = modifier,
        )
    }
    }
}

private val ChatInputTopPadding = 12.dp

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun AgentChatScaffold(
    visibleMessages: List<AgentChatMessageUi>,
    hasMessages: Boolean,
    scrollState: LazyListState,
    input: String,
    /** 当前会话 ID 与上下文：用于挂载 ask_user 提问卡。 */
    conversationId: String,
    appContext: android.content.Context,
    modelPickerState: AgentModelPickerUiState,
    isCompacting: Boolean,
    isBranching: Boolean,
    contextUsage: AgentContextUsageUi,
    isStreaming: Boolean,
    reasoningEffort: ReasoningEffort,
    availableReasoningEfforts: List<ReasoningEffort>,
    pendingImages: List<PendingImageUi>,
    pendingFileReferences: List<PendingFileReferenceUi>,
    queuedMessages: List<QueuedMessageUi>,
    inputSyncVersion: Int,
    focusInputOnSync: Boolean,
    messageEdit: MessageEditUiState?,
    showEmptySuggestions: Boolean,
    keepBottomAnchored: Boolean,
    onBottomAnchorChanged: (Boolean) -> Unit,
    onSubmit: (String) -> Unit,
    onInterruptAndSubmit: (String) -> Unit,
    onSteerQueuedMessage: (String) -> Unit,
    onRecallQueuedMessage: (String, String) -> Unit,
    onRemoveQueuedMessage: (String) -> Unit,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onCompactContext: () -> Unit,
    onOpenTokenUsage: () -> Unit = {},
    canCompactContext: Boolean,
    onModelSelected: (String) -> Unit,
    onStop: () -> Unit,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    isRunPaused: Boolean = false,
    onInject: () -> Unit = {},
    onAttachImage: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onEditMessage: (String) -> Unit,
    onCancelMessageEdit: () -> Unit,
    onDeleteMessage: (String) -> Unit,
    onRegenerateMessage: (String) -> Unit,
    onBranchMessage: (String) -> Unit,
    onSelectReplyCandidate: (String, Int) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onRunTraceClick: () -> Unit,
    onOpenBrowser: () -> Unit,
    currentBrowserMessageId: String?,
    hasEarlierMessages: Boolean,
    messageStartIndex: Int,
    historyLoadState: ConversationHistoryLoadState,
    onLoadEarlierMessages: () -> Unit,
    onHistoryViewportChanged: (Boolean) -> Unit,
    proactiveLead: ProactiveConversationLeadUi?,
    quietDeskDispatches: List<ProactiveDispatchUi>,
    focusOverview: QuietDeskFocusOverviewUi,
    proactiveCallbacks: ProactiveHomeCallbacks,
    topInset: Dp,
    inputPrediction: String? = null,
    composerState: ComposerUiState = ComposerUiState(),
    composerCallbacks: ComposerCallbacks = ComposerCallbacks.Empty,
    isDrawerOpen: Boolean = false,
    modifier: Modifier = Modifier,
    allTurns: List<ChatTurnEntry> = emptyList(),
    pendingJumpMessageId: String? = null,
    onJumpHandled: () -> Unit = {},
    onJumpRequest: (String) -> Unit = {},
    /** 会话状态宿主：快捷菜单的引用/续写需要。 */
    appState: AgentAppState? = null,
    /** 新建纯聊天会话：三页 Pager 右页的入口按钮。 */
    onNewChatOnlyConversation: () -> Unit = {},
    /** 从纯聊天页滑回时恢复原会话。 */
    onRestoreConversation: (String) -> Unit = {},
    /** 当前页索引，与顶栏图标共享。 */
    currentPage: Int = 0,
    onPageChanged: (Int) -> Unit = {},
    /** 打开侧边工作台：文件浏览页左滑时用。 */
    onOpenConversationPane: () -> Unit = {},
    /** 当前会话是否为纯聊天会话。 */
    chatOnly: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    // 轮次把手的数据源：空会话时为空列表，用于决定是否渲染插槽。
    val turnHandleTurns = remember(visibleMessages, allTurns) {
        if (allTurns.isNotEmpty()) allTurns else visibleMessages.toChatTurns()
    }
    val chatBackdrop = rememberGlassBackdrop()
    val bottomBarInsets = rememberFloatingBottomBarInsets(
        baseInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom),
        fixedBottomPadding = 10.dp,
    )
    var inputBarHeightPx by remember { mutableIntStateOf(0) }
    val inputTopMargin = ChatInputTopPadding

    // 把手与面板分处两行，共享同一份展开状态。
    val turnNavigatorState = rememberChatTurnNavigatorState()

    // 会话快捷菜单需要的两个宿主：
    // - composer：引用追问要写进底部同一个输入框；
    // - continue：引用续写 / 在新对话中继续要用到 AgentAppState。
    val customComposer = rememberTextFieldState()
    val customContinueScope = rememberCoroutineScope()
    val customContinueHandler = remember(appState, customComposer, customContinueScope) {
        appState?.let { CustomContinueHandler(it, customComposer, customContinueScope) }
    }

    // 待答问题卡片：直接订阅 Store 的变化流。
    // 之前靠 LaunchedEffect(conversationId, visibleMessages.size) 重新读取，
    // 但换卡时用户往往还没发新消息 → size 不变 → 不重跑 → 界面继续显示旧卡。
    // 实测：模型发来多选卡，屏幕上还是上一张单选卡，点一下立即提交。
    PendingAskStore.init(appContext)
    val allPendings by PendingAskStore.pendings.collectAsState()
    val pendingAsk: PendingAsk? = remember(allPendings, conversationId) {
        if (conversationId.isBlank()) null
        else allPendings.firstOrNull { it.conversationId == conversationId }
    }
    // 卡片内正在自由输入时收起底部输入栏：否则屏上会有两个可写区域。
    var askEditing by remember(conversationId) { mutableStateOf(false) }

    // 横向 Pager 状态提到 Scaffold 之前：底部栏的渐变模糊需要知道对话页是否停稳，
    // 只有停稳后才允许采样 chatBackdrop（滑动中途采样会拿到半途位置的旧帧）。
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = currentPage,
        pageCount = { ChatPage.entries.size },
    )
    var pagerScrollInProgress by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.collect { pagerScrollInProgress = it }
    }
    val chatBackdropActive = !pagerScrollInProgress &&
        pagerState.currentPage == ChatPage.CONVERSATION.ordinal

    // 轮次面板与 Token 用量卡片弹出时，消息区按它们上报的高度收缩避让。
    val chatOverlayAvoid = remember { ChatOverlayAvoidState() }

    CompositionLocalProvider(
        LocalCustomComposer provides customComposer,
        LocalCustomContinue provides customContinueHandler,
        LocalChatOverlayAvoid provides chatOverlayAvoid,
    ) {
    ComposerOverflowDockLayout(
        imeAvoidanceEnabled = !isDrawerOpen,
        bottomBarInsets = bottomBarInsets,
        anchorHeightPx = { inputBarHeightPx },
        topSafeInset = topInset,
        topMargin = inputTopMargin,
        modifier = modifier,
        stageContent = {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(
            left = 0.dp,
            top = 0.dp,
            right = 0.dp,
            bottom = 0.dp,
        ),
        bottomBar = {
            // 输入栏与轮次把手属于「对话页」，不随 Pager 滑动。
            // 之前无条件渲染：滑到文件页/纯聊天页时它仍停在原地，
            // 左下角的轮次把手看起来就是一块残留。
            if (currentPage != ChatPage.WORKSPACE.ordinal) {
            Column(modifier = Modifier.fillMaxWidth()) {
            // 待答问题卡片已移到消息流内部（见下方 LazyColumn 的 ask-card item）：
            // 之前挂在 bottomBar 上，未作答时会一直悬浮在输入框上方，挡住输入和阅读。
            // 现在跟着内容滚动，答完也不消失，留在原位置供回看。
            // 展开的轮次面板放在这里，铺满整行（与改造前一致）。
            ChatTurnPanel(
                messages = visibleMessages,
                state = turnNavigatorState,
                onJumpToMessage = onJumpRequest,
                allTurns = allTurns,
                onDeleteTurn = { messageId -> onDeleteMessage(messageId) },
            )
            // 卡片内正在输入时让位：避免两个可写区域同时在场。
            if (!askEditing) {
            TaskProgressBar(
                conversationId = conversationId,
                isStreaming = isStreaming,
                isRunPaused = isRunPaused,
                onPause = onPause,
                onResume = onResume,
            )
            AgentChatBottomBar(
                conversationKey = conversationId,
                minInputTop = topInset + inputTopMargin,
                inputPrediction = inputPrediction,
                input = input,
                isCompacting = isCompacting,
                contextUsage = contextUsage,
                showContextUsage = hasMessages,
                isStreaming = isStreaming,
                reasoningEffort = reasoningEffort,
                availableReasoningEfforts = availableReasoningEfforts,
                pendingImages = pendingImages,
                pendingFileReferences = pendingFileReferences,
                queuedMessages = queuedMessages,
                inputSyncVersion = inputSyncVersion,
                focusInputOnSync = focusInputOnSync,
                messageEdit = messageEdit,
                glassBackdrop = chatBackdrop,
                backdropReady = chatBackdropActive,
                composerState = composerState,
                composerCallbacks = composerCallbacks,
                onInputBarHeightChanged = { inputBarHeightPx = it },
                bottomBarInsetsOverride = bottomBarInsets,
                onSubmit = onSubmit,
                onInterruptAndSubmit = onInterruptAndSubmit,
                onSteerQueuedMessage = onSteerQueuedMessage,
                onRecallQueuedMessage = onRecallQueuedMessage,
                onRemoveQueuedMessage = onRemoveQueuedMessage,
                onReasoningEffortChange = onReasoningEffortChange,
                onCompactContext = onCompactContext,
                onOpenTokenUsage = onOpenTokenUsage,
                canCompactContext = canCompactContext,
                onStop = onStop,
                onPause = onPause,
                onResume = onResume,
                isRunPaused = isRunPaused,
                onInject = onInject,
                onAttachImage = onAttachImage,
                onRemoveImage = onRemoveImage,
                onAttachFiles = onAttachFiles,
                onAttachFolder = onAttachFolder,
                onAttachFilePath = onAttachFilePath,
                onRemoveFileReference = onRemoveFileReference,
                onCancelMessageEdit = onCancelMessageEdit,
                // 输入框内部左上的速度读数：取最近一条带性能统计的消息。
                // usage 只在 AgentMessageUi / SystemNoticeMessageUi 上，接口层没有，需按类型取。
                latestUsage = remember(visibleMessages) {
                    visibleMessages.asReversed().firstNotNullOfOrNull { message ->
                        when (message) {
                            is AgentMessageUi -> message.usage?.takeIf { it.hasPerformanceStats }
                            is SystemNoticeMessageUi -> message.usage?.takeIf { it.hasPerformanceStats }
                            else -> null
                        }
                    }
                },
                // 只有把手进插槽（与能力胶囊同一行、居中）；面板在 bottomBar 里铺满整行。
                // 空会话时不传插槽：ChatTurnHandle 内部虽然会 return，
                                topStartSlot = turnHandleTurns.takeIf { it.isNotEmpty() }?.let {
                    {
                        ChatTurnHandle(
                            turns = it,
                            state = turnNavigatorState,
                        )
                    }
                },
            )
            }
            }
            }
        },
    ) { innerPadding ->
        val bottomPadding = innerPadding.calculateBottomPadding()
        // 三页横向 Pager：左=工作文件夹，中=对话，右=纯聊天。
        // 输入栏在 Scaffold.bottomBar 里，不随页面平移；这里只翻内容区。
        // 页索引与顶栏图标共享同一份状态：顶栏高亮跟着滑动走，点图标也能翻页。
        // 滑动 → 通知外部；外部改动（点图标）→ 滚过去。
        LaunchedEffect(pagerState.currentPage) {
            onPageChanged(pagerState.currentPage)
        }
        LaunchedEffect(currentPage) {
            if (currentPage != pagerState.currentPage) {
                pagerState.animateScrollToPage(currentPage)
            }
        }
        // backdrop 捕获挂在固定全屏 Box 上（Pager 外层），不随页面平移：
        // 之前挂在 Pager 页内，从文件区滑回时记录层停在半途位置，
        // 底部输入栏的渐变模糊按窗口坐标采样就会错位、露出未模糊的旧帧。
        // 滑动未停稳时不挂捕获，停稳后重新录制当帧。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .captureGlassBackdrop(if (chatBackdropActive) chatBackdrop else null),
        ) {
        androidx.compose.foundation.pager.HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            // 关闭越界回弹，避免最后一页继续拖动时露出空白。
            overscrollEffect = null,
            // 手势完全自管，内置手势常关。
            // 之前写成跟随 lock 状态，滚动内容时反复切换会触发 Pager 重组而掉帧。
            userScrollEnabled = false,
        ) { page ->
            when (ChatPage.entries[page]) {
                ChatPage.WORKSPACE -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = topInset, bottom = bottomPadding),
                    ) {
                        WorkspacePanelContent()
                    }
                }
                ChatPage.CONVERSATION -> {
                    Box(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val chatBg = LocalAppearanceSettings.current.chatBackground
                        if (chatBg.type != ChatBackgroundType.NONE) {
                            ChatBackgroundLayer(settings = chatBg, modifier = Modifier.fillMaxSize())
                        }
                        if (!hasMessages) {
                            EmptyChatState(
                                showSuggestions = showEmptySuggestions,
                                onSuggestionClick = onSuggestionClick,
                                quietDeskDispatches = quietDeskDispatches,
                                focusOverview = focusOverview,
                                proactiveCallbacks = proactiveCallbacks,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = topInset, bottom = bottomPadding),
                            )
                        } else {
                            AgentConversationMessages(
                                pendingAsk = pendingAsk,
                                onAskEditingChanged = { askEditing = it },
                                onAskAnswered = { answered ->
                                    // 状态由 PendingAskStore.pendings 推回，这里只负责回灌消息。
                                    // 用户选了答案才算真的回了话；跳过不发消息。
                                    val answer = answered.answer
                                    // 守卫确认卡由同一 run 内等待处理，不再额外发用户消息。
                                    if (answer != null && !answer.skipped && answer.labels.isNotEmpty() &&
                                        !answered.token.startsWith("guard-")
                                    ) {
                                        onBottomAnchorChanged(true)
                                        onSubmit(answer.labels.joinToString("、"))
                                    }
                                },
                                visibleMessages = visibleMessages,
                                scrollState = scrollState,
                                allTurns = allTurns,
                                pendingJumpMessageId = pendingJumpMessageId,
                                onJumpHandled = onJumpHandled,
                                isStreaming = isStreaming,
                                topInset = topInset,
                                bottomInset = bottomPadding,
                                overlayAvoidPx = chatOverlayAvoid.panelHeightPx + chatOverlayAvoid.popoverHeightPx,
                                panelInsetPx = chatOverlayAvoid.panelHeightPx,
                                keepBottomAnchored = keepBottomAnchored,
                                onBottomAnchorChanged = onBottomAnchorChanged,
                                onSuggestionClick = onSuggestionClick,
                                onRunTraceClick = onRunTraceClick,
                                onOpenBrowser = onOpenBrowser,
                                onEditMessage = onEditMessage,
                                onDeleteMessage = onDeleteMessage,
                                onRegenerateMessage = onRegenerateMessage,
                                onBranchMessage = onBranchMessage,
                                onSelectReplyCandidate = onSelectReplyCandidate,
                                onEditGeneratedImage = onAttachImage,
                                messageActionsEnabled = !isStreaming && !isCompacting && !isBranching && messageEdit == null,
                                editTargetMessageId = messageEdit?.targetMessageId,
                                currentBrowserMessageId = currentBrowserMessageId,
                                hasEarlierMessages = hasEarlierMessages,
                                messageStartIndex = messageStartIndex,
                                historyLoadState = historyLoadState,
                                onLoadEarlierMessages = onLoadEarlierMessages,
                                onHistoryViewportChanged = onHistoryViewportChanged,
                                proactiveLead = proactiveLead,
                                proactiveCallbacks = proactiveCallbacks,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
        }
    }
    },
        overlayContent = {
            ComposerPopupOverlay(
                state = composerState.popup,
                callbacks = composerCallbacks,
                backdrop = chatBackdrop,
            )
        },
    )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun AgentConversationMessages(
    visibleMessages: List<AgentChatMessageUi>,
    scrollState: LazyListState,
    allTurns: List<ChatTurnEntry> = emptyList(),
    pendingJumpMessageId: String? = null,
    onJumpHandled: () -> Unit = {},
    isStreaming: Boolean,
    bottomInset: Dp,
    /** 底部浮层（轮次面板 + Token 用量卡片）遮挡总高度（px）：消息区收缩到浮层上方。 */
    overlayAvoidPx: Int = 0,
    /** 其中已计入 [bottomInset] 的部分（轮次面板高度，px），避免重复计算。 */
    panelInsetPx: Int = 0,
    keepBottomAnchored: Boolean,
    onBottomAnchorChanged: (Boolean) -> Unit,
    assistantOverlay: Boolean = false,
    topInset: Dp = 0.dp,
    onSuggestionClick: (String) -> Unit = {},
    onRunTraceClick: () -> Unit = {},
    onOpenBrowser: () -> Unit = {},
    onEditMessage: (String) -> Unit = {},
    onDeleteMessage: (String) -> Unit = {},
    onRegenerateMessage: (String) -> Unit = {},
    onBranchMessage: (String) -> Unit = {},
    onSelectReplyCandidate: (String, Int) -> Unit = { _, _ -> },
    /** 待答问题卡片：作为消息流的一个条目渲染，跟着内容滚动。 */
    pendingAsk: PendingAsk? = null,
    onAskAnswered: (PendingAsk) -> Unit = {},
    /** 卡片内正在输入：宿主据此收起底部输入框，避免两个可写区域同时在场。 */
    onAskEditingChanged: (Boolean) -> Unit = {},
    onEditGeneratedImage: ((String) -> Unit)? = null,
    messageActionsEnabled: Boolean = false,
    editTargetMessageId: String? = null,
    currentBrowserMessageId: String? = null,
    hasEarlierMessages: Boolean = false,
    messageStartIndex: Int = 0,
    historyLoadState: ConversationHistoryLoadState = ConversationHistoryLoadState.Idle,
    onLoadEarlierMessages: () -> Unit = {},
    onHistoryViewportChanged: (Boolean) -> Unit = {},
    proactiveLead: ProactiveConversationLeadUi? = null,
    proactiveCallbacks: ProactiveHomeCallbacks = ProactiveHomeCallbacks.Empty,
    modifier: Modifier = Modifier,
) {
    // 上一版条目只作复用比对，不参与组合观察。
    val timelineCache = remember { TimelineEntriesCache() }
    val timelineEntries = remember(visibleMessages, pendingAsk) {
        visibleMessages.toTimelineEntries(previous = timelineCache.entries)
            .insertAskCard(pendingAsk)
    }
    SideEffect { timelineCache.entries = timelineEntries }

    // 轮次横条点某一轮：先把目标从历史里按页加载出来，再滚过去。
    //
    // 这里必须用 rememberUpdatedState 读 timelineEntries / hasEarlierMessages：
    // LaunchedEffect 的 key 只有 pendingJumpMessageId，加载出新的历史页后它不会重启，
    // 直接捕获的参数值永远是点击那一刻的旧快照，indexOfTarget() 就永远找不到目标，
    // 表现为「轮次多了点上面的轮次没反应」。
    val latestTimelineEntries by rememberUpdatedState(timelineEntries)
    val latestHasEarlier by rememberUpdatedState(hasEarlierMessages)
    val latestMessageCount by rememberUpdatedState(visibleMessages.size)
    LaunchedEffect(pendingJumpMessageId) {
        val targetId = pendingJumpMessageId ?: return@LaunchedEffect
        fun indexOfTarget(): Int = latestTimelineEntries.indexOfFirst { entry ->
            when (entry) {
                is AgentTimelineEntry.Message -> entry.message.id == targetId
                is AgentTimelineEntry.WorkProcess -> entry.messages.any { it.id == targetId }
                // 提问卡不是消息，永远不会是跳转目标。
                is AgentTimelineEntry.Ask -> false
                is AgentTimelineEntry.ToolMedia -> entry.message.id == targetId
            }
        }
        var guard = 0
        var lastCount = latestMessageCount
        while (indexOfTarget() < 0 && latestHasEarlier && guard++ < 120) {
            onLoadEarlierMessages()
            // 等这一页真的落地：消息数变化或超时都继续，比固定 delay 稳。
            var waited = 0
            while (latestMessageCount == lastCount && waited < 600) {
                delay(50)
                waited += 50
            }
            lastCount = latestMessageCount
            delay(80)
        }
        val target = indexOfTarget()
        if (target >= 0) {
            // scrollToItem 是同步落位，animateScrollToItem 在目标距当前很远时
            // 会被历史分页的布局抖动打断，长会话里表现为「点了没过去」。
            scrollState.scrollToItem(target)
        }
        onJumpHandled()
    }
    val activeWorkProcessKey = if (isStreaming) {
        timelineEntries
            .dropLastWhile { it is AgentTimelineEntry.ToolMedia }
            .lastOrNull()
            .let { it as? AgentTimelineEntry.WorkProcess }
            ?.key
    } else {
        null
    }
    // 本轮（最后一条用户消息之后）的末尾工作过程：会话运行期间即使末尾条目已经变成流式正文
    // 或提问卡，它仍属于进行中的本轮，标题必须保持进行态而不是落回完成摘要。
    val trailingWorkProcessKey = remember(timelineEntries) {
        val lastUserIndex = timelineEntries.indexOfLast { entry ->
            entry is AgentTimelineEntry.Message && entry.message is UserMessageUi
        }
        val lastWorkIndex = timelineEntries.indexOfLast { it is AgentTimelineEntry.WorkProcess }
        if (lastWorkIndex > lastUserIndex) {
            (timelineEntries[lastWorkIndex] as AgentTimelineEntry.WorkProcess).key
        } else {
            null
        }
    }
    // 复制按钮只出现在每轮对话的最终结果上，中间步骤的过渡文本不提供复制入口。
    // 流式进行中当前这一轮尚未收尾，此时的“最后一条正文”只是中间步骤，不标记。
    val finalResultMessageIds = remember(visibleMessages, isStreaming) {
        resolveFinalResultMessageIds(visibleMessages, isStreaming = isStreaming)
    }
    val branchMessageIds = remember(visibleMessages, isStreaming) {
        ConversationBranchBoundary.eligibleMessageIds(visibleMessages.branchMessageOutline(), running = isStreaming)
    }
    // 流式消息的渲染会话按 id 提升到列表层持有：item 滚出视口被 LazyColumn 销毁后，
    // 滑回时复用同一解析会话与打字机进度，避免整段内容重新解析并重放显现动画。
    val streamingMarkdownCache = remember { StreamingMarkdownStateCache() }
    val streamingMarkdownStates = streamingMarkdownCache.states
    val streamingMessageIds = remember(visibleMessages) {
        visibleMessages.mapNotNullTo(mutableSetOf()) { message ->
            when (message) {
                is AgentMessageUi -> message.id.takeIf { message.isStreaming }
                is ThinkingMessageUi -> message.id.takeIf { message.isStreaming }
                else -> null
            }
        }.also { ids ->
            ids.forEach { streamingMarkdownCache.getOrCreate(it) }
        }
    }
    LaunchedEffect(streamingMarkdownCache, streamingMessageIds) {
        snapshotFlow { streamingMarkdownCache.unusedMessageIds(streamingMessageIds) }
            .collect { unused ->
                if (unused.isNotEmpty()) streamingMarkdownCache.discardUnused(streamingMessageIds)
            }
    }
    val openingProactiveReplyId = remember(
        visibleMessages,
        proactiveLead,
        isStreaming,
        hasEarlierMessages,
        assistantOverlay,
    ) {
        if (assistantOverlay || proactiveLead == null || hasEarlierMessages) {
            null
        } else {
            val openingSegment = visibleMessages.takeWhile { it !is UserMessageUi }
            val openingAgentReply = openingSegment.filterIsInstance<AgentMessageUi>().lastOrNull()
            openingAgentReply?.takeIf { !it.isStreaming }?.id
        }
    }
    var showProactiveSheet by remember { mutableStateOf(false) }
    var sheetIncludeOrigin by remember { mutableStateOf(true) }
    var sheetBriefSlug by remember { mutableStateOf<String?>(null) }
    // 浮层弹出/收起时：若原本跟随底部，滚到末尾把消息让到浮层上方；
    // 收缩后的 LazyColumn 已裁掉遮挡区，上翻查看历史时也不会把文字画到浮层后面。
    val latestKeepBottomForAvoid by rememberUpdatedState(keepBottomAnchored)
    LaunchedEffect(overlayAvoidPx) {
        if (overlayAvoidPx > 0 && latestKeepBottomForAvoid) {
            withFrameNanos { }
            // 此时 historyPaging 尚未建立（分页器在后面声明），直接按当前完整条数定位底部哨兵：
            // 有更早历史时不再渲染 proactive 起始标记，条数口径与 bottomItemIndex 一致。
            val targetIndex = latestTimelineEntries.size +
                if (!assistantOverlay && proactiveLead != null && !hasEarlierMessages) 1 else 0
            scrollState.scrollToItem(targetIndex)
        }
    }
    val scrollDragging by scrollState.interactionSource.collectIsDraggedAsState()
    // 右侧滚动条拖动不产生 drag interaction，单独接进来，避免拖动期间被自动跟底拉回。
    var railDragging by remember { mutableStateOf(false) }
    val isUserDragging = scrollDragging || railDragging
    val isAtBottom by remember(scrollState) {
        derivedStateOf { !scrollState.canScrollForward }
    }
    val isListMeasured by remember(scrollState) {
        derivedStateOf {
            scrollState.layoutInfo.let { it.totalItemsCount > 0 && it.viewportEndOffset > it.viewportStartOffset }
        }
    }
    val densityScale = LocalDensity.current.density
    var expandSuppressVersion by remember { mutableIntStateOf(0) }
    var suppressAutoReanchor by remember { mutableStateOf(false) }

    LaunchedEffect(expandSuppressVersion) {
        if (expandSuppressVersion == 0) return@LaunchedEffect
        suppressAutoReanchor = true
        delay(EXPAND_REANCHOR_SUPPRESS_MS)
        suppressAutoReanchor = false
    }

    val onExpandItem = remember(onBottomAnchorChanged) {
        {
            suppressAutoReanchor = true
            expandSuppressVersion += 1
            onBottomAnchorChanged(false)
        }
    }
    val workCollapseRegistry = remember { WorkProcessCollapseRegistry() }
    // 悬浮「收起」胶囊与展开末尾「收起步骤」行互斥：末尾行在视口内时隐藏胶囊，滚出视口后胶囊出现。
    val showFloatingCollapse by remember(workCollapseRegistry, scrollState) {
        derivedStateOf {
            val expandedIds = workCollapseRegistry.expandedIds
            val layoutInfo = scrollState.layoutInfo
            val footerVisible = isCollapseFooterVisible(
                visibleItemKeysAndEnds = layoutInfo.visibleItemsInfo.map { it.key to (it.offset + it.size) },
                expandedIds = expandedIds,
                viewportEndOffset = layoutInfo.viewportEndOffset,
            )
            shouldShowFloatingCollapse(expandedIds.size, footerVisible)
        }
    }

    LaunchedEffect(
        isListMeasured,
        isUserDragging,
        isAtBottom,
        keepBottomAnchored,
        suppressAutoReanchor,
    ) {
        if (!isListMeasured) return@LaunchedEffect
        val next = resolveKeepBottomAnchored(
            current = keepBottomAnchored,
            isUserDragging = isUserDragging,
            isAtBottom = isAtBottom,
            suppressAutoReanchor = suppressAutoReanchor,
        )
        if (next != keepBottomAnchored) {
            onBottomAnchorChanged(next)
        }
    }

    val tailMessage = visibleMessages.lastOrNull() as? AgentMessageUi
    val currentTailMessage by rememberUpdatedState(tailMessage)
    // 显现进度属于尾部条目的高频状态；列表作用域只观察离散化后的布尔值。
    val isTailRendering by remember {
        derivedStateOf {
            currentTailMessage?.let { message ->
                streamingMarkdownStates[message.id]?.let { state ->
                    state.revealedContent != message.content
                }
            } == true
        }
    }
    var isBottomSettling by remember { mutableStateOf(isStreaming) }

    LaunchedEffect(isStreaming, isTailRendering, keepBottomAnchored, isUserDragging) {
        if (!keepBottomAnchored || isUserDragging) {
            isBottomSettling = false
        } else if (isStreaming || isTailRendering) {
            isBottomSettling = true
        } else if (isBottomSettling) {
            // 显现完成后还会切换稳定排版并插入操作行，等其完成测量并对齐底部后收口。
            withFrameNanos { }
            withFrameNanos { }
            withTimeoutOrNull(BOTTOM_SETTLE_TIMEOUT_MS) {
                snapshotFlow { !scrollState.canScrollForward }.first { it }
            }
            isBottomSettling = false
        }
    }

    val historyPaging = rememberChatHistoryPaging(
        scrollState = scrollState,
        entries = timelineEntries,
        messageStartIndex = messageStartIndex,
        messageCount = visibleMessages.size,
        hasEarlier = hasEarlierMessages,
        loadState = historyLoadState,
        enabled = editTargetMessageId == null,
        canReleasePages = !isTailRendering && !isBottomSettling,
        keepBottomAnchored = keepBottomAnchored,
        onBottomAnchorChanged = onBottomAnchorChanged,
        onLoadEarlier = onLoadEarlierMessages,
        onViewportChanged = onHistoryViewportChanged,
    )
    val showProactiveOriginMarker = !assistantOverlay &&
        proactiveLead != null &&
        !hasEarlierMessages &&
        !historyPaging.hasPendingPrefix
    val proactiveHeaderItemCount = if (showProactiveOriginMarker) 1 else 0
    val bottomItemIndex = historyPaging.visibleEntries.size + proactiveHeaderItemCount

    val shouldFollowBottom by rememberUpdatedState(
        resolveBottomFollowEnabled(
            isStreaming = isStreaming,
            keepBottomAnchored = keepBottomAnchored,
            isUserDragging = isUserDragging,
            isBottomSettling = isBottomSettling,
        )
    )
    val currentBottomItemIndex by rememberUpdatedState(bottomItemIndex)
    val bottomFollowDecisions = remember(scrollState) {
        Channel<BottomFollowDecision>(Channel.CONFLATED)
    }

    LaunchedEffect(isStreaming, keepBottomAnchored) {
        if (isStreaming && keepBottomAnchored) {
            suppressAutoReanchor = false
        }
        if (shouldRequestInitialBottom(
                isStreaming = isStreaming,
                keepBottomAnchored = keepBottomAnchored,
                isUserDragging = isUserDragging,
            )
        ) {
            scrollState.requestScrollToItem(currentBottomItemIndex)
        }
    }

    // 流式输出及渲染收尾期间发布最新的跟底距离。历史消息中的步骤/思考展开同样会改变
    // 列表高度，但那是用户主动查看内容，不能被误判成尾部文字增长。
    LaunchedEffect(scrollState) {
        snapshotFlow {
            val layoutInfo = scrollState.layoutInfo
            val sentinel = layoutInfo.visibleItemsInfo.firstOrNull { item ->
                item.key == ChatBottomSentinelKey
            }
            BottomFollowLayout(
                enabled = shouldFollowBottom,
                bottomItemIndex = currentBottomItemIndex,
                sentinelBottom = sentinel?.let { it.offset + it.size },
                // 输入器高度属于滚动内容的 bottom inset，而不是滚动容器高度。
                // 跟底目标应是 afterContentPadding 之前的正文边界。
                viewportEnd = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding,
                lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index,
            )
        }
            .distinctUntilChanged()
            .collect { layout ->
                val decision = resolveBottomFollowDecision(
                    enabled = layout.enabled,
                    bottomItemIndex = layout.bottomItemIndex,
                    sentinelBottom = layout.sentinelBottom,
                    viewportEnd = layout.viewportEnd,
                    lastVisibleIndex = layout.lastVisibleIndex,
                )
                bottomFollowDecisions.trySend(decision)
            }
    }

    // 一个持续存在的帧时钟从当前屏幕位置追向最新目标。新字符继续到达时只更新目标，
    // 不取消并重启动画，因此速度连续；用户开始拖动后，enabled=false 会立即停止跟随。
    LaunchedEffect(scrollState, bottomFollowDecisions) {
        var remainingDistancePx = 0f
        var requestIndex: Int? = null
        var previousFrameNanos = 0L

        fun accept(decision: BottomFollowDecision) {
            remainingDistancePx = decision.scrollByPx.toFloat()
            requestIndex = decision.requestIndex
        }

        while (currentCoroutineContext().isActive) {
            if (remainingDistancePx <= 0f && requestIndex == null) {
                accept(bottomFollowDecisions.receive())
                previousFrameNanos = 0L
            }
            while (true) {
                val latest = bottomFollowDecisions.tryReceive().getOrNull() ?: break
                accept(latest)
            }

            if (!shouldFollowBottom) {
                remainingDistancePx = 0f
                requestIndex = null
                continue
            }

            val targetIndex = requestIndex
            if (targetIndex != null) {
                scrollState.requestScrollToItem(targetIndex)
                requestIndex = null
                remainingDistancePx = 0f
                continue
            }
            if (remainingDistancePx <= 0f) continue

            val frameNanos = withFrameNanos { it }
            val elapsedSeconds = if (previousFrameNanos == 0L) {
                1f / 60f
            } else {
                ((frameNanos - previousFrameNanos) / 1_000_000_000f).fastCoerceIn(0f, 0.05f)
            }
            previousFrameNanos = frameNanos

            while (true) {
                val latest = bottomFollowDecisions.tryReceive().getOrNull() ?: break
                accept(latest)
            }
            if (!shouldFollowBottom || requestIndex != null || remainingDistancePx <= 0f) continue

            val step = smoothBottomFollowStep(
                distancePx = remainingDistancePx,
                elapsedSeconds = elapsedSeconds,
                density = densityScale,
            )
            var consumedStep = 0f
            try {
                scrollState.scroll {
                    scrollBy(step)
                    consumedStep = step
                }
                remainingDistancePx = if (consumedStep > 0f) {
                    (remainingDistancePx - consumedStep).coerceAtLeast(0f)
                } else {
                    0f
                }
            } catch (cancelled: CancellationException) {
                if (!currentCoroutineContext().isActive) throw cancelled
                remainingDistancePx = 0f
            }
        }
    }

    // 滚动层保持整屏，输入器作为后绘制浮层；输入器高度进入列表的
    // afterContentPadding，确保跟到底部时最后一行停在输入器上方。
    val messagesBackdrop = if (assistantOverlay) null else rememberGlassBackdrop()
    val density = LocalDensity.current
    val statusBarHeight = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val overlayAvoidDp = with(density) { overlayAvoidPx.toDp() }
    val panelInsetDp = with(density) { panelInsetPx.toDp() }
    // 面板高度已由 Scaffold 的 bottomBar 计入 bottomInset，这里扣掉，避免重复让位。
    val effectiveBottomInset = (bottomInset - panelInsetDp).coerceAtLeast(0.dp)
    CompositionLocalProvider(
        LocalOnChatItemExpand provides onExpandItem,
        LocalWorkProcessCollapseRegistry provides workCollapseRegistry,
    ) {
        Box(modifier = modifier.clipToBounds().padding(top = statusBarHeight)) {
            LazyColumn(
                state = scrollState,
                verticalArrangement = Arrangement.Top,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = overlayAvoidDp)
                    .captureGlassBackdrop(messagesBackdrop)
                    .scrollEndHaptic()
                    .nestedScroll(historyPaging.scrollConnection)
                    .overScrollVertical(),
                contentPadding = PaddingValues(
                    top = (topInset - statusBarHeight).coerceAtLeast(0.dp) + if (assistantOverlay) 8.dp else 10.dp,
                    bottom = effectiveBottomInset + 14.dp,
                ),
                overscrollEffect = null,
            ) {
                if (showProactiveOriginMarker) {
                    item(key = "proactive_origin_marker") {
                        ProactiveOriginMarker(
                            lead = proactiveLead,
                            onClick = {
                                sheetIncludeOrigin = true
                                sheetBriefSlug = proactiveLead.briefSlug
                                showProactiveSheet = true
                            },
                        )
                    }
                }
                items(
                    items = historyPaging.visibleEntries,
                    key = { it.key },
                    contentType = { it.contentType() },
                ) { entry ->
                    val itemModifier = Modifier.animateItem(
                        fadeInSpec = tween(durationMillis = 180),
                        placementSpec = null,
                        // 历史轮次被编辑、删除或重新生成时必须立即退出；退出动画会让已从
                        // 状态中裁掉的旧消息继续绘制，并与同位置的新流式消息短暂重叠。
                        fadeOutSpec = null,
                    )
                    when (entry) {
                        is AgentTimelineEntry.Message -> {
                            val message = entry.message
                            Column(modifier = itemModifier) {
                                ChatMessageItem(
                                    message = message,
                                    assistantOverlay = assistantOverlay,
                                    retainedStreamingState = (message as? AgentMessageUi)
                                        ?.let { streamingMarkdownStates[it.id] },
                                    onSuggestionClick = onSuggestionClick,
                                    onRunTraceClick = onRunTraceClick,
                                    onOpenBrowser = onOpenBrowser,
                                    showBrowserShortcut = message is ToolActivityMessageUi &&
                                        message.toolName == "browser_use" &&
                                        message.id == currentBrowserMessageId,
                                    showCopyAction = message !is AgentMessageUi ||
                                        message.characterEditable || message.id in finalResultMessageIds,
                                    showMessageActions = !assistantOverlay &&
                                        message.id != openingProactiveReplyId && (
                                            message.id in finalResultMessageIds ||
                                                (message is AgentMessageUi && message.characterEditable)
                                            ),
                                    messageActionsEnabled = messageActionsEnabled,
                                    showBranchAction = !assistantOverlay && message.id in branchMessageIds,
                                    onBranchMessage = onBranchMessage,
                                    isEditing = message.id == editTargetMessageId,
                                    onEditMessage = onEditMessage,
                                    onDeleteMessage = onDeleteMessage,
                                    onRegenerateMessage = onRegenerateMessage,
                                    onSelectReplyCandidate = onSelectReplyCandidate,
                                    onEditGeneratedImage = if (!assistantOverlay) onEditGeneratedImage else null,
                                )
                                if (!assistantOverlay && proactiveLead != null && message.id == openingProactiveReplyId) {
                                    ProactiveLeadActionBlock(
                                        lead = proactiveLead,
                                        callbacks = proactiveCallbacks,
                                        onOpenBrief = { slug ->
                                            sheetIncludeOrigin = false
                                            sheetBriefSlug = slug
                                            showProactiveSheet = true
                                        },
                                    )
                                }
                            }
                        }

                        is AgentTimelineEntry.WorkProcess -> {
                            AgentWorkProcess(
                                id = entry.key,
                                active = entry.key == activeWorkProcessKey,
                                sessionRunning = isStreaming,
                                isTrailingWorkProcess = entry.key == trailingWorkProcessKey,
                                messages = entry.messages,
                                assistantOverlay = assistantOverlay,
                                onOpenBrowser = onOpenBrowser,
                                currentBrowserMessageId = currentBrowserMessageId,
                                retainedStreamingStates = streamingMarkdownStates,
                                modifier = itemModifier,
                            )
                        }

                        is AgentTimelineEntry.Ask -> {
                            val ask = entry.ask
                            AskUserCard(
                                ask = ask,
                                onChoose = { chosen ->
                                    val labels = ask.options
                                        .filter { it.id in chosen }
                                        .map { it.label }
                                    if (labels.isNotEmpty()) {
                                        val answer = AskAnswer(labels = labels)
                                        PendingAskStore.answer(ask.token, answer)
                                        onAskAnswered(ask.copy(answer = answer))
                                    }
                                },
                                // 自定义回答：用户自己写的内容 + 同时勾中的选项，一起作为答复提交。
                                onChooseFreeform = { text, extraIds ->
                                    val extraLabels = ask.options.filter { it.id in extraIds }.map { it.label }
                                    val answer = AskAnswer(labels = extraLabels + text)
                                    PendingAskStore.answer(ask.token, answer)
                                    onAskAnswered(ask.copy(answer = answer))
                                },
                                // 卡内输入时通知宿主收起底部输入框，避免两个输入框同时在场。
                                onEditingChanged = onAskEditingChanged,
                                // 跳过：只把卡片标成已跳过，不发任何消息，也不打断当前对话。
                                onSkip = {
                                    PendingAskStore.answer(ask.token, AskAnswer(skipped = true))
                                    onAskAnswered(ask.copy(answer = AskAnswer(skipped = true)))
                                },
                                modifier = itemModifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }

                        is AgentTimelineEntry.ToolMedia -> {
                            ToolImageMessageCard(
                                messageId = entry.message.id,
                                payload = entry.payload,
                                assistantOverlay = assistantOverlay,
                                onAttachImage = if (!assistantOverlay) onEditGeneratedImage else null,
                                modifier = itemModifier,
                            )
                        }
                    }
                }
                item(key = ChatBottomSentinelKey) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp),
                    )
                }
            }

            // 右侧隐藏滚动条（整条 28dp 全高热区，视觉轨道居中 55%）与完整折叠按钮（底部上方 96dp）：互不重叠。
            val isNearHistoryTop by remember(scrollState) {
                derivedStateOf {
                    scrollState.firstVisibleItemIndex <= 1 || !scrollState.canScrollBackward
                }
            }
            val showHistoryLoadStatus = hasEarlierMessages && (
                historyLoadState == ConversationHistoryLoadState.Loading ||
                    (historyLoadState == ConversationHistoryLoadState.Failed && isNearHistoryTop)
                )
            AnimatedVisibility(
                visible = showHistoryLoadStatus,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topInset + 10.dp),
            ) {
                AgentHistoryLoadStatus(
                    state = historyLoadState,
                    enabled = editTargetMessageId == null,
                    onRetry = historyPaging.retry,
                )
            }

            ChatScrollRail(
                scrollState = scrollState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(top = 24.dp),
                onUserDragChange = { railDragging = it },
            )
            if (showFloatingCollapse) {
                ChatCollapseFab(
                    onCollapse = { workCollapseRegistry.collapseAll() },
                    contentDescription = stringResource(R.string.work_collapse_steps),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        // 右移对齐：气泡右缘距屏幕右边 20dp（ChatMessageItem Row 的 end = 20dp，
                        // LazyColumn contentPadding 与 itemModifier 水平均 0）；滚动条展开态占右缘
                        // 21dp（13dp 缩进 + 8dp 宽），故取 21dp —— 圆钮右缘略超气泡 1dp，换不压滑块。
                        .padding(end = 21.dp, bottom = bottomInset + 96.dp),
                )
            }
            if (!assistantOverlay && proactiveLead != null) {
                ProactiveOriginAndBriefSheet(
                    show = showProactiveSheet,
                    originSummary = if (sheetIncludeOrigin) proactiveLead.originSummary else "",
                    briefSlug = sheetBriefSlug,
                    loadBrief = proactiveCallbacks.onLoadBrief,
                    exportBrief = proactiveCallbacks.onExportBriefToWorkspace,
                    onDismiss = { showProactiveSheet = false },
                )
            }
        }
    }
}

/**
 * 悬浮「回到顶部」显示判定：列表已离开顶部（首项索引 > 0 或首项已有偏移）时才显示。
 */
internal fun shouldShowFloatingScrollToTop(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
): Boolean = firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0

private data class BottomFollowLayout(
    val enabled: Boolean,
    val bottomItemIndex: Int,
    val sentinelBottom: Int?,
    val viewportEnd: Int,
    val lastVisibleIndex: Int?,
)

internal data class BottomFollowDecision(
    val scrollByPx: Int = 0,
    val requestIndex: Int? = null,
)

internal fun resolveBottomFollowDecision(
    enabled: Boolean,
    bottomItemIndex: Int,
    sentinelBottom: Int?,
    viewportEnd: Int,
    lastVisibleIndex: Int?,
): BottomFollowDecision {
    if (!enabled) return BottomFollowDecision()
    val overflow = sentinelBottom?.minus(viewportEnd)
    return when {
        overflow != null && overflow > 0 -> BottomFollowDecision(scrollByPx = overflow)
        sentinelBottom == null &&
            lastVisibleIndex != null &&
            lastVisibleIndex < bottomItemIndex -> BottomFollowDecision(requestIndex = bottomItemIndex)
        else -> BottomFollowDecision()
    }
}

internal fun smoothBottomFollowStep(
    distancePx: Float,
    elapsedSeconds: Float,
    density: Float,
): Float {
    if (distancePx <= 0f || elapsedSeconds <= 0f) return 0f
    if (distancePx <= BOTTOM_FOLLOW_SNAP_DISTANCE_PX) return distancePx

    val frameSeconds = elapsedSeconds.coerceAtMost(BOTTOM_FOLLOW_MAX_FRAME_SECONDS)
    val easedStep = distancePx * (1f - exp(-frameSeconds / BOTTOM_FOLLOW_RESPONSE_SECONDS))
    val speedLimitedStep = BOTTOM_FOLLOW_MAX_SPEED_DP_PER_SECOND * density * frameSeconds
    return min(distancePx, min(easedStep.coerceAtLeast(BOTTOM_FOLLOW_MIN_STEP_PX), speedLimitedStep))
}

internal sealed interface AgentTimelineEntry {
    val key: String

    data class Message(
        val message: AgentChatMessageUi,
    ) : AgentTimelineEntry {
        override val key: String = message.id
    }

    data class WorkProcess(
        override val key: String,
        val messages: List<AgentChatMessageUi>,
    ) : AgentTimelineEntry

    /**
     * 提问卡：按创建时间插进消息流，而不是永远挂在末尾。
     *
     * 之前固定挂在最后，用户发起新一轮对话后它仍跟在新消息下面，
     * 看起来像是这一轮的新内容。
     */
    data class Ask(
        val ask: PendingAsk,
    ) : AgentTimelineEntry {
        override val key: String = "ask-card-${ask.token}"
    }

    data class ToolMedia(
        override val key: String,
        val message: ToolActivityMessageUi,
        val payload: ToolImageActivityPayload,
    ) : AgentTimelineEntry
}

/**
 * 投影层只替换真正变化的消息实例；工作过程分组若成员实例全部未变，就复用上一版条目，
 * 让已结束的分组在正文流式刷新时保持参数同一性并跳过重组。
 */
internal fun List<AgentChatMessageUi>.toTimelineEntries(
    previous: List<AgentTimelineEntry> = emptyList(),
): List<AgentTimelineEntry> = buildList {
    val previousWorkByMessageId = previous.asSequence()
        .filterIsInstance<AgentTimelineEntry.WorkProcess>()
        .flatMap { entry -> entry.messages.asSequence().map { it.id to entry } }
        .toMap()
    val previousMediaByMessageId = previous.asSequence()
        .filterIsInstance<AgentTimelineEntry.ToolMedia>()
        .associateBy { it.message.id }
    val workMessages = mutableListOf<AgentChatMessageUi>()

    fun flushWorkProcess() {
        if (workMessages.isEmpty()) return
        // 历史页可能从同一工作过程的中间开始；前插补齐后保留已显示分组的身份和滚动锚点。
        val messageIds = workMessages.mapTo(HashSet()) { it.id }
        val previousEntry = workMessages.firstNotNullOfOrNull { previousWorkByMessageId[it.id] }
            ?.takeIf { entry -> entry.messages.all { it.id in messageIds } }
        val key = previousEntry?.key ?: "work-${workMessages.first().id}"
        val reusable = previousEntry?.takeIf { entry ->
            entry.messages.size == workMessages.size &&
                entry.messages.indices.all { index -> entry.messages[index] === workMessages[index] }
        }
        add(reusable ?: AgentTimelineEntry.WorkProcess(key = key, messages = workMessages.toList()))
        // 工具返回的图片独立投影在工作过程下方：既不撕裂时间线，也不随工作过程自动收起而隐藏。
        workMessages.forEach { message ->
            if (message is ToolActivityMessageUi) {
                val previousMedia = previousMediaByMessageId[message.id]
                if (previousMedia != null && previousMedia.message === message) {
                    add(previousMedia)
                } else {
                    ToolImageActivityPayload.decode(message.command)?.let { payload ->
                        add(
                            AgentTimelineEntry.ToolMedia(
                                key = "media-${message.id}",
                                message = message,
                                payload = payload,
                            ),
                        )
                    }
                }
            }
        }
        workMessages.clear()
    }

    this@toTimelineEntries.forEach { message ->
        if (message is ThinkingMessageUi && !message.isVisible) {
            return@forEach
        }
        if (message.isWorkProcessMessage()) {
            workMessages += message
        } else {
            flushWorkProcess()
            add(AgentTimelineEntry.Message(message))
        }
    }
    flushWorkProcess()
}

/**
 * 把提问卡按创建时间插进消息流，而不是永远挂在末尾。
 *
 * 规则：找到第一条 createdAtMillis 严格大于卡片时间的消息，插在它前面；
 * 没有更晚的就追加到末尾。时间戳为 0（旧数据）的消息视为最早，不参与比较。
 *
 * 之前卡片固定挂最后，用户发起新一轮对话后它仍跟在新消息下面，
 * 看起来像是这一轮的新内容。
 */
internal fun List<AgentTimelineEntry>.insertAskCard(ask: PendingAsk?): List<AgentTimelineEntry> {
    if (ask == null) return this
    val card = AgentTimelineEntry.Ask(ask)
    if (any { it is AgentTimelineEntry.Ask && it.ask.token == ask.token }) return this
    val insertAt = indexOfFirst { entry ->
        val createdAt = when (entry) {
            is AgentTimelineEntry.Message -> entry.message.createdAtMillis
            is AgentTimelineEntry.WorkProcess -> entry.messages.firstOrNull()?.createdAtMillis ?: 0L
            is AgentTimelineEntry.Ask -> 0L
            is AgentTimelineEntry.ToolMedia -> entry.message.createdAtMillis
        }
        createdAt > 0L && createdAt > ask.createdAtMillis
    }
    return if (insertAt < 0) this + card else take(insertAt) + card + drop(insertAt)
}

private fun AgentTimelineEntry.contentType(): Any = when (this) {
    is AgentTimelineEntry.WorkProcess -> AgentTimelineEntry.WorkProcess::class
    is AgentTimelineEntry.ToolMedia -> AgentTimelineEntry.ToolMedia::class
    is AgentTimelineEntry.Message -> message::class
    is AgentTimelineEntry.Ask -> AgentTimelineEntry.Ask::class
}

private fun AgentChatMessageUi.isWorkProcessMessage(): Boolean =
    this is ThinkingMessageUi ||
        this is ToolSummaryMessageUi ||
        (this is ToolActivityMessageUi && toolName != ImageGenToolCatalog.TOOL_NAME)

/**
 * 一轮对话（两条用户消息之间）里最后一条终态结果（Agent 正文或停止/报错等系统结果提示）
 * 视为最终结果，其余为中间步骤。流式传输期间当前轮次尚未结束，最后一轮不标记，
 * 等传输结束后操作栏才出现；之前已结束轮次的最终结果不受影响。
 */
internal fun resolveFinalResultMessageIds(
    messages: List<AgentChatMessageUi>,
    isStreaming: Boolean = false,
): Set<String> {
    val ids = LinkedHashSet<String>()
    var lastResultMessageId: String? = null
    messages.forEach { message ->
        when (message) {
            is UserMessageUi -> {
                lastResultMessageId?.let(ids::add)
                lastResultMessageId = null
            }
            is AgentMessageUi -> lastResultMessageId = message.id
            is SystemNoticeMessageUi -> if (message.isTurnTerminalNotice()) {
                lastResultMessageId = message.id
            }
            else -> Unit
        }
    }
    if (!isStreaming) {
        lastResultMessageId?.let(ids::add)
    }
    return ids
}

private fun SystemNoticeMessageUi.isTurnTerminalNotice(): Boolean =
    code != SystemNoticeCode.ContextCompaction && !id.startsWith("rewrite-result-")

@Composable
private fun AgentChatBottomBar(
    minInputTop: Dp,
    conversationKey: String? = null,
    inputPrediction: String? = null,
    input: String,
    isCompacting: Boolean,
    contextUsage: AgentContextUsageUi,
    showContextUsage: Boolean,
    isStreaming: Boolean,
    reasoningEffort: ReasoningEffort,
    availableReasoningEfforts: List<ReasoningEffort>,
    pendingImages: List<PendingImageUi>,
    pendingFileReferences: List<PendingFileReferenceUi>,
    queuedMessages: List<QueuedMessageUi>,
    inputSyncVersion: Int,
    focusInputOnSync: Boolean,
    messageEdit: MessageEditUiState?,
    glassBackdrop: Backdrop?,
    backdropReady: Boolean = true,
    composerState: ComposerUiState = ComposerUiState(),
    composerCallbacks: ComposerCallbacks = ComposerCallbacks.Empty,
    onInputBarHeightChanged: ((Int) -> Unit)? = null,
    bottomBarInsetsOverride: WindowInsets? = null,
    onSubmit: (String) -> Unit,
    onInterruptAndSubmit: (String) -> Unit,
    onSteerQueuedMessage: (String) -> Unit,
    onRecallQueuedMessage: (String, String) -> Unit,
    onRemoveQueuedMessage: (String) -> Unit,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onCompactContext: () -> Unit,
    onOpenTokenUsage: () -> Unit = {},
    canCompactContext: Boolean,
    onStop: () -> Unit,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    isRunPaused: Boolean = false,
    onInject: () -> Unit = {},
    onAttachImage: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onCancelMessageEdit: () -> Unit,
    topStartSlot: (@Composable () -> Unit)? = null,
    latestUsage: TokenUsageUi? = null,
) {
    val surface = MiuixTheme.colorScheme.surface
    var inputExpanded by rememberSaveable(conversationKey) { mutableStateOf(false) }
    val bottomBarInsets = bottomBarInsetsOverride ?: rememberFloatingBottomBarInsets(
        baseInsets = WindowInsets.navigationBars,
        fixedBottomPadding = 10.dp,
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding(),
    ) {
        // 底部与顶栏同一套渐进纹理模糊：自定义聊天背景时从页面 backdrop 采样并向下渐强，
        // 没有背景或运行时着色器不可用时回退为渐隐遮罩。
        val hasChatBackground = LocalAppearanceSettings.current.chatBackground.type != ChatBackgroundType.NONE
        val progressiveBlurEnabled = LocalAppearanceSettings.current.progressiveBlurEnabled &&
            isRuntimeShaderSupported()
        val progressiveBackdrop = glassBackdrop.takeIf {
            backdropReady && hasChatBackground && progressiveBlurEnabled
        }
        val bottomScrimBrush = if (hasChatBackground) {
            Brush.verticalGradient(
                0.0f to Color.Transparent,
                0.10f to surface.copy(alpha = 0.05f),
                0.25f to surface.copy(alpha = 0.16f),
                0.50f to surface.copy(alpha = 0.32f),
                0.75f to surface.copy(alpha = 0.44f),
                1.0f to surface.copy(alpha = 0.50f),
            )
        } else {
            Brush.verticalGradient(
                0.0f to Color.Transparent,
                0.26f to surface.copy(alpha = 0.86f),
                0.55f to surface.copy(alpha = 0.98f),
                1.0f to surface,
            )
        }
        // DstIn alpha 掩膜：底部带的上缘（接消息列表那一侧）alpha 收到 0，与未模糊内容无缝接上。
        // 与顶部 MiuixTopBarBackdrop 同一套打法，方向镜像：顶部是「黑→透明」，底部是「透明→黑」。
        val edgeFadeBrush = remember {
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.30f to Color.Black,
                1f to Color.Black,
            )
        }
        val bottomBackdropModifier = if (progressiveBackdrop != null) {
            val tint = remember(surface) { listOf(BlendColorEntry(surface.copy(alpha = 0.2f))) }
            // graphicsLayer 必须放在链首，把内层的模糊与 scrim 一起录进离屏层，
            // DstIn 掩膜才能对它们生效（1.7.30 把它放在层外，掩膜对空图层混合，是空操作）。
            Modifier
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    // DstIn：只按 mask 的 alpha 保留已绘制内容，颜色通道不参与。
                    drawRect(brush = edgeFadeBrush, blendMode = BlendMode.DstIn)
                }
                .progressiveTextureBlur(
                    backdrop = progressiveBackdrop,
                    shape = RectangleShape,
                    gradient = ProgressiveBlur.Bottom.copy(curve = 0.25f),
                    blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
                    colors = BlurDefaults.blurColors(blendColors = tint),
                )
                .drawWithContent {
                    drawContent()
                    drawRect(brush = bottomScrimBrush)
                }
        } else {
            Modifier.background(bottomScrimBrush)
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(bottomBackdropModifier),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(bottomBarInsets)
                .padding(top = ChatInputTopPadding, start = 14.dp, end = 14.dp, bottom = 10.dp),
        ) {
            AgentChatInputBar(
                conversationKey = conversationKey,
                expanded = inputExpanded,
                onExpandedChange = { inputExpanded = it },
                inputPrediction = inputPrediction,
                input = input,
                isCompacting = isCompacting,
                contextUsage = contextUsage,
                showContextUsage = showContextUsage,
                isStreaming = isStreaming,
                reasoningEffort = reasoningEffort,
                availableReasoningEfforts = availableReasoningEfforts,
                pendingImages = pendingImages,
                pendingFileReferences = pendingFileReferences,
                queuedMessages = queuedMessages,
                inputSyncVersion = inputSyncVersion,
                focusInputOnSync = focusInputOnSync,
                isEditingMessage = messageEdit != null,
                editHasLaterTurns = messageEdit?.hasLaterTurns == true,
                preserveFollowingMessages = messageEdit?.preserveFollowingMessages == true,
                onSubmit = onSubmit,
                onInterruptAndSubmit = onInterruptAndSubmit,
                onSteerQueuedMessage = onSteerQueuedMessage,
                onRecallQueuedMessage = onRecallQueuedMessage,
                onRemoveQueuedMessage = onRemoveQueuedMessage,
                onReasoningEffortChange = onReasoningEffortChange,
                onCompactContext = onCompactContext,
                onOpenTokenUsage = onOpenTokenUsage,
                canCompactContext = canCompactContext,
                onStop = onStop,
                onPause = onPause,
                onResume = onResume,
                isRunPaused = isRunPaused,
                onInject = onInject,
                onAttachImage = onAttachImage,
                onRemoveImage = onRemoveImage,
                onAttachFiles = onAttachFiles,
                onAttachFolder = onAttachFolder,
                onAttachFilePath = onAttachFilePath,
                onRemoveFileReference = onRemoveFileReference,
                onCancelMessageEdit = onCancelMessageEdit,
                composerState = composerState,
                composerCallbacks = composerCallbacks,
                onInputBarHeightChanged = onInputBarHeightChanged,
                glassBackdrop = glassBackdrop,
                topStartSlot = topStartSlot,
                latestUsage = latestUsage,
                modifier = Modifier.layout { measurable, constraints ->
                    // 外层已留出顶部内边距，只限制剩余高度，不增加消息列表的底部留白。
                    val reservedTop = minInputTop.roundToPx() - ChatInputTopPadding.roundToPx()
                    val available = constraints.offset(vertical = -reservedTop)
                    val popupSpace = if (composerState.isPopupVisible) {
                        min(available.maxHeight / 2, (ComposerPanelMaxHeight + ChatInputPopupMargin).roundToPx())
                    } else {
                        0
                    }
                    val bar = measurable.measure(available.offset(vertical = -popupSpace))
                    layout(bar.width, bar.height) { bar.placeRelative(0, 0) }
                },
            )
        }
    }
}

private const val BOTTOM_FOLLOW_RESPONSE_SECONDS = 0.085f
private const val BOTTOM_FOLLOW_MAX_FRAME_SECONDS = 0.05f
private const val BOTTOM_FOLLOW_MAX_SPEED_DP_PER_SECOND = 720f
private const val BOTTOM_FOLLOW_MIN_STEP_PX = 0.5f
private const val BOTTOM_FOLLOW_SNAP_DISTANCE_PX = 0.75f
private const val EXPAND_REANCHOR_SUPPRESS_MS = 350L
private const val BOTTOM_SETTLE_TIMEOUT_MS = 600L

private class TimelineEntriesCache {
    var entries: List<AgentTimelineEntry> = emptyList()
}

internal fun resolveKeepBottomAnchored(
    current: Boolean,
    isUserDragging: Boolean,
    isAtBottom: Boolean,
    suppressAutoReanchor: Boolean = false,
): Boolean = when {
    isUserDragging -> isAtBottom
    suppressAutoReanchor -> current
    isAtBottom -> true
    else -> current
}

internal fun resolveBottomFollowEnabled(
    isStreaming: Boolean,
    keepBottomAnchored: Boolean,
    isUserDragging: Boolean,
    isBottomSettling: Boolean = false,
): Boolean = (isStreaming || isBottomSettling) && keepBottomAnchored && !isUserDragging

internal fun shouldRequestInitialBottom(
    isStreaming: Boolean,
    keepBottomAnchored: Boolean,
    isUserDragging: Boolean,
): Boolean = isStreaming && keepBottomAnchored && !isUserDragging

@Composable
private fun EmptyChatState(
    showSuggestions: Boolean,
    onSuggestionClick: (String) -> Unit,
    quietDeskDispatches: List<ProactiveDispatchUi> = emptyList(),
    focusOverview: QuietDeskFocusOverviewUi = QuietDeskFocusOverviewUi(),
    proactiveCallbacks: ProactiveHomeCallbacks = ProactiveHomeCallbacks.Empty,
    modifier: Modifier = Modifier,
) {
    val character = LocalRoleplayChat.current
    val isCharacterConversation = character != null
    var showFocusOverviewSheet by remember { mutableStateOf(false) }
    var activeBriefSlug by remember { mutableStateOf<String?>(null) }
    var showBriefSheet by remember { mutableStateOf(false) }
    val appearance = LocalAppearanceSettings.current
    val context = LocalContext.current
    val hasScreenAccess = remember(context) { isAgentAccessibilityEnabledForSuggestions(context) }
    val zhUi = remember { Locale.getDefault().language.startsWith("zh") }
    val suggestions = remember(
        appearance.emptyStateSuggestionMode,
        appearance.customQuickPrompts,
        zhUi,
        hasScreenAccess,
    ) {
        EmptyStateSuggestionCatalog.resolveForDisplay(
            appearance = appearance,
            hasScreenAccess = hasScreenAccess,
            recentCrashTimestampMs = null,
            nowMs = System.currentTimeMillis(),
            batchSeed = (System.currentTimeMillis() / 60_000L).toInt(),
            zhUi = zhUi,
        ).map { entry ->
            SuggestionItem(title = entry.title, icon = entry.icon, prompt = entry.prompt)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (character != null) {
                val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
                CharacterAvatar(
                    name = character.characterName,
                    avatarPath = character.avatarPath,
                    size = 68.dp,
                    shape = CircleShape,
                    borderWidth = 0.5.dp,
                    borderColor = if (isDark) {
                        Color.White.copy(alpha = 0.14f)
                    } else {
                        Color.Black.copy(alpha = 0.08f)
                    },
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = character.characterName,
                    style = MiuixTheme.textStyles.title2.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                    ),
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.chat_character_story_start),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            } else if (!appearance.hideEmptyStateGreeting ||
                appearance.emptyStateSuggestionMode != EmptyStateSuggestionMode.HIDDEN
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.ui_how_can_i_help_you_e75391),
                        style = MiuixTheme.textStyles.title2.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    if (quietDeskDispatches.isEmpty() && focusOverview.activeCount > 0) {
                        Spacer(modifier = Modifier.height(6.dp))
                        QuietDeskFocusSubtitle(
                            activeCount = focusOverview.activeCount,
                            onClick = { showFocusOverviewSheet = true },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(26.dp))
            }

            AnimatedVisibility(
                visible = showSuggestions && !isCharacterConversation && suggestions.isNotEmpty(),
                enter = fadeIn(
                    animationSpec = tween(durationMillis = 220)
                ) + slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    initialOffsetY = { it / 3 },
                ),
                exit = fadeOut(
                    animationSpec = tween(durationMillis = 130)
                ) + slideOutVertically(
                    animationSpec = tween(durationMillis = 180),
                    targetOffsetY = { it / 4 },
                ),
            ) {
                if (quietDeskDispatches.isNotEmpty()) {
                    QuietDeskNoteList(
                        dispatches = quietDeskDispatches,
                        compact = false,
                        onOpenDispatch = proactiveCallbacks.onOpenDispatch,
                        onDismissDispatch = proactiveCallbacks.onDismissDispatch,
                        modifier = Modifier.padding(
                            top = 14.dp,
                            start = 20.dp,
                            end = 20.dp,
                        ),
                    )
                } else {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        suggestions.chunked(2).forEach { rowItems ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                rowItems.forEach { item ->
                                    SuggestionCard(
                                        item = item,
                                        onClick = { onSuggestionClick(item.prompt) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!isCharacterConversation) {
            QuietDeskFocusOverviewSheet(
                show = showFocusOverviewSheet,
                overview = focusOverview,
                onSelectBrief = { brief ->
                    showFocusOverviewSheet = false
                    activeBriefSlug = brief.slug
                    showBriefSheet = true
                },
                onDismiss = { showFocusOverviewSheet = false },
            )
            ProactiveOriginAndBriefSheet(
                show = showBriefSheet,
                originSummary = "",
                briefSlug = activeBriefSlug,
                loadBrief = proactiveCallbacks.onLoadBrief,
                exportBrief = proactiveCallbacks.onExportBriefToWorkspace,
                onDismiss = { showBriefSheet = false },
            )
        }
    }
}

@Composable
private fun SuggestionCard(
    item: SuggestionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val ink = MiuixTheme.colorScheme.onSurface.copy(alpha = 1f)
    val fill = ink.copy(alpha = if (isDark) 0.055f else 0.028f)
    val border = ink.copy(alpha = if (isDark) 0.10f else 0.065f)
    val interactionSource = remember { MutableInteractionSource() }
    val shapeModifier = Modifier
        .glassPress(interactionSource)
        .squircleSurface(color = fill, cornerRadius = 15.dp)
        .squircleBorder(width = 0.5.dp, color = border, cornerRadius = 15.dp)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
        )
    Row(
        modifier = modifier
            .then(shapeModifier)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = rememberSymbolVector(item.icon),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = MiuixTheme.colorScheme.primary,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = item.title,
            style = MiuixTheme.textStyles.body2.copy(
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.88f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private data class SuggestionItem(
    val title: String,
    val icon: VariableSymbol,
    val prompt: String,
)

/** 空状态建议里的「分析当前屏幕」只在无障碍服务真正启用时才进候选池。 */
private fun isAgentAccessibilityEnabledForSuggestions(context: android.content.Context): Boolean {
    val expected = android.content.ComponentName(
        context,
        io.github.mangi.eta.agent.accessibility.AgentAccessibilityService::class.java,
    ).flattenToString()
    val enabled = android.provider.Settings.Secure.getString(
        context.contentResolver,
        android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ).orEmpty()
    return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
}
