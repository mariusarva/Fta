package io.github.mangi.eta.ui.components

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import java.io.File
import java.util.UUID
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Widget
import top.yukonga.miuix.kmp.icon.symbol.Camera
import top.yukonga.miuix.kmp.icon.symbol.Close

private const val CAMERA_CAPTURE_DIR = "camera_captures"
private const val CAMERA_CAPTURE_PREFIX = "capture-"
private const val CAMERA_CAPTURE_STALE_MS = 60L * 60L * 1000L

private fun prepareCameraCaptureFile(context: Context): File? {
    val dir = File(context.cacheDir, CAMERA_CAPTURE_DIR)
    if (!dir.isDirectory && !dir.mkdirs()) return null
    val cutoff = System.currentTimeMillis() - CAMERA_CAPTURE_STALE_MS
    dir.listFiles()?.forEach { candidate ->
        if (candidate.isFile && candidate.name.startsWith(CAMERA_CAPTURE_PREFIX) && candidate.lastModified() < cutoff) {
            candidate.delete()
        }
    }
    val file = File(dir, "$CAMERA_CAPTURE_PREFIX${UUID.randomUUID()}.jpg")
    return if (runCatching { file.createNewFile() }.getOrDefault(false)) file else null
}

private fun cameraCaptureUri(context: Context, file: File) =
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

internal val ChatInputPopupMargin = 8.dp
internal val ChatInputActionSize = 40.dp
internal val ChatInputActionIconSize = 24.dp

internal data class InputBarPopupLayout(
    val gap: Dp,
    val maxHeight: Dp,
)

/** 首次点击（popup 尚未测量到高度）时需要触发重测兜底。 */
internal fun popupMeasurementNeedsRemeasure(measuredHeightPx: Float, show: Boolean): Boolean =
    show && measuredHeightPx <= 0f

/** 会话切换后旧的锚点/高度测量状态必须失效，避免重载会话首点不弹。 */
internal fun popupMeasurementSessionChanged(previousKey: String?, newKey: String?): Boolean =
    previousKey != newKey

/**
 * 底部输入区弹窗需悬浮在整块输入容器上方，避免回退向上展开时压住按钮与输入栏本身。
 *
 * `GlassTransformPopup` 内部按无 `ime` 的窗口底边判断是否向下展开；当软键盘抬高输入栏时，
 * 下方看似空余极大而触发向下对齐，导致菜单压回输入框并被键盘裁切。这里按相同的窗口底边
 * 提前判定实际对齐方向，并在向下对齐分支反推 `gap`，让菜单底边始终停在输入栏上方 [ChatInputPopupMargin]。
 */
internal fun calculateInputBarPopupLayout(
    inputContainerTopPx: Float,
    anchorTopPx: Float,
    anchorBottomPx: Float,
    measuredHeightPx: Float,
    statusBarTopPx: Float,
    windowBottomPx: Float,
    safeMarginPx: Float,
    marginPx: Float,
    density: Float,
    defaultMaxHeightDp: Dp = GlassPopupDefaults.MaxHeight,
): InputBarPopupLayout {
    val maxHeightDp = if (inputContainerTopPx > statusBarTopPx) {
        ((inputContainerTopPx - statusBarTopPx - marginPx - safeMarginPx) / density).dp
    } else {
        defaultMaxHeightDp
    }.coerceIn(96.dp, defaultMaxHeightDp)

    if (inputContainerTopPx <= 0f || anchorBottomPx <= 0f) {
        return InputBarPopupLayout(gap = 0.dp, maxHeight = maxHeightDp)
    }

    val targetBottomPx = inputContainerTopPx - marginPx
    val baseGapPx = (targetBottomPx - anchorBottomPx).coerceAtMost(0f)
    val gapPx = if (measuredHeightPx > 0f && anchorTopPx > 0f) {
        val minTopPx = statusBarTopPx + safeMarginPx
        val shiftedTop = anchorTopPx + baseGapPx
        val below = windowBottomPx - safeMarginPx - shiftedTop
        val above = targetBottomPx - minTopPx
        val willAlignTop = measuredHeightPx <= below || below >= above
        if (willAlignTop) {
            ((targetBottomPx - measuredHeightPx) - anchorTopPx).coerceAtMost(0f)
        } else {
            baseGapPx
        }
    } else {
        baseGapPx
    }
    return InputBarPopupLayout(gap = (gapPx / density).dp, maxHeight = maxHeightDp)
}

