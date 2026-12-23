package io.github.mangi.eta.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.data.model.ChatBackgroundSettings
import io.github.mangi.eta.data.model.ChatBackgroundType
import io.github.mangi.eta.ui.components.chat.shell.ChatBackgroundStorage
import io.github.mangi.eta.ui.screens.settings.ChatBackgroundSettingsSection

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.mangi.eta.data.model.EmptyStateSuggestionMode
import io.github.mangi.eta.ui.components.chat.QuickPromptsEditorDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import io.github.mangi.eta.data.model.DEFAULT_APPEARANCE_DENSITY_SCALE
import io.github.mangi.eta.data.model.DEFAULT_INTERFACE_SCALE
import io.github.mangi.eta.data.model.normalizeAppearanceDensityScale
import io.github.mangi.eta.data.model.MAX_INTERFACE_SCALE
import io.github.mangi.eta.data.model.MIN_INTERFACE_SCALE
import io.github.mangi.eta.data.model.MIN_MESSAGE_MENU_ALPHA
import io.github.mangi.eta.data.model.normalizeInterfaceScale
import kotlin.math.abs
import kotlin.math.roundToInt
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearancePaletteStyle
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiDropdownPreference
import io.github.mangi.eta.ui.components.coui.CouiPageBottomSpacer
import io.github.mangi.eta.ui.components.coui.CouiPreference
import io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup
import io.github.mangi.eta.ui.components.coui.CouiScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiSwitchPreference
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
internal fun AppearanceSettingsScreen(onBack: () -> Unit) {
    val appearance = LocalAppearanceSettings.current
    val coroutineScope = rememberCoroutineScope()

    fun update(transform: (AppearanceSettings) -> AppearanceSettings) {
        coroutineScope.launch {
            AppearanceSettingsRepository.update(transform)
        }
    }

    val context = LocalContext.current
    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val importedPath = ChatBackgroundStorage.importWallpaper(context, uri)
                if (!importedPath.isNullOrBlank()) {
                    AppearanceSettingsRepository.update { current ->
                        current.copy(
                            chatBackground = current.chatBackground.copy(
                                type = ChatBackgroundType.CUSTOM_IMAGE,
                                customImagePath = importedPath,
                            ),
                        )
                    }
                }
            }
        }
    }

    var showPromptEditor by remember { mutableStateOf(false) }

    val suggestionModes = EmptyStateSuggestionMode.entries
    val suggestionModeLabels = listOf(
        stringResource(R.string.appearance_suggestion_smart),
        stringResource(R.string.appearance_suggestion_custom),
        stringResource(R.string.appearance_suggestion_hidden),
    )

    fun selectUiStyle(uiStyle: AppearanceUiStyle) {
        coroutineScope.launch {
            AppearanceSettingsRepository.selectUiStyle(uiStyle)
        }
    }

    val uiStyles = remember { AppearanceUiStyle.entries.sortedBy { it != AppearanceUiStyle.Default } }
    val uiStyleLabels = uiStyles.map { style ->
        when (style) {
            AppearanceUiStyle.MIUIX -> stringResource(R.string.appearance_ui_style_miuix)
            AppearanceUiStyle.COUI -> stringResource(R.string.appearance_ui_style_coui)
        }
    }
    val themeModes = AppearanceThemeMode.entries
    val themeModeLabels = listOf(
        stringResource(R.string.appearance_theme_system),
        stringResource(R.string.appearance_theme_light),
        stringResource(R.string.appearance_theme_dark),
    )
    val paletteStyles = AppearancePaletteStyle.entries
    val paletteLabels = listOf(
        stringResource(R.string.appearance_palette_tonal_spot),
        stringResource(R.string.appearance_palette_neutral),
        stringResource(R.string.appearance_palette_vibrant),
        stringResource(R.string.appearance_palette_expressive),
        stringResource(R.string.appearance_palette_rainbow),
        stringResource(R.string.appearance_palette_fruit_salad),
        stringResource(R.string.appearance_palette_monochrome),
        stringResource(R.string.appearance_palette_fidelity),
        stringResource(R.string.appearance_palette_content),
        stringResource(R.string.appearance_palette_cmf),
    )
    val accentColors = AppearanceAccentColor.entries
    val accentLabels = listOf(
        stringResource(R.string.appearance_accent_system),
        stringResource(R.string.appearance_accent_blue),
        stringResource(R.string.appearance_accent_purple),
        stringResource(R.string.appearance_accent_pink),
        stringResource(R.string.appearance_accent_red),
        stringResource(R.string.appearance_accent_orange),
        stringResource(R.string.appearance_accent_yellow),
        stringResource(R.string.appearance_accent_green),
        stringResource(R.string.appearance_accent_teal),
    )

    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> {
            CouiScaffoldPage(
                title = stringResource(R.string.appearance_title),
                onBack = onBack,
            ) {
                CouiPreferenceGroup(title = stringResource(R.string.appearance_group_color)) {
                    item {
                        CouiDropdownPreference(
                            title = stringResource(R.string.appearance_ui_style),
                            items = uiStyleLabels,
                            selectedIndex = uiStyles.indexOf(appearance.uiStyle),
                            onSelectedIndexChange = { index ->
                                uiStyles.getOrNull(index)?.let(::selectUiStyle)
                            },
                        )
                    }
                    item {
                        CouiDropdownPreference(
                            title = stringResource(R.string.appearance_theme_mode),
                            items = themeModeLabels,
                            selectedIndex = appearance.themeMode.ordinal,
                            onSelectedIndexChange = { index ->
                                themeModes.getOrNull(index)?.let { mode ->
                                    update { current -> current.copy(themeMode = mode) }
                                }
                            },
                        )
                    }
                }

                CouiPreferenceGroup(title = stringResource(R.string.appearance_group_interface)) {
                    item {
                        CouiSwitchPreference(
                            title = stringResource(R.string.appearance_swipe_dismiss),
                            summary = stringResource(R.string.appearance_swipe_dismiss_summary),
                            checked = appearance.swipeDismissEnabled,
                            onCheckedChange = { enabled ->
                                update { current -> current.copy(swipeDismissEnabled = enabled) }
                            },
                        )
                    }
                    item {
                        CouiSwitchPreference(
                            title = stringResource(R.string.appearance_predictive_back),
                            summary = stringResource(R.string.appearance_predictive_back_summary),
                            checked = appearance.predictiveBackEnabled,
                            onCheckedChange = { enabled ->
                                update { current -> current.copy(predictiveBackEnabled = enabled) }
                            },
                        )
                    }
                    item {
                        CouiSwitchPreference(
                            title = stringResource(R.string.appearance_enter_to_send),
                            summary = stringResource(R.string.appearance_enter_to_send_summary),
                            checked = appearance.enterToSendEnabled,
                            onCheckedChange = { enabled ->
                                update { current -> current.copy(enterToSendEnabled = enabled) }
                            },
                        )
                    }
                    item {
                        InterfaceScalePreferenceItem(
                            scale = appearance.interfaceScale,
                            onCommitScale = { scale ->
                                update { current -> current.copy(interfaceScale = scale) }
                            },
                        )
                        DensityScalePreferenceItem(
                            scale = appearance.densityScale,
                            onSelect = { scale ->
                                update { current -> current.copy(densityScale = scale) }
                            },
                        )
                    }
                }

                CouiPreferenceGroup(title = stringResource(R.string.appearance_group_empty_state)) {
                    item {
                        CouiDropdownPreference(
                            title = stringResource(R.string.appearance_suggestion_mode),
                            items = suggestionModeLabels,
                            selectedIndex = suggestionModes.indexOf(appearance.emptyStateSuggestionMode),
                            onSelectedIndexChange = { index ->
                                suggestionModes.getOrNull(index)?.let { mode ->
                                    update { current -> current.copy(emptyStateSuggestionMode = mode) }
                                }
                            },
                        )
                    }
                    if (appearance.emptyStateSuggestionMode == EmptyStateSuggestionMode.HIDDEN) {
                        item {
                            CouiSwitchPreference(
                                title = stringResource(R.string.appearance_hide_greeting),
                                summary = stringResource(R.string.appearance_hide_greeting_summary),
                                checked = appearance.hideEmptyStateGreeting,
                                onCheckedChange = { enabled ->
                                    update { current -> current.copy(hideEmptyStateGreeting = enabled) }
                                },
                            )
                        }
                    }
                    if (appearance.emptyStateSuggestionMode == EmptyStateSuggestionMode.CUSTOM) {
                        item {
                            CouiPreference(
                                title = stringResource(R.string.appearance_quick_prompts),
                                summary = if (appearance.customQuickPrompts.isEmpty()) {
                                    stringResource(R.string.appearance_quick_prompts_empty)
                                } else {
                                    stringResource(
                                        R.string.appearance_quick_prompts_summary,
                                        appearance.customQuickPrompts.size,
                                    )
                                },
                                onClick = { showPromptEditor = true },
                            )
                        }
                    }
                }

                CouiPageBottomSpacer()
            }
        }

        AppearanceUiStyle.MIUIX -> {
            MiuixScaffoldPage(
                title = stringResource(R.string.appearance_title),
                onBack = onBack,
            ) {
                item(key = "appearance_color") {
                    val backdrop = currentGlassOverlayBackdrop()
                    SmallTitle(text = stringResource(R.string.appearance_group_color))
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        GlassDropdownPreference(
                            title = stringResource(R.string.appearance_ui_style),
                            items = uiStyleLabels,
                            selectedIndex = uiStyles.indexOf(appearance.uiStyle),
                            backdrop = backdrop,
                            onSelectedIndexChange = { index ->
                                uiStyles.getOrNull(index)?.let(::selectUiStyle)
                            },
                        )
                        GlassDropdownPreference(
                            title = stringResource(R.string.appearance_theme_mode),
                            items = themeModeLabels,
                            selectedIndex = appearance.themeMode.ordinal,
                            backdrop = backdrop,
                            onSelectedIndexChange = { index ->
                                themeModes.getOrNull(index)?.let { mode ->
                                    update { current -> current.copy(themeMode = mode) }
                                }
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.appearance_monet),
                            summary = stringResource(R.string.appearance_monet_summary),
                            checked = appearance.monetEnabled,
                            onCheckedChange = { enabled ->
                                update { current -> current.copy(monetEnabled = enabled) }
                            },
                        )
                        AnimatedVisibility(
                            visible = appearance.monetEnabled,
                            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                        ) {
                            Column {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.appearance_palette_style),
                                    items = paletteLabels,
                                    selectedIndex = appearance.paletteStyle.ordinal,
                                    backdrop = backdrop,
                                    onSelectedIndexChange = { index ->
                                        paletteStyles.getOrNull(index)?.let { style ->
                                            update { current -> current.copy(paletteStyle = style) }
                                        }
                                    },
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.appearance_accent_color),
                                    items = accentLabels,
                                    selectedIndex = appearance.accentColor.ordinal,
                                    backdrop = backdrop,
                                    onSelectedIndexChange = { index ->
                                        accentColors.getOrNull(index)?.let { accent ->
                                            update { current -> current.copy(accentColor = accent) }
                                        }
                                    },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.appearance_pure_black),
                                    summary = stringResource(R.string.appearance_pure_black_summary),
                                    checked = appearance.pureBlackEnabled,
                                    onCheckedChange = { enabled ->
                                        update { current -> current.copy(pureBlackEnabled = enabled) }
                                    },
                                )
                            }
                        }
                    }
                }

                item(key = "appearance_empty_state") {
                    val backdrop = currentGlassOverlayBackdrop()
                    SmallTitle(text = stringResource(R.string.appearance_group_empty_state))
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        GlassDropdownPreference(
                            title = stringResource(R.string.appearance_suggestion_mode),
                            items = suggestionModeLabels,
                            selectedIndex = suggestionModes.indexOf(appearance.emptyStateSuggestionMode),
                            backdrop = backdrop,
                            onSelectedIndexChange = { index ->
                                suggestionModes.getOrNull(index)?.let { mode ->
                                    update { current -> current.copy(emptyStateSuggestionMode = mode) }
                                }
                            },
                        )
                        if (appearance.emptyStateSuggestionMode == EmptyStateSuggestionMode.HIDDEN) {
                            SwitchPreference(
                                title = stringResource(R.string.appearance_hide_greeting),
                                summary = stringResource(R.string.appearance_hide_greeting_summary),
                                checked = appearance.hideEmptyStateGreeting,
                                onCheckedChange = { enabled ->
                                    update { current -> current.copy(hideEmptyStateGreeting = enabled) }
                                },
                            )
                        }
                        if (appearance.emptyStateSuggestionMode == EmptyStateSuggestionMode.CUSTOM) {
                            ArrowPreference(
                                title = stringResource(R.string.appearance_quick_prompts),
                                summary = if (appearance.customQuickPrompts.isEmpty()) {
                                    stringResource(R.string.appearance_quick_prompts_empty)
                                } else {
                                    stringResource(
                                        R.string.appearance_quick_prompts_summary,
                                        appearance.customQuickPrompts.size,
                                    )
                                },
                                onClick = { showPromptEditor = true },
                            )
                        }
                    }
                }

                item(key = "appearance_chat_background") {
                    ChatBackgroundSettingsSection(
                        settings = appearance.chatBackground,
                        hasCustomWallpaper = !appearance.chatBackground.customImagePath.isNullOrBlank(),
                        onUpdate = { transformBg ->
                            update { current ->
                                current.copy(chatBackground = transformBg(current.chatBackground))
                            }
                        },
                        onPickCustomWallpaper = {
                            wallpaperPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        onResetDefault = {
                            coroutineScope.launch {
                                ChatBackgroundStorage.clearCustomWallpaper(context)
                                AppearanceSettingsRepository.update { current ->
                                    current.copy(chatBackground = ChatBackgroundSettings())
                                }
                            }
                        },
                    )
                }

                item(key = "appearance_interface") {
                    SmallTitle(text = stringResource(R.string.appearance_group_interface))
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        SwitchPreference(
                            title = stringResource(R.string.appearance_swipe_dismiss),
                            summary = stringResource(R.string.appearance_swipe_dismiss_summary),
                            checked = appearance.swipeDismissEnabled,
                            onCheckedChange = { enabled ->
                                update { current -> current.copy(swipeDismissEnabled = enabled) }
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.appearance_predictive_back),
                            summary = stringResource(R.string.appearance_predictive_back_summary),
                            checked = appearance.predictiveBackEnabled,
                            onCheckedChange = { enabled ->
                                update { current -> current.copy(predictiveBackEnabled = enabled) }
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.appearance_enter_to_send),
                            summary = stringResource(R.string.appearance_enter_to_send_summary),
                            checked = appearance.enterToSendEnabled,
                            onCheckedChange = { enabled ->
                                update { current -> current.copy(enterToSendEnabled = enabled) }
                            },
                        )
                        InterfaceScalePreferenceItem(
                            scale = appearance.interfaceScale,
                            onCommitScale = { scale ->
                                update { current -> current.copy(interfaceScale = scale) }
                            },
                        )
                        DensityScalePreferenceItem(
                            scale = appearance.densityScale,
                            onSelect = { scale ->
                                update { current -> current.copy(densityScale = scale) }
                            },
                        )
                        MessageMenuAlphaPreferenceItem(
                            label = stringResource(R.string.appearance_message_menu_alpha_label),
                            value = appearance.messageMenuAlpha,
                            onValueChange = { v ->
                                update { current -> current.copy(messageMenuAlpha = v.coerceIn(MIN_MESSAGE_MENU_ALPHA, 1f)) }
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.appearance_message_timestamp),
                            summary = stringResource(R.string.appearance_message_timestamp_summary),
                            checked = appearance.showMessageTimestamp,
                            onCheckedChange = { enabled ->
                                update { current -> current.copy(showMessageTimestamp = enabled) }
                            },
                        )
                        if (isRuntimeShaderSupported()) {
                            SwitchPreference(
                                title = stringResource(R.string.appearance_progressive_blur),
                                summary = stringResource(R.string.appearance_progressive_blur_summary),
                                checked = appearance.progressiveBlurEnabled,
                                onCheckedChange = { enabled ->
                                    update { current -> current.copy(progressiveBlurEnabled = enabled) }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    QuickPromptsEditorDialog(
        show = showPromptEditor,
        prompts = appearance.customQuickPrompts,
        onDismiss = { showPromptEditor = false },
        onSave = { list ->
            update { current -> current.copy(customQuickPrompts = list) }
            showPromptEditor = false
        },
    )
}


private val InterfaceScalePresets = floatArrayOf(0.85f, 0.95f, 1.0f, 1.10f)

@Composable
private fun InterfaceScalePreferenceItem(
    scale: Float,
    onCommitScale: (Float) -> Unit,
) {
    val persistedScale = normalizeInterfaceScale(scale)
    var draftScale by remember { mutableFloatStateOf(persistedScale) }
    LaunchedEffect(persistedScale) {
        draftScale = persistedScale
    }
    val latestPersistedScale by rememberUpdatedState(persistedScale)
    val currentCommit by rememberUpdatedState(onCommitScale)
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val primary = MiuixTheme.colorScheme.primary
    val secondaryInk = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val primaryInk = MiuixTheme.colorScheme.onSurface
    val trackBg = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    val knobCore = if (isDark) Color(0xFF1E1F22) else Color.White
    val density = LocalDensity.current
    val trackHeight = with(density) { 5.dp.toPx() }
    val knobRadius = with(density) { 9.dp.toPx() }
    val span = MAX_INTERFACE_SCALE - MIN_INTERFACE_SCALE
    fun resolveScaleAt(x: Float, width: Float): Float {
        if (width <= 0f) return draftScale
        val raw = MIN_INTERFACE_SCALE + (x / width).coerceIn(0f, 1f) * span
        return normalizeInterfaceScale(raw)
    }
    val draftPercent = (draftScale * 100f).roundToInt()
    val isDefault = abs(draftScale - DEFAULT_INTERFACE_SCALE) < 0.005f
    val fraction = ((draftScale - MIN_INTERFACE_SCALE) / span).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.appearance_interface_scale),
                    style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                    color = primaryInk,
                )
                Text(
                    text = stringResource(R.string.appearance_interface_scale_summary),
                    style = MiuixTheme.textStyles.footnote1,
                    color = secondaryInk,
                )
            }
            Text(
                text = "$draftPercent%",
                style = MiuixTheme.textStyles.body2.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                ),
                color = primary,
            )
            if (!isDefault) {
                val resetShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .clip(resetShape)
                        .background(primary.copy(alpha = 0.12f), resetShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                        ) {
                            draftScale = DEFAULT_INTERFACE_SCALE
                            currentCommit(DEFAULT_INTERFACE_SCALE)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.appearance_interface_scale_reset),
                        style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                        color = primary,
                    )
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val next = resolveScaleAt(offset.x, size.width.toFloat())
                        draftScale = next
                        currentCommit(next)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            draftScale = resolveScaleAt(offset.x, size.width.toFloat())
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            draftScale = resolveScaleAt(change.position.x, size.width.toFloat())
                        },
                        onDragEnd = {
                            currentCommit(draftScale)
                        },
                        onDragCancel = {
                            draftScale = latestPersistedScale
                        },
                    )
                },
        ) {
            val centerY = size.height / 2f
            val usable = (size.width - knobRadius * 2f).coerceAtLeast(1f)
            val startX = knobRadius
            val knobX = startX + usable * fraction
            val top = centerY - trackHeight / 2f
            drawRoundRect(
                color = trackBg,
                topLeft = Offset(startX, top),
                size = Size(usable, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f),
            )
            if (fraction > 0f) {
                drawRoundRect(
                    color = primary,
                    topLeft = Offset(startX, top),
                    size = Size(usable * fraction, trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f),
                )
            }
            drawCircle(color = primary, radius = knobRadius, center = Offset(knobX, centerY))
            drawCircle(color = knobCore, radius = knobRadius * 0.52f, center = Offset(knobX, centerY))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InterfaceScalePresets.forEach { preset ->
                val selected = abs(draftScale - preset) < 0.005f
                val chipShape = RoundedCornerShape(10.dp)
                val chipBg = if (selected) {
                    primary.copy(alpha = 0.14f)
                } else {
                    if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f)
                }
                val chipBorder = if (selected) {
                    primary.copy(alpha = 0.36f)
                } else {
                    if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(chipShape)
                        .background(chipBg, chipShape)
                        .border(0.6.dp, chipBorder, chipShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                        ) {
                            draftScale = preset
                            currentCommit(preset)
                        }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${(preset * 100f).roundToInt()}%",
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) primary else secondaryInk,
                    )
                }
            }
        }
    }
}

