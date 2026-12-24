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
        // ProgressiveBlur(angle=90f, startFraction=0f, endFraction=1f, curve=1f)：
        // 着色器里 raw = clamp(dot(xy, gradVec) + gradOffset, 0, 1)，
        // smoothRaw 取 raw 的 curve 次幂（curve=1 不改造、0.5 走 sqrt、0.25 走 sqrt(sqrt)、其它走 pow），
        // 半径 = maxRadius * (1 - smoothRaw)；curve 越小，中段 blur 越早衰减，末段越贴近 0。
        // 取 0.15f（非 0.25 特判分支）让最后一段渐进收敛到 0，配合加长的带高消掉硬边。
        captureModifier
            .progressiveTextureBlur(
                backdrop = progressiveBackdrop,
                shape = RectangleShape,
                gradient = ProgressiveBlur.Top.copy(curve = 0.15f),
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
                // GlassTopAppBarDefaults.ProgressiveBlurRadius = 32dp：
                // 带高按 2 倍半径外扩（≥ +24dp），让渐隐段在带内自然归零，而不是被带底裁出硬边。
                val extra = (GlassTopAppBarDefaults.ProgressiveBlurRadius.value * 2f)
                    .coerceAtLeast(24f).dp.roundToPx()
                height + extra
            } else {
                height + GlassTopAppBarDefaults.BandOverhang.roundToPx()
            }
        },
        backgroundModifier = background,
        content = content,
    )
}
