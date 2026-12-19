package io.github.mangi.eta.agent.proactive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 主动助手定时器/系统时间与开机广播入口。 */
class ProactiveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                when (intent.action) {
                    "io.github.mangi.eta.action.PROACTIVE_DIGEST" -> ProactiveAssistant.handleDigestAlarm(app)
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> ProactiveAssistant.refreshSchedule(app)
                }
            } catch (_: Throwable) {
                // 后台广播失败不影响系统
            } finally {
                pending.finish()
            }
        }.start()
    }
}
