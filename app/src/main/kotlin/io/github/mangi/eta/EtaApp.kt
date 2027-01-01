package io.github.mangi.eta

import io.github.mangi.eta.agent.voice.asr.SpeechOssUpload
import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Handler
import android.os.Looper
import io.github.mangi.eta.agent.skill.SkillRuntime
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.terminal.TerminalRuntime
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.core.CrashReportStore
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.data.repository.McpServerRepository
import io.github.mangi.eta.data.repository.LinuxEnvironmentSettingsRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.ScheduledTaskRepository
import io.github.mangi.eta.ui.app.PredictiveBackController
import io.github.mangi.eta.ui.icon.AppIconManager
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * 模块 UI 进程的 Application。
 *
 * 在进程启动时注册 [XposedServiceHelper] 监听器，框架会通过 XposedProvider 推送 binder，
 * 随后 UI 即可拿到 [XposedService] 写入 RemotePreferences，跨进程同步到各 hook 进程。
 *
 * UI 侧通过 [XposedService] 写入 RemotePreferences。
 */
class EtaApp : Application(), XposedServiceHelper.OnServiceListener {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    interface ServiceStateListener {
        fun onServiceStateChanged(service: XposedService?)
    }

    override fun onCreate() {
        super.onCreate()
        // 崩溃自救页跑在独立 :crash 进程：只需要字符串表，绝不初始化运行时、不碰备份还原，
        // 否则主进程刚崩就被自救页的初始化再拖崩一次。
        if (Application.getProcessName().endsWith(CRASH_PROCESS_SUFFIX)) {
            AppStrings.init(this)
        io.github.mangi.eta.data.storage.InlineMediaStore.init(this)
            return
        }
        // 全量备份还原必须在 Room / DataStore 打开前落地，否则打开的是旧库。
        runCatching { io.github.mangi.eta.data.repository.EtaFullBackupArchive.applyPendingRestore(this) }
        AppStrings.init(this)
        // 落盘运行日志：logcat 只有 2 MiB 环形缓冲，出事再翻就没了（见 AgentLogFile）
        io.github.mangi.eta.core.AgentLogFile.init(this)
        CrashReportStore.install(this)
        Prefs.initLocal(this)
        if (!AppProcessPolicy.shouldInitializeFullRuntime(Application.getProcessName(), packageName)) {
            return
        }
        CrashReportStore.checkSystemExitCrash(this)
        TerminalRuntime.initialize(this)
        RootAccess.initialize(this)
        applicationScope.launch { TerminalRuntime.backgroundJobs(this@EtaApp).resume() }
        SettingsDataStore.init(this)
        AppIconManager.migrateToFeiniuOnce(this)
        AppIconManager.normalizeOnStartup(this)
        io.github.mangi.eta.agent.magpie.MagpiePaths.attach(this)
        // prefs 被清过（卸载重装/清数据）时，按已知位置把网关目录找回来
        applicationScope.launch {
            runCatching { io.github.mangi.eta.agent.magpie.MagpieLifecycle.detectRootIfMissing(this@EtaApp) }
        }
        io.github.mangi.eta.agent.magpie.MagpieWatchdog.start(this)
        io.github.mangi.eta.agent.magpie.MagpieLifecycle.ensureServices(this)
        io.github.mangi.eta.agent.magpie.MagpieLifecycle.watchTaskRemoval(this)
        // 自动备份：进程起来先排闹钟，再按周期判断要不要补一次（没开启直接跳过）。
        applicationScope.launch {
            runCatching {
                io.github.mangi.eta.agent.automation.AutoBackupAlarm.refresh(this@EtaApp)
                io.github.mangi.eta.data.repository.AutoBackupRunner.maybeRun(this@EtaApp)
                io.github.mangi.eta.agent.automation.AutoBackupAlarm.refresh(this@EtaApp)
            }.onFailure { throwable ->
                io.github.mangi.eta.core.AndroidAgentLogger.warn(
                    "Auto backup startup skipped: type=" + throwable.javaClass.simpleName
                )
            }
        }
        // 空间管理 M3：自动清理（开关开启且距上次 ≥24h 才跑）。
        applicationScope.launch {
            runCatching {
                io.github.mangi.eta.agent.storage.StorageAutoClean.maybeRun(this@EtaApp)
            }.onFailure { throwable ->
                AndroidAgentLogger.warn(
                    "Storage auto clean skipped: type=" + throwable.javaClass.simpleName
                )
            }
        }
        val predictiveBackEnabled = runBlocking(Dispatchers.IO) {
            AppearanceSettingsRepository.settings().predictiveBackEnabled
        }
        PredictiveBackController.apply(applicationInfo, predictiveBackEnabled)
        AgentMemoryRepository.init(this)
        ProviderRepository.init(this)
        McpServerRepository.init(this)
        ScheduledTaskRepository.init(this)
        // 只绑定 context，不读角色库；否则首次点「角色」按钮时 CharacterRepository 未初始化，
        // list() 抛异常被调用方吞成空列表，表现为「角色列表空白，进一次角色库后才有」。
        io.github.mangi.eta.data.repository.CharacterRepository.initialize(this)
        applicationScope.launch {
            runCatching {
                ScheduledTaskRepository.reconcileAfterRestartOrClockChange(
                    recomputeAllSchedules = false,
                    rescheduleAlarm = true,
                    context = this@EtaApp,
                )
            }.onFailure { throwable ->
                AndroidAgentLogger.warn(
                    "Scheduled task reconcile failed: type=${throwable.safeLogType()}"
                )
            }
        }
        XposedServiceHelper.registerListener(this)
        applicationScope.launch {
            try {
                SpeechOssUpload(this@EtaApp).retryPending(this@EtaApp)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                AndroidAgentLogger.warn("Fta speech cleanup unavailable: type=${error.javaClass.simpleName}")
            }
        }
        applicationScope.launch {
            LinuxEnvironmentSettingsRepository.initialize(this@EtaApp)
            runCatching {
                SkillRuntime.createIndexService(this@EtaApp).listInstalledSkills()
            }.onFailure { throwable ->
                AndroidAgentLogger.warn(
                    "Agent skill index prewarm failed: type=${throwable.safeLogType()}"
                )
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            BrowserSessionRegistry.releaseIdlePages()
        }
    }

    override fun onServiceBind(service: XposedService) {
        serviceInstance = service
        Prefs.reconcileAgentPreferences(service)
        dispatch(service)
    }

    override fun onServiceDied(service: XposedService) {
        // 只有当前持有的 service 死亡时才清空并派发 null；
        // 多 framework 场景下死掉的可能是已被替换的旧实例，无需影响 UI。
        if (serviceInstance === service) {
            serviceInstance = null
            dispatch(null)
        }
    }

    companion object {
        /** 崩溃自救页所在的独立进程后缀；该进程不初始化任何运行时。 */
        private const val CRASH_PROCESS_SUFFIX = ":crash"

        @Volatile
        var serviceInstance: XposedService? = null
            private set

        private val listeners = CopyOnWriteArraySet<ServiceStateListener>()
        private val mainHandler = Handler(Looper.getMainLooper())

        fun addServiceStateListener(listener: ServiceStateListener, notifyImmediately: Boolean) {
            listeners.add(listener)
            if (notifyImmediately) {
                dispatchTo(listener, serviceInstance)
            }
        }

        fun removeServiceStateListener(listener: ServiceStateListener) {
            listeners.remove(listener)
        }

        private fun dispatch(service: XposedService?) {
            listeners.forEach { dispatchTo(it, service) }
        }

        private fun dispatchTo(listener: ServiceStateListener, service: XposedService?) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                listener.onServiceStateChanged(service)
            } else {
                mainHandler.post {
                    if (listeners.contains(listener)) {
                        listener.onServiceStateChanged(service)
                    }
                }
            }
        }
    }
}
