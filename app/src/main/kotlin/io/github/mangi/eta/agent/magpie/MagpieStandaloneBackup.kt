package io.github.mangi.eta.agent.magpie

import android.content.Context
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Magpie 数据单独备份 / 恢复。
 *
 * 和 Fta 全量备份里的 magpie 条目同口径（配置、插件、登录态、凭据），
 * 但走公开目录，方便只备份网关、或把备份拷到别的机器：
 * `/storage/emulated/0/Download/FtaMagpie备份/magpie-<时间>.tgz`
 *
 * 不含二进制（bin/bun 重装即有）、不含 runtimes（86 MB 的 Bun）、icons、usage.jsonl。
 * 目标目录用 [MagpiePaths.root]，换目录后各自独立。
 */
internal object MagpieStandaloneBackup {

    const val DIR = "/storage/emulated/0/Download/FtaMagpie备份"

    private const val EXCLUDES =
        "--exclude=data/.config/magpie/runtimes " +
            "--exclude=data/.config/magpie/icons " +
            "--exclude=data/.config/magpie/usage.jsonl"

    private val INCLUDES = listOf("data/.config", "data/certs", "data/web.key", "scripts/magpie.config")

    data class Entry(val path: String, val name: String, val size: Long, val modified: Long)

    /** 列出已有备份，按时间从新到旧。 */
    suspend fun list(): List<Entry> = withContext(Dispatchers.IO) {
        // 不能解析 `ls -ln`：toybox 把日期打成 "2026-12-12 19:15"（8 列），
        // busybox 打成 "Dec 12 19:15"（9 列）。按列数过滤必然把其中一种整个丢掉
        // —— 实测 App 里（toybox）列表恒为空。改为自己拼「名字|字节」。
        val script = "cd \"$DIR\" 2>/dev/null || exit 0; " +
            "for f in *.tgz; do [ -f \"\$f\" ] || continue; " +
            "printf '%s|%s\\n' \"\$f\" \"\$(stat -c %s \"\$f\" 2>/dev/null)\"; done"
        val result = run(script)
        result.stdout.lineSequence()
            .mapNotNull { line ->
                val index = line.lastIndexOf('|')
                if (index <= 0) return@mapNotNull null
                val name = line.substring(0, index).trim()
                if (!name.endsWith(".tgz")) return@mapNotNull null
                val size = line.substring(index + 1).trim().toLongOrNull() ?: 0L
                Entry(path = "$DIR/$name", name = name, size = size, modified = 0L)
            }
            .sortedByDescending { it.name }
            .toList()
    }

    /** 立即打包一份；返回给用户看的一句话。 */
    suspend fun create(): String = withContext(Dispatchers.IO) {
        val root = MagpiePaths.root()
        if (!exists("$root/module.prop")) return@withContext "没有安装 Magpie（$root）"
        val present = INCLUDES.filter { exists("$root/$it") }
        if (present.isEmpty()) return@withContext "没有可备份的内容（$root）"
        val stamp = run("date +%Y%m%d-%H%M").stdout.trim().ifBlank { "manual" }
        val target = "$DIR/magpie-$stamp.tgz"
        val command = "mkdir -p $DIR; tar -czf $target -C $root $EXCLUDES ${present.joinToString(" ")} " +
            "2>/dev/null && echo OK && stat -c %s $target"
        val result = run(command, 180_000L)
        // all(Char::isDigit) 对空串恒为 true：stat 输出末尾的换行会产出一个空行，
        // 之前就这样把 size 取成 ""，随后 toLong() 抛 NumberFormatException 把 App 带走。
        val size = result.stdout.lineSequence()
            .map { it.trim() }
            .lastOrNull { it.isNotEmpty() && it.all(Char::isDigit) }
        when {
            !result.stdout.contains("OK") ->
                "备份失败：${result.errorCode.ifBlank { result.stderr.trim().take(160) }}"
            size == null -> "已备份到 $target"
            else -> "已备份到 $target（${size.toLong() / 1024} KB）"
        }
    }

    /** 从指定 .tgz 恢复：先停服务，解回当前目录，再拉起。 */
    suspend fun restore(context: Context, path: String): String = withContext(Dispatchers.IO) {
        val safe = path.trim()
        if (!safe.startsWith("$DIR/") || !safe.endsWith(".tgz")) return@withContext "路径不在备份目录内"
        if (!exists(safe)) return@withContext "备份文件不存在：$safe"
        val root = MagpiePaths.root()
        if (!exists("$root/module.prop")) return@withContext "没有安装 Magpie（$root）"
        val command = "sh $root/scripts/magpie.service stop >/dev/null 2>&1; " +
            "tar -xzf $safe -C $root && chown -R 0:0 $root/data 2>/dev/null; " +
            "rm -f $root/run/.user_stopped; sh $root/scripts/magpie.service start >/dev/null 2>&1; echo DONE"
        val result = run(command, 180_000L)
        if (result.stdout.contains("DONE")) "已恢复并重启：$safe" else
            "恢复失败：${result.errorCode.ifBlank { result.stderr.trim().take(160) }}"
    }

    private suspend fun exists(path: String): Boolean =
        run("test -e $path && echo 1 || echo 0", 8_000L).stdout.trim() == "1"

    private suspend fun run(command: String, timeoutMs: Long = 20_000L) = withContext(Dispatchers.IO) {
        val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
        try {
            executor.execute(command, timeoutMillis = timeoutMs, maxOutputBytes = 32 * 1024)
        } finally {
            executor.close()
        }
    }
}