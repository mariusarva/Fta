package io.github.mangi.eta.agent.storage

import android.content.Context
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import io.github.mangi.eta.agent.magpie.MagpiePaths
import io.github.mangi.eta.agent.magpie.MagpieUpdater
import io.github.mangi.eta.agent.terminal.linux.AlpineEnvironmentPaths
import io.github.mangi.eta.core.AgentLogFile
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 单个可执行的清理动作。 */
internal data class StorageCleanAction(
    val id: String,
    val label: String,
    val summary: String,
)

/** 清理结果：实际释放字节数、移除条目数、给用户的提示。 */
internal data class StorageCleanOutcome(
    val freedBytes: Long,
    val removedCount: Int,
    val message: String,
)

/**
 * 空间管理 M2：按分类提供有限、可预期的清理动作。
 *
 * 约束：
 * - 生成图片必须走 GeneratedImageStore.deleteRecord / clearAll，保持索引一致。
 * - 清应用缓存跳过 linux-installer（属于 Linux 安装缓存分类）。
 * - Magpie 只动 cacheDir/magpie-install 与 bin/magpie.dl，不动 bin/magpie、bun/、scripts/；
 *   检测到更新进行中则跳过 magpie.dl。
 */
internal object StorageUsageCleaner {

    private const val DAY_MS = 86_400_000L

    fun actionsFor(categoryId: String): List<StorageCleanAction> = when (categoryId) {
        "generated_images" -> listOf(
            StorageCleanAction(
                id = "older_30d",
                label = "清理 30 天前的图片",
                summary = "删除 30 天前生成的图片文件与索引记录",
            ),
            StorageCleanAction(
                id = "all",
                label = "清空全部生成图片",
                summary = "删除全部已生成图片（含索引记录）",
            ),
        )
        "logs" -> listOf(
            StorageCleanAction(
                id = "older_7d",
                label = "清理 7 天前的日志",
                summary = "删除 7 天前的运行日志文件",
            ),
            StorageCleanAction(
                id = "clear_all",
                label = "清空历史日志",
                summary = "删除除今天以外的全部日志文件",
            ),
        )
        "app_cache" -> listOf(
            StorageCleanAction(
                id = "clear",
                label = "清空应用缓存",
                summary = "删除 cacheDir 下除 Linux 安装缓存外的内容",
            ),
        )
        "linux_env" -> listOf(
            StorageCleanAction(
                id = "clear_artifacts",
                label = "清理 Linux 安装缓存",
                summary = "删除已下载的 Linux 安装包缓存，不影响已装环境",
            ),
        )
        "magpie" -> listOf(
            StorageCleanAction(
                id = "clear_old",
                label = "清理 Magpie 旧包与下载残件",
                summary = "删除安装包缓存与更新残包 magpie.dl（不动 bin/bun/scripts）",
            ),
        )
        else -> emptyList()
    }