private val DENSITY_KEY_POINTS = listOf(0.8f, 0.9f, 1.0f, 1.1f)

/** 显示密度离散档位：80% / 90% / 100% / 110%。 */
@Composable
private fun DensityScalePreferenceItem(
    scale: Float,
    onSelect: (Float) -> Unit,
) {
    val current = normalizeAppearanceDensityScale(scale)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.appearance_density_scale),
            style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.appearance_density_scale_summary),
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DENSITY_KEY_POINTS.forEach { point ->
                val selected = abs(current - point) < 0.005f
                Text(
                    text = "${(point * 100f).roundToInt()}%",
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer)
                        .clickable { onSelect(point) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun MessageMenuAlphaPreferenceItem(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    val persisted = value.coerceIn(MIN_MESSAGE_MENU_ALPHA, 1f)
    var draft by remember { mutableFloatStateOf(persisted) }
    LaunchedEffect(persisted) {
        draft = persisted
    }
    val latestPersisted by rememberUpdatedState(persisted)
    val currentCommit by rememberUpdatedState(onValueChange)
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val primary = MiuixTheme.colorScheme.primary
    val secondaryInk = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val primaryInk = MiuixTheme.colorScheme.onSurface
    val trackBg = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    val knobCore = if (isDark) Color(0xFF1E1F22) else Color.White
    val density = LocalDensity.current
    val trackHeight = with(density) { 5.dp.toPx() }
    val knobRadius = with(density) { 9.dp.toPx() }
    val span = 1f - MIN_MESSAGE_MENU_ALPHA
    fun resolveAt(x: Float, width: Float): Float {
        if (width <= 0f) return draft
        val raw = MIN_MESSAGE_MENU_ALPHA + (x / width).coerceIn(0f, 1f) * span
        return raw.coerceIn(MIN_MESSAGE_MENU_ALPHA, 1f)
    }
    val fraction = ((draft - MIN_MESSAGE_MENU_ALPHA) / span).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                color = primaryInk,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(draft * 100f).roundToInt()}%",
                style = MiuixTheme.textStyles.body2.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                ),
                color = primary,
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val next = resolveAt(offset.x, size.width.toFloat())
                        draft = next
                        currentCommit(next)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            draft = resolveAt(offset.x, size.width.toFloat())
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            draft = resolveAt(change.position.x, size.width.toFloat())
                        },
                        onDragEnd = {
                            currentCommit(draft)
                        },
                        onDragCancel = {
                            draft = latestPersisted
                        },
                    )
                },
        ) {
            val centerY = size.height / 2f
            val usable = (size.width - knobRadius * 2f).coerceAtLeast(1f)
            val startX = knobRadius
            val knobX = startX + usable * fraction
            val top = centerY - trackHeight / 2f
            drawRoundRect(
                color = trackBg,
                topLeft = Offset(startX, top),
                size = Size(usable, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f),
            )
            if (fraction > 0f) {
                drawRoundRect(
                    color = primary,
                    topLeft = Offset(startX, top),
                    size = Size(usable * fraction, trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f),
                )
            }
            drawCircle(color = primary, radius = knobRadius, center = Offset(knobX, centerY))
            drawCircle(color = knobCore, radius = knobRadius * 0.52f, center = Offset(knobX, centerY))
        }
    }
}