@Composable
internal fun rememberInputBarPopupLayout(
    inputContainerTopPx: Float,
    anchorTopPx: Float,
    anchorBottomPx: Float,
    measuredHeightPx: Float,
): InputBarPopupLayout {
    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val captionBarBottomPx = WindowInsets.captionBar.getBottom(density).toFloat()
    val windowBottomPx = LocalWindowInfo.current.containerSize.height - navBarBottomPx - captionBarBottomPx
    return with(density) {
        calculateInputBarPopupLayout(
            inputContainerTopPx = inputContainerTopPx,
            anchorTopPx = anchorTopPx,
            anchorBottomPx = anchorBottomPx,
            measuredHeightPx = measuredHeightPx,
            statusBarTopPx = statusBarTopPx,
            windowBottomPx = windowBottomPx,
            safeMarginPx = GlassPopupDefaults.SafeMargin.toPx(),
            marginPx = ChatInputPopupMargin.toPx(),
            density = this.density,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AgentAttachmentPickerButton(
    glassBackdrop: Backdrop?,
    inputContainerTopPx: Float,
    onAttachImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onTriggerReference: (() -> Unit)? = null,
    onTriggerCommand: (() -> Unit)? = null,
    conversationKey: String? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showPopup by remember { mutableStateOf(false) }
    var showPathDialog by remember { mutableStateOf(false) }
    var showPhotoPickerFallbackDialog by remember { mutableStateOf(false) }
    val pathInputState = remember { TextFieldState() }
    var buttonTopPx by remember(conversationKey) { mutableFloatStateOf(0f) }
    var buttonBottomPx by remember(conversationKey) { mutableFloatStateOf(0f) }
    var measuredPopupHeightPx by remember(conversationKey) { mutableFloatStateOf(0f) }
    val popupAnchor = rememberGlassPopupAnchor()
    var pendingCameraPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraUnavailableMessage = stringResource(R.string.attachment_camera_unavailable)
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val path = pendingCameraPhotoPath
        pendingCameraPhotoPath = null
        if (path != null) {
            val file = File(path)
            if (success && file.isFile && file.length() > 0L) {
                runCatching { cameraCaptureUri(context, file) }
                    .onSuccess { uri -> onAttachImage(uri.toString()) }
                    .onFailure { file.delete() }
            } else {
                file.delete()
            }
        }
    }
    val documentImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        uris.forEach { uri ->
            onAttachImage(uri.toString())
        }
    }
    LaunchedEffect(Unit) {
        PhotoPickerFallback.events.collect {
            showPhotoPickerFallbackDialog = true
        }
    }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            onAttachImage(uri.toString())
        }
    }
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onAttachFiles(uris.map { it.toString() })
    }
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onAttachFolder(uri.toString())
    }

    val options = listOf(
        stringResource(R.string.attachment_camera),
        stringResource(R.string.attachment_image),
        stringResource(R.string.attachment_file),
        stringResource(R.string.attachment_folder),
        stringResource(R.string.attachment_enter_path),
    )
    val onSelectOption: (Int) -> Unit = { index ->
        when (index) {
            0 -> {
                val photoFile = prepareCameraCaptureFile(context)
                val photoUri = photoFile?.let { file ->
                    runCatching { cameraCaptureUri(context, file) }.getOrNull()
                }
                if (photoFile == null || photoUri == null) {
                    photoFile?.delete()
                    Toast.makeText(context, cameraUnavailableMessage, Toast.LENGTH_SHORT).show()
                } else {
                    pendingCameraPhotoPath = photoFile.absolutePath
                    runCatching { cameraLauncher.launch(photoUri) }.onFailure {
                        pendingCameraPhotoPath = null
                        photoFile.delete()
                        Toast.makeText(context, cameraUnavailableMessage, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            1 -> {
                val launched = runCatching {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                }.isSuccess
                if (!launched) {
                    runCatching { documentImagePicker.launch(arrayOf("image/*")) }
                }
            }
            2 -> filePicker.launch(arrayOf("*/*"))
            3 -> folderPicker.launch(null)
            4 -> {
                pathInputState.clearText()
                showPathDialog = true
            }
        }
    }

    val popupLayout = rememberInputBarPopupLayout(
        inputContainerTopPx = inputContainerTopPx,
        anchorTopPx = buttonTopPx,
        anchorBottomPx = buttonBottomPx,
        measuredHeightPx = measuredPopupHeightPx,
    )
    val buttonInteractionSource = remember { MutableInteractionSource() }
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(ChatInputControlHitSize)
                .glassPopupAnchor(
                    anchor = popupAnchor,
                    cornerRadius = ChatInputControlVisualSize / 2,
                )
                .onGloballyPositioned {
                    val bounds = it.boundsInWindow()
                    buttonTopPx = bounds.top
                    buttonBottomPx = bounds.bottom
                }
                .clip(CircleShape)
                .glassPress(buttonInteractionSource)
                .combinedClickable(
                    interactionSource = buttonInteractionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        if (popupMeasurementNeedsRemeasure(measuredPopupHeightPx, show = true)) {
                            buttonTopPx = 0f
                            buttonBottomPx = 0f
                            measuredPopupHeightPx = 0f
                        }
                        showPopup = true
                    },
                    onLongClick = if (onTriggerCommand != null) {
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTriggerCommand()
                        }
                    } else {
                        null
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // 与深度/审批胶囊、麦克风、运行键同一个玻璃圆，不再是裸图标
            Box(
                modifier = Modifier
                    .size(ChatInputControlVisualSize)
                    .glassCapsule(
                        shape = GlassShape(ChatInputControlVisualSize / 2),
                        fallbackColor = chatInputControlSurface(),
                        borderColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.45f),
                    )
                    .glassPopupAnchorContent(popupAnchor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Add),
                    contentDescription = stringResource(R.string.ui_add_attachment_dba9e8),
                    modifier = Modifier.size(ChatInputControlGlyphSize),
                    tint = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                )
            }
        }
        val overlayBackdrop = currentGlassOverlayBackdrop() ?: glassBackdrop
        // rememberSymbolVector 是 @Composable，必须先在这里取好，remember 的 block 里不能调
        val symbolCamera = rememberSymbolVector(MiuixIcons.Symbol.Camera)
        val symbolImage = rememberSymbolVector(MiuixIcons.Symbol.Image)
        val symbolFile = rememberSymbolVector(MiuixIcons.Symbol.File)
        val symbolFolder = rememberSymbolVector(MiuixIcons.Symbol.Folder)
        val symbolEdit = rememberSymbolVector(MiuixIcons.Symbol.Edit)
        val optionIcons = remember(symbolCamera, symbolImage, symbolFile, symbolFolder, symbolEdit) {
            listOf(symbolCamera, symbolImage, symbolFile, symbolFolder, symbolEdit)
        }
        val referenceIcon = rememberSymbolVector(MiuixIcons.Symbol.Link)
        val commandIcon = rememberSymbolVector(MiuixIcons.Symbol.Widget)
        // called-side state bridge: keep latest show even if caller composition is recreated
        val currentShow by rememberUpdatedState(showPopup)
        EtaTopLayer {
            GlassTransformPopup(
                show = currentShow,
                onDismissRequest = { showPopup = false },
                anchor = popupAnchor,
                backdrop = overlayBackdrop,
                visuals = chatGlassPopupVisuals(),
                gap = popupLayout.gap,
                sizing = GlassPopupSizing(maxHeight = popupLayout.maxHeight),
                onMeasured = { measuredPopupHeightPx = it.height },
                anchorContent = {
                    Icon(
                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.Add),
                        contentDescription = null,
                        modifier = Modifier.size(23.dp),
                        tint = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                    )
                },
            ) {
                options.forEachIndexed { index, option ->
                    GlassPopupItem(
                        text = option,
                        icon = optionIcons[index],
                        onClick = {
                            showPopup = false
                            onSelectOption(index)
                        },
                    )
                }
                if (onTriggerReference != null || onTriggerCommand != null) {
                    HorizontalDivider(
                        modifier = Modifier.padding(
                            horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
                            vertical = GlassPopupDefaults.DividerPaddingVertical,
                        ),
                        thickness = GlassPopupDefaults.DividerThickness,
                        color = MiuixTheme.colorScheme.dividerLine,
                    )
                    if (onTriggerReference != null) {
                        GlassPopupItem(
                            text = "引用上下文 (@)",
                            icon = referenceIcon,
                            onClick = {
                                showPopup = false
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTriggerReference()
                            },
                        )
                    }
                    if (onTriggerCommand != null) {
                        GlassPopupItem(
                            text = "快捷命令 (/)",
                            icon = commandIcon,
                            onClick = {
                                showPopup = false
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTriggerCommand()
                            },
                        )
                    }
                }
            }
        }
    }

    GlassDialog(
        show = showPathDialog,
        backdrop = currentGlassOverlayBackdrop() ?: glassBackdrop,
        title = stringResource(R.string.ui_input_file_path_36d474),
        summary = stringResource(R.string.ui_supports_files_and_folders_under_internal_storage_or_520786),
        onDismissRequest = { showPathDialog = false },
    ) {
        Column {
            GlassTextField(
                state = pathInputState,
                lineLimits = TextFieldLineLimits.SingleLine,
                label = stringResource(R.string.ui_absolute_path_9ac6fc),
                useLabelAsPlaceholder = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            MiuixDialogActions(
                confirmText = stringResource(R.string.attachment_add),
                confirmEnabled = pathInputState.text.toString().trim().startsWith('/'),
                onCancel = { showPathDialog = false },
                onConfirm = {
                    val path = pathInputState.text.toString().trim()
                    showPathDialog = false
                    onAttachFilePath(path)
                },
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }

    if (showPhotoPickerFallbackDialog) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop() ?: glassBackdrop,
            title = stringResource(R.string.photo_picker_fallback_title),
            summary = stringResource(R.string.photo_picker_fallback_summary),
            onDismissRequest = { showPhotoPickerFallbackDialog = false },
        ) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.photo_picker_fallback_action),
                onCancel = { showPhotoPickerFallbackDialog = false },
                onConfirm = {
                    showPhotoPickerFallbackDialog = false
                    runCatching { documentImagePicker.launch(arrayOf("image/*")) }
                },
            )
        }
    }
}

