package io.github.mangi.eta.ui.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import io.github.mangi.eta.data.model.DEFAULT_APPEARANCE_DENSITY_SCALE
import io.github.mangi.eta.data.model.DEFAULT_INTERFACE_SCALE
import io.github.mangi.eta.data.model.normalizeAppearanceDensityScale
import io.github.mangi.eta.data.model.normalizeInterfaceScale
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearancePaletteStyle
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.components.DemandSceneBackdrop
import io.github.mangi.eta.ui.components.EtaTopLayerHost
import io.github.mangi.eta.ui.components.EtaTopLayerState
import io.github.mangi.eta.ui.components.TopLayerHost
import io.github.mangi.eta.ui.components.TopLayerState
import io.github.mangi.eta.ui.components.captureGlassBackdrop
import io.github.mangi.eta.ui.components.rememberGlassBackdrop
import io.github.mangi.eta.ui.components.coui.CouiBackdropContent
import io.github.mangi.eta.ui.components.coui.rememberCouiPageBackdrop
import io.github.suqi8.coui.kmp.basic.Scaffold as CouiScaffold
import io.github.suqi8.coui.kmp.effect.LocalCOUIMaterialEffectEnabled
import io.github.suqi8.coui.kmp.squircle.LocalSquircleEnabled as LocalCouiSquircleEnabled
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.LocalContentColor as LocalCouiContentColor
import io.github.suqi8.coui.kmp.theme.darkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.platformDynamicColors
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.MiuixPopupHost

