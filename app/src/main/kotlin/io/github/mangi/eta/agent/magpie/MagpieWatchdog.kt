package io.github.mangi.eta.agent.magpie

import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.core.AndroidAgentLogger
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Magpie App 模式的进程守护（模块模式由 service.sh 自己的 watchdog 负责，这里只护 App 模式）。
 *
 * 为什么需要它：模块实例有 late_start service + 看门狗，进程被杀会自动拉起；
 * App 模式没有这两样，实例一旦退出（系统清理、手动停止、崩溃）就一直死着，
 * 表现就是「网关不生效」。实测过一次：进程 16:36 收到 SIGTERM 退出后无人拉起。
 *
 * 规则照抄模块 watchdog 的经验：
 * - 30 秒一轮，只在 App 模式装了且没写 .user_stopped 时才管；
 * - 刚拉起后 180 秒宽限（npm-heal 预热要几十秒，这期间查不到进程属正常，
 *   没宽限就会反复拉起、互抢 3445 端口形成重启风暴）；
 * - 只认可执行路径指向 eta-magpie/bin/magpie 的进程，模块实例不算。
 */
internal object MagpieWatchdog {

    private const val POLL_MS = 30_000L
    private const val GRACE_MS = 180_000L
    // 路径与 MagpieInstaller.ROOT 保持一致；这里用字面量，避免 const 初始化器里的模板/跨对象引用。
    private const val STOP_FLAG = "/data/local/tmp/eta-magpie/run/.user_stopped"
    private const val ALIVE_PROBE = "for d in /proc/[0-9]*; do readlink \$d/exe; done 2>/dev/null | grep -c eta-magpie"
    private const val STOPPED_PROBE = "test -f /data/local/tmp/eta-magpie/run/.user_stopped && echo 1 || echo 0"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    private val lastAttemptMs = AtomicLong(0L)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            AndroidAgentLogger.info("magpie watchdog started")
            while (true) {
                delay(POLL_MS)
                runCatching { pollOnce() }
            }
        }
    }

    private suspend fun pollOnce() {
        val installed = MagpieInstaller.isAppModeInstalled()
        if (!installed) return
        if (readInt(STOPPED_PROBE) == 1) {
            // 用户手动停过：清掉宽限时间，别在标记消失前抢跑
            lastAttemptMs.set(0L)
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastAttemptMs.get() < GRACE_MS) return
        if (readInt(ALIVE_PROBE) > 0) return
        // 进程没了：拉一次，宽限 180 秒再看
        AndroidAgentLogger.warn("magpie watchdog: App 实例不在运行，尝试拉起")
        MagpieController.control(MagpieController.Action.Start)
        lastAttemptMs.set(now)
    }

    private suspend fun readInt(command: String): Int = withContext(Dispatchers.IO) {
        val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
        try {
            val result = executor.execute(command, timeoutMillis = 10_000L, maxOutputBytes = 64)
            result.stdout.trim().toIntOrNull() ?: 0
        } finally {
            executor.close()
        }
    }
}
