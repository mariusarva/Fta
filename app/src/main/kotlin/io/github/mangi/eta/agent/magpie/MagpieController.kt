package io.github.mangi.eta.agent.magpie

import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.core.AndroidAgentLogger
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Magpie AI 网关的控制面，支持两种安装形态：
 *
 * - **模块模式**：KSU/Magisk 模块，目录 `/data/adb/modules/magpie`，数据 `/data/adb/magpie`
 * - **App 模式**：由 [MagpieInstaller] 在线装到 `/data/local/tmp/fta-magpie`（父目录可配），不进 `/data/adb/modules`
 *
 * 只调用磁盘上的固定脚本，不接受外部拼接的命令；读取面是模块自己写的 status JSON。
 * 定时启停已移除：不再读 schedule.json，安装时也会清掉模块的调度脚本。
 */
internal object MagpieController {

    private const val MODULE_DIR = "/data/adb/modules/magpie"
    private const val MODULE_DATA = "/data/adb/magpie"

    /** 网关 API 端口缺省值（与 [MagpieInstaller.APP_API_PORT] 一致）。 */
    private const val DEFAULT_API_PORT = 3445

    /** 启动后探活：40 次 × 250ms，最多等 10 秒。 */
    private const val READY_ATTEMPTS = 40
    private const val READY_INTERVAL_MS = 250L

    /** `.web-key` 文件：24 字节 SecureRandom → 48 位 hex。 */
    private const val WEB_KEY_BYTES = 24
    private const val WEB_KEY_FILE = ".web-key"

    private val secureRandom = SecureRandom()

    /** 探活专用客户端：只看能不能连上，超时压到 1s/1.5s/2s。 */
    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .callTimeout(2, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    /** 一次读取用 SOH 分段，避免和 JSON 内容撞标记。 */
    private const val SEP = "\u0001"

    /** StopForExit：Fta 被划掉时的停止，只写 .exit_stopped，好让下次打开 App 自动拉起。 */
    enum class Action { Start, Stop, StopForExit, Restart, Refresh, ClearLog }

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
        val logFile = "$dataDir/run/magpie.log"
        val stoppedFlag = "$dataDir/run/.user_stopped"
        val exitFlag = "$dataDir/run/.exit_stopped"
    }

    /** App 模式布局：根目录可配（见 [MagpiePaths]），每次解析时现取。 */
    private fun appLayout() = Layout(MagpiePaths.root(), MagpiePaths.root(), appMode = true)

    private val moduleLayout = Layout(MODULE_DIR, MODULE_DATA, appMode = false)

    data class Status(
        val installed: Boolean = false,
        val running: Boolean = false,
        val appMode: Boolean = false,
        val moduleMode: Boolean = false,
        val version: String = "",
        val pid: String = "",
        val uptime: String = "",
        /** 网关进程启动时刻（epoch 秒，来自 status.json 的 startedAt）；0 表示未知。 */
        val startedAtEpochSec: Long = 0L,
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
        val error: String? = null,
    )

