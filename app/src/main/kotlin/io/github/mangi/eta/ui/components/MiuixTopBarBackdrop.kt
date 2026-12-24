package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.layout.TopBarBackdropLayout
import top.yukonga.miuix.kmp.blur.Backdrop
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
        // 与底部输入栏（AgentChatBody 的 bottomBackdropModifier）同一套参数。
        // band 边界处必须三层同时归零才无线：
        //   1) 半径：radius = maxRadius * (1 - pow(raw, curve))，raw=1 时 = 0 ✓
        //   2) scrim：verticalGradient 末尾落到 Color.Transparent ✓
        //   3) 无常量混合色：旧写法给 colors 传了一份 alpha 0.2f 的固定染色，
        //      是整条 band 的常量混合、不随 raw 衰减，band 底一断就是那条台阶 ← 已删。
        // 底部 band 是 matchParentSize() 铺到输入栏容器底部、切断处落在屏幕底边看不见；
        // 顶部 band 切断在屏幕中部，任何非零常量色都会显成一条线。
        val scrimBrush = remember(backgroundColor) {
            Brush.verticalGradient(
                0f to backgroundColor.copy(alpha = 0.54f),
                0.32f to backgroundColor.copy(alpha = 0.47f),
                0.58f to backgroundColor.copy(alpha = 0.35f),
                0.78f to backgroundColor.copy(alpha = 0.16f),
                0.92f to backgroundColor.copy(alpha = 0.04f),
                1f to Color.Transparent,
            )
        }
        // alpha 淡出掩膜：band 最后 30% 高度把整层 alpha 线性收到 0。
        // band 底边三处来源（半径残值 / scrim 残值 / 采样常量色）已被 alpha=0 掩膜
        // 一次性归零，与未模糊内容无缝接上，不依赖 shader 半径是否真收敛到 0。
        val alphaFadeBrush = remember {
            Brush.verticalGradient(
                0f to Color.Black,
                0.70f to Color.Black,
                1f to Color.Transparent,
            )
        }
        // 着色器里 raw = clamp(dot(xy, gradVec) + gradOffset, 0, 1)，
        // smoothRaw 取 raw 的 curve 次幂，半径 = maxRadius * (1 - smoothRaw)。
        // curve 用 0.25f，与底部 ProgressiveBlur.Bottom.copy(curve = 0.25f) 完全一致，
        // 只在竖向上翻转方向（Top / Bottom）。半径在带尾收敛到 0，带底不再被裁出硬边。
        // graphicsLayer 必须放在链首，把内层的模糊与 scrim 一起录进离屏层，
        // DstIn 掩膜才能对它们生效（1.7.30 把它放在层外，掩膜对空图层混合，是空操作）。
        captureModifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                // DstIn 掩膜：只按 mask 的 alpha 保留已绘制内容，颜色通道不参与。
                // band 底边处掩膜 alpha=0，无论模糊半径与 scrim 残值多少，这一层贡献恒为 0。
                drawRect(brush = alphaFadeBrush, blendMode = BlendMode.DstIn)
            }
            .progressiveTextureBlur(
                backdrop = progressiveBackdrop,
                shape = RectangleShape,
                gradient = ProgressiveBlur.Top.copy(curve = 0.25f),
                blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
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
                // 带高 = 顶栏高度 + ProgressiveBlurRadius / 2（16dp），
                // 只留半个半径的余量，渐隐段在这一段内收完并没入 scrim 的 Transparent 末尾。
                val extra = (GlassTopAppBarDefaults.ProgressiveBlurRadius.value / 2f).dp.roundToPx()
                height + extra
            } else {
                height + GlassTopAppBarDefaults.BandOverhang.roundToPx()
            }
        },
        backgroundModifier = background,
        content = content,
    )
}
