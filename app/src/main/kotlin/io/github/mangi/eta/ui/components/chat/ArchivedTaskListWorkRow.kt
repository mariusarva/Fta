package io.github.mangi.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.tasklist.TaskListSnapshot
import io.github.mangi.eta.agent.tool.AgentTaskListStore
import io.github.mangi.eta.agent.workflow.WorkflowStore
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.chat.shell.resolveChatMessageCardBorder
import io.github.mangi.eta.ui.components.chat.shell.resolveChatMessageCardSurface
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.MultiSelect
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 时间线「执行计划」卡（照 Nexo `PlanMessageCard`）：
 * 头部图标 + 标题「执行计划」+ 右侧状态（待审阅 / 已完成 / 共 N 步 / 需重新生成）；
 * 非审阅态给 `StepProgress`（「已完成 X / Y 步」+ 5dp 进度条）；
 * `WorkflowStepList(preview = true)` 预览 3 步 + 「展开全部 N 步 / 收起步骤」+ 步内展开；
 * 底部「查看计划 / 审阅计划」按钮打开 [WorkflowDecisionDialog]。
 *
 * 数据源：拿 [LocalWorkflowScopeId] 去 [WorkflowStore] 读当前清单（含 description /
 * verification / dependsOn / reversible / evidenceRef / recoveryVerification），读不到再退回
 * 工具回执里的 [TaskListSnapshot]。
 */
@Composable
internal fun ArchivedTaskListWorkRow(
    snapshot: TaskListSnapshot,
    running: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scopeId = LocalWorkflowScopeId.current
    val all by AgentTaskListStore.all.collectAsState()
    LaunchedEffect(scopeId) {
        if (!scopeId.isNullOrBlank()) AgentTaskListStore.refresh(context, scopeId)
    }
    val liveTasks = scopeId?.let { all[AgentTaskListStore.scopeKey(it)] }.orEmpty()
    val stored = remember(scopeId, liveTasks) {
        scopeId?.takeIf { it.isNotBlank() }?.let { scope ->
            runCatching { WorkflowStore.snapshot(context, scope) }.getOrNull()
        }
    }
    val plan = remember(snapshot, stored) {
        val fromStore = stored?.takeIf { it.steps.isNotEmpty() || it.reviewOnly }
        fromStore?.toPlanUi() ?: snapshot.toPlanUi()
    }

    var showDialog by rememberSaveable { mutableStateOf(false) }
    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val chatBg = LocalAppearanceSettings.current.chatBackground
    val surface = resolveChatMessageCardSurface(chatBg, isDark) ?: colors.surface
    val border = resolveChatMessageCardBorder(chatBg, isDark)
    val shape = RoundedCornerShape(18.dp)
    val executable = plan.total > 0
    val status = when {
        !executable -> stringResource(R.string.plan_status_regenerate)
        plan.reviewOnly -> stringResource(R.string.plan_status_review)
        plan.allDone && !running -> stringResource(R.string.plan_status_done)
        else -> stringResource(R.string.plan_status_steps, plan.total)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(shape)
            .background(surface, shape)
            .border(0.5.dp, border, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.MultiSelect),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.primary,
            )
            Text(
                text = stringResource(R.string.plan_message_title),
                style = MiuixTheme.textStyles.body2.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = status,
                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }

        if (executable) {
            if (!plan.reviewOnly) PlanStepProgress(plan)
            WorkflowStepList(plan = plan, preview = true)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (plan.reviewOnly) colors.primary else colors.onSurface.copy(alpha = if (isDark) 0.11f else 0.07f),
                        RoundedCornerShape(14.dp),
                    )
                    .clickable { showDialog = true },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (plan.reviewOnly) R.string.plan_review else R.string.plan_view,
                    ),
                    style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
                    color = if (plan.reviewOnly) colors.onPrimary else colors.onSurface,
                    maxLines = 1,
                )
            }
        }
    }

    if (showDialog) {
        WorkflowDecisionDialog(plan = plan, onDismiss = { showDialog = false })
    }
}
