package io.github.mangi.eta.agent.magpie

import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Magpie AI 网关（KernelSU / Magisk 模块）的控制面。
 *
 * 只调用模块自带的固定脚本，不接受外部拼接的命令：
 * - `scripts/magpie.service {start|stop|restart|status}`
 * - `scripts/status.sh` 刷新 `webroot/status.json`
 * - `scripts/magpie-log-clear.sh` 清空日志
 *
 * 读取面（全部在 /data/adb 下，必须走 root）：
 * - `webroot/status.json`：running / version / pid / uptime / mem / 端口 / apiKey / 面板地址
 * - `webroot/schedule.json`：定时启停的开关、时间与下一次动作
 * - `run/.user_stopped`：用户手动停止标记（开机不自动拉起）
 * - `run/magpie.log`：运行日志
 */
internal object MagpieController {

    const val MODULE_DIR = "/data/adb/modules/magpie"
    const val DATA_DIR = "/data/adb/magpie"

    private const val WEB_ROOT = "$MODULE_DIR/webroot"
    private const val MODULE_PROP = "$MODULE_DIR/module.prop"
    private const val SERVICE_SCRIPT = "$MODULE_DIR/scripts/magpie.service"
    private const val STATUS_SCRIPT = "$MODULE_DIR/scripts/status.sh"
    private const val LOG_CLEAR_SCRIPT = "$MODULE_DIR/scripts/magpie-log-clear.sh"
    private const val STATUS_JSON = "$WEB_ROOT/status.json"
    private const val SCHEDULE_JSON = "$WEB_ROOT/schedule.json"
    private const val LOG_FILE = "$DATA_DIR/run/magpie.log"
    private const val STOPPED_FLAG = "$DATA_DIR/run/.user_stopped"

    /** 一次读取用 SOH 分隔各段，避免在 JSON 里撞上自定义标记。 */
    private const val SEP = "\u0001"

    enum class Action { Start, Stop, Restart, Refresh, ClearLog }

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

    /** 是否装了模块（只判断 module.prop，不读业务文件）。 */
    suspend fun isInstalled(): Boolean {
        val result = run("test -f $MODULE_PROP && echo 1 || echo 0", timeoutMs = 8_000L, maxBytes = 4 * 1024)
        return result.ok && result.stdout.trim() == "1"
    }

    suspend fun status(): Status = withContext(Dispatchers.IO) {
        val command = buildString {
            append("printf '\\001'; test -f ").append(MODULE_PROP).append(" && echo 1 || echo 0; ")
            append("printf '\\001'; cat ").append(STATUS_JSON).append(" 2>/dev/null; ")
            append("printf '\\001'; cat ").append(SCHEDULE_JSON).append(" 2>/dev/null; ")
            append("printf '\\001'; test -f ").append(STOPPED_FLAG).append(" && echo 1 || echo 0; ")
            append("printf '\\001'")
        }
        val result = run(command, timeoutMs = 20_000L, maxBytes = 64 * 1024)
        if (!result.ok) {
            return@withContext Status(error = result.errorCode.ifBlank { "root 执行失败（exit=${result.exitCode}）" })
        }
        val parts = result.stdout.split(SEP)
        if (parts.size < 6) {
            return@withContext Status(error = "模块输出不完整，可能在初始化")
        }
        val installed = parts[1].trim() == "1"
        if (!installed) return@withContext Status(installed = false)

        val statusJson = runCatching { JSONObject(parts[2].trim()) }.getOrNull()
        val scheduleJson = runCatching { JSONObject(parts[3].trim()) }.getOrNull()
        val stopped = parts[4].trim() == "1"

        val schedule = if (scheduleJson == null) {
            Schedule()
        } else {
            Schedule(
                startEnabled = scheduleJson.optInt("startEnabled", 0) != 0,
                startTime = scheduleJson.optString("startTime", ""),
                stopEnabled = scheduleJson.optInt("stopEnabled", 0) != 0,
                stopTime = scheduleJson.optString("stopTime", ""),
                nextAction = scheduleJson.optString("nextAction", ""),
                nextEpoch = scheduleJson.optLong("nextEpoch", 0L),
            )
        }

        if (statusJson == null) {
            return@withContext Status(
                installed = true,
                userStopped = stopped,
                schedule = schedule,
                error = "读不到 status.json（模块脚本可能还没跑过）",
            )
        }

        Status(
            installed = true,
            running = statusJson.optBoolean("running", false),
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
        val command = when (action) {
            Action.Start -> "sh $SERVICE_SCRIPT start"
            Action.Stop -> "sh $SERVICE_SCRIPT stop"
            Action.Restart -> "sh $SERVICE_SCRIPT restart"
            Action.Refresh -> "sh $STATUS_SCRIPT"
            Action.ClearLog -> "sh $LOG_CLEAR_SCRIPT"
        }
        val timeout = when (action) {
            Action.Start, Action.Stop, Action.Restart -> 30_000L
            else -> 20_000L
        }
        val result = run(command, timeoutMs = timeout, maxBytes = 32 * 1024)
        if (!result.ok) {
            return@withContext when {
                result.timedOut -> "超时：$command 30 秒内没返回"
                result.errorCode.isNotBlank() -> "失败：${result.errorCode}"
                else -> "失败（exit=${result.exitCode}）：${result.stderr.trim().take(300)}"
            }
        }
        val tail = result.stdout.trim()
        if (tail.isEmpty()) "已执行「${nameOf(action)}」" else "已执行「${nameOf(action)}」：${tail.lineSequence().last().take(300)}"
    }

    /** 读日志尾部。lines 会夹到 20..500，避免一次拉太多。 */
    suspend fun logs(lines: Int = 60): String = withContext(Dispatchers.IO) {
        val count = lines.coerceIn(20, 500)
        val result = run("tail -n $count $LOG_FILE 2>/dev/null", timeoutMs = 15_000L, maxBytes = 256 * 1024)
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

    private suspend fun run(
        command: String,
        timeoutMs: Long,
        maxBytes: Int,
    ) = withContext(Dispatchers.IO) {
        val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
        try {
            executor.execute(command, timeoutMillis = timeoutMs, maxOutputBytes = maxBytes)
        } finally {
            executor.close()
        }
    }
}
