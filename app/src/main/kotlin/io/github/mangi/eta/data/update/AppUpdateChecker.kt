package io.github.mangi.eta.data.update

import io.github.mangi.eta.BuildConfig

import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

/** GitHub 最新 Release 信息，[version] 已去掉 tag 的 v 前缀。 */
internal data class AppLatestRelease(
    val version: String,
    val url: String,
    val body: String = "",
)

/**
 * 应用更新检查：读取 GitHub 最新 Release 并与当前版本比较。
 *
 * 版本号遵循发版流程的 v 前缀 + 点分数字约定（v3.0.6），比较按段进行：两段都是数字时
 * 按数值比较，否则按字符串比较。当前版本的构建类型后缀（-debug）与 CI 构建元数据（+提交号）不参与比较。
 * 所有网络与响应错误统一抛 [IOException]，由调用方提示。
 */
/** GitHub API 限流或暂时不可用：调用方应提示「稍后再试」，而不是笼统的检查失败。 */
internal class UpdateCheckRateLimitedException(message: String) : IOException(message)

internal object AppUpdateChecker {

    /**
     * 取「最新的应用版本 Release」。
     *
     * 不能直接用 `/releases/latest`：仓库里还有非应用版本的发版（如 `local-models-v1`，
     * 给本地模型镜像提供资产）。一旦它被 GitHub 标成 latest，检查器就会把
     * `local-models-v1` 当成新版推给用户。这里扫列表、只保留符合版本号格式的 tag。
     */
    fun fetchLatest(): AppLatestRelease {
        // Fta 分支先查 CNB：页面内嵌的 release 列表，匿名可读、不限流、不依赖 GitHub API 配额
        if (BuildConfig.APPLICATION_ID == "io.github.spfn.eta") {
            runCatching { fetchLatestFromCnb() }.getOrNull()?.let { return it }
        }
        return fetchLatestFromGithub()
    }

    /** 从 CNB 仓库的 release 页面（__NEXT_DATA__ 内嵌 JSON）读最新版本。 */
    private fun fetchLatestFromCnb(): AppLatestRelease? {
        val html = requestText(CNB_RELEASES_URL)
        val script = Jsoup.parse(html).selectFirst("script#__NEXT_DATA__")?.data() ?: return null
        val list = JSONObject(script)
            .optJSONObject("props")?.optJSONObject("pageProps")
            ?.optJSONObject("initialState")?.optJSONObject("slug")
            ?.optJSONObject("repo")?.optJSONObject("releases")
            ?.optJSONObject("list")?.optJSONObject("data")
            ?.optJSONArray("releases") ?: return null
        var best: AppLatestRelease? = null
        for (index in 0 until list.length()) {
            val obj = list.optJSONObject(index) ?: continue
            if (obj.optBoolean("is_draft") || obj.optBoolean("is_prerelease")) continue
            val tag = obj.optString("tag_ref").trim().removePrefix("refs/tags/")
            if (!isAppReleaseTag(tag)) continue
            val candidate = AppLatestRelease(
                version = tag.removePrefix("v"),
                url = "$CNB_REPO_URL/-/releases/tag/$tag",
                body = obj.optString("body").orEmpty(),
            )
            val current = best
            if (current == null || isNewer(candidate.version, current.version)) best = candidate
        }
        return best
    }

