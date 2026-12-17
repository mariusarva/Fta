package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.mangi.eta.agent.approval.AgentPermissionMode
import io.github.mangi.eta.agent.approval.AgentRunMode
import io.github.mangi.eta.agent.approval.ApprovalSettings
import io.github.mangi.eta.agent.approval.RunModeSettings
import io.github.mangi.eta.agent.approval.TaskApprovalGrant
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 输入栏「运行与审批」胶囊：点开是一个分两组的设置面板。
 *
 * 样式参考 Nexo：运行模式四项、审批权限三档，每项带图标、标题、说明与选中勾。
 * 选中即写入 prefs 立即生效，不需要再进设置页。
 */
@Composable
internal fun RunAndApprovalChip(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showPanel by remember { mutableStateOf(false) }
    var runMode by remember { mutableStateOf(RunModeSettings.mode(context)) }
    var permissionMode by remember { mutableStateOf(ApprovalSettings.mode(context)) }
    // 订阅单一数据源：运行收尾 clear() 后勾选态自动复位（同 AgentToolsScreen）
    val taskGrant by TaskApprovalGrant.flow.collectAsStateWithLifecycle()

    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val ink = colors.onSurface

    // 与附件、运行键同口径：外层 36dp 命中区、内层 26dp 视觉圆，
    // 这样三颗左组键的左右留白都是 5dp，间距自然一致。
    Box(
        modifier = modifier.requiredSize(ChatInputControlHitSize),
        contentAlignment = Alignment.Center,
    ) {
        // 纯图标胶囊，材质与输入栏其余操作键一致（MIUIX 玻璃 / COUI 容器底）
        Box(
            modifier = Modifier
                .size(ChatInputControlVisualSize)
                .glassCapsule(
                    shape = GlassShape(ChatInputControlVisualSize / 2),
                    fallbackColor = chatInputControlSurface(),
                    borderColor = colors.outline.copy(alpha = 0.45f),
                )
                .clickable {
                    runMode = RunModeSettings.mode(context)
                    permissionMode = ApprovalSettings.mode(context)
                    showPanel = true
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (taskGrant) {
                    "🔓"
                } else {
                    when (permissionMode) {
                        AgentPermissionMode.FULL_ACCESS -> "⚡"
                        AgentPermissionMode.SMART_APPROVAL -> "🛡"
                        AgentPermissionMode.MANUAL_APPROVAL -> "✋"
                    }
                },
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 11.sp, lineHeight = 13.sp),
                color = ink,
            )
        }

        if (showPanel) {
            RunAndApprovalPanel(
                runMode = runMode,
                permissionMode = permissionMode,
                onPickRunMode = { mode ->
                    RunModeSettings.setMode(context, mode)
                    runMode = mode
                },
                onPickPermission = { mode ->
                    ApprovalSettings.setMode(context, mode)
                    permissionMode = mode
                },
                taskGrant = taskGrant,
                onToggleTaskGrant = { on ->
                    TaskApprovalGrant.set(on)
                },
                onDismiss = { showPanel = false },
            )
        }
    }
}

@Composable
private fun RunAndApprovalPanel(
    runMode: AgentRunMode,
    permissionMode: AgentPermissionMode,
    taskGrant: Boolean,
    onPickRunMode: (AgentRunMode) -> Unit,
    onPickPermission: (AgentPermissionMode) -> Unit,
    onToggleTaskGrant: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val ink = colors.onSurface
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(colors.surface)
                .padding(horizontal = 14.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "运行与审批",
                    style = MiuixTheme.textStyles.title4.copy(fontWeight = FontWeight.SemiBold),
                    color = ink,
                )
                Text(
                    text = "✕",
                    modifier = Modifier.clickable { onDismiss() }.padding(6.dp),
                    style = MiuixTheme.textStyles.title4,
                    color = ink.copy(alpha = 0.6f),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))

            GroupLabel("运行模式", colors.primary)
            AgentRunMode.entries.forEach { mode ->
                PanelItem(
                    emoji = when (mode) {
                        AgentRunMode.SIMPLE -> "💬"
                        AgentRunMode.NORMAL -> "✨"
                        AgentRunMode.PLAN -> "📋"
                        AgentRunMode.GOAL -> "🚩"
                    },
                    title = mode.label,
                    summary = mode.summary,
                    selected = mode == runMode,
                    onClick = { onPickRunMode(mode) },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            GroupLabel("审批权限", colors.primary)
            AgentPermissionMode.entries.forEach { mode ->
                PanelItem(
                    emoji = when (mode) {
                        AgentPermissionMode.FULL_ACCESS -> "⚡"
                        AgentPermissionMode.SMART_APPROVAL -> "🛡"
                        AgentPermissionMode.MANUAL_APPROVAL -> "✋"
                    },
                    title = mode.label,
                    summary = mode.summary,
                    selected = mode == permissionMode,
                    onClick = { onPickPermission(mode) },
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            GroupLabel("本次任务", colors.primary)
            PanelItem(
                emoji = if (taskGrant) "🔓" else "🔒",
                title = "本次任务允许",
                summary = if (taskGrant) {
                    "已开启：这一轮不再弹审批（硬红线仍拒绝），运行结束自动关闭"
                } else {
                    "开启后这一轮不打断，运行结束自动回到「${permissionMode.label}」"
                },
                selected = taskGrant,
                onClick = { onToggleTaskGrant(!taskGrant) },
            )
        }
    }
}

@Composable
private fun GroupLabel(text: String, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
        Text("•", style = MiuixTheme.textStyles.footnote1, color = accent)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
    }
}

@Composable
private fun PanelItem(
    emoji: String,
    title: String,
    summary: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val ink = colors.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(ink.copy(alpha = 0.07f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = emoji, style = MiuixTheme.textStyles.body2)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                color = ink,
            )
            Text(
                text = summary,
                style = MiuixTheme.textStyles.footnote2,
                color = ink.copy(alpha = 0.6f),
            )
        }
        if (selected) {
            Text("✓", style = MiuixTheme.textStyles.title4, color = colors.primary)
        }
    }
}
