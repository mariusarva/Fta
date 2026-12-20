package io.github.mangi.eta.agent.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.repository.AutoBackupRunner
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking

/**
 * 自动备份的闹钟落点：到点跑一次备份并重排下一次；
 * 收到开机、时间变更、覆盖安装时只负责把闹钟重排回来（不触发备份判断）。
 */
class AutoBackupReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        // 广播时限约 60 秒，备份导出可能更久：不占用 goAsync 生命周期，
        // 立即把备份任务丢到后台线程，避免长时间持锁触发 Broadcast ANR。
        AndroidAgentLogger.info("Auto backup broadcast: action=${intent.action}")
        worker.execute {
            try {
                runBlocking {
                    if (intent.action == ACTION_BACKUP) {
                        AutoBackupRunner.maybeRun(app)
                        AutoBackupAlarm.refresh(app)
                    } else {
                        AutoBackupAlarm.refresh(app)
                    }
                }
            } catch (error: Throwable) {
                AndroidAgentLogger.warn("Auto backup receiver failed: type=${error.safeLogType()}")
            }
        }
    }

    companion object {
        const val ACTION_BACKUP = "io.github.spfn.eta.action.AUTO_BACKUP"

        private val worker = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "eta-auto-backup").apply { isDaemon = true }
        }
    }
}
