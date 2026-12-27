package io.github.mangi.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.tasklist.TaskListSnapshot
import io.github.mangi.eta.agent.tool.AgentTaskItem
import io.github.mangi.eta.agent.tool.AgentTaskStatus
import io.github.mangi.eta.agent.tool.toTaskItem
import io.github.mangi.eta.agent.workflow.WorkflowStore
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.TaskRow
import io.github.mangi.eta.ui.components.TASK_LIST_PREVIEW_STEPS
import io.github.mangi.eta.ui.components.chat.shell.resolveChatMessageCardBorder
import io.github.mangi.eta.ui.components.chat.shell.resolveChatMessageCardSurface
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.MultiSelect
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 当前会话 scopeId：时间线卡与底部 dock 都靠它去 [WorkflowStore] 读同一份清单。 */
internal val LocalWorkflowScopeId = compositionLocalOf<String?> { null }

/** 时间线卡 / 底部 dock / 决策弹窗共用的计划投影。 */
internal data class WorkflowPlanUi(
    val title: String?,
    val steps: List<AgentTaskItem>,
    val reviewOnly: Boolean = false,
    val proposal: String? = null,
    val originalRequest: String? = null,
    val revision: Long = 0,
    val planId: String? = null,
    val executionRunId: String? = null,
) {
    val total: Int get() = steps.size
    val done: Int get() = steps.count { it.status == AgentTaskStatus.COMPLETED }
    val blocked: Int get() = steps.count { it.status == AgentTaskStatus.BLOCKED }
    val hasRunning: Boolean get() = steps.any { it.status == AgentTaskStatus.IN_PROGRESS }
    val allDone: Boolean get() = steps.isNotEmpty() && done == total
}

/** Nexo `PlanDocument` 口径：清单来自 `files/workflow-state/<scopeId>.json`。 */
internal fun WorkflowStore.Snapshot.toPlanUi(): WorkflowPlanUi = WorkflowPlanUi(
    title = title,
    steps = steps.map { it.toTaskItem() },
    reviewOnly = reviewOnly,
    proposal = proposal,
    originalRequest = originalRequest,
    revision = revision,
    planId = planId,
    executionRunId = executionRunId,
)

/** 快照兜底：WorkflowStore 读不到时退回工具回执里的 `TaskListSnapshot`。 */
internal fun TaskListSnapshot.toPlanUi(): WorkflowPlanUi = WorkflowPlanUi(
    title = title,
    steps = items.map { item ->
        AgentTaskItem(
            id = item.id,
            title = item.title,
            status = when (item.status.name) {
                "COMPLETED" -> AgentTaskStatus.COMPLETED
                "IN_PROGRESS" -> AgentTaskStatus.IN_PROGRESS
                "FAILED" -> AgentTaskStatus.BLOCKED
                else -> AgentTaskStatus.PENDING
            },
            note = item.detail,
            evidenceRef = item.evidenceRef,
        )
    },
)

/** 预览 3 步，超出时给「展开全部 N 步 / 收起步骤」（Nexo `WorkflowStepList(preview = true)`）。 */
@Composable
internal fun WorkflowStepList(
    plan: WorkflowPlanUi,
    preview: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var showAll by rememberSaveable(plan.revision, plan.title, plan.total) { mutableStateOf(false) }
    val visible = if (preview && !showAll) plan.steps.take(TASK_LIST_PREVIEW_STEPS) else plan.steps
    val colors = MiuixTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        visible.forEachIndexed { index, task ->
            key(task.id) {
                TaskRow(
                    task = task,
                    index = index,
                    showConnector = index < visible.lastIndex,
                    preview = preview,
                )
            }
        }
        if (preview && plan.total > TASK_LIST_PREVIEW_STEPS) {
            Text(
                text = if (showAll) {
                    stringResource(R.string.plan_collapse_steps)
                } else {
                    stringResource(R.string.plan_expand_all, plan.total)
                },
                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
                color = colors.primary,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAll = !showAll }
                    .padding(vertical = 6.dp),
            )
        }
    }
}

/** Nexo `StepProgress`：「已完成 X / Y 步」+ 5dp 进度条 + `progressBarRangeInfo` 语义。 */
@Composable
internal fun PlanStepProgress(plan: WorkflowPlanUi, modifier: Modifier = Modifier) {
    if (plan.total <= 0) return
    val colors = MiuixTheme.colorScheme
    val fraction = plan.done.toFloat() / plan.total.toFloat()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.plan_progress_steps, plan.done, plan.total),
            style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
            color = colors.onSurfaceVariantSummary,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape)
                .background(colors.primary.copy(alpha = 0.12f), CircleShape)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(colors.primary, CircleShape),
            )
        }
    }
}

/**
 * Nexo `WorkflowDecisionDialog`：标题「计划执行进度」+ 全量步骤（非预览）+ `PlanRiskSummary` + 关闭。
 */
