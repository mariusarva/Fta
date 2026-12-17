package io.github.mangi.eta.agent.terminal

import android.content.Context
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * 工作目录迁移：把旧目录里的内容复制到新目录，核对后再切配置。
 *
 * 顺序固定，任一步失败都不落配置：
 * 1. 扫描（scan）：遍历旧目录，边扫边报进度，产出待复制清单；跳过 [skipRelativePaths] 下的子树；
 * 2. 复制（copy）：按清单建目录 / 复制文件，按字节数报百分比，冲突以旧目录为准覆盖；
 * 3. 校验（verify）：逐项比对目录结构 + 文件字节数；
 * 4. 全部通过才写入 `WorkspaceRoot.save`，并让调用方重建 store。
 *
 * 复制期间源目录保持不变，失败回滚（删掉本次写入的文件与建出来的空目录），旧目录一个字节都不动。
 */
internal object WorkspaceMigrator {

    data class Result(
        val movedFiles: Int = 0,
        val movedBytes: Long = 0L,
        val skippedFiles: Int = 0,
        val error: String? = null,
    ) {
        val ok: Boolean get() = error == null
    }

    /** 进度：[phase] 为 scan / copy / verify；scan 阶段 percent 恒为 0（总量未知）。 */
    data class Progress(
        val phase: String,
        val copiedFiles: Int,
        val copiedBytes: Long,
        val percent: Int,
        val scannedFiles: Int = 0,
    )

    /**
     * 重建型目录名：这些东西占空间大、可重建，默认建议跳过（不进迁移）。
     * 只是「建议」，调用方把选择结果传进 [skipRelativePaths]。
     */
    val rebuildableNames: Set<String> = setOf(
        "gradle-home", "android-sdk", ".gradle", "build", ".kotlin",
        "node_modules", ".git", ".cargo", ".rustup", ".npm", "__pycache__",
        ".venv", ".venvpdf", "target", ".idea",
    )

