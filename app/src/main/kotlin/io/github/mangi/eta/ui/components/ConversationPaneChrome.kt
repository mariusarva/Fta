package io.github.mangi.eta.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.coui.CouiFixedTopBar
import io.github.mangi.eta.ui.components.coui.CouiIcon
import io.github.mangi.eta.ui.components.coui.CouiPageDefaults
import io.github.mangi.eta.ui.components.coui.CouiText
import io.github.mangi.eta.ui.components.coui.CouiTextKind
import io.github.mangi.eta.ui.components.coui.ProvideCouiMaterial
import io.github.mangi.eta.ui.layout.rememberFloatingBottomBarInsets
import io.github.suqi8.coui.kmp.anim.couiSpring
import io.github.suqi8.coui.kmp.basic.CancelButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.suqi8.coui.kmp.basic.IconButton as CouiIconButton
import io.github.suqi8.coui.kmp.basic.InputField as CouiInputField
import io.github.suqi8.coui.kmp.basic.SearchBar as CouiSearchBar
import io.github.suqi8.coui.kmp.blur.LayerBackdrop as CouiBackdrop
import io.github.suqi8.coui.kmp.theme.COUITheme as CouiTheme
import top.yukonga.miuix.kmp.basic.InputField as MiuixInputField
import top.yukonga.miuix.kmp.basic.SearchBar as MiuixSearchBar
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.SearchBoxClear
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.symbol.SecurityStatus
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.MultiSelect
import top.yukonga.miuix.kmp.icon.symbol.Profile

internal object ConversationPanelMetrics {
    val PaneHorizontalPadding = 16.dp
    val TopBarHeight = 56.dp
    val BottomDockHeight = 44.dp
    val BottomDockVerticalPadding = 10.dp
    val BottomDockGap = 8.dp
    val DockButtonSize = 44.dp
    val DockIconSize = 20.dp
    val BrandBadgeSize = 26.dp
    val BrandIconSize = 16.dp
    val NewChatIconSize = 19.dp

    val WorkbenchCornerRadius = 22.dp
    val WorkbenchRowMinHeight = 46.dp
    val WorkbenchIconSize = 19.dp
    val WorkbenchRowHorizontalPadding = 16.dp
    val WorkbenchIconGap = 12.dp

    /** 分组标题卡片圆角：与会话行选中框（[RowCornerRadius]）同值，视觉上同一套语言；
     *  卡片高约 36dp，14dp 约占 39%，既不接近胶囊也不显方。 */
    val GroupCardCornerRadius = 14.dp
    val GroupCardGap = 10.dp
    val GroupCardNestedIndent = 10.dp
    val GroupCardInnerTopPadding = 10.dp
    val GroupCardInnerBottomPadding = 8.dp
    /** 分组标题卡片与下方会话行之间的留白。 */
    val GroupCardToRowGap = 7.dp

    val FirstSectionTopPadding = 22.dp
    val SectionTopPadding = 20.dp
    val SectionBottomPadding = 6.dp
    val RowMinHeight = 38.dp
    val RowGap = 3.dp
    val RowCornerRadius = 14.dp
    val RowHorizontalPadding = 14.dp
    val RowVerticalPadding = 7.dp
    val CharacterAvatarSize = 24.dp
    val CharacterAvatarGap = 10.dp
    val ActiveDotSize = 6.dp
    val ActiveDotGap = 8.dp
    val ActionIconSize = 20.dp
    val EmptyVerticalPadding = 36.dp
}

/**
 * 侧栏与外层推移容器共用的背景色。
 *
 * 浅色下保持与各自系统设置页一致的温和浅底（COUI backgroundWithCard / Miuix surface），使卡片层次分明；
 * 深色下使用抬升表面色（COUI backgroundElevatedWithCard / Miuix surface-surfaceContainer 插值），
 * 确保侧栏与右侧聊天黑底之间边界清晰。
 */