@Composable
fun AgentAppTheme(
    appearance: AppearanceSettings,
    provideGlassHost: Boolean = false,
    /** 是否允许离屏采集窗口背景做玻璃。内嵌 WebView 的窗口必须关掉，否则挂载/卸载离屏录制会让网页闪烁。 */
    captureSceneBackdrop: Boolean = provideGlassHost,
    onResolvedDarkModeChange: (Boolean) -> Unit = {},
    systemOverlay: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (appearance.themeMode) {
        AppearanceThemeMode.SYSTEM -> systemDark
        AppearanceThemeMode.LIGHT -> false
        AppearanceThemeMode.DARK -> true
    }
    val colorSchemeMode = when {
        !appearance.monetEnabled && appearance.themeMode == AppearanceThemeMode.LIGHT -> ColorSchemeMode.Light
        !appearance.monetEnabled && appearance.themeMode == AppearanceThemeMode.DARK -> ColorSchemeMode.Dark
        !appearance.monetEnabled -> ColorSchemeMode.System
        appearance.themeMode == AppearanceThemeMode.LIGHT -> ColorSchemeMode.MonetLight
        appearance.themeMode == AppearanceThemeMode.DARK -> ColorSchemeMode.MonetDark
        else -> ColorSchemeMode.MonetSystem
    }
    val systemSeedColor = if (
        appearance.monetEnabled &&
        appearance.accentColor == AppearanceAccentColor.SYSTEM &&
        appearance.paletteStyle != AppearancePaletteStyle.TONAL_SPOT
    ) {
        platformDynamicColors(isDark).primary
    } else {
        null
    }
    val keyColor = when {
        !appearance.monetEnabled -> null
        appearance.accentColor == AppearanceAccentColor.SYSTEM -> systemSeedColor
        else -> appearance.accentColor.seedColor()
    }
    val controller = remember(appearance, colorSchemeMode, keyColor, isDark) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = keyColor,
            colorSpec = ThemeColorSpec.Spec2025,
            paletteStyle = appearance.paletteStyle.toMiuixPaletteStyle(),
            isDark = isDark,
        )
    }

    LaunchedEffect(isDark) { onResolvedDarkModeChange(isDark) }

    val currentContent by rememberUpdatedState(content)
    // 切换 UI 样式时移动同一内容树，保留导航栈、页面草稿与正在运行的任务状态。
    val scopedContent = remember { movableContentOf { currentContent() } }

    // COUI / Miuix 的 overscroll、backdrop 这类 Modifier.Node 会在 measure 阶段读
    // CompositionLocal（LocalDensity / LocalWindowInfo / LocalMaterialBackdrop …）。
    // 直接把内容树从一棵宿主移到另一棵时，节点 detach 与下一次 measure 之间存在窗口，
    // 期间读到 CompositionLocal 就抛 "Cannot read CompositionLocal because the Modifier
    // node is not currently attached."（切换主题时闪退就是这个）。
    // 做法：样式变化时先把内容树整体移出 composition，等一帧让所有节点完成 detach，
    // 再挂到新样式的宿主里。movableContentOf 会保留 remember 状态，只多一帧空白。
    var mountedStyle by remember { mutableStateOf(appearance.uiStyle) }
    var contentMounted by remember { mutableStateOf(true) }
    LaunchedEffect(appearance.uiStyle) {
        if (appearance.uiStyle == mountedStyle) return@LaunchedEffect
        contentMounted = false
        withFrameNanos { }
        mountedStyle = appearance.uiStyle
        withFrameNanos { }
        contentMounted = true
    }
    val effectiveStyle = mountedStyle

    MiuixTheme(controller = controller) {
        val baseMiuixColors = MiuixTheme.colorScheme
        val pureBlack = appearance.monetEnabled && appearance.pureBlackEnabled && isDark
        // COUI 不接 Monet，保持 COUI 自带的浅/深基线配色——它的整套槽位（容器、分隔、
        // 按压态、滑块）是按自家 MD3 推导配好的，套 Miuix 的种子色只会让对比度和层次变差。
        // 这里只按明暗切换，不读 appearance 的取色设置。
        //
        // 另：也不能改走 COUI 的 ThemeController 来接 Monet，它会拉
        // com.materialkolor.scheme.DynamicScheme（material-color-utilities 5.0.0），
        // 而 Miuix 依赖 6.0.0（类已移到 dynamiccolor 包），两者无法共存，R8 报 Missing class。
        val couiNative = remember(isDark) {
            if (isDark) darkColorScheme() else lightColorScheme()
        }
        val themedMiuixColors = remember(
            baseMiuixColors,
            effectiveStyle,
            pureBlack,
            isDark,
            couiNative,
        ) {
            when {
                effectiveStyle == AppearanceUiStyle.COUI -> {
                    val accentContainer = couiNative.primary.copy(alpha = if (isDark) 0.22f else 0.12f)
                    baseMiuixColors.copy(
                        primary = couiNative.primary,
                        onPrimary = couiNative.labelOnColor,
                        primaryContainer = accentContainer,
                        onPrimaryContainer = couiNative.primary,
                        secondaryContainer = couiNative.container12,
                        onSecondaryContainer = couiNative.labelPrimary,
                        tertiaryContainer = accentContainer,
                        onTertiaryContainer = couiNative.primary,
                        background = couiNative.backgroundWithCard,
                        surface = couiNative.backgroundWithCard,
                        surfaceContainer = couiNative.cardBackground,
                        surfaceContainerHigh = couiNative.cardPressed,
                        surfaceContainerHighest = couiNative.containerSolid,
                        onBackground = couiNative.labelPrimary,
                        onSurface = couiNative.labelPrimary,
                        onSurfaceContainer = couiNative.labelPrimary,
                        onSurfaceVariantSummary = couiNative.labelSecondary,
                        onSurfaceVariantActions = couiNative.labelSecondary,
                        outline = couiNative.divider,
                        dividerLine = couiNative.divider,
                        error = couiNative.error,
                        onError = couiNative.onError,
                    )
                }
                pureBlack -> baseMiuixColors.copy(
                    background = Color.Black,
                    surface = Color.Black,
                )
                else -> baseMiuixColors
            }
        }

        val blurSupported = isRuntimeShaderSupported()
        val couiMaterialSupported = blurSupported && !systemOverlay && LocalView.current.isHardwareAccelerated

        val browserTopLayer = remember { TopLayerState() }
        MiuixTheme(colors = themedMiuixColors) {
            val platformDensity = LocalDensity.current
            val interfaceScale = normalizeInterfaceScale(appearance.interfaceScale)
            val densityScale = normalizeAppearanceDensityScale(appearance.densityScale)
            val appDensity = remember(platformDensity, interfaceScale, densityScale, systemOverlay) {
                if (!systemOverlay && (interfaceScale != DEFAULT_INTERFACE_SCALE ||
                        densityScale != DEFAULT_APPEARANCE_DENSITY_SCALE)
                ) {
                    Density(
                        density = platformDensity.density * interfaceScale * densityScale,
                        fontScale = platformDensity.fontScale,
                    )
                } else {
                    platformDensity
                }
            }
            CompositionLocalProvider(
                LocalContentColor provides themedMiuixColors.onBackground,
                LocalAppearanceSettings provides appearance,
                LocalResolvedDarkMode provides isDark,
                LocalUiStyle provides effectiveStyle,
                LocalPlatformDensity provides platformDensity,
                LocalDensity provides appDensity,
                LocalTopLayer provides browserTopLayer,
            ) {
                // COUI 主题无条件提供：会话分类、GitHub 账号两个页面只写了 COUI 版式，
                // 在 MIUIX 样式下如果没有 COUITheme，COUITheme.colorScheme 会回落到
                // LocalColors 的默认值 lightColorScheme()，深色模式里整页变成浅色。
                COUITheme(colors = couiNative) {
                    if (!contentMounted) {
                        // 样式切换的空档帧：内容树整棵移出 composition，让所有 Modifier.Node
                        // 完成 detach；下一帧再挂到新样式宿主，避免节点在未挂载时读 CompositionLocal。
                        Box(Modifier.fillMaxSize())
                    } else if (effectiveStyle == AppearanceUiStyle.COUI) {
                        // 使用 colors 重载避免拉入 COUI ThemeController 对 material-color-utilities 5.0
                        // 旧包的静态引用（Miuix 0.9.5-beta02 已升级至 6.0.0）；显式补齐 COUI LocalContentColor，
                        // 避免深色模式下 COUI 组件回退到默认黑色内容色。
                        CompositionLocalProvider(
                            LocalCouiContentColor provides couiNative.labelPrimary,
                            LocalCOUIMaterialEffectEnabled provides
                                (couiMaterialSupported && appearance.blurEnabled),
                            LocalCouiSquircleEnabled provides !systemOverlay,
                        ) {
                            if (systemOverlay) {
                                scopedContent()
                            } else {
                                CouiScaffold(
                                    modifier = Modifier.fillMaxSize(),
                                    containerColor = Color.Transparent,
                                    contentWindowInsets = WindowInsets(0),
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        if (provideGlassHost) {
                                            // 主窗口根级记录页面背景，使 AgentAppRoot 层弹出的弹窗同样拥有 COUI 17 材质模糊；
                                            // 各二级页自身的 CouiBackdropContent 会覆盖为当前页局部背景。
                                            val rootBackdrop = rememberCouiPageBackdrop(couiNative.backgroundWithCard)
                                            CouiBackdropContent(rootBackdrop) { scopedContent() }
                                        } else {
                                            scopedContent()
                                        }
                                        // COUI 样式下同样挂 Miuix 弹窗宿主：Miuix 的 GlassDialog /
                                        // GlassBottomSheet 只把自身注册进 LocalDialogStates，真正绘制由
                                        // MiuixPopupHost 完成。没有宿主时 show=true 也不会有任何画面，
                                        // 表现为「点了没反应」（数据备份的保留份数/格式/历史就是这样）。
                                        MiuixPopupHost()
                                        TopLayerHost(state = browserTopLayer)
                                    }
                                }
                            }
                        }
                    } else if (provideGlassHost) {
                        val surfaceColor = themedMiuixColors.surface
                        val delegateBackdrop =
                            if (captureSceneBackdrop) rememberGlassBackdrop(surfaceColor) else null
                        val sceneBackdrop = remember(delegateBackdrop, surfaceColor) {
                            delegateBackdrop?.let { DemandSceneBackdrop(it, fallbackColor = surfaceColor) }
                        }
                        val topLayer = remember { EtaTopLayerState() }
                        var hasActiveMiuixPopup by remember { mutableStateOf(false) }
                        var hasActiveTopLayerOverlay by remember { mutableStateOf(false) }
                        val hasActiveOverlay = captureSceneBackdrop &&
                            (hasActiveMiuixPopup || hasActiveTopLayerOverlay || sceneBackdrop?.pinned == true)
                        val captureActive = captureSceneBackdrop &&
                            (hasActiveOverlay || sceneBackdrop?.isActive == true)
                        if (sceneBackdrop != null) {
                            SideEffect {
                                sceneBackdrop.setDelegateAttached(captureActive)
                            }
                            LaunchedEffect(sceneBackdrop.isActive, hasActiveOverlay) {
                                if (!sceneBackdrop.isActive || hasActiveOverlay) return@LaunchedEffect
                                while (sceneBackdrop.isActive && !hasActiveOverlay) {
                                    delay(250L)
                                    sceneBackdrop.refreshIdleState()
                                }
                            }
                        }
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets(0),
                            popupHost = {
                                Box(
                                    modifier = Modifier.onSizeChanged { size ->
                                        hasActiveMiuixPopup = size.width > 0 && size.height > 0
                                    },
                                ) {
                                    MiuixPopupHost()
                                }
                            },
                        ) {
                            CompositionLocalProvider(
                                LocalGlassSceneBackdrop provides sceneBackdrop,
                                LocalEtaTopLayer provides topLayer,
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .captureGlassBackdrop(
                                                if (captureActive) delegateBackdrop else null,
                                            ),
                                    ) {
                                        scopedContent()
                                    }
                                    EtaTopLayerHost(
                                        state = topLayer,
                                        onActiveOverlayChanged = { hasActiveTopLayerOverlay = it },
                                    )
                                    TopLayerHost(
                                        state = browserTopLayer,
                                        onActiveOverlayChanged = { hasActiveTopLayerOverlay = it },
                                    )
                                }
                            }
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            scopedContent()
                            TopLayerHost(state = browserTopLayer)
                        }
                    }
                }
            }
        }
    }
}