    /** 在 [from] 里找出可跳过的候选目录（相对路径），最多下探 2 层，只做目录名匹配，开销很小。 */
    fun suggestSkipPaths(from: File): List<String> {
        val out = ArrayList<String>()
        fun walk(dir: File, depth: Int) {
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (!child.isDirectory) continue
                val rel = child.relativeTo(from).path
                if (child.name in rebuildableNames) {
                    out += rel
                    continue
                }
                if (depth < 2) walk(child, depth + 1)
            }
        }
        runCatching { walk(from, 0) }
        return out.sorted()
    }

    /**
     * 复制 [from] 的内容到 [to]。不修改 Preferences，成功与否由调用方决定是否切换。
     * [skipRelativePaths] 为相对路径集合（如 "gradle-home"、"项目/Eta/源码/src/.gradle"），其整棵子树不复制。
     */
    suspend fun copyTree(
        from: File,
        to: File,
        skipRelativePaths: Set<String> = emptySet(),
        onProgress: (Progress) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        copyTreeBlocking(from, to, skipRelativePaths, onProgress)
    }

    private suspend fun copyTreeBlocking(
        from: File,
        to: File,
        skipRelativePaths: Set<String>,
        onProgress: (Progress) -> Unit,
    ): Result {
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

        val skip = skipRelativePaths.map { it.trim('/') }.filter { it.isNotEmpty() }.toSet()
        fun skipped(rel: String): Boolean = skip.any { rel == it || rel.startsWith("$it" + File.separator) }

        // 1) 扫描：收集待复制文件与目录，边扫边报进度（总量未知前 percent 恒 0）。
        val filesToCopy = ArrayList<Pair<File, String>>()
        val dirsToCreate = ArrayList<String>()
        var totalBytes = 0L
        var scanned = 0
        var skippedFiles = 0
        var lastReportAt = 0L

        suspend fun scan(dir: File) {
            val children = dir.listFiles() ?: return
            for (child in children) {
                currentCoroutineContext().ensureActive()
                val rel = child.relativeTo(fromCanonical).path
                if (skipped(rel)) {
                    skippedFiles++
                    continue
                }
                if (child.isDirectory) {
                    dirsToCreate += rel
                    scan(child)
                } else if (child.isFile) {
                    filesToCopy += child to rel
                    totalBytes += child.length()
                    scanned++
                    val now = System.currentTimeMillis()
                    if (now - lastReportAt >= 200L) {
                        lastReportAt = now
                        onProgress(Progress("scan", 0, 0L, 0, scanned))
                    }
                }
            }
        }
        onProgress(Progress("scan", 0, 0L, 0, 0))
        scan(fromCanonical)

        // 2) 复制
        var copied = 0
        var bytes = 0L
        val created = ArrayList<File>()
        lastReportAt = 0L
        onProgress(Progress("copy", 0, 0L, if (totalBytes > 0) 0 else 100, scanned))

        return try {
            for (rel in dirsToCreate) {
                currentCoroutineContext().ensureActive()
                val dest = File(toCanonical, rel)
                if (!dest.isDirectory && !dest.mkdirs() && !dest.isDirectory) {
                    throw java.io.IOException("MKDIR_FAILED:$rel")
                }
            }
            for ((source, rel) in filesToCopy) {
                currentCoroutineContext().ensureActive()
                val dest = File(toCanonical, rel)
                dest.parentFile?.mkdirs()
                source.inputStream().use { input ->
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
                copied++
                bytes += source.length()
                val now = System.currentTimeMillis()
                if (now - lastReportAt >= 200L || copied == filesToCopy.size) {
                    lastReportAt = now
                    val percent = if (totalBytes > 0) ((bytes * 100) / totalBytes).toInt().coerceIn(0, 100) else 100
                    onProgress(Progress("copy", copied, bytes, percent, scanned))
                }
            }

            // 3) 校验（只比对清单里的项，跳过项不参与）
            onProgress(Progress("verify", copied, bytes, 100, scanned))
            val mismatch = verify(filesToCopy, dirsToCreate, toCanonical)
            if (mismatch != null) {
                rollback(created, toCanonical)
                Result(error = mismatch)
            } else {
                AndroidAgentLogger.info("workspace migrated: files=$copied bytes=$bytes skipped=$skippedFiles")
                Result(movedFiles = copied, movedBytes = bytes, skippedFiles = skippedFiles)
            }
        } catch (t: Throwable) {
            rollback(created, toCanonical)
            val detail = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
            AndroidAgentLogger.warn("workspace migrate failed: $detail")
            Result(error = "COPY_FAILED:$detail")
        }
    }

    /** 回滚：删掉本次写进去的文件与建出来的空目录（用户原有内容保留）。 */
    private fun rollback(created: List<File>, targetRoot: File) {
        created.forEach { runCatching { it.delete() } }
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

    /** 逐项核对：清单里每个文件在目标存在且字节数一致；每个目录存在。 */
    private fun verify(
        files: List<Pair<File, String>>,
        dirs: List<String>,
        to: File,
    ): String? {
        for (rel in dirs) {
            if (!File(to, rel).isDirectory) return "MISSING_DIRECTORY:$rel"
        }
        for ((source, rel) in files) {
            val dest = File(to, rel)
            if (!dest.isFile) return "MISSING_FILE:$rel"
            if (dest.length() != source.length()) return "SIZE_MISMATCH:$rel"
        }
        return null
    }

    /** 迁移并切配置：复制 + 校验通过后才写 WorkspaceRoot。 */
    suspend fun migrateAndApply(
        context: Context,
        to: File,
        skipRelativePaths: Set<String> = emptySet(),
        onProgress: (Progress) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        val current = WorkspaceRoot.resolve(context)
        val result = copyTreeBlocking(current, to, skipRelativePaths, onProgress)
        if (result.ok) WorkspaceRoot.save(context, to.absolutePath)
        result
    }
}
