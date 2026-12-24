package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/** 滚动条容器宽：贴右边缘，半隐藏时整体右移一半。 */
private val ChatScrollRailWidth = 22.dp
/** 半隐藏位移：22dp / 2，恰好一半在屏幕外。 */
private val ChatScrollRailHiddenOffset = 11.dp
private val ChatScrollThumbHeight = 44.dp
private val ChatScrollThumbWidth = 4.dp
private val ChatScrollThumbExpandedWidth = 8.dp
private const val ChatScrollRailHiddenAlpha = 0.35f
/** 松手后回到半隐藏的延时。 */
private const val ChatScrollRailCollapseDelayMs = 1200L

/** 折叠按钮半隐藏位移：36dp 圆的一半。 */
private val ChatCollapseFabHiddenOffset = 18.dp
private const val ChatCollapseFabAutoHideMs = 2500L

/**
 * 右侧隐藏滚动条：平时半隐藏（外露一半、alpha 0.35），按住/拖动展开到贴边、alpha 1、滑块加宽到 8dp，
 * 松手 1200ms 后回到半隐藏。拖动与点击轨道都按 y 比例映射到条目索引，直接 scrollToItem。
 * 只观察 [scrollState]，不改动列表的跟底 / 分页语义。
 */
@Composable
internal fun ChatScrollRail(
    scrollState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val totalItems = scrollState.layoutInfo.totalItemsCount
    val canScroll = scrollState.canScrollForward || scrollState.canScrollBackward
    if (totalItems <= 1 || !canScroll) return

    var interacting by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(interacting) {
        if (interacting) {
            expanded = true
        } else {
            delay(ChatScrollRailCollapseDelayMs)
            expanded = false
        }
    }

    val scope = rememberCoroutineScope()
    val thumbHeightPx = with(LocalDensity.current) { ChatScrollThumbHeight.toPx() }
    val maxIndex = (totalItems - 1).coerceAtLeast(1)
    var railHeightPx by remember { mutableIntStateOf(0) }
    var dragRatio by remember { mutableFloatStateOf(-1f) }
    val visibleRatio = (scrollState.firstVisibleItemIndex.toFloat() / maxIndex).coerceIn(0f, 1f)
    val ratio = if (interacting && dragRatio >= 0f) dragRatio else visibleRatio
    val dragRangePx = (railHeightPx - thumbHeightPx).coerceAtLeast(0f)
    val thumbOffsetPx = (dragRangePx * ratio).roundToInt()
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

    Box(
        modifier = modifier
            .width(ChatScrollRailWidth)
            .fillMaxHeight(0.55f)
            .offset(x = offsetX)
            .alpha(railAlpha)
            .onSizeChanged { railHeightPx = it.height }
            .pointerInput(scrollState, totalItems, railHeightPx) {
                detectVerticalDragGestures(
                    onDragStart = { start ->
                        interacting = true
                        val range = (size.height - thumbHeightPx).coerceAtLeast(1f)
                        dragRatio = ((start.y - thumbHeightPx / 2f) / range).coerceIn(0f, 1f)
                        scope.launch {
                            scrollState.scrollToItem(
                                (dragRatio * maxIndex).roundToInt().coerceIn(0, maxIndex),
                            )
                        }
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val range = (size.height - thumbHeightPx).coerceAtLeast(1f)
                        dragRatio = (dragRatio + dragAmount / range).coerceIn(0f, 1f)
                        scope.launch {
                            scrollState.scrollToItem(
                                (dragRatio * maxIndex).roundToInt().coerceIn(0, maxIndex),
                            )
                        }
                    },
                    onDragEnd = { interacting = false },
                    onDragCancel = { interacting = false },
                )
            }
            .pointerInput(scrollState, totalItems) {
                detectTapGestures { pos ->
                    val range = (size.height - thumbHeightPx).coerceAtLeast(1f)
                    val tapRatio = ((pos.y - thumbHeightPx / 2f) / range).coerceIn(0f, 1f)
                    scope.launch {
                        scrollState.scrollToItem(
                            (tapRatio * maxIndex).roundToInt().coerceIn(0, maxIndex),
                        )
                    }
                }
            },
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
                .align(Alignment.CenterStart)
                .padding(start = contentInset)
                .offset { IntOffset(0, thumbOffsetPx) }
                .width(thumbWidth)
                .height(ChatScrollThumbHeight)
                .background(onSurface.copy(alpha = 0.42f), RoundedCornerShape(2.dp)),
        )
    }
}

/**
 * 半隐藏圆形折叠按钮：平时右移 18dp 只露左半圆，点一下展开到完整位置，再点一下执行收起并收回；
 * 展开 2500ms 无操作自动收回。仅在末尾工作过程可收起时由调用方挂载。
 */
@Composable
internal fun ChatCollapseFab(
    onCollapse: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val offsetX by animateDpAsState(
        targetValue = if (expanded) 0.dp else ChatCollapseFabHiddenOffset,
        label = "chatCollapseFabOffset",
    )
    LaunchedEffect(expanded) {
        if (expanded) {
            delay(ChatCollapseFabAutoHideMs)
            expanded = false
        }
    }
    val onSurface = MiuixTheme.colorScheme.onSurface
    Box(
        modifier = modifier
            .offset(x = offsetX)
            .size(36.dp)
            .background(MiuixTheme.colorScheme.surfaceContainerHigh, CircleShape)
            .border(0.5.dp, onSurface.copy(alpha = 0.12f), CircleShape)
            .clickable {
                if (expanded) {
                    onCollapse()
                    expanded = false
                } else {
                    expanded = true
                }
            },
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
