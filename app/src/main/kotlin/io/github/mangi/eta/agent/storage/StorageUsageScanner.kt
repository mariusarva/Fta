package io.github.mangi.eta.agent.storage

import android.content.Context
import android.os.Environment
import android.os.StatFs
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import io.github.mangi.eta.agent.magpie.MagpiePaths
import io.github.mangi.eta.agent.magpie.MagpieStandaloneBackup
import io.github.mangi.eta.agent.terminal.linux.AlpineEnvironmentPaths
import io.github.mangi.eta.agent.terminal.DetachedTaskSupervisor
import io.github.mangi.eta.agent.terminal.LinuxDistribution
import io.github.mangi.eta.agent.terminal.linux.LinuxEnvironmentPaths
import io.github.mangi.eta.agent.terminal.TerminalRuntime
import io.github.mangi.eta.agent.terminal.WorkspaceRoot
import io.github.mangi.eta.core.AgentLogFile
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.data.repository.AutoBackupRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import kotlin.coroutines.CoroutineContext

/**
 * 空间占用分类统计结果。
 *
 * M1 只读：只扫描求和，不做任何清理动作。
 */
internal data class StorageCategoryUsage(
    val id: String,
    val label: String,
    val bytes: Long,
    val itemCount: Int,
    val requiresRoot: Boolean,
    val detail: String = "",
)

internal data class StorageUsageSnapshot(
    val scannedAtMs: Long,
    val totalBytes: Long,
    val volumeFreeBytes: Long,
    val volumeTotalBytes: Long,
    val categories: List<StorageCategoryUsage>,
)

internal object StorageUsageScanner {

    /** 单次扫描最多遍历的文件条目数，防止自定义工作区指向 /storage/emulated/0 时扫描失控。 */
    private const val MAX_ENTRIES = 100_000

