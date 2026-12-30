package io.github.mangi.eta.ui.screens.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.agent.inspect.AppInspectConfig
import io.github.mangi.eta.agent.inspect.AppInspectTier
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.components.AgentRoundBudgetDialog
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.agent.model.AgentRoundBudget
import io.github.mangi.eta.agent.model.LocalToolProfile
import io.github.mangi.eta.agent.model.LocalToolProfileStore
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 应用运行时透视（app_inspect）的快捷开关：启用、标准/高级档位、高级风险确认。 */
@Composable
internal fun AppInspectQuickCard(
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
) {
    val prefs = Prefs.localAgentPreferences()
    var config by remember(prefs) {
        mutableStateOf(AppInspectConfig.fromPreferences(prefs))
    }
    fun persist(updated: AppInspectConfig) {
        val target = prefs ?: return
        if (AppInspectConfig.saveToPreferences(target, updated)) {
            config = updated
            runCatching { Prefs.reconcileAgentPreferences(EtaApp.serviceInstance) }
        }
    }
    Card(modifier = modifier.padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = "应用运行时透视（app_inspect）",
                style = MiuixTheme.textStyles.body2.copy(fontSize = 14.sp),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = "需 Root；默认关闭。标准档只读 View 树与列表；高级档开放对象下钻与内存实例检索。",
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
            )
            QuickRow(
                label = if (config.enabled) "已启用（点击关闭）" else "已关闭（点击启用）",
            ) { persist(config.copy(enabled = !config.enabled)) }
            QuickRow(
                label = "档位：" + if (config.effectiveTier == AppInspectTier.ADVANCED) "高级（已确认风险）" else "标准",
            ) {
                if (config.effectiveTier == AppInspectTier.ADVANCED) {
                    persist(config.copy(tier = AppInspectTier.STANDARD))
                } else {
                    persist(config.copy(tier = AppInspectTier.ADVANCED, advancedRiskAccepted = true))
                }
            }
            QuickRow(label = "打开应用透视设置（档位说明 / 豁免包名 / ART 自校准 / 环境自检）") {
                onOpenSettings()
            }
        }
    }
}

@Composable
private fun QuickRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2.copy(fontSize = 13.sp),
            color = MiuixTheme.colorScheme.primary,
        )
    }
}

/** 工具档位快捷切换：全能 / 开发 / 纯聊（全局默认档位）。 */
@Composable
internal fun LocalToolProfileQuickCard(modifier: Modifier = Modifier) {
    var profile by remember { mutableStateOf(LocalToolProfileStore.current()) }
    val label = when (profile) {
        LocalToolProfile.FULL -> "全能（全部工具）"
        LocalToolProfile.DEV -> "开发（文件/终端/网页/技能/子代理）"
        LocalToolProfile.CHAT -> "纯聊（不声明任何工具）"
    }
    Card(modifier = modifier.padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = "工具档位",
                style = MiuixTheme.textStyles.body2.copy(fontSize = 14.sp),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = "只影响发给模型的工具目录与系统提示，不改变工具执行能力。点击切换下一档。",
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
            )
            QuickRow(label = "当前：$label") {
                val next = when (profile) {
                    LocalToolProfile.FULL -> LocalToolProfile.DEV
                    LocalToolProfile.DEV -> LocalToolProfile.CHAT
                    LocalToolProfile.CHAT -> LocalToolProfile.FULL
                }
                LocalToolProfileStore.save(next)
                profile = next
            }
        }
    }
}

