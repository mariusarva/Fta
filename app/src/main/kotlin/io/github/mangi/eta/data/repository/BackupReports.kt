package io.github.mangi.eta.data.repository

import android.content.Context
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 备份 / 恢复报告落盘。
 *
 * 为什么需要：logcat 是环形缓冲，进程一重启就没了；备份或恢复出问题时用户只看到
 * 一句 Toast，事后完全无法回看究竟跳过了什么、卡在哪一步、包是不是不完整。
 * 这里把每次备份与恢复的结果写进 `files/backup-reports/`，保留最近 20 份。
 *
 * 只记结构化摘要与警告，不写会话正文、不写 apiKey。
 */
internal object BackupReports {
    private const val DIRECTORY = "backup-reports"
    private const val KEEP = 20
    private val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)

    fun directory(context: Context): File = File(context.filesDir, DIRECTORY)

    /** 最近一份报告；备份页「最近一次报告」入口用。 */
    fun latest(context: Context): File? = directory(context).listFiles()
        ?.filter { it.isFile }
        ?.maxByOrNull { it.lastModified() }

    /** 最近一份报告的文本，超过 200 KB 视为异常不返回，避免把界面撑爆。 */
    fun latestText(context: Context): String? = runCatching {
        latest(context)?.takeIf { it.length() in 1..200_000 }?.readText(Charsets.UTF_8)
    }.getOrNull()

    /** 成功路径：备份导出或恢复导入完成后调用。 */
    fun record(context: Context, kind: String, summary: EtaBackupSummary, extra: Map<String, String> = emptyMap()) {
        val lines = buildList {
            add("kind=$kind")
            add("time=${stamp.format(Date())}")
            add("conversations=${summary.conversationCount}")
            add("messages=${summary.messageCount}")
            add("providers=${summary.providerCount}")
            add("models=${summary.modelCount}")
            add("characters=${summary.characterCount}")
            add("memoryBytes=${summary.memoryBytes}")
            add("pendingRestart=${summary.pendingRestart}")
            add("skippedText=${summary.skippedTextCount}")
            add("strippedImages=${summary.strippedImageCount}")
            if (summary.droppedFields.isNotEmpty()) add("droppedFields=${summary.droppedFields.joinToString(",")}")
            extra.forEach { (k, v) -> add("$k=$v") }
            if (summary.warnings.isEmpty()) {
                add("warnings=none")
            } else {
                add("warnings=${summary.warnings.size}")
                summary.warnings.forEach { add("  - $it") }
            }
        }
        write(context, kind, lines)
    }

    /** 失败路径：带上 phase，能定位卡在哪一步。 */
    fun failure(context: Context, kind: String, phase: String, failure: Throwable) {
        val lines = listOf(
            "kind=$kind",
            "time=${stamp.format(Date())}",
            "result=FAILED",
            "phase=$phase",
            "exception=${failure::class.java.name}",
            "message=${failure.message ?: ""}",
            "type=${failure.safeLogType()}",
        )
        write(context, "$kind-failed", lines)
    }

    /** 自由文本事件，例如全量包解包发现条目数少于 manifest 声明。 */
    fun note(context: Context, kind: String, message: String) {
        write(context, kind, listOf("kind=$kind", "time=${stamp.format(Date())}", "note=$message"))
    }

    private fun write(context: Context, kind: String, lines: List<String>) {
        runCatching {
            val dir = directory(context)
            if (!dir.isDirectory && !dir.mkdirs()) return
            val file = File(dir, "${kind}-${stamp.format(Date())}.txt")
            file.writeText(lines.joinToString("\n") + "\n", Charsets.UTF_8)
            prune(dir)
        }.onFailure {
            // 报告写不进去绝不能影响备份主流程。
            AndroidAgentLogger.warn("Backup report write failed: type=${it.safeLogType()}")
        }
    }

    private fun prune(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: return
        files.drop(KEEP).forEach { runCatching { it.delete() } }
    }
}
