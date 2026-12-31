package io.github.mangi.eta.agent.terminal.linux

/** 安装命令输出尾部截断，供日志定位真实失败原因。 */
internal fun String.etaOutputTail(limit: Int = 1200): String = trimEnd().takeLast(limit)

/** 单行日志版本：换行转义，保留尾部。 */
internal fun String.etaLogTail(limit: Int = 1200): String =
    etaOutputTail(limit).replace("\r\n", "\n").replace("\n", "\\n")

private val APT_LOCK_PID = Regex("held by process (\\d+)")

/** 从 apt/dpkg 输出提取锁占用原文与持锁 PID；未命中返回 null。 */
internal fun etaAptLockSummary(output: String): String? {
    val lines = output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val lockLine = lines.firstOrNull {
        it.contains("Could not get lock") || it.contains("Unable to acquire the dpkg frontend lock")
    }
    val pidLine = lines.firstOrNull { APT_LOCK_PID.containsMatchIn(it) }
    if (lockLine == null && pidLine == null) return null
    val pid = pidLine?.let { APT_LOCK_PID.find(it)?.groupValues?.getOrNull(1) }
    return buildList {
        if (lockLine != null) add(lockLine)
        if (pidLine != null && pidLine != lockLine) add(pidLine)
        if (pid != null && none { it.contains("held by process") }) add("held by process $pid")
    }.joinToString("\n")
}

/** UI 透出：锁占用显示原文行+PID，否则显示输出尾部约 limit 字符。 */
internal fun etaAptUiDetail(output: String, limit: Int = 400): String? =
    etaAptLockSummary(output) ?: output.trimEnd().takeLast(limit).trim().ifEmpty { null }

internal fun etaFailureMessage(base: String?, output: String): String? =
    listOfNotNull(base, etaAptUiDetail(output)).joinToString("\n").ifEmpty { null }
