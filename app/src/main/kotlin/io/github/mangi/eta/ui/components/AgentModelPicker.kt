package io.github.mangi.eta.ui.components

import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.ui.model.formatModelUpstreamName
import io.github.mangi.eta.ui.model.modelUpstreamKey
import io.github.mangi.eta.ui.model.AgentModelProviderGroupUi
import io.github.mangi.eta.ui.model.ModelPickerGroupPrefs
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalGlassPageBackdrop
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.coui.CouiBottomSheet
import io.github.mangi.eta.ui.components.coui.CouiChipTabs
import io.github.mangi.eta.ui.components.coui.CouiMenu
import io.github.mangi.eta.ui.components.coui.CouiMenuItem
import io.github.mangi.eta.ui.components.coui.CouiSearchBarBox
import io.github.mangi.eta.ui.components.coui.couiButtonFeedback
import io.github.mangi.eta.ui.components.coui.couiMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberCouiMenuAnchor
import io.github.mangi.eta.ui.model.AgentModelOptionUi
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.filterGroups
import io.github.mangi.eta.ui.model.modelCount
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.symbol.Ok
import io.github.mangi.eta.ui.components.rememberSymbolVector

/**
 * 聊天首页顶栏的复合标题与模型切换入口：
 * - 新对话：居中呈现轻盈的模型胶囊 `[ ✦ 模型名 ▾ ]`
 * - 对话进行中：上行会话标题，下行紧凑模型副标题，整块可点切换模型
 * - 角色对话：左侧头像直达角色详情，右侧双行展示角色名与当前模型
 */
