package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.chat.shell.resolveChatPopoverCardAlpha
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/** 滚动条触控热区宽：贴右边缘，整条 28dp 全高都能接住手指。 */
private val ChatScrollRailHotWidth = 28.dp
/** 视觉轨道宽。 */
private val ChatScrollRailWidth = 22.dp
/** 视觉轨道高度占热区比例（保留 1.7.21 的居中 55% 视觉语义）。 */
private const val ChatScrollRailVisibleFraction = 0.55f
/** 半隐藏位移：22dp / 2，恰好一半在屏幕外。只作用视觉层，不作用热区。 */
private val ChatScrollRailHiddenOffset = 11.dp
/** 滑块高度下限。 */
private val ChatScrollThumbMinHeight = 88.dp
/** 滑块高度占视觉轨道高度的比例。 */
private const val ChatScrollThumbHeightFraction = 0.26f
private const val ChatScrollThumbMaxFraction = 0.55f
/** 滑块命中容错：拇指上下各扩 12dp，手指没那么准。 */
private val ChatScrollThumbTouchPad = 12.dp
private val ChatScrollThumbWidth = 4.dp
private val ChatScrollThumbExpandedWidth = 8.dp
private const val ChatScrollRailHiddenAlpha = 0.35f
/** 松手后回到半隐藏的延时。 */
private const val ChatScrollRailCollapseDelayMs = 1200L

/**
 * 右侧隐藏滚动条。
 *
 * 热区 = 整条右侧 28dp 全高（贴右，不随半隐藏位移），视觉轨道在热区内垂直居中、高 = 热区 * 0.55。
 * 热区只作命中容器：实际接管手势的是滑块命中区（拇指 top ± 12dp 容错），按在热区空白处不消费事件、
 * 不跳转，手势透传给下方列表正常滚动。
 * 平时半隐藏（外露一半、alpha 0.35），按住/拖动展开到贴边、alpha 1、滑块加宽到 8dp，松手 1200ms 收回。
 * 手势为「抓点保持」：按下时不再重算 ratio，手指位移多少像素拇指就位移多少像素；松手后 1200ms 内显示比例仍用
 * dragRatio，不跳回整数索引落点。拖动期间用 [onUserDragChange] 通知宿主挂起自动跟底。
 * 索引映射按 `scrollState.layoutInfo.reverseLayout` 判定；本仓库列表 reverseLayout = false（正向映射）。
 * 根因备忘：拇指必须 TopStart 对齐。CenterStart 会先把拇指摆到轨道垂直居中，再叠加 offset，
 * ratio = 1 时 top = 1.5(R - t) 直接冲出轨道与屏幕。
 * 滑块高度按视觉轨道高度 26% 计算，下限 88dp，上限 55%。
 */
