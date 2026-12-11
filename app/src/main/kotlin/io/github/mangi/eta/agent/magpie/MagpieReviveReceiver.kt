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
 * 条件：策略为 revive、App 模式已装、用户没手动停过、网关进程不在 → su 拉起。
 * 然后重新排下一次闹钟（闹钟唤醒一次就失效）。
 */
internal class MagpieReviveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != MagpieLifecycle.ACTION_REVIVE_CHECK
        ) return
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                if (MagpieLifecycle.policy(app) != MagpieLifecycle.POLICY_REVIVE) return@runCatching
                if (!MagpieInstaller.isAppModeInstalled()) return@runCatching
                val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
                try {
                    val stopped = executor.execute(
                        "test -f ${MagpieInstaller.ROOT}/run/.user_stopped && echo 1 || echo 0",
                        timeoutMillis = 8_000L,
                        maxOutputBytes = 16,
                    )
                    val alive = executor.execute(
                        "ls -l /proc/[0-9]*/exe 2>/dev/null | grep -c eta-magpie",
                        timeoutMillis = 8_000L,
                        maxOutputBytes = 16,
                    )
                    val shouldStart = stopped.stdout.trim() != "1" &&
                        (alive.stdout.trim().toIntOrNull() ?: 0) == 0
                    if (shouldStart) {
                        AndroidAgentLogger.info("magpie revive: 进程不在，拉起")
                        MagpieController.control(MagpieController.Action.Start)
                    }
                } finally {
                    executor.close()
                }
                if (intent.action == MagpieLifecycle.ACTION_REVIVE_CHECK) {
                    MagpieLifecycle.scheduleRevive(app)
                }
            }
        }
    }
}
