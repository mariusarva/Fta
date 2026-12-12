package io.github.mangi.eta.ui.screens.magpie

import android.content.ClipData
import android.content.ClipboardManager
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.components.coui.CouiScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup
import io.github.mangi.eta.ui.components.coui.CouiPreference
import io.github.mangi.eta.ui.components.coui.CouiPageBottomSpacer
import io.github.mangi.eta.agent.magpie.MagpieLifecycle
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.coui.CouiSwitchPreference
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.magpie.MagpieController
import io.github.mangi.eta.agent.magpie.MagpieInstaller
import io.github.mangi.eta.agent.magpie.MagpiePaths
import io.github.mangi.eta.agent.magpie.MagpieStandaloneBackup
import io.github.mangi.eta.agent.magpie.MagpieUpdater
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.suqi8.coui.kmp.theme.COUITheme as CouiTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.screens.browser.AgentBrowserActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** 模块发布页：不用 App 模式在线装时的手动路径。 */
private const val MODULE_RELEASES_URL = "https://github.com/mariusarva/magpie/releases"

/**
 * Magpie 网关控制面。
 *
 * 布局按「看到状态 → 做高频操作 → 改配置」三层排：
 * 1. 状态卡（常驻）：运行状态、版本、进程、形态与端口；
 * 2. 快捷操作（常驻）：管理面板、运行日志、启动/停止切换；
 * 3. 三组可折叠配置：① 安装与更新（未装时自动展开）、② 接入、③ 运行与维护。
 */