@Composable
internal fun ChatScrollRail(
    scrollState: LazyListState,
    modifier: Modifier = Modifier,
    onUserDragChange: (Boolean) -> Unit = {},
) {
    val totalItems = scrollState.layoutInfo.totalItemsCount
    val canScroll = scrollState.canScrollForward || scrollState.canScrollBackward
    if (totalItems <= 1 || !canScroll) return

    var interacting by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    // 点轨道也要把收回计时重新起一轮，counter 仅用于重启 LaunchedEffect。
    var collapseTick by remember { mutableIntStateOf(0) }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxIndex = (totalItems - 1).coerceAtLeast(1)
    var hotHeightPx by remember { mutableIntStateOf(0) }
    var dragRatio by remember { mutableFloatStateOf(-1f) }
    val reversed = scrollState.layoutInfo.reverseLayout
    val visibleRatio = (scrollState.firstVisibleItemIndex.toFloat() / maxIndex).coerceIn(0f, 1f)
    // 展开期间（含松手后 1200ms）保留拖出来的比例，避免拇指跳回整数索引落点。
    val ratio = if (expanded && dragRatio >= 0f) dragRatio else visibleRatio
    // 视觉轨道在热区内垂直居中。
    val railVisibleHeightPx = hotHeightPx * ChatScrollRailVisibleFraction
    val railOffsetYPx = ((hotHeightPx - railVisibleHeightPx) / 2f).coerceAtLeast(0f)
    val minThumbPx = with(density) { ChatScrollThumbMinHeight.toPx() }
    val thumbHeightPx = if (railVisibleHeightPx <= 0f) minThumbPx else
        (railVisibleHeightPx * ChatScrollThumbHeightFraction)
            .coerceAtLeast(minThumbPx)
            .coerceAtMost((railVisibleHeightPx * ChatScrollThumbMaxFraction).coerceAtLeast(minThumbPx))
    val dragRangePx = (railVisibleHeightPx - thumbHeightPx).coerceAtLeast(0f)
    val thumbOffsetPx = (dragRangePx * ratio).roundToInt()

    LaunchedEffect(interacting, collapseTick) {
        if (interacting) {
            expanded = true
        } else {
            delay(ChatScrollRailCollapseDelayMs)
            expanded = false
            dragRatio = -1f
            onUserDragChange(false)
        }
    }

    val offsetX by animateDpAsState(
        targetValue = if (expanded) 0.dp else ChatScrollRailHiddenOffset,
        label = "chatScrollRailOffset",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (expanded) ChatScrollThumbExpandedWidth else ChatScrollThumbWidth,
        label = "chatScrollRailThumbWidth",
    )
    // 滑块/轨道左缩进：半隐藏时位于外露的左半（6dp 起），展开后贴到右边缘（13dp 起）。
    val contentInset by animateDpAsState(
        targetValue = if (expanded) 13.dp else 6.dp,
        label = "chatScrollRailInset",
    )
    val railAlpha = if (expanded) 1f else ChatScrollRailHiddenAlpha
    val onSurface = MiuixTheme.colorScheme.onSurface

    // 手势块不随比例变化重启，用 rememberUpdatedState 拿最新几何参数。
    val latestVisibleRatio by rememberUpdatedState(visibleRatio)
    val latestRatio by rememberUpdatedState(ratio)
    val latestThumbTouchPadPx by rememberUpdatedState(with(density) { ChatScrollThumbTouchPad.toPx() })
    val latestDragRangePx by rememberUpdatedState(dragRangePx)
    val latestRailVisibleHeightPx by rememberUpdatedState(railVisibleHeightPx)
    val latestThumbHeightPx by rememberUpdatedState(thumbHeightPx)
    val latestRailOffsetYPx by rememberUpdatedState(railOffsetYPx)
    val latestMaxIndex by rememberUpdatedState(maxIndex)
    val latestReversed by rememberUpdatedState(reversed)
    val latestOnUserDragChange by rememberUpdatedState(onUserDragChange)

    Box(
        modifier = modifier
            .width(ChatScrollRailHotWidth)
            .fillMaxHeight()
            .onSizeChanged { hotHeightPx = it.height }
            .pointerInput(scrollState, totalItems) {
                fun scrollToRatio(target: Float) {
                    val clamped = target.coerceIn(0f, 1f)
                    val forward = (clamped * latestMaxIndex).roundToInt().coerceIn(0, latestMaxIndex)
                    // reverseLayout = true 时 ratio 0 对应内容顶部（最后一个 index）。
                    val index = if (latestReversed) latestMaxIndex - forward else forward
                    scope.launch { scrollState.scrollToItem(index) }
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downY = down.position.y
                    val range = latestDragRangePx
                    val startTop = (range * latestVisibleRatio).coerceIn(0f, range)
                    // 只有按住滑块（含上下 12dp 容错）才接管手势；按在热区空白处不消费事件，
                    // 让指针手势原样落到下面的 LazyColumn 正常滚动，避免「不按竖条也能滑」。
                    // down.position.y 是热区坐标：视觉轨道在热区内垂直居中，拇指绝对 top 必须
                    // 先加 railOffsetY（0.225 * 热区高）再加 dragRange * ratio，否则命中带整体偏高一段。
                    val thumbHitTop = latestRailOffsetYPx + (range * latestRatio).coerceIn(0f, range)
                    val hitPad = latestThumbTouchPadPx
                    val hitY = down.position.y
                    if (hitY < thumbHitTop - hitPad || hitY > thumbHitTop + latestThumbHeightPx + hitPad) {
                        return@awaitEachGesture
                    }
                    var dragging = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val dy = change.position.y - downY
                        if (!dragging && abs(dy) > viewConfiguration.touchSlop) {
                            dragging = true
                            interacting = true
                            latestOnUserDragChange(true)
                        }
                        if (dragging) {
                            change.consume()
                            val top = (startTop + dy).coerceIn(0f, range)
                            val next = if (range > 0f) top / range else 0f
                            dragRatio = next
                            scrollToRatio(next)
                        }
                    }
                    if (dragging) {
                        interacting = false
                    } else {
                        // 未拖动即抬手：按点在视觉轨道的位置跳转（点处对准拇指中心）。
                        val railY = downY - latestRailOffsetYPx
                        val tapRange = (latestRailVisibleHeightPx - latestThumbHeightPx).coerceAtLeast(1f)
                        val tapRatio = ((railY - latestThumbHeightPx / 2f) / tapRange).coerceIn(0f, 1f)
                        dragRatio = -1f
                        expanded = true
                        collapseTick += 1
                        scrollToRatio(tapRatio)
                    }
                }
            },
    ) {
        // 视觉层：半隐藏位移/缩进只作用这里，热区保持贴右不越界。
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(ChatScrollRailWidth)
                .fillMaxHeight(ChatScrollRailVisibleFraction)
                .offset(x = offsetX)
                .alpha(railAlpha),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = contentInset)
                    .fillMaxHeight()
                    .width(2.dp)
                    .background(onSurface.copy(alpha = 0.10f), RoundedCornerShape(1.dp)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = contentInset)
                    .offset { IntOffset(0, thumbOffsetPx) }
                    .width(thumbWidth)
                    .height(with(density) { thumbHeightPx.toDp() })
                    .background(onSurface.copy(alpha = 0.42f), RoundedCornerShape(4.dp)),
            )
        }
    }
}

