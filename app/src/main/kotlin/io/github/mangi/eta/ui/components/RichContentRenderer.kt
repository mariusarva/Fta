package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.markdown.MarkdownDocument
import io.github.mangi.eta.ui.markdown.MarkdownTone
import io.github.mangi.eta.ui.markdown.StaticMarkdown

private val RichFenceRegex = Regex(
    pattern = "```(eta-chart|chart|mermaid|eta-gallery|gallery|eta-ui|form|eta-doc|doc|eta-task|task)[ \\t]*\\r?\\n(.*?)```",
    options = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
)

private sealed interface RichSegment {
    data class Text(val text: String) : RichSegment
    data class Block(val content: String) : RichSegment
}

private fun splitRichSegments(content: String): List<RichSegment> {
    val segments = mutableListOf<RichSegment>()
    var cursor = 0
    RichFenceRegex.findAll(content).forEach { match ->
        if (match.range.first > cursor) {
            segments += RichSegment.Text(content.substring(cursor, match.range.first))
        }
        val tag = match.groupValues[1]
        val body = match.groupValues[2]
        segments += RichSegment.Block("```$tag\n$body```")
        cursor = match.range.last + 1
    }
    if (cursor < content.length) segments += RichSegment.Text(content.substring(cursor))
    return segments
}

/**
 * 把一条消息拆成「普通 Markdown 文本 + 富格式块」顺序渲染。
 * 这样同一条回复里可以同时出现多个 eta-chart / mermaid / gallery / form / doc / task。
 */
@Composable
internal fun RichMarkdownContent(
    content: String,
    parsed: MarkdownDocument?,
    modifier: Modifier = Modifier,
) {
    val segments = rememberRichSegments(content)
    if (segments.none { it is RichSegment.Block }) {
        StaticMarkdown(
            content = content,
            tone = MarkdownTone.Answer,
            parsed = parsed,
            modifier = modifier.fillMaxWidth(),
        )
        return
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        segments.forEach { segment ->
            when (segment) {
                is RichSegment.Text -> {
                    val text = segment.text.trim('\n')
                    if (text.isNotBlank()) {
                        StaticMarkdown(
                            content = text,
                            tone = MarkdownTone.Answer,
                            parsed = null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                is RichSegment.Block -> {
                    val block = segment.content
                    val mermaid = parseMermaidSpec(block)
                    val chart = parseChartSpec(block)
                    val gallery = parseGallerySpec(block)
                    val form = parseFormSpec(block)
                    val doc = parseDocSpec(block)
                    val task = parseTaskCardSpec(block)
                    when {
                        mermaid != null -> RichMermaidBlock(graph = mermaid, modifier = Modifier.fillMaxWidth())
                        chart != null -> RichChartBlock(spec = chart, modifier = Modifier.fillMaxWidth())
                        gallery != null -> RichGalleryBlock(spec = gallery, modifier = Modifier.fillMaxWidth())
                        form != null -> RichFormBlock(spec = form, modifier = Modifier.fillMaxWidth())
                        doc != null -> RichDocBlock(spec = doc, modifier = Modifier.fillMaxWidth())
                        task != null -> RichTaskCardBlock(spec = task, modifier = Modifier.fillMaxWidth())
                        else -> StaticMarkdown(
                            content = block,
                            tone = MarkdownTone.Answer,
                            parsed = null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberRichSegments(content: String): List<RichSegment> =
    androidx.compose.runtime.remember(content) { splitRichSegments(content) }
