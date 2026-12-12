package io.github.mangi.eta.agent.magpie

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger

/**
 * Magpie 网关与 Fta 退出行为：
 * - NONE：不干预（默认）
 * - KILL：Fta 从最近任务移除时立刻停网关，并写停止标记防止守护复活
 * - REVIVE：每 5 分钟由 AlarmManager 唤醒检查器，网关进程不在就拉起（Fta 进程已死也有效）
 */
internal object MagpieLifecycle {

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
}
