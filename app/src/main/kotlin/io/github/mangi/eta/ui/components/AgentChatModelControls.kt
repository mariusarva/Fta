package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.model.AgentContextUsageUi
import io.github.mangi.eta.ui.model.formatContextUsage
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AgentContextUsageButton(
    usage: AgentContextUsageUi,
    /** 输入栏容器顶部（窗口坐标）。浮层底边以它为基准，键盘抬起时跟着一起上移。 */
    inputContainerTopPx: Float = 0f,
    onCompact: () -> Unit = {},
    onOpenPerformanceMonitor: () -> Unit = {},
    canCompact: Boolean = false,
    /** 紧凑模式：环缩到与「tok/s」文字同高、命中区收紧，用于输入框顶部那一行。 */
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val progress = usage.progress
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val ink = MiuixTheme.colorScheme.onSurface.copy(alpha = 1f)
    // 常态低占用采用中性细环，避免小比例蓝色缺口在输入栏里看起来像卡住的加载圈；高水位再亮起预警色。
    val progressColor = when {
        progress == null -> ink.copy(alpha = if (isDark) 0.36f else 0.32f)
        progress >= 0.92f -> StatusError
        progress >= 0.75f -> StatusWarning
        else -> ink.copy(alpha = if (isDark) 0.48f else 0.42f)
    }
    val trackColor = ink.copy(alpha = if (isDark) 0.12f else 0.08f)
    val locale = LocalConfiguration.current.locales[0]
    val summary = formatContextUsage(
        usage = usage,
        noUsageText = stringResource(R.string.context_no_previous_usage),
        noLimitText = stringResource(R.string.context_no_model_limit),
        locale = locale,
    )
    val detail = when {
        usage.contextWindow == null -> summary
        usage.contextTokens == null -> stringResource(R.string.context_usage_after_response)
        else -> stringResource(R.string.context_usage_previous_response, summary)
    }
    val usageDescription = stringResource(
        R.string.context_usage_description,
        summary.replace('\n', ' '),
    )
    var showPopover by remember { mutableStateOf(false) }
    // 控件底边到窗口底部的距离 = 它下方仍被输入栏占用的高度。
    // 不测量的话浮层会固定向上展开并压住输入框（真机反馈的现象）。
    var bottomInsetPx by remember { mutableIntStateOf(0) }
    // 锚点必须是「圆环本身」，不能用整行 Box：Box 高度跟着输入区一起撑大，
    // 量出来的 bottom 落在输入框底边之下，浮层就悬在输入框上方老大一截（真机反馈）。
    var ringBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    // 浮层打开时圆环自身让位：锚点不消失，浮层就只能靠「向上展开」避开它，
    // 而向上空间不够时又会压回输入区。由浮层接管视觉，隐藏锚点即可根治。
    var anchorVisible by remember { mutableStateOf(true) }

    val ringSize = if (compact) 12.dp else 16.dp
    val ringStroke = if (compact) 1.4.dp else 1.8.dp
    val hitSize = if (compact) 18.dp else ChatInputControlHitSize
    Box(modifier = modifier) {
        IconButton(
            onClick = { showPopover = !showPopover },
            minWidth = hitSize,
            minHeight = hitSize,
            modifier = Modifier.onGloballyPositioned { coordinates ->
                ringBounds = coordinates.boundsInWindow()
                bottomInsetPx = (windowHeightPx - ringBounds.bottom).toInt().coerceAtLeast(0)
            },
        ) {
            // 只读状态位，不做成按钮胶囊：它夹在有底的操作键之间，
            // 加了底会变成一排里的额外标签；命中区与其它键一致即可。
            CircularProgressIndicator(
                progress = progress ?: 0f,
                modifier = Modifier.semantics {
                    contentDescription = usageDescription
                }.alpha(if (anchorVisible) 1f else 0f),
                colors = ProgressIndicatorDefaults.progressIndicatorColors(
                    foregroundColor = progressColor,
                    disabledForegroundColor = progressColor,
                    backgroundColor = trackColor,
                ),
                strokeWidth = ringStroke,
                size = ringSize,
            )
        }
        if (showPopover) {
            ContextUsageStatsPopoverPopup(
                usage = usage,
                summaryText = summary,
                detailText = detail,
                bottomInsetPx = bottomInsetPx,
                inputContainerTopPx = inputContainerTopPx,
                anchorRect = ringBounds.takeIf { it != androidx.compose.ui.geometry.Rect.Zero },
                onAnchorVisibilityChange = { anchorVisible = !it },
                canCompact = canCompact,
                onCompact = onCompact,
                onOpenPerformanceMonitor = onOpenPerformanceMonitor,
                onDismissRequest = { showPopover = false },
            )
        }
    }
}
