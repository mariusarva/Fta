package io.github.mangi.eta.ui.components

import android.content.Context
import io.github.mangi.eta.agent.device.RootAccess
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 内存清理结果。
 *
 * - [systemFreedBytes]：Root 通道真正回收的系统可用内存（`MemAvailable` 的前后差值）
 * - [cacheFreedBytes]：删掉的缓存文件体积
 * - [javaHeapFreedBytes]：本进程一次 GC 后堆占用下降量
 */
internal data class MemoryCleanResult(
    val cacheFreedBytes: Long,
    val javaHeapFreedBytes: Long,
    val systemFreedBytes: Long = 0L,
    val usedRoot: Boolean = false,
) {
    val totalFreedBytes: Long get() = cacheFreedBytes + javaHeapFreedBytes + systemFreedBytes
}

/**
 * 清理内存。
 *
 * **有 Root（Fta 的常态）**：走系统级回收，这是真正意义上的「清理内存」——
 * 1. `am kill-all`：结束所有后台进程（属于 Android 官方命令，等价于系统设置里的「清理后台」）；
 * 2. `sync` + `echo 3 > /proc/sys/vm/drop_caches`：丢弃 page cache / dentries / inodes。
 *
 * **无 Root**：只能清本应用缓存目录 + 请求 GC，进程与页缓存都碰不到。
 *
 * 注意：`am kill-all` 会把其它 App 的后台进程一并结束，它们的后台任务（下载、推送保活）会中断。
 * 这是「清理内存」的固有代价，按钮文案已写明范围。
 */
internal suspend fun cleanAppMemory(
    context: Context,
    /** false = 轻度（只清本应用缓存 + GC）；true = 彻底（加 Root 系统级回收，会结束其它应用后台进程）。 */
    aggressive: Boolean = true,
): MemoryCleanResult = withContext(Dispatchers.IO) {
    val runtime = Runtime.getRuntime()
    runtime.gc()
    Thread.sleep(60)
    val heapBefore = runtime.totalMemory() - runtime.freeMemory()
    val cacheFreed = runCatching { deleteChildren(context.cacheDir) }.getOrDefault(0L)
    runtime.gc()
    Thread.sleep(140)
    val heapAfter = runtime.totalMemory() - runtime.freeMemory()

    var systemFreed = 0L
    var usedRoot = false
    val memBefore = if (aggressive) readMemAvailable() else null
    if (aggressive && memBefore != null && cleanSystemMemoryAsRoot()) {
        usedRoot = true
        // drop_caches 之后内核回收是异步的，留一点时间再读，否则差值经常是 0。
        Thread.sleep(450)
        val memAfter = readMemAvailable()
        if (memAfter != null) systemFreed = (memAfter - memBefore).coerceAtLeast(0L)
    }

    MemoryCleanResult(
        cacheFreedBytes = cacheFreed,
        javaHeapFreedBytes = (heapBefore - heapAfter).coerceAtLeast(0L),
        systemFreedBytes = systemFreed,
        usedRoot = usedRoot,
    )
}

/** 读 /proc/meminfo 的 MemAvailable（字节）；读不到返回 null。 */
private fun readMemAvailable(): Long? = runCatching {
    File("/proc/meminfo").useLines { lines ->
        lines.firstOrNull { it.startsWith("MemAvailable:") }
            ?.trim()
            ?.split(Regex("\\s+"))
            ?.getOrNull(1)
            ?.toLongOrNull()
            ?.times(1024L)
    }
}.getOrNull()

/** 以 Root 身份做系统级回收；su 不可用、被拒或超时都返回 false，由调用方回退到应用级清理。 */
private fun cleanSystemMemoryAsRoot(): Boolean = runCatching {
    val process = RootAccess.processBuilder(
        "am kill-all; sync; echo 3 > /proc/sys/vm/drop_caches",
    ).redirectErrorStream(true).start()
    val finished = process.waitFor(8, TimeUnit.SECONDS)
    if (!finished) {
        process.destroyForcibly()
        return@runCatching false
    }
    process.exitValue() == 0
}.getOrDefault(false)

/** 递归删除目录内容但保留目录本身；删不掉的项（被占用）跳过，返回实际删除的字节数。 */
private fun deleteChildren(dir: File): Long {
    val children = dir.listFiles() ?: return 0L
    var freed = 0L
    for (child in children) {
        freed += if (child.isDirectory) {
            val inner = deleteChildren(child)
            if (child.list()?.isEmpty() == true) child.delete()
            inner
        } else {
            val size = child.length()
            if (child.delete()) size else 0L
        }
    }
    return freed
}
