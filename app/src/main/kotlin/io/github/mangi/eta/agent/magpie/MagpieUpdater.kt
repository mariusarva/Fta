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

    data class Info(
        val local: String = "",
        val remote: String = "",
        val hasUpdate: Boolean = false,
        val error: String? = null,
    )

    /** localVersion 来自 status.json 的 version；远端直连失败再走镜像。 */
    suspend fun check(localVersion: String): Info = withContext(Dispatchers.IO) {
        val remote = fetchRemoteVersion()
            ?: return@withContext Info(local = localVersion, error = "查不到上游版本（网络或镜像都失败）")
        Info(
            local = localVersion,
            remote = remote,
            hasUpdate = isNewer(remote, localVersion),
        )
    }

    /** 后台执行 bin-update.sh（下载 60+ MB，可能几分钟），日志落 run/bin-update.log。 */
    suspend fun startUpdate(): String = withContext(Dispatchers.IO) {
        val moduleDir = MagpieController.moduleDirOrNull() ?: return@withContext "没有安装 Magpie"
        val dataDir = MagpieController.dataDirOrNull() ?: moduleDir
        val script = "$moduleDir/scripts/magpie-bin-update.sh"
        val log = "$dataDir/run/bin-update.log"
        val command = "mkdir -p $dataDir/run; : > $log; " +
            "setsid sh -c 'cd $dataDir && sh $script >> $log 2>&1; echo EXIT=\$? >> $log' " +
            ">/dev/null 2>&1 & echo STARTED"
        val result = run(command, 15_000L)
        if (!result.ok || !result.stdout.contains("STARTED")) {
            "启动失败：${result.errorCode.ifBlank { result.stderr.trim().take(200) }}"
        } else {
            "已在后台检查并更新本体，日志：$log"
        }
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

    private fun fetchRemoteVersion(): String? {
        for (url in listOf(RELEASE_API, MIRROR_PREFIX + RELEASE_API)) {
            val text = fetchText(url) ?: continue
            val tag = runCatching { JSONObject(text).optString("tag_name", "") }.getOrNull()
                ?.removePrefix("v")?.trim()
            if (!tag.isNullOrBlank()) return tag
        }
        return null
    }

    private fun fetchText(url: String): String? {
        for (attempt in 0 until 2) {
            try {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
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
