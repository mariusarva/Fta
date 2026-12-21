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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.components.coui.CouiScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup
import io.github.mangi.eta.ui.components.coui.CouiPreference
import io.github.mangi.eta.ui.components.coui.CouiSectionTitle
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
import androidx.compose.ui.text.font.FontWeight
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

/** 模块下载页：不用 App 模式在线装时的手动路径；CNB 优先，GitHub 兜底。 */
private const val MODULE_RELEASES_URL = "https://github.com/mariusarva/magpie/releases"
private const val MODULE_RELEASES_CNB_URL = "https://cnb.cool/fta-fork/magpie/-/releases"

/**
 * Magpie 网关控制面。
 *
 * 布局按「看到状态 → 做高频操作 → 改配置」三层排：
 * 1. 状态卡（常驻）：运行状态、版本、进程、形态与端口；
 * 2. 快捷操作（常驻，无折叠）：启动/停止网关、管理中心；
 * 3. 三组可折叠配置：① 安装更新（未装时自动展开）、② 接入参数、③ 运行维护。
 */
/*
 * 文案约定（改名时对照这里，避免各处各叫）：
 * - 管理中心 = magpie 自带的 Web 面板（局域网地址也已并入，不再单列入口）
 * - 运行日志 = 单独那一页（run/magpie.log）；更新日志 = 网关更新脚本的输出
 * - 统一用「网关」指 magpie 进程与程序本身，不再用「服务」「本体」
 * - 动作项不带「打开 / 查看」前缀：管理中心、运行日志、备份数据、恢复数据
 * - 三个分组固定叫：① 安装更新 / ② 接入参数 / ③ 运行维护
 */


/** Magpie 页三组折叠状态的持久化（install / access / runtime），存在 agent prefs 里。 */
private const val MAGPIE_GROUP_INSTALL = "install"
private const val MAGPIE_GROUP_ACCESS = "access"
private const val MAGPIE_GROUP_RUNTIME = "runtime"

private fun magpieCollapsedGroups(): Set<String> =
    io.github.mangi.eta.config.Prefs.localAgentPreferences()
        ?.getStringSet(io.github.mangi.eta.config.Prefs.Keys.AGENT_MAGPIE_COLLAPSED_GROUPS, emptySet())
        ?.toSet() ?: emptySet()

private fun setMagpieGroupCollapsed(group: String, collapsed: Boolean) {
    val prefs = io.github.mangi.eta.config.Prefs.localAgentPreferences() ?: return
    val next = magpieCollapsedGroups().toMutableSet()
    if (collapsed) next.add(group) else next.remove(group)
    prefs.edit()
        .putStringSet(io.github.mangi.eta.config.Prefs.Keys.AGENT_MAGPIE_COLLAPSED_GROUPS, next)
        .apply()
}

