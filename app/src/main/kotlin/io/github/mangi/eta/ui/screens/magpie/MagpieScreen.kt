package io.github.mangi.eta.ui.screens.magpie

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.agent.magpie.MagpieController
import io.github.mangi.eta.agent.magpie.MagpieInstaller
import io.github.mangi.eta.agent.magpie.MagpiePlugins
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import kotlinx.coroutines.launch

/** 模块发布页：不想用 App 模式在线装时的手动路径。 */
private const val MODULE_RELEASES_URL = "https://github.com/mariusarva/magpie/releases"

/**
 * Magpie AI 网关（KernelSU / Magisk 模块 / App 模式）控制面。
 *
 * App 模式：在线下载模块 ZIP → 解压改写 → 装到 `/data/local/tmp/eta-magpie`，不写 `/data/adb/modules`。
 * 两种形态可并存：App 实例监听 3445/3440，模块实例监听 3425/3430，各自启停互不误杀。
 */
@Composable
internal fun MagpieScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var status by remember { mutableStateOf<MagpieController.Status?>(null) }
    var logs by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<MagpieInstaller.Progress?>(null) }
    var plugins by remember { mutableStateOf<MagpiePlugins.Snapshot?>(null) }
    var pluginBusy by remember { mutableStateOf("") }
    var pluginLog by remember { mutableStateOf("") }
    var round by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(round) {
        status = MagpieController.status()
        logs = MagpieController.logs(60)
        plugins = MagpiePlugins.snapshot(checkRemote = false)
    }

    fun perform(action: MagpieController.Action, label: String) {
        if (busy != null) return
        busy = label
        scope.launch {
            val message = MagpieController.control(action)
            busy = null
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            round += 1
        }
    }

    fun install() {
        if (busy != null) return
        busy = "在线安装"
        var lastPercent = -1
        scope.launch {
            val result = MagpieInstaller.install(context) { p ->
                // 回调在 IO 线程，切回组合作用域更新状态；按百分比节流，避免每 64 KB 刷一次
                if (p.phase != MagpieInstaller.Phase.Downloading || p.percent != lastPercent) {
                    lastPercent = p.percent
                    scope.launch { progress = p }
                }
            }
            progress = null
            busy = null
            Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
            round += 1
        }
    }

    fun checkPluginUpdates() {
        if (pluginBusy.isNotEmpty()) return
        pluginBusy = "检查更新"
        scope.launch {
            val snapshot = MagpiePlugins.snapshot(checkRemote = true)
            plugins = snapshot
            pluginBusy = ""
            val message = when {
                snapshot.error != null -> snapshot.error
                snapshot.updatable > 0 -> "有 ${snapshot.updatable} 个插件可更新"
                else -> "插件都是最新"
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    fun updatePlugins() {
        if (pluginBusy.isNotEmpty()) return
        pluginBusy = "更新插件"
        scope.launch {
            val message = MagpiePlugins.startUpdateAll()
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            // 后台跑，先抓两次日志，其余靠「刷新更新日志」手动拉
            pluginLog = MagpiePlugins.updateLogTail(40)
            pluginBusy = ""
        }
    }

    fun uninstall() {
        if (busy != null) return
        busy = "卸载"
        scope.launch {
            val result = MagpieInstaller.uninstall()
            busy = null
            Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
            round += 1
        }
    }

    MiuixScaffoldPage(title = "Magpie 网关", onBack = onBack) {
        item(key = "magpie-head") {
            val current = status
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = when {
                        current == null -> "正在读取…"
                        !current.installed -> "● 未安装"
                        current.error != null -> "● 状态读取异常"
                        current.running -> "✔ 运行中"
                        current.userStopped -> "● 已手动停止"
                        else -> "✘ 未运行"
                    },
                    summary = when {
                        busy != null -> "正在$busy…" + (progress?.let { p ->
                            when (p.phase) {
                                MagpieInstaller.Phase.Downloading ->
                                    " ${p.percent}% · ${p.bytes / 1048576} / ${p.total / 1048576} MB"
                                else -> " ${p.message}"
                            }
                        } ?: "")
                        current == null -> "读取安装状态"
                        !current.installed ->
                            "本页可在线安装（App 模式，装到 ${MagpieInstaller.ROOT}，不写 /data/adb/modules）；也可以到 Releases 下载 ZIP 用 KSU/Magisk 安装"
                        current.error != null -> current.error
                        current.running ->
                            "v${current.version} · pid ${current.pid} · ${current.mem} · 已运行 ${current.uptime}"
                        current.userStopped -> "服务被手动停止过，点「启动」恢复"
                        else -> "已安装但没有进程在跑，点「启动」拉起"
                    },
                    onClick = { round += 1 },
                )
            }
        }

        item(key = "magpie-install-head") {
            EtaPreferenceGroup {
                EtaPreference(
                    title = "App 模式（在线安装）",
                    summary = "装到 /data/local/tmp/eta-magpie，不需要模块框架；与 KSU 模块互不干扰",
                )
            }
        }
        item(key = "magpie-install") {
            val current = status
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = when {
                        current?.appMode == true -> "重新安装 / 更新"
                        else -> "在线安装"
                    },
                    summary = if (busy == "在线安装") {
                        progress?.let { p ->
                            if (p.phase == MagpieInstaller.Phase.Downloading) {
                                "下载 ${p.percent}% · ${p.bytes / 1048576} / ${p.total / 1048576} MB"
                            } else {
                                p.message
                            }
                        } ?: "准备中…"
                    } else {
                        "下载约 78 MB 的模块包（本体 85 MB + Bun 83 MB 解压后）"
                    },
                ) { install() }
                if (current?.appMode == true) {
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "卸载 App 模式",
                        summary = "停服务并删除 ${MagpieInstaller.ROOT}；KSU 模块不受影响",
                    ) { uninstall() }
                }
                EtaPreferenceDivider()
                EtaArrowPreference(
                    title = "模块发布页",
                    summary = "手动下载 ZIP 给 KSU / Magisk 用",
                ) { openUrl(context, MODULE_RELEASES_URL) }
            }
        }

        val installed = status?.installed == true
        if (installed) {
            item(key = "magpie-actions-head") {
                EtaPreferenceGroup {
                    EtaPreference(
                        title = "启停",
                        summary = if (status?.appMode == true) {
                            "App 模式：跑 ${MagpieInstaller.ROOT} 下的脚本，日志在 ${MagpieInstaller.ROOT}/run"
                        } else {
                            "模块模式：跑 /data/adb/modules/magpie 下的脚本"
                        },
                    )
                }
            }
            item(key = "magpie-actions") {
                EtaPreferenceGroup {
                    EtaArrowPreference(title = "启动服务", summary = "sh scripts/magpie.service start") {
                        perform(MagpieController.Action.Start, "启动")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "停止服务", summary = "只停当前形态的实例，另一个形态的进程不受影响") {
                        perform(MagpieController.Action.Stop, "停止")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "重启服务", summary = "改过 magpie.config 后用这个生效") {
                        perform(MagpieController.Action.Restart, "重启")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "清空日志", summary = "只删运行日志内容") {
                        perform(MagpieController.Action.ClearLog, "清空日志")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "刷新状态", summary = "重跑 status.sh 更新状态文件") {
                        perform(MagpieController.Action.Refresh, "刷新状态")
                    }
                }
            }

            item(key = "magpie-access-head") {
                EtaPreferenceGroup {
                    EtaPreference(title = "接入地址", summary = "点条目复制；面板用带 key 的那条打开")
                }
            }
            item(key = "magpie-access") {
                val current = status
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "API 基址",
                        summary = current?.apiUrl.orEmpty().ifBlank { "—" },
                    ) { copyText(context, "API 基址", current?.apiUrl.orEmpty()) }
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "API Key",
                        summary = current?.apiKey.orEmpty().ifBlank { "—" },
                    ) { copyText(context, "API Key", current?.apiKey.orEmpty()) }
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "打开管理面板",
                        summary = current?.webUrlKey.orEmpty().ifBlank { "—" },
                    ) { openUrl(context, current?.webUrlKey.orEmpty()) }
                    if (current?.lanOpen == true) {
                        EtaPreferenceDivider()
                        EtaArrowPreference(
                            title = "局域网面板",
                            summary = current.lanWebUrl.ifBlank { "—" },
                        ) { openUrl(context, current.lanWebUrl) }
                        EtaPreferenceDivider()
                        EtaArrowPreference(
                            title = "局域网 API",
                            summary = current.lanApiUrl.ifBlank { "—" },
                        ) { copyText(context, "局域网 API", current.lanApiUrl) }
                    }
                }
            }

            item(key = "magpie-schedule-head") {
                EtaPreferenceGroup {
                    EtaPreference(
                        title = "定时启停",
                        summary = "由模块轻量调度器执行，时间在面板「定时」页改",
                    )
                }
            }
            item(key = "magpie-schedule") {
                val schedule = status?.schedule
                EtaPreferenceGroup {
                    EtaPreference(
                        title = "每日启动",
                        summary = if (schedule?.startEnabled == true) "${schedule.startTime} 已开启" else "未开启",
                    )
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "每日停止",
                        summary = if (schedule?.stopEnabled == true) "${schedule.stopTime} 已开启" else "未开启",
                    )
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "下一次动作",
                        summary = when {
                            schedule == null -> "—"
                            schedule.nextAction.isBlank() -> "未排程"
                            else -> "${if (schedule.nextAction == "start") "启动" else "停止"} · ${
                                formatEpoch(schedule.nextEpoch)
                            }"
                        },
                    )
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "状态更新时间",
                        summary = status?.updated.orEmpty().ifBlank { "—" },
                    )
                }
            }

            item(key = "magpie-logs-head") {
                EtaPreferenceGroup {
                    EtaArrowPreference(title = "运行日志", summary = "最近 60 行 · 点一下刷新", onClick = { round += 1 })
                }
            }
            item(key = "magpie-logs") {
                EtaPreferenceGroup {
                    EtaPreference(
                        title = "magpie.log",
                        summary = logs.ifBlank { "（日志为空，服务可能还没启动过）" },
                    )
                }
            }

            item(key = "magpie-plugins-head") {
                val snapshot = plugins
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "插件与更新",
                        summary = when {
                            pluginBusy.isNotEmpty() -> "正在$pluginBusy…"
                            snapshot == null -> "读取插件清单"
                            snapshot.error != null -> snapshot.error
                            snapshot.items.isEmpty() -> "还没有装插件"
                            snapshot.updatable > 0 -> "已装 ${snapshot.items.size} 个，有 ${snapshot.updatable} 个可更新"
                            else -> "已装 ${snapshot.items.size} 个，点一下查 npm 最新版本"
                        },
                        onClick = { checkPluginUpdates() },
                    )
                }
            }
            item(key = "magpie-plugins") {
                val snapshot = plugins
                EtaPreferenceGroup {
                    snapshot?.items.orEmpty().forEachIndexed { index, item ->
                        if (index > 0) EtaPreferenceDivider()
                        EtaPreference(
                            title = item.name.substringAfterLast("/"),
                            summary = buildString {
                                append(item.name)
                                append(" · ")
                                append(item.installed)
                                when {
                                    item.hasUpdate -> append(" → ${item.latest}（可更新）")
                                    item.checkFailed -> append(" · 查不到最新版")
                                    item.latest != null -> append(" · 最新")
                                }
                            },
                        )
                    }
                    if ((snapshot?.items ?: emptyList()).isNotEmpty()) {
                        EtaPreferenceDivider()
                        EtaArrowPreference(
                            title = "更新全部插件",
                            summary = "后台执行 magpie plugin update，几分钟内完成，日志在 run/plugin-update.log",
                        ) { updatePlugins() }
                        EtaPreferenceDivider()
                        EtaArrowPreference(
                            title = "刷新更新日志",
                            summary = pluginLog.ifBlank { "点一下读取 update 日志尾部" },
                            onClick = {
                                scope.launch { pluginLog = MagpiePlugins.updateLogTail(40) }
                            },
                        )
                        EtaPreferenceDivider()
                        EtaPreference(
                            title = "自动更新间隔",
                            summary = snapshot?.autoUpdateSeconds?.takeIf { it > 0 }
                                ?.let { "MAGPIE_PLUGIN_UPDATE_EVERY = ${it} 秒（约 ${it / 3600} 小时）" }
                                ?: "模块 config 未设置，沿用面板默认",
                        )
                        EtaPreferenceDivider()
                        EtaPreference(
                            title = "服务侧最近检查",
                            summary = snapshot?.checkedAt?.ifBlank { "—" } ?: "—",
                        )
                    }
                }
            }
        }
    }
}

private fun copyText(context: Context, label: String, text: String) {
    if (text.isBlank()) {
        Toast.makeText(context, "$label 为空", Toast.LENGTH_SHORT).show()
        return
    }
    val manager = context.getSystemService(ClipboardManager::class.java)
    manager?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
}

private fun openUrl(context: Context, url: String) {
    if (url.isBlank()) {
        Toast.makeText(context, "地址为空", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure {
        Toast.makeText(context, "打不开：${it.message}", Toast.LENGTH_SHORT).show()
    }
}

private fun formatEpoch(epoch: Long): String {
    if (epoch <= 0L) return "时间未知"
    val format = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
    return format.format(java.util.Date(epoch * 1000L))
}
