package io.github.mangi.eta.ui.components

import android.app.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.agent.approval.ApprovalRequest
import io.github.mangi.eta.agent.approval.PendingApprovalStore
import io.github.mangi.eta.agent.approval.TaskApprovalGrant
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.coui.CouiConfirmDialog
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog

/**
 * 待审弹窗宿主。
 *
 * 挂在 App 根部，观察 [PendingApprovalStore.queue]：工具线程在审批闸门挂起后，
 * 这里按当前界面风格（COUI / MIUIX）弹出确认框，用户点「允许一次 / 拒绝」才继续。
 *
 * MIUIX 的 GlassDialog 需要玻璃场景 backdrop 才有毛玻璃效果；根部不一定存在
 * （`LocalGlassSceneBackdrop` 与 `LocalGlassPageBackdrop` 都为空时）。这种情况下
 * 退回系统对话框，保证弹窗一定能显示——审批不可见等于把整轮运行卡死 120 秒。
 */
@Composable
internal fun ApprovalPromptHost() {
    val pending by PendingApprovalStore.queue.collectAsState()
    val request = pending ?: return

    val title = "需要你确认"
    val message = buildString {
        append(request.risk.label)
        // reason 常常与风险标签同义（如「系统级操作」），重复显示会把弹窗撑长
        if (request.reason.isNotBlank() && request.reason != request.risk.label) {
            append(" · ")
            append(request.reason)
        }
        append("\n\n工具：")
        append(request.toolName)
        append("\n参数：")
        append(request.argumentsSummary)
        // 只在还没开「本次任务允许」时提示一句：这条路径比每次点「允许一次」省事。
        if (!TaskApprovalGrant.isOn()) {
            append("\n\n想这一轮都不再问：输入栏左侧「运行与审批」→ 本次任务允许。")
        }
    }
    val onAllow = { PendingApprovalStore.approve(request.id) }
    val onDeny = { PendingApprovalStore.deny(request.id) }

    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> {
            CouiConfirmDialog(
                visible = true,
                title = title,
                message = message,
                confirmText = "允许一次",
                cancelText = "拒绝",
                destructive = false,
                scrollableContent = true,
                onConfirm = onAllow,
                onDismissRequest = onDeny,
            )
        }

        AppearanceUiStyle.MIUIX -> {
            val backdrop = currentGlassOverlayBackdrop()
            if (backdrop != null) {
                GlassDialog(
                    show = true,
                    backdrop = backdrop,
                    title = title,
                    summary = message,
                    onDismissRequest = onDeny,
                ) {
                    MiuixDialogActions(
                        confirmText = "允许一次",
                        cancelText = "拒绝",
                        destructive = false,
                        onCancel = onDeny,
                        onConfirm = onAllow,
                    )
                }
            } else {
                SystemApprovalDialog(request, title, message, onAllow, onDeny)
            }
        }
    }
}

/** 兜底对话框：不依赖任何主题或玻璃场景，任何界面层级都能显示。 */
@Composable
private fun SystemApprovalDialog(
    request: ApprovalRequest,
    title: String,
    message: String,
    onAllow: () -> Unit,
    onDeny: () -> Unit,
) {
    val context = LocalContext.current
    var dialog by remember(request.id) { mutableStateOf<AlertDialog?>(null) }
    LaunchedEffect(request.id) {
        val created = AlertDialog.Builder(context)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("允许一次") { _, _ -> onAllow() }
            .setNegativeButton("拒绝") { _, _ -> onDeny() }
            .setCancelable(false)
            .create()
        created.setOnDismissListener { dialog = null }
        runCatching { created.show() }
        dialog = created
    }
    DisposableEffect(request.id) {
        onDispose { runCatching { dialog?.dismiss() } }
    }
}