@Composable
internal fun AgentTopBarChatHeader(
    conversationTitle: String?,
    character: RoleplayChatUi?,
    state: AgentModelPickerUiState,
    isStreaming: Boolean,
    onModelSelected: (String) -> Unit,
    onOpenCharacter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPopup by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    var sheetSession by remember { mutableIntStateOf(0) }
    var headerAnchorBounds by remember { mutableStateOf(Rect.Zero) }
    val selected = state.selectedModel
    val enabled = !isStreaming && state.providerGroups.isNotEmpty()
    val canTriggerPicker = enabled && !state.isChanging
    LaunchedEffect(enabled) {
        if (!enabled) {
            showPopup = false
            showSheet = false
        }
    }

    val currentModel = selected?.displayName ?: stringResource(R.string.model_not_selected)
    val switchModelDescription = stringResource(R.string.model_switch_current, currentModel)
    val anchor = rememberCouiMenuAnchor()
    val uiStyle = LocalUiStyle.current
    val isCoui = uiStyle == AppearanceUiStyle.COUI
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val ink = MiuixTheme.colorScheme.onSurface.copy(alpha = 1f)
    val subtitleColor = ink.copy(alpha = if (isDark) 0.56f else 0.52f)
    val chevronColor = ink.copy(alpha = if (isDark) 0.46f else 0.42f)
    val interactionSource = remember { MutableInteractionSource() }
    val pageBackdrop = LocalGlassPageBackdrop.current

    val triggerModelPicker: () -> Unit = {
        if (canTriggerPicker) {
            if (state.modelCount <= ModelPopupLimit) {
                anchor.open { showPopup = true }
            } else {
                sheetSession += 1
                showSheet = true
            }
        }
    }

    Box(modifier = modifier) {
        when {
            character != null -> {
                val avatarInteractionSource = remember { MutableInteractionSource() }
                val avatarBorderColor = if (isDark) {
                    Color.White.copy(alpha = 0.14f)
                } else {
                    Color.Black.copy(alpha = 0.08f)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .then(
                                if (isCoui) {
                                    Modifier.couiButtonFeedback(isDark, avatarInteractionSource, enabled = true)
                                } else {
                                    Modifier.glassPress(avatarInteractionSource, enabled = true)
                                },
                            )
                            .clickable(
                                interactionSource = avatarInteractionSource,
                                indication = null,
                                role = Role.Button,
                                onClick = onOpenCharacter,
                            )
                            .semantics { contentDescription = character.characterName }
                            .padding(2.dp),
                    ) {
                        CharacterAvatar(
                            name = character.characterName,
                            avatarPath = character.avatarPath,
                            size = 28.dp,
                            shape = CircleShape,
                            borderWidth = 0.5.dp,
                            borderColor = avatarBorderColor,
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .onGloballyPositioned { headerAnchorBounds = it.boundsInWindow() }
                            .couiMenuAnchor(anchor)
                            .clip(RoundedCornerShape(10.dp))
                            .then(
                                if (isCoui) {
                                    Modifier.couiButtonFeedback(isDark, interactionSource, enabled = enabled)
                                } else {
                                    Modifier.glassPress(interactionSource, enabled = enabled)
                                },
                            )
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                enabled = enabled,
                                role = Role.Button,
                                onClick = triggerModelPicker,
                            )
                            .semantics { contentDescription = switchModelDescription }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    ) {
                        val headerTitle = conversationTitle?.takeIf(String::isNotBlank) ?: character.characterName
                        Text(
                            text = headerTitle,
                            style = MiuixTheme.textStyles.body1.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                // 粗体的字形墨水容易超出自然行高，打开字体内边距多留上下保护带
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ModelSubtitleRow(
                            selected = selected,
                            modelName = currentModel,
                            textColor = subtitleColor,
                            chevronColor = chevronColor,
                            showChevron = enabled,
                        )
                    }
                }
            }

            !conversationTitle.isNullOrBlank() -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .onGloballyPositioned { headerAnchorBounds = it.boundsInWindow() }
                        .couiMenuAnchor(anchor)
                        .clip(RoundedCornerShape(12.dp))
                        .then(
                            if (isCoui) {
                                Modifier.couiButtonFeedback(isDark, interactionSource, enabled = enabled)
                            } else {
                                Modifier.glassPress(interactionSource, enabled = enabled)
                            },
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            enabled = enabled,
                            role = Role.Button,
                            onClick = triggerModelPicker,
                        )
                        .semantics { contentDescription = switchModelDescription }
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = conversationTitle,
                        style = MiuixTheme.textStyles.body1.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ModelSubtitleRow(
                        selected = selected,
                        modelName = currentModel,
                        textColor = subtitleColor,
                        chevronColor = chevronColor,
                        showChevron = enabled,
                    )
                }
            }

            else -> {
                // 外层顶栏胶囊已经提供了材质（Miuix 是 glassSurface 玻璃、COUI 是卡片底），
                // 这里绝不能再铺第二层底：之前内层还画了一层 20dp 圆角的玻璃/半透明胶囊，
                // 与外层尺寸不一致，两个主题下都会看到「大圆角套小圆角」的背景重叠。
                val miuixCapsuleModifier = if (isCoui) {
                    Modifier
                        .heightIn(min = 34.dp)
                        .couiButtonFeedback(isDark, interactionSource, enabled = enabled)
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                } else {
                    Modifier
                        .heightIn(min = 40.dp)
                        .glassPress(interactionSource, enabled = enabled)
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .onGloballyPositioned { headerAnchorBounds = it.boundsInWindow() }
                        .couiMenuAnchor(anchor)
                        .then(
                            if (isCoui) {
                                miuixCapsuleModifier
                            } else {
                                Modifier
                            },
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            enabled = enabled,
                            role = Role.Button,
                            onClick = triggerModelPicker,
                        )
                        .semantics { contentDescription = switchModelDescription }
                        .then(if (isCoui) Modifier else miuixCapsuleModifier),
                ) {
                    ModelBrandMark(
                        modelId = selected?.modelId,
                        sourceType = selected?.providerSourceType,
                        size = 15.dp,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = currentModel,
                        style = MiuixTheme.textStyles.body2.copy(
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 180.dp),
                    )
                    if (enabled) {
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = chevronColor,
                        )
                    }
                }
            }
        }

        when (uiStyle) {
            AppearanceUiStyle.COUI -> {
                val menuItems = remember(state.providerGroups, state.selectedModel?.id) {
                    val multipleGroups = state.providerGroups.size > 1
                    state.providerGroups.flatMapIndexed { groupIndex, group ->
                        group.models.mapIndexed { modelIndex, model ->
                            CouiMenuItem(
                                value = model.id,
                                text = if (multipleGroups) "${group.providerName} · ${model.displayName}" else model.displayName,
                                selected = model.id == state.selectedModel?.id,
                                dividerBefore = multipleGroups && groupIndex > 0 && modelIndex == 0,
                            )
                        }
                    }
                }
                CouiMenu(
                    expanded = showPopup,
                    onDismissRequest = { showPopup = false },
                    items = menuItems,
                    onItemClick = { item ->
                        showPopup = false
                        onModelSelected(item.value)
                    },
                    anchor = anchor,
                )

                CouiBottomSheet(
                    show = showSheet,
                    onDismissRequest = { showSheet = false },
                    title = stringResource(R.string.model_picker_title),
                ) {
                    key(sheetSession) {
                        ModelSheetContent(
                            state = state,
                            onModelSelected = { modelId ->
                                showSheet = false
                                onModelSelected(modelId)
                            },
                        )
                    }
                }
            }

            AppearanceUiStyle.MIUIX -> {
                val overlayBackdrop = currentGlassOverlayBackdrop() ?: pageBackdrop
                val select = rememberConfirmedSelection { modelId ->
                    showPopup = false
                    if (modelId != null) onModelSelected(modelId)
                }
                val selectedId = select.pending?.let { it.modelId } ?: state.selectedModel?.id
                val showGroupLabels = state.providerGroups.size > 1

                EtaTopLayer {
                    GlassPopup(
                        show = showPopup,
                        onDismissRequest = { showPopup = false },
                        anchorBounds = headerAnchorBounds,
                        backdrop = overlayBackdrop,
                        sizing = GlassPopupSizing(
                            minWidth = ModelPopupWidth,
                            maxWidth = 300.dp,
                            maxHeight = 380.dp,
                        ),
                    ) {
                        state.providerGroups.forEachIndexed { groupIndex, group ->
                            if (showGroupLabels && groupIndex > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(
                                        horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
                                        vertical = GlassPopupDefaults.DividerPaddingVertical,
                                    ),
                                    thickness = GlassPopupDefaults.DividerThickness,
                                )
                            }
                            group.models.forEach { model ->
                                GlassModelPopupItem(
                                    model = model,
                                    summary = if (showGroupLabels) group.providerName else null,
                                    selected = model.id == selectedId,
                                    onClick = { select(model.id) },
                                )
                            }
                        }
                    }
                }

                GlassBottomSheet(
                    show = showSheet,
                    backdrop = overlayBackdrop,
                    progressiveBlur = false,
                    title = stringResource(R.string.model_picker_title),
                    onDismissRequest = { showSheet = false },
                    insideMargin = DpSize(0.dp, 0.dp),
                ) { _ ->
                    key(sheetSession) {
                        ModelSheetContent(
                            state = state,
                            onModelSelected = { modelId ->
                                showSheet = false
                                onModelSelected(modelId)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassModelPopupItem(
    model: AgentModelOptionUi,
    summary: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedColor = GlassPopupDefaults.itemPressedColor()
    val pressFill by animateColorAsState(
        targetValue = if (pressed) pressedColor else Color.Transparent,
        animationSpec = if (pressed) snap() else tween(durationMillis = 150),
        label = "glassModelPopupItemPress",
    )
    val selectedColor = MiuixTheme.colorScheme.primary
    val textColor = if (selected) selectedColor else MiuixTheme.colorScheme.onSurfaceContainer
    val summaryColor = MiuixTheme.colorScheme.onSurfaceContainerVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = GlassPopupDefaults.ItemMinHeight)
            .padding(horizontal = GlassPopupDefaults.ItemPressInset)
            .drawBehind {
                drawRoundRect(
                    color = pressFill,
                    cornerRadius = CornerRadius(GlassPopupDefaults.ItemPressRadius.toPx()),
                )
            }
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(
                horizontal = GlassPopupDefaults.ItemPaddingHorizontal - GlassPopupDefaults.ItemPressInset,
                vertical = GlassPopupDefaults.ItemPaddingVertical,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelBrandMark(
            modelId = model.modelId,
            sourceType = model.providerSourceType,
            size = 20.dp,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = model.displayName,
                fontSize = MiuixTheme.textStyles.body1.fontSize,
                fontWeight = FontWeight.Medium,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary != null) {
                Text(
                    text = summary,
                    style = MiuixTheme.textStyles.body2,
                    color = summaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = rememberSymbolVector(MiuixIcons.Symbol.Ok),
            contentDescription = null,
            modifier = Modifier
                .padding(start = GlassPopupDefaults.ItemIconGap)
                .size(GlassPopupDefaults.ItemTickSize),
            tint = if (selected) selectedColor else Color.Transparent,
        )
    }
}

@Composable
private fun ModelSubtitleRow(
    selected: AgentModelOptionUi?,
    modelName: String,
    textColor: Color,
    chevronColor: Color,
    showChevron: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 1.dp),
    ) {
        ModelBrandMark(
            modelId = selected?.modelId,
            sourceType = selected?.providerSourceType,
            size = 11.dp,
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = modelName,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 11.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 190.dp),
        )
        if (showChevron) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = chevronColor,
            )
        }
    }
}