private fun AppearancePaletteStyle.toMiuixPaletteStyle(): ThemePaletteStyle = when (this) {
    AppearancePaletteStyle.TONAL_SPOT -> ThemePaletteStyle.TonalSpot
    AppearancePaletteStyle.NEUTRAL -> ThemePaletteStyle.Neutral
    AppearancePaletteStyle.VIBRANT -> ThemePaletteStyle.Vibrant
    AppearancePaletteStyle.EXPRESSIVE -> ThemePaletteStyle.Expressive
    AppearancePaletteStyle.RAINBOW -> ThemePaletteStyle.Rainbow
    AppearancePaletteStyle.FRUIT_SALAD -> ThemePaletteStyle.FruitSalad
    AppearancePaletteStyle.MONOCHROME -> ThemePaletteStyle.Monochrome
    AppearancePaletteStyle.FIDELITY -> ThemePaletteStyle.Fidelity
    AppearancePaletteStyle.CONTENT -> ThemePaletteStyle.Content
    AppearancePaletteStyle.CMF -> ThemePaletteStyle.Cmf
}

private fun AppearanceAccentColor.seedColor(): Color = when (this) {
    AppearanceAccentColor.SYSTEM, AppearanceAccentColor.BLUE -> Color(0xFF4285F4)
    AppearanceAccentColor.PURPLE -> Color(0xFF7C4DFF)
    AppearanceAccentColor.PINK -> Color(0xFFE91E63)
    AppearanceAccentColor.RED -> Color(0xFFEA4335)
    AppearanceAccentColor.ORANGE -> Color(0xFFFF5722)
    AppearanceAccentColor.YELLOW -> Color(0xFFFBBC04)
    AppearanceAccentColor.GREEN -> Color(0xFF34A853)
    AppearanceAccentColor.TEAL -> Color(0xFF00BCD4)
}

