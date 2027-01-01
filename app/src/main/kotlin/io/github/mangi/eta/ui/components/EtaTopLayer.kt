package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.LocalEtaTopLayer
import top.yukonga.miuix.kmp.window.LocalWindowComponentFrame
import top.yukonga.miuix.kmp.window.WindowComponentFrame

/**
 * 全窗口顶层承载器状态：将页内弹层提升到根宿主，避免被顶栏、导航容器或侧栏裁剪或遮挡。
 */
@Stable
internal class EtaTopLayerState {
    val entries = mutableStateListOf<EtaTopLayerEntry>()
}

@Stable
internal class EtaTopLayerEntry {
    /** 内容 lambda 以快照状态承载，宿主组合读取时自动订阅；调用侧重建后仍能读取最新状态。 */
    val contentState = mutableStateOf<@Composable BoxScope.() -> Unit>({})
    var content: @Composable BoxScope.() -> Unit
        get() = contentState.value
        set(value) { contentState.value = value }
}

/**
 * 约束：content 以快照状态由宿主读取，可变状态（如 show）请用 rememberUpdatedState 包一层再在 lambda 中读取，
 * 避免调用侧组合销毁重建后捕获旧值导致弹层永久停在关闭态。
 * 将 [content] 提升到最近的 [EtaTopLayerHost] 渲染；在独立测试等无顶层宿主的环境中回退为原地全尺寸容器。
 */
@Composable
internal fun EtaTopLayer(content: @Composable BoxScope.() -> Unit) {
    val layer = LocalEtaTopLayer.current
    if (layer == null) {
        Box(modifier = Modifier.fillMaxSize(), content = content)
        return
    }
    val entry = remember { EtaTopLayerEntry() }
    // 调用侧组合可能被销毁重建：以状态承载最新 content，宿主读取状态而非一次写入的普通快照。
    val latestContent = rememberUpdatedState(content)
    SideEffect {
        entry.content = { latestContent.value(this) }
    }
    DisposableEffect(layer, entry) {
        layer.entries += entry
        onDispose { layer.entries -= entry }
    }
}

@Composable
internal fun EtaTopLayerHost(
    state: EtaTopLayerState,
    modifier: Modifier = Modifier,
    onActiveOverlayChanged: (Boolean) -> Unit = {},
) {
    val currentOnActiveOverlayChanged by rememberUpdatedState(onActiveOverlayChanged)
    LaunchedEffect(state.entries.size) {
        if (state.entries.isEmpty()) {
            currentOnActiveOverlayChanged(false)
        }
    }
    // Miuix GlassPopupSurface 默认安全区只有 systemBars + displayCutout，不含软键盘（ime）。
    // 在顶层承载器里把 ime 并入 LocalWindowComponentFrame，所有玻璃浮层在键盘弹起时自动避让，
    // 不用再在每个 popup 里各算一遍坐标（上游 3a4bd0ee2a 的做法）。
    val existingFrame = LocalWindowComponentFrame.current
    val imeInsets = WindowInsets.ime
    val popupFrame = remember(existingFrame, imeInsets) {
        WindowComponentFrame(
            insets = existingFrame?.insets?.union(imeInsets) ?: imeInsets,
            topCornerRadius = existingFrame?.topCornerRadius ?: 0.dp,
            bottomCornerRadius = existingFrame?.bottomCornerRadius ?: 0.dp,
        )
    }
    CompositionLocalProvider(LocalWindowComponentFrame provides popupFrame) {
        Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier.onSizeChanged { size ->
                    currentOnActiveOverlayChanged(size.width > 0 && size.height > 0)
                },
            ) {
                state.entries.forEach { entry ->
                    key(entry) {
                        val content = entry.contentState.value
                        content(this)
                    }
                }
            }
        }
    }
}
