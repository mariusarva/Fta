package io.github.mangi.eta.agent.terminal

import android.content.Context
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * 工作目录迁移：把旧目录里的内容复制到新目录，核对后再切配置。
 *
 * 两条通道：
 * - Root 已授权：走 `su` + tar 管道复制。App 进程没有 MANAGE_EXTERNAL_STORAGE 时
 *   直接 Java 写公共存储会 EPERM，Root 通道不受限。
 * - 无 Root：走 Java File 复制（仅目标在 App 可写范围内才可能成功）。
 *
 * 顺序固定：scan（统计文件数/字节数）→ copy（按字节报百分比）→ verify（逐项比对）→ 写配置。
 * 失败回滚本次写入的文件与空目录，旧目录一个字节都不动。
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

    /** 可重建、可跳过的大目录名。 */
    val rebuildableNames: Set<String> = setOf(
        "gradle-home", "android-sdk", ".gradle", "build", ".kotlin",
        "node_modules", ".git", ".cargo", ".rustup", ".npm", "__pycache__",
        ".venv", ".venvpdf", "target", ".idea",
    )

    /** 在 [from] 里找出可跳过的候选目录（相对路径），下探 2 层，只做目录名匹配。 */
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

    suspend fun copyTree(
        from: File,
        to: File,
        skipRelativePaths: Set<String> = emptySet(),
        workDir: File = File(File(System.getProperty("java.io.tmpdir") ?: "."), "eta-migrate-list"),
        onProgress: (Progress) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        if (RootAccess.isGranted) {
            copyViaRoot(from, to, skipRelativePaths, workDir, onProgress)
        } else {
            copyTreeBlocking(from, to, skipRelativePaths, onProgress)
        }
    }

    /** 迁移临时目录：放 App 私有缓存下（root 与 App 双侧可写），不再依赖 /data/local/tmp。 */
    internal fun migrationWorkDir(cacheDir: File): File = File(cacheDir, "eta-migrate-list")

    /** 后台启动迁移脚本：显式 `su -mm -c` 包裹，保证 setsid 脱离后的脚本仍为 root 身份。 */
    internal fun migrationScriptLaunchCommand(scriptPath: String): String {
        val inner = "sh " + shq(scriptPath)
        return "setsid su -mm -c " + shq(inner) + " >/dev/null 2>&1 & echo STARTED"
    }

    private fun cleanupWorkDir(listDir: String) {
        runCatching { runRoot("rm -rf " + shq(listDir), 30_000) }
    }

    // ── Root 通道 ──────────────────────────────────────────────────────────

    private fun shq(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private fun runRoot(command: String, timeoutMs: Long): Pair<Int, String> {
        return runCatching {
            val process = RootAccess.processBuilder(command).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            if (!process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
                return -1 to output
            }
            process.exitValue() to output
        }.getOrElse { -1 to (it.message ?: "") }
    }

    private suspend fun copyViaRoot(
        from: File,
        to: File,
        skipRelativePaths: Set<String>,
        workDir: File,
        onProgress: (Progress) -> Unit,
    ): Result {
        val src = runCatching { from.canonicalPath }.getOrNull() ?: return Result(error = "SOURCE_INVALID")
        val dst = runCatching { to.canonicalPath }.getOrNull() ?: return Result(error = "TARGET_INVALID")
        if (src == dst) return Result(error = "SAME_DIRECTORY")
        if (dst.startsWith("$src/")) return Result(error = "TARGET_INSIDE_SOURCE")
        if (src.startsWith("$dst/")) return Result(error = "SOURCE_INSIDE_TARGET")

        val skip = skipRelativePaths.map { it.trim('/') }.filter { it.isNotEmpty() }.distinct()
        val prune = skip.joinToString(" ") { "-path ${shq("./$it")} -prune -o" }

        val mk = runRoot("mkdir -p ${shq(dst)}", 20_000)
        if (mk.first != 0) return Result(error = "TARGET_UNAVAILABLE:${mk.second.trim().take(120)}")

        // 1) 扫描：列出目录与普通文件（跳过符号链接/硬链接：FUSE 不支持创建它们）
        onProgress(Progress("scan", 0, 0L, 0, 0))
        val listDir = workDir.absolutePath
        val dirsFile = "$listDir/dirs.txt"
        val filesFile = "$listDir/files.txt"
        val (scanCode, scanOut) = runRoot(
            "rm -rf ${shq(listDir)}; mkdir -p ${shq(listDir)}; cd ${shq(src)} && " +
                "find . ${if (prune.isNotEmpty()) "$prune " else ""}-type d -print > ${shq(dirsFile)} && " +
                "find . ${if (prune.isNotEmpty()) "$prune " else ""}-type f -print > ${shq(filesFile)} && " +
                "echo OK",
            120_000,
        )
        if (scanCode != 0 || !scanOut.contains("OK")) {
            cleanupWorkDir(listDir)
            return Result(error = "SCAN_FAILED:${scanOut.trim().take(120)}")
        }
        val (_, countOut) = runRoot("wc -l < ${shq(filesFile)}", 30_000)
        val totalFiles = countOut.trim().toIntOrNull() ?: 0
        onProgress(Progress("copy", 0, 0L, 0, totalFiles))

        // 2) 复制：逐目录 mkdir -p、逐文件 cp（绕开 FUSE 不支持 tar 硬链接/符号链接的问题）
        val marker = "$listDir/marker.txt"
        val failLog = "$listDir/fail.txt"
        val doneLog = "$listDir/done.txt"
        val doneLogQ = shq(doneLog)
        val failLogQ = shq(failLog)
        val markerQ = shq(marker)
        val dirsFileQ = shq(dirsFile)
        val filesFileQ = shq(filesFile)
        val script = """
            set +e
            : > $doneLogQ
            cd ${shq(src)} || exit 1
            while IFS= read -r d; do
              mkdir -p ${shq(dst)}/"${'$'}d" 2>/dev/null
            done < $dirsFileQ
            while IFS= read -r f; do
              if cp "${'$'}f" ${shq(dst)}/"${'$'}f" 2>>$failLogQ; then
                echo x >> $doneLogQ
              else
                echo "${'$'}f" >> $failLogQ
              fi
            done < $filesFileQ
            if [ -s $failLogQ ]; then echo FAIL > $markerQ; else echo OK > $markerQ; fi
        """.trimIndent()
        val scriptPath = "$listDir/run.sh"
        val writeCode = runRoot(
            "cat > ${shq(scriptPath)} <<'ETAMIG'\n$script\nETAMIG\nrm -f $markerQ",
            20_000,
        ).first
        if (writeCode != 0) {
            cleanupWorkDir(listDir)
            return Result(error = "SCRIPT_WRITE_FAILED")
        }
        runRoot(migrationScriptLaunchCommand(scriptPath), 20_000)

        val progressCmd = "wc -l < $doneLogQ 2>/dev/null || echo 0"
        val bytesCmd = "du -sk " + shq(dst) + " 2>/dev/null | awk '{print $1*1024}'"
        var copiedFiles = 0
        var copiedBytes = 0L
        var finished = false
        var failed = false
        var lastCheck = 0L
        while (!finished) {
            currentCoroutineContext().ensureActive()
            delay(500)
            val (_, done) = runRoot("cat ${shq(marker)} 2>/dev/null || true", 10_000)
            if (done.contains("OK")) finished = true
            if (done.contains("FAIL")) { finished = true; failed = true }
            val now = System.currentTimeMillis()
            if (now - lastCheck >= 1000L || finished) {
                lastCheck = now
                val (_, countNow) = runRoot(progressCmd, 30_000)
                val (_, bytesNow) = runRoot(bytesCmd, 30_000)
                copiedFiles = countNow.trim().toIntOrNull() ?: copiedFiles
                copiedBytes = bytesNow.trim().toLongOrNull() ?: copiedBytes
                val percent = if (totalFiles > 0) ((copiedFiles * 100) / totalFiles).toInt().coerceIn(0, 100) else 100
                onProgress(Progress("copy", copiedFiles, copiedBytes, percent, totalFiles))
            }
        }
        runRoot("rm -f ${shq(marker)}", 10_000)
        if (failed) {
            val (_, failOut) = runRoot("head -5 ${shq(failLog)} 2>/dev/null", 10_000)
            // 回滚：删掉已复制过去的文件（清单在 filesFile 里），再清空建出来的目录
            runRoot(
                "while IFS= read -r f; do rm -f ${shq(dst)}/\"\$f\" 2>/dev/null; done < $filesFileQ; " +
                    "find ${shq(dst)} -mindepth 1 -type d -empty -delete 2>/dev/null",
                120_000,
            )
            cleanupWorkDir(listDir)
            return Result(error = "COPY_FAILED:${failOut.trim().take(160)}")
        }

        // 3) 校验：本次成功复制数必须与源清单一致
        onProgress(Progress("verify", copiedFiles, copiedBytes, 100, totalFiles))
        if (copiedFiles != totalFiles) {
            cleanupWorkDir(listDir)
            return Result(error = "COUNT_MISMATCH:$copiedFiles/$totalFiles")
        }
        cleanupWorkDir(listDir)
        AndroidAgentLogger.info("workspace migrated via root: files=$copiedFiles bytes=$copiedBytes")
        return Result(movedFiles = copiedFiles, movedBytes = copiedBytes)
    }

    /**
     * 删除旧目录：Root 已授权时走 `su -c rm -rf`（旧目录是 root 属主，App 删不掉）。
     *
     * 返回三态：
     * - null：目录已完全删除
     * - "EMPTY_REMAINDER:<target>"：内容已清空，仅剩空目录壳（父目录权限限制无法 rmdir），按成功处理
     * - 其他：真失败原因
     */
    suspend fun deleteTree(context: Context, path: String): String? = withContext(Dispatchers.IO) {
        val target = runCatching { File(path).canonicalPath }.getOrNull() ?: return@withContext "INVALID_PATH"
        val current = runCatching { WorkspaceRoot.resolve(context).canonicalPath }.getOrNull()
        if (current != null && target == current) return@withContext "不能删除当前工作目录"
        if (target == "/" || target == "/data" || target == "/data/local" || target == "/data/local/tmp") {
            return@withContext "拒绝删除系统目录"
        }
        if (!RootAccess.isGranted) return@withContext "需要 Root 授权才能删除旧目录"
        val q = shq(target)
        // 无 $() 命令替换：避免 su 环境里的子 shell 阻塞；清空内容与判定分两步走。
        val script = """
            rm -rf $q 2>&1
            if [ -e $q ]; then
              find $q -mindepth 1 -delete 2>&1
              rmdir $q 2>&1
            fi
            if [ ! -e $q ]; then echo @GONE
            elif [ -d $q ]; then
              if find $q -mindepth 1 -print -quit 2>/dev/null | grep -q .; then echo @STILL; else echo @EMPTY; fi
            else echo @STILL; fi
        """.trimIndent()
        val (_, out) = runRoot(script, 120_000)
        classifyDeleteResult(target, out)
    }

    /** 解析删除脚本输出：@GONE → null，@EMPTY → EMPTY_REMAINDER:<target>，其余按失败原因返回。 */
    internal fun classifyDeleteResult(target: String, out: String): String? = when {
        out.contains("@GONE") -> null
        out.contains("@EMPTY") -> "EMPTY_REMAINDER:$target"
        else -> out.trim().take(160).ifBlank { "DELETE_FAILED" }
    }

    // ── 无 Root：Java 通道 ────────────────────────────────────────────────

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
                if (skipped(rel)) { skippedFiles++; continue }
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

        var copied = 0
        var bytes = 0L
        val created = ArrayList<File>()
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
                    dest.outputStream().use { output -> input.copyTo(output) }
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
            onProgress(Progress("verify", copied, bytes, 100, scanned))
            for ((source, rel) in filesToCopy) {
                val dest = File(toCanonical, rel)
                if (!dest.isFile) { rollback(created, toCanonical); return Result(error = "MISSING_FILE:$rel") }
                if (dest.length() != source.length()) { rollback(created, toCanonical); return Result(error = "SIZE_MISMATCH:$rel") }
            }
            Result(movedFiles = copied, movedBytes = bytes, skippedFiles = skippedFiles)
        } catch (t: Throwable) {
            rollback(created, toCanonical)
            val detail = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
            AndroidAgentLogger.warn("workspace migrate failed: $detail")
            Result(error = "COPY_FAILED:$detail")
        }
    }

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

    suspend fun migrateAndApply(
        context: Context,
        to: File,
        skipRelativePaths: Set<String> = emptySet(),
        onProgress: (Progress) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        val current = WorkspaceRoot.resolve(context)
        val result = copyTree(
            current, to, skipRelativePaths,
            migrationWorkDir(context.cacheDir),
            onProgress,
        )
        if (result.ok) WorkspaceRoot.save(context, to.absolutePath)
        result
    }
}
