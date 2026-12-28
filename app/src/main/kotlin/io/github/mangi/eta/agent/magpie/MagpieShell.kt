package io.github.mangi.eta.agent.magpie

import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Magpie 命令执行结果：Root 与普通 shell 统一口径。 */
internal data class ShellResult(
    val ok: Boolean,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val errorCode: String,
    val timedOut: Boolean,
)

/**
 * Magpie 命令统一入口：有 Root 走 [BoundedRootCommandExecutor]，
 * 无 Root 走当前 App UID 的普通 `sh -c`，命令全部由 Fta 内部固定拼装。
 */
internal object MagpieShell {

    private const val IO_JOIN_TIMEOUT_MS = 3000L

    internal suspend fun execute(
        command: String,
        timeoutMs: Long,
        maxOutputBytes: Int = 8192,
    ): ShellResult = if (RootAccess.isGranted) {
        val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
        try {
            val result = executor.execute(
                command,
                timeoutMillis = timeoutMs,
                maxOutputBytes = maxOutputBytes,
            )
            ShellResult(
                ok = result.ok,
                exitCode = result.exitCode,
                stdout = result.stdout,
                stderr = result.stderr,
                errorCode = result.errorCode,
                timedOut = result.timedOut,
            )
        } finally {
            executor.close()
        }
    } else {
        withContext(Dispatchers.IO) {
            executeUnprivileged(command, timeoutMs, maxOutputBytes)
        }
    }

    private fun executeUnprivileged(
        command: String,
        timeoutMs: Long,
        maxOutputBytes: Int,
    ): ShellResult {
        val process = runCatching {
            ProcessBuilder("sh", "-c", command)
                .directory(File("/"))
                .redirectErrorStream(false)
                .start()
        }.getOrElse {
            return ShellResult(false, -1, "", it.message.orEmpty(), "SHELL_START_FAILED", false)
        }
        val pool = Executors.newFixedThreadPool(2)
        return try {
            val stdoutFuture = pool.submit(Callable { process.inputStream.readBounded(maxOutputBytes) })
            val stderrFuture = pool.submit(Callable { process.errorStream.readBounded(maxOutputBytes) })
            val completed = runCatching {
                process.waitFor(timeoutMs.coerceIn(500L, 600_000L), TimeUnit.MILLISECONDS)
            }.getOrDefault(false)
            if (!completed) runCatching { process.destroyForcibly() }
            val stdout = runCatching {
                stdoutFuture.get(IO_JOIN_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            }.getOrNull().orEmpty()
            val stderr = runCatching {
                stderrFuture.get(IO_JOIN_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            }.getOrNull().orEmpty()
            val exitCode = if (completed) runCatching { process.exitValue() }.getOrDefault(-1) else -2
            val errorCode = if (completed) "" else "SHELL_TIMEOUT"
            ShellResult(
                ok = errorCode.isBlank() && exitCode == 0,
                exitCode = exitCode,
                stdout = stdout,
                stderr = stderr,
                errorCode = errorCode,
                timedOut = !completed,
            )
        } finally {
            if (process.isAlive) runCatching { process.destroyForcibly() }
            runCatching { process.outputStream.close() }
            pool.shutdownNow()
        }
    }

    /** 读满上限后停止保存但继续排空管道，避免子进程写满缓冲区挂起。 */
    private fun InputStream.readBounded(maxBytes: Int): String {
        val limit = maxBytes.coerceIn(1, 1024 * 1024)
        val collected = ByteArrayOutputStream(limit.coerceAtMost(32 * 1024))
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = runCatching { read(buffer) }.getOrElse { break }
            if (read < 0) break
            val remaining = limit - collected.size()
            if (remaining > 0) collected.write(buffer, 0, read.coerceAtMost(remaining))
        }
        return collected.toString(StandardCharsets.UTF_8.name())
    }
}