    suspend fun clean(context: Context, categoryId: String, actionId: String): StorageCleanOutcome =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext ?: context
            val outcome = runCatching {
                when (categoryId to actionId) {
                    "generated_images" to "older_30d" -> cleanOldImages(app)
                    "generated_images" to "all" -> cleanAllImages(app)
                    "logs" to "older_7d" -> cleanLogs(app, keepDays = 7, keepTodayOnly = false)
                    "logs" to "clear_all" -> cleanLogs(app, keepDays = 0, keepTodayOnly = true)
                    "app_cache" to "clear" -> cleanAppCache(app)
                    "linux_env" to "clear_artifacts" -> cleanLinuxArtifacts(app)
                    "magpie" to "clear_old" -> cleanMagpieOld(app)
                    else -> StorageCleanOutcome(0L, 0, "该操作暂不可用")
                }
            }.getOrElse { error ->
                StorageCleanOutcome(
                    freedBytes = 0L,
                    removedCount = 0,
                    message = "清理失败：" + (error.message ?: error.javaClass.simpleName),
                )
            }
            if (outcome.freedBytes > 0L || outcome.removedCount > 0) {
                val label = actionsFor(categoryId).firstOrNull { it.id == actionId }?.label ?: actionId
                runCatching { StorageUsageSettings.appendRecord(app, label, outcome.freedBytes) }
            }
            outcome
        }

    private fun cleanOldImages(app: Context): StorageCleanOutcome {
        val cutoff = System.currentTimeMillis() - 30L * DAY_MS
        var freed = 0L
        var removed = 0
        GeneratedImageStore.listRecords(app).forEach { record ->
            if (record.createdAt < cutoff) {
                val file = File(record.filePath)
                val size = if (file.exists()) file.length() else 0L
                val deleted = runCatching {
                    GeneratedImageStore.deleteRecord(app, record.filePath)
                }.getOrDefault(false)
                if (deleted) {
                    freed += size
                    removed++
                }
            }
        }
        return StorageCleanOutcome(
            freedBytes = freed,
            removedCount = removed,
            message = "已清理 $removed 张图片，释放 " + formatBytes(freed),
        )
    }

    private fun cleanAllImages(app: Context): StorageCleanOutcome {
        val before = runCatching { GeneratedImageStore.totalStorageBytes(app) }.getOrDefault(0L)
        val count = runCatching { GeneratedImageStore.clearAll(app) }.getOrDefault(0)
        return StorageCleanOutcome(
            freedBytes = before,
            removedCount = count,
            message = "已清空 $count 张图片，释放 " + formatBytes(before),
        )
    }

    private fun cleanLogs(app: Context, keepDays: Long, keepTodayOnly: Boolean): StorageCleanOutcome {
        val dir = AgentLogFile.directory() ?: File(app.filesDir, "logs")
        if (!dir.isDirectory) {
            return StorageCleanOutcome(0L, 0, "没有日志文件")
        }
        val today = LocalDate.now()
        val formatter = DateTimeFormatter.BASIC_ISO_DATE
        val pattern = Regex("^eta-(\\d{8})(?:\\.\\d+)?\\.log$")
        var freed = 0L
        var removed = 0
        dir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val match = pattern.matchEntire(file.name) ?: return@forEach
            val date = runCatching {
                LocalDate.parse(match.groupValues[1], formatter)
            }.getOrNull() ?: return@forEach
            val shouldDelete = if (keepTodayOnly) {
                date != today
            } else {
                date < today.minusDays(keepDays)
            }
            if (shouldDelete) {
                val size = file.length()
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    freed += size
                    removed++
                }
            }
        }
        return StorageCleanOutcome(
            freedBytes = freed,
            removedCount = removed,
            message = "已清理 $removed 个日志文件，释放 " + formatBytes(freed),
        )
    }

    private fun cleanAppCache(app: Context): StorageCleanOutcome {
        var freed = 0L
        var removed = 0
        app.cacheDir.listFiles()?.forEach { child ->
            if (child.name == "linux-installer") return@forEach
            val size = sizeOf(child)
            if (runCatching { child.deleteRecursively() }.getOrDefault(false)) {
                freed += size
                removed++
            }
        }
        return StorageCleanOutcome(
            freedBytes = freed,
            removedCount = removed,
            message = "已清理 $removed 项缓存，释放 " + formatBytes(freed),
        )
    }

    private fun cleanLinuxArtifacts(app: Context): StorageCleanOutcome {
        val dir = AlpineEnvironmentPaths.artifactDir(app)
        if (!dir.isDirectory) {
            return StorageCleanOutcome(0L, 0, "没有安装包缓存")
        }
        var freed = 0L
        var removed = 0
        dir.listFiles()?.forEach { child ->
            val size = sizeOf(child)
            if (runCatching { child.deleteRecursively() }.getOrDefault(false)) {
                freed += size
                removed++
            }
        }
        if (runCatching { dir.mkdirs() }.isFailure) {
            // 目录重建失败不影响已释放空间的结果
        }
        return StorageCleanOutcome(
            freedBytes = freed,
            removedCount = removed,
            message = "已清理 $removed 项安装缓存，释放 " + formatBytes(freed),
        )
    }

    private suspend fun cleanMagpieOld(app: Context): StorageCleanOutcome {
        var freed = 0L
        var removed = 0

        val installTmp = File(app.cacheDir, "magpie-install")
        if (installTmp.exists()) {
            val size = sizeOf(installTmp)
            if (runCatching { installTmp.deleteRecursively() }.getOrDefault(false)) {
                freed += size
                removed++
            }
        }

        var note = ""
        val root = runCatching {
            MagpiePaths.attach(app)
            MagpiePaths.root()
        }.getOrDefault("")
        if (root.isNotBlank()) {
            val running = runCatching { MagpieUpdater.isUpdateRunning() }.getOrDefault(false)
            if (running) {
                note = "；检测到正在更新，已跳过 magpie.dl"
            } else {
                runCatching {
                    BoundedRootCommandExecutor(AndroidAgentLogger).use { executor ->
                        val stat = executor.execute(
                            command = "stat -c %s \"$root/bin/magpie.dl\" 2>/dev/null || echo 0",
                            timeoutMillis = 10_000L,
                        )
                        val dlSize = stat.stdout.trim().toLongOrNull() ?: 0L
                        val rm = executor.execute(
                            command = "rm -f \"$root/bin/magpie.dl\"",
                            timeoutMillis = 10_000L,
                        )
                        if (rm.ok && dlSize > 0L) {
                            freed += dlSize
                            removed++
                        }
                    }
                }
            }
        } else {
            note = "；未取得 Magpie 安装目录，已跳过 magpie.dl"
        }

        return StorageCleanOutcome(
            freedBytes = freed,
            removedCount = removed,
            message = "已释放 " + formatBytes(freed) + note,
        )
    }

    private fun sizeOf(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        file.walkTopDown().forEach { item ->
            if (item.isFile) total += item.length()
        }
        return total
    }

    private fun formatBytes(bytes: Long): String {
        val value = bytes.coerceAtLeast(0L)
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            value >= gb -> String.format(Locale.US, "%.2f GB", value / gb)
            value >= mb -> String.format(Locale.US, "%.1f MB", value / mb)
            value >= kb -> String.format(Locale.US, "%.1f KB", value / kb)
            else -> "$value B"
        }
    }
}
