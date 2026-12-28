package io.github.mangi.eta.agent.magpie

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.ui.icon.AppIconManager
import java.util.concurrent.TimeUnit

/**
 * 策略为「退出即杀」时启动的轻量前台服务。
 *
 * 用户在最近任务里划掉 Fta 时会回调 [onTaskRemoved]：这里停掉网关并写停止标记，
 * 防止下次打开 Fta 时 watchdog 又把它拉回来。
 *
 * 注意（踩过的坑）：onTaskRemoved 里启动的协程会被 HyperOS 划掉最近任务时的进程回收掐断，
 * 因此这里同步写退出标记，并通过 `setsid` 拉起脱离 FTA 进程的独立停止脚本，
 * 不依赖 FTA 协程存活；[stopSelf] 在 finally 里立即执行。
 *
 * 通知小图标跟随「桌面图标样式」当前启用的 activity-alias 图标（[AppIconCatalog]），
 * 切换桌面图标后由 [onAppIconChanged] 立即刷新常驻通知。
 */
internal class MagpieExitService : Service() {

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
        startExitProbe(applicationContext)
    }

    private fun buildNotification(): Notification {
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("Magpie 网关守护")
            .setContentText("Fta 退出时会自动停止网关")
            .setSmallIcon(AppIconManager.squareNotificationSmallIcon(this))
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
        try {
            stopGatewayDetached(this)
        } finally {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        // 停止动作已交给脱离进程的独立脚本，这里无需取消协程。
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "magpie_exit"
        const val NOTIFICATION_ID = 91733

        @Volatile
        private var instance: MagpieExitService? = null

        /**
         * 脱离 FTA 进程的 setsid 退出探针：轮询主进程 PID 与 /proc/OWN_PID，
         * 一旦 FTA 进程消失且策略仍为 kill，写 .exit_stopped 并停止网关。
         * 解决 HyperOS 划掉最近任务时进程内延迟回调随进程死亡的问题。
         */
        internal fun startExitProbe(context: Context) {
            if (MagpieLifecycle.policy(context) != MagpieLifecycle.POLICY_KILL) return
            try {
                val root = MagpiePaths.root()
                val q = root.replace("'", "'\\''")
                val prefs = "/data/data/${context.packageName}/shared_prefs/eta_agent_preferences.xml"
                val pq = prefs.replace("'", "'\\''")
                val pid = android.os.Process.myPid()
                val pkg = context.packageName
                val script =
                    "ROOT='$q'; OWN_PID=$pid; PREFS='$pq'; " +
                    "exec 9>\"\$ROOT/run/.exit_probe.lock\"; flock -n 9 || exit 0; " +
                    "while :; do cur=\$(pidof $pkg 2>/dev/null); " +
                    "[ -d \"/proc/\$OWN_PID\" ] || break; " +
                    "case \" \$cur \" in *\" \$OWN_PID \"*) ;; *) break;; esac; " +
                    "sleep 0.2; done; " +
                    "grep -q 'name=\"agent_magpie_exit_policy\">kill<' \"\$PREFS\" 2>/dev/null || exit 0; " +
                    "touch \"\$ROOT/run/.exit_stopped\"; sh \"\$ROOT/scripts/magpie.service\" stop"
                val escaped = script.replace("'", "'\\''")
                val detached = "setsid sh -c '$escaped' >/dev/null 2>&1 &"
                val proc = if (RootAccess.isGranted) {
                    RootAccess.processBuilder(detached)
                } else {
                    ProcessBuilder("sh", "-c", detached)
                }
                proc.start()
                AndroidAgentLogger.info("magpie exit-kill: detached probe started, pid=$pid, root=$root")
            } catch (error: Throwable) {
                AndroidAgentLogger.warn("magpie exit-kill probe failed: type=${error::class.java.simpleName}")
            }
        }

        /**
         * 脱离 FTA 进程停止网关：同步写停止标记，再用 setsid 拉起独立停止脚本。
         * 供 [onTaskRemoved] 与 Activity 生命周期感知的任务划掉检测共用。
         */
        internal fun stopGatewayDetached(context: Context) {
            try {
                val root = MagpiePaths.root()
                val q = root.replace("'", "'\\''")
                val marker = "touch '$q/run/.exit_stopped'"
                val markerProcess = if (RootAccess.isGranted) {
                    RootAccess.processBuilder(marker)
                } else {
                    ProcessBuilder("sh", "-c", marker)
                }
                val markerChild = markerProcess.start()
                runCatching { markerChild.waitFor(2, TimeUnit.SECONDS) }
                markerChild.destroy()
                val script = "touch '$q/run/.exit_stopped'; sh '$q/scripts/magpie.service' stop; rm -f '$q/run/.user_stopped'"
                val escaped = script.replace("'", "'\\''")
                val detached = "setsid sh -c '$escaped' >/dev/null 2>&1 &"
                val detachedProcess = if (RootAccess.isGranted) {
                    RootAccess.processBuilder(detached)
                } else {
                    ProcessBuilder("sh", "-c", detached)
                }
                detachedProcess.start()
                AndroidAgentLogger.info("magpie exit-kill: detached stop, root=$root")
            } catch (error: Throwable) {
                AndroidAgentLogger.warn("magpie exit-kill failed: type=${error::class.java.simpleName}")
            }
        }

        fun onAppIconChanged() {
            instance?.refreshNotification()
        }
    }
}
