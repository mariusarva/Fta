package io.github.mangi.eta.agent.magpie

import android.content.Context
import io.github.mangi.eta.agent.terminal.linux.AlpineEnvironmentPaths
import io.github.mangi.eta.agent.terminal.DaemonLogsResult
import io.github.mangi.eta.agent.terminal.DaemonStartResult
import io.github.mangi.eta.agent.terminal.DetachedTask
import io.github.mangi.eta.agent.terminal.DetachedTaskSupervisor
import io.github.mangi.eta.agent.terminal.linux.InstallerShellRunner
import io.github.mangi.eta.agent.terminal.LinuxDistribution
import io.github.mangi.eta.agent.terminal.linux.LinuxEnvironmentPaths
import io.github.mangi.eta.agent.terminal.linux.ProotCommandBuilder
import io.github.mangi.eta.agent.terminal.TerminalEnvironment
import io.github.mangi.eta.agent.terminal.TerminalRuntime
import io.github.mangi.eta.agent.terminal.linux.VerifiedArtifact
import io.github.mangi.eta.agent.terminal.linux.VerifiedArtifactDownloader
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.repository.ProviderRepository
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 上游 77e8dd1 的 MagpieGatewayHost（422 行）在 Fta 的适配版：PRoot 免 Root 网关宿主。
 *
 * 与上游的差异：
 * - 上游 LinuxExecutionBackend.PROOT|CHROOT + requiresRoot 双后端模型，Fta 这里只做 PRoot 单后端，
 *   后端收敛到本文件内的 [MagpieHostBackend]（不向公共 API 扩散假上游枚举）；
 * - 上游用 MagpieInstaller.SERVE_WRAPPER_PATH/GATEWAY_PORT=3425/WEB_PORT=3430 与 rootfs 内
 *   `/opt/eta/magpie/current`，Fta 侧沿用 [MagpieInstaller.APP_API_PORT] 3445 /
 *   [MagpieInstaller.APP_WEB_PORT] 3440，不再另写端口常量；
 * - 上游 MagpieInstaller.readInstallStatus/markerContent/cliWrapperScript/serveWrapperScript 在
 *   Fta 的 MagpieInstaller（模块 ZIP 路径）里不存在，这四段搬进本文件私有实现，语义一致；
 * - 探活走 [MagpieController.awaitGatewayReady]，Provider 接入走 [MagpieProviderLinker.linkOrEnable]。
 */
internal enum class MagpieHostBackend { PROOT }

internal enum class MagpieRunState {
    STOPPED,
    STARTING,
    RUNNING_MANAGED,
    RUNNING_EXTERNAL,
}

internal data class MagpieHostSnapshot(
    val distribution: LinuxDistribution = LinuxDistribution.ALPINE,
    val backend: MagpieHostBackend = MagpieHostBackend.PROOT,
    val environmentReady: Boolean = false,
    val installed: Boolean = false,
    val installedVersion: String? = null,
    val runState: MagpieRunState = MagpieRunState.STOPPED,
    val managedTaskId: String? = null,
    val runningDistribution: LinuxDistribution? = null,
    val gatewayReachable: Boolean = false,
    val providerLinked: Boolean = false,
    val providerEnabled: Boolean = false,
    val providerModelCount: Int = 0,
)

internal sealed interface MagpieActionResult {
    data object Success : MagpieActionResult
    data class Failed(val code: String, val message: String? = null) : MagpieActionResult
}

/** 本机 Magpie 网关宿主管家（PRoot / Alpine）：运行态、启停、Web 密钥与 Provider 接入。 */
internal object MagpieProotHost {

    const val DAEMON_DESCRIPTION = "magpie_gateway"
    const val MAGPIE_DIR_IN_ROOTFS = "/opt/eta/magpie"
    const val CLI_WRAPPER_PATH = "/usr/local/bin/magpie"
    const val SERVE_WRAPPER_PATH = "/usr/local/bin/magpie-gateway-serve"
    const val CONFIG_DIR_IN_LINUX = "/workspace/.magpie"
    const val WEB_KEY_FILE_IN_LINUX = "/workspace/.magpie/.web-key"
    const val GATEWAY_HOST = "127.0.0.1"
    const val GATEWAY_PORT = MagpieInstaller.APP_API_PORT
    const val WEB_PORT = MagpieInstaller.APP_WEB_PORT
    const val GATEWAY_BASE_URL = "http://$GATEWAY_HOST:$GATEWAY_PORT/v1"
    const val WEB_UI_BASE_URL = "http://$GATEWAY_HOST:$WEB_PORT"

