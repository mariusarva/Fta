package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.chat.shell.ChatSurfaceRole
import io.github.mangi.eta.ui.components.chat.shell.resolveChatSurfaceAlpha
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 输入栏所有操作键的统一视觉直径（圆钮直径 / 胶囊高度）。
 *
 * 之前各键各用一套数字：附件与麦克风 34dp、暂停与发送 28dp、审批 28dp，
 * 尺寸不同会连带材质表现不同。统一到一个值后，材质、描边、阴影的几何条件一致。
 */
internal val ChatInputControlVisualSize = 26.dp

/**
 * 输入栏所有操作键的统一命中区。
 *
 * 视觉 26dp + 左右各 4dp → 相邻键的视觉间距固定 8dp。
 * 之前取 36dp 时实际间距 10dp，一行五颗键看着太散；34dp 既收紧又保住可点面积。
 */
internal val ChatInputControlHitSize = 34.dp

/** 输入栏所有操作键圆内的统一字形尺寸。 */
internal val ChatInputControlGlyphSize = 15.dp

/**
 * 输入栏胶囊/圆钮的统一材质。
 *
 * 底必须由这一层不透明填充（[fallbackColor] 经 [solidOver] 合成）保证，
 * 玻璃只叠质感：宽胶囊的高光会被面积摊薄，若底也依赖半透明容器色，
 * 大面积下就会看起来「背景丢了」。
 */
@Composable
internal fun Modifier.glassCapsule(
    shape: GlassShape,
    fallbackColor: Color,
    borderColor: Color,
): Modifier {
    val solid = fallbackColor.solidOver(MiuixTheme.colorScheme.surface)
    val controlAlpha = resolveChatSurfaceAlpha(
        LocalAppearanceSettings.current.chatBackground,
        ChatSurfaceRole.CONTROL,
    )
    val fill = if (controlAlpha >= 0.999f) solid else solid.copy(alpha = controlAlpha)
    // 两条分支合并成同一套绘制：不透明底 + 0.6dp 描边，不用 glassPanel。
    //
    // 之前 MIUIX 走 glassPanel（材质 + GlassShadows.Regular），浅色主题下那一圈
    // 弥散阴影就是「有的键外面多一圈、有的没有」的来源：图标是实心/线性时阴影
    // 完整露出，emoji（⚡）自带的字形白底会把它盖掉，宽胶囊的阴影又被长轮廓摊薄。
    // 结果同一行里外扩量各不相同，看起来就是间距忽大忽小。
    // 现在外扩只剩描边的一半（0.3dp），所有键完全一致。
    return this
        .background(fill, shape)
        .border(0.6.dp, borderColor, shape)
}

/**
 * 输入栏胶囊/圆钮的统一底色。
 *
 * 不能直接用 `surfaceContainer`：浅色主题下它可能与 `surface` 相等，
 * 铺在输入框卡片上就是白上铺白，看起来正是「背景丢了」。
 * 这里改成与卡片底（浅色 F5F6F8）明确区分的一档：浅色取纯白，深色取高一级容器色。
 */
@Composable
internal fun chatInputControlSurface(): Color {
    val colors = MiuixTheme.colorScheme
    return if (colors.surface.luminance() < 0.5f) colors.surfaceContainerHigh else Color.White
}

/** 带透明度的容器色先合成到底色上，避免填充层本身也是半透明。 */
private fun Color.solidOver(base: Color): Color =
    if (alpha >= 0.999f) this else compositeOver(base)
