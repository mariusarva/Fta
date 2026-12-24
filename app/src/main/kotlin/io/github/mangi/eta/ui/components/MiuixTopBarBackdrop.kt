package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.layout.TopBarBackdropLayout
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

@Composable
internal fun miuixProgressiveTopBarBackdrop(backdrop: Backdrop?): Backdrop? =
    backdrop.takeIf { LocalAppearanceSettings.current.progressiveBlurEnabled && isRuntimeShaderSupported() }

@Composable
internal fun MiuixTopBarBackdrop(
    progressiveBackdrop: Backdrop?,
    backgroundColor: Color,
    fallbackBrush: Brush,
    modifier: Modifier = Modifier,
    captureModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val background = if (progressiveBackdrop != null) {
        // 与底部输入栏（AgentChatBody 的 bottomBackdropModifier）同一套参数：
        // tint 固定 0.2 恒定混合，渐隐完全交给 gradient 的 curve 控制。
        val tint = remember(backgroundColor) { listOf(BlendColorEntry(backgroundColor.copy(alpha = 0.2f))) }
        val scrimBrush = remember(backgroundColor) {
            Brush.verticalGradient(
                0f to backgroundColor.copy(alpha = 0.50f),
                0.25f to backgroundColor.copy(alpha = 0.44f),
                0.5f to backgroundColor.copy(alpha = 0.32f),
                0.75f to backgroundColor.copy(alpha = 0.10f),
                0.88f to backgroundColor.copy(alpha = 0.03f),
                1f to Color.Transparent,
            )
        }
        // 着色器里 raw = clamp(dot(xy, gradVec) + gradOffset, 0, 1)，
        // smoothRaw 取 raw 的 curve 次幂，半径 = maxRadius * (1 - smoothRaw)。
        // curve 用 0.25f，与底部 ProgressiveBlur.Bottom.copy(curve = 0.25f) 完全一致，
        // 只在竖向上翻转方向（Top / Bottom）。半径在带尾收敛到 0，带底不再被裁出硬边。
        captureModifier
            .progressiveTextureBlur(
                backdrop = progressiveBackdrop,
                shape = RectangleShape,
                gradient = ProgressiveBlur.Top.copy(curve = 0.25f),
                blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
                colors = BlurDefaults.blurColors(blendColors = tint),
            )
            .drawWithContent {
                drawContent()
                drawRect(brush = scrimBrush)
            }
    } else {
        Modifier.background(fallbackBrush)
    }
    TopBarBackdropLayout(
        modifier = modifier,
        backgroundHeight = { height ->
            if (progressiveBackdrop != null) {
                // 带高 = 顶栏高度 + ProgressiveBlurRadius（32dp），
                // 只留一个半径的余量，渐隐段在这一段内收完并没入 scrim 的 Transparent 末尾。
                val extra = GlassTopAppBarDefaults.ProgressiveBlurRadius.value.dp.roundToPx()
                height + extra
            } else {
                height + GlassTopAppBarDefaults.BandOverhang.roundToPx()
            }
        },
        backgroundModifier = background,
        content = content,
    )
}
