package io.github.mangi.eta.agent.magpie

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.ui.icon.AppIconCatalog
import io.github.mangi.eta.ui.icon.AppIconManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 策略为「退出即杀」时启动的轻量前台服务。
 *
 * 用户在最近任务里划掉 Fta 时会回调 [onTaskRemoved]：这里停掉网关并写停止标记，
 * 防止下次打开 Fta 时 watchdog 又把它拉回来。
 *
 * 注意两点（都是踩过的坑）：
 * - 不能在 onTaskRemoved 里 `scope.launch{}` 之后立刻 stopSelf + onDestroy 里 scope.cancel()，
 *   那样停止命令没跑完就被掐断，策略等于没生效；
 * - 因此 onDestroy 不再 cancel，改由协程跑完后自己 [stopSelf]。
 *
 * 通知小图标跟随「桌面图标样式」当前启用的 activity-alias 图标（[AppIconCatalog]），
 * 切换桌面图标后由 [onAppIconChanged] 立即刷新常驻通知。
 */
internal class MagpieExitService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Magpie 退出守护", NotificationManager.IMPORTANCE_LOW),
        )
        val notification: Notification = buildNotification()
        runCatching {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        }.onFailure { error ->
            AndroidAgentLogger.warn("Magpie exit service specialUse failed: ${error::class.java.simpleName}")
            // 调过 startForegroundService 却没 startForeground，系统 10 秒后会以 RemoteServiceException 杀进程
            runCatching { startForeground(NOTIFICATION_ID, notification) }
                .onFailure { stopSelf() }
        }
    }

    private fun buildNotification(): Notification {
        val preset = AppIconCatalog.findById(
            AppIconManager.currentActiveId(this, AppIconCatalog.DEFAULT_ID),
        )
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("Magpie 网关守护")
            .setContentText("Fta 退出时会自动停止网关")
            .setSmallIcon(Icon.createWithResource(this, preset.mipmapRes))
            .setColor(0xFFFFFFFF.toInt())
            .build()
    }

    private fun refreshNotification() {
        getSystemService(NotificationManager::class.java)?.notify(
            NOTIFICATION_ID,
            buildNotification(),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (MagpieLifecycle.policy(this) != MagpieLifecycle.POLICY_KILL) {
            stopSelf()
            super.onTaskRemoved(rootIntent)
            return
        }
        scope.launch {
            try {
                val message = MagpieController.control(MagpieController.Action.StopForExit)
                AndroidAgentLogger.info("magpie exit-kill: $message")
            } catch (error: Throwable) {
                AndroidAgentLogger.warn("magpie exit-kill failed: type=${error::class.java.simpleName}")
            } finally {
                stopSelf()
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        // 故意不 cancel：协程还在跑停止命令时被取消，策略就白做了。
        // 进程被回收时 scope 随进程一起结束，不会泄漏。
        if (instance === this) instance = null
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "magpie_exit"
        const val NOTIFICATION_ID = 91733

        @Volatile
        private var instance: MagpieExitService? = null

        fun onAppIconChanged() {
            instance?.refreshNotification()
        }
    }
}
