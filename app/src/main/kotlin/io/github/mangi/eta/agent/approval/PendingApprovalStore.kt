package io.github.mangi.eta.agent.approval

import io.github.mangi.eta.agent.overlay.OverlayNoticeKind
import io.github.mangi.eta.agent.overlay.OverlayNoticeStore
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 待审队列。
 *
 * 工具执行线程在这里挂起，UI 从 [queue] 拿到当前待审项并调用 [approve] / [deny]。
 * 只有一个待审位：同一时刻最多一条，避免连续弹窗把界面刷爆。
 */
internal object PendingApprovalStore {
    /** 等待用户点确认的上限；超时按拒绝处理，避免后台线程永久挂住。 */
    const val DEFAULT_TIMEOUT_MS = 120_000L

    private val waiting = ConcurrentHashMap<String, CompletableDeferred<ApprovalOutcome>>()
    private val _queue = MutableStateFlow<ApprovalRequest?>(null)
    val queue: StateFlow<ApprovalRequest?> = _queue.asStateFlow()

    /** 当前是否有待审项；给 UI 做角标用。 */
    val pending: ApprovalRequest? get() = _queue.value

    suspend fun await(request: ApprovalRequest, timeoutMs: Long = DEFAULT_TIMEOUT_MS): ApprovalOutcome {
        val deferred = CompletableDeferred<ApprovalOutcome>()
        waiting[request.id] = deferred
        _queue.value = request
        val noticeKind = if (request.hardRedLine) OverlayNoticeKind.REDLINE else OverlayNoticeKind.APPROVAL
        val noticeTitle = if (request.hardRedLine) {
            io.github.mangi.eta.core.AppStrings.get(
                io.github.mangi.eta.R.string.overlay_notice_title_redline, "越权操作待确认",
            )
        } else {
            io.github.mangi.eta.core.AppStrings.get(
                io.github.mangi.eta.R.string.overlay_notice_title_approval, "需要你确认",
            )
        }
        OverlayNoticeStore.show(noticeKind, noticeTitle, "${request.risk.label} · ${request.toolName}")
        AndroidAgentLogger.info(
            "Approval requested: tool=${request.toolName} risk=${request.risk.name}",
        )
        return try {
            withTimeoutOrNull(timeoutMs) { deferred.await() } ?: run {
                AndroidAgentLogger.warn("Approval timed out: tool=${request.toolName}")
                ApprovalOutcome.TimedOut
            }
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) {
                ApprovalOutcome.Cancelled
            } else {
                AndroidAgentLogger.warn("Approval await failed: type=${failure.safeLogType()}")
                ApprovalOutcome.Denied
            }
        } finally {
            waiting.remove(request.id)
            if (_queue.value?.id == request.id) _queue.value = null
            if (_queue.value == null) {
                OverlayNoticeStore.clear(OverlayNoticeKind.APPROVAL)
                OverlayNoticeStore.clear(OverlayNoticeKind.REDLINE)
            }
        }
    }

    fun approve(id: String) {
        waiting[id]?.complete(ApprovalOutcome.Approved)
        OverlayNoticeStore.clear(OverlayNoticeKind.APPROVAL)
        OverlayNoticeStore.clear(OverlayNoticeKind.REDLINE)
    }

    fun deny(id: String) {
        waiting[id]?.complete(ApprovalOutcome.Denied)
        OverlayNoticeStore.clear(OverlayNoticeKind.APPROVAL)
        OverlayNoticeStore.clear(OverlayNoticeKind.REDLINE)
    }

    /** 运行被取消或界面销毁时调用，避免残留挂起。 */
    fun cancelAll() {
        waiting.values.forEach { it.complete(ApprovalOutcome.Cancelled) }
        waiting.clear()
        _queue.value = null
        OverlayNoticeStore.clear(OverlayNoticeKind.APPROVAL)
        OverlayNoticeStore.clear(OverlayNoticeKind.REDLINE)
    }
}