@Composable
private fun MagpieScreenMiuix(onBack: () -> Unit, onOpenLog: () -> Unit) {
    val context = LocalContext.current.applicationContext
    // 弹窗必须带 Activity 的 window token；applicationContext 弹 AlertDialog 会崩
    val uiContext = LocalContext.current
    var status by remember { mutableStateOf<MagpieController.Status?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<MagpieInstaller.Progress?>(null) }
    var updateInfo by remember { mutableStateOf<MagpieUpdater.Info?>(null) }
    var updateBusy by remember { mutableStateOf("") }
    var updateLog by remember { mutableStateOf("") }
    var updateCheckedAt by remember { mutableStateOf("") }
    var updating by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf<MagpieUpdater.DownloadProgress?>(null) }
    var round by remember { mutableStateOf(0) }
    var exitPolicy by remember { mutableStateOf(MagpieLifecycle.policy(context)) }

    // 安装组：首次进页面按是否已装决定展开；之后尊重用户手动开关
    var installSeeded by remember { mutableStateOf(false) }
    var showInstall by remember { mutableStateOf(false) }
    var showAccess by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var showRuntime by remember { mutableStateOf(false) }
    var showQuick by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(round) {
        try {
            val current = MagpieController.status()
            status = current
            if (!installSeeded) {
                showInstall = !current.installed
                installSeeded = true
            }
            if (current.installed && updateInfo == null) {
                updateInfo = MagpieUpdater.check(current.version)
                updateCheckedAt = nowLabel()
            }
            if (!current.installed) updateInfo = null
        } finally {
            // 读取异常也要复位，否则卡片会永远停在「正在刷新状态…」
            refreshing = false
        }
    }

    // 本体更新是后台脚本，这里按 magpie.dl 的体积算百分比，直到日志出现结束标记
    LaunchedEffect(updating) {
        if (!updating) return@LaunchedEffect
        val total = updateInfo?.expectedBytes ?: 0L
        var waited = 0
        while (waited < 600_000) {
            delay(1200)
            waited += 1200
            updateProgress = MagpieUpdater.downloadProgress(total)
            val tail = MagpieUpdater.updateLogTail(6)
            updateLog = tail
            val exit = MagpieUpdater.exitCodeOf(tail)
            if (exit != null) {
                // 非 0 必须说出来：EXIT=3 是「已有更新在跑」，其它是下载/校验失败。
                // 以前一律静默 break，界面表现就是进度条闪一下就没了。
                when (exit) {
                    0 -> {
                        // 成功后收起日志并清掉「可更新」，否则界面还显示旧的上游版本
                        updateLog = ""
                        updateInfo = null
                        updateCheckedAt = nowLabel()
                        Toast.makeText(context, "本体已更新", Toast.LENGTH_SHORT).show()
                    }
                    3 -> Toast.makeText(context, "已有更新在跑（EXIT=3），本次跳过", Toast.LENGTH_LONG).show()
                    else -> Toast.makeText(context, "本体更新未完成（EXIT=$exit），详情见下方日志", Toast.LENGTH_LONG).show()
                }
                break
            }
        }
        updating = false
        round += 1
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
        // 安装在 MagpieInstaller 自己的 scope 里跑：下载 78 MB 要一两分钟，
        // 挂在页面 scope 上会被退出页面直接取消（表现为「总是失败」）。
        MagpieInstaller.install(
            context,
            onProgress = { p ->
                if (p.phase != MagpieInstaller.Phase.Downloading || p.percent != lastPercent) {
                    lastPercent = p.percent
                    runCatching { scope.launch { progress = p } }
                }
            },
            onDone = { result ->
                runCatching {
                    progress = null
                    busy = null
                    Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                    round += 1
                }
            },
        )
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
                updateLog = MagpieUpdater.updateLogTail(6)
                updating = true
            } else {
                val info = MagpieUpdater.check(status?.version.orEmpty())
                updateInfo = info
                updateCheckedAt = nowLabel()
                Toast.makeText(
                    context,
                    when {
                        info.error != null -> info.error
                        info.hasUpdate -> "本体可更新：${info.local} → ${info.remote}"
                        else -> "本体已是最新（${info.local}）"
                    },
                    Toast.LENGTH_LONG,
                ).show()
            }
            updateBusy = ""
        }
    }

    MiuixScaffoldPage(title = "Magpie 网关", onBack = onBack) {
        // ── 状态卡（常驻）
        item(key = "status-card") {
            val current = status
            EtaPreferenceGroup {
                EtaArrowPreference(
                    startAction = { StatusDot(statusDotColor(current, busy)) },
                    title = when {
                        current == null -> "正在读取…"
                        !current.installed -> "未安装"
                        current.error != null -> "状态读取异常"
                        current.running -> "运行中 · 已运行 ${current.uptime}"
                        current.userStopped -> "已手动停止"
                        else -> "未运行"
                    },
                    summary = when {
                        busy != null -> "正在$busy…" + (progress?.let { p ->
                            if (p.phase == MagpieInstaller.Phase.Downloading) {
                                " ${p.percent}% · ${p.bytes / 1048576} / ${p.total / 1048576} MB"
                            } else {
                                " ${p.message}"
                            }
                        } ?: "")
                        refreshing -> "正在刷新状态…"
                        current == null -> "读取安装状态"
                        !current.installed ->
                            "还没装：点「① 安装与更新 → 在线安装」，或在 KSU/Magisk 里装模块"
                        current.error != null -> current.error + "\n" + modeLine(current)
                        current.running ->
                            "v${current.version} · pid ${current.pid} · ${current.mem}\n" + modeLine(current)
                        current.userStopped -> "服务被手动停止过，守护不会自动拉起\n" + modeLine(current)
                        else -> "已安装但没有进程在跑，点下面「启动服务」\n" + modeLine(current)
                    },
                    onClick = { if (busy == null && !refreshing) { refreshing = true; round += 1 } },
                )
            }
        }

        // ── 快捷操作：点标题展开/折叠
        item(key = "shortcuts-head") {
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = "快捷操作",
                    summary = if (showQuick) "已展开 · 点一下收起" else "已收起 · 面板 / 日志 / 启停",
                    onClick = { showQuick = !showQuick },
                )
            }
        }
        if (showQuick) {
            item(key = "shortcuts") {
                val current = status
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "打开管理面板",
                        summary = "App 内浏览器打开：插件市场、插件登录、路由、日志都在这",
                    ) { openInAppBrowser(context, current?.let { it.webUrlKey.ifBlank { it.webUrl } }.orEmpty()) }
                    if (current?.lanOpen == true) {
                        EtaPreferenceDivider()
                        EtaArrowPreference(
                            title = "局域网面板",
                            summary = current?.lanWebUrl.orEmpty().ifBlank { "—" },
                        ) { openInAppBrowser(context, current?.lanWebUrl.orEmpty()) }
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "查看运行日志",
                        summary = "单独一页看，可刷新 / 复制 / 清空",
                    ) { onOpenLog() }
                    EtaPreferenceDivider()
                    val running = current?.running == true
                    EtaArrowPreference(
                        title = if (running) "停止服务" else "启动服务",
                        summary = if (running) {
                            "停掉 App 模式实例；守护会记住这次手动停止，不再自动拉起"
                        } else {
                            "拉起 App 模式实例（3445 / 3440）"
                        },
                    ) {
                        if (running) perform(MagpieController.Action.Stop, "停止")
                        else perform(MagpieController.Action.Start, "启动")
                    }
                }
            }
        }

        // ── ① 安装与更新
        item(key = "install-head") {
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
        if (showInstall) item(key = "install-body") {
            val current = status
            EtaPreferenceGroup {
                EtaPreference(
                    title = "安装目录",
                    summary = MagpiePaths.root(),
                    onClick = { pickParentDir(uiContext) },
                )
                EtaPreferenceDivider()
                if (current?.appMode == true) {
                    // 已装好就别再把「安装」摆成主操作：标题直接给状态，
                    // 重装降级成下面那条「重新安装」，避免误点又下一遍 78 MB。
                    EtaPreference(
                        title = "已安装 · App 模式",
                        summary = listOfNotNull(
                            current.version.takeIf { it.isNotBlank() }?.let { "v$it" },
                            "API ${current.apiPort} · 面板 ${current.webPort}",
                        ).joinToString(" · "),
                    )
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "重新安装（覆盖现有安装）",
                        summary = "文件损坏或要换模块包时才用，会重新下载约 78 MB",
                    ) { install() }
                } else {
                    EtaArrowPreference(
                        title = "在线安装（App 模式）",
                        summary = "下载约 78 MB 模块包，装到 ${MagpiePaths.root()}，不写 /data/adb/modules",
                    ) { install() }
                }
                EtaPreferenceDivider()
                EtaArrowPreference(
                    startAction = { StatusDot(updateDotColor(updateInfo)) },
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
                        summary = when {
                            updating -> {
                                val p = updateProgress
                                if (p != null && p.total > 0) {
                                    "下载 ${p.percent}% · ${p.downloaded / 1048576} / ${p.total / 1048576} MB"
                                } else {
                                    "准备下载…"
                                }
                            }
                            updateBusy == "更新本体" -> "正在后台更新…"
                            else -> "后台下载并替换 bin/magpie（约 60 MB），失败自动回滚"
                        },
                        onClick = { checkBodyUpdate(true) },
                    )
                }
                EtaPreferenceDivider()
                if (updateLog.isNotBlank()) {
                    EtaPreference(title = "本体更新日志", summary = updateLog)
                }
                if (current?.appMode == true) {
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "卸载 App 模式",
                        summary = "停服务并删除 ${MagpiePaths.root()}；KSU 模块不受影响",
                    ) { uninstall() }
                }
                EtaPreferenceDivider()
                EtaArrowPreference(
                    title = "模块发布页",
                    summary = "手动下载模块 ZIP 给 KSU / Magisk 用",
                ) { openUrl(context, MODULE_RELEASES_URL) }
            }
        }

        // ── ② 接入
        if (status != null) {
            item(key = "access-head") {
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "② 接入",
                        summary = if (showAccess) "已展开 · 点一下收起" else "已收起 · API 基址 / Key / 局域网",
                        onClick = { showAccess = !showAccess },
                    )
                }
            }
            if (showAccess) item(key = "access-body") {
                val current = status
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "API 基址",
                        summary = current?.apiUrl.orEmpty().ifBlank { "—" },
                    ) { copyText(context, "API 基址", current?.apiUrl.orEmpty()) }
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "API Key",
                        summary = if (showKey) {
                            current?.apiKey.orEmpty().ifBlank { "—" }
                        } else {
                            maskApiKey(current?.apiKey.orEmpty())
                        },
                        endActions = {
                            InlineAction(if (showKey) "隐藏" else "展开", MiuixTheme.colorScheme.primary) {
                                showKey = !showKey
                            }
                            InlineAction("复制", MiuixTheme.colorScheme.primary) {
                                copyText(context, "API Key", current?.apiKey.orEmpty())
                            }
                        },
                    )
                    if (current?.lanOpen == true) {
                        EtaPreferenceDivider()
                        EtaArrowPreference(
                            title = "局域网 API",
                            summary = current?.lanApiUrl.orEmpty().ifBlank { "—" },
                        ) { copyText(context, "局域网 API", current?.lanApiUrl.orEmpty()) }
                    }
                }
            }

            // ── ③ 运行与维护
            item(key = "runtime-head") {
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "③ 运行与维护",
                        summary = if (showRuntime) "已展开 · 点一下收起" else "已收起 · 版本 / 进程 / 重启 / 刷新 / 清日志",
                        onClick = { showRuntime = !showRuntime },
                    )
                }
            }
            if (showRuntime) item(key = "runtime-body") {
                val current = status
                EtaPreferenceGroup {
                    EtaSwitchPreference(
                        title = "退出后自动杀死网关",
                        summary = "Fta 从最近任务移除时立刻停网关，并写停止标记防止复活",
                        checked = exitPolicy == MagpieLifecycle.POLICY_KILL,
                        onCheckedChange = { enabled ->
                            val next = if (enabled) MagpieLifecycle.POLICY_KILL else MagpieLifecycle.POLICY_NONE
                            MagpieLifecycle.setPolicy(context, next)
                            exitPolicy = next
                        },
                    )
                    EtaPreferenceDivider()
                    EtaSwitchPreference(
                        title = "退出后自动复活网关",
                        summary = "每 5 分钟检查一次；Fta 进程被杀也能把网关拉起（需电池白名单）",
                        checked = exitPolicy == MagpieLifecycle.POLICY_REVIVE,
                        onCheckedChange = { enabled ->
                            val next = if (enabled) MagpieLifecycle.POLICY_REVIVE else MagpieLifecycle.POLICY_NONE
                            MagpieLifecycle.setPolicy(context, next)
                            exitPolicy = next
                        },
                    )
                    EtaPreferenceDivider()
                    EtaPreference(title = "本体版本", summary = current?.version.orEmpty().ifBlank { "—" })
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "进程",
                        summary = current?.takeIf { it.running }?.let {
                            "pid ${it.pid} · ${it.mem} · 已运行 ${it.uptime}"
                        } ?: "没有进程",
                    )
                    EtaPreferenceDivider()
                    EtaPreference(title = "形态", summary = current?.let { modeLine(it).substringBefore(" · ") }.orEmpty().ifBlank { "—" })
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "状态更新时间",
                        summary = current?.updated.orEmpty().ifBlank { "—" },
                    )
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
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "备份 Magpie 数据",
                        summary = "配置/插件/登录态 → Download/FtaMagpie备份（约 4-5 MB）",
                        onClick = { runMagpieBackup(scope, context) },
                    )
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "从备份恢复",
                        summary = "选 Download/FtaMagpie备份 里的 .tgz，恢复后自动重启",
                        onClick = { showMagpieRestore(uiContext, context, scope) },
                    )
                }
            }
        }
    }
}