    suspend fun scan(context: Context): StorageUsageSnapshot = withContext(Dispatchers.IO) {
        val app = context.applicationContext ?: context
        val coroutineCtx = currentCoroutineContext()
        val categories = ArrayList<StorageCategoryUsage>(11)

        // 1. 生成图片
        categories += runCatching {
            val dir = GeneratedImageStore.storageDir(app)
            val bytes = GeneratedImageStore.totalStorageBytes(app)
            val count = dir.listFiles()
                ?.count {
                    it.isFile &&
                        it.name != "index.json" &&
                        !it.name.endsWith(".tmp") &&
                        !it.name.endsWith(".bak") &&
                        !it.name.endsWith(".new")
                } ?: 0
            StorageCategoryUsage(
                id = "generated_images",
                label = "生成图片",
                bytes = bytes,
                itemCount = count,
                requiresRoot = false,
                detail = dir.absolutePath,
            )
        }.getOrElse {
            StorageCategoryUsage("generated_images", "生成图片", 0L, 0, false)
        }

        // 2. 对话数据库（Room，整目录含 -wal/-shm）
        categories += runCatching {
            val dbDir = app.getDatabasePath("eta.db").parentFile
            val (bytes, count) = dirStats(dbDir, coroutineCtx)
            StorageCategoryUsage(
                id = "conversations_db",
                label = "对话数据库",
                bytes = bytes,
                itemCount = count,
                requiresRoot = false,
                detail = dbDir?.absolutePath.orEmpty(),
            )
        }.getOrElse {
            StorageCategoryUsage("conversations_db", "对话数据库", 0L, 0, false)
        }

        // 3. 运行日志
        categories += runCatching {
            val dir = AgentLogFile.directory() ?: File(app.filesDir, "logs")
            val (bytes, count) = dirStats(dir, coroutineCtx)
            StorageCategoryUsage(
                id = "logs",
                label = "运行日志",
                bytes = bytes,
                itemCount = count,
                requiresRoot = false,
                detail = dir.absolutePath,
            )
        }.getOrElse {
            StorageCategoryUsage("logs", "运行日志", 0L, 0, false)
        }

        // 4. 崩溃报告（CrashReportStore.CRASH_DIR = crash_reports）
        categories += runCatching {
            val dir = File(app.filesDir, "crash_reports")
            val (bytes, count) = dirStats(dir, coroutineCtx)
            StorageCategoryUsage(
                id = "crash_reports",
                label = "崩溃报告",
                bytes = bytes,
                itemCount = count,
                requiresRoot = false,
                detail = dir.absolutePath,
            )
        }.getOrElse {
            StorageCategoryUsage("crash_reports", "崩溃报告", 0L, 0, false)
        }

        // 5. 备份：默认备份目录（共享存储或外部私有）+ Magpie 独立备份目录
        categories += runCatching {
            val autoDir = AutoBackupRunner.defaultDirectory(app)
            val sharedAutoDir = File(Environment.getExternalStorageDirectory(), AutoBackupRunner.DIR_NAME)
            val magpieDir = File(MagpieStandaloneBackup.DIR)
            val candidates = listOf(autoDir, sharedAutoDir, magpieDir)
                .distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
            var bytes = 0L
            var count = 0
            val visited = HashSet<String>()
            for (dir in candidates) {
                val key = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
                if (!visited.add(key)) continue
                val (b, c) = dirStats(dir, coroutineCtx)
                bytes += b
                count += c
            }
            StorageCategoryUsage(
                id = "backups",
                label = "备份",
                bytes = bytes,
                itemCount = count,
                requiresRoot = false,
                detail = candidates.joinToString("、") { it.absolutePath },
            )
        }.getOrElse {
            StorageCategoryUsage("backups", "备份", 0L, 0, false)
        }

        // 6. Linux 环境（Alpine / Debian rootfs + 安装包缓存）
        categories += runCatching {
            val dirs = listOf(
                LinuxEnvironmentPaths.environmentDir(app, LinuxDistribution.ALPINE),
                LinuxEnvironmentPaths.environmentDir(app, LinuxDistribution.DEBIAN),
                AlpineEnvironmentPaths.artifactDir(app),
            )
            var bytes = 0L
            var count = 0
            var firstPath = ""
            for (dir in dirs) {
                if (firstPath.isEmpty()) firstPath = dir.absolutePath
                val (b, c) = dirStats(dir, coroutineCtx)
                bytes += b
                count += c
            }
            StorageCategoryUsage(
                id = "linux_env",
                label = "Linux 环境",
                bytes = bytes,
                itemCount = count,
                requiresRoot = false,
                detail = firstPath,
            )
        }.getOrElse {
            StorageCategoryUsage("linux_env", "Linux 环境", 0L, 0, false)
        }

        // 7. 终端工作区（可能被用户自定义到 /storage/emulated/0）
        categories += runCatching {
            val dir = WorkspaceRoot.resolve(app)
            val (bytes, count, truncated) = dirStatsBounded(dir, coroutineCtx)
            StorageCategoryUsage(
                id = "workspace",
                label = "终端工作区",
                bytes = bytes,
                itemCount = count,
                requiresRoot = false,
                detail = dir.absolutePath + if (truncated) "（已截断）" else "",
            )
        }.getOrElse {
            StorageCategoryUsage("workspace", "终端工作区", 0L, 0, false)
        }

        // 8. 后台任务日志（宿主侧 daemon 目录，两处去重）
        categories += runCatching {
            val dirs = listOf(
                File(DetachedTaskSupervisor.DEFAULT_DAEMON_DIR),
                File(TerminalRuntime.userWorkspacePath, "daemon"),
            )
            var bytes = 0L
            var count = 0
            val visited = HashSet<String>()
            for (dir in dirs) {
                val key = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
                if (!visited.add(key)) continue
                val (b, c) = dirStats(dir, coroutineCtx)
                bytes += b
                count += c
            }
            StorageCategoryUsage(
                id = "daemon_logs",
                label = "后台任务日志",
                bytes = bytes,
                itemCount = count,
                requiresRoot = false,
                detail = DetachedTaskSupervisor.DEFAULT_DAEMON_DIR,
            )
        }.getOrElse {
            StorageCategoryUsage("daemon_logs", "后台任务日志", 0L, 0, false)
        }

        // 9. Magpie 网关（root 目录，需 Root 才可度量）
        categories += runCatching {
            MagpiePaths.attach(app)
            val path = MagpiePaths.root()
            val bytes = measureWithRootDu(path)
            StorageCategoryUsage(
                id = "magpie",
                label = "Magpie 网关",
                bytes = bytes,
                itemCount = 0,
                requiresRoot = true,
                detail = if (bytes > 0L) path else "需 Root",
            )
        }.getOrElse {
            StorageCategoryUsage("magpie", "Magpie 网关", 0L, 0, true, "需 Root")
        }

        // 10. 技能
        categories += runCatching {
            val dir = File(app.filesDir, "skills")
            val (bytes, count) = dirStats(dir, coroutineCtx)
            StorageCategoryUsage(
                id = "skills",
                label = "技能",
                bytes = bytes,
                itemCount = count,
                requiresRoot = false,
                detail = dir.absolutePath,
            )
        }.getOrElse {
            StorageCategoryUsage("skills", "技能", 0L, 0, false)
        }

        // 11. 应用缓存
        categories += runCatching {
            val dir = app.cacheDir
            val (bytes, count) = dirStats(dir, coroutineCtx)
            StorageCategoryUsage(
                id = "app_cache",
                label = "应用缓存",
                bytes = bytes,
                itemCount = count,
                requiresRoot = false,
                detail = dir.absolutePath,
            )
        }.getOrElse {
            StorageCategoryUsage("app_cache", "应用缓存", 0L, 0, false)
        }

        val stat = runCatching { StatFs(app.filesDir.path) }.getOrNull()
        StorageUsageSnapshot(
            scannedAtMs = System.currentTimeMillis(),
            totalBytes = categories.sumOf { it.bytes },
            volumeFreeBytes = stat?.availableBytes ?: 0L,
            volumeTotalBytes = stat?.totalBytes ?: 0L,
            categories = categories,
        )
    }

