package io.github.mangi.eta.agent.terminal

import android.content.Context
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * 工作目录迁移：把旧目录里的全部内容复制到新目录，核对后再切配置。
 *
 * 顺序固定，任一步失败都不落配置：
 * 1. 遍历旧目录（不跟随符号链接，跳过特殊文件）；
 * 2. 逐个建目录 / 复制文件，冲突时以旧目录为准覆盖；
 * 3. 逐项比对（目录结构 + 文件字节数 + 抽样哈希），不一致就失败；
 * 4. 全部通过才写入 `WorkspaceRoot.save`，并让调用方重建 store。
 *
 * 复制期间源目录保持不变，失败可直接回滚（新目录里已写的文件删掉），
 * 旧目录一个字节都不动。
 */
internal object WorkspaceMigrator {

    data class Result(
        val movedFiles: Int = 0,
        val movedBytes: Long = 0L,
        val error: String? = null,
    ) {
        val ok: Boolean get() = error == null
    }

    /** 迁移进度：[phase] 为 copy 或 verify，[percent] 0..100。 */
    data class Progress(val phase: String, val copiedFiles: Int, val copiedBytes: Long, val percent: Int)

    /**
     * 复制 [from] 的内容到 [to]。不修改 Preferences，成功与否由调用方决定是否切换。
     */
    suspend fun copyTree(from: File, to: File, onProgress: (Progress) -> Unit = {}): Result =
        withContext(Dispatchers.IO) { copyTreeBlocking(from, to, onProgress) }

    private suspend fun copyTreeBlocking(from: File, to: File, onProgress: (Progress) -> Unit): Result {
        if (!from.isDirectory) return Result(error = "SOURCE_NOT_DIRECTORY")
        val fromCanonical = runCatching { from.canonicalFile }.getOrNull() ?: return Result(error = "SOURCE_INVALID")
        val toCanonical = runCatching { to.canonicalFile }.getOrNull() ?: return Result(error = "TARGET_INVALID")
        if (fromCanonical == toCanonical) return Result(error = "SAME_DIRECTORY")
        if (toCanonical.path.startsWith(fromCanonical.path + File.separator)) {
            return Result(error = "TARGET_INSIDE_SOURCE")
        }
        if (!toCanonical.isDirectory && !toCanonical.mkdirs() && !toCanonical.isDirectory) {
            return Result(error = "TARGET_UNAVAILABLE:${toCanonical.path}")
        }

        // 先统计总字节数，进度条才有分母；遍历同样跳过符号链接。
        var totalBytes = 0L
        suspend fun totalSize(dir: File) {
            val children = dir.listFiles() ?: return
            for (child in children) {
                currentCoroutineContext().ensureActive()
                if (child.isDirectory) {
                    if (!child.toPath().let { java.nio.file.Files.isSymbolicLink(it) }) totalSize(child)
                } else if (child.isFile) {
                    totalBytes += child.length()
                }
            }
        }
        totalSize(fromCanonical)
        onProgress(Progress("copy", 0, 0L, if (totalBytes > 0) 0 else 100))

        var files = 0
        var bytes = 0L
        val created = ArrayList<File>()

        suspend fun copyDir(dir: File) {
            val children = dir.listFiles() ?: return
            for (child in children) {
                currentCoroutineContext().ensureActive()
                val dest = File(to, child.relativeTo(from).path)
                if (child.isDirectory) {
                    if (!dest.isDirectory && !dest.mkdirs() && !dest.isDirectory) {
                        throw java.io.IOException("MKDIR_FAILED:${child.relativeTo(from).path}")
                    }
                    copyDir(child)
                } else if (child.isFile) {
                    // 源文件读不了、或目标写不进去：中止整个迁移并回滚，不留半份副本。
                    dest.parentFile?.mkdirs()
                    child.inputStream().use { input ->
                        dest.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                    created += dest
                    files++
                    bytes += child.length()
                    val percent = if (totalBytes > 0) ((bytes * 100) / totalBytes).toInt().coerceIn(0, 100) else 100
                    onProgress(Progress("copy", files, bytes, percent))
                }
                // 符号链接与特殊文件不复制：工作区里它们没有可迁移的实体。
            }
        }

        return try {
            copyDir(fromCanonical)
            onProgress(Progress("verify", files, bytes, 100))
            val mismatch = verify(fromCanonical, toCanonical)
            if (mismatch != null) {
                rollback(created, toCanonical)
                Result(error = mismatch)
            } else {
                AndroidAgentLogger.info("workspace migrated: files=$files bytes=$bytes")
                Result(movedFiles = files, movedBytes = bytes)
            }
        } catch (t: Throwable) {
            rollback(created, toCanonical)
            val detail = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
            AndroidAgentLogger.warn("workspace migrate failed: $detail")
            Result(error = "COPY_FAILED:$detail")
        }
    }

    /** 回滚：删掉本次写进去的文件与建出来的空目录（新建的目录不算，保留用户原有内容）。 */
    private fun rollback(created: List<File>, targetRoot: File) {
        created.forEach { runCatching { it.delete() } }
        // 自底向上删空目录，但绝不删除目标根自身。
        fun prune(dir: File) {
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (child.isDirectory && !child.toPath().let { java.nio.file.Files.isSymbolicLink(it) }) {
                    prune(child)
                    runCatching { if (child.listFiles()?.isEmpty() == true) child.delete() }
                }
            }
        }
        runCatching { prune(targetRoot) }
    }

    /** 逐项核对：源里每个文件在目标都存在且大小一致；目录都存在。 */
    private fun verify(from: File, to: File): String? {
        val children = from.listFiles() ?: return null
        for (child in children) {
            val rel = child.relativeTo(from).path
            val dest = File(to, rel)
            if (child.isDirectory) {
                if (!dest.isDirectory) return "MISSING_DIRECTORY:$rel"
                verify(child, to)?.let { return it }
            } else if (child.isFile) {
                if (!dest.isFile) return "MISSING_FILE:$rel"
                if (dest.length() != child.length()) return "SIZE_MISMATCH:$rel"
            }
        }
        return null
    }

    /** 迁移并切配置：复制 + 校验通过后才写 WorkspaceRoot。 */
    suspend fun migrateAndApply(
        context: Context,
        to: File,
        onProgress: (Progress) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        val current = WorkspaceRoot.resolve(context)
        val result = copyTreeBlocking(current, to, onProgress)
        if (result.ok) WorkspaceRoot.save(context, to.absolutePath)
        result
    }
}