@Composable
private fun MagpieScreenMiuix(onBack: () -> Unit, onOpenLog: () -> Unit) {
    val context = LocalContext.current.applicationContext
    // 弹窗必须带 Activity 的 window token；applicationContext 弹 AlertDialog 会崩
    val uiContext = LocalContext.current
    var status by remember { mutableStateOf<MagpieController.Status?>(null) }
    // 「已安装」行要显示模块包版本（module.prop 的 version=），
    // status.version 只是网关二进制版本（0.1.x），两者不同。
    var installedModuleVersion by remember { mutableStateOf("") }
    var installedBunVersion by remember { mutableStateOf("") }
    // 未安装时也要显示包大小（在线安装入口），所以独立存一份
    var moduleZipBytes by remember { mutableStateOf(0L) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<MagpieInstaller.Progress?>(null) }
    var updateInfo by remember { mutableStateOf<MagpieUpdater.Info?>(null) }
    var updateBusy by remember { mutableStateOf("") }
    var updateLog by remember { mutableStateOf("") }
    var updateCheckedAt by remember { mutableStateOf("") }
    var updating by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf<MagpieUpdater.DownloadProgress?>(null) }
    // 模块包更新（脚本/webroot/补丁改了但 bin 没动的情况，本体检查看不出来）
    var moduleInfo by remember { mutableStateOf<MagpieUpdater.ModuleInfo?>(null) }
    var moduleBusy by remember { mutableStateOf(false) }
    var moduleCheckedAt by remember { mutableStateOf("") }
    var round by remember { mutableStateOf(0) }
    var exitPolicy by remember { mutableStateOf(MagpieLifecycle.policy(context)) }

    // 三组折叠状态跨进程记忆：首次进页按 prefs 恢复，用户点过之后写回 prefs。
    var installSeeded by remember { mutableStateOf(false) }
    var showInstall by remember { mutableStateOf(MAGPIE_GROUP_INSTALL !in magpieCollapsedGroups()) }
    var showAccess by remember { mutableStateOf(MAGPIE_GROUP_ACCESS !in magpieCollapsedGroups()) }
    var showKey by remember { mutableStateOf(false) }
    var showRuntime by remember { mutableStateOf(MAGPIE_GROUP_RUNTIME !in magpieCollapsedGroups()) }
    var refreshing by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(round) {
        try {
            val current = MagpieController.status()
            status = current
            if (current.installed) {
                installedModuleVersion = MagpieInstaller.installedVersion()
                installedBunVersion = MagpieInstaller.installedBunVersion()
            }
            if (moduleZipBytes <= 0L) {
                moduleZipBytes = MagpieInstaller.latestZipSize()
            }
            if (!installSeeded) {
                // 只在 prefs 里还没有记录时按是否已装给一次默认；之后以用户选择为准。
                if (io.github.mangi.eta.config.Prefs.localAgentPreferences()
                        ?.contains(io.github.mangi.eta.config.Prefs.Keys.AGENT_MAGPIE_COLLAPSED_GROUPS) != true
                ) {
                    showInstall = !current.installed
                }
                installSeeded = true
            }
            if (current.installed && updateInfo?.local != current.version) {
                updateInfo = MagpieUpdater.check(current.version)
                updateCheckedAt = nowLabel()
            }
            // 已有更新在跑（比如上次点完退出去了）→ 直接接管进度显示
            if (current.installed && !updating) {
                val total = updateInfo?.expectedBytes ?: 0L
                if (MagpieUpdater.isUpdateRunning(total)) {
                    updateProgress = MagpieUpdater.downloadProgress(total)
                    updateLog = MagpieUpdater.updateLogTail(6)
                    updating = true
                }
            }
            if (current.installed && moduleInfo == null && !moduleBusy) {
                moduleBusy = true
                moduleInfo = MagpieUpdater.checkModule()
                moduleCheckedAt = nowLabel()
                moduleBusy = false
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
        // 只要还在下载就一直转，不再 600 秒硬停（92 MB 慢时确实可能超 10 分钟）。
        // 退出条件只有三个：EXIT=0 成功、其它非 3 的 EXIT 失败、或连续 3 分钟毫无变化。
        var idleTicks = 0
        var lastBytes = -1L
        var lastTail = ""
        var sawBusy = false
        while (true) {
            delay(1200)
            val fresh = MagpieUpdater.downloadProgress(total)
            val prev = updateProgress
            // 下载完成后脚本会把 magpie.dl 挪走/删掉，stat 立刻回 0 ——
            // 不能把已经跑过的进度打回 0%，沿用上一次的进度。
            updateProgress = if (prev != null && prev.downloaded > 0L && fresh.downloaded == 0L) prev else fresh
            val tail = MagpieUpdater.updateLogTail(6)
            if (tail.contains("下载成功") && (updateProgress?.percent ?: 0) < 100) {
                updateProgress = MagpieUpdater.DownloadProgress(total, total, 100)
            }
            updateLog = tail
            val exit = MagpieUpdater.exitCodeOf(tail)
            if (exit == 0) {
                updateLog = ""
                updateInfo = null
                updateCheckedAt = nowLabel()
                Toast.makeText(context, "网关已更新", Toast.LENGTH_SHORT).show()
                // 二进制已替换但旧进程仍在跑旧版本：自动重启网关，状态卡和管理中心才会反映新版本。
                runCatching { MagpieController.control(MagpieController.Action.Restart) }
                break
            }
            if (exit != null && exit != 3) {
                Toast.makeText(context, "网关更新未完成（EXIT=$exit），详情见下方日志", Toast.LENGTH_LONG).show()
                break
            }
            if (exit == 3 && !sawBusy) {
                // 另一个更新进程在跑：不退出，继续跟它的下载进度。
                sawBusy = true
                Toast.makeText(context, "已有更新在跑，继续跟进进度", Toast.LENGTH_SHORT).show()
            }
            val bytes = updateProgress?.downloaded ?: 0L
            if (bytes == lastBytes && tail == lastTail) {
                idleTicks += 1
            } else {
                idleTicks = 0
                lastBytes = bytes
                lastTail = tail
            }
            if (idleTicks >= 150) {   // 3 分钟既没字节增长也没日志变化 → 认为卡死
                Toast.makeText(context, "更新似乎已停止（3 分钟无进展），详见下方日志", Toast.LENGTH_LONG).show()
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
        updateBusy = if (apply) "更新网关" else "检查更新"
        scope.launch {
            if (apply) {
                Toast.makeText(context, MagpieUpdater.startUpdate(), Toast.LENGTH_LONG).show()
                updateLog = MagpieUpdater.updateLogTail(6)
                updateProgress = null
                updating = true
            } else {
                val info = MagpieUpdater.check(status?.version.orEmpty())
                updateInfo = info
                updateCheckedAt = nowLabel()
                Toast.makeText(
                    context,
                    when {
                        info.error != null -> info.error
                        info.hasUpdate -> "网关可更新：${info.local} → ${info.remote}"
                        else -> "网关已是最新（${info.local}）"
                    },
                    Toast.LENGTH_LONG,
                ).show()
            }
            updateBusy = ""
        }
    }

    fun checkModuleUpdate() {
        if (moduleBusy) return
        moduleBusy = true
        scope.launch {
            val info = MagpieUpdater.checkModule()
            moduleInfo = info
            moduleCheckedAt = nowLabel()
            moduleBusy = false
            Toast.makeText(
                context,
                when {
                    info.error != null -> info.error
                    info.hasUpdate -> "模块包可更新：${info.local} → ${info.remote}"
                    else -> "模块包已是最新（${info.local}）"
                },
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    fun checkAllUpdates() {
        if (updateBusy.isNotEmpty() || moduleBusy) return
        updateBusy = "检查更新"
        moduleBusy = true
        scope.launch {
            // 顺序查两个远端（各自带重试），一起完成后统一清忙、给一条总结 Toast。
            val info = MagpieUpdater.check(status?.version.orEmpty())
            updateInfo = info
            updateCheckedAt = nowLabel()
            val minfo = MagpieUpdater.checkModule()
            moduleInfo = minfo
            updateBusy = ""
            moduleBusy = false
            Toast.makeText(
                context,
                when {
                    info.error != null && minfo.error != null -> info.error
                    info.error != null -> info.error
                    minfo.error != null -> minfo.error
                    info.hasUpdate && minfo.hasUpdate ->
                        "模块包与网关都有更新：模块包 ${minfo.local}→${minfo.remote} · 网关 ${info.local}→${info.remote}"
                    minfo.hasUpdate -> "模块包可更新：${minfo.local} → ${minfo.remote}"
                    info.hasUpdate -> "网关可更新：${info.local} → ${info.remote}"
                    else -> "模块包与网关都已是最新（${minfo.local} / ${info.local}）"
                },
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    MiuixScaffoldPage(title = "Magpie 网关", onBack = onBack) {
        // ── 状态卡（常驻）
        item(key = "status-card") {
            val current = status
            val uptimeLabel = rememberLiveUptime(current?.startedAtEpochSec ?: 0L, current?.uptime.orEmpty())
            EtaPreferenceGroup {
                EtaArrowPreference(
                    endActions = { StatusDot(statusDotColor(current, busy), Modifier.padding(start = 8.dp)) },
                    title = when {
                        current == null -> "正在读取…"
                        !current.installed -> "未安装"
                        current.error != null -> "状态读取异常"
                        current.running -> "运行中 · 已运行 $uptimeLabel"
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
                            "还没装：点「① 安装更新 → 在线安装」，或在 KSU/Magisk 里装模块"
                        current.error != null -> current.error + "\n" + modeLine(current)
                        current.running ->
                            "v${current.version} · pid ${current.pid} · ${current.mem}\n" + modeLine(current)
                        current.userStopped -> "网关被手动停止过，守护不会自动拉起\n" + modeLine(current)
                        else -> "已安装但没有进程在跑，点下面「启动网关」\n" + modeLine(current)
                    },
                    onClick = { if (busy == null && !refreshing) { refreshing = true; round += 1 } },
                )
            }
        }

        // ── 快捷操作：常驻展开，启停放第一项；运行日志已移到 ③，局域网中心去掉
        item(key = "shortcuts") {
            val current = status
            EtaPreferenceGroup {
                val running = current?.running == true
                EtaArrowPreference(
                    title = if (running) "停止网关" else "启动网关",
                    summary = if (running) {
                        "停掉 App 模式实例；守护会记住这次手动停止，不再自动拉起"
                    } else {
                        "拉起 App 模式实例（3445/3440）"
                    },
                ) {
                    if (running) perform(MagpieController.Action.Stop, "停止")
                    else perform(MagpieController.Action.Start, "启动")
                }
                EtaPreferenceDivider()
                EtaArrowPreference(
                    title = "管理中心",
                    summary = "App 内浏览器打开：插件市场、插件登录、路由、日志都在这",
                ) { openInAppBrowser(context, current?.let { it.webUrlKey.ifBlank { it.webUrl } }.orEmpty()) }
            }
        }

        // ── ① 安装更新
        item(key = "install-head") {
            val current = status
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = "① 安装更新",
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
                    expanded = showInstall,
                    onClick = {
                        showInstall = !showInstall
                        setMagpieGroupCollapsed(MAGPIE_GROUP_INSTALL, !showInstall)
                    },
                )
            }
        }
        if (showInstall) item(key = "install-body") {
            val current = status
            EtaPreferenceGroup {
                if (current?.appMode == true) {
                    // 已安装：一行同时给状态 / 位置 / 换目录入口，点整行换目录。
                    EtaArrowPreference(
                        title = "已安装（App 模式）",
                        summary = listOfNotNull(
                            installedModuleVersion.takeIf { it.isNotBlank() }?.let { "模块包 v${it.removePrefix("v")}" },
                            current.version.takeIf { it.isNotBlank() }?.let { "网关 $it" },
                            installedBunVersion.takeIf { it.isNotBlank() }?.let { "BUN $it" }
                                ?: "BUN 未安装",
                        ).joinToString(" · ") + "\n" +
                            MagpiePaths.root(),
                    ) { pickParentDir(uiContext) }
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "重新安装（覆盖）",
                        summary = buildString {
                            append("文件损坏或要换模块包时才用，会重新下载")
                            val size = formatBytes(moduleInfo?.zipBytes?.takeIf { it > 0L } ?: moduleZipBytes)
                            append(if (size.isBlank()) "整个模块包" else size)
                        },
                    ) { install() }
                } else {
                    EtaArrowPreference(
                        title = "在线安装（App 模式）",
                        summary = buildString {
                            append("下载模块包")
                            val size = formatBytes(moduleInfo?.zipBytes?.takeIf { it > 0L } ?: moduleZipBytes)
                            if (size.isNotBlank()) append("（$size）")
                            append("，装到 ${MagpiePaths.root()}，不写 /data/adb/modules")
                        },
                    ) { install() }
                }
                EtaPreferenceDivider()
                run {
                    val (dot, title, summary) = updateEntrySummary(
                        module = moduleInfo,
                        gateway = updateInfo,
                        checking = updateBusy == "检查更新" || moduleBusy,
                        checkedAt = updateCheckedAt,
                    )
                    EtaArrowPreference(
                        endActions = { dot?.let { StatusDot(it, Modifier.padding(start = 8.dp)) } },
                        title = title,
                        summary = summary,
                        onClick = { checkAllUpdates() },
                    )
                }
                if (moduleInfo?.hasUpdate == true || moduleInfo?.bunHasUpdate == true) {
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "更新模块包到 ${moduleInfo?.remote}",
                        summary = buildString {
                            append("覆盖安装模块包")
                            val size = formatBytes(moduleInfo?.zipBytes?.takeIf { it > 0L } ?: moduleZipBytes)
                            if (size.isNotBlank()) append("（$size）")
                            append("，失败自动回滚")
                        },
                    ) { install() }
                }
                if (updateInfo?.hasUpdate == true) {
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "更新网关到 ${updateInfo?.remote}",
                        summary = when {
                            updating -> {
                                val p = updateProgress
                                when {
                                    p != null && p.total > 0 ->
                                        "下载 ${p.percent}% · ${p.downloaded / 1048576} / ${p.total / 1048576} MB"
                                    // 上游没给资产大小时，至少把已下载量显示出来，别停在「准备下载…」
                                    p != null && p.downloaded > 0L ->
                                        "下载中 · 已下载 ${p.downloaded / 1048576} MB"
                                    else -> "准备下载…"
                                }
                            }
                            updateBusy == "更新网关" -> "正在后台更新…"
                            else -> buildString {
                                append("优先走网关内置更新（增量补丁），失败回退脚本")
                                val size = formatBytes(updateInfo?.expectedBytes ?: 0L)
                                if (size.isNotBlank()) append("（$size）")
                                append("，失败自动回滚")
                            }
                        },
                        onClick = { checkBodyUpdate(true) },
                    )
                }
                EtaPreferenceDivider()
                if (updateLog.isNotBlank()) {
                    EtaPreference(title = "更新日志", summary = updateLog)
                }
                EtaPreferenceDivider()
                EtaArrowPreference(
                    title = "模块下载页",
                    summary = "手动下载模块 ZIP 给 KSU / Magisk 用",
                ) { showModuleDownloadChannel(uiContext) }
            }
        }

        // ── ② 接入参数
        if (status != null) {
            item(key = "access-head") {
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "② 接入参数",
                        summary = if (showAccess) "已展开 · 点一下收起" else "已收起 · API 地址 / Key / 局域网",
                        expanded = showAccess,
                        onClick = {
                            showAccess = !showAccess
                            setMagpieGroupCollapsed(MAGPIE_GROUP_ACCESS, !showAccess)
                        },
                    )
                }
            }
            if (showAccess) item(key = "access-body") {
                val current = status
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "API 地址",
                        summary = current?.apiUrl.orEmpty().ifBlank { "—" },
                    ) { copyText(context, "API 地址", current?.apiUrl.orEmpty()) }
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

            // ── ③ 运行维护
            item(key = "runtime-head") {
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = "③ 运行维护",
                        summary = if (showRuntime) "已展开 · 点一下收起" else "已收起 · 退出 / 维护 / 数据",
                        expanded = showRuntime,
                        onClick = {
                            showRuntime = !showRuntime
                            setMagpieGroupCollapsed(MAGPIE_GROUP_RUNTIME, !showRuntime)
                        },
                    )
                }
            }
            if (showRuntime) item(key = "runtime-body") {
                val current = status
                EtaPreferenceGroup {
                    RuntimeSection("退出行为")
                    EtaSwitchPreference(
                        title = "退出时停止网关",
                        summary = "Fta 从最近任务移除时立刻停网关；下次打开 Fta 时自动重新启动",
                        checked = exitPolicy == MagpieLifecycle.POLICY_KILL,
                        onCheckedChange = { enabled ->
                            val next = if (enabled) MagpieLifecycle.POLICY_KILL else MagpieLifecycle.POLICY_NONE
                            MagpieLifecycle.setPolicy(context, next)
                            exitPolicy = next
                        },
                    )
                    EtaPreferenceDivider()
                    EtaSwitchPreference(
                        title = "退出后自动恢复网关",
                        summary = "每 5 分钟检查一次；Fta 进程被杀也能把网关拉起（需电池白名单）",
                        checked = exitPolicy == MagpieLifecycle.POLICY_REVIVE,
                        onCheckedChange = { enabled ->
                            val next = if (enabled) MagpieLifecycle.POLICY_REVIVE else MagpieLifecycle.POLICY_NONE
                            MagpieLifecycle.setPolicy(context, next)
                            exitPolicy = next
                        },
                    )
                    EtaPreferenceDivider()
                    RuntimeSection("维护")
                    EtaArrowPreference(title = "重启网关", summary = "改过 magpie.config 后用这个生效") {
                        perform(MagpieController.Action.Restart, "重启")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = "运行日志",
                        summary = "单独一页看，可刷新、复制、清空",
                    ) { onOpenLog() }
                    EtaPreferenceDivider()
                    if (current?.appMode == true) {
                        EtaArrowPreference(
                            title = "卸载 App 模式",
                            summary = "停网关并删除 ${MagpiePaths.root()}；KSU 模块不受影响",
                        ) { uninstall() }
                        EtaPreferenceDivider()
                    }
                    RuntimeSection("数据")
                    EtaPreference(
                        title = "备份数据",
                        summary = "配置/插件/登录态 → Download/FtaMagpie备份（约 4-5 MB）",
                        onClick = { runMagpieBackup(scope, context) },
                    )
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "恢复数据",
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
    val web = if (status.webPort > 0) " · 管理中心 ${status.webPort}" else ""
    return form + api + web
}

/** ③ 运行维护里的小节标题（MIUIX 皮肤没有现成组件，用主题色小字 + 行内布局）。 */
@Composable
private fun RuntimeSection(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp, start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold),
            color = MiuixTheme.colorScheme.primary,
        )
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
        Toast.makeText(context, "管理中心地址为空（先启动网关）", Toast.LENGTH_SHORT).show()
        return
    }
    val appContext = context.applicationContext
    runCatching {
        val session = BrowserSessionRegistry.get(BrowserSessionRegistry.MANUAL_SESSION_KEY)
        context.startActivity(
            AgentBrowserActivity.createIntent(context, BrowserSessionRegistry.MANUAL_SESSION_KEY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        Thread {
            // 等官方浏览器页面真正挂载（接管态置位）后再导航，避免 attachTo 打断刚开始的页面加载。
            val deadline = System.currentTimeMillis() + 5000L
            while (!session.snapshots.value.isUserControlling && System.currentTimeMillis() < deadline) {
                Thread.sleep(50L)
            }
            runCatching { session.navigateFromUser(appContext, url) }
        }.start()
    }.onFailure {
        Toast.makeText(context, "打不开：${it.message}", Toast.LENGTH_SHORT).show()
    }
}

/** 模块下载页：弹渠道选择，CNB 排第一（推荐），GitHub 原通道排第二。 */
private fun showModuleDownloadChannel(context: Context) {
    val host = context.findActivity() ?: context
    val labels = arrayOf("CNB（推荐，国内直连）", "GitHub（原渠道）")
    try {
        android.app.AlertDialog.Builder(host)
            .setTitle("模块下载渠道")
            .setItems(labels) { _, which ->
                openUrl(context, if (which == 0) MODULE_RELEASES_CNB_URL else MODULE_RELEASES_URL)
            }
            .setNegativeButton("取消", null)
            .show()
    } catch (failure: RuntimeException) {
        Toast.makeText(context, "界面已离开，稍后再试", Toast.LENGTH_SHORT).show()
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
private fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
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


/** 合并「检测更新」入口的展示：黄点=有更新，绿点=都已最新；返回 (圆点, 标题, 摘要)。 */
private fun updateEntrySummary(
    module: MagpieUpdater.ModuleInfo?,
    gateway: MagpieUpdater.Info?,
    checking: Boolean,
    checkedAt: String,
): Triple<Color?, String, String> {
    val m = module?.takeIf { it.hasUpdate }
    val g = gateway?.takeIf { it.hasUpdate }
    val b = module?.takeIf { it.bunHasUpdate }
    val anyUpdate = m != null || g != null || b != null
    val dot = when {
        anyUpdate -> Color(0xFFFFCC00)
        module != null && gateway != null && module.error == null && gateway.error == null && !checking ->
            Color(0xFF34C759)
        else -> null
    }
    val title = if (anyUpdate) "检测到更新" else "检测更新"
    val summary = when {
        checking -> "正在检查模块包与网关版本…"
        module?.error != null && gateway?.error != null -> "模块包：${module.error}；网关：${gateway.error}"
        module?.error != null -> "模块包：${module.error} · 网关：${gatewayStatus(gateway)}"
        gateway?.error != null -> "网关：${gateway.error} · 模块包：${moduleStatus(module)}"
        // 三项都可能有更新，按命中拼一句；BUN 只能随模块包更新，提示里点明。
        m != null || g != null || b != null -> listOfNotNull(
            m?.let { "模块包 ${it.local}→${it.remote}" },
            g?.let { "网关 ${it.local}→${it.remote}" },
            b?.let { "BUN ${it.bunLocal}→${it.bunRemote}（随模块包）" },
        ).joinToString(" · ") + "，点一下分别更新" +
            (module?.error?.let { " · 模块包：$it" } ?: "")
        module != null && gateway != null -> buildString {
            append("模块包已最新（").append(module.local).append("）· 网关已最新（").append(gateway.local).append("）")
            if (module.bunLocal.isNotBlank()) {
                append(" · BUN ").append(module.bunLocal)
                if (module.bunRemote.isBlank()) append("（上游未声明）")
            }
        }
        else -> "点一下检查模块包与网关"
    } + (if (checkedAt.isNotBlank() && !checking) " · 上次检查 $checkedAt" else "")
    return Triple(dot, title, summary)
}

private fun gatewayStatus(info: MagpieUpdater.Info?): String = when {
    info == null -> "未检查"
    info.error != null -> info.error
    info.hasUpdate -> "${info.local}→${info.remote} 可更新"
    else -> "已最新（${info.local}）"
}

private fun moduleStatus(info: MagpieUpdater.ModuleInfo?): String = when {
    info == null -> "未检查"
    info.error != null -> info.error
    info.hasUpdate -> "${info.local}→${info.remote} 可更新"
    else -> "已最新（${info.local}）"
}

private fun updateDotColor(info: MagpieUpdater.Info?): Color = when {
    info == null -> Color(0xFF9E9E9E)
    info.error != null -> Color(0xFFFF5252)
    info.hasUpdate -> Color(0xFFFFCC00)
    else -> Color(0xFF34C759)
}

/**
 * 字节数 → 「88.0 MB」。界面上的「约 XX MB」全部用它，数据来自 update.json 的
 * zipSize 或 HEAD 到的 Content-Length，不写死数字。
 */
private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / 1048576.0
    return if (mb >= 10) "${mb.toInt()} MB" else String.format(java.util.Locale.US, "%.1f MB", mb)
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
    // 「已安装」行要显示模块包版本（module.prop 的 version=），
    // status.version 只是网关二进制版本（0.1.x），两者不同。
    var installedModuleVersion by remember { mutableStateOf("") }
    var installedBunVersion by remember { mutableStateOf("") }
    // 未安装时也要显示包大小（在线安装入口），所以独立存一份
    var moduleZipBytes by remember { mutableStateOf(0L) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<MagpieInstaller.Progress?>(null) }
    var updateInfo by remember { mutableStateOf<MagpieUpdater.Info?>(null) }
    var updateBusy by remember { mutableStateOf("") }
    var updateLog by remember { mutableStateOf("") }
    var updateCheckedAt by remember { mutableStateOf("") }
    var updating by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf<MagpieUpdater.DownloadProgress?>(null) }
    // 模块包更新（脚本/webroot/补丁改了但 bin 没动的情况，本体检查看不出来）
    var moduleInfo by remember { mutableStateOf<MagpieUpdater.ModuleInfo?>(null) }
    var moduleBusy by remember { mutableStateOf(false) }
    var moduleCheckedAt by remember { mutableStateOf("") }
    var round by remember { mutableStateOf(0) }
    var exitPolicy by remember { mutableStateOf(MagpieLifecycle.policy(context)) }
    var installSeeded by remember { mutableStateOf(false) }
    var showInstall by remember { mutableStateOf(MAGPIE_GROUP_INSTALL !in magpieCollapsedGroups()) }
    var showAccess by remember { mutableStateOf(MAGPIE_GROUP_ACCESS !in magpieCollapsedGroups()) }
    var showKey by remember { mutableStateOf(false) }
    var showRuntime by remember { mutableStateOf(MAGPIE_GROUP_RUNTIME !in magpieCollapsedGroups()) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(round) {
        try {
            val current = MagpieController.status()
            status = current
            if (current.installed) {
                installedModuleVersion = MagpieInstaller.installedVersion()
                installedBunVersion = MagpieInstaller.installedBunVersion()
            }
            if (moduleZipBytes <= 0L) {
                moduleZipBytes = MagpieInstaller.latestZipSize()
            }
            if (!installSeeded) {
                // 只在 prefs 里还没有记录时按是否已装给一次默认；之后以用户选择为准。
                if (io.github.mangi.eta.config.Prefs.localAgentPreferences()
                        ?.contains(io.github.mangi.eta.config.Prefs.Keys.AGENT_MAGPIE_COLLAPSED_GROUPS) != true
                ) {
                    showInstall = !current.installed
                }
                installSeeded = true
            }
            if (current.installed && updateInfo?.local != current.version) {
                updateInfo = MagpieUpdater.check(current.version)
                updateCheckedAt = nowLabel()
            }
            // 已有更新在跑（比如上次点完退出去了）→ 直接接管进度显示
            if (current.installed && !updating) {
                val total = updateInfo?.expectedBytes ?: 0L
                if (MagpieUpdater.isUpdateRunning(total)) {
                    updateProgress = MagpieUpdater.downloadProgress(total)
                    updateLog = MagpieUpdater.updateLogTail(6)
                    updating = true
                }
            }
            if (current.installed && moduleInfo == null && !moduleBusy) {
                moduleBusy = true
                moduleInfo = MagpieUpdater.checkModule()
                moduleCheckedAt = nowLabel()
                moduleBusy = false
            }
            if (!current.installed) updateInfo = null
        } finally {
            refreshing = false
        }
    }
    LaunchedEffect(updating) {
        if (!updating) return@LaunchedEffect
        val total = updateInfo?.expectedBytes ?: 0L
        // 只要还在下载就一直转，不再 600 秒硬停（92 MB 慢时确实可能超 10 分钟）。
        // 退出条件只有三个：EXIT=0 成功、其它非 3 的 EXIT 失败、或连续 3 分钟毫无变化。
        var idleTicks = 0
        var lastBytes = -1L
        var lastTail = ""
        var sawBusy = false
        while (true) {
            delay(1200)
            val fresh = MagpieUpdater.downloadProgress(total)
            val prev = updateProgress
            // 下载完成后脚本会把 magpie.dl 挪走/删掉，stat 立刻回 0 ——
            // 不能把已经跑过的进度打回 0%，沿用上一次的进度。
            updateProgress = if (prev != null && prev.downloaded > 0L && fresh.downloaded == 0L) prev else fresh
            val tail = MagpieUpdater.updateLogTail(6)
            if (tail.contains("下载成功") && (updateProgress?.percent ?: 0) < 100) {
                updateProgress = MagpieUpdater.DownloadProgress(total, total, 100)
            }
            updateLog = tail
            val exit = MagpieUpdater.exitCodeOf(tail)
            if (exit == 0) {
                updateLog = ""
                updateInfo = null
                updateCheckedAt = nowLabel()
                Toast.makeText(context, "网关已更新", Toast.LENGTH_SHORT).show()
                // 二进制已替换但旧进程仍在跑旧版本：自动重启网关，状态卡和管理中心才会反映新版本。
                runCatching { MagpieController.control(MagpieController.Action.Restart) }
                break
            }
            if (exit != null && exit != 3) {
                Toast.makeText(context, "网关更新未完成（EXIT=$exit），详情见下方日志", Toast.LENGTH_LONG).show()
                break
            }
            if (exit == 3 && !sawBusy) {
                // 另一个更新进程在跑：不退出，继续跟它的下载进度。
                sawBusy = true
                Toast.makeText(context, "已有更新在跑，继续跟进进度", Toast.LENGTH_SHORT).show()
            }
            val bytes = updateProgress?.downloaded ?: 0L
            if (bytes == lastBytes && tail == lastTail) {
                idleTicks += 1
            } else {
                idleTicks = 0
                lastBytes = bytes
                lastTail = tail
            }
            if (idleTicks >= 150) {   // 3 分钟既没字节增长也没日志变化 → 认为卡死
                Toast.makeText(context, "更新似乎已停止（3 分钟无进展），详见下方日志", Toast.LENGTH_LONG).show()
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
        updateBusy = if (apply) "更新网关" else "检查更新"
        scope.launch {
            if (apply) {
                Toast.makeText(context, MagpieUpdater.startUpdate(), Toast.LENGTH_LONG).show()
                updateLog = MagpieUpdater.updateLogTail(6)
                updateProgress = null
                updating = true
            } else {
                val info = MagpieUpdater.check(status?.version.orEmpty())
                updateInfo = info; updateCheckedAt = nowLabel()
                Toast.makeText(context, when {
                    info.error != null -> info.error
                    info.hasUpdate -> "网关可更新：${info.local} → ${info.remote}"
                    else -> "网关已是最新（${info.local}）"
                }, Toast.LENGTH_LONG).show()
            }
            updateBusy = ""
        }
    }

    fun checkModuleUpdate() {
        if (moduleBusy) return
        moduleBusy = true
        scope.launch {
            val info = MagpieUpdater.checkModule()
            moduleInfo = info
            moduleCheckedAt = nowLabel()
            moduleBusy = false
            Toast.makeText(
                context,
                when {
                    info.error != null -> info.error
                    info.hasUpdate -> "模块包可更新：${info.local} → ${info.remote}"
                    else -> "模块包已是最新（${info.local}）"
                },
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    fun checkAllUpdates() {
        if (updateBusy.isNotEmpty() || moduleBusy) return
        updateBusy = "检查更新"
        moduleBusy = true
        scope.launch {
            // 顺序查两个远端（各自带重试），一起完成后统一清忙、给一条总结 Toast。
            val info = MagpieUpdater.check(status?.version.orEmpty())
            updateInfo = info
            updateCheckedAt = nowLabel()
            val minfo = MagpieUpdater.checkModule()
            moduleInfo = minfo
            updateBusy = ""
            moduleBusy = false
            Toast.makeText(
                context,
                when {
                    info.error != null && minfo.error != null -> info.error
                    info.error != null -> info.error
                    minfo.error != null -> minfo.error
                    info.hasUpdate && minfo.hasUpdate ->
                        "模块包与网关都有更新：模块包 ${minfo.local}→${minfo.remote} · 网关 ${info.local}→${info.remote}"
                    minfo.hasUpdate -> "模块包可更新：${minfo.local} → ${minfo.remote}"
                    info.hasUpdate -> "网关可更新：${info.local} → ${info.remote}"
                    else -> "模块包与网关都已是最新（${minfo.local} / ${info.local}）"
                },
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val current = status
    val uptimeLabel = rememberLiveUptime(current?.startedAtEpochSec ?: 0L, current?.uptime.orEmpty())
    CouiScaffoldPage(title = "Magpie 网关", onBack = onBack) {
        CouiPreferenceGroup {
            item {
                CouiPreference(
                    title = when {
                        current == null -> "正在读取…"
                        !current.installed -> "未安装"
                        current.error != null -> "状态读取异常"
                        current.running -> "运行中 · 已运行 $uptimeLabel"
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
                        current.userStopped -> "网关被手动停止过，守护不会自动拉起\n" + modeLine(current)
                        else -> "服务没在跑，点「启动网关」\n" + modeLine(current)
                    },
                    trailing = { StatusDot(statusDotColor(current, busy), Modifier.padding(start = 8.dp)) },
                    onClick = { if (busy == null && !refreshing) { refreshing = true; round += 1 } },
                )
            }
        }
        CouiPreferenceGroup(title = "快捷操作") {
            item {
                val running = status?.running == true
                CouiPreference(title = if (running) "停止网关" else "启动网关",
                    summary = if (running) "手动停止后守护不再拉起" else "拉起 App 模式实例（3445/3440）",
                    onClick = { if (running) perform(MagpieController.Action.Stop, "停止") else perform(MagpieController.Action.Start, "启动") })
            }
            item {
                CouiPreference(title = "管理中心", summary = "App 内浏览器：插件市场、登录、路由",
                    onClick = { openInAppBrowser(context, status?.let { it.webUrlKey.ifBlank { it.webUrl } }.orEmpty()) })
            }
        }
        CouiPreferenceGroup(title = "① 安装更新", collapsible = true, collapsed = !showInstall,
            onToggleCollapse = {
                showInstall = !showInstall
                setMagpieGroupCollapsed(MAGPIE_GROUP_INSTALL, !showInstall)
            }) {
            if (current?.appMode == true) {
                item {
                    CouiPreference(title = "已安装（App 模式）",
                        summary = listOfNotNull(
                            installedModuleVersion.takeIf { it.isNotBlank() }?.let { "模块包 v${it.removePrefix("v")}" },
                            current?.version?.takeIf { it.isNotBlank() }?.let { "网关 $it" },
                            installedBunVersion.takeIf { it.isNotBlank() }?.let { "BUN $it" }
                                ?: "BUN 未安装",
                        ).joinToString(" · ") + "\n" +
                            MagpiePaths.root(),
                        onClick = { pickParentDir(uiContext) })
                }
                item {
                    CouiPreference(title = "重新安装（覆盖）",
                        summary = buildString {
                            append("文件损坏或要换模块包时才用，会重新下载")
                            val size = formatBytes(moduleInfo?.zipBytes?.takeIf { it > 0L } ?: moduleZipBytes)
                            append(if (size.isBlank()) "整个模块包" else size)
                        },
                        onClick = { install() })
                }
            } else {
                item {
                    CouiPreference(title = "在线安装（App 模式）",
                        summary = buildString {
                            append("下载模块包")
                            val size = formatBytes(moduleInfo?.zipBytes?.takeIf { it > 0L } ?: moduleZipBytes)
                            if (size.isNotBlank()) append("（$size）")
                            append("，装到 ${MagpiePaths.root()}，不写 /data/adb/modules")
                        },
                        onClick = { install() })
                }
            }
            item {
                val (dot, title, summary) = updateEntrySummary(
                    module = moduleInfo,
                    gateway = updateInfo,
                    checking = updateBusy == "检查更新" || moduleBusy,
                    checkedAt = updateCheckedAt,
                )
                CouiPreference(
                    title = title,
                    summary = summary,
                    trailing = { dot?.let { StatusDot(it, Modifier.padding(start = 8.dp)) } },
                    onClick = { checkAllUpdates() },
                )
            }
            if (moduleInfo?.hasUpdate == true || moduleInfo?.bunHasUpdate == true) {
                item {
                    CouiPreference(title = "更新模块包到 ${moduleInfo?.remote}",
                        summary = buildString {
                            append("覆盖安装模块包")
                            val size = formatBytes(moduleInfo?.zipBytes?.takeIf { it > 0L } ?: moduleZipBytes)
                            if (size.isNotBlank()) append("（$size）")
                            append("，失败自动回滚")
                        },
                        onClick = { install() })
                }
            }
            if (updateInfo?.hasUpdate == true) {
                item {
                    CouiPreference(title = "更新网关到 ${updateInfo?.remote}",
                        summary = if (updating) {
                            val p = updateProgress
                            when {
                                p != null && p.total > 0 -> "下载 ${p.percent}% · ${p.downloaded / 1048576} / ${p.total / 1048576} MB"
                                p != null && p.downloaded > 0L -> "下载中 · 已下载 ${p.downloaded / 1048576} MB"
                                else -> "准备下载…"
                            }
                        } else buildString {
                            append("后台下载替换 bin/magpie")
                            val size = formatBytes(updateInfo?.expectedBytes ?: 0L)
                            if (size.isNotBlank()) append("（$size）")
                            append("，失败自动回滚")
                        },
                        onClick = { checkBodyUpdate(true) })
                }
            }
            if (updateLog.isNotBlank()) {
                item { CouiPreference(title = "更新日志", summary = updateLog, showChevron = false) }
            }
            item { CouiPreference(title = "模块下载页", summary = "手动下载 ZIP 给 KSU / Magisk 用", onClick = { showModuleDownloadChannel(uiContext) }) }
        }
        CouiPreferenceGroup(title = "② 接入参数", collapsible = true, collapsed = !showAccess,
            onToggleCollapse = {
                showAccess = !showAccess
                setMagpieGroupCollapsed(MAGPIE_GROUP_ACCESS, !showAccess)
            }) {
            item {
                CouiPreference(title = "API 地址", summary = current?.apiUrl.orEmpty().ifBlank { "—" },
                    onClick = { copyText(context, "API 地址", current?.apiUrl.orEmpty()) })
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
        CouiPreferenceGroup(title = "③ 运行维护", collapsible = true, collapsed = !showRuntime,
            onToggleCollapse = {
                showRuntime = !showRuntime
                setMagpieGroupCollapsed(MAGPIE_GROUP_RUNTIME, !showRuntime)
            }) {
            item { CouiSectionTitle(text = "退出行为") }
            item {
                CouiSwitchPreference(
                    title = "退出时停止网关",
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
                    title = "退出后自动恢复网关",
                    summary = "每 5 分钟检查一次；Fta 进程被杀也能拉起（需电池白名单）",
                    checked = exitPolicy == MagpieLifecycle.POLICY_REVIVE,
                    onCheckedChange = {
                        val next = if (it) MagpieLifecycle.POLICY_REVIVE else MagpieLifecycle.POLICY_NONE
                        MagpieLifecycle.setPolicy(context, next)
                        exitPolicy = next
                    },
                )
            }
            item { CouiSectionTitle(text = "维护") }
            item { CouiPreference(title = "重启网关", summary = "改过 magpie.config 后用这个生效", onClick = { perform(MagpieController.Action.Restart, "重启") }) }
            item { CouiPreference(title = "运行日志", summary = "单独一页看，可刷新、复制、清空", onClick = onOpenLog) }
            if (current?.appMode == true) {
                item { CouiPreference(title = "卸载 App 模式", summary = "停网关并删除 ${MagpiePaths.root()}；KSU 模块不受影响", onClick = { uninstall() }) }
            }
            item { CouiSectionTitle(text = "数据") }
            item { CouiPreference(title = "备份数据", summary = "配置/插件/登录态 → Download/FtaMagpie备份（约 4-5 MB）", onClick = { runMagpieBackup(scope, context) }) }
            item { CouiPreference(title = "恢复数据", summary = "选 Download/FtaMagpie备份 里的 .tgz，恢复后自动重启", onClick = { showMagpieRestore(uiContext, context, scope) }) }
        }
        CouiPageBottomSpacer()
    }
}

/** 单独备份数据（不走 Fta 全量包）。 */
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

/**
 * 网关运行时长：status.json 的 uptime 只是启动时写死的快照，这里用 startedAt 每秒本地推算，
 * 面板不用轮询也能持续走秒。startedAt 缺失时退回服务端原文。
 */
@Composable
private fun rememberLiveUptime(startedAtEpochSec: Long, fallback: String): String {
    if (startedAtEpochSec <= 0L) return fallback
    var label by remember(startedAtEpochSec) { mutableStateOf(formatUptime(startedAtEpochSec)) }
    LaunchedEffect(startedAtEpochSec) {
        while (true) {
            label = formatUptime(startedAtEpochSec)
            delay(1_000L)
        }
    }
    return label
}

private fun formatUptime(startedAtEpochSec: Long): String {
    val total = ((System.currentTimeMillis() / 1_000L) - startedAtEpochSec).coerceAtLeast(0L)
    return when {
        total < 60L -> "$total 秒"
        total < 3_600L -> "${total / 60L} 分 ${total % 60L} 秒"
        else -> "${total / 3_600L} 小时 ${(total % 3_600L) / 60L} 分"
    }
}
