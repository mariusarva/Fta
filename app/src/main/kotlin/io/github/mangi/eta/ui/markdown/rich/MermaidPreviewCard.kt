package io.github.mangi.eta.ui.markdown.rich

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.graphics.Bitmap
import android.webkit.WebView
import android.view.View
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.graphics.Color as AndroidColor
import java.io.ByteArrayInputStream
import org.json.JSONObject
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.chat.shell.ChatSurfaceRole
import io.github.mangi.eta.ui.components.chat.shell.resolveChatSurfaceAlpha
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaMonospace
import io.github.mangi.eta.ui.markdown.MarkdownStyle
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.FitToScreen
import top.yukonga.miuix.kmp.icon.symbol.HtmlViewer
import top.yukonga.miuix.kmp.icon.symbol.MindMap
import top.yukonga.miuix.kmp.icon.symbol.Ok

/**
 * 聊天流内的 Mermaid 预览卡（100% Compose 原生绘制，绝不内嵌 WebView）。
 *
 * - 支持概览与源码切换、快捷复制、以及唤起独立无模糊全屏 WebView 预览弹窗。
 */
@Composable
internal fun MermaidPreviewCard(
    spec: MermaidBlockSpec,
    style: MarkdownStyle,
    isStreamingOpen: Boolean,
    modifier: Modifier = Modifier,
) {
    var showSource by rememberSaveable(spec.code) { mutableStateOf(false) }
    var showFullscreen by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_400L)
            copied = false
        }
    }

    val kindLabel = spec.kind.displayLabel()
    val cardTitle = spec.title ?: kindLabel
    val codeAlpha = resolveChatSurfaceAlpha(
        LocalAppearanceSettings.current.chatBackground,
        ChatSurfaceRole.CONTENT,
    )
    val cardBg = if (codeAlpha >= 0.999f) style.codeBackground else style.codeBackground.copy(alpha = codeAlpha)
    val headerBg = if (codeAlpha >= 0.999f) {
        style.codeHeaderBackground
    } else {
        style.codeHeaderBackground.copy(alpha = style.codeHeaderBackground.alpha * codeAlpha)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleSurface(color = cardBg, cornerRadius = 14.dp)
            .squircleBorder(width = 0.5.dp, color = style.subtleBorderColor, cornerRadius = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .background(headerBg)
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.MindMap),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = MiuixTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = cardTitle,
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = style.strongColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "MERMAID",
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontFamily = EtaMonospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = style.secondaryColor,
                modifier = Modifier.padding(end = 4.dp),
            )
            IconButton(
                onClick = { showSource = !showSource },
                minWidth = 32.dp,
                minHeight = 32.dp,
            ) {
                Icon(
                    imageVector = if (showSource) rememberSymbolVector(MiuixIcons.Symbol.MindMap) else rememberSymbolVector(MiuixIcons.Symbol.HtmlViewer),
                    contentDescription = stringResource(
                        if (showSource) R.string.rich_mermaid_view_diagram else R.string.rich_mermaid_view_source,
                    ),
                    modifier = Modifier.size(15.dp),
                    tint = style.secondaryColor,
                )
            }
            IconButton(
                onClick = {
                    @Suppress("DEPRECATION")
                    clipboard.setText(AnnotatedString(spec.code))
                    copied = true
                },
                minWidth = 32.dp,
                minHeight = 32.dp,
            ) {
                Icon(
                    imageVector = if (copied) rememberSymbolVector(MiuixIcons.Symbol.Ok) else rememberSymbolVector(MiuixIcons.Symbol.Copy),
                    contentDescription = stringResource(if (copied) R.string.copy_copied else R.string.copy_code),
                    modifier = Modifier.size(14.dp),
                    tint = if (copied) MiuixTheme.colorScheme.primary else style.secondaryColor,
                )
            }
            if (!isStreamingOpen && spec.code.isNotBlank()) {
                IconButton(
                    onClick = { showFullscreen = true },
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                ) {
                    Icon(
                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.FitToScreen),
                        contentDescription = stringResource(R.string.rich_mermaid_open_fullscreen),
                        modifier = Modifier.size(14.dp),
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(style.subtleBorderColor),
        )

        if (showSource) {
            val codePalette = rememberCodeHighlightPalette(style.isDark)
            val highlighted = remember(spec.code, codePalette) {
                CodeSyntaxHighlighter.highlight(spec.code, "mermaid", codePalette)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                Text(
                    text = highlighted,
                    style = style.code,
                    softWrap = true,
                )
            }
        } else {
            // —— COUI 下「闪动」的根因不是撕裂，而是渲染表面每帧重绘 ——
            // 聊天流整体套了 Modifier.layerBackdrop(...)，被捕获进图形层；贴在里面的 WebView
            // 自带渲染表面，每帧失效都会让整层重新捕获一次，肉眼就是持续闪。
            // 做法：WebView 只当一次性离屏渲染器 —— JS 渲染完成回调 → 抓成 Bitmap →
            // 立刻把 AndroidView 从组合里摘掉（连 View 一起销毁），画面只剩一张静态位图。
            // 流式生成期间不渲染 WebView：代码每来一版就重建一次渲染器，画面必然狂闪。
            // 等这一轮说完、代码定型后再渲染一次并截图定格。
            if (!isStreamingOpen) {
            val backgroundArgb = if (style.isDark) {
                AndroidColor.parseColor("#121212")
            } else {
                AndroidColor.WHITE
            }
            var snapshot by remember(spec.code, style.isDark) { mutableStateOf<Bitmap?>(null) }
            // 看门狗：4.2 秒还抓不到就摘掉渲染器——宁可这张卡没有图，也不能一直闪
            var gaveUp by remember(spec.code, style.isDark) { mutableStateOf(false) }
            LaunchedEffect(spec.code, style.isDark) {
                delay(4_200L)
                if (snapshot == null) gaveUp = true
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (snapshot == null && gaveUp) 0.dp else 220.dp),
            ) {
                snapshot?.let { bitmap ->
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = cardTitle,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
                if (snapshot == null && !gaveUp) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            WebView(context).apply {
                                fun captureAt(waits: List<Long>) {
                                    waits.forEach { wait ->
                                        postDelayed({
                                            if (snapshot == null) {
                                                captureWebView(this, backgroundArgb)?.let { snapshot = it }
                                            }
                                        }, wait)
                                    }
                                }
                                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                setBackgroundColor(backgroundArgb)
                                settings.apply {
                                    javaScriptEnabled = true
                                    allowFileAccess = true
                                    @Suppress("DEPRECATION")
                                    allowFileAccessFromFileURLs = true
                                    blockNetworkLoads = true
                                    loadsImagesAutomatically = false
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                }
                                val self = this
                                addJavascriptInterface(
                                    object {
                                        @android.webkit.JavascriptInterface
                                        fun onRendered(ok: Boolean) {
                                            self.post { captureAt(listOf(60L, 220L, 600L, 1_400L)) }
                                        }
                                    },
                                    "EtaMermaidHost",
                                )
                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): WebResourceResponse? {
                                        val url = request?.url?.toString().orEmpty()
                                        if (url.startsWith("file:///android_asset/mermaid/")) return null
                                        return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        view?.evaluateJavascript(
                                            "window.renderMermaid(${JSONObject.quote(spec.code)}, ${style.isDark})",
                                            null,
                                        )
                                        // 兜底：万一 JS 桥没回调（渲染报错等），自己按时间点再抓几次
                                        val target = view ?: return
                                        listOf(500L, 1_100L, 2_000L, 3_200L).forEach { wait ->
                                            target.postDelayed({
                                                if (snapshot == null) {
                                                    captureWebView(target, backgroundArgb)?.let { snapshot = it }
                                                }
                                            }, wait)
                                        }
                                    }
                                }
                                loadUrl("file:///android_asset/mermaid/mermaid_preview.html")
                            }
                        },
                    )
                }
            }
            }
            val previewRows = remember(spec.code) {
                spec.code.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("%%") }
                    .take(4)
                    .toList()
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (isStreamingOpen) {
                            stringResource(R.string.rich_mermaid_streaming)
                        } else {
                            stringResource(R.string.rich_mermaid_summary, kindLabel, spec.nodeCountHint)
                        },
                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.5.sp),
                        color = style.secondaryColor,
                    )
                    if (!isStreamingOpen && spec.code.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = if (style.isDark) 0.16f else 0.10f))
                                .border(
                                    width = 0.5.dp,
                                    color = MiuixTheme.colorScheme.primary.copy(alpha = 0.28f),
                                    shape = CircleShape,
                                )
                                .clickable { showFullscreen = true }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = rememberSymbolVector(MiuixIcons.Symbol.FitToScreen),
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MiuixTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.rich_mermaid_render_button),
                                style = MiuixTheme.textStyles.footnote2.copy(
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                if (previewRows.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(style.quoteBackground)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        previewRows.forEach { line ->
                            Text(
                                text = line,
                                style = style.code.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
                                color = style.secondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFullscreen) {
        MermaidFullscreenDialog(
            spec = spec,
            isDark = style.isDark,
            onDismiss = { showFullscreen = false },
        )
    }
}

/** 把 WebView 当前内容抓成位图；抽样 9 点确认不是空白帧，空白返回 null 交给下一次重试。 */
private fun captureWebView(view: WebView, backgroundArgb: Int): Bitmap? {
    val width = view.width
    val height = view.height
    if (width <= 0 || height <= 0) return null
    return runCatching {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(backgroundArgb)
        view.draw(canvas)
        // 12x12 网格抽样：mermaid 的节点/连线一定落在其中若干点；太少说明还是空白帧
        var colored = 0
        for (i in 1..12) {
            for (j in 1..12) {
                val px = (width * i / 13f).toInt().coerceIn(0, width - 1)
                val py = (height * j / 13f).toInt().coerceIn(0, height - 1)
                if (bitmap.getPixel(px, py) != backgroundArgb) colored++
            }
        }
        if (colored < 6) {
            bitmap.recycle()
            null
        } else {
            bitmap
        }
    }.getOrNull()
}
