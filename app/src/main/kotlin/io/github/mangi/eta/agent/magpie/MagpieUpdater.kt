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
    private const val MIRROR_PREFIX = "https://gh-proxy.com/"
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

    /** 后台执行 bin-update.sh（下载 60+ MB，可能几分钟），日志落 run/bin-update.log。 */
    suspend fun startUpdate(): String = withContext(Dispatchers.IO) {
        val moduleDir = MagpieController.moduleDirOrNull() ?: return@withContext "没有安装 Magpie"
        val dataDir = MagpieController.dataDirOrNull() ?: moduleDir
        val script = "$moduleDir/scripts/magpie-bin-update.sh"
        val log = "$dataDir/run/bin-update.log"
        // 轮转而不是清空：清空会把上一轮的痕迹一起抹掉，UI 若在清空瞬间读到旧的 EXIT
        // 就会误判「已完成」，表现就是进度条一闪而过。保留一轮 log.1 便于追查。
        val command = "mkdir -p $dataDir/run; [ -f $log ] && mv -f $log $log.1 2>/dev/null; " +
            "setsid sh -c 'cd $dataDir && sh $script --force >> $log 2>&1; echo EXIT=\$? >> $log' " +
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
        for (url in listOf(RELEASE_API, MIRROR_PREFIX + RELEASE_API)) {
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
