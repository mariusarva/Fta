package io.github.mangi.eta.agent.magpie

import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.core.AndroidAgentLogger
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Magpie 插件管理与更新检查。
 *
 * 数据来源（都在 root 下的数据目录）：
 * - `<data>/.config/magpie/plugins/package.json`：已装插件与版本（`dependencies`）
 * - `<data>/.config/magpie/plugin-updates.json`：服务自己记录的最近检查时间与更新历史
 * - `<data>/scripts/magpie.config`：`MAGPIE_PLUGIN_UPDATE_EVERY` 自动更新间隔
 *
 * 「检查更新」用 npm registry 对比（实测 npmmirror 1.0 s、npmjs 28 s，所以优先镜像）。
 * 「更新」走 `scripts/magpie-cli.sh plugin update`，可能几分钟，所以丢到后台跑，日志落
 * `<data>/run/plugin-update.log`，界面轮询尾部。
 */
internal object MagpiePlugins {

    private const val MIRROR_REGISTRY = "https://registry.npmmirror.com"
    private const val NPM_REGISTRY = "https://registry.npmjs.org"

    data class Item(
        val name: String,
        val installed: String,
        val latest: String? = null,
        val hasUpdate: Boolean = false,
        val checkFailed: Boolean = false,
    )

    data class Snapshot(
        val items: List<Item> = emptyList(),
        val checkedAt: String = "",
        val autoUpdateSeconds: Int = 0,
        val updatable: Int = 0,
        val error: String? = null,
    )

    /** 读本地清单；checkRemote=true 时顺带查 npm 最新版本。 */
    suspend fun snapshot(checkRemote: Boolean = true): Snapshot = withContext(Dispatchers.IO) {
        val moduleDir = MagpieController.moduleDirOrNull()
            ?: return@withContext Snapshot(error = "没有安装 Magpie（App 模式或模块模式）")
        val dataDir = MagpieController.dataDirOrNull() ?: moduleDir

        val configPath = "$dataDir/scripts/magpie.config"
        val updatesPath = "$dataDir/.config/magpie/plugin-updates.json"
        val packagePath = "$dataDir/.config/magpie/plugins/package.json"
        val command = buildString {
            append("printf '\\001'; cat ").append(configPath).append(" 2>/dev/null; ")
            append("printf '\\001'; cat ").append(updatesPath).append(" 2>/dev/null; ")
            append("printf '\\001'; cat ").append(packagePath).append(" 2>/dev/null; ")
            append("printf '\\001'")
        }
        val result = run(command, 20_000L, 128 * 1024)
        if (!result.ok) {
            return@withContext Snapshot(error = result.errorCode.ifBlank { "读取插件清单失败（exit=${result.exitCode}）" })
        }
        val parts = result.stdout.split("\u0001")
        if (parts.size < 5) return@withContext Snapshot(error = "插件清单输出不完整")

        val config = parts[1]
        val updatesJson = runCatching { JSONObject(parts[2].trim()) }.getOrNull()
        val packageJson = runCatching { JSONObject(parts[3].trim()) }.getOrNull()
        val dependencies = packageJson?.optJSONObject("dependencies")
            ?: return@withContext Snapshot(
                checkedAt = updatesJson?.optString("checked", "").orEmpty(),
                autoUpdateSeconds = autoUpdateInterval(config),
                error = "还没装任何插件",
            )

        val installed = mutableListOf<Item>()
        val names = dependencies.keys()
        while (names.hasNext()) {
            val name = names.next()
            installed += Item(name = name, installed = versionFromSpec(dependencies.optString(name, "")))
        }
        val sorted = installed.sortedBy { it.name }

        if (!checkRemote) {
            return@withContext Snapshot(
                items = sorted,
                checkedAt = updatesJson?.optString("checked", "").orEmpty(),
                autoUpdateSeconds = autoUpdateInterval(config),
            )
        }

        val checked = coroutineScope {
            sorted.map { item ->
                async { item.copy(latest = latestVersion(item.name), hasUpdate = false) }
                    .let { it }
            }.awaitAll()
        }
        val withFlags = checked.map { item ->
            val latest = item.latest
            when {
                latest == null -> item.copy(checkFailed = true, hasUpdate = false)
                isNewer(latest, item.installed) -> item.copy(hasUpdate = true)
                else -> item
            }
        }
        Snapshot(
            items = withFlags,
            checkedAt = updatesJson?.optString("checked", "").orEmpty(),
            autoUpdateSeconds = autoUpdateInterval(config),
            updatable = withFlags.count { it.hasUpdate },
        )
    }