/** 按外观设置解析当前配色（含纯黑背景），供设置页等需要在主题外读取配色的组件复用。 */
@Composable
internal fun rememberAppearanceThemeColors(
    appearance: AppearanceSettings,
    isDark: Boolean,
): top.yukonga.miuix.kmp.theme.Colors {
    val colorSchemeMode = when {
        !appearance.monetEnabled && appearance.themeMode == AppearanceThemeMode.LIGHT -> ColorSchemeMode.Light
        !appearance.monetEnabled && appearance.themeMode == AppearanceThemeMode.DARK -> ColorSchemeMode.Dark
        !appearance.monetEnabled -> ColorSchemeMode.System
        appearance.themeMode == AppearanceThemeMode.LIGHT -> ColorSchemeMode.MonetLight
        appearance.themeMode == AppearanceThemeMode.DARK -> ColorSchemeMode.MonetDark
        else -> ColorSchemeMode.MonetSystem
    }
    val keyColor = when {
        !appearance.monetEnabled -> null
        appearance.accentColor == AppearanceAccentColor.SYSTEM -> null
        else -> appearance.accentColor.seedColor()
    }
    val controller = remember(appearance, colorSchemeMode, keyColor, isDark) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = keyColor,
            colorSpec = ThemeColorSpec.Spec2025,
            paletteStyle = appearance.paletteStyle.toMiuixPaletteStyle(),
            isDark = isDark,
        )
    }
    val rawColors = controller.currentColors()
    return remember(rawColors, appearance.monetEnabled, appearance.pureBlackEnabled, isDark) {
        applyPureBlackBackground(rawColors, appearance, isDark)
    }
}

/** 纯黑背景只替换 background/surface，其余槽位沿用当前配色。 */
internal fun applyPureBlackBackground(
    colors: top.yukonga.miuix.kmp.theme.Colors,
    appearance: AppearanceSettings,
    isDark: Boolean,
): top.yukonga.miuix.kmp.theme.Colors =
    if (appearance.monetEnabled && appearance.pureBlackEnabled && isDark) {
        colors.copy(background = Color.Black, surface = Color.Black)
    } else {
        colors
    }
