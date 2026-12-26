package io.github.mangi.eta.agent.storage

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 空间管理 M4：纯文本空间报告生成与导出。 */
internal object StorageUsageReport {

    fun build(
        context: Context,
        snapshot: StorageUsageSnapshot?,
        history: List<StorageUsagePoint>,
    ): String = buildString {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        appendLine("Fta 空间报告")
        appendLine("生成时间: " + now)
        val versionName = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
        appendLine("包版本: " + versionName.ifBlank { "未知" })
        appendLine()
        if (snapshot == null) {
            appendLine("快照: 尚未扫描")
        } else {
            appendLine("Fta 总占用: " + formatBytes(snapshot.totalBytes))
            appendLine("设备可用: " + formatBytes(snapshot.volumeFreeBytes))
            appendLine("设备总容量: " + formatBytes(snapshot.volumeTotalBytes))
            appendLine()
            appendLine("分类占用:")
            snapshot.categories.forEach { category ->
                val detail = if (category.detail.isBlank()) "" else " (" + category.detail + ")"
                appendLine("  " + category.label + ": " + formatBytes(category.bytes) + detail)
            }
        }
        appendLine()
        appendLine("自动清理: " + if (StorageUsageSettings.autoCleanEnabled(context)) "开启" else "关闭")
        appendLine("可用阈值: " + formatBytes(StorageUsageSettings.freeThresholdBytes(context)))
        val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val lastAt = StorageUsageSettings.lastAutoCleanAt(context)
        appendLine("上次自动清理: " + if (lastAt > 0L) timeFormat.format(Date(lastAt)) else "无")
        appendLine()
        appendLine("清理记录:")
        val records = StorageUsageSettings.records(context)
        if (records.isEmpty()) {
            appendLine("  （无）")
        } else {
            records.forEach { record ->
                appendLine(
                    "  " + timeFormat.format(Date(record.atMs)) + " " +
                        record.label + " " + formatBytes(record.freedBytes)
                )
            }
        }
        appendLine()
        appendLine("占用趋势(" + history.size + " 天):")
        if (history.isEmpty()) {
            appendLine("  （无）")
        } else {
            history.forEach { point ->
                appendLine("  " + point.day + " " + point.totalBytes + " " + point.freeBytes)
            }
        }
    }

    fun export(
        context: Context,
        snapshot: StorageUsageSnapshot?,
        history: List<StorageUsagePoint>,
    ): File? = runCatching {
        val dir = File(context.cacheDir, "diagnostics")
        if (!dir.exists()) dir.mkdirs()
        val name = "storage-report-" +
            SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        val file = File(dir, name)
        file.writeText(build(context, snapshot, history), Charsets.UTF_8)
        file
    }.getOrNull()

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