    /** 后台启动 `plugin update`；返回是否成功提交。 */
    suspend fun startUpdateAll(): String = withContext(Dispatchers.IO) {
        val moduleDir = MagpieController.moduleDirOrNull() ?: return@withContext "没有安装 Magpie"
        val dataDir = MagpieController.dataDirOrNull() ?: moduleDir
        val cli = "$moduleDir/scripts/magpie-cli.sh"
        val log = "$dataDir/run/plugin-update.log"
        // 用 setsid + & 脱离 su 会话：更新要几分钟，不能占着单次 root 调用（上限 30 s）
        val command = "mkdir -p $dataDir/run; " +
            ": > $log; " +
            "setsid sh -c 'cd $dataDir && sh $cli plugin update >> $log 2>&1; echo EXIT=\$? >> $log' " +
            ">/dev/null 2>&1 & echo STARTED"
        val result = run(command, 15_000L, 8 * 1024)
        if (!result.ok || !result.stdout.contains("STARTED")) {
            "启动失败：${result.errorCode.ifBlank { result.stderr.trim().take(200) }}"
        } else {
            "已在后台执行 plugin update，日志：$log"
        }
    }

    /** 读更新日志尾部，供界面轮询。 */
    suspend fun updateLogTail(lines: Int = 40): String = withContext(Dispatchers.IO) {
        val dataDir = MagpieController.dataDirOrNull() ?: return@withContext "没有安装 Magpie"
        val count = lines.coerceIn(10, 200)
        val result = run("tail -n $count $dataDir/run/plugin-update.log 2>/dev/null", 15_000L, 128 * 1024)
        when {
            !result.ok -> "读取失败：${result.errorCode.ifBlank { "exit=${result.exitCode}" }}"
            result.stdout.isBlank() -> "（还没有更新记录）"
            else -> result.stdout.trimEnd()
        }
    }

    private fun autoUpdateInterval(config: String): Int {
        val line = config.lineSequence().firstOrNull { it.trimStart().startsWith("MAGPIE_PLUGIN_UPDATE_EVERY") }
            ?: return 0
        val raw = line.substringAfter("=", "").trim().trim('"')
        return raw.toIntOrNull() ?: 0
    }

    /** `"0.2.70"` 或 `"./dist/xxx-0.3.35.tgz"` 都取出实际版本号。 */
    private fun versionFromSpec(spec: String): String {
        if (!spec.contains("/") && !spec.endsWith(".tgz")) return spec.trim()
        val match = Regex("(\\d+\\.\\d+\\.\\d+)").findAll(spec).lastOrNull()
        return match?.value ?: spec.trim()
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

    private fun latestVersion(name: String): String? {
        val encoded = URLEncoder.encode(name, "UTF-8")
        for (registry in listOf(MIRROR_REGISTRY, NPM_REGISTRY)) {
            val text = fetchText("$registry/$encoded/latest") ?: continue
            val version = runCatching { JSONObject(text).optString("version", "") }.getOrNull()
            if (!version.isNullOrBlank()) return version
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
                    setRequestProperty("User-Agent", "Fta-MagpiePlugins")
                }
                val code = connection.responseCode
                if (code in 200..299) {
                    val text = connection.inputStream.bufferedReader().use { it.readText() }
                    connection.disconnect()
                    return text
                }
                connection.disconnect()
            } catch (_: Exception) {
                // 换下一个 registry 或重试
            }
        }
        return null
    }

    private suspend fun run(command: String, timeoutMs: Long, maxBytes: Int) =
        withContext(Dispatchers.IO) {
            val executor = BoundedRootCommandExecutor(AndroidAgentLogger)
            try {
                executor.execute(command, timeoutMillis = timeoutMs, maxOutputBytes = maxBytes)
            } finally {
                executor.close()
            }
        }
}
