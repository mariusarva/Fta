package io.github.mangi.eta.agent.magpie

import android.app.Activity
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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

    /** 开机阶段 RootAccess 是异步探测的：这里循环等它就绪，最多 [timeoutMs]。 */
    suspend fun awaitRootReady(context: Context, timeoutMs: Long = 12_000L): Boolean {
        if (RootAccess.isGranted) return true
        val app = context.applicationContext
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (RootAccess.isGranted) return true
            RootAccess.awaitOrRetryIfPreviouslyGranted(app, 1_500L)
            if (RootAccess.isGranted) return true
            delay(200L)
        }
        return RootAccess.isGranted
    }

    /**
     * App 回到前台：实现「进入即自动打开网关」。
     *
     * 不论 policy 是 kill 还是 none/revive，都清掉退出流程留下的停止标记：
     * - .exit_stopped 总是删；
     * - .user_stopped 只在 .exit_stopped 同时存在时一起删（说明它由退出流程产生）；
     *   用户真正点「停止网关」只留 .user_stopped，不动，仍然不会被自动拉起。
     * 清完 kick 看门狗立刻检查一轮；revive 策略再补排闹钟。
     */
    fun onAppForeground(context: Context) {
        val app = context.applicationContext
        val root = MagpiePaths.root()
        val exitFlag = "$root/run/.exit_stopped"
        val userFlag = "$root/run/.user_stopped"
        scope.launch {
            runCatching {
                val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
                try {
                    awaitRootReady(app, 12_000L)
                    for (attempt in 0 until 6) {
                        val result = executor.execute(
                            "if test -f $exitFlag; then rm -f $userFlag; fi; rm -f $exitFlag",
                            timeoutMillis = 15_000L,
                            maxOutputBytes = 16,
                        )
                        if (result.ok) break
                        AndroidAgentLogger.warn("magpie exit flag clear failed: attempt=$attempt code=${result.errorCode} timedOut=${result.timedOut} exit=${result.exitCode}")
                        delay(500L)
                    }
                } finally {
                    executor.close()
                }
            }.onFailure { error ->
                AndroidAgentLogger.warn("magpie exit flag clear failed: ${error::class.java.simpleName}")
            }
            MagpieWatchdog.kick()
            when (policy(app)) {
                // 划掉后台时 MagpieExitService.onTaskRemoved 会 stopSelf，回来时必须把守护服务重新拉起，
                // 否则守护卡片（通知 91733）永远回不来、下次划掉也不会停网关。
                POLICY_KILL -> runCatching {
                    app.startForegroundService(Intent(app, MagpieExitService::class.java))
                }.onFailure {
                    AndroidAgentLogger.warn("magpie exit service restore failed: ${it::class.java.simpleName}")
                }
                POLICY_REVIVE -> runCatching { scheduleRevive(app) }
                else -> Unit
            }
        }
    }

    /**
     * HyperOS 划掉最近任务时不一定回调 Service.onTaskRemoved，改用 Activity 生命周期双触发：
     * - 所有 Activity stopped 后延迟 1.2s 检查本包任务列表，任务已消失则停网关（Home 键任务仍在，不触发）；
     * - onActivityDestroyed 后 600ms 复核任务列表作为即时兜底。
     */
    fun watchTaskRemoval(application: Application) {
        val app = application
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var startedCount = 0
            private val handler = Handler(Looper.getMainLooper())
            private var pendingCheck: Runnable? = null
            private var lastStopAtMs = 0L

            private fun triggerStop(context: Context, trigger: String) {
                if (policy(context) != POLICY_KILL) return
                val now = System.currentTimeMillis()
                if (now - lastStopAtMs < 3000L) return
                lastStopAtMs = now
                AndroidAgentLogger.info("magpie exit-kill: task-removed trigger=$trigger")
                MagpieExitService.stopGatewayDetached(context)
            }

            private fun checkTaskGone() {
                val am = app.getSystemService(ActivityManager::class.java)
                val hasOurTask = runCatching {
                    am?.appTasks?.any { info ->
                        val t = info.taskInfo
                        t?.topActivity?.packageName == app.packageName ||
                            t?.baseActivity?.packageName == app.packageName
                    } == true
                }.getOrDefault(true)
                if (!hasOurTask) triggerStop(app, "appTasks-empty")
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) {
                startedCount += 1
                pendingCheck?.let { handler.removeCallbacks(it) }
                pendingCheck = null
            }
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) {
                startedCount = (startedCount - 1).coerceAtLeast(0)
                if (startedCount == 0) {
                    pendingCheck = Runnable {
                        pendingCheck = null
                        checkTaskGone()
                    }.also { handler.postDelayed(it, 1200L) }
                }
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                if (!activity.isChangingConfigurations) {
                    pendingCheck?.let { handler.removeCallbacks(it) }
                    pendingCheck = Runnable {
                        pendingCheck = null
                        checkTaskGone()
                    }.also { handler.postDelayed(it, 600L) }
                }
            }
        })
    }
}