    private fun requestText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "text/html")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body.string()
            if (body.isBlank()) throw IOException("CNB Release 响应为空")
            return body
        }
    }

    private fun fetchLatestFromGithub(): AppLatestRelease {
        val releases = requestJson(LATEST_RELEASES_URL)
        val candidates = runCatching { JSONArray(releases) }.getOrNull()
            ?: throw IOException(
                AppStrings.get(
                    R.string.update_err_github_release_invalid_json,
                    "GitHub Release 响应不是有效 JSON",
                ),
            )
        var best: AppLatestRelease? = null
        for (index in 0 until candidates.length()) {
            val obj = candidates.optJSONObject(index) ?: continue
            if (obj.optBoolean("draft") || obj.optBoolean("prerelease")) continue
            val tag = obj.optString("tag_name").trim()
            val url = obj.optString("html_url").trim()
            if (url.isEmpty() || !isAppReleaseTag(tag)) continue
            val candidate = AppLatestRelease(version = tag.removePrefix("v"), url = url, body = obj.optString("body").orEmpty())
            val current = best
            if (current == null || isNewer(candidate.version, current.version)) best = candidate
        }
        return best ?: throw IOException(
            AppStrings.get(
                R.string.update_err_github_release_missing_fields,
                "没有找到可用的版本 Release",
            ),
        )
    }

    /**
     * 读取 GitHub API 的原始 JSON 文本（列表或对象都按文本返回，由调用方解析）。
     *
     * 多路镜像回退：直连 GitHub API 在国内常被 403/429 限流或超时，
     * 先走镜像前缀（gh-proxy → ghfast → ghproxy），全部失败再直连兜底。
     */
    private fun requestJson(url: String): String {
        val candidates = UPDATE_MIRROR_PREFIXES.map { prefix -> prefix + url } + url
        var lastError: Throwable? = null
        for (candidate in candidates) {
            try {
                return requestJsonOnce(candidate)
            } catch (error: UpdateCheckRateLimitedException) {
                lastError = error
            } catch (error: IOException) {
                lastError = error
            }
        }
        throw lastError ?: IOException("update check failed")
    }

    private fun requestJsonOnce(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                // 403（未认证共享 IP 限流）/ 429（限流）/ 5xx：都属于「暂时查不了」，单独抛类型
                if (response.code == 403 || response.code == 429 || response.code >= 500) {
                    throw UpdateCheckRateLimitedException("HTTP ${response.code}")
                }
                throw IOException(
                    AppStrings.get(
                        R.string.update_err_github_release_http,
                        "GitHub Release 请求失败（HTTP %1\$d）",
                        response.code,
                    ),
                )
            }
            // 响应体只能读一次：先取文本，再做空校验。
            val body = response.body.string()
            if (body.isBlank()) {
                throw IOException(
                    AppStrings.get(
                        R.string.update_err_github_release_invalid_json,
                        "GitHub Release 响应不是有效 JSON",
                    ),
                )
            }
            return body
        }
    }

    /**
     * 只保留版本号前三段纯数字，去掉一切非数字后缀再比较。
     *
     * 本 fork 的 tag 带 `-fork.N` 序号（如 `v3.4.4-fork.28`），而 versionName 也是
     * `3.4.4-fork.28+提交号`。若把后缀带进比较，`4-fork` 会被当成大于 `4`，
     * 导致每次检查都误报有新版本。发版序号不属于上游版本语义，统一剥离。
     */
    private fun versionCore(version: String): List<String> =
        version.removePrefix("v")
            .substringBefore('+')
            .substringBefore('-')
            .split('.')
            .map { part -> part.takeWhile(Char::isDigit).ifBlank { part } }

    fun isNewer(latest: String, current: String): Boolean {
        val latestParts = versionCore(latest)
        val currentParts = versionCore(current)
        for (index in 0 until maxOf(latestParts.size, currentParts.size)) {
            val latestPart = latestParts.getOrNull(index) ?: "0"
            val currentPart = currentParts.getOrNull(index) ?: "0"
            val latestNumber = latestPart.toIntOrNull()
            val currentNumber = currentPart.toIntOrNull()
            if (latestNumber != null && currentNumber != null) {
                if (latestNumber != currentNumber) return latestNumber > currentNumber
            } else {
                // 任一侧不是纯数字（例如 local-models-v1 里的 "local"）：不判为有新版，
                // 否则 "local" > "3" 会天天误报。
                return false
            }
        }
        // 上游版本相同：本 fork 的 `-fork.N` 序号参与比较，否则自己的修复版永远提示不了更新。
        return forkSequence(latest) > forkSequence(current)
    }

    /** 取 `-fork.N` 里的 N；没有 fork 后缀返回 0（纯上游版视为 fork.0）。 */
    /** tag 必须长得像应用版本号：vX.Y[.Z[.W]]，可带 -fork.N；其余（如 local-models-v1）一律忽略。 */
    private fun isAppReleaseTag(tag: String): Boolean =
        APP_VERSION_TAG.matches(tag.trim())

    private fun forkSequence(version: String): Int =
        Regex("fork[.-](\\d+)")
            .find(version.substringBefore('+'))
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: 0

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    /**
     * 更新来源跟随构建的 applicationId：
     * Fta 分支（io.github.spfn.eta）查自己的仓库，主线（io.github.mangi.eta）仍查原仓库。
     * 否则 Fta 会拿主线 3.6-fork.N 的 tag 来比自己的 1.0，永远报「发现新版本」。
     */
    private val UPDATE_REPO: String =
        if (BuildConfig.APPLICATION_ID == "io.github.spfn.eta") "mariusarva/Fta" else "mariusarva/Eta"

    private val LATEST_RELEASES_URL: String
        get() = "https://api.github.com/repos/$UPDATE_REPO/releases?per_page=30"

    private const val CNB_REPO_URL = "https://cnb.cool/fta-fork/Fta"
    private const val CNB_RELEASES_URL = "$CNB_REPO_URL/-/releases"
    private val APP_VERSION_TAG = Regex("^v?\\d+(\\.\\d+){1,3}(-fork\\.\\d+)?$")

    /** 更新拉取的镜像前缀：国内直连 GitHub API 常被限流，依次回退。 */
    private val UPDATE_MIRROR_PREFIXES = listOf(
        "https://gh-proxy.com/",
        "https://ghfast.top/",
        "https://ghproxy.net/",
    )
    private const val USER_AGENT = "Fta-Update-Checker"
}