internal data class ModelPickerFollowOption(
    val title: String,
    val subtitle: String?,
    val modelId: String?,
    val sourceType: String?,
)

private sealed interface ModelSheetEntry {
    val key: String

    data class Follow(val option: ModelPickerFollowOption) : ModelSheetEntry {
        override val key: String get() = "follow_primary"
    }

    data class Header(val providerId: String, val name: String) : ModelSheetEntry {
        override val key: String get() = "header:$providerId"
    }

    data class OperatorHeader(
        val providerId: String,
        val operator: String?,
        val count: Int,
        val operatorKey: String = operator ?: "__other__",
        val previousOperatorKey: String? = null,
        val nextOperatorKey: String? = null,
    ) : ModelSheetEntry {
        override val key: String get() = "operator:$providerId:$operatorKey"
    }

    data class Option(val model: AgentModelOptionUi) : ModelSheetEntry {
        override val key: String get() = "model:${model.providerId}:${model.id}"
    }
}

private data class ModelOperatorGroup(
    val operator: String?,
    val models: List<AgentModelOptionUi>,
)

private fun groupModelOptionsByOperator(models: List<AgentModelOptionUi>): List<ModelOperatorGroup> {
    if (models.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String?, MutableList<AgentModelOptionUi>>()
    models.forEach { model ->
        val operator = modelUpstreamKey(model.modelId)
        grouped.getOrPut(operator) { mutableListOf() }.add(model)
    }
    return grouped.entries
        .sortedWith(
            compareBy<Map.Entry<String?, MutableList<AgentModelOptionUi>>> { it.key == null }
                .thenBy { it.key?.lowercase().orEmpty() },
        )
        .map { ModelOperatorGroup(operator = it.key, models = it.value) }
}

private fun orderedOperatorGroups(
    groups: List<ModelOperatorGroup>,
    customOrder: List<String>,
): List<ModelOperatorGroup> {
    if (customOrder.isEmpty()) return groups
    val orderMap = customOrder.withIndex().associate { it.value to it.index }
    return groups.withIndex()
        .sortedWith(compareBy { (index, group) ->
            orderMap[group.operator ?: "__other__"] ?: (orderMap.size + index)
        })
        .map { it.value }
}

private fun effectiveOperatorOrder(
    providerGroups: List<AgentModelProviderGroupUi>,
    customOrder: List<String>,
): List<String> {
    val defaults = providerGroups
        .flatMap { group -> groupModelOptionsByOperator(group.models).map { it.operator ?: "__other__" } }
        .distinct()
        .sortedWith(compareBy({ it == "__other__" }, { it.lowercase() }))
    if (customOrder.isEmpty()) return defaults
    val listed = customOrder.filter { it in defaults }
    return listed + defaults.filterNot { it in listed }
}

@Composable
private fun ModelSheetContent(
    state: AgentModelPickerUiState,
    onModelSelected: (String) -> Unit,
) {
    ModelPickerSheetContent(
        pickerState = state,
        selectedModelId = state.selectedModel?.id,
        followOption = null,
        onSelectModel = { modelId ->
            if (modelId != null) onModelSelected(modelId)
        },
    )
}

@Composable
internal fun ModelPickerSheetContent(
    pickerState: AgentModelPickerUiState,
    selectedModelId: String?,
    followOption: ModelPickerFollowOption?,
    onSelectModel: (String?) -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var providerFilter by remember { mutableStateOf<String?>(null) }
    var operatorFilter by remember(providerFilter) { mutableStateOf<String?>(null) }
    var collapsedKeys by remember {
        mutableStateOf(ModelPickerGroupPrefs.collapsedKeys(context))
    }
    var operatorNames by remember {
        mutableStateOf(ModelPickerGroupPrefs.operatorNames(context))
    }
    var operatorOrder by remember {
        mutableStateOf(ModelPickerGroupPrefs.operatorOrder(context))
    }
    var renameTarget by remember { mutableStateOf<ModelSheetEntry.OperatorHeader?>(null) }
    val toggleGroup: (String) -> Unit = { key ->
        val next = if (key in collapsedKeys) collapsedKeys - key else collapsedKeys + key
        collapsedKeys = next
        ModelPickerGroupPrefs.saveCollapsedKeys(context, next)
    }
    val effectiveOperatorKeys = remember(pickerState.providerGroups, operatorOrder) {
        effectiveOperatorOrder(pickerState.providerGroups, operatorOrder)
    }
    val swapOperatorGroups: (String, String) -> Unit = { currentKey, targetKey ->
        val mutable = effectiveOperatorKeys.toMutableList()
        val currentIndex = mutable.indexOf(currentKey)
        val targetIndex = mutable.indexOf(targetKey)
        if (currentIndex >= 0 && targetIndex >= 0) {
            val tmp = mutable[currentIndex]
            mutable[currentIndex] = mutable[targetIndex]
            mutable[targetIndex] = tmp
            operatorOrder = mutable
            ModelPickerGroupPrefs.saveOperatorOrder(context, mutable)
        }
    }
    val filteredProviderGroups = remember(pickerState.providerGroups, query, providerFilter) {
        pickerState.filterGroups(query).filter { providerFilter == null || it.providerId == providerFilter }
    }
    val singleProviderOperators = remember(filteredProviderGroups, operatorOrder) {
        filteredProviderGroups.singleOrNull()?.let { group ->
            orderedOperatorGroups(groupModelOptionsByOperator(group.models), operatorOrder)
        }.orEmpty()
    }
    val showOperatorFilter = singleProviderOperators.size >= 2
    val activeOperatorFilter = operatorFilter?.takeIf { value ->
        singleProviderOperators.any { (it.operator ?: "__other__") == value }
    }
    val entries = remember(pickerState.providerGroups, query, providerFilter, followOption, collapsedKeys, operatorOrder, activeOperatorFilter) {
        val followEntries = if (followOption != null && query.isBlank() && providerFilter == null) {
            listOf(ModelSheetEntry.Follow(followOption))
        } else {
            emptyList()
        }
        val groupEntries = filteredProviderGroups
            .flatMap { group ->
                // 只看一个服务商时，筛选标签已经说明了归属，服务商标题只会重复。
                val providerKey = "header:${group.providerId}"
                val header = if (providerFilter == null) {
                    listOf(ModelSheetEntry.Header(group.providerId, group.providerName))
                } else {
                    emptyList()
                }
                if (providerKey in collapsedKeys) {
                    header
                } else {
                    val allOperatorGroups = orderedOperatorGroups(
                        groupModelOptionsByOperator(group.models),
                        operatorOrder,
                    )
                    val operatorGroups = if (activeOperatorFilter != null) {
                        allOperatorGroups.filter { (it.operator ?: "__other__") == activeOperatorFilter }
                    } else {
                        allOperatorGroups
                    }
                    val showOperatorHeaders = allOperatorGroups.size > 1 || allOperatorGroups.any { it.operator != null }
                    val operatorEntries = operatorGroups.mapIndexed { opIndex, operatorGroup ->
                        opIndex to operatorGroup
                    }.flatMap { (opIndex, operatorGroup) ->
                        val operatorKey = operatorGroup.operator ?: "__other__"
                        val collapseKey = "operator:${group.providerId}:$operatorKey"
                        val previousKey = operatorGroups.getOrNull(opIndex - 1)?.let { it.operator ?: "__other__" }
                        val nextKey = operatorGroups.getOrNull(opIndex + 1)?.let { it.operator ?: "__other__" }
                        val operatorHeader = if (showOperatorHeaders) {
                            listOf(
                                ModelSheetEntry.OperatorHeader(
                                    providerId = group.providerId,
                                    operator = operatorGroup.operator,
                                    count = operatorGroup.models.size,
                                    operatorKey = operatorKey,
                                    previousOperatorKey = previousKey,
                                    nextOperatorKey = nextKey,
                                ),
                            )
                        } else {
                            emptyList()
                        }
                        val operatorModels = if (collapseKey in collapsedKeys) {
                            emptyList()
                        } else {
                            operatorGroup.models.map(ModelSheetEntry::Option)
                        }
                        operatorHeader + operatorModels
                    }
                    header + operatorEntries
                }
            }
        followEntries + groupEntries
    }
    val selectedIndex = entries.indexOfFirst { entry ->
        when (entry) {
            is ModelSheetEntry.Follow -> selectedModelId == null
            is ModelSheetEntry.Option -> entry.model.id == selectedModelId
            is ModelSheetEntry.Header -> false
            is ModelSheetEntry.OperatorHeader -> false
        }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 2).coerceAtLeast(0))
    LaunchedEffect(listState) {
        snapshotFlow { query to providerFilter }.drop(1).collect { listState.scrollToItem(0) }
    }
    val select = rememberConfirmedSelection(onSelectModel)
    val effectiveSelectedId = select.pending?.let { it.modelId } ?: selectedModelId
    val isFollowSelected = if (select.pending != null) {
        select.pending?.modelId == null
    } else {
        selectedModelId == null
    }
    val density = LocalDensity.current
    val sheetHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.68f
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(sheetHeight)
            .then(if (isCoui) Modifier else Modifier.navigationBarsPadding()),
    ) {
        when (LocalUiStyle.current) {
            AppearanceUiStyle.COUI -> {
                CouiSearchBarBox(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = stringResource(R.string.ui_search_model_df5586),
                )
                if (pickerState.providerGroups.size > 1) {
                    val allLabel = stringResource(R.string.model_picker_filter_all)
                    val tabItems = remember(pickerState.providerGroups, allLabel) {
                        listOf("" to allLabel) + pickerState.providerGroups.map { it.providerId to it.providerName }
                    }
                    CouiChipTabs(
                        items = tabItems,
                        selectedKey = providerFilter.orEmpty(),
                        onSelectedKeyChange = { key -> providerFilter = key.takeIf { it.isNotEmpty() } },
                    )
                }
            }
            AppearanceUiStyle.MIUIX -> {
                InputField(
                    query = query,
                    onQueryChange = { query = it },
                    onSearch = {},
                    expanded = false,
                    onExpandedChange = {},
                    label = stringResource(R.string.ui_search_model_df5586),
                    color = glassOverlayFieldBackgroundColor(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 4.dp, bottom = 8.dp),
                )
                if (pickerState.providerGroups.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        item(key = "all") {
                            EtaChoiceChip(
                                text = stringResource(R.string.model_picker_filter_all),
                                selected = providerFilter == null,
                                onClick = { providerFilter = null },
                            )
                        }
                        items(pickerState.providerGroups, key = { it.providerId }) { group ->
                            EtaChoiceChip(
                                text = group.providerName,
                                selected = providerFilter == group.providerId,
                                onClick = {
                                    providerFilter = if (providerFilter == group.providerId) null else group.providerId
                                },
                            )
                        }
                    }
                }
            }
        }
        if (showOperatorFilter) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                item(key = "operator_all") {
                    EtaChoiceChip(
                        text = stringResource(R.string.model_picker_filter_all),
                        selected = activeOperatorFilter == null,
                        onClick = { operatorFilter = null },
                    )
                }
                items(singleProviderOperators, key = { it.operator ?: "__other__" }) { group ->
                    val key = group.operator ?: "__other__"
                    val label = operatorNames[key]
                        ?: formatModelUpstreamName(group.operator)
                        ?: group.operator
                        ?: stringResource(R.string.provider_model_group_other)
                    EtaChoiceChip(
                        text = label,
                        selected = activeOperatorFilter == key,
                        onClick = {
                            operatorFilter = if (activeOperatorFilter == key) null else key
                        },
                    )
                }
            }
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 2.dp, bottom = 16.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (entries.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.page_no_matching_model_found_ae7e96),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 48.dp),
                    )
                }
            }
            items(entries, key = ModelSheetEntry::key, contentType = { it::class }) { entry ->
                when (entry) {
                    is ModelSheetEntry.Follow -> ModelPickerOptionRow(
                        title = entry.option.title,
                        subtitle = entry.option.subtitle,
                        modelId = entry.option.modelId,
                        sourceType = entry.option.sourceType,
                        selected = isFollowSelected,
                        onClick = { select(null) },
                    )
                    is ModelSheetEntry.Header -> ModelProviderLabel(
                        name = entry.name,
                        expanded = entry.key !in collapsedKeys,
                        onToggle = { toggleGroup(entry.key) },
                    )
                    is ModelSheetEntry.OperatorHeader -> {
                        val defaultName = formatModelUpstreamName(entry.operator)
                            ?: entry.operator
                            ?: stringResource(R.string.provider_model_group_other)
                        val displayName = operatorNames[entry.operator ?: "__other__"] ?: defaultName
                        ModelProviderLabel(
                            name = stringResource(
                                R.string.provider_model_group_count,
                                displayName,
                                entry.count,
                            ),
                            horizontalPadding = 28.dp,
                            expanded = entry.key !in collapsedKeys,
                            onToggle = { toggleGroup(entry.key) },
                            onRename = { renameTarget = entry },
                            onMoveUp = {
                                entry.previousOperatorKey?.let { previous ->
                                    swapOperatorGroups(entry.operatorKey, previous)
                                }
                            },
                            onMoveDown = {
                                entry.nextOperatorKey?.let { next ->
                                    swapOperatorGroups(entry.operatorKey, next)
                                }
                            },
                            canMoveUp = entry.previousOperatorKey != null,
                            canMoveDown = entry.nextOperatorKey != null,
                        )
                    }
                    is ModelSheetEntry.Option -> ModelPickerOptionRow(
                        title = entry.model.displayName,
                        subtitle = entry.model.modelId.takeIf {
                            !it.equals(entry.model.displayName, ignoreCase = true)
                        },
                        modelId = entry.model.modelId,
                        sourceType = entry.model.providerSourceType,
                        selected = entry.model.id == effectiveSelectedId,
                        onClick = { select(entry.model.id) },
                    )
                }
            }
        }
    }

    val activeRenameTarget = renameTarget
    if (activeRenameTarget != null) {
        val renameKey = activeRenameTarget.operator ?: "__other__"
        val renameState = remember(activeRenameTarget.key, operatorNames[renameKey]) {
            TextFieldState(operatorNames[renameKey] ?: activeRenameTarget.operator.orEmpty())
        }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.provider_model_group_rename),
            summary = stringResource(R.string.provider_model_group_rename_hint),
            onDismissRequest = { renameTarget = null },
        ) {
            Column {
                GlassTextField(
                    state = renameState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = stringResource(R.string.provider_model_group_rename),
                    modifier = Modifier.fillMaxWidth(),
                )
                MiuixDialogActions(
                    confirmText = stringResource(R.string.action_save),
                    onCancel = { renameTarget = null },
                    onConfirm = {
                        val newName = renameState.text.toString().trim().take(24)
                        val next = if (newName.isEmpty()) {
                            operatorNames - renameKey
                        } else {
                            operatorNames + (renameKey to newName)
                        }
                        operatorNames = next
                        ModelPickerGroupPrefs.saveOperatorNames(context, next)
                        renameTarget = null
                    },
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

private class PendingModelSelection(val modelId: String?)

/**
 * 点选后先把对勾移到新模型上，停留片刻再收起弹层，让人看清选中了谁。
 * 弹层收起会让作用域随组合一起离开，未完成的确认随之取消，不会回写已关闭的界面。
 */
private class ConfirmedSelection(
    private val onConfirm: (String?) -> Unit,
    private val launch: (suspend () -> Unit) -> Unit,
) {
    var pending by mutableStateOf<PendingModelSelection?>(null)
        private set

    operator fun invoke(modelId: String?) {
        if (pending != null) return
        pending = PendingModelSelection(modelId)
        launch {
            try {
                delay(SelectionConfirmMs)
                onConfirm(modelId)
                // 等待关闭动画完成后再清状态，避免淡出期间对勾回跳，也防止未销毁宿主再次打开时锁定点击。
                delay(400L)
            } finally {
                pending = null
            }
        }
    }
}

@Composable
private fun rememberConfirmedSelection(onConfirm: (String?) -> Unit): ConfirmedSelection {
    val scope = rememberCoroutineScope()
    val currentOnConfirm by rememberUpdatedState(onConfirm)
    return remember { ConfirmedSelection({ currentOnConfirm(it) }) { block -> scope.launch { block() } } }
}

@Composable
private fun ModelProviderLabel(
    name: String,
    horizontalPadding: Dp = 24.dp,
    expanded: Boolean? = null,
    onToggle: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    canMoveUp: Boolean = true,
    canMoveDown: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .then(if (onToggle != null) Modifier.clickable(onClick = onToggle) else Modifier)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = name,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onToggle != null && expanded != null) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.72f),
                )
            }
        }
        if (onMoveUp != null) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .then(if (canMoveUp) Modifier.clickable(onClick = onMoveUp) else Modifier)
                    .padding(horizontal = 5.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.provider_model_group_move_up),
                    style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = if (canMoveUp) 0.78f else 0.26f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (onMoveDown != null) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .then(if (canMoveDown) Modifier.clickable(onClick = onMoveDown) else Modifier)
                    .padding(horizontal = 5.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.provider_model_group_move_down),
                    style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = if (canMoveDown) 0.78f else 0.26f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (onRename != null) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRename),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.provider_model_group_rename),
                    modifier = Modifier.size(14.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.72f),
                )
            }
        }
    }
}

