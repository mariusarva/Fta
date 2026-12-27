package io.github.mangi.eta.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.chat.shell.resolveChatMessageCardBorder
import io.github.mangi.eta.ui.components.chat.shell.resolveChatMessageCardSurface
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.CollapseList
import top.yukonga.miuix.kmp.icon.symbol.MultiSelect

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
 * 输入框上方的实时任务清单（eta-flat 同款折叠卡片）：
 * 折叠时单行「x/y · 当前步骤」+ 迷你进度条 + 旋转箭头；展开显示全部步骤（最多 220dp 滚动）。
 */
@Composable
internal fun TaskProgressBar(
    conversationId: String,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
) {
    val all by AgentTaskListStore.all.collectAsState()
    // 只认本会话；不再回落到「唯一一份清单」，否则切会话时会看到上一条会话的残留清单。
    // 数据本体在 files/workflow/<scopeId>.json：首次组合 / 切会话时从磁盘补齐一次。
    val storeKey = AgentTaskListStore.scopeKey(conversationId)
    val appContext = LocalContext.current
    LaunchedEffect(storeKey) { AgentTaskListStore.refresh(appContext, conversationId) }
    val tasks = all[storeKey].orEmpty()
    if (tasks.isEmpty()) return
    val completed = tasks.count { it.status == AgentTaskStatus.COMPLETED }
    val blockedCount = tasks.count { it.status == AgentTaskStatus.BLOCKED }
    val total = tasks.size
    val header = taskListHeaderState(completed, total, sessionRunning = isStreaming, blockedCount = blockedCount)
    val fraction = header.progressFraction
    val current = tasks.firstOrNull { it.status == AgentTaskStatus.IN_PROGRESS }
        ?: tasks.firstOrNull { it.status == AgentTaskStatus.PENDING }
    val allDone = header.isDone
    val colors = MiuixTheme.colorScheme
    // 展开 / 折叠（compact）/ 关闭（dismissed）都按会话持久记住：切会话、杀进程重进仍保留。
    val savedUiState = remember(conversationId) { Prefs.taskListUiState(conversationId) }
    var expanded by remember(conversationId) { mutableStateOf(savedUiState.expanded) }
    // 全完成后 4 秒收成一行小胶囊：不占地方，但一点就回来
    var compact by remember(conversationId) { mutableStateOf(savedUiState.compact) }
    // 用户点 ✕ 才彻底隐藏；隐藏后留一颗还原入口，数据一直在 store 里
    var dismissed by remember(conversationId) { mutableStateOf(savedUiState.dismissed) }
    // 展开区默认只铺前 3 步，超出时给「展开全部 N 步 / 收起步骤」
    var showAll by rememberSaveable(conversationId) { mutableStateOf(false) }

    LaunchedEffect(expanded, compact, dismissed, conversationId) {
        Prefs.setTaskListUiState(conversationId, expanded, compact, dismissed)
    }

    LaunchedEffect(allDone, expanded, compact, dismissed, tasks.size) {
        // 新任务开始时不再清掉用户记住的「关闭」与「折叠」：
        // 关掉要记住，折叠也要记住；只有运行中且没被用户关掉时，才退出完成态的 4 秒收拢。
        if (allDone && !expanded && !compact && !dismissed) {
            delay(4_000)
            compact = true
        }
    }

    if (dismissed) {
        TaskListRestoreChip(
            modifier = modifier,
            onRestore = {
                dismissed = false
                compact = true
            },
        )
        return
    }
    if (compact) {
        TaskListCompactPill(
            completed = completed,
            total = total,
            modifier = modifier,
            onClick = {
                compact = false
                expanded = true
            },
        )
        return
    }

    val arrow by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "task_arrow",
    )
    val progressColor = if (allDone) StatusSuccess else colors.primary
    val shape = RoundedCornerShape(18.dp)
    val (cardBg, cardBorderColor) = rememberTaskCardSurface()
    val cardShadowAlpha = 0.10f * (0.4f + 0.6f * cardBg.alpha.coerceIn(0f, 1f))
    val runningLabel = stringResource(R.string.task_list_status_running, completed, total)
    val completedLabel = stringResource(R.string.task_list_status_completed)
    val blockedSuffix = if (blockedCount > 0) {
        stringResource(R.string.task_list_blocked_suffix, blockedCount)
    } else {
        ""
    }
    val summary = buildString {
        if (header.isRunning) {
            append(runningLabel)
            current?.title?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        } else {
            append("$completed/$total")
            val title = current?.title ?: if (allDone) completedLabel else null
            if (!title.isNullOrBlank()) append(" · ").append(title)
        }
        if (blockedSuffix.isNotBlank()) append(blockedSuffix)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .shadow(4.dp, shape, clip = false, ambientColor = colors.onSurface.copy(alpha = cardShadowAlpha), spotColor = colors.onSurface.copy(alpha = cardShadowAlpha))
            .clip(shape)
            .background(cardBg, shape)
            .border(0.5.dp, cardBorderColor, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.MultiSelect),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = progressColor,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = summary,
                style = MiuixTheme.textStyles.body2.copy(fontSize = 13.sp),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.onSurface.copy(alpha = 0.10f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(progressColor),
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .clickable { dismissed = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close1),
                    contentDescription = stringResource(R.string.task_list_dismiss),
                    modifier = Modifier.size(13.dp),
                    tint = colors.onSurfaceVariantSummary,
                )
            }
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.CollapseList),
                contentDescription = stringResource(if (expanded) R.string.task_list_collapse else R.string.task_list_expand),
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = arrow },
                tint = colors.onSurfaceVariantSummary,
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(colors.outline.copy(alpha = 0.30f)),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val visibleTasks = if (showAll || tasks.size <= TASK_LIST_PREVIEW_STEPS) tasks else tasks.take(TASK_LIST_PREVIEW_STEPS)
                    visibleTasks.forEachIndexed { index, task ->
                        key(task.id) { TaskRow(task, index, index < visibleTasks.lastIndex) }
                    }
                    if (tasks.size > TASK_LIST_PREVIEW_STEPS) {
                        Text(
                            text = if (showAll) {
                                stringResource(R.string.task_list_collapse_steps)
                            } else {
                                stringResource(R.string.task_list_expand_all, tasks.size)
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
        }
    }
}