@Composable
internal fun conversationPaneContainerColor(): Color {
    if (LocalUiStyle.current == AppearanceUiStyle.COUI) {
        val scheme = CouiTheme.colorScheme
        return if (scheme.isDark) scheme.backgroundElevatedWithCard else scheme.backgroundWithCard
    }
    val colors = MiuixTheme.colorScheme
    return if (colors.surface.luminance() > 0.5f) {
        colors.surface
    } else {
        // surfaceContainer 在深色下带 alpha，直接 lerp 会把 alpha 一起混进来，
        // 侧栏面板就会透出背后的对话内容。先合成成不透明再加权。
        lerp(colors.surface, opaqueThemedSurface(colors.surfaceContainer), 0.45f)
    }
}

@Composable
internal fun conversationPaneCardColor(): Color {
    if (LocalUiStyle.current == AppearanceUiStyle.COUI) {
        return CouiTheme.colorScheme.cardBackground
    }
    return MiuixTheme.colorScheme.surfaceContainer
}

@Composable
internal fun conversationPaneEdgeBorderColor(): Color {
    if (LocalUiStyle.current == AppearanceUiStyle.COUI) {
        return CouiTheme.colorScheme.divider
    }
    return MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.42f)
}

@Composable
internal fun ConversationPaneTopBar(
    containerColor: Color,
    couiBackdrop: CouiBackdrop?,
    miuixBackdrop: LayerBackdrop?,
    onNewConversation: () -> Unit,
    modifier: Modifier = Modifier,
    isSelecting: Boolean = false,
    onToggleSelecting: () -> Unit = {},
    onManageCategories: () -> Unit = {},
    onPickCharacterForNewConversation: (() -> Unit)? = null,
    /** 已选定的「新建会话」角色；非空时顶栏按钮显示其圆形头像。 */
    selectedCharacter: RoleplayChatUi? = null,
) {
    val barContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding)
                .height(ConversationPanelMetrics.TopBarHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PaneBrandHeader(modifier = Modifier.weight(1f))
            // 角色键在多选键左侧：角色是常用入口，多选是低频操作，靠右更顺手。
            // 三个按钮（角色 / 多选 / 新建）共用同一圆形容器，尺寸与材质完全一致；
            // COUI 下与底部设置键一样走 CouiIconButton 的材质体系（由顶栏 backdrop 提供）。
            val hasCouiMaterial = LocalUiStyle.current == AppearanceUiStyle.COUI && couiBackdrop != null
            if (onPickCharacterForNewConversation != null) {
                PaneSelectedCharacterButton(
                    character = selectedCharacter,
                    hasCouiMaterial = hasCouiMaterial,
                    onClick = onPickCharacterForNewConversation,
                )
                Spacer(Modifier.width(6.dp))
            }
            PaneSelectionButton(
                active = isSelecting,
                hasCouiMaterial = hasCouiMaterial,
                onClick = onToggleSelecting,
            )
            Spacer(Modifier.width(6.dp))
            PaneNewChatButton(hasCouiMaterial = hasCouiMaterial, onClick = onNewConversation)
        }
    }

    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> CouiFixedTopBar(couiBackdrop, containerColor, modifier, barContent)
        AppearanceUiStyle.MIUIX -> {
            val fallbackBandBrush = remember(containerColor) {
                Brush.verticalGradient(
                    0.0f to containerColor,
                    0.8f to containerColor.copy(alpha = 0.94f),
                    1.0f to Color.Transparent,
                )
            }
            MiuixTopBarBackdrop(
                progressiveBackdrop = miuixProgressiveTopBarBackdrop(miuixBackdrop),
                backgroundColor = containerColor,
                fallbackBrush = fallbackBandBrush,
                modifier = modifier.fillMaxWidth(),
                content = barContent,
            )
        }
    }
}

