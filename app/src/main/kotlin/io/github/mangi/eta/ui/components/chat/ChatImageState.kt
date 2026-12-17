package io.github.mangi.eta.ui.components.chat

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val chatImageBitmapCache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int =
        (value.width * value.height * 4).coerceAtLeast(1)
}

internal sealed interface ChatImageLoadState {
    data object Loading : ChatImageLoadState
    data class Loaded(val bitmap: ImageBitmap) : ChatImageLoadState
    data object Failed : ChatImageLoadState
}

@Composable
internal fun rememberChatImageState(
    source: String,
    maxDimensionPx: Int = 1600,
    retryNonce: Int = 0,
    referer: String? = null,
    fallbackUrl: String? = null,
): ChatImageLoadState {
    val cacheKey = remember(source, maxDimensionPx) { "$maxDimensionPx|$source" }
    val initialState = remember(cacheKey, retryNonce) {
        if (source.isBlank()) {
            ChatImageLoadState.Failed
        } else if (retryNonce == 0) {
            val cached = chatImageBitmapCache.get(cacheKey)
                ?: if (source.startsWith("data:", ignoreCase = true)) {
                    decodeDataUrlBitmap(source)?.also { chatImageBitmapCache.put(cacheKey, it) }
                } else {
                    null
                }
            when {
                cached != null -> ChatImageLoadState.Loaded(cached)
                source.startsWith("data:", ignoreCase = true) -> ChatImageLoadState.Failed
                else -> ChatImageLoadState.Loading
            }
        } else {
            if (source.startsWith("data:", ignoreCase = true)) {
                decodeDataUrlBitmap(source)?.let {
                    chatImageBitmapCache.put(cacheKey, it)
                    ChatImageLoadState.Loaded(it)
                } ?: ChatImageLoadState.Failed
            } else {
                ChatImageLoadState.Loading
            }
        }
    }
    var state by remember(cacheKey, retryNonce) { mutableStateOf(initialState) }
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(cacheKey, retryNonce, referer, fallbackUrl) {
        if (state !is ChatImageLoadState.Loading) return@LaunchedEffect
        val decoded = if (ChatNetworkImageLoader.isHttpUrl(source)) {
            ChatNetworkImageLoader.loadBitmap(
                context = appContext,
                url = source,
                maxDimensionPx = maxDimensionPx,
                forceRefresh = retryNonce > 0,
                // 画廊里的图常来自有防盗链的图站：带 Referer，原图挂了用缩略图兜底
                referer = referer,
                fallbackUrl = fallbackUrl,
            )
        } else {
            withContext(Dispatchers.IO) { decodeLocalFileBitmap(source, maxDimensionPx) }
        }
        state = if (decoded != null) {
            chatImageBitmapCache.put(cacheKey, decoded)
            ChatImageLoadState.Loaded(decoded)
        } else {
            ChatImageLoadState.Failed
        }
    }
    return state
}

private fun decodeDataUrlBitmap(dataUrl: String): ImageBitmap? {
    val base64 = dataUrl.substringAfter("base64,", "")
    if (base64.isBlank()) return null
    return runCatching {
        val bytes = Base64.decode(base64, Base64.NO_WRAP)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

private fun decodeLocalFileBitmap(source: String, maxDimensionPx: Int): ImageBitmap? {
    val file = File(source.removePrefix("file://").trim())
    if (!file.isFile) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        val limit = maxDimensionPx.coerceAtLeast(256)
        while ((w / sample) > limit || (h / sample) > limit) sample *= 2
        BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )?.asImageBitmap()
    }.getOrNull()
}
