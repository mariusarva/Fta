package io.github.mangi.eta.agent.magpie

import android.content.Context
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Magpie 网关数据接进 Fta 的全量备份。
 *
 * 只收「配置 / 插件 / 登录态 / 凭据」，不收二进制和缓存：
 * - 排除 `data/.config/magpie/runtimes`（86 MB 的 Bun 运行时，安装包里有）
 * - 排除 `data/.config/magpie/icons`（16 MB 图标缓存，可重下）
 * - 排除 `data/.config/magpie/usage.jsonl`（统计日志）
 * 实测打包后约 3.5 MB；恢复后 provider 不用重新登录。
 *
 * 归档结构：全量包里放 `magpie/appmode.tgz` 与 `magpie/module.tgz`，
 * 各自是「相对网关根目录」的 tar.gz；恢复时用 su 解回原位并重启服务。
 */
internal object MagpieBackup {

    const val PREFIX = "magpie/"
    const val ENTRY_APPMODE = PREFIX + "appmode.tgz"
    const val ENTRY_MODULE = PREFIX + "module.tgz"
    /** 记录导出时的安装目录：恢复端 prefs 可能已被清空，靠它把数据解回原位。 */
    const val ENTRY_ROOT = PREFIX + "root.txt"

    /** 换目录后旧目录可能还留着数据：一并打包，恢复端不自动解（避免覆盖当前实例）。 */
    const val ENTRY_LEGACY_APPMODE = PREFIX + "legacy-appmode.tgz"

    private fun appRoot() = MagpiePaths.root()
    private const val MODULE_ROOT = "/data/adb/magpie"

    private const val EXCLUDES =
        "--exclude=data/.config/magpie/runtimes " +
            "--exclude=data/.config/magpie/icons " +
            "--exclude=data/.config/magpie/usage.jsonl"

    private val APP_INCLUDES = listOf("data/.config", "data/certs", "data/web.key", "scripts/magpie.config")
    private val MODULE_INCLUDES = listOf("data/.config")

    /** 把两种形态里实际存在的配置打成一个 tar 条目追加到全量 zip。返回写入条目数。 */
    suspend fun exportInto(context: Context, zip: ZipOutputStream): Int = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "magpie-backup").apply { mkdirs() }
        var written = 0
        try {
            written += exportFlavor(zip, tempDir, appRoot(), ENTRY_APPMODE, APP_INCLUDES)
            written += exportFlavor(zip, tempDir, MODULE_ROOT, ENTRY_MODULE, MODULE_INCLUDES)
            val legacy = MagpiePaths.CLASSIC_LEGACY_ROOT
            if (legacy != appRoot()) {
                written += exportFlavor(zip, tempDir, legacy, ENTRY_LEGACY_APPMODE, APP_INCLUDES)
            }
            if (written > 0) {
                zip.putNextEntry(ZipEntry(ENTRY_ROOT).apply { time = System.currentTimeMillis() })
                zip.write((appRoot() + "\n").toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
        AndroidAgentLogger.info("Magpie backup entries=$written")
        written
    }

    private suspend fun exportFlavor(
        zip: ZipOutputStream,
        tempDir: File,
        root: String,
        entryName: String,
        includes: List<String>,
    ): Int {
        if (!dirExists(root)) return 0
        // tar 遇到不存在的路径会整体失败：先过滤掉还没生成的文件（web.key、certs 可能首启后才有）
        val present = includes.filter { pathExists("$root/$it") }
        if (present.isEmpty()) {
            AndroidAgentLogger.info("Magpie backup skip $root: 没有可打包内容")
            return 0
        }
        val tgz = File(tempDir, entryName.substringAfterLast('/'))
        tgz.delete()
        val command = "tar -czf ${tgz.absolutePath} -C $root $EXCLUDES ${present.joinToString(" ")} " +
            "2>/dev/null && echo TAROK"
        val result = run(command, 120_000L)
        if (!result.stdout.contains("TAROK") || !tgz.isFile || tgz.length() <= 0L) {
            AndroidAgentLogger.warn("Magpie backup skip $root: rc=${result.stdout.trim().take(60)}")
            tgz.delete()
            return 0
        }
        zip.putNextEntry(ZipEntry(entryName).apply { time = System.currentTimeMillis() })
        tgz.inputStream().use { input -> input.copyTo(zip) }
        zip.closeEntry()
        tgz.delete()
        return 1
    }

    /** 恢复：把 `magpie/` 下的 tar 解回原位，成功后重启一次服务让配置生效。 */
    suspend fun applyRestore(context: Context, dir: File): Boolean = withContext(Dispatchers.IO) {
        var applied = false
        // 备份里带着原安装目录：当前目录还没装东西、而备份记录的那个目录有安装，
        // 就把目录设置改回去——否则数据会解到默认位置，用户以为"恢复没用"。
        val recorded = File(dir, ENTRY_ROOT.substringAfterLast('/'))
            .takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.startsWith("/") }
        // 只有「当前位置没有现成安装」时才采用备份记录的路径：
        // 用户在别处已经装好并用着，就不该被一份旧备份改回去。
        if (recorded != null && recorded != MagpiePaths.root() && !installedAt(MagpiePaths.root())) {
            MagpiePaths.setRoot(context, recorded)
        }
        val appTgz = File(dir, ENTRY_APPMODE.substringAfterLast('/'))
        if (appTgz.isFile) {
            MagpiePaths.attach(context)
            val rootPath = appRoot()
            val command = "mkdir -p $rootPath; tar -xzf ${appTgz.absolutePath} -C $rootPath " +
                "&& chown -R 0:0 $rootPath 2>/dev/null && echo TAROK"
            val result = run(command, 120_000L)
            if (result.stdout.contains("TAROK")) applied = true
        }
        val moduleTgz = File(dir, ENTRY_MODULE.substringAfterLast('/'))
        if (moduleTgz.isFile) {
            val command = "mkdir -p $MODULE_ROOT; tar -xzf ${moduleTgz.absolutePath} -C $MODULE_ROOT " +
                "&& chown -R 0:0 $MODULE_ROOT 2>/dev/null && echo TAROK"
            val result = run(command, 120_000L)
            if (result.stdout.contains("TAROK")) applied = true
        }
        if (applied) {
            runCatching { MagpieController.control(MagpieController.Action.Restart) }
        }
        AndroidAgentLogger.info("Magpie restore applied=$applied")
        applied
    }

    private suspend fun pathExists(path: String): Boolean {
        val result = run("test -e $path && echo 1 || echo 0", 8_000L)
        return result.stdout.trim() == "1"
    }

    private suspend fun dirExists(path: String): Boolean {
        val result = run("test -d $path && echo 1 || echo 0", 8_000L)
        return result.stdout.trim() == "1"
    }

    private suspend fun installedAt(path: String): Boolean =
        run("test -f $path/module.prop && echo 1 || echo 0", 8_000L).stdout.trim() == "1"

    private suspend fun run(command: String, timeoutMs: Long) = withContext(Dispatchers.IO) {
        val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
        try {
            executor.execute(command, timeoutMillis = timeoutMs, maxOutputBytes = 8 * 1024)
        } finally {
            executor.close()
        }
    }
}