@Composable
internal fun PendingFileReferenceStrip(
    references: List<PendingFileReferenceUi>,
    onRemoveReference: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // LazyRow：自带 fling 与像素级跟手，是 Compose 里最顺手的横向列表实现。
    // 之前「拖不动」的原因不在 LazyRow 本身，而是它被塞在 AnimatedVisibility(expandVertically) 里，
    // 现在由调用方直接按条件渲染（见 AgentChatInputBar），这里保持纯列表。
    val listState = rememberLazyListState()
    var previousCount by remember { mutableIntStateOf(references.size) }
    LaunchedEffect(references.size) {
        if (references.size > previousCount && references.isNotEmpty() && !listState.isScrollInProgress) {
            // 瞬时定位，不要 animateScrollToItem：动画会和用户上手拖动抢滚动位置
            listState.scrollToItem(references.lastIndex)
        }
        previousCount = references.size
    }
    LazyRow(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            // 按住这排胶囊就先占住横向手势，翻页侧（PointerEventPass.Initial 里 consume）
            // 每帧检查这个 lock 就会退出，不会和列表滚动抢。
            .blockHorizontalPageSwipe(LocalHorizontalScrollLock.current),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(
            items = references,
            key = { it.id },
        ) { pending ->
            PendingFileReferenceChip(
                pending = pending,
                onRemoveReference = onRemoveReference,
            )
        }
    }
}

