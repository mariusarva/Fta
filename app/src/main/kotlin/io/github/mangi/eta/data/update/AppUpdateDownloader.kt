package io.github.mangi.eta.data.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.github.mangi.eta.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

/**
 * 应用更新包的下载与安装入口。
 *
 * 流程：拉该版本 Release 的 apk 资产直链 -> 走镜像通道下载（带进度）-> 落盘到
 * /storage/emulated/0/Download/ -> 用 FileProvider 的 content:// 交给系统安装器。
 * 全程不跳浏览器。
 */
internal object AppUpdateDownloader {

    /** 下载进度；[total] 为 0 表示服务端未给长度。 */
    data class Progress(val downloaded: Long, val total: Long, val percent: Int)

    private val jsonClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** 取该 tag 对应的 APK 直链；只挑 .apk 资产，index.json 之类跳过。 */
    fun resolveApkUrl(version: String): String {
        val tag = if (version.startsWith("v")) version else "v$version"
        val url = "$API/repos/$UPDATE_REPO/releases/tags/$tag"
        var last: Throwable? = null
        for (candidate in MIRROR_PREFIXES.map { it + url } + url) {
            try {
                val assets = org.json.JSONObject(fetchText(candidate)).optJSONArray("assets") ?: JSONArray()
                for (i in 0 until assets.length()) {
                    val obj = assets.optJSONObject(i) ?: continue
                    val name = obj.optString("name")
                    val download = obj.optString("browser_download_url")
                    if (name.endsWith(".apk", ignoreCase = true) && download.isNotEmpty()) return download
                }
                last = IOException("release 里没有 apk 资产")
            } catch (e: IOException) {
                last = e
            }
        }
        throw last ?: IOException("解析更新包地址失败")
    }

    private fun fetchText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .build()
        jsonClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body.string()
        }
    }

    /**
     * 下载 APK。镜像前缀依次尝试，断点文件是 <name>.part；[onProgress] 在 IO 线程回调。
     * 已经下完的 apk 直接复用。
     */
    suspend fun download(
        context: Context,
        version: String,
        onProgress: (Progress) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = cacheDir(context)
        val target = File(dir, "Fta-v$version.apk")
        val part = File(dir, "Fta-v$version.apk.part")
        if (target.isFile && target.length() > 0) {
            onProgress(Progress(target.length(), target.length(), 100))
            return@withContext target
        }
        var lastError: Throwable? = null
        // 1) CNB 优先：直链可按版本号拼出，不必先问 GitHub API
        for (candidate in cnbCandidates(version)) {
            try {
                downloadOnce(candidate, part, onProgress)
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                return@withContext target
            } catch (e: IOException) {
                lastError = e
            }
        }
        // 2) 回退 GitHub：先解析 apk 资产直链，再走镜像前缀 + 直连
        val url = try {
            resolveApkUrl(version)
        } catch (e: IOException) {
            throw lastError ?: e
        }
        for (candidate in MIRROR_PREFIXES.map { it + url } + url) {
            try {
                downloadOnce(candidate, part, onProgress)
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                return@withContext target
            } catch (e: IOException) {
                lastError = e
            }
        }
        throw lastError ?: IOException("更新包下载失败")
    }

    private suspend fun downloadOnce(url: String, part: File, onProgress: (Progress) -> Unit) {
        val connection = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("User-Agent", USER_AGENT)
            if (part.isFile && part.length() > 0) {
                setRequestProperty("Range", "bytes=${part.length()}-")
            }
        }
        try {
            val status = connection.responseCode
            if (status != 200 && status != 206) throw IOException("HTTP $status")
            val headerTotal = connection.contentLengthLong
            val total = when {
                status == 206 && headerTotal > 0 -> part.length() + headerTotal
                headerTotal > 0 -> headerTotal
                else -> 0L
            }
            val append = status == 206 && part.isFile
            if (!append && part.exists()) part.delete()
            connection.inputStream.use { input ->
                copy(input, part, append) { bytes ->
                    val pct = if (total > 0) ((bytes * 100) / total).toInt().coerceIn(0, 100) else 0
                    onProgress(Progress(bytes, total, pct))
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun copy(
        input: InputStream,
        part: File,
        append: Boolean,
        onProgress: (Long) -> Unit,
    ) {
        val buffer = ByteArray(64 * 1024)
        var written = if (append) part.length() else 0L
        FileOutputStream(part, append).use { sink ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n == -1) break
                sink.write(buffer, 0, n)
                written += n
                onProgress(written)
            }
            runCatching { sink.fd.sync() }
        }
    }

    /** 用 FileProvider 的 content:// 拉起系统安装器（不跳浏览器）。 */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apk,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // Intent.createChooser 返回的是新的外层 Intent，不继承内层的 FLAG_ACTIVITY_NEW_TASK，
        // 在 applicationContext 下必须给外层补上，否则抛 Calling startActivity() from outside of an Activity context。
        val chooser = Intent.createChooser(intent, null).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    /** 更新包的保存目录：公共 Download，便于用文件管理器找到并手动安装。 */
    fun cacheDir(context: Context): File =
        File("/storage/emulated/0/Download").apply { mkdirs() }

    private val UPDATE_REPO: String =
        if (BuildConfig.APPLICATION_ID == "io.github.spfn.eta") "mariusarva/Fta" else "mariusarva/Eta"

    private const val API = "https://api.github.com"
    private const val USER_AGENT = "Fta-Update-Checker"

    /**
     * CNB Release 直链候选（优先通道）。
     *
     * 该地址不需要鉴权、支持 Range 续传、按版本号即可拼出，省掉一次 GitHub API 往返；
     * 只有 Fta 分支（io.github.spfn.eta）走 CNB，主线仍走 GitHub。
     */
    private fun cnbCandidates(version: String): List<String> {
        if (BuildConfig.APPLICATION_ID != "io.github.spfn.eta") return emptyList()
        val tag = if (version.startsWith("v")) version else "v$version"
        return listOf("$CNB_REPO_URL/-/releases/download/$tag/Fta-$tag.apk")
    }

    private const val CNB_REPO_URL = "https://cnb.cool/fta-fork/Fta"

    /** 与检查更新共用同一组镜像前缀。 */
    private val MIRROR_PREFIXES = listOf(
        "https://gh-proxy.com/",
        "https://ghfast.top/",
        "https://ghproxy.net/",
    )
}