/** 循环守卫参数快捷设置：软提醒间隔 / 无进展轮数上限（0 = 关闭）。 */
@Composable
internal fun GuardSettingsQuickCard(modifier: Modifier = Modifier) {
    val prefs = Prefs.localAgentPreferences()
    var softInterval by remember(prefs) {
        mutableStateOf(prefs?.getString("agent_guard_soft_interval", null)?.toIntOrNull() ?: 20)
    }
    var noProgress by remember(prefs) {
        mutableStateOf(prefs?.getString("agent_guard_no_progress_limit", null)?.toIntOrNull() ?: 30)
    }
    val softTextPresets = listOf(
        "" to "默认",
        "\n\n[Runtime 提醒] 请尽快收敛，直接给出当前结论或下一步。" to "简短",
        "\n\n[Runtime 提醒] 已连续执行较多轮工具调用。请先梳理已完成与未完成项，判断是否已有足够信息作答；若仍需工具，请说明下一步计划。" to "详细",
    )
    var softText by remember(prefs) {
        mutableStateOf(prefs?.getString("agent_guard_soft_text", null).orEmpty())
    }
    var orchestrator by remember(prefs) {
        mutableStateOf(prefs?.getBoolean("agent_two_phase_orchestrator", false) == true)
    }
    var roundBudget by remember(prefs) { mutableStateOf(AgentRoundBudget.fromPreferences()) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    fun cycle(current: Int, steps: List<Int>): Int {
        val idx = steps.indexOf(current)
        return steps[(idx + 1) % steps.size]
    }
    Card(modifier = modifier.padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = "循环守卫",
                style = MiuixTheme.textStyles.body2.copy(fontSize = 14.sp),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = "默认不按总轮数暂停；选轮数预算后按上限暂停。连续失败/超时/重复调用或无进展达到上限仍会暂停。点击切换。",
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
            )
            QuickRow(label = if (softInterval <= 0) "软提醒：关闭" else "软提醒：每 $softInterval 轮") {
                val next = cycle(softInterval, listOf(10, 20, 30, 60, 0))
                softInterval = next
                prefs?.edit()?.putString("agent_guard_soft_interval", next.toString())?.apply()
            }
            QuickRow(label = if (noProgress <= 0) "无进展上限：关闭" else "无进展上限：$noProgress 轮") {
                val next = cycle(noProgress, listOf(15, 30, 45, 60, 0))
                noProgress = next
                prefs?.edit()?.putString("agent_guard_no_progress_limit", next.toString())?.apply()
            }
            val presetLabel = softTextPresets.firstOrNull { it.first == softText }?.second ?: "自定义"
            QuickRow(label = "软提醒文案：$presetLabel") {
                val idx = softTextPresets.indexOfFirst { it.first == softText }
                val next = softTextPresets[(idx + 1) % softTextPresets.size].first
                softText = next
                prefs?.edit()?.putString("agent_guard_soft_text", next)?.apply()
            }
            QuickRow(label = if (orchestrator) "双阶段编排：已开启（点击关闭）" else "双阶段编排：已关闭（点击开启）") {
                val next = !orchestrator
                orchestrator = next
                prefs?.edit()?.putBoolean("agent_two_phase_orchestrator", next)?.apply()
            }
            val budgetName = when (roundBudget.preset) {
                AgentRoundBudget.Preset.OFF -> "关闭（不限总轮数）"
                AgentRoundBudget.Preset.LIGHT -> "轻量"
                AgentRoundBudget.Preset.STANDARD -> "标准"
                AgentRoundBudget.Preset.HEAVY -> "重度"
                AgentRoundBudget.Preset.CUSTOM -> "自定义"
            }
            QuickRow(
                label = if (roundBudget.preset == AgentRoundBudget.Preset.OFF) "轮数预算：$budgetName"
                else "轮数预算：$budgetName（普通${roundBudget.effectiveNormalHardStop} / 执行${roundBudget.effectiveExecutorHardStop} / 派发${roundBudget.effectiveOrchestratorMaxCycles}）",
            ) {
                showBudgetDialog = true
            }
            if (showBudgetDialog) {
                AgentRoundBudgetDialog(
                    show = showBudgetDialog,
                    currentBudget = roundBudget,
                    backdrop = currentGlassOverlayBackdrop(),
                    onDismiss = { showBudgetDialog = false },
                    onSave = { updated ->
                        roundBudget = updated.sanitized()
                        AgentRoundBudget.saveToPreferences(roundBudget)
                        showBudgetDialog = false
                    },
                )
            }
            QuickRow(label = "恢复默认参数（20 轮 / 30 轮 / 默认文案 / 预算关闭）") {
                softInterval = 20
                noProgress = 30
                softText = ""
                roundBudget = AgentRoundBudget.DEFAULT
                AgentRoundBudget.saveToPreferences(roundBudget)
                prefs?.edit()
                    ?.putString("agent_guard_soft_interval", "20")
                    ?.putString("agent_guard_no_progress_limit", "30")
                    ?.putString("agent_guard_soft_text", "")
                    ?.apply()
            }
        }
    }
}
