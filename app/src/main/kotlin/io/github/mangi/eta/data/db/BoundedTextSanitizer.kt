package io.github.mangi.eta.data.db

import java.nio.charset.StandardCharsets
import java.util.Base64

/** 单条消息/事件统一有界清洗：内联 data:image 外置，超长文本截断，保证单行 UTF-8 低于 CursorWindow 2MB。 */
internal object BoundedTextSanitizer {
    const val MAX_ROW_BYTES = 1_500_000
    const val MAX_INLINE_DATA_URL_CHARS = 256 * 1024
    private const val TRUNCATION_MARKER = "\n\n[内容过长已截断，原始大小约 %d 字节]"

    fun interface InlineExternalizer {
        fun externalize(bytes: ByteArray, mime: String): String?
    }

    @Volatile
    var externalizer: InlineExternalizer? = null

    private val dataUrlPattern = Regex("data:image\\\\?/([a-zA-Z0-9.+-]+);base64,([A-Za-z0-9+/=]+)")

    fun sanitizeText(text: String): String {
        if (text.isEmpty()) return text
        val externalized = externalizeInlineImages(text)
        if (utf8Size(externalized) <= MAX_ROW_BYTES) return externalized
        return truncateUtf8(externalized, MAX_ROW_BYTES)
    }

    /** 事件 JSON 同样先外置 data URL；仍超限时退化为合法的小体积占位 JSON，避免 CursorWindow 溢出。 */
    fun sanitizeJson(json: String): String {
        if (json.isEmpty()) return json
        val externalized = externalizeInlineImages(json)
        if (utf8Size(externalized) <= MAX_ROW_BYTES) return externalized
        val preview = truncateUtf8(externalized, 2048)
        val escaped = org.json.JSONObject.quote(preview)
        return "{\"type\":\"truncated\",\"original_bytes\":${utf8Size(json)},\"preview\":$escaped}"
    }

    fun externalizeInlineImages(text: String): String {
        if (!text.contains("data:image")) return text
        return dataUrlPattern.replace(text) { match ->
            val mime = "image/" + match.groupValues[1].lowercase()
            val payload = match.groupValues[2]
            if (payload.length <= MAX_INLINE_DATA_URL_CHARS) {
                match.value
            } else {
                val bytes = runCatching { Base64.getDecoder().decode(payload) }.getOrNull()
                val reference = bytes?.let { externalizer?.externalize(it, mime) }
                if (reference != null) {
                    "[inline image: $reference, ${bytes.size} bytes]"
                } else {
                    "[inline image omitted: ${payload.length} base64 chars, $mime]"
                }
            }
        }
    }

    fun truncateUtf8(text: String, maxBytes: Int = MAX_ROW_BYTES): String {
        val originalBytes = utf8Size(text)
        if (originalBytes <= maxBytes) return text
        val marker = TRUNCATION_MARKER.format(originalBytes)
        val markerBytes = utf8Size(marker)
        val budget = (maxBytes - markerBytes).coerceAtLeast(0)
        val out = StringBuilder()
        var used = 0
        var index = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            val chunk = String(Character.toChars(cp))
            val size = utf8Size(chunk)
            if (used + size > budget) break
            out.append(chunk)
            used += size
            index += Character.charCount(cp)
        }
        return out.toString() + marker
    }

    fun utf8Size(text: String): Int = text.toByteArray(StandardCharsets.UTF_8).size
}
