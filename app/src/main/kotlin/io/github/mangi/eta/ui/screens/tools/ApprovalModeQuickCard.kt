package io.github.mangi.eta.ui.screens.tools

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.agent.approval.AgentPermissionMode
import io.github.mangi.eta.agent.approval.ApprovalSettings
import io.github.mangi.eta.agent.approval.TaskApprovalGrant
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference

/** 审批模式快捷卡：三档权限模式 + 「本次任务允许」临时放行。 */
@Composable
internal fun ApprovalModeQuickCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var permissionMode by remember { mutableStateOf(ApprovalSettings.mode(context)) }
    val taskGrant by TaskApprovalGrant.flow.collectAsStateWithLifecycle()
    Card(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .padding(top = 4.dp, bottom = 8.dp),
    ) {
        Column {
            AgentPermissionMode.entries.forEach { mode ->
                ArrowPreference(
                    title = mode.label,
                    summary = mode.summary,
                    endActions = {
                        Text(if (permissionMode == mode) "已启用" else "")
                    },
                    onClick = {
                        ApprovalSettings.setMode(context, mode)
                        permissionMode = mode
                    },
                )
            }
            ArrowPreference(
                title = "本次任务允许",
                summary = if (taskGrant) {
                    "已开启：这一轮不再弹审批（硬红线仍拒绝），运行结束自动关闭"
                } else {
                    "开启后这一轮不打断，运行结束自动回到「${permissionMode.label}」"
                },
                endActions = { Text(if (taskGrant) "已开启" else "") },
                onClick = {
                    val next = !taskGrant
                    TaskApprovalGrant.set(next)
                },
            )
        }
    }
}
