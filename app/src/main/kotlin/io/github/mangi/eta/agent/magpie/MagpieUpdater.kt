package io.github.mangi.eta.agent.magpie

import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.core.AndroidAgentLogger
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Magpie 本体（Go 二进制）的更新检查。
 *
 * 上游发行在 `yetone/magpie-releases`，版本号形如 `v0.1.6230`；模块自己的
 * `scripts/magpie-bin-update.sh` 负责真正下载替换（含 ELF/体积/`--version` 校验与回滚）。
 * 这里只做两件事：查远端最新 tag、把更新脚本丢到后台跑。
 */
internal object MagpieUpdater {

    private const val RELEASE_API = "https://api.github.com/repos/yetone/magpie-releases/releases/latest"
    /** 加速通道：与 MagpieInstaller 保持一致，逐个试。 */
    private val MIRRORS = listOf(
        "https://gh-proxy.com/",
        "https://ghfast.top/",
        "https://ghproxy.net/",
    )
    private const val ARM64_ASSET = "magpie-cli-linux-arm64"

    data class Info(
        val local: String = "",
        val remote: String = "",
        val hasUpdate: Boolean = false,
        /** 上游 arm64 资产字节数，用来算下载百分比；取不到就是 0。 */
        val expectedBytes: Long = 0L,
        val error: String? = null,
    )

    data class DownloadProgress(val downloaded: Long, val total: Long, val percent: Int)

    /**
     * 模块包（App 模式整包，约 78 MB）的更新检查。
     *
     * 本体的 `check()` 只比对 `bin/magpie` 的二进制 tag，模块自己的脚本、webroot、
     * 补丁改动都不会体现在里面。这里查的是 [MagpieInstaller] 用的同一份 `update.json`，
     * 本地版本取已装目录 `module.prop` 的 `version=`。
     */
    data class ModuleInfo(
        val local: String = "",
        val remote: String = "",
        val hasUpdate: Boolean = false,
        val error: String? = null,
        /** 本地已装 BUN 版本；空串 = 未装。 */
        val bunLocal: String = "",
        /** 上游 update.json 声明的 BUN 版本；空串 = 上游没写。 */
        val bunRemote: String = "",
        /** 模块包真实字节数；0 = 查不到（界面不显示具体大小）。 */
        val zipBytes: Long = 0L,
    ) {
        /** BUN 只能随模块包更新，所以单独给个标记，界面据此提示。 */
        val bunHasUpdate: Boolean
            get() = bunLocal.isNotBlank() && bunRemote.isNotBlank() && isNewerStatic(bunRemote, bunLocal)
    }