    private fun isSymbolicLink(file: File): Boolean =
        runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)

    private suspend fun dirStats(dir: File?, coroutineCtx: CoroutineContext): Pair<Long, Int> {
        val (bytes, count, _) = dirStatsBounded(dir, coroutineCtx)
        return bytes to count
    }

    private suspend fun dirStatsBounded(
        dir: File?,
        coroutineCtx: CoroutineContext,
    ): Triple<Long, Int, Boolean> {
        if (dir == null) return Triple(0L, 0, false)
        if (!runCatching { dir.exists() }.getOrDefault(false)) return Triple(0L, 0, false)
        var bytes = 0L
        var count = 0
        var visited = 0
        var truncated = false
        runCatching {
            dir.walkTopDown()
                .onEnter { current ->
                    coroutineCtx.ensureActive()
                    if (current != dir && isSymbolicLink(current)) {
                        return@onEnter false
                    }
                    true
                }
                .forEach { file ->
                    coroutineCtx.ensureActive()
                    if (isSymbolicLink(file)) return@forEach
                    visited += 1
                    if (visited > MAX_ENTRIES) {
                        truncated = true
                        return@forEach
                    }
                    if (file.isFile) {
                        bytes += file.length()
                        count += 1
                    }
                }
        }
        return Triple(bytes, count, truncated)
    }

    /** 用现有 BoundedRootCommandExecutor 跑 `du -sk`，无 Root 或失败返回 0。 */
    private fun measureWithRootDu(path: String): Long {
        val safePath = path.replace("\"", "")
        val result = runCatching {
            BoundedRootCommandExecutor(AndroidAgentLogger).use { executor ->
                executor.execute(
                    command = "du -sk \"$safePath\" 2>/dev/null",
                    timeoutMillis = 10_000L,
                )
            }
        }.getOrNull() ?: return 0L
        if (!result.ok) return 0L
        val kb = result.stdout.lineSequence()
            .mapNotNull { line ->
                line.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull()
            }
            .firstOrNull() ?: return 0L
        return (kb * 1024L).coerceAtLeast(0L)
    }
}
