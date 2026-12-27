package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.tool.AgentTaskItem
import io.github.mangi.eta.agent.tool.AgentTaskListStore
import io.github.mangi.eta.agent.tool.AgentTaskStatus
import io.github.mangi.eta.agent.workflow.WorkflowStore
import io.github.mangi.eta.ui.components.chat.WorkflowDecisionDialog
import io.github.mangi.eta.ui.components.chat.WorkflowPlanUi
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.chat.shell.resolveChatMessageCardBorder
import io.github.mangi.eta.ui.components.chat.shell.resolveChatMessageCardSurface
import io.github.mangi.eta.ui.components.chat.toPlanUi
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.MultiSelect
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 任务卡片标题与进度条的展示态：完成态必须同时满足「条目全完成」与「会话已停」。 */
internal data class TaskListHeaderState(
    val completed: Int,
    val total: Int,
    val progressFraction: Float,
    val isDone: Boolean,
    val isRunning: Boolean,
    /** 受阻（blocked）步骤数：>0 时卡片不算完成。 */
    val blocked: Int = 0,
)

internal fun taskListHeaderState(
    completedCount: Int,
    total: Int,
    sessionRunning: Boolean,
    blockedCount: Int = 0,
): TaskListHeaderState {
    val safeTotal = total.coerceAtLeast(0)
    val completed = completedCount.coerceIn(0, safeTotal)
    val blocked = blockedCount.coerceIn(0, safeTotal)
    val hasTasks = safeTotal > 0
    val done = !sessionRunning && hasTasks && completed == safeTotal && blocked == 0
    val running = sessionRunning && hasTasks
    val fraction = when {
        !hasTasks -> 0f
        // 会话还在跑：即便条目全绿也不满格，避免「满绿 + 正在回复」同屏。
        running -> minOf(completed, safeTotal - 1).toFloat() / safeTotal.toFloat()
        else -> completed.toFloat() / safeTotal.toFloat()
    }.coerceIn(0f, 1f)
    return TaskListHeaderState(completed, safeTotal, fraction, done, running, blocked)
}

/**
 * 输入框上方的计划 dock（照 Nexo `PendingActionBar` / `WorkflowStatusCard`）：
 * 48dp 圆角条，左侧 30dp 图标块 + 单行摘要「计划执行中 (done/total)」+ 右侧「暂停 / 继续」，
 * 点整条打开 [WorkflowDecisionDialog]。
 *
 * Fta 自有交互（✕ dismiss、完成 4 秒收拢药丸、26dp 还原钮、Prefs 持久化三布尔）已全部移除。
 */
@Composable
internal fun TaskProgressBar(
    conversationId: String,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
    isRunPaused: Boolean = false,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
) {
    val all by AgentTaskListStore.all.collectAsState()
    val storeKey = AgentTaskListStore.scopeKey(conversationId)
    val appContext = LocalContext.current
    LaunchedEffect(storeKey) { AgentTaskListStore.refresh(appContext, conversationId) }
    val tasks = all[storeKey].orEmpty()
    if (tasks.isEmpty()) return
    val staleRun = remember(isStreaming, storeKey, tasks) {
        if (!isStreaming) {
            false
        } else {
            val run = runCatching { WorkflowStore.snapshot(appContext, storeKey) }.getOrNull()?.executionRunId
            !run.isNullOrBlank() && run != WorkflowStore.currentRunId(storeKey)
        }
    }
    if (staleRun) return
    val stored = remember(storeKey, tasks) {
        runCatching { WorkflowStore.snapshot(appContext, storeKey) }.getOrNull()
    }
    val plan: WorkflowPlanUi = remember(tasks, stored) {
        stored?.takeIf { it.steps.isNotEmpty() || it.reviewOnly }?.toPlanUi()
            ?: WorkflowPlanUi(title = null, steps = tasks)
    }
    val completed = plan.done
    val total = plan.total
    val allDone = plan.allDone && !isStreaming
    val paused = isStreaming && isRunPaused
    val summary = when {
        allDone -> stringResource(R.string.plan_status_done) + " ($completed/$total)"
        paused -> stringResource(R.string.plan_paused_dock, completed, total)
        else -> stringResource(R.string.plan_running_dock, completed, total)
    }
    val actionLabel = when {
        paused -> stringResource(R.string.plan_action_resume)
        isStreaming -> stringResource(R.string.plan_action_pause)
        else -> null
    }
    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val chatBg = LocalAppearanceSettings.current.chatBackground
    val cardBg = resolveChatMessageCardSurface(chatBg, isDark) ?: colors.surface
    val cardBorderColor = resolveChatMessageCardBorder(chatBg, isDark)
    val shape = RoundedCornerShape(18.dp)
    val cardShadowAlpha = 0.10f * (0.4f + 0.6f * cardBg.alpha.coerceIn(0f, 1f))
    val accent = if (allDone) StatusSuccess else colors.primary
    val collapsedNow = collapsed && allDone
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var collapsed by rememberSaveable(storeKey) { mutableStateOf(false) }

    Row(
        modifier = modifier
            .then(if (collapsedNow) Modifier else Modifier.fillMaxWidth())
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .shadow(4.dp, shape, clip = false, ambientColor = colors.onSurface.copy(alpha = cardShadowAlpha), spotColor = colors.onSurface.copy(alpha = cardShadowAlpha))
            .clip(shape)
            .background(cardBg, shape)
            .border(0.5.dp, cardBorderColor, shape)
            .heightIn(min = 48.dp)
            .clickable { if (collapsedNow) collapsed = false else showDialog = true }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = if (isDark) 0.20f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.MultiSelect),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = accent,
            )
        }
        if (!collapsedNow) {
            Text(
                text = summary,
                style = MiuixTheme.textStyles.body2.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (actionLabel != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (isDark) 0.22f else 0.12f), CircleShape)
                    .clickable {
                        if (paused) onResume() else onPause()
                    }
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel,
                    style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = accent,
                    maxLines = 1,
                )
            }
        } else if (allDone) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (isDark) 0.22f else 0.12f), CircleShape)
                    .clickable { collapsed = !collapsed }
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(if (collapsedNow) R.string.plan_action_expand else R.string.plan_action_collapse),
                    style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = accent,
                    maxLines = 1,
                )
            }
        }
    }

    if (showDialog) {
        WorkflowDecisionDialog(plan = plan, onDismiss = { showDialog = false })
    }
}