/** 形态 + 端口，一行说清“现在走的是哪个网关”。 */
private fun modeLine(status: MagpieController.Status): String {
    val form = if (status.appMode) "App 模式" else "KSU / Magisk 模块"
    val api = if (status.apiPort > 0) " · API ${status.apiPort}" else ""
    val web = if (status.webPort > 0) " · 面板 ${status.webPort}" else ""
    return form + api + web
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

/** 状态圆点：绿=运行中，黄=手动停止/忙，橙=未运行，红=异常，灰=未装/未知。 */
@Composable
private fun StatusDot(color: Color) {
    Box(
        modifier = Modifier
            .size(10.dp)
            .background(color, RoundedCornerShape(50)),
    )
}

private fun statusDotColor(current: MagpieController.Status?, busy: String?): Color = when {
    busy != null -> Color(0xFFFFD54F)
    current == null -> Color(0xFF9E9E9E)
    !current.installed -> Color(0xFF9E9E9E)
    current.error != null -> Color(0xFFFF5252)
    current.running -> Color(0xFF34C759)
    current.userStopped -> Color(0xFFFFCC00)
    else -> Color(0xFFFF9800)
}

private fun updateDotColor(info: MagpieUpdater.Info?): Color = when {
    info == null -> Color(0xFF9E9E9E)
    info.error != null -> Color(0xFFFF5252)
    info.hasUpdate -> Color(0xFFFFCC00)
    else -> Color(0xFF34C759)
}

private fun nowLabel(): String =
    java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())

