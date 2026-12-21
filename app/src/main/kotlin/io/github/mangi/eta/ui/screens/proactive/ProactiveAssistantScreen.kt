package io.github.mangi.eta.ui.screens.proactive

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.proactive.ProactiveAssistant
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.Schedule

private fun fmtMinutes(total: Int): String = "%02d:%02d".format(total / 60, total % 60)
private fun parseMinutes(text: String): Int? {
    val m = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(text.trim()) ?: return null
    val h = m.groupValues[1].toIntOrNull() ?: return null
    val min = m.groupValues[2].toIntOrNull() ?: return null
    if (h !in 0..23 || min !in 0..59) return null
    return h * 60 + min
}

@Composable
internal fun ProactiveAssistantScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var nonce by remember { mutableIntStateOf(0) }
    val settings = remember(nonce) { ProactiveAssistant.loadSettings(context) }
    val proposals = remember(nonce) { ProactiveAssistant.loadProposals(context) }
    val accessGranted = remember(nonce) { ProactiveAssistant.notificationAccessGranted(context) }
    var showTimeDialog by remember { mutableStateOf(false) }
    var showDndDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val timeState = remember(showTimeDialog) { TextFieldState(fmtMinutes(settings.digestHour * 60 + settings.digestMinute)) }
    val dndState = remember(showDndDialog) { TextFieldState("${fmtMinutes(settings.dndStartMinutes)}-${fmtMinutes(settings.dndEndMinutes)}") }

    fun save(updated: io.github.mangi.eta.agent.proactive.ProactiveSettings) {
        ProactiveAssistant.saveSettings(context, updated)
        ProactiveAssistant.refreshSchedule(context)
        nonce++
    }

    MiuixScaffoldPage(title = "主动助手", onBack = onBack) {
        item(key = "proactive_title") { EtaPreferenceGroupTitle("主动摘要与提案") }
        item(key = "proactive_settings") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = "启用主动助手",
                    summary = if (settings.enabled) "已开启 · 每天 ${fmtMinutes(settings.digestHour * 60 + settings.digestMinute)} 生成摘要" else "已关闭",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Notifications), tint = if (settings.enabled) EtaPreferenceColors.Green else EtaPreferenceColors.Orange) },
                    onClick = { save(settings.copy(enabled = !settings.enabled)) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = "每日摘要时间",
                    summary = fmtMinutes(settings.digestHour * 60 + settings.digestMinute),
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Schedule), tint = EtaPreferenceColors.Blue) },
                    onClick = { showTimeDialog = true },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = "免打扰时段",
                    summary = "${fmtMinutes(settings.dndStartMinutes)} - ${fmtMinutes(settings.dndEndMinutes)}（此时段只存摘要不推送）",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Prohibit), tint = EtaPreferenceColors.Yellow) },
                    onClick = { showDndDialog = true },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = "通知访问权限",
                    summary = if (accessGranted) "已授权（读取近期通知用于分类摘要）" else "未授权，点击前往系统设置开启",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Notifications), tint = if (accessGranted) EtaPreferenceColors.Green else EtaPreferenceColors.Orange) },
                    onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = "LLM 润色摘要（可选）",
                    summary = if (settings.llmSummaryEnabled) "已开启：摘要与通知要点会发给当前模型润色，消耗 Token；失败回退本地规则" else "已关闭：仅使用本地规则生成摘要",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Ai), tint = if (settings.llmSummaryEnabled) EtaPreferenceColors.Green else EtaPreferenceColors.Orange) },
                    onClick = { save(settings.copy(llmSummaryEnabled = !settings.llmSummaryEnabled)) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = if (busy) "正在生成摘要…" else "立即生成摘要",
                    summary = "读取近期通知与今日日程，生成摘要并写入提案收件箱",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Play), tint = EtaPreferenceColors.Green) },
                    onClick = {
                        if (!busy) {
                            busy = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { ProactiveAssistant.buildDigest(context) }
                                busy = false
                                nonce++
                                Toast.makeText(context, "已生成：通知 ${result.notificationCount} 条 / 日程 ${result.eventCount} 项 / 提案 ${result.proposals.size} 条", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                )
            }
        }
        if (settings.lastDigestText.isNotBlank()) {
            item(key = "proactive_digest_title") { EtaPreferenceGroupTitle("最近摘要") }
            item(key = "proactive_digest") {
                Text(
                    text = settings.lastDigestText,
                    style = MiuixTheme.textStyles.footnote1,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
        item(key = "proactive_props_title") { EtaPreferenceGroupTitle("提案收件箱（${proposals.size}）") }
        if (proposals.isEmpty()) {
            item(key = "proactive_props_empty") {
                Text(
                    text = "暂无提案。生成摘要后，重要通知、即将开始的日程、重复通知会进入这里。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        } else {
            item(key = "proactive_props") {
                EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                    proposals.forEachIndexed { index, p ->
                        if (index > 0) EtaPreferenceDivider(hasLeading = true)
                        EtaArrowPreference(
                            title = p.title,
                            summary = "${p.detail} · 点击忽略",
                            startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Ai), tint = EtaPreferenceColors.Blue) },
                            onClick = {
                                ProactiveAssistant.removeProposal(context, p.id)
                                Toast.makeText(context, "已忽略提案", Toast.LENGTH_SHORT).show()
                                nonce++
                            },
                        )
                    }
                }
            }
        }
    }

    val backdrop = currentGlassOverlayBackdrop()
    if (showTimeDialog) {
        GlassDialog(
            show = true,
            backdrop = backdrop,
            title = "每日摘要时间",
            summary = "24 小时制 HH:mm，例如 08:30",
            onDismissRequest = { showTimeDialog = false },
        ) {
            Column {
                GlassTextField(state = timeState, lineLimits = TextFieldLineLimits.SingleLine, label = "时间 HH:mm", modifier = Modifier.fillMaxWidth())
                DialogActions(
                    confirmText = "保存",
                    onCancel = { showTimeDialog = false },
                    onConfirm = {
                        val mins = parseMinutes(timeState.text.toString())
                        if (mins == null) {
                            Toast.makeText(context, "格式应为 HH:mm", Toast.LENGTH_SHORT).show()
                            return@DialogActions
                        }
                        save(settings.copy(digestHour = mins / 60, digestMinute = mins % 60))
                        showTimeDialog = false
                    },
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
    if (showDndDialog) {
        GlassDialog(
            show = true,
            backdrop = backdrop,
            title = "免打扰时段",
            summary = "格式 HH:mm-HH:mm，例如 23:00-07:00；起止相同表示关闭免打扰",
            onDismissRequest = { showDndDialog = false },
        ) {
            Column {
                GlassTextField(state = dndState, lineLimits = TextFieldLineLimits.SingleLine, label = "时段 HH:mm-HH:mm", modifier = Modifier.fillMaxWidth())
                DialogActions(
                    confirmText = "保存",
                    onCancel = { showDndDialog = false },
                    onConfirm = {
                        val parts = dndState.text.toString().trim().split("-")
                        val start = parts.getOrNull(0)?.let(::parseMinutes)
                        val end = parts.getOrNull(1)?.let(::parseMinutes)
                        if (start == null || end == null) {
                            Toast.makeText(context, "格式应为 HH:mm-HH:mm", Toast.LENGTH_SHORT).show()
                            return@DialogActions
                        }
                        save(settings.copy(dndStartMinutes = start, dndEndMinutes = end))
                        showDndDialog = false
                    },
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
}