@Composable
internal fun WorkflowDecisionDialog(
    plan: WorkflowPlanUi,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val chatBg = LocalAppearanceSettings.current.chatBackground
    val surface = resolveChatMessageCardSurface(chatBg, isDark) ?: colors.surface
    val border = resolveChatMessageCardBorder(chatBg, isDark)
    val shape = RoundedCornerShape(22.dp)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .clip(shape)
                .background(surface, shape)
                .border(0.5.dp, border, shape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.primary.copy(alpha = if (isDark) 0.20f else 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.MultiSelect),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = colors.primary,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.plan_dialog_title),
                        style = MiuixTheme.textStyles.title4.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val headerSub = stringResource(R.string.plan_status_steps, plan.total) + " · " +
                        if (plan.reviewOnly) stringResource(R.string.plan_status_review)
                        else stringResource(R.string.plan_progress_steps, plan.done, plan.total)
                    Text(
                        text = headerSub,
                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(colors.onSurface.copy(alpha = if (isDark) 0.12f else 0.06f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close1),
                        contentDescription = stringResource(R.string.plan_dialog_close),
                        modifier = Modifier.size(15.dp),
                        tint = colors.onSurfaceVariantSummary,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                plan.originalRequest?.takeIf { it.isNotBlank() }?.let { request ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.onSurface.copy(alpha = if (isDark) 0.06f else 0.035f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = plan.title.orEmpty().ifBlank { stringResource(R.string.plan_message_title) },
                            style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                            color = colors.onSurfaceVariantSummary,
                        )
                        Text(
                            text = request,
                            style = MiuixTheme.textStyles.body2.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            color = colors.onSurface,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                WorkflowStepList(plan = plan, preview = false)
                PlanRiskSummary(plan)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.primary, RoundedCornerShape(14.dp))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.plan_dialog_close),
                    style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onPrimary,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Nexo `PlanRiskSummary` 判定：
 * - proposal 里 `## 风险` 段落原文；
 * - 非 READ 效果步骤或标题命中「覆盖/删除/发送/上传/发布/外发/支付/转账」的步骤 → 涉及变更；
 * - 额外汇总：受阻步骤、未核验/缺回执步骤、`reversible == false` 不可逆步骤、依赖被受阻步骤卡住的步骤。
 */
@Composable
internal fun PlanRiskSummary(plan: WorkflowPlanUi, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val note = plan.proposal.orEmpty().substringAfter("## 风险", "").trim().trimStart('：', ':')
    val effects = plan.steps.filter { step ->
        val effect = step.effectClass?.trim()?.uppercase().orEmpty()
        (effect.isNotEmpty() && effect != "READ") ||
            Regex("覆盖|删除|发送|上传|发布|外发|支付|转账").containsMatchIn(step.title)
    }
    val blockedIds = plan.steps.filter { it.status == AgentTaskStatus.BLOCKED }.map { it.id }.toSet()
    val blocked = plan.blocked
    val unverified = plan.steps.count { step ->
        step.status == AgentTaskStatus.COMPLETED &&
            (step.verification.isNullOrBlank() || step.verification == WorkflowStore.DEFAULT_VERIFICATION) &&
            step.evidenceRef.isNullOrBlank()
    }
    val irreversible = plan.steps.count { it.reversible == false }
    val dependencyBlocked = plan.steps.count { step ->
        step.status != AgentTaskStatus.BLOCKED && step.dependsOn.any { it in blockedIds }
    }
    val effectsText = if (effects.isNotEmpty()) {
        stringResource(R.string.plan_risk_effects, effects.joinToString("、") { it.title })
    } else {
        null
    }
    val blockedText = if (blocked > 0) stringResource(R.string.plan_risk_blocked, blocked) else null
    val unverifiedText = if (unverified > 0) stringResource(R.string.plan_risk_unverified, unverified) else null
    val irreversibleText = if (irreversible > 0) stringResource(R.string.plan_risk_irreversible, irreversible) else null
    val dependencyText = if (dependencyBlocked > 0) stringResource(R.string.plan_risk_dependency, dependencyBlocked) else null
    val details = listOfNotNull(
        note.takeIf { it.isNotBlank() },
        effectsText,
        blockedText,
        unverifiedText,
        irreversibleText,
        dependencyText,
    )
    val risky = effects.isNotEmpty() || blocked > 0 || irreversible > 0 || dependencyBlocked > 0
    val tint = if (risky) Color(0xFFF59E0B) else colors.primary
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tint.copy(alpha = if (isDark) 0.14f else 0.08f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.plan_risk_title),
            style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
            color = tint,
            maxLines = 1,
        )
        Text(
            text = details.joinToString("\n").ifBlank { stringResource(R.string.plan_risk_fallback) },
            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
            color = colors.onSurface.copy(alpha = 0.88f),
        )
    }
}
