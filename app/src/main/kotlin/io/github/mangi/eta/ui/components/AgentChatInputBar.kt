package io.github.mangi.eta.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.ui.focus.onFocusChanged
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.chat.shell.resolveChatMessageCardSurface
import io.github.mangi.eta.ui.components.chat.shell.resolveChatSurfaceAlpha
import io.github.mangi.eta.ui.components.chat.shell.ChatSurfaceRole
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.custom.LocalCustomComposer
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import io.github.mangi.eta.ui.markdown.EditorialLineHeightStyle
import io.github.mangi.eta.ui.markdown.graphemeBoundaries
import io.github.mangi.eta.ui.model.AgentContextUsageUi
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.ui.model.PendingImageUi
import io.github.mangi.eta.ui.model.QueuedMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.components.SpeechDictationButton
import io.github.mangi.eta.ui.components.SpeechInputFeedback
import io.github.mangi.eta.ui.components.composer.ComposerGhostArgumentHint
import io.github.mangi.eta.ui.components.composer.ComposerTextFieldSyncEffect
import io.github.mangi.eta.ui.components.composer.PredictionInputConnection
import io.github.mangi.eta.ui.components.composer.composerScrollFade
import io.github.mangi.eta.ui.components.composer.composerHardwareKeyHandler
import io.github.mangi.eta.ui.components.composer.drawComposerInlineTokenPills
import io.github.mangi.eta.ui.components.composer.rememberComposerInputTransformation
import io.github.mangi.eta.ui.components.composer.rememberComposerOutputTransformation
import io.github.mangi.eta.ui.components.rememberSpeechInput
import io.github.mangi.eta.ui.model.ComposerCallbacks
import io.github.mangi.eta.ui.model.ComposerTriggerKind
import io.github.mangi.eta.ui.model.ComposerUiState
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.draw.scale
import top.yukonga.miuix.kmp.icon.symbol.Close1
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.Send

private const val CollapsedComposerMaxLines = 10
private val SendButtonVisualSize = ChatInputControlVisualSize
private val SendIconSize = ChatInputControlGlyphSize
/**
 * 停止键：外圈恢复与暂停键同径 26dp（[ChatInputControlVisualSize]），仅把圆内图标放大到 19dp
 * （在 [ChatInputControlGlyphSize] 15dp 基础上 +4dp）；命中区仍为 [ChatInputControlHitSize]（34dp）。
 * 发送/暂停等其余键保持原尺寸。
 */
private val StopVisualSize = ChatInputControlVisualSize
private val StopIconSize = ChatInputControlGlyphSize + 4.dp
/**
 * 暂停 / 插入按钮的视觉圆直径。
 *
 * 统一取 [ChatInputControlVisualSize]，与附件、深度胶囊、审批胶囊、麦克风、
 * 发送键完全同直径；否则玻璃高光与投影在不同直径上落点不同，看起来深浅不一。
 */
private val RunActionVisualSize = ChatInputControlVisualSize
/** 命中区与全行其它键统一。 */
private val RunActionButtonSize = ChatInputControlHitSize
/** 圆内图标统一尺寸。 */
private val ActionIconSize = ChatInputControlGlyphSize

/**
 * 运行中操作键（暂停/继续、注入）的统一外形。
 *
 * 命中区固定 [RunActionButtonSize]，视觉圆固定 [SendButtonVisualSize]；
 * 视觉圆直接画在固定 Box 里，不经 IconButton 的内部内边距二次压缩，
 * 这样几个键的圆直径与相互间距才完全一致。
 */