@Composable
private fun PaneBrandHeader(modifier: Modifier = Modifier) {
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val dark = if (isCoui) CouiTheme.isDark else MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val accent = if (isCoui) CouiTheme.colorScheme.primary else MiuixTheme.colorScheme.primary
    val badgeBrush = remember(accent, dark) {
        Brush.linearGradient(
            colors = listOf(
                accent,
                lerp(accent, if (dark) Color.White else Color.Black, 0.12f),
            ),
        )
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(ConversationPanelMetrics.BrandBadgeSize)
                .clip(CircleShape)
                .background(badgeBrush, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ConversationPaneIcons.BrandEta,
                contentDescription = null,
                modifier = Modifier.size(ConversationPanelMetrics.BrandIconSize),
                tint = Color.White,
            )
        }
        Spacer(Modifier.width(10.dp))
        if (isCoui) {
            CouiText(
                text = stringResource(R.string.app_name),
                kind = CouiTextKind.TopBar,
                color = CouiPageDefaults.themeColors().title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                text = stringResource(R.string.app_name),
                style = MiuixTheme.textStyles.title3,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 顶栏三个动作键（角色 / 多选 / 新建）共用的圆形实底容器：
 * 34dp 命中、圆形裁剪、同一不透明底色 —— 尺寸与材质严格一致。
 * content 由调用方放图标或头像，容器本身只负责外形与点击语义。
 */
@Composable
private fun PaneTopBarCircleButton(
    description: String,
    onClick: () -> Unit,
    hasCouiMaterial: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    if (isCoui) {
        // 与底部设置键同一套 COUI 材质：有 backdrop 时走 CouiIconButton 的材质体系，
        // 由顶栏 ProvideCouiMaterial 提供，视觉与下方按钮一致；无 backdrop 时退回不透明实色。
        CouiIconButton(
            onClick = onClick,
            modifier = modifier
                .size(34.dp)
                .semantics { contentDescription = description },
            enabled = true,
            material = hasCouiMaterial,
            backgroundColor = if (hasCouiMaterial) Color.Unspecified else CouiTheme.colorScheme.surface,
            minWidth = 34.dp,
            minHeight = 34.dp,
        ) {
            content()
        }
    } else {
        val background = opaqueThemedSurface(MiuixTheme.colorScheme.surfaceContainerHigh)
        Box(
            modifier = modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(background)
                .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/** 顶栏图标动作键：统一圆形 + 18dp 图标。 */
@Composable
private fun PaneTopBarActionButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    hasCouiMaterial: Boolean,
    active: Boolean = false,
) {
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val colors = CouiPageDefaults.themeColors()
    val tint = when {
        active && isCoui -> colors.accent
        active -> MiuixTheme.colorScheme.primary
        isCoui -> colors.title
        else -> MiuixTheme.colorScheme.onSurface
    }
    PaneTopBarCircleButton(
        description = description,
        onClick = onClick,
        hasCouiMaterial = hasCouiMaterial,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = tint,
        )
    }
}

/**
 * 已选角色按钮：只显示圆形头像，不显示名字与下拉箭头。
 * 与多选、新建共用同一个 34dp 圆形容器，三键尺寸与材质完全一致。
 */
@Composable
private fun PaneSelectedCharacterButton(
    character: RoleplayChatUi?,
    hasCouiMaterial: Boolean,
    onClick: () -> Unit,
) {
    val description = if (character != null) {
        "新建会话使用角色：" + character.characterName + "，点击更换"
    } else {
        "选择新建对话的角色"
    }
    PaneTopBarCircleButton(
        description = description,
        onClick = onClick,
        hasCouiMaterial = hasCouiMaterial,
    ) {
        if (character != null) {
            CharacterAvatar(
                name = character.characterName,
                avatarPath = character.avatarPath,
                size = 30.dp,
                shape = CircleShape,
            )
        } else {
            val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
            val colors = CouiPageDefaults.themeColors()
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.Profile),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = if (isCoui) colors.title else MiuixTheme.colorScheme.onSurface,
            )
        }
    }
}

/** 顶栏的分类管理入口：新建、改名、排序、删除都在那个对话框里。 */
@Composable
private fun PaneManageCategoriesButton(
    hasCouiMaterial: Boolean,
    onClick: () -> Unit,
) {
    PaneTopBarActionButton(
        icon = rememberSymbolVector(MiuixIcons.Symbol.Folder),
        description = "管理分类",
        onClick = onClick,
        hasCouiMaterial = hasCouiMaterial,
    )
}

/** 顶栏的多选入口：进入后可批量移动分类或删除会话。 */
@Composable
private fun PaneSelectionButton(
    active: Boolean,
    hasCouiMaterial: Boolean,
    onClick: () -> Unit,
) {
    PaneTopBarActionButton(
        icon = rememberSymbolVector(MiuixIcons.Symbol.MultiSelect),
        description = if (active) "退出多选" else "多选会话",
        onClick = onClick,
        hasCouiMaterial = hasCouiMaterial,
        active = active,
    )
}

/** 顶栏的新建会话入口：与角色、多选共用同一个圆形容器。 */
@Composable
private fun PaneNewChatButton(
    hasCouiMaterial: Boolean,
    onClick: () -> Unit,
) {
    val description = stringResource(R.string.action_new_conversation)
    PaneTopBarActionButton(
        icon = rememberSymbolVector(MiuixIcons.Symbol.Location),
        description = description,
        onClick = onClick,
        hasCouiMaterial = hasCouiMaterial,
    )
}

@Composable
internal fun ConversationPaneBottomDock(
    query: String,
    isRevealed: Boolean,
    hasPermissionAttention: Boolean,
    containerColor: Color,
    couiBackdrop: CouiBackdrop?,
    miuixBackdrop: LayerBackdrop?,
    onSearchChange: (String) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 仅在侧边栏实际展开且当前窗口持有焦点时避让 IME，防止弹窗或主聊天页键盘触发侧栏重排。
    val applyIme = isRevealed && LocalWindowInfo.current.isWindowFocused
    val safeDockInsets = rememberFloatingBottomBarInsets(
        baseInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
        fixedBottomPadding = ConversationPanelMetrics.BottomDockVerticalPadding,
    )
    val dockInsets = if (applyIme) safeDockInsets.union(WindowInsets.ime) else safeDockInsets

    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val progressiveBlurEnabled = LocalAppearanceSettings.current.progressiveBlurEnabled
    val activeMiuixBackdrop = if (!isCoui && isRuntimeShaderSupported()) {
        miuixBackdrop
    } else {
        null
    }
    val progressiveMiuixBackdrop = if (progressiveBlurEnabled) activeMiuixBackdrop else null
    val activeCouiBackdrop = if (isCoui) couiBackdrop else null

    val bottomScrimBrush = remember(containerColor) {
        Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.25f to containerColor.copy(alpha = 0.72f),
            0.55f to containerColor.copy(alpha = 0.94f),
            1.0f to containerColor,
        )
    }
    // DstIn alpha 掩膜：带子上缘（接会话列表那一侧）alpha 收到 0。
    // 上缘是 visible boundary，blendColors 常量 tint / scrim 残值 / 半径残值全在这个边界非零，
    // 掩膜把整层 alpha 归零后与未模糊内容无缝接上；下缘贴屏幕底边无需收。
    val edgeFadeBrush = remember {
        Brush.verticalGradient(
            0f to Color.Transparent,
            0.30f to Color.Black,
            1f to Color.Black,
        )
    }

    val backdropModifier = if (progressiveMiuixBackdrop != null) {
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
                backdrop = progressiveMiuixBackdrop,
                shape = RectangleShape,
                gradient = ProgressiveBlur.Bottom.copy(curve = 1.6f),
                blurRadius = 56f,
                colors = BlurColors(
                    blendColors = listOf(
                        BlendColorEntry(containerColor.copy(alpha = 0.36f)),
                    ),
                ),
            )
            .background(bottomScrimBrush)
    } else {
        Modifier.background(bottomScrimBrush)
    }

    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val setSearchExpanded: (Boolean) -> Unit = { expanded ->
        if (searchExpanded != expanded) {
            searchExpanded = expanded
            if (expanded) {
                keyboard?.show()
            } else {
                if (query.isNotEmpty()) onSearchChange("")
                focusManager.clearFocus()
                keyboard?.hide()
            }
        }
    }
    // 侧栏收起时同步退出搜索态，确保不会在后台残留焦点或抢占返回键。
    LaunchedEffect(isRevealed) {
        if (!isRevealed && searchExpanded) {
            searchExpanded = false
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    val permissionsDesc = if (hasPermissionAttention) {
        stringResource(R.string.conversation_permission_attention)
    } else {
        stringResource(R.string.route_permissions)
    }
    val settingsDesc = stringResource(R.string.route_settings)
    val cancelText = stringResource(R.string.action_cancel)
    val placeholder = stringResource(R.string.conversation_search_hint)
    val clearDescription = stringResource(R.string.page_clear_84fcd7)

    val buttonsProgress by animateFloatAsState(
        targetValue = if (searchExpanded) 0f else 1f,
        animationSpec = if (isCoui) {
            if (searchExpanded) {
                couiSpring(response = 0.35f, bounce = 0f)
            } else {
                couiSpring(response = 0.4f, bounce = 0.3f)
            }
        } else {
            spring(dampingRatio = 0.88f, stiffness = 360f)
        },
        label = "PaneDockButtonsProgress",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(backdropModifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(dockInsets)
                .padding(
                    top = ConversationPanelMetrics.BottomDockVerticalPadding + 10.dp,
                    bottom = ConversationPanelMetrics.BottomDockVerticalPadding,
                ),
        ) {
            when (LocalUiStyle.current) {
                AppearanceUiStyle.COUI -> {
                    ProvideCouiMaterial(activeCouiBackdrop) {
                        CoordinatedDockSearchLayout(
                            searchExpanded = searchExpanded,
                            buttonsProgress = { buttonsProgress },
                            horizontalMargin = ConversationPanelMetrics.PaneHorizontalPadding,
                            buttonGap = ConversationPanelMetrics.BottomDockGap,
                            searchBar = {
                                CouiSearchBar(
                                    modifier = Modifier.fillMaxWidth(),
                                    insideMargin = DpSize(0.dp, 0.dp),
                                    expanded = searchExpanded,
                                    onExpandedChange = setSearchExpanded,
                                    inputField = {
                                        CouiInputField(
                                            query = query,
                                            onQueryChange = onSearchChange,
                                            onSearch = {
                                                keyboard?.hide()
                                                focusManager.clearFocus()
                                            },
                                            expanded = searchExpanded,
                                            onExpandedChange = setSearchExpanded,
                                            label = placeholder,
                                        )
                                    },
                                    outsideEndAction = {
                                        CancelButton(
                                            onClick = { setSearchExpanded(false) },
                                            text = cancelText,
                                        )
                                    },
                                    content = {},
                                )
                            },
                            trailingButtons = {
                                PaneDockActionButtons(
                                    enabled = !searchExpanded,
                                    hasPermissionAttention = hasPermissionAttention,
                                    permissionsDesc = permissionsDesc,
                                    settingsDesc = settingsDesc,
                                    couiBackdrop = activeCouiBackdrop,
                                    miuixBackdrop = null,
                                    onOpenPermissions = onOpenPermissions,
                                    onOpenSettings = onOpenSettings,
                                )
                            },
                        )
                    }
                }
                AppearanceUiStyle.MIUIX -> {
                    val miuixColors = MiuixTheme.colorScheme
                    val miuixDark = miuixColors.surface.luminance() < 0.5f
                    val pillShape = remember { GlassShape(ConversationPanelMetrics.BottomDockHeight / 2) }
                    val fallbackBg = GlassTopAppBarDefaults.buttonFill()
                    CoordinatedDockSearchLayout(
                        searchExpanded = searchExpanded,
                        buttonsProgress = { buttonsProgress },
                        horizontalMargin = ConversationPanelMetrics.PaneHorizontalPadding,
                        buttonGap = ConversationPanelMetrics.BottomDockGap,
                        searchBar = {
                            MiuixSearchBar(
                                modifier = Modifier.fillMaxWidth(),
                                insideMargin = DpSize(0.dp, 0.dp),
                                expanded = searchExpanded,
                                onExpandedChange = setSearchExpanded,
                                inputField = {
                                    MiuixInputField(
                                        query = query,
                                        onQueryChange = onSearchChange,
                                        onSearch = {
                                            keyboard?.hide()
                                            focusManager.clearFocus()
                                        },
                                        expanded = searchExpanded,
                                        onExpandedChange = setSearchExpanded,
                                        label = placeholder,
                                        color = Color.Transparent,
                                        textStyle = MiuixTheme.textStyles.body1.copy(fontSize = 15.sp),
                                        modifier = Modifier
                                            .height(ConversationPanelMetrics.BottomDockHeight)
                                            .glassPanel(
                                                backdrop = activeMiuixBackdrop,
                                                shape = pillShape,
                                                style = GlassDefaults.style(miuixDark),
                                                material = GlassTopAppBarDefaults.buttonMaterial(),
                                                stroke = GlassTopAppBarDefaults.buttonStroke(),
                                                shadow = GlassShadows.Regular,
                                                shading = false,
                                                fallback = Modifier
                                                    .clip(CircleShape)
                                                    .background(fallbackBg),
                                            ),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = rememberSymbolVector(MiuixIcons.Symbol.Search),
                                                contentDescription = null,
                                                modifier = Modifier
                                                    .padding(start = 14.dp, end = 8.dp)
                                                    .size(20.dp),
                                                tint = if (searchExpanded) miuixColors.primary else miuixColors.onSurfaceVariantSummary,
                                            )
                                        },
                                        trailingIcon = {
                                            AnimatedVisibility(
                                                visible = query.isNotEmpty(),
                                                enter = fadeIn() + scaleIn(initialScale = 0.8f),
                                                exit = fadeOut() + scaleOut(targetScale = 0.8f),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .padding(end = 8.dp)
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .semantics { contentDescription = clearDescription }
                                                        .clickable(role = Role.Button) { onSearchChange("") },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.SearchBoxClear),
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp),
                                                        tint = miuixColors.onSurfaceVariantActions,
                                                    )
                                                }
                                            }
                                        },
                                    )
                                },
                                outsideEndAction = {
                                    Box(modifier = Modifier.padding(start = ConversationPanelMetrics.BottomDockGap)) {
                                        GlassIconButton(
                                            onClick = { setSearchExpanded(false) },
                                            backdrop = activeMiuixBackdrop,
                                            size = ConversationPanelMetrics.DockButtonSize,
                                        ) {
                                            Icon(
                                                imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close1),
                                                contentDescription = cancelText,
                                                modifier = Modifier.size(24.dp),
                                                tint = miuixColors.onSurface,
                                            )
                                        }
                                    }
                                },
                                content = {},
                            )
                        },
                        trailingButtons = {
                            PaneDockActionButtons(
                                enabled = !searchExpanded,
                                hasPermissionAttention = hasPermissionAttention,
                                permissionsDesc = permissionsDesc,
                                settingsDesc = settingsDesc,
                                couiBackdrop = null,
                                miuixBackdrop = activeMiuixBackdrop,
                                onOpenPermissions = onOpenPermissions,
                                onOpenSettings = onOpenSettings,
                            )
                        },
                    )
                }
            }
        }
    }
}

