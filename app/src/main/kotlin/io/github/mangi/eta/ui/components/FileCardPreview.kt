package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.chat.shell.ChatSurfaceRole
import io.github.mangi.eta.ui.components.chat.shell.resolveChatSurfaceAlpha

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Show

/**
 * 消息里文件卡片的类型分组。
 *
 * 移植自 Nexo `NexoFilePreview.DocumentCardKind`：PDF 走内置 PdfRenderer，
 * Office 三件套不解析（交给 WPS / 系统应用），其余按 MIME 做有界只读预览。
 */
internal enum class FileCardKind(val badge: String, val typeLabel: String, val accentHex: Long) {
    PDF("PDF", "PDF 文档", 0xFFD9383A),
    WORD("DOC", "Word / WPS 文档", 0xFF2B6CB0),
    EXCEL("XLS", "Excel / ET 表格", 0xFF2F855A),
    PPT("PPT", "PPT / DPS 演示文稿", 0xFFD97706),
    GENERIC("FILE", "文件", 0xFF64748B),
}

internal fun classifyFileCardKind(mime: String, fileName: String): FileCardKind {
    val ext = fileName.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase(Locale.ROOT)
    val m = mime.substringBefore(';').trim().lowercase(Locale.ROOT)
    return when {
        ext == "pdf" || m == "application/pdf" -> FileCardKind.PDF
        ext in setOf("doc", "docx", "wps", "odt", "rtf") ||
            m in setOf(
                "application/msword",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-works",
                "application/rtf",
                "application/vnd.oasis.opendocument.text",
            ) -> FileCardKind.WORD
        ext in setOf("xls", "xlsx", "et", "ods") ||
            m in setOf(
                "application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.oasis.opendocument.spreadsheet",
            ) -> FileCardKind.EXCEL
        ext in setOf("ppt", "pptx", "dps", "odp") ||
            m in setOf(
                "application/vnd.ms-powerpoint",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.oasis.opendocument.presentation",
            ) -> FileCardKind.PPT
        else -> FileCardKind.GENERIC
    }
}

internal fun isOfficeFileCardKind(kind: FileCardKind): Boolean =
    kind == FileCardKind.WORD || kind == FileCardKind.EXCEL || kind == FileCardKind.PPT

private fun extensionBadge(kind: FileCardKind, fileName: String): String {
    val ext = fileName.substringBefore('?').substringBefore('#').substringAfterLast('.', "").uppercase(Locale.ROOT)
    return if (ext.length in 2..4 && ext.all(Char::isLetterOrDigit)) ext else kind.badge
}

/** 从 MIME 猜一个能给系统打开用的类型。 */
internal fun guessMime(fileName: String, fallback: String = "application/octet-stream"): String {
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val byExt = when (ext) {
        "pdf" -> "application/pdf"
        "txt", "log", "md" -> "text/plain"
        "json" -> "application/json"
        "csv" -> "text/csv"
        "xml" -> "application/xml"
        "html", "htm" -> "text/html"
        "zip" -> "application/zip"
        "apk" -> "application/vnd.android.package-archive"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        else -> null
    }
    return byExt ?: fallback
}

/**
 * 文件卡片：类型徽章 + 文件名 + 类型/大小 + 操作行（预览 / 打开 / 保存 / 分享）。
 *
 * `allowPreview=false` 时不出现预览键；`compact=true` 只画操作行（用于并排的紧凑场景）。
 */
