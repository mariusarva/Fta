package io.github.mangi.eta.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * 文件卡片使用的文件源。
 *
 * 移植自 Nexo 的 `NexoAttachmentSource`，去掉 Nexo 专有的 artifactId / 网络下载分支：
 * Fta 这边已经用 `MarkdownPathLinks` 把路径转成 content:// URI，这里同时接受
 * 绝对路径（AgentFileReference 给的就是绝对路径）与 content/file URI 两种来源。
 *
 * 所有读写都有上限：分享/保存 256 MiB，防止把一次误点的分享变成整盘拷贝。
 */
internal data class FileAttachmentSource(
    val label: String,
    val mime: String,
    val byteCount: Long? = null,
    val absolutePath: String? = null,
    val uri: String? = null,
) {
    private fun localFile(): File? =
        absolutePath?.let(::File)?.takeIf { it.isFile && it.canRead() }

    fun input(context: Context): InputStream {
        localFile()?.let { return it.inputStream() }
        val raw = uri ?: error("文件已不可读取")
        val parsed = Uri.parse(raw)
        return when (parsed.scheme?.lowercase()) {
            "file", "content" -> context.contentResolver.openInputStream(parsed) ?: error("无法读取文件")
            else -> error("不支持的文件地址")
        }
    }

    /** 保存到用户选的 destination；失败时把半成品删掉，不留残文件。 */
    suspend fun export(context: Context, destination: Uri) = withContext(Dispatchers.IO) {
        try {
            val output = context.contentResolver.openOutputStream(destination, "wt") ?: error("无法保存文件")
            output.use { sink ->
                input(context).use { stream ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = stream.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= SHARE_LIMIT_BYTES) { "超过 256 MiB，无法保存" }
                        sink.write(buffer, 0, count)
                    }
                }
            }
        } catch (failure: Throwable) {
            runCatching { context.contentResolver.delete(destination, null, null) }
            throw failure
        }
    }

    /**
     * 交给外部应用（打开 / 分享）用的 content:// URI。
     *
     * 必须落到 FileProvider 配置覆盖的目录里，否则抛
     * `IllegalArgumentException: Failed to find configured root`。
     * Fta 的 eta_file_paths.xml 覆盖了 `cache/shared_images/`，所以统一往这里放。
     */
    private suspend fun shareUri(context: Context): Uri = withContext(Dispatchers.IO) {
        val root = File(context.cacheDir, "shared_images").apply { check(isDirectory || mkdirs()) }
        val expiry = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        root.listFiles()?.filter { it.isFile && it.lastModified() < expiry }?.forEach { it.delete() }
        val file = File(root, "${UUID.randomUUID()}-${safeFileName(label)}")
        try {
            file.outputStream().use { output ->
                input(context).use { stream ->
                    val buffer = ByteArray(64 * 1024)
                    var bytes = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = stream.read(buffer)
                        if (count < 0) break
                        bytes += count
                        require(bytes <= SHARE_LIMIT_BYTES) { "分享上限 256 MiB，请改用保存" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
    }

    suspend fun launch(context: Context, share: Boolean = false) {
        val sharedUri = shareUri(context)
        withContext(Dispatchers.Main) {
            if (!share && mime == "application/vnd.android.package-archive") {
                // 直接给安装器会被拦；先引导打开未知来源授权，卡片保持可再点。
                context.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                android.widget.Toast
                    .makeText(context, "允许此来源后返回，再点一次打开", android.widget.Toast.LENGTH_LONG)
                    .show()
                return@withContext
            }
            val intent = if (share) {
                Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, sharedUri)
            } else {
                Intent(Intent.ACTION_VIEW).setDataAndType(sharedUri, mime)
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData = ClipData.newRawUri(label, sharedUri)
            val target = if (share) Intent.createChooser(intent, null) else intent
            context.startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private companion object {
        const val SHARE_LIMIT_BYTES = 256L * 1024 * 1024
    }
}

/** 保存对话框的默认文件名：去掉目录与非法字符。 */
internal fun safeFileName(label: String): String = label
    .substringAfterLast('/')
    .substringAfterLast('\\')
    .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
    .trim('.', ' ')
    .take(160)
    .ifBlank { "eta-file" }

internal fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MiB".format(bytes / 1048576.0)
    bytes >= 1024 -> "%.1f KiB".format(bytes / 1024.0)
    else -> "$bytes B"
}