/** 入口：按当前外观主题走 COUI 或 MIUIX 分支，避免 COUI 下出现 Miuix 老组件。 */
@Composable
internal fun MagpieScreen(onBack: () -> Unit, onOpenLog: () -> Unit) {
    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> MagpieScreenCoui(onBack, onOpenLog)
        AppearanceUiStyle.MIUIX -> MagpieScreenMiuix(onBack, onOpenLog)
    }
}

/** COUI 版：CouiScaffoldPage + 可折叠 CouiPreferenceGroup，其余逻辑与 MIUIX 版一致。 */
@Composable
private fun MagpieScreenCoui(onBack: () -> Unit, onOpenLog: () -> Unit) {
    val context = LocalContext.current.applicationContext
    // 弹窗必须带 Activity 的 window token；applicationContext 弹 AlertDialog 会崩
    val uiContext = LocalContext.current
    var status by remember { mutableStateOf<MagpieController.Status?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<MagpieInstaller.Progress?>(null) }
    var updateInfo by remember { mutableStateOf<MagpieUpdater.Info?>(null) }
    var updateBusy by remember { mutableStateOf("") }
    var updateLog by remember { mutableStateOf("") }
    var updateCheckedAt by remember { mutableStateOf("") }
    var updating by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf<MagpieUpdater.DownloadProgress?>(null) }
    var round by remember { mutableStateOf(0) }
    var exitPolicy by remember { mutableStateOf(MagpieLifecycle.policy(context)) }
    var installSeeded by remember { mutableStateOf(false) }
    var showInstall by remember { mutableStateOf(false) }
    var showAccess by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var showRuntime by remember { mutableStateOf(false) }
    var showQuick by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(round) {
        try {
            val current = MagpieController.status()
            status = current
            if (!installSeeded) {
                showInstall = !current.installed
                installSeeded = true
            }
            if (current.installed && updateInfo == null) {
                updateInfo = MagpieUpdater.check(current.version)
                updateCheckedAt = nowLabel()
            }
            if (!current.installed) updateInfo = null
        } finally {
            refreshing = false
        }
    }
    LaunchedEffect(updating) {
        if (!updating) return@LaunchedEffect
        val total = updateInfo?.expectedBytes ?: 0L
        var waited = 0
        while (waited < 600_000) {
            delay(1200); waited += 1200
            updateProgress = MagpieUpdater.downloadProgress(total)
            val tail = MagpieUpdater.updateLogTail(6)
            updateLog = tail
            val exit = MagpieUpdater.exitCodeOf(tail)
            if (exit != null) {
                // 非 0 必须说出来：EXIT=3 是「已有更新在跑」，其它是下载/校验失败。
                // 以前一律静默 break，界面表现就是进度条闪一下就没了。
                when (exit) {
                    0 -> {
                        // 成功后收起日志并清掉「可更新」，否则界面还显示旧的上游版本
                        updateLog = ""
                        updateInfo = null
                        updateCheckedAt = nowLabel()
                        Toast.makeText(context, "本体已更新", Toast.LENGTH_SHORT).show()
                    }
                    3 -> Toast.makeText(context, "已有更新在跑（EXIT=3），本次跳过", Toast.LENGTH_LONG).show()
                    else -> Toast.makeText(context, "本体更新未完成（EXIT=$exit），详情见下方日志", Toast.LENGTH_LONG).show()
                }
                break
            }
        }
        updating = false; round += 1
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
        MagpieInstaller.install(
            context,
            onProgress = { p ->
                if (p.phase != MagpieInstaller.Phase.Downloading || p.percent != lastPercent) {
                    lastPercent = p.percent
                    runCatching { scope.launch { progress = p } }
                }
            },
            onDone = { result ->
                runCatching {
                    progress = null; busy = null
                    Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                    round += 1
                }
            },
        )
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
                updateLog = MagpieUpdater.updateLogTail(6)
                updating = true
            } else {
                val info = MagpieUpdater.check(status?.version.orEmpty())
                updateInfo = info; updateCheckedAt = nowLabel()
                Toast.makeText(context, when {
                    info.error != null -> info.error
                    info.hasUpdate -> "本体可更新：${info.local} → ${info.remote}"
                    else -> "本体已是最新（${info.local}）"
                }, Toast.LENGTH_LONG).show()
            }
            updateBusy = ""
        }
    }

    val current = status
    CouiScaffoldPage(title = "Magpie 网关", onBack = onBack) {
        CouiPreferenceGroup {
            item {
                CouiPreference(
                    title = when {
                        current == null -> "正在读取…"
                        !current.installed -> "未安装"
                        current.error != null -> "状态读取异常"
                        current.running -> "运行中 · 已运行 ${current.uptime}"
                        current.userStopped -> "已手动停止"
                        else -> "未运行"
                    },
                    summary = when {
                        busy != null -> "正在$busy…"
                        refreshing -> "正在刷新状态…"
                        current == null -> "读取安装状态"
                        !current.installed -> "还没装：点下面「在线安装」，或在 KSU/Magisk 里装模块"
                        current.error != null -> current.error + "\n" + modeLine(current)
                        current.running ->
                            "v${current.version} · pid ${current.pid} · ${current.mem}\n" + modeLine(current)
                        current.userStopped -> "服务被手动停止过，守护不会自动拉起\n" + modeLine(current)
                        else -> "服务没在跑，点「启动服务」\n" + modeLine(current)
                    },
                    icon = { StatusDot(statusDotColor(current, busy)) },
                    onClick = { if (busy == null && !refreshing) { refreshing = true; round += 1 } },
                )
            }
        }
        CouiPreferenceGroup(
            title = "快捷操作",
            collapsible = true,
            collapsed = !showQuick,
            onToggleCollapse = { showQuick = !showQuick },
        ) {
            item {
                CouiPreference(title = "打开管理面板", summary = "App 内浏览器：插件市场、登录、路由",
                    onClick = { openInAppBrowser(context, current?.let { it.webUrlKey.ifBlank { it.webUrl } }.orEmpty()) })
            }
            if (current?.lanOpen == true) {
                item {
                    CouiPreference(title = "局域网面板", summary = current?.lanWebUrl.orEmpty().ifBlank { "—" },
                        onClick = { openInAppBrowser(context, current?.lanWebUrl.orEmpty()) })
                }
            }
            item {
                CouiPreference(title = "查看运行日志", summary = "独立一页，可刷新 / 复制 / 清空", onClick = onOpenLog)
            }
            item {
                val running = current?.running == true
                CouiPreference(title = if (running) "停止服务" else "启动服务",
                    summary = if (running) "手动停止后守护不再拉起" else "拉起 App 模式实例（3445 / 3440）",
                    onClick = { if (running) perform(MagpieController.Action.Stop, "停止") else perform(MagpieController.Action.Start, "启动") })
            }
        }
        CouiPreferenceGroup(title = "① 安装与更新", collapsible = true, collapsed = !showInstall,
            onToggleCollapse = { showInstall = !showInstall }) {
            item {
                CouiPreference(title = "安装目录",
                    summary = MagpiePaths.root(),
                    onClick = { pickParentDir(uiContext) })
            }
            if (current?.appMode == true) {
                // 已装好就把「安装」从主操作里拿掉：先给状态，重装降级成独立一行。
                item {
                    CouiPreference(title = "已安装 · App 模式",
                        summary = listOfNotNull(
                            current?.version?.takeIf { it.isNotBlank() }?.let { "v$it" },
                            "API ${current?.apiPort} · 面板 ${current?.webPort}",
                        ).joinToString(" · "))
                }
                item {
                    CouiPreference(title = "重新安装（覆盖现有安装）",
                        summary = "文件损坏或要换模块包时才用，会重新下载约 78 MB", onClick = { install() })
                }
            } else {
                item {
                    CouiPreference(title = "在线安装（App 模式）",
                        summary = "下载约 78 MB 模块包，装到 ${MagpiePaths.root()}，不写 /data/adb/modules",
                        onClick = { install() })
                }
            }
            item {
                CouiPreference(title = "检测本体更新",
                    summary = when {
                        updateBusy == "检查更新" -> "正在查上游最新版本…"
                        updateInfo?.error != null -> updateInfo?.error ?: ""
                        updateInfo == null -> "点一下查 yetone/magpie-releases"
                        updateInfo?.hasUpdate == true -> "本地 ${updateInfo?.local} · 上游 ${updateInfo?.remote}"
                        else -> "已是最新（${updateInfo?.local}）"
                    } + (if (updateCheckedAt.isNotBlank() && updateBusy.isEmpty()) " · 上次检查 $updateCheckedAt" else ""),
                    icon = { StatusDot(updateDotColor(updateInfo)) },
                    onClick = { checkBodyUpdate(false) })
            }
            if (updateInfo?.hasUpdate == true) {
                item {
                    CouiPreference(title = "更新本体到 ${updateInfo?.remote}",
                        summary = if (updating) {
                            val p = updateProgress
                            if (p != null && p.total > 0) "下载 ${p.percent}% · ${p.downloaded / 1048576} / ${p.total / 1048576} MB" else "准备下载…"
                        } else "后台下载替换 bin/magpie（约 60 MB），失败自动回滚",
                        onClick = { checkBodyUpdate(true) })
                }
            }
            if (updateLog.isNotBlank()) {
                item { CouiPreference(title = "本体更新日志", summary = updateLog, showChevron = false) }
            }
            if (current?.appMode == true) {
                item { CouiPreference(title = "卸载 App 模式", summary = "停服务并删除 ${MagpiePaths.root()}", onClick = { uninstall() }) }
            }
            item { CouiPreference(title = "模块发布页", summary = "手动下载 ZIP 给 KSU / Magisk 用", onClick = { openUrl(context, MODULE_RELEASES_URL) }) }
        }
        CouiPreferenceGroup(title = "② 接入", collapsible = true, collapsed = !showAccess,
            onToggleCollapse = { showAccess = !showAccess }) {
            item {
                CouiPreference(title = "API 基址", summary = current?.apiUrl.orEmpty().ifBlank { "—" },
                    onClick = { copyText(context, "API 基址", current?.apiUrl.orEmpty()) })
            }
            item {
                CouiPreference(title = "API Key",
                    summary = if (showKey) {
                        current?.apiKey.orEmpty().ifBlank { "—" }
                    } else {
                        maskApiKey(current?.apiKey.orEmpty())
                    },
                    trailing = {
                        InlineAction(if (showKey) "隐藏" else "展开", CouiTheme.colorScheme.primary) {
                            showKey = !showKey
                        }
                        InlineAction("复制", CouiTheme.colorScheme.primary) {
                            copyText(context, "API Key", current?.apiKey.orEmpty())
                        }
                    })
            }
            if (current?.lanOpen == true) {
                item {
                    CouiPreference(title = "局域网 API", summary = current.lanApiUrl.orEmpty().ifBlank { "—" },
                        onClick = { copyText(context, "局域网 API", current.lanApiUrl.orEmpty()) })
                }
            }
        }
        CouiPreferenceGroup(title = "③ 运行与维护", collapsible = true, collapsed = !showRuntime,
            onToggleCollapse = { showRuntime = !showRuntime }) {
            item {
                CouiSwitchPreference(
                    title = "退出后自动杀死网关",
                    summary = "Fta 从最近任务移除时立刻停网关，并写停止标记防止复活",
                    checked = exitPolicy == MagpieLifecycle.POLICY_KILL,
                    onCheckedChange = {
                        val next = if (it) MagpieLifecycle.POLICY_KILL else MagpieLifecycle.POLICY_NONE
                        MagpieLifecycle.setPolicy(context, next)
                        exitPolicy = next
                    },
                )
            }
            item {
                CouiSwitchPreference(
                    title = "退出后自动复活网关",
                    summary = "每 5 分钟检查一次；Fta 进程被杀也能拉起（需电池白名单）",
                    checked = exitPolicy == MagpieLifecycle.POLICY_REVIVE,
                    onCheckedChange = {
                        val next = if (it) MagpieLifecycle.POLICY_REVIVE else MagpieLifecycle.POLICY_NONE
                        MagpieLifecycle.setPolicy(context, next)
                        exitPolicy = next
                    },
                )
            }
            item { CouiPreference(title = "本体版本", summary = current?.version.orEmpty().ifBlank { "—" }, showChevron = false) }
            item {
                CouiPreference(title = "进程", summary = current?.takeIf { it.running }?.let {
                    "pid ${it.pid} · ${it.mem} · 已运行 ${it.uptime}"
                } ?: "没有进程", showChevron = false)
            }
            item { CouiPreference(title = "形态", summary = current?.let { modeLine(it) } ?: "—", showChevron = false) }
            item { CouiPreference(title = "状态更新时间", summary = current?.updated.orEmpty().ifBlank { "—" }, showChevron = false) }
            item { CouiPreference(title = "重启服务", summary = "改过 magpie.config 后用这个生效", onClick = { perform(MagpieController.Action.Restart, "重启") }) }
            item { CouiPreference(title = "刷新状态", summary = "重跑 status.sh", onClick = { perform(MagpieController.Action.Refresh, "刷新状态") }) }
            item { CouiPreference(title = "清空日志", summary = "只清 run/magpie.log 内容", onClick = { perform(MagpieController.Action.ClearLog, "清空日志") }) }
            item { CouiPreference(title = "备份 Magpie 数据", summary = "配置/插件/登录态 → Download/FtaMagpie备份（约 4-5 MB）", onClick = { runMagpieBackup(scope, context) }) }
            item { CouiPreference(title = "从备份恢复", summary = "选 Download/FtaMagpie备份 里的 .tgz，恢复后自动重启", onClick = { showMagpieRestore(uiContext, context, scope) }) }
        }
        CouiPageBottomSpacer()
    }
}