@Composable
internal fun FileCard(
    source: FileAttachmentSource,
    modifier: Modifier = Modifier,
    allowPreview: Boolean = true,
    compact: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showPreview by remember(source.label) { mutableStateOf(false) }
    var busy by remember(source.label) { mutableStateOf(false) }
    val kind = remember(source.mime, source.label) { classifyFileCardKind(source.mime, source.label) }
    val isOffice = isOfficeFileCardKind(kind)
    val isPdf = kind == FileCardKind.PDF
    val badge = remember(kind, source.label) { extensionBadge(kind, source.label) }
    val accent = Color(kind.accentHex)
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)

    val save = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(source.mime),
    ) { destination ->
        if (destination != null) {
            scope.launch {
                busy = true
                try {
                    source.export(context, destination)
                    Toast.makeText(context, "文件已保存", Toast.LENGTH_SHORT).show()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Toast.makeText(context, "保存失败，原文件未删除", Toast.LENGTH_SHORT).show()
                } finally {
                    busy = false
                }
            }
        }
    }

    fun launchExternal(share: Boolean) {
        scope.launch {
            busy = true
            try {
                source.launch(context, share = share)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    if (share) "无法分享文件" else "没有可打开此文件的应用，请选择保存",
                    Toast.LENGTH_LONG,
                ).show()
            } finally {
                busy = false
            }
        }
    }

    val contentAlpha = resolveChatSurfaceAlpha(
        LocalAppearanceSettings.current.chatBackground,
        ChatSurfaceRole.CONTENT,
    )
    val fileCardBgAlpha = if (contentAlpha >= 0.999f) 0.72f else contentAlpha
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (compact) {
                    Modifier.padding(vertical = 2.dp)
                } else {
                    Modifier
                        .clip(shape)
                        .background(colors.surfaceContainer.copy(alpha = fileCardBgAlpha))
                        .border(0.5.dp, colors.outline.copy(alpha = 0.32f), shape)
                        .padding(12.dp)
                },
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!compact) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .border(0.5.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (kind == FileCardKind.GENERIC) {
                        Icon(rememberSymbolVector(MiuixIcons.Symbol.File), null, Modifier.size(20.dp), tint = colors.primary)
                    } else {
                        Text(
                            text = badge,
                            style = MiuixTheme.textStyles.footnote2.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = accent,
                            maxLines = 1,
                        )
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = source.label,
                        style = MiuixTheme.textStyles.body2,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val detail = buildString {
                        append(if (kind == FileCardKind.GENERIC) source.mime else kind.typeLabel)
                        source.byteCount?.let { append(" · ").append(formatFileSize(it)) }
                    }
                    Text(
                        text = detail,
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                isOffice -> {
                    FileCardPill("用 WPS / 系统应用打开", icon = rememberSymbolVector(MiuixIcons.Symbol.Share), enabled = !busy, selected = true) {
                        launchExternal(false)
                    }
                    FileCardPill(if (busy) "处理中" else "保存", icon = rememberSymbolVector(MiuixIcons.Symbol.Download), iconOnly = true, enabled = !busy) {
                        save.launch(safeFileName(source.label))
                    }
                }
                isPdf -> {
                    if (allowPreview) {
                        FileCardPill("预览 PDF", icon = rememberSymbolVector(MiuixIcons.Symbol.Show), selected = true) { showPreview = true }
                    }
                    FileCardPill("打开", icon = rememberSymbolVector(MiuixIcons.Symbol.Share), enabled = !busy) { launchExternal(false) }
                    FileCardPill(if (busy) "处理中" else "保存", icon = rememberSymbolVector(MiuixIcons.Symbol.Download), iconOnly = true, enabled = !busy) {
                        save.launch(safeFileName(source.label))
                    }
                }
                else -> {
                    if (allowPreview) {
                        FileCardPill("预览", icon = rememberSymbolVector(MiuixIcons.Symbol.Show)) { showPreview = true }
                    }
                    FileCardPill("打开", icon = rememberSymbolVector(MiuixIcons.Symbol.Share), enabled = !busy) { launchExternal(false) }
                    FileCardPill(if (busy) "处理中" else "保存", icon = rememberSymbolVector(MiuixIcons.Symbol.Download), enabled = !busy) {
                        save.launch(safeFileName(source.label))
                    }
                }
            }
        }
    }

    if (showPreview) FilePreviewDialog(source) { showPreview = false }
}

/** 卡片上的小操作键：极浅底 + 0.5dp 描边，选中态用主色淡底。 */
@Composable
internal fun FileCardPill(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconOnly: Boolean = false,
    enabled: Boolean = true,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(50)
    val pillAlpha = resolveChatSurfaceAlpha(
        LocalAppearanceSettings.current.chatBackground,
        ChatSurfaceRole.CONTROL,
    )
    val pillSurface = if (pillAlpha >= 0.999f) colors.surface else colors.surface.copy(alpha = pillAlpha)
    val content = if (selected) colors.primary else colors.onSurface.copy(alpha = if (enabled) 0.82f else 0.34f)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) colors.primary.copy(alpha = 0.12f) else pillSurface)
            .border(0.5.dp, if (selected) colors.primary.copy(alpha = 0.30f) else colors.outline.copy(alpha = 0.32f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (iconOnly) 8.dp else 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = text, modifier = Modifier.size(14.dp), tint = content)
        }
        if (!iconOnly) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote2,
                color = content,
                maxLines = 1,
            )
        }
    }
}