    private const val WEB_KEY_BYTES = 24
    private const val MARKER_PROFILE = 1

    private const val FEED_URL = "https://usemagpie.ai/api/latest"
    private const val ASSET_KEY = "magpie-cli-linux-arm64"
    private const val MAX_FEED_BYTES = 512L * 1024L
    private const val MIN_ARTIFACT_BYTES = 10L * 1024L * 1024L
    private const val MAX_ARTIFACT_BYTES = 300L * 1024L * 1024L
    private val VERSION_REGEX = Regex("^[0-9A-Za-z._-]{1,64}$")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
    private val ALLOWED_DOWNLOAD_HOSTS = setOf(
        "usemagpie.ai",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "api.github.com",
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val lifecycleMutex = Mutex()
    private val installMutex = Mutex()
    private val secureRandom = SecureRandom()
    private val artifactDownloader = VerifiedArtifactDownloader()
    private val startCoordinator = MagpieStartCoordinator()

    private val feedClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val _snapshot = MutableStateFlow(MagpieHostSnapshot())
    val snapshot: StateFlow<MagpieHostSnapshot> = _snapshot.asStateFlow()

    /**
     * 请求命中的本机 Magpie 网关未监听时按需拉起；并发请求共享同一轮启动，
     * 等待期间响应 [controller] 的取消信号，避免阻塞停止操作。
     * 已在运行时直接返回 Success（由 start() 的 refresh 判定覆盖）。
     */
    fun ensureStartedForRequest(controller: AgentRunController): MagpieActionResult {
        controller.throwIfCancelled()
        val app = MagpiePaths.contextOrNull() ?: return MagpieActionResult.Failed("HOST_UNINITIALIZED")
        return startCoordinator.awaitStart(controller) {
            AndroidAgentLogger.info("Magpie proot host action=auto_start outcome=requested")
            val result = start(app)
            when (result) {
                MagpieActionResult.Success ->
                    AndroidAgentLogger.info("Magpie proot host action=auto_start outcome=ready")
                is MagpieActionResult.Failed ->
                    AndroidAgentLogger.warn("Magpie proot host action=auto_start outcome=failed code=${result.code}")
            }
            result
        }
    }

    // ── 运行态

    suspend fun snapshot(context: Context): MagpieHostSnapshot = refresh(context)

    suspend fun refresh(context: Context): MagpieHostSnapshot = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val rootfs = AlpineEnvironmentPaths.rootfsDir(app)
        val envReady = ProotCommandBuilder.available() &&
            AlpineEnvironmentPaths.commonToolsReady(rootfs.absolutePath)
        val installStatus = readInstallStatus(rootfs)
        val supervisor = supervisor(app)
        val managed = supervisor.list().firstOrNull { entry ->
            entry.running && isMagpieTask(entry.task)
        }?.task
        val reachable = MagpieProviderLinker.isGatewayReachable()
        val runState = when {
            managed != null -> MagpieRunState.RUNNING_MANAGED
            reachable -> MagpieRunState.RUNNING_EXTERNAL
            else -> MagpieRunState.STOPPED
        }
        val provider = runCatching { ProviderRepository.providerById(MagpieProviderLinker.PROVIDER_ID) }.getOrNull()
        MagpieHostSnapshot(
            distribution = LinuxDistribution.ALPINE,
            backend = MagpieHostBackend.PROOT,
            environmentReady = envReady,
            installed = installStatus.installed,
            installedVersion = installStatus.version,
            runState = runState,
            managedTaskId = managed?.id,
            runningDistribution = managed?.environment?.let(::distributionOf),
            gatewayReachable = reachable,
            providerLinked = provider != null,
            providerEnabled = provider?.isEnabled == true,
            providerModelCount = provider?.models?.size ?: 0,
        ).also { _snapshot.value = it }
    }

