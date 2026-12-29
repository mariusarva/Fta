package io.github.mangi.eta.agent.magpie

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 「退出后自动复活」检查器：由 AlarmManager 每 5 分钟唤醒，也接 BOOT_COMPLETED。
 *
 * 条件：策略为 revive、App 模式已装、用户没手动停过、网关进程不在 → su 拉起。
 * 每次触发都会重排下一次闹钟（一次性闹钟不会自己重复），并且重排放在 finally，
 * 不受提前 return 或异常影响，否则闹钟链断掉后复活永久失效。
 */
internal class MagpieReviveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != MagpieLifecycle.ACTION_REVIVE_CHECK
        ) return
        val app = context.applicationContext
        // goAsync 让进程在这段工作完成前不被回收（su 命令要几百毫秒）
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (MagpieLifecycle.policy(app) == MagpieLifecycle.POLICY_REVIVE &&
                    MagpieInstaller.isAppModeInstalled()
                ) {
                    if (!MagpieLifecycle.awaitRootReady(app, 12_000L)) {
                        AndroidAgentLogger.warn("magpie revive: root 未就绪，跳过本轮")
                        return@launch
                    }
                    val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
                    try {
                        val stopped = executor.execute(
                            "test -f ${MagpiePaths.root()}/run/.user_stopped && echo 1 || echo 0",
                            timeoutMillis = 8_000L,
                            maxOutputBytes = 16,
                        )
                        val alive = executor.execute(
                            "for d in /proc/[0-9]*; do readlink \$d/exe; done 2>/dev/null | grep -c -- \"-magpie\"",
                            timeoutMillis = 8_000L,
                            maxOutputBytes = 16,
                        )
                        // 标记读取失败不要当成「没停过」，否则违背用户的手动停止
                        val exited = executor.execute(
                            "test -f ${MagpiePaths.root()}/run/.exit_stopped && echo 1 || echo 0",
                            timeoutMillis = 8_000L,
                            maxOutputBytes = 16,
                        )
                        val shouldStart = stopped.ok && stopped.stdout.trim() != "1" &&
                            exited.ok && exited.stdout.trim() != "1" &&
                            (alive.stdout.trim().toIntOrNull() ?: 0) == 0
                        if (shouldStart) {
                            AndroidAgentLogger.info("magpie revive: 进程不在，拉起")
                            MagpieController.control(MagpieController.Action.Start)
                        }
                    } finally {
                        executor.close()
                    }
                }
            } catch (error: Throwable) {
                AndroidAgentLogger.warn("magpie revive failed: type=${error::class.java.simpleName}")
            } finally {
                // 无论成功、失败还是提前退出，都要把下一次闹钟排上
                runCatching { MagpieLifecycle.scheduleRevive(app) }
                pending.finish()
            }
        }
    }
}
