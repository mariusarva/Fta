package io.github.mangi.eta.agent.overlay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 顶部胶囊 / 执行通知上「等用户拍板」的提示类型。 */
internal enum class OverlayNoticeKind { APPROVAL, REDLINE, GUARD }

/** 一条待拍板提示：title 给通知标题与胶囊主文字，detail 给通知正文。 */
internal data class OverlayNotice(
    val kind: OverlayNoticeKind,
    val title: String,
    val detail: String,
)

/**
 * 待拍板提示的单一状态源。
 *
 * 待审批、越权红线、循环守卫硬停都写这里；通知与顶部胶囊共读同一份，
 * 只在真的需要用户拍板时非空，UI 不靠猜测推断状态。
 */
internal object OverlayNoticeStore {
    private val _notice = MutableStateFlow<OverlayNotice?>(null)
    val notice: StateFlow<OverlayNotice?> = _notice.asStateFlow()

    fun show(kind: OverlayNoticeKind, title: String, detail: String) {
        _notice.value = OverlayNotice(kind, title, detail)
    }

    /** 只在当前提示同类型时清空，避免审批与守卫互相清掉对方的提示。 */
    fun clear(kind: OverlayNoticeKind) {
        if (_notice.value?.kind == kind) _notice.value = null
    }

    fun clearAll() {
        _notice.value = null
    }
}
