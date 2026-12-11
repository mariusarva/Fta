package io.github.mangi.eta.agent.magpie

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.mangi.eta.config.Prefs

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
        manager.setExactAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + 5 * 60 * 1000L,
            pending,
        )
    }

    private fun cancelRevive(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(
            context, ALARM_REQUEST,
            Intent(context, MagpieReviveReceiver::class.java).setAction(ACTION_REVIVE_CHECK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.cancel(pending)
    }
}