/** 单颗待发送文件胶囊：外观与其余附件胶囊一致。 */
@Composable
private fun PendingFileReferenceChip(
    pending: PendingFileReferenceUi,
    onRemoveReference: (String) -> Unit,
) {
    val reference = pending.reference
    Row(
        modifier = Modifier
            .attachmentItemEntrance()
            .height(42.dp)
            .widthIn(max = 250.dp)
            .squircleSurface(
                // 主题里的 surfaceContainer 带透明度，垫在消息流上方会透出背后的正文，
                // 看着就是「文件看不清」。这里把它合成到不透明的 surface 上，色相不变、只是不再透明。
                color = MiuixTheme.colorScheme.surfaceContainer.compositeOver(
                    MiuixTheme.colorScheme.surface,
                ),
                cornerRadius = 12.dp,
            )
            .squircleBorder(
                width = 0.5.dp,
                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.5f),
                cornerRadius = 12.dp,
            )
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = if (reference.kind == AgentFileReferenceKind.Directory) {
                rememberSymbolVector(MiuixIcons.Symbol.Folder)
            } else {
                rememberSymbolVector(MiuixIcons.Symbol.File)
            },
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MiuixTheme.colorScheme.primary,
        )
        Text(
            text = reference.displayName +
                if (reference.kind == AgentFileReferenceKind.Directory) "/" else "",
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 170.dp),
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable { onRemoveReference(pending.id) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close),
                contentDescription = stringResource(R.string.ui_remove_file_reference_04bbfc),
                modifier = Modifier.size(15.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        }
    }
}

/**
 * 附件胶囊与缩略图的入场动效：在 graphicsLayer 阶段驱动缩放、纵向微移与透明度，避免引发组合期重组。
 */