@Composable
private fun RunActionButton(
    onClick: () -> Unit,
    contentDescription: String,
    background: Color,
    border: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .requiredSize(RunActionButtonSize)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(RunActionVisualSize)
                .glassCapsule(shape = GlassShape(RunActionVisualSize / 2), fallbackColor = background, borderColor = border),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/**
 * Agent 输入器始终保持同一空间结构，聚焦、输入和执行过程只改变状态，不搬动操作入口。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AgentChatInputBar(
    conversationKey: String? = null,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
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
    queuedMessages: List<QueuedMessageUi> = emptyList(),
    inputSyncVersion: Int = 0,
    focusInputOnSync: Boolean = true,
    isEditingMessage: Boolean,
    editHasLaterTurns: Boolean,
    preserveFollowingMessages: Boolean,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onCompactContext: () -> Unit,
    onOpenTokenUsage: () -> Unit = {},
    canCompactContext: Boolean,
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
    onCancelMessageEdit: () -> Unit,
    composerState: ComposerUiState = ComposerUiState(),
    composerCallbacks: ComposerCallbacks = ComposerCallbacks.Empty,
    onInputBarHeightChanged: ((Int) -> Unit)? = null,
    glassBackdrop: Backdrop? = null,
    /** 输入框上沿左侧的插槽（轮次横条）；与右侧能力胶囊同一行，左对齐。 */
    topStartSlot: (@Composable () -> Unit)? = null,
    /** 输入框内部顶部左侧的速度读数来源（最近一轮）；为空则不显示。 */
    latestUsage: TokenUsageUi? = null,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val hapticFeedback = LocalHapticFeedback.current
    val appearance = LocalAppearanceSettings.current
    val enterToSend = appearance.enterToSendEnabled
    var isInputFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    // 优先用上层提供的 composer：引用追问要把引用写进同一个输入框。
    // 无上层的场景（概览浮窗）退回自建，行为不变。
    val textFieldState = LocalCustomComposer.current ?: rememberTextFieldState(initialText = input)
    val speechSettings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsState(initial = null)
    val recognitionEnabled = speechSettings?.recognitionEnabled == true
    // 显示开关是独立偏好：识别开着也可以只留语音面板，输入栏不摆麦克风
    val micVisible = recognitionEnabled && rememberInputMicVisible()
    val dictation = rememberSpeechInput(
        onHoldResult = { recognized ->
            val spoken = recognized.trim()
            if (spoken.isEmpty()) return@rememberSpeechInput
            val draft = textFieldState.text.toString()
            val toSubmit = if (draft.isBlank()) {
                spoken
            } else {
                textFieldState.edit {
                    val range = selection
                    replace(range.min, range.max, spoken)
                    selection = TextRange(range.min + spoken.length)
                }
                textFieldState.text.toString().trim()
            }
            textFieldState.clearText()
            onExpandedChange(false)
            onSubmit(toSubmit)
        },
        onResult = { recognized ->
            textFieldState.edit {
                val range = selection
                replace(range.min, range.max, recognized)
                selection = TextRange(range.min + recognized.length)
            }
        },
    )
    val dictationState by dictation.state.collectAsState()
    var holdCancelling by remember { mutableStateOf(false) }
    val isHoldingSpeech =
        dictationState.active && dictationState.holdToTalk &&
            dictationState.phase != io.github.mangi.eta.agent.voice.ui.EtaSpeechPhase.RECOGNIZING
    LaunchedEffect(isHoldingSpeech) {
        if (!isHoldingSpeech) holdCancelling = false
    }
    LaunchedEffect(isEditingMessage, recognitionEnabled) { dictation.cancel() }
    var wasEditingMessage by remember { mutableStateOf(isEditingMessage) }
    var syncedVersion by remember { mutableIntStateOf(inputSyncVersion) }
    val canSend = textFieldState.text.isNotBlank() ||
        pendingImages.isNotEmpty() ||
        pendingFileReferences.isNotEmpty()

    // 普通草稿仅存在于编辑器中。只在前台空输入框出现或消失时通知会话层。
    val canPredict = textFieldState.text.isEmpty() && textFieldState.composition == null &&
        pendingImages.isEmpty() && pendingFileReferences.isEmpty() && !dictationState.active &&
        !isEditingMessage && !composerState.isPopupVisible && composerState.pendingTextEdit == null
    if (conversationKey != null && canPredict) {
        LifecycleResumeEffect(conversationKey, composerCallbacks) {
            composerCallbacks.onPredictionTargetChanged(conversationKey)
            onPauseOrDispose { composerCallbacks.onPredictionTargetChanged(null) }
        }
    }
    val prediction = inputPrediction?.takeIf { canPredict && !isStreaming && !isCompacting }
    val currentPrediction by rememberUpdatedState(prediction)
    val acceptLabel = stringResource(R.string.input_prediction_accept)
    val acceptPrediction: () -> Boolean = {
        val text = currentPrediction
        if (text != null && textFieldState.text.isEmpty() && textFieldState.composition == null) {
            textFieldState.setTextAndPlaceCursorAtEnd(text)
            true
        } else false
    }

    LaunchedEffect(isEditingMessage, inputSyncVersion) {
        // 编辑态与排队消息撤回由外部业务状态驱动；普通输入只保留在本地，避免每个字符把聊天舞台
        // 的消息流、滚动和 Markdown 一起带入重组。
        val versionChanged = inputSyncVersion != syncedVersion
        if (isEditingMessage || wasEditingMessage || versionChanged) {
            textFieldState.setTextAndPlaceCursorAtEnd(input)
        }
        if (isEditingMessage || (versionChanged && input.isNotEmpty() && focusInputOnSync)) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
        wasEditingMessage = isEditingMessage
        syncedVersion = inputSyncVersion
    }

    ComposerTextFieldSyncEffect(
        textFieldState = textFieldState,
        composerState = composerState,
        callbacks = composerCallbacks,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size ->
                onInputBarHeightChanged?.invoke(size.height)
            },
    ) {
        if (recognitionEnabled) SpeechInputFeedback(dictation, holdCancelling = holdCancelling)
        AnimatedVisibility(
            visible = queuedMessages.isNotEmpty(),
            enter = fadeIn(tween(160)) + expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                expandFrom = Alignment.Bottom,
            ),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(150)),
        ) {
            AgentChatQueueStrip(
                queuedMessages = queuedMessages,
                isStreaming = isStreaming,
                onSteer = onSteerQueuedMessage,
                onRecall = { id -> onRecallQueuedMessage(id, textFieldState.text.toString()) },
                onRemove = onRemoveQueuedMessage,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        // 不用 AnimatedVisibility 包这排胶囊：它的 expandVertically 是「按内容高度测量」，
        // 在这条路径下 LazyRow 拿不到可滚动的横向约束，多文件时拖不动。
        // 直接按条件渲染，把高度动画让给下面输入框自身的布局。
        if (pendingFileReferences.isNotEmpty()) {
            PendingFileReferenceStrip(
                references = pendingFileReferences,
                onRemoveReference = onRemoveFileReference,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        AnimatedVisibility(
            visible = pendingImages.isNotEmpty(),
            enter = fadeIn(tween(180)) + expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                expandFrom = Alignment.Bottom,
            ),
            exit = fadeOut(tween(120)) + shrinkVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                shrinkTowards = Alignment.Bottom,
            ),
        ) {
            PendingImageStrip(
                images = pendingImages,
                onRemoveImage = onRemoveImage,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        AnimatedVisibility(
            visible = isEditingMessage,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(140)),
        ) {
            Text(
                text = if (preserveFollowingMessages) {
                    stringResource(R.string.chat_edit_preserve_following)
                } else if (editHasLaterTurns) {
                    stringResource(R.string.chat_edit_replace_later)
                } else {
                    stringResource(R.string.chat_edit_replace_message)
                },
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                // 与输入框内正文同一起点（容器 10dp + 文本 8dp）。
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
            )
        }
        // 两个主题共用同一个普通圆角轮廓：
        // - 阴影必须与卡片轮廓完全一致，否则边缘会露出两套轮廓，观感就是「阴影重叠」；
        // - 超椭圆（SquircleShape / GlassShape）在系统 elevation 阴影下无法保证轮廓一致。
        val inputCardShape = remember { RoundedCornerShape(24.dp) }
        val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
        // 输入栏操作键统一材质：与胶囊同一套玻璃底，不再是主色块
        val actionBg = chatInputControlSurface()
        val actionBorder = MiuixTheme.colorScheme.outline.copy(alpha = 0.45f)
        val actionTint = MiuixTheme.colorScheme.onSurface
        val miuixInputBg = if (!isDark && MiuixTheme.colorScheme.surfaceContainer == MiuixTheme.colorScheme.surface) {
            Color(0xFFF5F6F8)
        } else {
            MiuixTheme.colorScheme.surfaceContainer
        }
        // 消息底包「半透明卡片」模式下，输入框底色跟随同一个 cardAlpha 一起透出壁纸；
        // 纯色卡片 / 无底板 / 无背景时返回的 alpha 为 1，保持原本表面不变。
        val chatInputAlpha = resolveChatSurfaceAlpha(
            appearance.chatBackground,
            io.github.mangi.eta.ui.components.chat.shell.ChatSurfaceRole.INPUT,
        )
        val defaultInputBorderColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.5f)
        val inputBorderColor by animateColorAsState(
            targetValue = when {
                isHoldingSpeech && holdCancelling -> StatusError.copy(alpha = 0.45f)
                isHoldingSpeech -> MiuixTheme.colorScheme.primary.copy(alpha = 0.38f)
                else -> defaultInputBorderColor
            },
            animationSpec = tween(durationMillis = 180),
            label = "input_container_border",
        )
        val inputBorderWidth by animateDpAsState(
            targetValue = if (isHoldingSpeech) 1.dp else 0.5.dp,
            animationSpec = tween(durationMillis = 160),
            label = "input_container_border_width",
        )
        var inputContainerTopPx by remember { mutableFloatStateOf(0f) }
        // 展开后，附件、思考和上下文菜单停靠在操作行上方，避免被顶栏裁切。
        val popupAnchor = Modifier.onGloballyPositioned { coordinates ->
            inputContainerTopPx = coordinates.boundsInWindow().top
        }
        // 速度读数与能力胶囊现在都放进输入框内部顶部那一行，容器外不再留独立行。
        val speedText = latestUsage?.let { u ->
            val decodeMs = u.decodeMs
            val tokens = u.decodeTokens ?: u.outputTokens
            if (decodeMs != null && decodeMs > 0L && tokens != null && tokens > 0) {
                formatTokensPerSecond(tokens.toDouble() / (decodeMs.toDouble() / 1_000.0)) + " tok/s"
            } else {
                null
            }
        }
        // 外层用 Column 纵向排列：横条在上、输入卡片在下。
        // 之前用 Box，后绘制的输入卡片会把横条整个盖住（实测横条消失）。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (expanded) Modifier else popupAnchor),
        ) {
            // 轮次横条放在输入框外面的上方，居中。
            if (topStartSlot != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    topStartSlot()
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        // 纯色 + 系统阴影的原因：
                        // glassPanel 的玻璃层引用整页 backdrop，页面切换时旧采样会留一帧；
                        // 它的阴影同样是一次性烘焙的离屏贴图，输入框宽度随输入法变化时
                        // 右侧会露出阴影重叠。输入框本身就是接近不透明的纯色卡片，
                        // 换成纯色 + 系统 elevation 阴影后视觉差异极小。
                        Modifier
                            .shadow(
                                elevation = 6.dp,
                                shape = inputCardShape,
                                clip = false,
                                ambientColor = Color.Black.copy(alpha = if (isDark) 0.30f else 0.12f),
                                spotColor = Color.Black.copy(alpha = if (isDark) 0.30f else 0.12f),
                            )
                            .background(miuixInputBg.copy(alpha = chatInputAlpha), inputCardShape)
                            .clip(inputCardShape)
                            .border(
                                width = inputBorderWidth,
                                color = inputBorderColor,
                                shape = inputCardShape,
                            )
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                val textScrollState = rememberScrollState()
                val expansion = animateFloatAsState(
                    targetValue = if (expanded) 1f else 0f,
                    animationSpec = tween(if (expanded) 240 else 200),
                    label = "chat_input_expansion",
                )
                var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                // 展开期间可能删改或发送草稿，按最新排版确定收起高度。
                val compactTextHeight by remember {
                    derivedStateOf {
                        textLayoutResult?.let {
                            it.getLineBottom(minOf(it.lineCount, CollapsedComposerMaxLines) - 1).toInt()
                        } ?: 0
                    }
                }
                var compactHeight by remember(prediction, compactTextHeight) { mutableIntStateOf(compactTextHeight) }
                val maxLines = if (expanded) Int.MAX_VALUE else CollapsedComposerMaxLines
                // 输入框内部顶部一行：左＝速度读数，右＝能力胶囊。
                // 轮次横条已移到框外上方居中，这里只放这两个只读指示。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .padding(start = 6.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 左上角：Token 用量环紧贴速度读数左侧，同高、无背景
                    if (showContextUsage && contextUsage.contextTokens != null) {
                        AgentContextUsageButton(
                            usage = contextUsage,
                            inputContainerTopPx = inputContainerTopPx,
                            onCompact = onCompactContext,
                            onOpenTokenUsage = onOpenTokenUsage,
                            canCompact = canCompactContext && !isStreaming,
                            compact = true,
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    if (speedText != null) {
                        Text(
                            text = speedText,
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.75f),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    CapabilityCapsule()
                }
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 36.dp)
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                        .layout { measurable, constraints ->
                            // 只在布局阶段读取进度，底部操作行不参与动画。
                            val progress = expansion.value
                            val viewport = if (!expanded && progress == 0f) {
                                constraints
                            } else {
                                val start = compactHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
                                val height = lerp(start, constraints.maxHeight, progress)
                                if (expanded) constraints.copy(minHeight = height, maxHeight = height)
                                else constraints.copy(minHeight = height)
                            }
                            val editor = measurable.measure(viewport)
                            if (!expanded && progress == 0f) compactHeight = editor.height
                            layout(editor.width, editor.height) { editor.placeRelative(0, 0) }
                        }
                        .composerScrollFade(textScrollState),
                    contentAlignment = Alignment.TopStart,
                    propagateMinConstraints = !expanded && prediction == null,
                ) {
                    // 占位文字与输入正文共用同一行高，首字输入时基线不跳动。
                    val inputTextStyle = MiuixTheme.textStyles.body1.copy(
                        lineHeight = 22.sp,
                        lineHeightStyle = EditorialLineHeightStyle,
                    )
                    val character = LocalRoleplayChat.current
                    androidx.compose.animation.AnimatedVisibility(
                        visible = prediction != null,
                        enter = fadeIn(tween(150)),
                        exit = ExitTransition.None,
                    ) {
                        prediction?.let { InputPredictionHint(it, inputTextStyle, maxLines) }
                    }
                    if (prediction == null && textFieldState.text.isBlank()) {
                        val hintColor by animateColorAsState(
                            targetValue = when {
                                isHoldingSpeech && holdCancelling -> StatusError
                                isHoldingSpeech -> MiuixTheme.colorScheme.primary
                                else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                            animationSpec = tween(durationMillis = 150),
                            label = "input_hint_color",
                        )
                        Text(
                            text = when {
                                isHoldingSpeech && holdCancelling ->
                                    stringResource(R.string.speech_hold_release_to_cancel)
                                isHoldingSpeech -> stringResource(R.string.voice_release_to_send)
                                // 角色对话的占位文字跟随角色，避免“交给 Fta”打断沉浸感。
                                character != null && isStreaming ->
                                    stringResource(R.string.chat_character_typing, character.characterName)
                                character != null -> stringResource(R.string.chat_character_input_hint, character.characterName)
                                isStreaming -> stringResource(R.string.chat_eta_working)
                                else -> stringResource(R.string.chat_input_hint)
                            },
                            style = inputTextStyle,
                            color = hintColor,
                        )
                    }
                    val submitDraftFromKeyboard: () -> Unit = {
                        if (canSend && !isCompacting) {
                            dictation.cancel()
                            val submittedText = textFieldState.text.toString()
                            textFieldState.clearText()
                            if (isStreaming) {
                                onInterruptAndSubmit(submittedText)
                            } else {
                                onSubmit(submittedText)
                            }
                        }
                    }
                    val composerInputTransformation = rememberComposerInputTransformation(
                        textFieldState = textFieldState,
                        tokens = composerState.inlineTokens,
                        armedTokenId = composerState.armedTokenId,
                        onSyncInlineTokens = composerCallbacks.onSyncInlineTokens,
                    )
                    val composerOutputTransformation = rememberComposerOutputTransformation(
                        tokens = composerState.inlineTokens,
                        armedTokenId = composerState.armedTokenId,
                    )
                    InterceptPlatformTextInput(interceptor = { request, next ->
                        next.startInputMethod { info ->
                            PredictionInputConnection(request.createInputConnection(info), textFieldState) { currentPrediction }
                        }
                    }) {
                    BasicTextField(
                        state = textFieldState,
                        modifier = Modifier
                            .then(if (expanded || prediction != null) Modifier.matchParentSize() else Modifier.fillMaxWidth())
                            .appendTextContextMenuComponents {
                                if (currentPrediction != null) {
                                    item(key = R.string.input_prediction_accept, label = acceptLabel) {
                                        if (acceptPrediction()) close()
                                    }
                                }
                            }
                            .focusRequester(focusRequester)
                            .composerHardwareKeyHandler(
                                isPopupVisible = composerState.isPopupVisible,
                                isComposing = { textFieldState.composition != null },
                                onSpace = acceptPrediction,
                                callbacks = composerCallbacks,
                            )
                            .drawComposerInlineTokenPills(
                                textLayoutResultProvider = { textLayoutResult },
                                scrollState = textScrollState,
                                tokens = composerState.inlineTokens,
                                armedTokenId = composerState.armedTokenId,
                                primaryColor = MiuixTheme.colorScheme.primary,
                                isDark = isDark,
                            )
                            .onFocusChanged { isInputFocused = it.isFocused }
                            .onPreviewKeyEvent { keyEvent ->
                                if (enterToSend &&
                                    keyEvent.type == KeyEventType.KeyDown &&
                                    (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter) &&
                                    !keyEvent.isShiftPressed &&
                                    !keyEvent.isCtrlPressed &&
                                    !keyEvent.isAltPressed
                                ) {
                                    submitDraftFromKeyboard()
                                    true
                                } else {
                                    false
                                }
                            },
                        keyboardOptions = KeyboardOptions(
                            imeAction = if (enterToSend) ImeAction.Send else ImeAction.Default,
                        ),
                        onKeyboardAction = if (enterToSend) {
                            KeyboardActionHandler { submitDraftFromKeyboard() }
                        } else {
                            null
                        },
                        inputTransformation = composerInputTransformation,
                        outputTransformation = composerOutputTransformation,
                        scrollState = textScrollState,
                        onTextLayout = { getResult -> textLayoutResult = getResult() },
                        textStyle = inputTextStyle.copy(color = MiuixTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        lineLimits = TextFieldLineLimits.MultiLine(
                            minHeightInLines = 1,
                            maxHeightInLines = maxLines,
                        ),
                    )
                    }
                    ComposerGhostArgumentHint(
                        hint = composerState.ghostArgumentHint,
                        leadingCommandToken = composerState.claimedCommandToken,
                        textLayoutResult = textLayoutResult,
                        scrollState = textScrollState,
                        textStyle = inputTextStyle,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = ChatInputControlHitSize)
                        .then(if (expanded) popupAnchor else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                        if (isEditingMessage) {
                            IconButton(
                                onClick = {
                                    onExpandedChange(false)
                                    onCancelMessageEdit()
                                },
                                minWidth = ChatInputControlHitSize,
                                minHeight = ChatInputControlHitSize,
                            ) {
                                Icon(
                                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close1),
                                    contentDescription = stringResource(R.string.ui_cancel_edit_c698df),
                                    modifier = Modifier.size(ChatInputControlGlyphSize),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        } else {
                            val triggerFromShortcut: (ComposerTriggerKind) -> Unit = { kind ->
                                focusRequester.requestFocus()
                                keyboard?.show()
                                composerCallbacks.onTriggerShortcut(kind)
                            }
                            AgentAttachmentPickerButton(
                                glassBackdrop = glassBackdrop,
                                inputContainerTopPx = inputContainerTopPx,
                                onAttachImage = onAttachImage,
                                onAttachFiles = onAttachFiles,
                                onAttachFolder = onAttachFolder,
                                onAttachFilePath = onAttachFilePath,
                                onTriggerReference = { triggerFromShortcut(ComposerTriggerKind.AT) },
                                onTriggerCommand = { triggerFromShortcut(ComposerTriggerKind.SLASH) },
                            )

                            // 左组三颗键靠 34dp 命中区的 4dp 留白自然分隔（相邻间距 8dp）：
                            // 附件/审批是 34dp 命中盒、视觉 26dp，深度胶囊补 4dp 侧边距对齐。
                            RunAndApprovalChip()

                            if (availableReasoningEfforts.isNotEmpty()) {
                                ThinkingEffortChip(
                                    effort = reasoningEffort,
                                    options = availableReasoningEfforts,
                                    enabled = !isStreaming,
                                    glassBackdrop = glassBackdrop,
                                    inputContainerTopPx = inputContainerTopPx,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                    onEffortChange = onReasoningEffortChange,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        // 中间段：麦克风与 Token 用量环相邻居中；右侧只留运行控制键
                        if (isStreaming && !isCompacting) {
                            RunActionButton(
                                onClick = { if (isRunPaused) onResume() else onPause() },
                                contentDescription = if (isRunPaused) "继续" else "暂停",
                                background = actionBg,
                                border = actionBorder,
                            ) {
                                Icon(
                                    imageVector = if (isRunPaused) rememberSymbolVector(MiuixIcons.Symbol.Play) else rememberSymbolVector(MiuixIcons.Symbol.Pause),
                                    contentDescription = null,
                                    modifier = Modifier.size(ActionIconSize),
                                    tint = actionTint,
                                )
                            }
                        }

                        IconButton(
                            onClick = { onExpandedChange(!expanded) },
                            minWidth = 34.dp,
                            minHeight = 34.dp,
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(
                                    if (expanded) R.drawable.ic_minimize else R.drawable.ic_expand,
                                ),
                                contentDescription = stringResource(
                                    if (expanded) R.string.chat_minimize_input else R.string.chat_expand_input,
                                ),
                                modifier = Modifier.size(20.dp),
                                tint = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))

                        // 右组：暂停 / 麦克风 / 停止或发送，四颗键等间距连成一串
                        if (micVisible) {
                            SpeechDictationButton(
                                controller = dictation,
                                enabled = !isCompacting,
                                holdCancelling = holdCancelling,
                                onHoldCancellingChange = { holdCancelling = it },
                            )
                        }

                        val showStreamingSend = isStreaming && !isCompacting && canSend
                        val submitCurrentDraft: (Boolean) -> Unit = { interrupt ->
                            if (canSend) {
                                dictation.cancel()
                                if (composerState.isPopupVisible) {
                                    composerCallbacks.onDismissPopup()
                                }
                                val submittedText = textFieldState.text.toString()
                                textFieldState.clearText()
                                onExpandedChange(false)
                                if (interrupt) {
                                    onInterruptAndSubmit(submittedText)
                                } else {
                                    onSubmit(submittedText)
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = showStreamingSend,
                            enter = fadeIn(tween(140)) + scaleIn(tween(160), initialScale = 0.78f) + expandHorizontally(tween(160)),
                            exit = fadeOut(tween(100)) + scaleOut(tween(120), targetScale = 0.78f) + shrinkHorizontally(tween(140)),
                        ) {
                            IconButton(
                                onClick = onStop,
                                minWidth = ChatInputControlHitSize,
                                minHeight = ChatInputControlHitSize,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(StopVisualSize)
                                        .glassCapsule(
                                            shape = GlassShape(StopVisualSize / 2),
                                            fallbackColor = actionBg,
                                            borderColor = actionBorder,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.Prohibit),
                                        contentDescription = stringResource(R.string.chat_stop),
                                        modifier = Modifier.size(StopIconSize),
                                        tint = actionTint,
                                    )
                                }
                            }
                        }

                        val showPrimaryStop = isStreaming && !showStreamingSend
                        val sendCircleSize = if (showPrimaryStop) StopVisualSize else ChatInputControlVisualSize
                        val ink = MiuixTheme.colorScheme.onSurface.copy(alpha = 1f)
                        // 发送/停止按钮与其他操作键统一主色底，不再用实心 onSurface/primary
                        val sendButtonColor = actionBg
                        Box(
                            modifier = Modifier
                                .size(ChatInputControlHitSize)
                                .clip(CircleShape)
                                .combinedClickable(
                                    enabled = isStreaming || canSend,
                                    onClick = {
                                        if (showPrimaryStop) {
                                            onStop()
                                        } else {
                                            submitCurrentDraft(false)
                                        }
                                    },
                                    onLongClick = if (showStreamingSend) {
                                        {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                            submitCurrentDraft(true)
                                        }
                                    } else {
                                        null
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(sendCircleSize)
                                    .glassCapsule(
                                        shape = GlassShape(sendCircleSize / 2),
                                        fallbackColor = sendButtonColor,
                                        borderColor = actionBorder,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                AnimatedContent(
                                    targetState = showPrimaryStop,
                                    transitionSpec = {
                                        (fadeIn(tween(130)) + scaleIn(tween(160), initialScale = 0.72f))
                                            .togetherWith(
                                                fadeOut(tween(90)) +
                                                    scaleOut(tween(110), targetScale = 0.72f)
                                            )
                                    },
                                    label = "send_stop_icon",
                                ) { stopIcon ->
                                    Icon(
                                        imageVector = if (stopIcon) {
                                            rememberSymbolVector(MiuixIcons.Symbol.Prohibit)
                                        } else {
                                            rememberSymbolVector(MiuixIcons.Symbol.Send)
                                        },
                                        contentDescription = when {
                                            stopIcon -> stringResource(R.string.chat_stop)
                                            isEditingMessage && preserveFollowingMessages -> stringResource(R.string.chat_save_message)
                                            else -> stringResource(R.string.chat_send)
                                        },
                                        modifier = Modifier.size(if (stopIcon) StopIconSize else ChatInputControlGlyphSize),
                                        tint = when {
                                            stopIcon -> actionTint
                                            canSend -> actionTint
                                            else -> actionTint.copy(alpha = 0.6f)
                                        },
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
private fun InputPredictionHint(prediction: String, inputStyle: TextStyle, lineLimit: Int) {
    val colors = MiuixTheme.colorScheme
    val label = stringResource(R.string.input_prediction_space_hint)
    val labelStyle = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.sp, lineHeight = 16.sp)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val hintId = "spaceHint"
    BoxWithConstraints {
        val inset = 6.dp
        val padding = with(density) { inset.roundToPx() * 2 }
        val labelLayout = measurer.measure(
            label, labelStyle, maxLines = 2, constraints = constraints.offset(horizontal = -padding),
        )
        // 窄屏下提示可能折成两行，固定行高会让它伸出预览区。
        val maxLines = lineLimit - (labelLayout.lineCount - 1)
        val style = if (labelLayout.lineCount == 1) inputStyle else inputStyle.copy(
            lineHeightStyle = EditorialLineHeightStyle.copy(mode = LineHeightStyle.Mode.PerLine),
        )
        val hint = InlineTextContent(
            placeholder = with(density) {
                Placeholder(
                    width = (labelLayout.size.width + padding).coerceAtMost(constraints.maxWidth).toSp(),
                    height = maxOf(18.sp.roundToPx(), labelLayout.size.height + 2.dp.roundToPx()).toSp(),
                    placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                )
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.onSurface.copy(alpha = 0.08f), RoundedCornerShape(5.dp))
                    .padding(horizontal = inset),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = labelStyle,
                    color = colors.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        fun withHint(body: String) = buildAnnotatedString {
            append(body)
            append(' ')
            appendInlineContent(hintId, label)
        }
        val fullText = withHint(prediction)
        val preview = remember(fullText, measurer, style, hint.placeholder, constraints, maxLines) {
            fun fits(text: AnnotatedString) = measurer.measure(
                text = text,
                style = style,
                constraints = constraints,
                placeholders = listOf(AnnotatedString.Range(hint.placeholder, text.length - label.length, text.length)),
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            ).placeholderRects.singleOrNull() != null

            if (fits(fullText)) return@remember fullText
            // 只缩短预览正文，给末尾的操作提示留出空间，并避免截断组合字符。
            val boundaries = graphemeBoundaries(prediction)
            fun clipped(index: Int) = withHint(prediction.take(boundaries[index]).trimEnd() + "…")
            var low = 0
            var high = boundaries.lastIndex
            while (low + 1 < high) {
                val mid = (low + high) / 2
                if (fits(clipped(mid))) low = mid else high = mid
            }
            clipped(low)
        }
        Text(
            text = preview,
            modifier = Modifier.semantics { text = fullText },
            inlineContent = mapOf(hintId to hint),
            style = style,
            color = colors.onSurfaceVariantSummary,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 思考强度胶囊：仅含开关两态时单击直接切换，支持多档强度时展开菜单并在胶囊上直接标明档位。
 * 宽度不再设上限，按文字自适应（长档位名、大字号不再被截断成省略号）。
 */
@Composable
private fun ThinkingEffortChip(
    effort: ReasoningEffort,
    options: List<ReasoningEffort>,
    enabled: Boolean,
    glassBackdrop: Backdrop?,
    inputContainerTopPx: Float,
    onEffortChange: (ReasoningEffort) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPopup by remember { mutableStateOf(false) }
    var chipTopPx by remember { mutableFloatStateOf(0f) }
    var chipBottomPx by remember { mutableFloatStateOf(0f) }
    var measuredPopupHeightPx by remember { mutableFloatStateOf(0f) }
    val active = effort != ReasoningEffort.OFF
    val interactive = enabled && options.size > 1
    val binaryToggleTarget = remember(options, effort) {
        if (options.size == 2 && ReasoningEffort.OFF in options) {
            options.firstOrNull { it != effort }
        } else {
            null
        }
    }
    val popupAnchor = rememberGlassPopupAnchor()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(interactive) {
        if (!interactive) showPopup = false
    }

    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val ink = colors.onSurface.copy(alpha = 1f)
    // 背景与描边固定用激活态主色，不再随 active 变淡：
    // 对话运行中 UI 的 reasoningEffort 会换成运行时归一化值（常为 OFF），
    // 若按 active 取淡色，胶囊背景会看起来「消失」，停止后又随草稿值恢复。
    // 文字色仍按 active 变化，OFF 时灰显表达档位关闭。
    // 玻璃/容器材质上使用常规前景色；背景不再依赖 active，运行中也不会消失
    val contentColor = if (active) colors.primary else ink.copy(alpha = if (isDark) 0.62f else 0.58f)
    val bgColor = colors.surfaceContainer
    val borderColor = colors.outline.copy(alpha = 0.45f)

    val chipLabel = effort.localizedLabel()
    val accessibilityLabel = stringResource(R.string.chat_reasoning_effort, effort.localizedLabel())
    // remember 的计算 lambda 不是 composable 上下文，先在这里把文案算好供菜单读取
    val effortLabels = options.associateWith { it.localizedLabel() }
    val interactionSource = remember { MutableInteractionSource() }
    val useTransformPopup = binaryToggleTarget == null
    val popupLayout = rememberInputBarPopupLayout(
        inputContainerTopPx = inputContainerTopPx,
        anchorTopPx = chipTopPx,
        anchorBottomPx = chipBottomPx,
        measuredHeightPx = measuredPopupHeightPx,
    )
    val chipContent: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_atom),
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = contentColor,
            )
            Text(
                text = chipLabel,
                // 窄屏同时显示停止和发送时，档位名放不下就只保留图标和完整的读屏说明。
                modifier = Modifier.layout { measurable, constraints ->
                    val label = measurable.measure(constraints.copy(maxWidth = Constraints.Infinity))
                    if (label.width <= constraints.maxWidth) {
                        layout(label.width, label.height) { label.placeRelative(0, 0) }
                    } else {
                        layout(0, 0) {}
                    }
                }.padding(start = 5.dp),
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    Box(
        // anchor 类 modifier 必须挂在不画玻璃的外层：glassPopupAnchor 与 glassPanel 同链时
        // 会把玻璃的投影与材质挡掉，表现就是「执行中胶囊只剩一块平板、没有阴影」。
        // 执行中档位列表从两档变多档 -> binaryToggleTarget 变 null -> 走 transform popup，
        // 所以只在运行状态下触发，停止后又恢复正常。
        modifier = modifier
            .then(
                if (useTransformPopup) {
                    Modifier.glassPopupAnchor(anchor = popupAnchor, cornerRadius = 15.dp)
                } else {
                    Modifier
                },
            )
            .onGloballyPositioned {
                val bounds = it.boundsInWindow()
                chipTopPx = bounds.top
                chipBottomPx = bounds.bottom
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = ChatInputControlVisualSize)
                .glassCapsule(
                    shape = GlassShape(ChatInputControlVisualSize / 2),
                    fallbackColor = chatInputControlSurface(),
                    borderColor = colors.outline.copy(alpha = 0.45f),
                )
                // 反馈层恒开：glassPress 在 enabled=false 时会整体压低不透明度，
                // 而运行中输入栏把 interactive 置成 false，结果只有「执行中」这一颗胶囊背景变淡、看起来消失。
                // 是否响应点击仍由下面 clickable 的 enabled 控制。
                .then(
                    Modifier.glassPress(interactionSource, enabled = true)
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = interactive,
                    role = Role.Button,
                    onClick = {
                        if (binaryToggleTarget != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onEffortChange(binaryToggleTarget)
                        } else showPopup = true
                    },
                )
                .semantics {
                    contentDescription = accessibilityLabel
                }
                .padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
            chipContent()
        }
        if (binaryToggleTarget == null) {
            val overlayBackdrop = currentGlassOverlayBackdrop() ?: glassBackdrop
            EtaTopLayer {
                GlassTransformPopup(
                    show = showPopup && interactive,
                    onDismissRequest = { showPopup = false },
                    anchor = popupAnchor,
                    backdrop = overlayBackdrop,
                    visuals = chatGlassPopupVisuals(),
                    gap = popupLayout.gap,
                    sizing = GlassPopupSizing(maxHeight = popupLayout.maxHeight),
                    onMeasured = { measuredPopupHeightPx = it.height },
                    anchorContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(min = ChatInputControlVisualSize)
                                                        .glassCapsule(
                                    shape = GlassShape(ChatInputControlVisualSize / 2),
                                    fallbackColor = chatInputControlSurface(),
                                    borderColor = colors.outline.copy(alpha = 0.45f),
                                )
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            chipContent()
                        }
                    },
                ) {
                    options.forEach { option ->
                        GlassPopupItem(
                            text = effortLabels[option].orEmpty(),
                            selected = option == effort,
                            onClick = {
                                showPopup = false
                                onEffortChange(option)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingImageStrip(
    images: List<PendingImageUi>,
    onRemoveImage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val imagePreviewer = LocalChatImagePreviewer.current
    val itemBounds = remember { HashMap<String, Rect>() }
    val attachmentBgAlpha = resolveChatSurfaceAlpha(
        LocalAppearanceSettings.current.chatBackground,
        ChatSurfaceRole.CONTROL,
    )
    var previousCount by remember { mutableIntStateOf(images.size) }
    LaunchedEffect(images.size) {
        if (images.size > previousCount && images.isNotEmpty()) {
            listState.animateScrollToItem(images.lastIndex)
        }
        previousCount = images.size
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(
            items = images,
            key = { _, item -> item.id },
        ) { index, image ->
            Box(
                modifier = Modifier
                    .animateItem(
                        fadeInSpec = null,
                        placementSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        fadeOutSpec = tween(durationMillis = 120),
                    )
                    .attachmentItemEntrance()
                    .size(64.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) itemBounds[image.id] = coords.boundsInWindow()
                    }
                    .graphicsLayer {
                        alpha = if (imagePreviewer?.isPresenting(PendingImagesGroupKey, index) == true) 0f else 1f
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (attachmentBgAlpha >= 0.999f) MiuixTheme.colorScheme.surfaceContainer
                        else MiuixTheme.colorScheme.surfaceContainer.copy(alpha = attachmentBgAlpha),
                    )
                    .border(
                        width = 0.5.dp,
                        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .then(
                        if (imagePreviewer != null) {
                            Modifier.clickable {
                                imagePreviewer.open(
                                    images = images.map { it.dataUrl },
                                    initialIndex = index,
                                    groupKey = PendingImagesGroupKey,
                                    sourceBoundsProvider = { page -> images.getOrNull(page)?.let { itemBounds[it.id] } },
                                    sourceCornerRadius = 12.dp,
                                )
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                rememberDataUrlBitmap(image.dataUrl)?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = stringResource(R.string.chat_view_image),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                // 可见圆点保持小巧，触控区放大到右上角 32dp，避免误触缩略图。
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(32.dp)
                        .clickable(interactionSource = null, indication = null) { onRemoveImage(image.id) },
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(4.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.58f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close1),
                            contentDescription = stringResource(R.string.ui_remove_image_089db3),
                            modifier = Modifier.size(11.dp),
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

private const val PendingImagesGroupKey = "pending_images_strip"

@Composable
private fun ReasoningEffort.localizedLabel(): String = stringResource(
    when (this) {
        ReasoningEffort.OFF -> R.string.reasoning_effort_off
        ReasoningEffort.DEFAULT -> R.string.reasoning_effort_default
        ReasoningEffort.MINIMAL -> R.string.reasoning_effort_minimal
        ReasoningEffort.LOW -> R.string.reasoning_effort_low
        ReasoningEffort.MEDIUM -> R.string.reasoning_effort_medium
        ReasoningEffort.HIGH -> R.string.reasoning_effort_high
        ReasoningEffort.XHIGH -> R.string.reasoning_effort_xhigh
        ReasoningEffort.MAX -> R.string.reasoning_effort_max
    },
)
