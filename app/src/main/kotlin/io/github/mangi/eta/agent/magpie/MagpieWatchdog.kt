package io.github.mangi.eta.agent.magpie

import android.content.Context
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.RootAccess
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
 * - 只认可执行路径指向 fta-magpie/bin/magpie 的进程，模块实例不算。
 */
internal object MagpieWatchdog {

    private const val POLL_MS = 30_000L
    private const val GRACE_MS = 180_000L
    // 进程匹配认「-magpie」（安装时把 *magpie* 改写成 *-magpie*）；
    // 停止标记在可配的根目录下，路径每次现取。
    // 只认「-magpie」：旧 eta-magpie 与新 fta-magpie 都算本 App 实例；模块路径没有连字符，不误认
    // 2026-12-14: 原实现遍历 /proc/* 逐个 readlink exe，在高负载（构建/R8/工具密集）时
    // 经常跑过 10 秒超时，超时被当成「探测到 0 个」→ 误判网关已死 → 调 Start（App 模式会
    // 先 stop 再 start）→ 正在流的模型请求被 SIGTERM 掐断，表现为「模型请求频繁中断」。
    // 改成 pidof（毫秒级），并把「探测失败」与「确实没有进程」区分开。
    private const val ALIVE_PROBE = "pidof magpie | wc -w"
    private fun stoppedProbe() = "test -f ${MagpiePaths.root()}/run/.user_stopped && echo 1 || echo 0"
    private fun exitProbe() = "test -f ${MagpiePaths.root()}/run/.exit_stopped && echo 1 || echo 0"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    private val lastAttemptMs = AtomicLong(0L)
    @Volatile
    private var appContext: Context? = null

    fun start(context: Context) {
        appContext = context.applicationContext
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            AndroidAgentLogger.info("magpie watchdog started")
            // 先查一次再睡：App 刚回到前台时靠 kick()/首轮立即检查把网关快点拉起来。
            while (true) {
                runCatching { pollOnce() }
                delay(POLL_MS)
            }
        }
    }

    /** App 回到前台时立刻触发一轮检查，不必等 30 秒轮询。 */
    fun kick() {
        scope.launch { runCatching { pollOnce() } }
    }

    private suspend fun pollOnce() {
        val installed = MagpieInstaller.isAppModeInstalled()
        if (!installed) return
        val ctx = appContext ?: return
        // 开机阶段 RootAccess 是异步探测的：没就绪时先等，未就绪不算一次尝试、不写 lastAttemptMs，
        // 下一轮 30s 再试；否则 MagpieShell 会降级到无权限 shell，读不到 module.prop 而静默失败。
        if (!RootAccess.isGranted && !MagpieLifecycle.awaitRootReady(ctx, 12_000L)) return
        // 「退出即停」写下的标记：说明用户已经把 Fta 从最近任务移除，别再拉回来。
        // 回到 App 时由 MagpieLifecycle.onAppForeground() 清掉它并 kick()。
        // 先判 exit 标记：它存在时即使同时有残留的 .user_stopped，也属于退出流程，不是手动停止。
        if (readInt(exitProbe()) == 1) {
            lastAttemptMs.set(0L)
            return
        }
        if (readInt(stoppedProbe()) == 1) {
            // 用户手动停过：清掉宽限时间，别在标记消失前抢跑
            lastAttemptMs.set(0L)
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        // lastAttemptMs=0 表示「本进程还没尝试过」：开机后 elapsedRealtime 从 0 起算，
        // 3 分钟内 now - 0 < GRACE_MS 恒成立，会把看门狗和 kick() 全部吞掉。
        val last = lastAttemptMs.get()
        if (last != 0L && now - last < GRACE_MS) return
        // 探测失败（超时/取不到出口）时返回 null —— 这种情况绝不拉起，
        // 否则会把「网关正忙」误判成「网关已死」，stop 掉正在处理的请求。
        val alive = readIntOrNull(ALIVE_PROBE) ?: return
        if (alive > 0) return
        // 进程没了：拉一次，宽限 180 秒再看
        AndroidAgentLogger.warn("magpie watchdog: App 实例不在运行，尝试拉起")
        val startResult = MagpieController.control(MagpieController.Action.Start)
        AndroidAgentLogger.info("magpie watchdog: start result=$startResult")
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

    /** 与 [readInt] 的区别：超时/命令失败返回 null（未知），调用方据此选择「不动手」。 */
    private suspend fun readIntOrNull(command: String): Int? = withContext(Dispatchers.IO) {
        val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
        try {
            val result = executor.execute(command, timeoutMillis = 20_000L, maxOutputBytes = 64)
            if (result.timedOut || !result.ok) {
                AndroidAgentLogger.warn("magpie watchdog: probe failed (timeout=${result.timedOut})")
                null
            } else {
                result.stdout.trim().toIntOrNull()
            }
        } finally {
            executor.close()
        }
    }
}
