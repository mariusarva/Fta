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
 * Magpie App 模式的开机自启。模块模式由 KSU 的 late_start service 负责；
 * App 模式没有那份服务，所以开机后由这里拉起一次，之后交给 [MagpieWatchdog]。
 *
 * 只处理 BOOT_COMPLETED；用户手动停过（.user_stopped 存在）就不拉。
 */
class MagpieAutoStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching {
                    // 开机阶段 RootAccess 异步探测未完成时不能跑：MagpieShell 会降级成无权限 shell
                    if (!MagpieLifecycle.awaitRootReady(app, 12_000L)) {
                        AndroidAgentLogger.warn("magpie autostart: root 未就绪，跳过本轮")
                        return@runCatching
                    }
                    // 复活策略交给 MagpieReviveReceiver 的检查器，避免两路同时拉起抢 3445
                    val reviveMode = MagpieLifecycle.policy(context) == MagpieLifecycle.POLICY_REVIVE
                    if (!reviveMode && MagpieInstaller.isAppModeInstalled() && !isStopped()) {
                        AndroidAgentLogger.info("magpie autostart: 开机拉起 App 实例")
                        MagpieController.control(MagpieController.Action.Start)
                    }
                }
                // 复活策略下，开机要把一次性闹钟链重新排上（重启会清掉 AlarmManager 里的闹钟）
                runCatching { MagpieLifecycle.scheduleRevive(app) }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun isStopped(): Boolean {
        val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
        val root = MagpiePaths.root()
        return try {
            val result = executor.execute(
                "test -f $root/run/.user_stopped -o -f $root/run/.exit_stopped && echo 1 || echo 0",
                timeoutMillis = 8_000L,
                maxOutputBytes = 16,
            )
            result.stdout.trim() == "1"
        } finally {
            executor.close()
        }
    }
}