private sealed interface FilePreviewContent {
    data class TextPage(val text: String, val more: Boolean) : FilePreviewContent
    data class Csv(val rows: List<List<String>>, val limited: Boolean) : FilePreviewContent
    data class Json(val root: JsonElement) : FilePreviewContent
    data class Archive(val entries: List<String>, val limited: Boolean) : FilePreviewContent
    data class Bytes(val text: String) : FilePreviewContent
    data class Failure(val text: String) : FilePreviewContent
}

/** 有界只读预览：PDF 走原生渲染，其余按类型上限读取，绝不整文件载入。 */
@Composable
internal fun FilePreviewDialog(source: FileAttachmentSource, dismiss: () -> Unit) {
    if (classifyFileCardKind(source.mime, source.label) == FileCardKind.PDF) {
        PdfNativePreview(source, dismiss)
        return
    }
    val context = LocalContext.current
    var page by remember(source.label) { mutableIntStateOf(0) }
    val content by produceState<FilePreviewContent?>(null, source.label, page) {
        value = null
        value = withContext(Dispatchers.IO) {
            try {
                readFilePreview(context, source, page)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                FilePreviewContent.Failure(failure.message ?: "文件预览不可用，仍可保存或外部打开")
            }
        }
    }
    EtaWindowDialog(show = true, title = source.label, onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
            when (val preview = content) {
                null -> Text("正在读取有界预览", Modifier.padding(12.dp))
                is FilePreviewContent.Csv -> {
                    Text(
                        "CSV 只读预览 · ${preview.rows.size} 行${if (preview.limited) "，达到预览限额" else ""}",
                        style = MiuixTheme.textStyles.footnote2,
                    )
                    val columns = preview.rows.maxOfOrNull { it.size } ?: 1
                    Box(Modifier.fillMaxWidth().height(420.dp).horizontalScroll(rememberScrollState())) {
                        LazyColumn(Modifier.width((columns.coerceAtMost(128) * 148).dp)) {
                            items(count = preview.rows.size, key = { row -> "csv_row_$row" }) { row ->
                                Row {
                                    repeat(columns.coerceAtMost(128)) { column ->
                                        SelectionContainer {
                                            Text(
                                                text = preview.rows[row].getOrNull(column).orEmpty(),
                                                modifier = Modifier
                                                    .width(148.dp)
                                                    .background(
                                                        if (row % 2 == 0) MiuixTheme.colorScheme.surfaceContainer
                                                        else MiuixTheme.colorScheme.surface,
                                                    )
                                                    .padding(8.dp),
                                                style = MiuixTheme.textStyles.footnote1,
                                                maxLines = 6,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                is FilePreviewContent.Json -> LazyColumn(Modifier.fillMaxWidth().height(440.dp)) {
                    item(key = "json_root") { JsonBranch("根", preview.root, 0) }
                }
                is FilePreviewContent.Archive -> {
                    Text(
                        "ZIP 只读目录；不会解压或执行${if (preview.limited) " · 目录已截断" else ""}",
                        style = MiuixTheme.textStyles.footnote2,
                    )
                    LazyColumn(Modifier.fillMaxWidth().height(420.dp)) {
                        itemsIndexed(preview.entries, key = { index, entry -> "zip_${index}_$entry" }) { _, entry ->
                            SelectionContainer {
                                Text(entry, Modifier.padding(6.dp), style = MiuixTheme.textStyles.footnote1)
                            }
                        }
                    }
                }
                is FilePreviewContent.TextPage -> {
                    SelectionContainer {
                        Text(
                            text = preview.text,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp),
                            style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FileCardPill("上一页", enabled = page > 0) { page-- }
                        Text("第 ${page + 1} 页", style = MiuixTheme.textStyles.footnote2)
                        FileCardPill("下一页", enabled = preview.more && page < 127) { page++ }
                    }
                }
                is FilePreviewContent.Bytes -> SelectionContainer {
                    Text(
                        text = preview.text,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(8.dp),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFamily = FontFamily.Monospace),
                    )
                }
                is FilePreviewContent.Failure -> Text(
                    text = preview.text,
                    modifier = Modifier.padding(12.dp),
                    style = MiuixTheme.textStyles.footnote1,
                )
            }
            FileCardPill("关闭", icon = rememberSymbolVector(MiuixIcons.Symbol.Close1)) { dismiss() }
        }
    }
}

@Composable
private fun JsonBranch(label: String, element: JsonElement, depth: Int) {
    var expanded by remember(element, label) { mutableStateOf(depth == 0) }
    var visibleChildren by remember(element, label) { mutableIntStateOf(50) }
    val children = when (element) {
        is JsonObject -> element.entries.map { it.key to it.value }
        is JsonArray -> element.mapIndexed { index, value -> "[$index]" to value }
        else -> emptyList()
    }
    Column(Modifier.padding(start = if (depth > 0) 12.dp else 0.dp)) {
        if (children.isNotEmpty() && depth < 24) {
            Text(
                text = "${if (expanded) "▾" else "▸"} $label · ${children.size} 项",
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 6.dp),
                style = MiuixTheme.textStyles.footnote1,
            )
            if (expanded) {
                children.take(visibleChildren).forEach { (childLabel, value) ->
                    key(childLabel) { JsonBranch(childLabel, value, depth + 1) }
                }
                if (visibleChildren < children.size) {
                    FileCardPill("再显示 50 项", enabled = visibleChildren < 1000) {
                        visibleChildren = (visibleChildren + 50).coerceAtMost(1000)
                    }
                }
            }
        } else {
            SelectionContainer {
                Text(
                    text = "$label: ${element.toString().take(4000)}",
                    modifier = Modifier.padding(vertical = 4.dp),
                    style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }
}

private suspend fun readFilePreview(
    context: Context,
    source: FileAttachmentSource,
    page: Int,
): FilePreviewContent {
    if (classifyFileCardKind(source.mime, source.label) == FileCardKind.PDF) {
        return FilePreviewContent.Failure("请使用内置 PDF 预览或外部应用打开")
    }
    if (source.mime == "application/zip") return zipDirectory(context, source)
    if (source.mime == "text/csv" || source.mime == "text/tab-separated-values") {
        val bytes = source.input(context).use { it.readNBytes(2 * 1024 * 1024 + 1) }
        val truncated = bytes.size > 2 * 1024 * 1024
        val text = bytes.take(2 * 1024 * 1024).toByteArray().toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val rows = parseCsv(text, if (source.mime == "text/tab-separated-values") '\t' else ',')
        return FilePreviewContent.Csv(rows, truncated || rows.size >= 10_000)
    }
    if (source.mime == "application/json" || source.mime.endsWith("+json")) {
        val bytes = source.input(context).use { it.readNBytes(512 * 1024 + 1) }
        if (bytes.size <= 512 * 1024) {
            val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
            // 先做深度预算，避免恶意嵌套把递归解析栈打爆。
            require(jsonDepthWithinBudget(text)) { "JSON 嵌套超过 64 层，可保存原文件或用文本查看" }
            return FilePreviewContent.Json(Json.parseToJsonElement(text))
        }
    }
    val textType = source.mime.startsWith("text/") ||
        source.mime in setOf("application/json", "application/xml", "application/javascript") ||
        source.mime.endsWith("+json")
    source.input(context).use { input ->
        var remaining = page.toLong() * TEXT_PAGE_BYTES
        while (remaining > 0) {
            currentCoroutineContext().ensureActive()
            val skipped = input.skip(remaining)
            if (skipped > 0) remaining -= skipped else if (input.read() >= 0) remaining-- else break
        }
        val bytes = input.readNBytes(TEXT_PAGE_BYTES + 1)
        val body = bytes.take(TEXT_PAGE_BYTES).toByteArray()
        val looksText = body.none { it == 0.toByte() } && body.count { (it.toInt() and 255) < 9 } <= body.size / 50
        if (textType || looksText) {
            return FilePreviewContent.TextPage(body.toString(Charsets.UTF_8), bytes.size > TEXT_PAGE_BYTES)
        }
        val head = body.take(4096)
        val dump = head.chunked(16).mapIndexed { index, row ->
            "%08x  ".format(index * 16) +
                row.joinToString(" ") { "%02x".format(it.toInt() and 255) } +
                "  " + row.map { if ((it.toInt() and 255) in 32..126) it.toInt().toChar() else '.' }.joinToString("")
        }.joinToString("\n")
        return FilePreviewContent.Bytes("前 ${head.size} 字节 · ${source.mime}\n$dump")
    }
}

private suspend fun zipDirectory(context: Context, source: FileAttachmentSource): FilePreviewContent.Archive {
    // 只读中央目录，不解压任何条目：ZIP 炸弹不会在这里炸。
    val temporary = File.createTempFile("eta-directory-", ".zip", context.cacheDir)
    try {
        source.input(context).use { input ->
            temporary.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var count = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    count += read
                    require(count <= 32L * 1024 * 1024) { "ZIP 目录预览上限为 32 MiB；可外部打开或保存" }
                    output.write(buffer, 0, read)
                }
            }
        }
        return ZipFile(temporary).use { archive ->
            val entries = archive.entries()
            val result = ArrayList<String>()
            var total = 0L
            var limited = false
            while (entries.hasMoreElements()) {
                currentCoroutineContext().ensureActive()
                if (result.size >= 1000) {
                    limited = true
                    break
                }
                val entry = entries.nextElement()
                total += entry.size.coerceAtLeast(0)
                if (total > 256L * 1024 * 1024) {
                    limited = true
                    break
                }
                val name = entry.name.take(512).replace(Regex("[\\p{Cntrl}]"), "_")
                result += name + if (entry.isDirectory) "/" else " · ${formatFileSize(entry.size.coerceAtLeast(0))}"
            }
            FilePreviewContent.Archive(result, limited)
        }
    } finally {
        temporary.delete()
    }
}

/** RFC 4180：支持引号包裹、转义引号、内嵌换行与 CRLF，并有行/列上限。 */
private fun parseCsv(text: String, separator: Char): List<List<String>> {
    val rows = ArrayList<List<String>>()
    val row = ArrayList<String>()
    val field = StringBuilder()
    var quoted = false
    var i = 0
    fun cell() {
        if (row.size < 128) row += field.toString()
        field.setLength(0)
    }
    fun endRow() {
        cell()
        rows += row.toList()
        row.clear()
    }
    while (i < text.length && rows.size < 10_000) {
        val c = text[i]
        if (c == '"') {
            if (quoted && text.getOrNull(i + 1) == '"') {
                if (field.length < 4096) field.append('"')
                i++
            } else if (quoted || field.isEmpty()) {
                quoted = !quoted
            } else if (field.length < 4096) {
                field.append(c)
            }
        } else if (!quoted && c == separator) {
            cell()
        } else if (!quoted && (c == '\n' || c == '\r')) {
            if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
            endRow()
        } else if (field.length < 4096) {
            field.append(c)
        }
        i++
    }
    if ((row.isNotEmpty() || field.isNotEmpty()) && rows.size < 10_000) endRow()
    return rows
}

private fun jsonDepthWithinBudget(text: String): Boolean {
    var depth = 0
    var quoted = false
    var escaped = false
    for (c in text) {
        if (quoted) {
            if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
        } else {
            when (c) {
                '"' -> quoted = true
                '{', '[' -> {
                    depth++
                    if (depth > 64) return false
                }
                '}', ']' -> depth--
            }
        }
    }
    return true
}

private const val TEXT_PAGE_BYTES = 16 * 1024
private const val MAX_PDF_PREVIEW_BYTES = 64L * 1024 * 1024

private class PdfSession(
    val file: File,
    val pfd: ParcelFileDescriptor,
    val renderer: PdfRenderer,
    val pageCount: Int,
) {
    fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
        runCatching { file.delete() }
    }
}

/** PDF 原生预览：PdfRenderer 逐页渲染成位图，支持翻页与 0.5x–3x 缩放。 */
@Composable
private fun PdfNativePreview(source: FileAttachmentSource, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember(source.label) { mutableIntStateOf(0) }
    var zoom by remember(source.label) { mutableFloatStateOf(1f) }
    var session by remember(source.label) { mutableStateOf<PdfSession?>(null) }
    var error by remember(source.label) { mutableStateOf<String?>(null) }
    var loading by remember(source.label) { mutableStateOf(true) }
    var bitmap by remember(source.label) { mutableStateOf<Bitmap?>(null) }

    DisposableEffect(source.label) {
        val job = scope.launch {
            loading = true
            error = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val temp = File.createTempFile("eta-pdf-", ".pdf", context.cacheDir)
                    try {
                        source.input(context).use { input ->
                            temp.outputStream().use { out ->
                                val buffer = ByteArray(64 * 1024)
                                var total = 0L
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    total += read
                                    require(total <= MAX_PDF_PREVIEW_BYTES) { "PDF 超过 64 MiB，请用外部应用打开" }
                                    out.write(buffer, 0, read)
                                }
                            }
                        }
                        val pfd = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
                        val renderer = PdfRenderer(pfd)
                        val count = renderer.pageCount
                        require(count > 0) { "PDF 没有可显示的页面" }
                        PdfSession(temp, pfd, renderer, count)
                    } catch (failure: Throwable) {
                        temp.delete()
                        throw failure
                    }
                }
            }
            result.onSuccess { session = it }.onFailure { failure ->
                if (failure is CancellationException) throw failure
                error = when (failure) {
                    is SecurityException -> "该 PDF 受密码保护，请用 WPS 或系统 PDF 应用打开"
                    else -> failure.message ?: "无法预览此 PDF，请用外部应用打开"
                }
                loading = false
            }
        }
        onDispose {
            job.cancel()
            session?.close()
            session = null
        }
    }

    // 页或缩放变化时重渲染；位图只保留一张，及时回收避免大页吃内存。
    DisposableEffect(session, page, zoom) {
        val current = session
        if (current == null) {
            loading = false
            onDispose { }
        } else {
            val job = scope.launch {
                loading = true
                val rendered = withContext(Dispatchers.IO) {
                    runCatching {
                        val index = page.coerceIn(0, current.pageCount - 1)
                        current.renderer.openPage(index).use { pdfPage ->
                            val width = (pdfPage.width * zoom).toInt().coerceIn(320, 2400)
                            val height = (pdfPage.height * (width.toFloat() / pdfPage.width)).toInt().coerceAtLeast(1)
                            val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            Canvas(output).drawColor(AndroidColor.WHITE)
                            pdfPage.render(output, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            output
                        }
                    }
                }
                rendered.onSuccess {
                    bitmap?.recycle()
                    bitmap = it
                    loading = false
                }.onFailure { failure ->
                    if (failure is CancellationException) throw failure
                    error = failure.message ?: "渲染失败"
                    loading = false
                }
            }
            onDispose { job.cancel() }
        }
    }

    EtaWindowDialog(show = true, title = source.label, onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                error != null -> Text(error.orEmpty(), Modifier.padding(12.dp), style = MiuixTheme.textStyles.footnote1)
                loading && bitmap == null -> Text("正在渲染 PDF", Modifier.padding(12.dp))
                else -> bitmap?.let { image ->
                    Box(
                        Modifier.fillMaxWidth().height(460.dp).verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Image(
                            bitmap = image.asImageBitmap(),
                            contentDescription = "PDF 第 ${page + 1} 页",
                            modifier = Modifier.pointerInput(image) {
                                detectTapGestures(onDoubleTap = {
                                    zoom = if (zoom >= 2f) 1f else (zoom * 1.5f).coerceAtMost(3f)
                                })
                            },
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FileCardPill("上一页", icon = rememberSymbolVector(MiuixIcons.Symbol.ChevronBackward), enabled = page > 0) { page-- }
                Text(
                    text = "第 ${page + 1} / ${session?.pageCount ?: 1} 页 · ${(zoom * 100).toInt()}%",
                    style = MiuixTheme.textStyles.footnote2,
                )
                FileCardPill("下一页", icon = rememberSymbolVector(MiuixIcons.Symbol.ChevronForward), enabled = page < ((session?.pageCount ?: 1) - 1)) { page++ }
                FileCardPill("放大", icon = rememberSymbolVector(MiuixIcons.Symbol.Add), iconOnly = true) {
                    zoom = (zoom * 1.25f).coerceAtMost(3f)
                }
                FileCardPill("缩小", icon = null, iconOnly = false, enabled = zoom > 0.6f) {
                    zoom = (zoom / 1.25f).coerceAtLeast(0.5f)
                }
            }
            FileCardPill("关闭", icon = rememberSymbolVector(MiuixIcons.Symbol.Close1), onClick = onDismiss)
        }
    }
}
