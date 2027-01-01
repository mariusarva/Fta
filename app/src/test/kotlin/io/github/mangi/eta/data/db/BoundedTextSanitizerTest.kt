package io.github.mangi.eta.data.db

import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedTextSanitizerTest {
    @Test
    fun oversizedInlineImageIsExternalizedToShortReference() {
        val payload = Base64.getEncoder().encodeToString(ByteArray(2_000_000) { (it % 251).toByte() })
        val raw = "prefix ![image](data:image/png;base64,$payload) suffix"
        assertTrue(raw.toByteArray().size > 2_000_000)
        var savedBytes = 0
        BoundedTextSanitizer.externalizer = BoundedTextSanitizer.InlineExternalizer { bytes, mime ->
            savedBytes = bytes.size
            "eta-inline-media/${mime.hashCode()}.png"
        }
        try {
            val sanitized = BoundedTextSanitizer.sanitizeText(raw)
            assertTrue(sanitized.toByteArray().size <= BoundedTextSanitizer.MAX_ROW_BYTES)
            assertTrue(sanitized.contains("eta-inline-media/"))
            assertFalse(sanitized.contains("base64,$payload"))
            assertTrue(savedBytes > 1_000_000)
        } finally {
            BoundedTextSanitizer.externalizer = null
        }
    }

    @Test
    fun oversizedPlainTextAndEventJsonAreTruncatedBelowCursorWindowLimit() {
        val huge = "中文内容".repeat(500_000)
        val truncated = BoundedTextSanitizer.sanitizeText(huge)
        assertTrue(truncated.toByteArray().size <= BoundedTextSanitizer.MAX_ROW_BYTES)
        assertTrue(truncated.contains("内容过长已截断"))
        assertTrue(truncated.length < huge.length)

        val hugeEvent = JSONObject().put("delta", huge).toString()
        val sanitizedJson = BoundedTextSanitizer.sanitizeJson(hugeEvent)
        assertTrue(sanitizedJson.toByteArray().size <= BoundedTextSanitizer.MAX_ROW_BYTES)
        val parsed = JSONObject(sanitizedJson)
        assertEquals("truncated", parsed.optString("type"))
    }

    @Test
    fun smallTextAndDataUrlRemainUntouched() {
        val text = "普通文本 data:image/png;base64,AAAA"
        assertEquals(text, BoundedTextSanitizer.sanitizeText(text))
        assertEquals(text, BoundedTextSanitizer.externalizeInlineImages(text))
    }
}
