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
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.magpie.MagpieController
import io.github.mangi.eta.agent.magpie.MagpieInstaller
import io.github.mangi.eta.agent.magpie.MagpieUpdater
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.screens.browser.AgentBrowserActivity
import kotlinx.coroutines.launch

/** 模块发布页：不想用 App 模式在线装时的手动路径。 */
private const val MODULE_RELEASES_URL = "https://github.com/mariusarva/magpie/releases"

/** 折叠组里只留这么多行日志，完整的去面板看。 */
private const val LOG_PREVIEW_LINES = 12

/**
 * Magpie AI 网关控制面。按类别折叠：安装与更新 / 启停 / 接入 / 运行 / 定时。
 * 插件管理与市场由 magpie 本体自带（面板 3430），这里只给一个入口，不重复实现。
 */
@Composable
internal fun MagpieScreen(onBack: () -> Unit, onOpenLog: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var status by remember { mutableStateOf<MagpieController.Status?>(null) }
    var logs by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<MagpieInstaller.Progress?>(null) }
    var updateInfo by remember { mutableStateOf<MagpieUpdater.Info?>(null) }
    var updateBusy by remember { mutableStateOf("") }
    var updateLog by remember { mutableStateOf("") }
    var updateCheckedAt by remember { mutableStateOf("") }
    var round by remember { mutableStateOf(0) }

    // 组默认状态：启停常用，默认展开；其余收起，页面首屏不被日志撑满。
    var showInstall by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(true) }
    var showAccess by remember { mutableStateOf(false) }
    var showRuntime by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(round) {
        val current = MagpieController.status()
        status = current
        logs = if (current.installed) MagpieController.logs(LOG_PREVIEW_LINES) else ""
        if (current.installed && updateInfo == null) {
            updateInfo = MagpieUpdater.check(current.version)
            updateCheckedAt = nowLabel()
        }
        if (!current.installed) updateInfo = null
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

    fun checkBodyUpdate(apply: Boolean) {
        if (updateBusy.isNotEmpty()) return
        updateBusy = if (apply) "更新本体" else "检查更新"
        scope.launch {
            if (apply) {
                Toast.makeText(context, MagpieUpdater.startUpdate(), Toast.LENGTH_LONG).show()
                updateLog = MagpieUpdater.updateLogTail(12)
            } else {
                val info = MagpieUpdater.check(status?.version.orEmpty())
                updateInfo = info
                updateCheckedAt = nowLabel()
                val message = when {
                    info.error != null -> info.error
                    info.hasUpdate -> "本体可更新：${info.local} → ${info.remote}"
                    else -> "本体已是最新（${info.local}）"
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
            updateBusy = ""
        }
    }

    MiuixScaffoldPage(title = "Magpie 网关", onBack = onBack) {
        // ── 状态头（不折叠）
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
                            if (p.phase == MagpieInstaller.Phase.Downloading) {
                                " ${p.percent}% · ${p.bytes / 1048576} / ${p.total / 1048576} MB"
                            } else {
                                " ${p.message}"
                            }
                        } ?: "")
                        current == null -> "读取安装状态"
                        !current.installed -> "本页可在线安装（装到 ${MagpieInstaller.ROOT}），也可以装 KSU 模块"
                        current.error != null -> current.error
                        current.running ->
                            "v${current.version} · pid ${current.pid} · ${current.mem} · 已运行 ${current.uptime}"
                        current.userStopped -> "服务被手动停止过，点「启动」恢复"
                        else -> "已安装但没有进程在跑，点「启动」拉起"
                    },
                    onClick = {
                        showActions = true
                        round += 1
                    },
                )
            }
        }

        // ── ① 安装与更新
        item(key = "magpie-log-shortcut") {
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = "查看运行日志",
                    summary = "单独一页看，可刷新 / 复制 / 清空",
                ) { onOpenLog() }
            }
        }

        item(key = "g-install-head") {
            val current = status
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = "① 安装与更新",
                    summary = when {
                        !showInstall -> "已收起" + (current?.let { if (it.appMode) " · App 模式" else " · 模块模式" } ?: "")
                        busy == "在线安装" -> progress?.let { p ->
                            if (p.phase == MagpieInstaller.Phase.Downloading) {
                                "下载 ${p.percent}% · ${p.bytes / 1048576} / ${p.total / 1048576} MB"
                            } else {
                                p.message
                            }
                        } ?: "准备中…"
                        else -> "已展开 · 点一下收起"
                    },
                    onClick = { showInstall = !showInstall },
                )
            }
        }
        if (showInstall) item(key = "g-install") {
            val current = status
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = if (current?.appMode == true) "重新安装 / 更新安装包" else "在线安装（App 模式）",
                    summary = "下载约 78 MB 模块包，装到 ${MagpieInstaller.ROOT}，不写 /data/adb/modules",
                ) { install() }
                EtaPreferenceDivider()
                EtaArrowPreference(
                    title = "检测本体更新",
                    summary = when {
                        updateBusy == "检查更新" -> "正在查上游最新版本…"
                        updateInfo?.error != null -> updateInfo?.error ?: ""
                        updateInfo == null -> "点一下查 yetone/magpie-releases 的最新版本"
                        updateInfo?.hasUpdate == true -> "本地 ${updateInfo?.local} · 上游 ${updateInfo?.remote}"
                        else -> "已是最新（本地 ${updateInfo?.local}）"
                    } + (if (updateCheckedAt.isNotBlank() && updateBusy.isEmpty()) " · 上次检查 $updateCheckedAt" else ""),
                    onClick = { checkBodyUpdate(false) },
                )
                if (updateInfo?.hasUpdate == true) {
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "更新本体到 ${updateInfo?.remote}",
                        summary = if (updateBusy == "更新本体") {
                            "正在后台更新…"
                        } else {
                            "后台下载并替换 bin/magpie（约 60 MB），失败会自动回滚"
                        },
                        onClick = { checkBodyUpdate(true) },
                    )
                }
                if (updateLog.isNotBlank()) {
                    EtaPreferenceDivider()
                    EtaPreference(title = "本体更新日志", summary = updateLog)
                }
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
                    summary = "手动下载模块 ZIP 给 KSU / Magisk 用",
                ) { openUrl(context, MODULE_RELEASES_URL) }
            }
        }

        val installed = status?.installed == true

        // ── ② 启停
        if (installed) {
            item(key = "g-actions-head") {
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "② 启停",
                        summary = if (showActions) "已展开 · 点一下收起" else "已收起 · 启动 / 停止 / 重启 / 刷新",
                        onClick = { showActions = !showActions },
                    )
                }
            }
            if (showActions) item(key = "g-actions") {
                EtaPreferenceGroup {
                    EtaArrowPreference(title = "启动服务", summary = "sh scripts/magpie.service start") {
                        perform(MagpieController.Action.Start, "启动")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "停止服务", summary = "只停当前形态的实例，另一种形态不受影响") {
                        perform(MagpieController.Action.Stop, "停止")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "重启服务", summary = "改过 magpie.config 后用这个生效") {
                        perform(MagpieController.Action.Restart, "重启")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "刷新状态", summary = "重跑 status.sh 更新状态文件") {
                        perform(MagpieController.Action.Refresh, "刷新状态")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "清空日志", summary = "只清 run/magpie.log 内容") {
                        perform(MagpieController.Action.ClearLog, "清空日志")
                    }
                }
            }

            // ── ③ 接入
            item(key = "g-access-head") {
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "③ 接入",
                        summary = if (showAccess) "已展开 · 点一下收起" else "已收起 · API 基址 / Key / 面板",
                        onClick = { showAccess = !showAccess },
                    )
                }
            }
            if (showAccess) item(key = "g-access") {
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
                    if (current?.lanOpen == true) {
                        EtaPreferenceDivider()
                        EtaArrowPreference(
                            title = "局域网 API",
                            summary = current.lanApiUrl.ifBlank { "—" },
                        ) { copyText(context, "局域网 API", current.lanApiUrl) }
                    }
                }
            }

            // ── ④ 运行
            item(key = "g-runtime-head") {
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "④ 运行",
                        summary = if (showRuntime) "已展开 · 点一下收起" else "已收起 · 版本 / 进程 / 日志",
                        onClick = { showRuntime = !showRuntime },
                    )
                }
            }
            if (showRuntime) item(key = "g-runtime") {
                val current = status
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "打开管理面板",
                        summary = "在 App 内浏览器打开：插件市场、插件登录、路由、日志都在这",
                    ) { openInAppBrowser(context, current?.webUrlKey.orEmpty()) }
                    if (current?.lanOpen == true) {
                        EtaPreferenceDivider()
                        EtaArrowPreference(
                            title = "局域网面板",
                            summary = current?.lanWebUrl.orEmpty().ifBlank { "—" },
                        ) { openInAppBrowser(context, current?.lanWebUrl.orEmpty()) }
                    }
                    EtaPreferenceDivider()
                    EtaPreference(title = "本体版本", summary = current?.version.orEmpty().ifBlank { "—" })
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "进程",
                        summary = if (current?.running == true) {
                            "pid ${current.pid} · ${current.mem} · 已运行 ${current.uptime}"
                        } else {
                            "没有进程"
                        },
                    )
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "形态",
                        summary = if (current?.appMode == true) {
                            "App 模式 · ${MagpieInstaller.ROOT}"
                        } else {
                            "KSU / Magisk 模块"
                        },
                    )
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "状态更新时间",
                        summary = current?.updated.orEmpty().ifBlank { "—" },
                    )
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

/** 面板走 Fta 自带浏览器（AgentBrowserActivity），不跳出 App、也不用系统浏览器。 */
private fun openInAppBrowser(context: Context, url: String) {
    if (url.isBlank()) {
        Toast.makeText(context, "面板地址为空（先启动服务）", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        context.startActivity(
            AgentBrowserActivity.createLoginIntent(
                context,
                BrowserSessionRegistry.MANUAL_SESSION_KEY,
                url,
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure {
        Toast.makeText(context, "打不开：${it.message}", Toast.LENGTH_SHORT).show()
    }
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

private fun nowLabel(): String =
    java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())

private fun formatEpoch(epoch: Long): String {
    if (epoch <= 0L) return "时间未知"
    val format = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
    return format.format(java.util.Date(epoch * 1000L))
}
