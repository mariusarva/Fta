package io.github.mangi.eta.agent.web

import android.content.Context
import android.webkit.CookieManager
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * 带登录态的直链下载。
 *
 * 不引入 JS 插件沙箱的前提下，把「登录后下载原图 / 附件」这件事做掉：
 * - Cookie 直接复用内置浏览器（CookieManager）里的登录态；
 * - 支持自定义 Referer，绕过图站/论坛的防盗链；
 * - 流式写入，超过上限立即中止，避免把内存撑爆；
 * - 落盘优先写工作区 `downloads/`，不可写时退回 App 私有目录，返回真实路径。
 */
internal object AuthenticatedDownload {

    private const val MAX_BYTES = 15L * 1024 * 1024
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun download(
        context: Context,
        url: String,
        referer: String? = null,
        useBrowserCookie: Boolean = true,
        saveAs: String? = null,
    ): JSONObject {
        val target = url.trim()
        require(target.startsWith("http://", true) || target.startsWith("https://", true)) {
            "只支持 http/https 直链"
        }
        val cookie = if (useBrowserCookie) {
            runCatching { CookieManager.getInstance().getCookie(target) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val request = Request.Builder()
            .url(target)
            .header("User-Agent", USER_AGENT)
            .apply {
                if (!referer.isNullOrBlank()) header("Referer", referer)
                if (cookie != null) header("Cookie", cookie)
            }
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                return JSONObject()
                    .put("ok", false)
                    .put("code", "HTTP_${response.code}")
                    .put("message", "下载失败：HTTP ${response.code}")
            }
            val body = response.body ?: return JSONObject()
                .put("ok", false)
                .put("code", "EMPTY_BODY")
                .put("message", "响应没有正文")
            val declared = body.contentLength()
            if (declared > MAX_BYTES) {
                return JSONObject()
                    .put("ok", false)
                    .put("code", "TOO_LARGE")
                    .put("message", "文件超过 15 MiB 上限")
            }
            val directory = resolveDownloadDirectory(context)
            val fileName = sanitizeName(saveAs?.takeIf { it.isNotBlank() } ?: guessName(target))
            val destination = File(directory, fileName)
            var written = 0L
            var overflow = false
            destination.outputStream().use { output ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        written += read
                        if (written > MAX_BYTES) {
                            overflow = true
                            break
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (overflow) {
                destination.delete()
                return JSONObject()
                    .put("ok", false)
                    .put("code", "TOO_LARGE")
                    .put("message", "文件超过 15 MiB 上限，已中止")
            }
            return JSONObject()
                .put("ok", true)
                .put("url", target)
                .put("path", destination.absolutePath)
                .put("bytes", written)
                .put("content_type", body.contentType()?.toString().orEmpty())
                .put("used_browser_cookie", cookie != null)
        }
    }

    private fun resolveDownloadDirectory(context: Context): File {
        val workspace = runCatching {
            io.github.mangi.eta.agent.terminal.WorkspaceRoot.resolve(context)
        }.getOrNull()
        val candidates = listOfNotNull(
            workspace?.let { File(it, "downloads") },
            File(context.filesDir, "terminal-user/workspace/downloads"),
            File(context.filesDir, "downloads"),
        )
        for (candidate in candidates) {
            val ready = runCatching { candidate.mkdirs() || candidate.isDirectory }.getOrDefault(false)
            val writable = ready && runCatching { candidate.canWrite() }.getOrDefault(false)
            if (writable) return candidate
        }
        return context.cacheDir.also { it.mkdirs() }
    }

    private fun guessName(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val last = path.trimEnd('/').substringAfterLast('/').trim()
        return last.ifBlank { "download_${System.currentTimeMillis()}" }
    }

    private fun sanitizeName(raw: String): String {
        val cleaned = raw.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim()
        val safe = cleaned.ifBlank { "download_${System.currentTimeMillis()}" }
        return if (safe.length > 120) safe.takeLast(120) else safe
    }
}