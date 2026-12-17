package io.github.mangi.eta.ui.components

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 整条消息为 ```mermaid ... ``` 时，取图定义正文。 */
internal fun parseMermaidSpec(content: String): String? {
    val trimmed = content.trim()
    if (!trimmed.startsWith("```mermaid")) return null
    val firstLineEnd = trimmed.indexOf('\n')
    if (firstLineEnd < 0) return null
    val body = trimmed.substring(firstLineEnd + 1)
    val endFence = body.lastIndexOf("```")
    val graph = (if (endFence >= 0) body.substring(0, endFence) else body).trim()
    return graph.takeIf { it.isNotEmpty() }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun RichMermaidBlock(graph: String, modifier: Modifier = Modifier) {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val html = remember(graph, isDark) { buildMermaidHtml(graph, isDark) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .padding(8.dp),
    ) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.setSupportZoom(true)
                    loadDataWithBaseURL(
                        "file:///android_asset/mermaid/",
                        html,
                        "text/html",
                        "utf-8",
                        null,
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
        )
    }
}

private fun buildMermaidHtml(graph: String, isDark: Boolean): String {
    val escaped = graph
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
    val theme = if (isDark) "dark" else "default"
    return """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=4, user-scalable=yes">
          <style>
            html,body { margin:0; padding:0; background:transparent; }
            .mermaid { width:100%; text-align:center; }
          </style>
          <script src="mermaid.min.js"></script>
        </head>
        <body>
          <pre class="mermaid">$escaped</pre>
          <script>
            mermaid.initialize({ startOnLoad: true, theme: '$theme', securityLevel: 'loose' });
          </script>
        </body>
        </html>
    """.trimIndent()
}
