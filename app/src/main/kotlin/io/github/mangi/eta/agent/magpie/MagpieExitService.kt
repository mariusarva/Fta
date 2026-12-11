package io.github.mangi.eta.agent.magpie

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 策略为「退出即杀」时启动的轻量前台服务。
 * 用户在最近任务里划掉 Fta 时会回调 [onTaskRemoved]，这里停掉网关并写停止标记，
 * 防止 App 内 watchdog 在下次启动时又把它拉回来。
 */
internal class MagpieExitService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Magpie 退出守护", NotificationManager.IMPORTANCE_LOW),
        )
        val notification: Notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("Magpie 网关守护")
            .setContentText("Fta 退出时会自动停止网关")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()
        runCatching {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        }.onFailure {
            AndroidAgentLogger.warn("Magpie exit service foreground failed: type=${it::class.java.simpleName}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (MagpieLifecycle.policy(this) == MagpieLifecycle.POLICY_KILL) {
            scope.launch {
                runCatching {
                    val message = MagpieController.control(MagpieController.Action.Stop)
                    AndroidAgentLogger.info("magpie exit-kill: $message")
                }
            }
        }
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "magpie_exit"
        const val NOTIFICATION_ID = 91733
    }
}