/**
 * 协调原生 SearchBar 与右侧权限/设置双按钮的同步过渡：
 * 展开时双按钮立即禁用点击、焦点和语义，并随弹簧同步缩放滑出，搜索栏平滑扩展至全宽；
 * 收起时按反向弹簧回归，避免与取消按钮争抢位置或点击范围。
 */
@Composable
private fun CoordinatedDockSearchLayout(
    searchExpanded: Boolean,
    buttonsProgress: () -> Float,
    horizontalMargin: Dp,
    buttonGap: Dp,
    searchBar: @Composable () -> Unit,
    trailingButtons: @Composable () -> Unit,
) {
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Box { searchBar() }
            Box(
                modifier = Modifier
                    .focusProperties { canFocus = !searchExpanded }
                    .then(if (searchExpanded) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                trailingButtons()
            }
        },
    ) { measurables, constraints ->
        val marginPx = horizontalMargin.roundToPx()
        val gapPx = buttonGap.roundToPx()
        val progress = buttonsProgress().fastCoerceIn(0f, 1f)
        val buttonsPlaceable = measurables[1].measure(
            constraints.copy(minWidth = 0, minHeight = 0),
        )
        val reservedEndPx = ((buttonsPlaceable.width + gapPx) * progress).fastRoundToInt().coerceAtLeast(0)
        val searchWidth = (constraints.maxWidth - 2 * marginPx - reservedEndPx).coerceAtLeast(1)
        val searchPlaceable = measurables[0].measure(
            Constraints.fixedWidth(searchWidth).copy(
                minHeight = 0,
                maxHeight = constraints.maxHeight,
            ),
        )
        val layoutHeight = maxOf(searchPlaceable.height, buttonsPlaceable.height)
        layout(constraints.maxWidth, layoutHeight) {
            searchPlaceable.placeRelative(
                x = marginPx,
                y = (layoutHeight - searchPlaceable.height) / 2,
            )
            if (progress > 0.01f) {
                val slideOutPx = ((1f - progress) * (buttonsPlaceable.width + marginPx) * 0.35f).fastRoundToInt()
                buttonsPlaceable.placeRelativeWithLayer(
                    x = constraints.maxWidth - marginPx - buttonsPlaceable.width + slideOutPx,
                    y = (layoutHeight - buttonsPlaceable.height) / 2,
                ) {
                    alpha = progress
                    val scale = 0.8f + 0.2f * progress
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
    }
}

@Composable
private fun PaneDockActionButtons(
    enabled: Boolean,
    hasPermissionAttention: Boolean,
    permissionsDesc: String,
    settingsDesc: String,
    couiBackdrop: CouiBackdrop?,
    miuixBackdrop: Backdrop?,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val permissionsIcon = if (isCoui) ConversationPaneIcons.Permissions else rememberSymbolVector(MiuixIcons.Symbol.SecurityStatus)
    val settingsIcon = if (isCoui) ConversationPaneIcons.Settings else rememberSymbolVector(MiuixIcons.Symbol.Settings)
    Row(verticalAlignment = Alignment.CenterVertically) {
        PaneDockCircleButton(
            icon = permissionsIcon,
            contentDescription = permissionsDesc,
            showBadge = hasPermissionAttention,
            enabled = enabled,
            couiBackdrop = couiBackdrop,
            miuixBackdrop = miuixBackdrop,
            onClick = onOpenPermissions,
        )
        Spacer(Modifier.width(ConversationPanelMetrics.BottomDockGap))
        PaneDockCircleButton(
            icon = settingsIcon,
            contentDescription = settingsDesc,
            showBadge = false,
            enabled = enabled,
            couiBackdrop = couiBackdrop,
            miuixBackdrop = miuixBackdrop,
            onClick = onOpenSettings,
        )
    }
}

@Composable
private fun PaneDockCircleButton(
    icon: ImageVector,
    contentDescription: String,
    showBadge: Boolean,
    enabled: Boolean,
    couiBackdrop: CouiBackdrop?,
    miuixBackdrop: Backdrop? = null,
    onClick: () -> Unit,
) {
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val miuixColors = MiuixTheme.colorScheme

    val iconTint = if (isCoui) {
        CouiPageDefaults.themeColors().title
    } else {
        miuixColors.onSurface
    }
    val badgeBorderColor = if (isCoui) {
        CouiTheme.colorScheme.surface
    } else {
        GlassTopAppBarDefaults.buttonFill()
    }

    val buttonSize = if (isCoui) 40.dp else ConversationPanelMetrics.DockButtonSize
    Box(modifier = Modifier.size(buttonSize)) {
        if (isCoui) {
            CouiIconButton(
                onClick = onClick,
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { this.contentDescription = contentDescription },
                enabled = enabled,
                material = couiBackdrop != null,
                backgroundColor = if (couiBackdrop == null) CouiTheme.colorScheme.surface else Color.Unspecified,
                minWidth = 40.dp,
                minHeight = 40.dp,
            ) {
                CouiIcon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(ConversationPanelMetrics.DockIconSize),
                    tint = iconTint,
                )
            }
        } else {
            GlassIconButton(
                onClick = { if (enabled) onClick() },
                backdrop = miuixBackdrop,
                size = ConversationPanelMetrics.DockButtonSize,
                modifier = Modifier.fillMaxSize(),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(28.dp),
                    tint = iconTint,
                )
            }
        }

        if (showBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = if (isCoui) 6.dp else 7.dp, end = if (isCoui) 6.dp else 7.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(badgeBorderColor)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(StatusWarning),
            )
        }
    }
}
