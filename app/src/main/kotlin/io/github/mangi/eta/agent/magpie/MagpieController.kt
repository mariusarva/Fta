package io.github.mangi.eta.agent.magpie

import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Magpie AI 网关的控制面，支持两种安装形态：
 *
 * - **模块模式**：KSU/Magisk 模块，目录 `/data/adb/modules/magpie`，数据 `/data/adb/magpie`
 * - **App 模式**：由 [MagpieInstaller] 在线装到 `/data/local/tmp/eta-magpie`，不进 `/data/adb/modules`
 *
 * 只调用磁盘上的固定脚本，不接受外部拼接的命令；读取面是模块自己写的 status/schedule JSON。
 */
internal object MagpieController {

    private const val MODULE_DIR = "/data/adb/modules/magpie"
    private const val MODULE_DATA = "/data/adb/magpie"

    /** 一次读取用 SOH 分段，避免和 JSON 内容撞标记。 */
    private const val SEP = "\u0001"

    enum class Action { Start, Stop, Restart, Refresh, ClearLog }

    /** App 模式与模块模式的路径差一处，其余脚本名一致。 */
    private data class Layout(
        val moduleDir: String,
        val dataDir: String,
        val appMode: Boolean,
    ) {
        val moduleProp = "$moduleDir/module.prop"
        val serviceScript = "$moduleDir/scripts/magpie.service"
        val statusScript = "$moduleDir/scripts/status.sh"
        val logClearScript = "$moduleDir/scripts/magpie-log-clear.sh"
        val statusJson = "$moduleDir/webroot/status.json"
        val scheduleJson = "$moduleDir/webroot/schedule.json"
        val logFile = "$dataDir/run/magpie.log"
        val stoppedFlag = "$dataDir/run/.user_stopped"
    }

    private val appLayout = Layout(MagpieInstaller.ROOT, MagpieInstaller.ROOT, appMode = true)
    private val moduleLayout = Layout(MODULE_DIR, MODULE_DATA, appMode = false)

    data class Schedule(
        val startEnabled: Boolean = false,
        val startTime: String = "",
        val stopEnabled: Boolean = false,
        val stopTime: String = "",
        val nextAction: String = "",
        val nextEpoch: Long = 0L,
    )

    data class Status(
        val installed: Boolean = false,
        val running: Boolean = false,
        val appMode: Boolean = false,
        val moduleMode: Boolean = false,
        val version: String = "",
        val pid: String = "",
        val uptime: String = "",
        val mem: String = "",
        val apiPort: Int = 0,
        val webPort: Int = 0,
        val apiUrl: String = "",
        val apiKey: String = "",
        val webUrl: String = "",
        val webUrlKey: String = "",
        val lanOpen: Boolean = false,
        val lanWebUrl: String = "",
        val lanApiUrl: String = "",
        val updated: String = "",
        val userStopped: Boolean = false,
        val schedule: Schedule = Schedule(),
        val error: String? = null,
    )

    /** 优先 App 模式，其次 KSU 模块。 */
    private suspend fun resolveLayout(): Layout? {
        // 别用退出码判断：模块被删后最后一条 test 会失败，整条命令退出码 1，
        // 但 App 模式的 APP 标记照样打出来了（实测 `APP` + exit=1），
        // 以前要求 result.ok 就会误判成「未安装」。
        val command = "test -f ${appLayout.moduleProp} && echo APP; " +
            "test -f ${moduleLayout.moduleProp} && echo MODULE; exit 0"
        val result = run(command, 12_000L, 8 * 1024)
        val text = result.stdout
        return when {
            text.contains("APP") -> appLayout
            text.contains("MODULE") -> moduleLayout
            else -> null
        }
    }

    /** 当前生效的模块目录（App 模式或 KSU 模块），给插件管理拼 CLI 路径用。 */
    suspend fun moduleDirOrNull(): String? = withContext(Dispatchers.IO) { resolveLayout()?.moduleDir }

    /** 当前生效的数据目录：脚本配置、插件清单、日志都在它下面。 */
    suspend fun dataDirOrNull(): String? = withContext(Dispatchers.IO) { resolveLayout()?.dataDir }

