package io.github.mangi.eta.core

import android.content.Context
import java.io.File
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.text.SimpleDateFormat

/**
 * Fta 的落盘运行日志。
 *
 * 为什么需要：`AndroidAgentLogger` 原来只写 logcat，而 main 缓冲只有 2 MiB，
 * 实测一轮长会话（尤其带工具调用与模型流式输出）就能把 `Fta` 这个 tag 整个冲掉，
 * 出问题再翻已经没有现场；crash_reports 只在崩溃时留快照，覆盖不到「请求为什么
 * 被取消」「网关为什么重启」这类过程问题。
 *
 * 落点与上限（单手机本地文件，不联网）：
 * - `files/logs/eta-yyyyMMdd.log`，按天分文件
 * - 单文件超过 [MAX_BYTES] 时把当天文件改名 `eta-yyyyMMdd.1.log`（只留一份轮转）
 * - 只保留最近 [RETAIN_DAYS] 天，初始化与跨天时各清理一次
 *
 * 写入走单线程后台队列，失败静默 —— 日志系统不能影响主流程。
 */
internal object AgentLogFile {
    private const val RETAIN_DAYS = 7
    private const val MAX_BYTES = 4L * 1024 * 1024

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "eta-logfile").apply { isDaemon = true }
    }
    private val dayFormat = SimpleDateFormat("yyyyMMdd", Locale.US)
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile private var root: File? = null
    @Volatile private var lastPruneDay: String = ""

    fun init(context: Context) {
        if (root != null) return
        val dir = File(context.filesDir, "logs")
        runCatching { dir.mkdirs() }
        root = dir
        executor.execute { runCatching { prune(dir) } }
    }

    /** 供设置页/导出使用；未初始化时为 null。 */
    fun directory(): File? = root

    fun append(level: Char, message: String) {
        val dir = root ?: return
        val line = "${timeFormat.format(Date())} $level $message"
        executor.execute {
            runCatching {
                val day = dayFormat.format(Date())
                val file = File(dir, "eta-$day.log")
                if (file.length() > MAX_BYTES) {
                    val rolled = File(dir, "eta-$day.1.log")
                    rolled.delete()
                    file.renameTo(rolled)
                }
                file.appendText(line + "\n")
                if (day != lastPruneDay) {
                    lastPruneDay = day
                    prune(dir)
                }
            }
        }
    }

    private fun prune(dir: File) {
        val cutoff = System.currentTimeMillis() - RETAIN_DAYS * 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith("eta-") && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }
}
