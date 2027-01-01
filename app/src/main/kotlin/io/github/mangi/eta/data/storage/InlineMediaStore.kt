package io.github.mangi.eta.data.storage

import android.content.Context
import io.github.mangi.eta.data.db.BoundedTextSanitizer
import java.io.File
import java.security.MessageDigest

/** 将超长内联 data:image 外置到应用私有目录，正文只保留短引用。 */
internal object InlineMediaStore : BoundedTextSanitizer.InlineExternalizer {
    @Volatile
    private var directory: File? = null

    fun init(context: Context) {
        directory = File(context.applicationContext.filesDir, "inline_media")
        BoundedTextSanitizer.externalizer = this
    }

    override fun externalize(bytes: ByteArray, mime: String): String? = runCatching {
        val dir = directory ?: return null
        if (!dir.exists() && !dir.mkdirs()) return null
        val ext = when (mime.lowercase()) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> "png"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
            .take(32)
        val name = "$digest.$ext"
        val file = File(dir, name)
        if (!file.exists()) file.writeBytes(bytes)
        "eta-inline-media/$name"
    }.getOrNull()
}