    suspend fun status(): Status = withContext(Dispatchers.IO) {
        val layout = resolveLayout() ?: return@withContext Status(
            installed = false,
            error = "两种形态都没装：App 模式可在本页在线安装，模块模式请用 KSU/Magisk 管理器装",
        )
        val command = buildString {
            append("printf '\\001'; cat ").append(layout.statusJson).append(" 2>/dev/null; ")
            append("printf '\\001'; cat ").append(layout.scheduleJson).append(" 2>/dev/null; ")
            append("printf '\\001'; test -f ").append(layout.stoppedFlag).append(" && echo 1 || echo 0; ")
            append("printf '\\001'")
        }
        val result = run(command, 20_000L, 64 * 1024)
        if (!result.ok) {
            return@withContext Status(
                installed = true,
                appMode = layout.appMode,
                moduleMode = !layout.appMode,
                error = result.errorCode.ifBlank { "root 执行失败（exit=${result.exitCode}）" },
            )
        }
        val parts = result.stdout.split(SEP)
        if (parts.size < 5) {
            return@withContext Status(
                installed = true,
                appMode = layout.appMode,
                moduleMode = !layout.appMode,
                error = "状态文件不完整，可能还没启动过",
            )
        }
        val statusJson = runCatching { JSONObject(parts[1].trim()) }.getOrNull()
        val scheduleJson = runCatching { JSONObject(parts[2].trim()) }.getOrNull()
        val stopped = parts[3].trim() == "1"
        val schedule = if (scheduleJson == null) Schedule() else Schedule(
            startEnabled = scheduleJson.optInt("startEnabled", 0) != 0,
            startTime = scheduleJson.optString("startTime", ""),
            stopEnabled = scheduleJson.optInt("stopEnabled", 0) != 0,
            stopTime = scheduleJson.optString("stopTime", ""),
            nextAction = scheduleJson.optString("nextAction", ""),
            nextEpoch = scheduleJson.optLong("nextEpoch", 0L),
        )
        if (statusJson == null) {
            return@withContext Status(
                installed = true,
                appMode = layout.appMode,
                moduleMode = !layout.appMode,
                userStopped = stopped,
                schedule = schedule,
                error = "读不到 status.json（服务还没跑过）",
            )
        }
        Status(
            installed = true,
            running = statusJson.optBoolean("running", false),
            appMode = layout.appMode,
            moduleMode = !layout.appMode,
            version = statusJson.optString("version", ""),
            pid = statusJson.optString("pid", ""),
            uptime = statusJson.optString("uptime", ""),
            mem = statusJson.optString("mem", ""),
            apiPort = statusJson.optInt("apiPort", 0),
            webPort = statusJson.optInt("webPort", 0),
            apiUrl = statusJson.optString("apiUrl", ""),
            apiKey = statusJson.optString("apiKey", ""),
            webUrl = statusJson.optString("webUrl", ""),
            webUrlKey = statusJson.optString("webUrlKey", ""),
            lanOpen = statusJson.optBoolean("lanOpen", false),
            lanWebUrl = statusJson.optString("lanWebUrl", ""),
            lanApiUrl = statusJson.optString("lanApiUrl", ""),
            updated = statusJson.optString("updated", ""),
            userStopped = stopped,
            schedule = schedule,
        )
    }

    /** 执行启停或维护动作；动作固定，不接受调用方传入任意脚本片段。 */
    suspend fun control(action: Action): String = withContext(Dispatchers.IO) {
        val layout = resolveLayout() ?: return@withContext "两种形态都没装，先安装"
        val command = when (action) {
            // App 模式先写停止标记再停：守护据此不再自动拉起（模块模式的标记语义不同，不动）
            Action.Stop -> if (layout.appMode) {
                "touch ${layout.stoppedFlag}; sh ${layout.serviceScript} stop"
            } else {
                "sh ${layout.serviceScript} stop"
            }
            Action.Start -> {
                if (layout.appMode) "rm -f ${layout.stoppedFlag}; " + "sh ${layout.serviceScript} start"
                else "sh ${layout.serviceScript} start"
            }
            Action.Restart -> if (layout.appMode) {
                // 手动停止会写 .user_stopped；重启不清掉的话 watchdog/复活器永远不再拉起
                "rm -f ${layout.stoppedFlag}; sh ${layout.serviceScript} restart"
            } else {
                "sh ${layout.serviceScript} restart"
            }
            Action.Refresh -> "sh ${layout.statusScript}"
            Action.ClearLog -> "sh ${layout.logClearScript}"
        }
        val longAction = action == Action.Start || action == Action.Stop || action == Action.Restart
        val timeout = if (longAction) 45_000L else 20_000L
        val result = run(command, timeout, 32 * 1024)
        if (!result.ok) {
            return@withContext when {
                result.timedOut -> "超时：${nameOf(action)} ${timeout / 1000} 秒内没返回"
                result.errorCode.isNotBlank() -> "失败：${result.errorCode}"
                else -> "失败（exit=${result.exitCode}）：${result.stderr.trim().take(300)}"
            }
        }
        val tail = result.stdout.trim()
        if (tail.isEmpty()) "已执行「${nameOf(action)}」" else "已执行「${nameOf(action)}」：${tail.lineSequence().last().take(300)}"
    }

    /** 读日志尾部。lines 夹到 20..500。 */
    suspend fun logs(lines: Int = 60): String = withContext(Dispatchers.IO) {
        val layout = resolveLayout() ?: return@withContext "没有安装，读不到日志"
        val count = lines.coerceIn(20, 500)
        val result = run("tail -n $count ${layout.logFile} 2>/dev/null", 15_000L, 256 * 1024)
        when {
            !result.ok -> "读取失败：${result.errorCode.ifBlank { "exit=${result.exitCode}" }}"
            result.stdout.isBlank() -> "（日志为空，服务可能还没启动过）"
            else -> result.stdout.trimEnd()
        }
    }

    private fun nameOf(action: Action): String = when (action) {
        Action.Start -> "启动"
        Action.Stop -> "停止"
        Action.Restart -> "重启"
        Action.Refresh -> "刷新状态"
        Action.ClearLog -> "清空日志"
    }

    private suspend fun run(command: String, timeoutMs: Long, maxBytes: Int) =
        withContext(Dispatchers.IO) {
            val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
            try {
                executor.execute(command, timeoutMillis = timeoutMs, maxOutputBytes = maxBytes)
            } finally {
                executor.close()
            }
        }
}
