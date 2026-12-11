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
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import kotlinx.coroutines.launch

/** 模块下载页：没装模块时给一条出去的路，不内置 78 MB 的模块包。 */
private const val MODULE_RELEASES_URL = "https://github.com/mariusarva/magpie/releases"

/**
 * Magpie AI 网关（KernelSU / Magisk 模块）控制面。
 *
 * 只读写模块自己的脚本与 webroot 文件，不碰模块本体；模块没装时给出下载指引。
 */
@Composable
internal fun MagpieScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var status by remember { mutableStateOf<MagpieController.Status?>(null) }
    var logs by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var round by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(round) {
        status = MagpieController.status()
        logs = MagpieController.logs(60)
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

    MiuixScaffoldPage(title = "Magpie 网关", onBack = onBack) {
        item(key = "magpie-head") {
            val current = status
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = when {
                        current == null -> "正在读取…"
                        !current.installed -> "● 未安装模块"
                        current.error != null -> "● 状态读取异常"
                        current.running -> "✔ 运行中"
                        current.userStopped -> "● 已手动停止"
                        else -> "✘ 未运行"
                    },
                    summary = when {
                        busy != null -> "正在$busy…"
                        current == null -> "读取 /data/adb/modules/magpie 的状态"
                        !current.installed ->
                            "没找到 $MODULE_DIR。到 Releases 下载 magpie-v2.x.zip，用 KernelSU / Magisk 管理器安装后回到这里"
                        current.error != null -> current.error
                        current.running ->
                            "v${current.version} · pid ${current.pid} · ${current.mem} · 已运行 ${current.uptime}"
                        current.userStopped ->
                            "服务被手动停止过，开机不会再自动拉起。点「启动」恢复"
                        else -> "模块已装但没有进程在跑。点「启动」拉起"
                    },
                    onClick = {
                        if (current?.installed != true) {
                            openUrl(context, MODULE_RELEASES_URL)
                        } else {
                            round += 1
                        }
                    },
                )
            }
        }

        val installed = status?.installed == true
        if (installed) {
            item(key = "magpie-actions-head") {
                EtaPreferenceGroup {
                    EtaPreference(
                        title = "启停",
                        summary = "跑的是模块自带脚本，日志落在 /data/adb/magpie/run",
                    )
                }
            }
            item(key = "magpie-actions") {
                EtaPreferenceGroup {
                    EtaArrowPreference(title = "启动服务", summary = "sh scripts/magpie.service start") {
                        perform(MagpieController.Action.Start, "启动")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "停止服务", summary = "会退出网关、插件宿主与守护，开机也不再自动拉起") {
                        perform(MagpieController.Action.Stop, "停止")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "重启服务", summary = "改过 magpie.config 后用这个生效") {
                        perform(MagpieController.Action.Restart, "重启")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "清空日志", summary = "只删 run/magpie.log 的内容，不动归档") {
                        perform(MagpieController.Action.ClearLog, "清空日志")
                    }
                    EtaPreferenceDivider()
                    EtaArrowPreference(title = "刷新状态", summary = "重跑 scripts/status.sh 更新面板状态文件") {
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
                        summary = if (schedule?.startEnabled == true) {
                            "${schedule.startTime} 已开启"
                        } else {
                            "未开启"
                        },
                    )
                    EtaPreferenceDivider()
                    EtaPreference(
                        title = "每日停止",
                        summary = if (schedule?.stopEnabled == true) {
                            "${schedule.stopTime} 已开启"
                        } else {
                            "未开启"
                        },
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
                    EtaArrowPreference(
                        title = "运行日志",
                        summary = "最近 60 行 · 点一下刷新",
                        onClick = { round += 1 },
                    )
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