/**
 * 单个任务步骤行：时间线卡与决策弹窗共用，保证两处视觉完全一致。
 * 24dp 圆底 + DONE 打钩 / 其余序号 + 1dp 连接线 + 标题 Medium + 状态副行 + 展开 description / 依赖 / 核验。
 */
@Composable
internal fun TaskRow(
    task: AgentTaskItem,
    index: Int,
    showConnector: Boolean,
    preview: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    // StatusError 是 @Composable getter，先取值再进分支，避免在非组合上下文里读。
    val errorColor = StatusError
    var expanded by rememberSaveable(task.id, preview) { mutableStateOf(!preview) }
    val blocked = task.status == AgentTaskStatus.BLOCKED
    val verification = task.verification?.takeIf {
        it.isNotBlank() && it != WorkflowStore.DEFAULT_VERIFICATION
    }
    val hasDetails = !task.description.isNullOrBlank() ||
        !task.note.isNullOrBlank() ||
        task.dependsOn.isNotEmpty() ||
        verification != null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = hasDetails) { expanded = !expanded },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(vertical = 5.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val statusColor = when (task.status) {
                AgentTaskStatus.COMPLETED -> StatusSuccess
                AgentTaskStatus.IN_PROGRESS -> colors.primary
                AgentTaskStatus.BLOCKED -> errorColor
                AgentTaskStatus.PENDING -> colors.onSurface.copy(alpha = 0.18f)
            }
            Column(
                modifier = Modifier.padding(top = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (task.status == AgentTaskStatus.COMPLETED) {
                        Text(
                            text = "✓",
                            color = StatusSuccess,
                            style = MiuixTheme.textStyles.footnote2.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                        )
                    } else {
                        Text(
                            text = (index + 1).toString(),
                            color = statusColor,
                            style = MiuixTheme.textStyles.footnote2.copy(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                        )
                    }
                }
                if (showConnector) {
                    Box(
                        modifier = Modifier
                            .padding(top = 3.dp)
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(statusColor.copy(alpha = 0.18f)),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = when (task.status) {
                        AgentTaskStatus.PENDING -> colors.onSurfaceVariantSummary
                        AgentTaskStatus.BLOCKED -> errorColor
                        else -> colors.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (blocked) {
                    Text(
                        text = stringResource(R.string.task_list_status_blocked),
                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp),
                        color = errorColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (task.status == AgentTaskStatus.IN_PROGRESS) {
                    Text(
                        text = stringResource(R.string.task_list_step_running),
                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp),
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (expanded) {
            Column(
                modifier = Modifier.padding(start = 32.dp, bottom = 3.dp, end = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                task.description?.takeIf { it.isNotBlank() }?.let { description ->
                    Text(
                        text = description,
                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp),
                        color = colors.onSurfaceVariantActions,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                task.note?.takeIf { it.isNotBlank() }?.let { note ->
                    Text(
                        text = note,
                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp),
                        color = colors.onSurfaceVariantActions,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (task.dependsOn.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.task_list_depends_on, task.dependsOn.joinToString(", ")),
                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp),
                        color = colors.onSurfaceVariantActions,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                verification?.let { value ->
                    Text(
                        text = stringResource(R.string.task_list_verification, value),
                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp),
                        color = colors.onSurfaceVariantActions,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 展开区默认只铺前 3 步（Nexo 口径），其余收在「展开全部 N 步」后面。 */
internal const val TASK_LIST_PREVIEW_STEPS = 3