    private fun isNewerStatic(candidate: String, current: String): Boolean {
        val a = candidate.split(".").mapNotNull { it.toIntOrNull() }
        val b = current.split(".").mapNotNull { it.toIntOrNull() }
        if (a.isEmpty() || b.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** 模块包版本比对：本地读 module.prop，远端读 update.json。任一缺失都给出原因而不是「已是最新」。 */
    suspend fun checkModule(): ModuleInfo = withContext(Dispatchers.IO) {
        // 版本号必须取 module.prop 的 version=（2.x），不能用 status.version（0.1.x 是网关二进制），
        // 否则永远显示「本地 0.1.6446 · 上游 2.6.1」并一直报可更新。
        val moduleVersion = MagpieInstaller.installedVersion()
        if (moduleVersion.isBlank()) {
            return@withContext ModuleInfo(error = "读不到已装模块版本（module.prop 缺 version 行）")
        }
        val remote = MagpieInstaller.latestVersion()
            ?: return@withContext ModuleInfo(local = moduleVersion.removePrefix("v"), error = "查不到模块包版本（update.json 直连与镜像都失败）")
        ModuleInfo(
            local = moduleVersion.removePrefix("v"),
            remote = remote.removePrefix("v"),
            hasUpdate = isNewer(remote.removePrefix("v"), moduleVersion.removePrefix("v")),
            bunLocal = MagpieInstaller.installedBunVersion(),
            bunRemote = MagpieInstaller.latestBunVersion().orEmpty().removePrefix("v"),
            zipBytes = MagpieInstaller.latestZipSize(),
        )
    }

    /** localVersion 来自 status.json 的 version；远端直连失败再走镜像。 */
    suspend fun check(localVersion: String): Info = withContext(Dispatchers.IO) {
        // 本地版本读不到时不能当成「已是最新」：isNewer 对空串返回 false，
        // 界面就会显示「已是最新」，把「网关根本没启动过」说成「不用更新」。
        if (localVersion.isBlank()) {
            return@withContext Info(error = "读不到本地版本：先在下面启动一次网关，或确认已安装")
        }
        val release = fetchRelease()
            ?: return@withContext Info(local = localVersion, error = "查不到上游版本（网络或镜像都失败）")
        val remote = release.first
        Info(
            local = localVersion,
            remote = remote,
            hasUpdate = isNewer(remote, localVersion),
            expectedBytes = release.second,
        )
    }

    /**
     * 下载进度：脚本把二进制下到 `<data>/bin/magpie.dl`，用它的体积除以上游资产体积。
     * 只读 stat，不干扰脚本自己的下载流程。
     */
    suspend fun downloadProgress(expectedBytes: Long): DownloadProgress = withContext(Dispatchers.IO) {
        val dataDir = MagpieController.dataDirOrNull() ?: return@withContext DownloadProgress(0L, 0L, 0)
        val result = run("stat -c %s $dataDir/bin/magpie.dl 2>/dev/null || echo 0", 8_000L)
        val downloaded = result.stdout.trim().toLongOrNull() ?: 0L
        val total = if (expectedBytes > 0) expectedBytes else 0L
        val percent = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else 0
        DownloadProgress(downloaded, total, percent)
    }

    /**
     * 是否已有一次本体更新在跑：magpie.dl 存在且日志还没有 EXIT 结束标记。
     *
     * 进页面时用它自动接管进度显示 —— 之前只有点按钮那次会 `updating = true`，
     * 退出再进来就看不到进度了（真机反馈）。
     */
    suspend fun isUpdateRunning(expectedBytes: Long = 0L): Boolean = withContext(Dispatchers.IO) {
        val dataDir = MagpieController.dataDirOrNull() ?: return@withContext false
        val stat = run("stat -c %s $dataDir/bin/magpie.dl 2>/dev/null || echo 0", 8_000L)
        val downloaded = stat.stdout.trim().toLongOrNull() ?: 0L
        if (downloaded <= 0L) return@withContext false
        // 文件在，还要确认日志里没有结束标记（EXIT=0/3/其它都算已结束）
        val tail = run("tail -n 6 $dataDir/run/bin-update.log 2>/dev/null", 8_000L).stdout
        exitCodeOf(tail) == null
    }

    /** 后台执行 bin-update.sh（下载 60+ MB，可能几分钟），日志落 run/bin-update.log。 */
    suspend fun startUpdate(): String = withContext(Dispatchers.IO) {
        val moduleDir = MagpieController.moduleDirOrNull() ?: return@withContext "没有安装 Magpie"
        val dataDir = MagpieController.dataDirOrNull() ?: moduleDir
        val script = "$moduleDir/scripts/magpie-bin-update.sh"
        val bin = "$moduleDir/bin/magpie"
        val log = "$dataDir/run/bin-update.log"
        val cert = "$dataDir/data/certs/ca-bundle.crt"
        // 轮转而不是清空：清空会把上一轮的痕迹一起抹掉，UI 若在清空瞬间读到旧的 EXIT
        // 就会误判「已完成」，表现就是进度条一闪而过。保留一轮 log.1 便于追查。
        // 优先走 magpie 内置 update：支持增量补丁 + SHA 校验（实测比下载 94MB 整包快得多）；
        // 必须注入服务同款 SSL_CERT_FILE，否则 Go 校验 usemagpie.ai / GitHub 证书失败会回退整包脚本。
        val command = "mkdir -p $dataDir/run; [ -f $log ] && mv -f $log $log.1 2>/dev/null; " +
            "setsid sh -c 'cd $dataDir && export HOME=$dataDir/data MAGPIE_HOME=$dataDir/data; " +
            "if [ -f $cert ]; then export SSL_CERT_FILE=$cert NODE_EXTRA_CA_CERTS=$cert NODE_USE_SYSTEM_CA=1; fi; " +
            "$bin update --force >> $log 2>&1 || sh $script --force >> $log 2>&1; echo EXIT=\$? >> $log' " +
            ">/dev/null 2>&1 & echo STARTED"
        val result = run(command, 15_000L)
        if (!result.ok || !result.stdout.contains("STARTED")) {
            "启动失败：${result.errorCode.ifBlank { result.stderr.trim().take(200) }}"
        } else {
            "已在后台检查并更新本体，日志：$log"
        }
    }

    /** 从更新日志尾部解析 `EXIT=n`；还没结束时返回 null。 */
    fun exitCodeOf(tail: String): Int? {
        val match = Regex("EXIT=(-?\\d+)").findAll(tail).lastOrNull() ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    suspend fun updateLogTail(lines: Int = 20): String = withContext(Dispatchers.IO) {
        val dataDir = MagpieController.dataDirOrNull() ?: return@withContext "没有安装 Magpie"
        val count = lines.coerceIn(5, 100)
        val result = run("tail -n $count $dataDir/run/bin-update.log 2>/dev/null", 15_000L)
        when {
            !result.ok -> "读取失败：${result.errorCode.ifBlank { "exit=${result.exitCode}" }}"
            result.stdout.isBlank() -> "（还没有更新记录）"
            else -> result.stdout.trimEnd()
        }
    }

    /** 返回（最新版本号, arm64 资产字节数）。 */
    private fun fetchRelease(): Pair<String, Long>? {
        for (url in MIRRORS.map { it + RELEASE_API } + RELEASE_API) {
            val text = fetchText(url) ?: continue
            val json = runCatching { JSONObject(text) }.getOrNull() ?: continue
            val tag = json.optString("tag_name", "").removePrefix("v").trim()
            if (tag.isBlank()) continue
            var size = 0L
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    if (asset.optString("name") == ARM64_ASSET) {
                        size = asset.optLong("size", 0L)
                        break
                    }
                }
            }
            return tag to size
        }
        return null
    }

    private fun fetchText(url: String): String? {
        for (attempt in 0 until 2) {
            try {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Fta-MagpieUpdater")
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                val code = connection.responseCode
                if (code in 200..299) {
                    val text = connection.inputStream.bufferedReader().use { it.readText() }
                    connection.disconnect()
                    return text
                }
                connection.disconnect()
            } catch (_: Exception) {
                // 换下一个通道
            }
        }
        return null
    }

    private fun isNewer(candidate: String, current: String): Boolean {
        val a = candidate.split(".").mapNotNull { it.toIntOrNull() }
        val b = current.split(".").mapNotNull { it.toIntOrNull() }
        if (a.isEmpty() || b.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private suspend fun run(command: String, timeoutMs: Long) = withContext(Dispatchers.IO) {
        val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
        try {
            executor.execute(command, timeoutMillis = timeoutMs, maxOutputBytes = 8 * 1024)
        } finally {
            executor.close()
        }
    }
}
