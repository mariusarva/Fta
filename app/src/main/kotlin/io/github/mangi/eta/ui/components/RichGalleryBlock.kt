package io.github.mangi.eta.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class GalleryItem(val url: String, val caption: String?)
internal data class GallerySpec(val items: List<GalleryItem>)

private val UrlRegex = Regex("""https?://\S+""")

internal fun parseGallerySpec(content: String): GallerySpec? {
    val trimmed = content.trim()
    if (!trimmed.startsWith("```eta-gallery") && !trimmed.startsWith("```gallery")) return null
    val firstLineEnd = trimmed.indexOf('\n')
    if (firstLineEnd < 0) return null
    val body = trimmed.substring(firstLineEnd + 1)
    val endFence = body.lastIndexOf("```")
    val lines = (if (endFence >= 0) body.substring(0, endFence) else body).lines()
    val items = lines.mapNotNull { raw ->
        val line = raw.trim().removePrefix("-").trim()
        val match = UrlRegex.find(line) ?: return@mapNotNull null
        val url = match.value
        val caption = line.removeRange(match.range)
            .trim()
            .trim('-', '—', '|', ':', '：', ' ', '\t')
            .takeIf { it.isNotBlank() }
        GalleryItem(url, caption)
    }
    return GallerySpec(items).takeIf { it.items.isNotEmpty() }
}

@Composable
internal fun RichGalleryBlock(spec: GallerySpec, modifier: Modifier = Modifier) {
    val scheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(themedContentSurface(scheme.surfaceContainerHigh))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        spec.items.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { item ->
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val bitmap = rememberChatImageBitmap(item.url, maxDimensionPx = 800)
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = item.caption,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                        } else {
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(scheme.onSurface.copy(alpha = 0.06f)),
                            )
                        }
                        item.caption?.let { caption ->
                            Text(
                                text = caption,
                                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 10.5.sp),
                                color = scheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(0.dp))
    }
}