@Composable
private fun TaskRow(task: AgentTaskItem, index: Int, showConnector: Boolean) {
    val colors = MiuixTheme.colorScheme
    // StatusError 是 @Composable getter，先取值再进分支，避免在非组合上下文里读。
    val errorColor = StatusError
    var expanded by remember(task.id) { mutableStateOf(false) }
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
                .height(IntrinsicSize.Min)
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
private const val TASK_LIST_PREVIEW_STEPS = 3

/** 完成态收起后的迷你胶囊：只留「3/3」和清单图标，点一下回到完整清单。 */
@Composable
private fun TaskListCompactPill(
    completed: Int,
    total: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val (pillBg, pillBorder) = rememberTaskCardSurface()
    val pillShape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Row(
            modifier = Modifier
                .height(28.dp)
                .clip(pillShape)
                .background(pillBg, pillShape)
                .border(0.5.dp, pillBorder, pillShape)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.MultiSelect),
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = StatusSuccess,
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "$completed/$total",
                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
    }
}

/** 用户隐藏清单后的还原入口：一颗 26dp 的小圆钮，点一下把清单叫回来。 */
@Composable
private fun TaskListRestoreChip(
    modifier: Modifier = Modifier,
    onRestore: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val (pillBg, pillBorder) = rememberTaskCardSurface()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(pillBg, CircleShape)
                .border(0.5.dp, pillBorder, CircleShape)
                .clickable(onClick = onRestore),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.MultiSelect),
                contentDescription = stringResource(R.string.task_list_expand),
                modifier = Modifier.size(14.dp),
                tint = colors.onSurfaceVariantSummary,
            )
        }
    }
}


/**
 * 任务卡片底板：与消息气泡共用同一套「底包不透明」——
 * 自定义聊天背景 + 半透明卡片时返回带 cardAlpha 的底板与配套描边；
 * 无背景 / 无底板 / 纯色卡片时回退原本的主题表面色。
 */
@Composable
private fun rememberTaskCardSurface(): Pair<Color, Color> {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val chatBg = LocalAppearanceSettings.current.chatBackground
    val surface = resolveChatMessageCardSurface(chatBg, isDark)
    return if (surface != null) {
        surface to resolveChatMessageCardBorder(chatBg, isDark)
    } else {
        colors.surface to colors.outline.copy(alpha = 0.35f)
    }
}