    /** 优先 App 模式，其次 KSU 模块。 */
    private suspend fun resolveLayout(): Layout? {
        // 别用退出码判断：模块被删后最后一条 test 会失败，整条命令退出码 1，
        // 但 App 模式的 APP 标记照样打出来了（实测 `APP` + exit=1），
        // 以前要求 result.ok 就会误判成「未安装」。
        val app = appLayout()
        val command = "test -f ${app.moduleProp} && echo APP; " +
            "test -f ${moduleLayout.moduleProp} && echo MODULE; exit 0"
        val result = run(command, 12_000L, 8 * 1024)
        val text = result.stdout
        return when {
            text.contains("APP") -> app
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
            // 网关自更新（WebUI 内更新本体）会自行重启，但不会调用 status.sh，
            // status.json 会停留在旧版本；读之前先刷新一次，保证显示与磁盘二进制/进程一致。
            append("sh ").append(layout.statusScript).append(" >/dev/null 2>&1; ")
            append("printf '\\001'; cat ").append(layout.statusJson).append(" 2>/dev/null; ")
            append("printf '\\001'; ")
            append("if test -f ").append(layout.exitFlag).append("; then echo 0; ")
            append("elif test -f ").append(layout.stoppedFlag).append("; then echo 1; else echo 0; fi; ")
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
        if (parts.size < 4) {
            return@withContext Status(
                installed = true,
                appMode = layout.appMode,
                moduleMode = !layout.appMode,
                error = "状态文件不完整，可能还没启动过",
            )
        }
        val statusJson = runCatching { JSONObject(parts[1].trim()) }.getOrNull()
        val stopped = parts[2].trim() == "1"
        if (statusJson == null) {
            return@withContext Status(
                installed = true,
                appMode = layout.appMode,
                moduleMode = !layout.appMode,
                userStopped = stopped,
                error = "读不到 status.json（服务还没跑过）",
            )
        }
        val rawWebKey = statusJson.optString("webUrlKey", "")
        val resolvedWebKey = rawWebKey.ifBlank { readWebKey(layout).orEmpty() }
        Status(
            installed = true,
            running = statusJson.optBoolean("running", false),
            appMode = layout.appMode,
            moduleMode = !layout.appMode,
            version = statusJson.optString("version", ""),
            pid = statusJson.optString("pid", ""),
            uptime = statusJson.optString("uptime", ""),
            startedAtEpochSec = statusJson.optLong("startedAt", 0L),
            mem = statusJson.optString("mem", ""),
            apiPort = statusJson.optInt("apiPort", 0),
            webPort = statusJson.optInt("webPort", 0),
            apiUrl = statusJson.optString("apiUrl", ""),
            apiKey = statusJson.optString("apiKey", ""),
            webUrl = statusJson.optString("webUrl", ""),
            webUrlKey = resolvedWebKey,
            lanOpen = statusJson.optBoolean("lanOpen", false),
            lanWebUrl = statusJson.optString("lanWebUrl", ""),
            lanApiUrl = statusJson.optString("lanApiUrl", ""),
            updated = statusJson.optString("updated", ""),
            userStopped = stopped,
        )
    }

    /** 执行启停或维护动作；动作固定，不接受调用方传入任意脚本片段。 */
    suspend fun control(action: Action): String = withContext(Dispatchers.IO) {
        // 排查用：网关被谁停/重启的记录（SIGTERM 会让正在流的模型请求直接断掉）
        AndroidAgentLogger.info("magpie control: action=${nameOf(action)}")
        val layout = resolveLayout() ?: return@withContext "两种形态都没装，先安装"
        val command = when (action) {
            // App 模式先写停止标记再停：守护据此不再自动拉起（模块模式的标记语义不同，不动）
            Action.Stop -> if (layout.appMode) {
                "touch ${layout.stoppedFlag}; sh ${layout.serviceScript} stop"
            } else {
                "sh ${layout.serviceScript} stop"
            }
            Action.StopForExit -> if (layout.appMode) {
                // 退出即停：只保留 .exit_stopped。手动停止写的是 .user_stopped，
                // 但 magpie.service 的 stop() 不管谁调都会 touch .user_stopped（v0.7.x 实测），
                // 所以 stop 之后立刻把误写的手动标记删掉：
                // 「划掉后台」= exit 标记；「点了停止网关」= 手动标记，两者才能分开。
                "touch ${layout.exitFlag}; sh ${layout.serviceScript} stop; rm -f ${layout.stoppedFlag}"
            } else {
                "sh ${layout.serviceScript} stop"
            }
            Action.Start -> {
                if (layout.appMode) {
                    // 先 stop 再 start：换目录重装后旧实例可能还占着端口，
                    // stop 用放宽后的进程匹配能把它杀掉，否则新实例 bind 失败空转。
                    // 2026-12-14: 有进程在跑时不能 stop —— 网关正在流模型响应，
                    // stop 会发 SIGTERM 让请求直接断掉（实测就是「模型请求频繁中断」）。
                    // 这种时候直接 start，脚本自己「已在运行」会早退。
                    "rm -f ${layout.stoppedFlag} ${layout.exitFlag}; " +
                        "if pidof magpie >/dev/null 2>&1; then " +
                        "sh ${layout.serviceScript} start; " +
                        "else sh ${layout.serviceScript} stop; sh ${layout.serviceScript} start; fi"
                } else {
                    "sh ${layout.serviceScript} start"
                }
            }
            Action.Restart -> if (layout.appMode) {
                // 手动停止会写 .user_stopped；重启不清掉的话 watchdog/复活器永远不再拉起
                "rm -f ${layout.stoppedFlag} ${layout.exitFlag}; sh ${layout.serviceScript} restart"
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
        val base = if (tail.isEmpty()) "已执行「${nameOf(action)}」" else "已执行「${nameOf(action)}」：${tail.lineSequence().last().take(300)}"
        if (action != Action.Start && action != Action.Restart) return@withContext base
        when (awaitGatewayReady()) {
            GatewayReady.READY -> "$base；网关已就绪"
            GatewayReady.PROCESS_GONE -> "$base；网关进程未存活，启动后过早退出"
            GatewayReady.TIMEOUT -> "$base；网关未在 10 秒内就绪"
        }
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

    enum class GatewayReady { READY, PROCESS_GONE, TIMEOUT }

    /**
     * 启动动作返回后按 status.json 的 apiPort/apiKey 探活 `/v1/models`。
     * 连上就返回；连续两次读到 running=false 视为进程已退出，提前返回。
     */
    suspend fun awaitGatewayReady(): GatewayReady = withContext(Dispatchers.IO) {
        var notRunning = 0
        var outcome = GatewayReady.TIMEOUT
        var attempt = 0
        while (attempt < READY_ATTEMPTS) {
            attempt++
            val current = runCatching { status() }.getOrNull()
            if (current != null && !current.running) {
                notRunning++
            } else if (current != null) {
                notRunning = 0
            }
            if (notRunning >= 2) {
                outcome = GatewayReady.PROCESS_GONE
                break
            }
            val port = current?.apiPort?.takeIf { it > 0 } ?: DEFAULT_API_PORT
            if (probeGateway(port, current?.apiKey.orEmpty())) {
                outcome = GatewayReady.READY
                break
            }
            delay(READY_INTERVAL_MS)
        }
        outcome
    }

    private fun probeGateway(port: Int, apiKey: String): Boolean = try {
        val request = Request.Builder()
            .url("http://127.0.0.1:$port/v1/models")
            .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
            .get()
            .build()
        probeClient.newCall(request).execute().use { response -> response.isSuccessful }
    } catch (_: Throwable) {
        false
    }

    /** 轮换 Web key：写新 key 到 `<dataDir>/.magpie/.web-key`（0600），供将来界面调用。 */
    suspend fun rotateWebKey(): Boolean = withContext(Dispatchers.IO) {
        val layout = resolveLayout() ?: return@withContext false
        writeWebKey(layout, generateWebKey())
    }

    /** 读 `.web-key`；读不到或格式不合法返回 null。 */
    private suspend fun readWebKey(layout: Layout): String? {
        val path = "${layout.dataDir}/.magpie/$WEB_KEY_FILE"
        val result = run("head -c 128 ${shellQuote(path)} 2>/dev/null", 5_000L, 512)
        if (!result.ok) return null
        return result.stdout.trim().takeIf(::isValidWebKey)
    }

    /** 原子写 `.web-key`：umask 077 + tmp + chmod 0600 + mv。 */
    private suspend fun writeWebKey(layout: Layout, key: String): Boolean {
        val dir = "${layout.dataDir}/.magpie"
        val path = "$dir/$WEB_KEY_FILE"
        val command = "mkdir -p ${shellQuote(dir)} || exit 1; " +
            "umask 077; printf '%s\\n' ${shellQuote(key)} > ${shellQuote("$path.tmp")} || exit 2; " +
            "chmod 0600 ${shellQuote("$path.tmp")} || exit 3; " +
            "mv ${shellQuote("$path.tmp")} ${shellQuote(path)} || exit 4"
        return run(command, 10_000L, 4096).ok
    }

    private fun generateWebKey(): String {
        val bytes = ByteArray(WEB_KEY_BYTES)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun isValidWebKey(value: String): Boolean =
        value.length in 32..128 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private fun nameOf(action: Action): String = when (action) {
        Action.Start -> "启动"
        Action.Stop -> "停止"
        Action.StopForExit -> "退出停止"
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
