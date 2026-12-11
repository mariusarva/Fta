package io.github.mangi.eta.ui.screens.magpie

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.components.coui.CouiScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup
import io.github.mangi.eta.ui.components.coui.CouiPreference
import io.github.mangi.eta.ui.components.coui.CouiPageBottomSpacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.agent.magpie.MagpieController
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import kotlinx.coroutines.launch

/** 每块多少行：分块渲染，既能滚动又不至于把整页一次性铺开。 */
private const val LOG_CHUNK_LINES = 25

private const val LOG_TAIL_LINES = 200

/**
 * Magpie 运行日志单独一页：分块懒加载、可刷新 / 复制 / 清空。
 * 主页面只留入口，不把日志正文放在设置列表里。
 */
@Composable
private fun MagpieLogScreenMiuix(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var text by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var round by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(round) {
        loading = true
        text = MagpieController.logs(LOG_TAIL_LINES)
        loading = false
    }

    val lines = remember(text) { text.lines().filter { it.isNotEmpty() } }
    val chunks = remember(lines) { lines.chunked(LOG_CHUNK_LINES) }

    MiuixScaffoldPage(title = "运行日志", onBack = onBack) {
        item(key = "log-head") {
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = "刷新",
                    summary = when {
                        loading -> "读取中…"
                        lines.isEmpty() -> "日志为空（服务可能还没启动过）"
                        else -> "最近 ${lines.size} 行 · 点一下重新读取"
                    },
                    onClick = { round += 1 },
                )
                EtaPreferenceDivider()
                EtaArrowPreference(
                    title = "复制全部",
                    summary = "把当前读取到的内容放进剪贴板",
                ) {
                    val manager = context.getSystemService(ClipboardManager::class.java)
                    manager?.setPrimaryClip(ClipData.newPlainText("magpie.log", text))
                    Toast.makeText(context, "已复制 ${lines.size} 行", Toast.LENGTH_SHORT).show()
                }
                EtaPreferenceDivider()
                EtaArrowPreference(
                    title = "清空日志",
                    summary = "调 magpie-log-clear.sh，只清 run/magpie.log",
                ) {
                    scope.launch {
                        val message = MagpieController.control(MagpieController.Action.ClearLog)
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        round += 1
                    }
                }
            }
        }

        if (chunks.isEmpty()) {
            item(key = "log-empty") {
                EtaPreferenceGroup {
                    EtaPreference(title = "没有内容", summary = if (loading) "读取中…" else "服务还没写过日志")
                }
            }
        } else {
            chunks.forEachIndexed { index, chunk ->
                item(key = "log-chunk-$index") {
                    EtaPreferenceGroup {
                        EtaPreference(
                            title = null,
                            summary = chunk.joinToString("\n"),
                        )
                    }
                }
            }
        }
    }
}

/** 入口：按外观主题切换 COUI / MIUIX。 */
@Composable
internal fun MagpieLogScreen(onBack: () -> Unit) {
    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> MagpieLogScreenCoui(onBack)
        AppearanceUiStyle.MIUIX -> MagpieLogScreenMiuix(onBack)
    }
}

@Composable
private fun MagpieLogScreenCoui(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var text by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var round by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(round) {
        loading = true
        text = MagpieController.logs(LOG_TAIL_LINES)
        loading = false
    }
    val lines = remember(text) { text.lines().filter { it.isNotEmpty() } }
    val chunks = remember(lines) { lines.chunked(LOG_CHUNK_LINES) }
    CouiScaffoldPage(title = "运行日志", onBack = onBack) {
        CouiPreferenceGroup {
            item {
                CouiPreference(title = "刷新", summary = if (loading) "读取中…" else "最近 ${lines.size} 行 · 点一下重新读取", onClick = { round += 1 })
            }
            item {
                CouiPreference(title = "复制全部", summary = "把当前内容放进剪贴板", onClick = {
                    context.getSystemService(android.content.ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("magpie.log", text))
                    Toast.makeText(context, "已复制 ${lines.size} 行", Toast.LENGTH_SHORT).show()
                })
            }
            item {
                CouiPreference(title = "清空日志", summary = "调 magpie-log-clear.sh", onClick = {
                    scope.launch {
                        val message = MagpieController.control(MagpieController.Action.ClearLog)
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        round += 1
                    }
                })
            }
        }
        if (chunks.isEmpty()) {
            CouiPreferenceGroup {
                item { CouiPreference(title = "没有内容", summary = if (loading) "读取中…" else "服务还没写过日志", showChevron = false) }
            }
        } else {
            chunks.forEachIndexed { index, chunk ->
                CouiPreferenceGroup(title = "第 ${index + 1} 段") {
                    item { CouiPreference(title = "日志内容", summary = chunk.joinToString("\n"), showChevron = false) }
                }
            }
        }
        CouiPageBottomSpacer()
    }
}