/** 单独备份 Magpie 数据（不走 Fta 全量包）。 */
private fun runMagpieBackup(scope: CoroutineScope, context: Context) {
    scope.launch {
        // 这里任何一个异常都会把进程带走（协程里没人接）：统一兜住，用 Toast 报错。
        val message = runCatching { MagpieStandaloneBackup.create() }
            .getOrElse { "备份失败：${it.message ?: it.javaClass.simpleName}" }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}

/** 列出备份目录里的 .tgz，选中后恢复并重启网关。 */
private fun showMagpieRestore(host: Context, appContext: Context, scope: CoroutineScope) {
    scope.launch {
        val entries = runCatching { MagpieStandaloneBackup.list() }
            .getOrElse {
                Toast.makeText(appContext, "读取备份目录失败：${it.message ?: it.javaClass.simpleName}", Toast.LENGTH_LONG).show()
                return@launch
            }
        if (entries.isEmpty()) {
            Toast.makeText(appContext, "还没有备份（${MagpieStandaloneBackup.DIR}）", Toast.LENGTH_LONG).show()
            return@launch
        }
        val labels = entries.map { "${it.name}  ·  ${it.size / 1024} KB" }.toTypedArray()
        try {
            android.app.AlertDialog.Builder(host)
                .setTitle("选择 Magpie 备份")
                .setItems(labels) { _, which ->
                    scope.launch {
                        val message = runCatching {
                            MagpieStandaloneBackup.restore(appContext, entries[which].path)
                        }.getOrElse { "恢复失败：${it.message ?: it.javaClass.simpleName}" }
                        Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton("取消", null)
                .show()
        } catch (failure: RuntimeException) {
            Toast.makeText(host, "界面已离开，稍后再试", Toast.LENGTH_SHORT).show()
        }
    }
}

/** API Key 默认只露开头，其余打码；点「展开」才显示完整值。 */
private fun maskApiKey(key: String): String {
    if (key.isBlank()) return "—"
    val head = if (key.length > 20) key.take(13) else key.take(4)
    return head + "•".repeat(12)
}

/** 行内小动作（展开/隐藏、复制）：贴在 Preference 行右侧，不占整行点击。 */
@Composable
private fun InlineAction(label: String, color: Color, onClick: () -> Unit) {
    Text(
        text = label,
        modifier = Modifier
            .padding(start = 10.dp, top = 6.dp, bottom = 6.dp)
            .clickable(onClick = onClick),
        style = MiuixTheme.textStyles.footnote1,
        color = color,
    )
}

/**
 * 选安装目录：只换父目录，目录名固定 fta-magpie（守护/复活/看门狗都按这个名字认进程）。
 * 换完必须重新安装一次才会搬过去；旧目录仍在原处，需要手动删或先卸载。
 */
private fun pickParentDir(context: Context) {
    // 必须是 Activity：application context 没有 window token，AlertDialog.show() 会抛
    // BadTokenException 直接把进程带走（1.0.51 实测崩过一次）。
    val host = context.findActivity() ?: context
    val presets = MagpiePaths.PRESET_ROOTS
    val labels = (presets + "自定义…").toTypedArray()
    try {
        android.app.AlertDialog.Builder(host)
            .setTitle("安装目录")
            .setItems(labels) { _, which ->
                if (which == presets.size) askCustomDir(host, context)
                else applyDir(context, presets[which])
            }
            .setNegativeButton("取消", null)
            .show()
    } catch (failure: RuntimeException) {
        Toast.makeText(context, "界面已离开，稍后再试", Toast.LENGTH_SHORT).show()
    }
}

/** 自定义安装目录：填完整路径；只填父目录时自动补一层 fta-magpie。 */
private fun askCustomDir(host: Context, appContext: Context) {
    val input = android.widget.EditText(host).apply {
        hint = "/data/local/tmp/fta-magpie"
        setText(MagpiePaths.root())
        setSelection(text.length)
    }
    try {
        android.app.AlertDialog.Builder(host)
            .setTitle("自定义安装目录")
            .setMessage("填完整目录，例如 /data/adb/fta-magpie；只填父目录时会自动补 /${MagpiePaths.DIR_NAME}")
            .setView(input)
            .setPositiveButton("应用") { _, _ ->
                val raw = input.text?.toString().orEmpty().trim()
                if (!raw.startsWith("/")) {
                    Toast.makeText(host, "请填写绝对路径，例如 /data/adb/fta-magpie", Toast.LENGTH_LONG).show()
                } else {
                    applyDir(appContext, raw)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    } catch (failure: RuntimeException) {
        Toast.makeText(host, "界面已离开，稍后再试", Toast.LENGTH_SHORT).show()
    }
}

private fun applyDir(context: Context, raw: String) {
    val dir = MagpiePaths.setRoot(context, raw)
    Toast.makeText(
        context,
        "已切到 $dir，重新安装后生效；旧目录需要手动删",
        Toast.LENGTH_LONG,
    ).show()
}

/** 从任意 Context 往上找 Activity，找不到返回 null（调用方自行退化为静默处理）。 */
private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