@Composable
private fun ModelPickerOptionRow(
    title: String,
    subtitle: String?,
    modelId: String?,
    sourceType: String?,
    selected: Boolean,
    onClick: () -> Unit,
    horizontalPadding: Dp = 12.dp,
) {
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val containerColor = when {
        !selected -> Color.Transparent
        isCoui -> MiuixTheme.colorScheme.tertiaryContainer
        else -> MiuixTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.08f)
    }
    val contentColor = when {
        !selected -> MiuixTheme.colorScheme.onSurface
        isCoui -> MiuixTheme.colorScheme.onTertiaryContainer
        else -> MiuixTheme.colorScheme.primary
    }
    val checkIcon = if (isCoui) Icons.Rounded.Check else rememberSymbolVector(MiuixIcons.Symbol.Ok)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 2.dp)
            .then(
                if (selected) {
                    Modifier.squircleSurface(color = containerColor, cornerRadius = 14.dp)
                } else {
                    Modifier.clip(RoundedCornerShape(14.dp))
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelBrandMark(
            modelId = modelId,
            sourceType = sourceType,
            size = 20.dp,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = checkIcon,
                contentDescription = stringResource(R.string.ui_current_model_a0af8f),
                modifier = Modifier.size(18.dp),
                tint = contentColor,
            )
        }
    }
}

@Composable
internal fun ModelBrandMark(
    modelId: String?,
    sourceType: String?,
    size: Dp,
) {
    val logo = modelOrProviderBrandLogoRes(modelId, sourceType)
    if (logo != null) {
        Image(
            painter = painterResource(logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size)
                .clip(CircleShape),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .background(MiuixTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Dns,
                contentDescription = null,
                modifier = Modifier.size(size * 0.56f),
                tint = MiuixTheme.colorScheme.primary,
            )
        }
    }
}

private val ModelPopupWidth = 248.dp

/** 不超过这个数量时弹窗一眼就能看完，不需要搜索。 */
private const val ModelPopupLimit = 8

private const val SelectionConfirmMs = 140L