internal fun Modifier.attachmentItemEntrance(): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = 420f,
            ),
        )
    }
    graphicsLayer {
        val p = progress.value
        alpha = p
        val scale = 0.9f + 0.1f * p
        scaleX = scale
        scaleY = scale
        translationY = (1f - p) * 6.dp.toPx()
    }
}

/**
 * 已发送文件附件与图片附件保持同一排布语言：独立于文字气泡上方右对齐，
 * 避免在宽文字气泡左上角形成卡片套娃与大片留白。
 * fork 保留自有定制：目录用紧凑胶囊、文件用完整 FileCard（类型徽章 + 预览 / 打开 / 保存）。
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun SentFileReferenceFlow(
    references: List<AgentFileReference>,
    assistantOverlay: Boolean = false,
    overlaySurfaceColor: Color = MiuixTheme.colorScheme.surfaceContainer,
    highlightBorder: Boolean = false,
    highlightColor: Color = MiuixTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    val cornerRadius = if (assistantOverlay) 10.dp else 14.dp
    val surfaceColor = if (assistantOverlay) {
        overlaySurfaceColor
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    val textColor = if (assistantOverlay) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.onSurfaceContainer
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        references.forEach { reference ->
            if (reference.kind == AgentFileReferenceKind.Directory) {
                // 目录没有可预览内容，保持原来的紧凑胶囊
                Row(
                    modifier = Modifier
                        .height(if (assistantOverlay) 34.dp else 38.dp)
                        .widthIn(max = if (assistantOverlay) 248.dp else 280.dp)
                        .squircleSurface(
                            color = surfaceColor,
                            cornerRadius = cornerRadius,
                        )
                        .then(
                            if (highlightBorder) {
                                Modifier.squircleBorder(
                                    width = 1.dp,
                                    color = highlightColor,
                                    cornerRadius = cornerRadius,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.Folder),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = MiuixTheme.colorScheme.primary,
                    )
                    Text(
                        text = reference.displayName + "/",
                        style = MiuixTheme.textStyles.body2,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                // 文件升级为完整卡片：类型徽章 + 预览 / 打开 / 保存
                val source = remember(reference.absolutePath, reference.displayName) {
                    FileAttachmentSource(
                        label = reference.displayName,
                        mime = guessMime(reference.displayName),
                        byteCount = runCatching { File(reference.absolutePath).length() }.getOrNull(),
                        absolutePath = reference.absolutePath,
                    )
                }
                Box(
                    modifier = Modifier.then(
                        if (highlightBorder) {
                            Modifier.border(
                                width = 1.dp,
                                color = highlightColor,
                                shape = RoundedCornerShape(cornerRadius),
                            )
                        } else {
                            Modifier
                        },
                    ),
                ) {
                    FileCard(source = source)
                }
            }
        }
    }
}

internal class InputPopupPositionProvider(
    private val inputContainerTopPx: Int,
    private val windowHorizontalInsetPx: Int? = null,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowBounds: IntRect,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
        popupMargin: IntRect,
        alignment: PopupPositionProvider.Align,
    ): IntOffset {
        val alignToEnd = when (alignment) {
            PopupPositionProvider.Align.End,
            PopupPositionProvider.Align.TopEnd,
            PopupPositionProvider.Align.BottomEnd,
            -> true

            else -> false
        }
        val physicalEnd = if (layoutDirection == LayoutDirection.Ltr) alignToEnd else !alignToEnd
        val requestedX = when {
            windowHorizontalInsetPx != null && physicalEnd ->
                windowBounds.right - popupContentSize.width - popupMargin.right - windowHorizontalInsetPx

            windowHorizontalInsetPx != null ->
                windowBounds.left + popupMargin.left + windowHorizontalInsetPx

            physicalEnd -> anchorBounds.right - popupContentSize.width - popupMargin.right
            else -> anchorBounds.left + popupMargin.left
        }
        val maxX = (windowBounds.right - popupContentSize.width - popupMargin.right)
            .coerceAtLeast(windowBounds.left)
        val requestedY = inputContainerTopPx - popupContentSize.height - popupMargin.bottom
        val maxY = windowBounds.bottom - popupContentSize.height - popupMargin.bottom
        val minY = (windowBounds.top + popupMargin.top).coerceAtMost(maxY)
        return IntOffset(
            x = requestedX.coerceIn(windowBounds.left, maxX),
            y = requestedY.coerceIn(minY, maxY),
        )
    }

    override fun getMargins(): PaddingValues = PaddingValues(vertical = ChatInputPopupMargin)
}
