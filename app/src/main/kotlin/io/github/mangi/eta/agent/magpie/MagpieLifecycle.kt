package io.github.mangi.eta.agent.magpie

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Magpie 网关与 Fta 退出行为：
 * - NONE：不干预（默认）
 * - KILL：Fta 从最近任务移除时立刻停网关，并写停止标记防止守护复活
 * - REVIVE：每 5 分钟由 AlarmManager 唤醒检查器，网关进程不在就拉起（Fta 进程已死也有效）
 */
internal object MagpieLifecycle {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    const val POLICY_NONE = "none"
    const val POLICY_KILL = "kill"
    const val POLICY_REVIVE = "revive"

    private const val ALARM_REQUEST = 77125
    const val ACTION_REVIVE_CHECK = "io.github.spfn.eta.magpie.REVIVE_CHECK"

    fun policy(context: Context): String =
        Prefs.localAgentPreferences()?.getString(Prefs.Keys.AGENT_MAGPIE_EXIT_POLICY, POLICY_NONE)
            ?.takeIf { it in setOf(POLICY_NONE, POLICY_KILL, POLICY_REVIVE) } ?: POLICY_NONE

    fun setPolicy(context: Context, value: String) {
        Prefs.localAgentPreferences()?.edit()
            ?.putString(Prefs.Keys.AGENT_MAGPIE_EXIT_POLICY, value)?.apply()
        when (value) {
            POLICY_KILL -> {
                context.startForegroundService(Intent(context, MagpieExitService::class.java))
                cancelRevive(context)
            }
            POLICY_REVIVE -> {
                context.stopService(Intent(context, MagpieExitService::class.java))
                scheduleRevive(context)
            }
            else -> {
                context.stopService(Intent(context, MagpieExitService::class.java))
                cancelRevive(context)
            }
        }
    }

    /**
     * prefs 被清空（卸载重装、清数据）后，按已知位置把安装目录找回来。
     *
     * 网关的数据目录不在 App 私有目录里，卸载 Fta 并不会删它；丢的只是「装在哪」这个设置。
     */
    suspend fun detectRootIfMissing(context: Context) {
        if (MagpiePaths.isConfigured()) return
        val candidates = listOf(
            "/data/adb/${MagpiePaths.DIR_NAME}",
            "${MagpiePaths.DEFAULT_PARENT}/${MagpiePaths.DIR_NAME}",
            MagpiePaths.CLASSIC_LEGACY_ROOT,
            "/data/adb/${MagpiePaths.LEGACY_DIR_NAME}",
        )
        val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
        try {
            for (candidate in candidates) {
                val result = runCatching {
                    executor.execute(
                        "test -f $candidate/module.prop && echo 1 || echo 0",
                        timeoutMillis = 8_000L,
                        maxOutputBytes = 16,
                    )
                }.getOrNull() ?: continue
                if (result.stdout.trim() == "1") {
                    MagpiePaths.setRoot(context, candidate)
                    AndroidAgentLogger.info("magpie root detected: $candidate")
                    return
                }
            }
        } finally {
            runCatching { executor.close() }
        }
    }

    fun scheduleRevive(context: Context) {
        if (policy(context) != POLICY_REVIVE) return
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(
            context, ALARM_REQUEST,
            Intent(context, MagpieReviveReceiver::class.java).setAction(ACTION_REVIVE_CHECK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val triggerAt = SystemClock.elapsedRealtime() + 5 * 60 * 1000L
        runCatching {
            manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pending)
        }.onFailure { error ->
            // 精确闹钟权限被撤时会抛 SecurityException，降级成非精确，保证复活链不断
            AndroidAgentLogger.warn("magpie revive exact alarm failed: ${error::class.java.simpleName}")
            runCatching { manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pending) }
        }
    }

    fun cancelRevive(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(
            context, ALARM_REQUEST,
            Intent(context, MagpieReviveReceiver::class.java).setAction(ACTION_REVIVE_CHECK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.cancel(pending)
    }

    /** App 启动时按当前策略补对齐：退出即杀要常驻前台服务，复活要保证闹钟链在。 */
    fun ensureServices(context: Context) {
        val app = context.applicationContext
        when (policy(app)) {
            POLICY_KILL -> runCatching {
                app.startForegroundService(Intent(app, MagpieExitService::class.java))
            }.onFailure {
                AndroidAgentLogger.warn("magpie exit service restore failed: ${it::class.java.simpleName}")
            }
            POLICY_REVIVE -> runCatching { scheduleRevive(app) }
                .onFailure { AndroidAgentLogger.warn("magpie revive restore failed: ${it::class.java.simpleName}") }
            else -> Unit
        }
    }

    /**
     * App 回到前台：实现「进入即自动打开网关」。
     *
     * kill 策略下退出时会写 .exit_stopped，这里把它清掉并让看门狗立刻检查一轮；
     * .user_stopped（用户手动点停止网关）不动 —— 手动停止仍然不会被自动拉起。
     */
    fun onAppForeground(context: Context) {
        val app = context.applicationContext
        if (policy(app) != POLICY_KILL) {
            MagpieWatchdog.kick()
            return
        }
        scope.launch {
            runCatching {
                val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
                try {
                    executor.execute(
                        "rm -f ${MagpiePaths.root()}/run/.exit_stopped",
                        timeoutMillis = 5_000L,
                        maxOutputBytes = 16,
                    )
                } finally {
                    executor.close()
                }
            }.onFailure { error ->
                AndroidAgentLogger.warn("magpie exit flag clear failed: ${error::class.java.simpleName}")
            }
            MagpieWatchdog.kick()
        }
    }
}