/**
 * 完整圆形折叠按钮：不再半隐藏位移、不再 2.5s 自动收回，点击即 [onCollapse]。
 * 是否显示只由调用处的条件渲染决定（不显示就完全不挂载）。
 */
@Composable
internal fun ChatCollapseFab(
    onCollapse: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val onSurface = MiuixTheme.colorScheme.onSurface
    // 底色与「Token 用量 / 能力与占用」浮层卡片同源：同一个 resolveChatPopoverCardAlpha，
    // 数据源是「消息底板不透明度」滑块（chat_bg_card_alpha_label -> chatBackground.cardAlpha）。
    // 自定义背景 + 轻透明底板时 0..1 全量跟随；其他模式返回 1（保持原实色 surfaceContainerHigh）。
    val fabSurfaceAlpha = resolveChatPopoverCardAlpha(LocalAppearanceSettings.current.chatBackground)
    val baseSurface = MiuixTheme.colorScheme.surfaceContainerHigh
    val fabBackground = if (fabSurfaceAlpha >= 0.999f) baseSurface else baseSurface.copy(alpha = fabSurfaceAlpha)
    Box(
        modifier = modifier
            .size(36.dp)
            .background(fabBackground, CircleShape)
            .border(0.5.dp, onSurface.copy(alpha = 0.12f), CircleShape)
            .clickable { onCollapse() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = rememberSymbolVector(MiuixIcons.Symbol.ExpandLess),
            contentDescription = contentDescription,
            modifier = Modifier.size(16.dp),
            tint = onSurface.copy(alpha = 0.85f),
        )
    }
}