    // ── 安装（PRoot rootfs 内 /opt/eta/magpie/current，sha256 + 原子替换）

    suspend fun install(context: Context): MagpieActionResult = installMutex.withLock {
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val rootfs = AlpineEnvironmentPaths.rootfsDir(app)
            if (!ProotCommandBuilder.available()) {
                return@withContext MagpieActionResult.Failed("PROOT_UNAVAILABLE")
            }
            if (!AlpineEnvironmentPaths.commonToolsReady(rootfs.absolutePath)) {
                return@withContext MagpieActionResult.Failed("ENVIRONMENT_NOT_READY")
            }
            val release = fetchFeed().getOrElse { throwable ->
                AndroidAgentLogger.warn(
                    "Magpie proot host action=install outcome=feed_failed errorType=${throwable.safeLogType()}",
                )
                return@withContext MagpieActionResult.Failed("RELEASE_FEED_FAILED")
            }
            val downloadTarget = File(AlpineEnvironmentPaths.artifactDir(app), release.artifact.fileName)
            val downloaded = try {
                artifactDownloader.download(release.artifact, downloadTarget)
            } catch (cancelled: CancellationException) {
                downloadTarget.delete()
                throw cancelled
            }
            if (!downloaded) {
                downloadTarget.delete()
                return@withContext MagpieActionResult.Failed("DOWNLOAD_FAILED")
            }
            try {
                coroutineContext.ensureActive()
                if (!activateBinary(rootfs, downloadTarget)) {
                    return@withContext MagpieActionResult.Failed("ACTIVATING_FAILED")
                }
                coroutineContext.ensureActive()
                if (!verifyAndMark(app, rootfs, release.version)) {
                    rollbackBinary(rootfs)
                    return@withContext MagpieActionResult.Failed("VERIFYING_FAILED")
                }
                cleanupPrevious(rootfs)
                refresh(app)
                AndroidAgentLogger.info(
                    "Magpie proot host action=install outcome=installed version=${release.version}",
                )
                MagpieActionResult.Success
            } finally {
                downloadTarget.delete()
            }
        }
    }

    private suspend fun fetchFeed(): Result<MagpieReleaseInfo> = withContext(Dispatchers.IO) {
        try {
            val parsedUrl = FEED_URL.toHttpUrlOrNull()
                ?: return@withContext Result.failure(IllegalArgumentException("invalid_feed_url"))
            if (!parsedUrl.isHttps || parsedUrl.host.lowercase() !in ALLOWED_DOWNLOAD_HOSTS) {
                return@withContext Result.failure(IllegalArgumentException("invalid_feed_url"))
            }
            val request = Request.Builder().url(parsedUrl).header("Accept", "application/json").get().build()
            val body = feedClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("http_${response.code}"))
                }
                val bytes = response.peekBody(MAX_FEED_BYTES + 1).bytes()
                if (bytes.size > MAX_FEED_BYTES) {
                    return@withContext Result.failure(IllegalStateException("feed_too_large"))
                }
                bytes.toString(Charsets.UTF_8)
            }
            val info = parseFeed(body) ?: return@withContext Result.failure(IllegalStateException("invalid_release_feed"))
            Result.success(info)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    private fun parseFeed(body: String): MagpieReleaseInfo? {
        val root = try {
            json.parseToJsonElement(body) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: return null
        val version = (root["version"] as? JsonPrimitive)?.contentOrNull
            ?.trim()?.removePrefix("v")?.takeIf { VERSION_REGEX.matches(it) } ?: return null
        val assets = root["assets"] as? JsonObject ?: return null
        val entry = assets[ASSET_KEY] as? JsonObject ?: return null
        val primaryUrl = (entry["url"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?.takeIf(::isAllowedDownloadUrl) ?: return null
        val githubUrl = (entry["github"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(::isAllowedDownloadUrl)
        val sha256 = (entry["sha256"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
            ?.takeIf { SHA256_REGEX.matches(it) } ?: return null
        val sizeBytes = (entry["size"] as? JsonPrimitive)?.longOrNull
            ?.takeIf { it in MIN_ARTIFACT_BYTES..MAX_ARTIFACT_BYTES } ?: return null
        val artifact = VerifiedArtifact(
            id = "magpie",
            version = version,
            fileName = "magpie-$version-linux-arm64",
            url = primaryUrl,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            fallbackUrls = listOfNotNull(githubUrl?.takeIf { it != primaryUrl }),
        )
        return MagpieReleaseInfo(version = version, artifact = artifact)
    }

    private fun isAllowedDownloadUrl(rawUrl: String): Boolean {
        val parsed = rawUrl.toHttpUrlOrNull() ?: return false
        return parsed.isHttps && parsed.host.lowercase() in ALLOWED_DOWNLOAD_HOSTS
    }

    /** 临时目录 → chmod 0755 → 原子 mv 到 current；保留 previous 供校验失败回滚。 */
    private fun activateBinary(rootfs: File, downloadedFile: File): Boolean = try {
        val magpieRoot = File(rootfs, MAGPIE_DIR_IN_ROOTFS)
        val currentDir = File(magpieRoot, "current")
        val installingDir = File(magpieRoot, "current.installing")
        val previousDir = File(magpieRoot, "previous")
        installingDir.deleteRecursively()
        previousDir.deleteRecursively()
        check(magpieRoot.mkdirs() || magpieRoot.isDirectory)
        check(installingDir.mkdirs())
        val targetBin = File(installingDir, "magpie")
        downloadedFile.copyTo(targetBin, overwrite = true)
        check(targetBin.setExecutable(true, false))
        if (currentDir.exists()) {
            check(currentDir.renameTo(previousDir))
        }
        if (!installingDir.renameTo(currentDir)) {
            if (previousDir.exists()) previousDir.renameTo(currentDir)
            error("rename_failed")
        }
        val localBin = File(rootfs, "usr/local/bin").apply { check(mkdirs() || isDirectory) }
        File(localBin, "magpie").apply {
            writeText(cliWrapperScript())
            check(setExecutable(true, false))
        }
        File(localBin, "magpie-gateway-serve").apply {
            writeText(serveWrapperScript())
            check(setExecutable(true, false))
        }
        AndroidAgentLogger.info("Magpie proot host action=activate outcome=succeeded")
        true
    } catch (throwable: Throwable) {
        AndroidAgentLogger.warn(
            "Magpie proot host action=activate outcome=failed errorType=${throwable.safeLogType()}",
        )
        false
    }

    private suspend fun verifyAndMark(context: Context, rootfs: File, version: String): Boolean {
        val verifyResult = InstallerShellRunner.run(
            command = "$CLI_WRAPPER_PATH --version",
            timeoutSeconds = 20,
            environment = TerminalEnvironment.ALPINE,
            linuxRootfsPath = rootfs.absolutePath,
        )
        AndroidAgentLogger.info(
            "Magpie proot host action=verify outcome=${if (verifyResult.exitCode == 0) "succeeded" else "failed"} " +
                "exitCode=${verifyResult.exitCode}",
        )
        if (verifyResult.exitCode != 0) return false
        return writeMarker(rootfs, version)
    }

    private fun writeMarker(rootfs: File, version: String): Boolean = runCatching {
        val marker = File(rootfs, MARKER_FILE)
        marker.writeText("profile=$MARKER_PROFILE\nversion=${version.trim()}\n")
        marker.setReadable(true, false)
        marker.length() > 0L
    }.getOrDefault(false)

    private fun rollbackBinary(rootfs: File) {
        val magpieRoot = File(rootfs, MAGPIE_DIR_IN_ROOTFS)
        val currentDir = File(magpieRoot, "current")
        val previousDir = File(magpieRoot, "previous")
        runCatching {
            currentDir.deleteRecursively()
            if (previousDir.exists()) previousDir.renameTo(currentDir)
        }
    }

    private fun cleanupPrevious(rootfs: File) {
        runCatching { File(rootfs, "$MAGPIE_DIR_IN_ROOTFS/previous").deleteRecursively() }
    }

    private fun readInstallStatus(rootfs: File): InstalledBinary {
        val marker = File(rootfs, MARKER_FILE)
        if (!marker.isFile) return InstalledBinary(installed = false)
        return runCatching {
            var revisionOk = false
            var version: String? = null
            marker.useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim()
                    if (line == "profile=$MARKER_PROFILE") revisionOk = true
                    if (line.startsWith("version=")) {
                        version = line.removePrefix("version=").trim().takeIf { it.isNotBlank() }
                    }
                }
            }
            InstalledBinary(installed = revisionOk, version = if (revisionOk) version else null)
        }.getOrDefault(InstalledBinary(installed = false))
    }

    private fun cliWrapperScript(): String = """
        #!/bin/sh
        export XDG_CONFIG_HOME=$CONFIG_DIR_IN_LINUX
        export MAGPIE_NO_KEYCHAIN=1
        exec $MAGPIE_DIR_IN_ROOTFS/current/magpie "${'$'}@"
    """.trimIndent() + "\n"

    private fun serveWrapperScript(): String = """
        #!/bin/sh
        export XDG_CONFIG_HOME=$CONFIG_DIR_IN_LINUX
        export MAGPIE_NO_KEYCHAIN=1
        export MAGPIE_ADDR=$GATEWAY_HOST:$GATEWAY_PORT
        if [ -r $WEB_KEY_FILE_IN_LINUX ]; then
          IFS= read -r MAGPIE_WEB_KEY < $WEB_KEY_FILE_IN_LINUX || true
          export MAGPIE_WEB_KEY
        fi
        exec $MAGPIE_DIR_IN_ROOTFS/current/magpie serve --web=$GATEWAY_HOST:$WEB_PORT "${'$'}@"
    """.trimIndent() + "\n"

    // ── 启停

    suspend fun start(context: Context): MagpieActionResult = lifecycleMutex.withLock {
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val current = refresh(app)
            if (current.runState == MagpieRunState.RUNNING_MANAGED ||
                current.runState == MagpieRunState.RUNNING_EXTERNAL
            ) {
                return@withContext MagpieActionResult.Success
            }
            if (!current.environmentReady) {
                return@withContext MagpieActionResult.Failed("ENVIRONMENT_NOT_READY")
            }
            if (!current.installed) {
                return@withContext MagpieActionResult.Failed("NOT_INSTALLED")
            }
            if (ensureWebKey() == null) {
                return@withContext MagpieActionResult.Failed("WEB_KEY_FAILED")
            }

            _snapshot.value = current.copy(runState = MagpieRunState.STARTING)
            val result = supervisor(app).start(
                command = SERVE_WRAPPER_PATH,
                cwd = TerminalRuntime.LINUX_WORKSPACE_PATH,
                identity = "user",
                environment = TerminalEnvironment.ALPINE,
                description = DAEMON_DESCRIPTION,
            )
            val task = when (result) {
                is DaemonStartResult.Started -> result.task
                is DaemonStartResult.Failed -> {
                    AndroidAgentLogger.warn("Magpie proot host action=start outcome=failed code=${result.code}")
                    refresh(app)
                    return@withContext MagpieActionResult.Failed(result.code, result.message)
                }
            }
            // 等网关就绪（awaitGatewayReady 自带 40×250ms 轮询）；超时但进程还在跑就算启动成功。
            when (MagpieController.awaitGatewayReady()) {
                MagpieController.GatewayReady.READY -> {
                    refresh(app)
                    return@withContext MagpieActionResult.Success
                }
                MagpieController.GatewayReady.PROCESS_GONE -> {
                    AndroidAgentLogger.warn("Magpie proot host action=start outcome=exited_early")
                    refresh(app)
                    return@withContext MagpieActionResult.Failed("EXITED_EARLY")
                }
                MagpieController.GatewayReady.TIMEOUT -> Unit
            }
            // 超时后区分两种判定：进程还在跑按 fork 既有语义视为启动成功（restart 由 watchdog 兜底）；
            // 进程已不在则报 STARTUP_TIMEOUT，与 PROCESS_GONE 的 EXITED_EARLY 区分开，供上层文案映射。
            val stillAlive = supervisor(app).list().any { entry -> entry.task.id == task.id && entry.running }
            refresh(app)
            if (stillAlive) {
                MagpieActionResult.Success
            } else {
                AndroidAgentLogger.warn("Magpie proot host action=start outcome=startup_timeout")
                MagpieActionResult.Failed("STARTUP_TIMEOUT")
            }
        }
    }

    suspend fun stop(context: Context): MagpieActionResult = lifecycleMutex.withLock {
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val supervisor = supervisor(app)
            val tasks = supervisor.list().filter { entry -> isMagpieTask(entry.task) }
            var allStopped = true
            tasks.forEach { entry ->
                if (!supervisor.stop(entry.task.id)) allStopped = false
            }
            refresh(app)
            if (allStopped) {
                AndroidAgentLogger.info("Magpie proot host action=stop outcome=stopped count=${tasks.size}")
                MagpieActionResult.Success
            } else {
                MagpieActionResult.Failed("STOP_FAILED")
            }
        }
    }

    suspend fun readLogs(context: Context): DaemonLogsResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val supervisor = supervisor(app)
        val task = supervisor.list()
            .filter { entry -> isMagpieTask(entry.task) }
            .maxByOrNull { entry -> entry.task.startedAt }
            ?.task
            ?: return@withContext DaemonLogsResult(ok = false, code = "NO_LOGS")
        supervisor.readLogs(task.id)
    }

    // ── Provider 接入

    suspend fun linkProvider(): Int = MagpieProviderLinker.linkOrEnable(null)

    // ── Web 管理页密钥（路径与上游 PRoot 分支一致：/workspace/.magpie/.web-key，0600）

    suspend fun ensureWebKey(): String? = withContext(Dispatchers.IO) {
        readWebKey() ?: generateWebKey().let { fresh -> if (writeWebKey(fresh)) fresh else null }
    }

    suspend fun rotateWebKey(): Boolean = withContext(Dispatchers.IO) {
        writeWebKey(generateWebKey())
    }

    private fun webKeyFile(): File = File(TerminalRuntime.userWorkspacePath, ".magpie/.web-key")

    private fun readWebKey(): String? {
        val file = webKeyFile()
        if (!file.isFile) return null
        return runCatching { file.readText().trim().takeIf(::isValidWebKey) }.getOrNull()
    }

    private fun writeWebKey(key: String): Boolean = runCatching {
        val dir = File(TerminalRuntime.userWorkspacePath, ".magpie").apply { mkdirs() }
        val tmp = File(dir, ".web-key.tmp")
        tmp.writeText("$key\n")
        tmp.setReadable(false, false)
        tmp.setWritable(false, false)
        tmp.setReadable(true, true)
        tmp.setWritable(true, true)
        val target = File(dir, ".web-key")
        if (target.exists() && !target.delete()) error("delete_failed")
        check(tmp.renameTo(target))
        true
    }.getOrElse { throwable ->
        AndroidAgentLogger.warn(
            "Magpie proot host action=write_web_key outcome=failed errorType=${throwable.safeLogType()}",
        )
        false
    }

    private fun generateWebKey(): String {
        val bytes = ByteArray(WEB_KEY_BYTES)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun isValidWebKey(value: String): Boolean =
        value.length in 32..128 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    internal fun isMagpieTask(task: DetachedTask): Boolean =
        task.description == DAEMON_DESCRIPTION || task.command.contains(SERVE_WRAPPER_PATH)

    private fun distributionOf(environment: TerminalEnvironment): LinuxDistribution? = when (environment) {
        TerminalEnvironment.ALPINE -> LinuxDistribution.ALPINE
        TerminalEnvironment.DEBIAN -> LinuxDistribution.DEBIAN
        TerminalEnvironment.ANDROID -> null
    }

    private fun supervisor(context: Context): DetachedTaskSupervisor = DetachedTaskSupervisor(
        logger = AndroidAgentLogger,
        recordsFile = DetachedTaskSupervisor.defaultRecordsFile(context),
        linuxRootfsPathProvider = { env ->
            distributionOf(env)?.let { distribution ->
                LinuxEnvironmentPaths.rootfsDir(context, distribution).absolutePath
            }
        },
    )

    private const val MARKER_FILE = ".eta-magpie-ready"
}

/** 发布清单解析结果（Magpie 官方 linux-arm64 无 GUI 静态二进制）。 */
internal data class MagpieReleaseInfo(
    val version: String,
    val artifact: VerifiedArtifact,
)

/** rootfs 内已装状态（读 marker 文件得出）。 */
internal data class InstalledBinary(
    val installed: Boolean,
    val version: String? = null,
)
