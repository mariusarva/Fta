package io.github.mangi.eta.agent.knowledge

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONObject
import org.jsoup.Jsoup
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** 知识库 v2 导入器（移植/精简自 Nexo KnowledgeDocumentConverter）：TXT/MD/HTML/DOCX/网页。 */
internal object KnowledgeImporter {

    data class ImportResult(val ok: Boolean, val id: String = "", val title: String = "", val chars: Int = 0, val error: String = "")

    fun importText(context: Context, title: String, content: String): ImportResult {
        val cleanTitle = title.trim().ifBlank { "未命名资料" }
        if (content.isBlank()) return ImportResult(false, error = "内容为空")
        val res = KnowledgeBase.ingest(context, cleanTitle, content)
        val id = res.optString("id")
        return ImportResult(true, id = id, title = cleanTitle, chars = content.length)
    }

    fun importUri(context: Context, uri: Uri): ImportResult = runCatching {
        val name = displayName(context, uri) ?: "导入资料"
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return ImportResult(false, error = "无法读取文件")
        if (bytes.isEmpty()) return ImportResult(false, error = "文件为空")
        val lower = name.lowercase()
        val asText = runCatching { String(bytes, Charsets.UTF_8) }.getOrDefault("")
        val trimmed = asText.trimStart()
        when {
            trimmed.startsWith("{") && trimmed.contains("\"eta-kb-bundle\"") -> {
                val bundle = runCatching { JSONObject(trimmed) }.getOrNull()
                if (bundle == null || bundle.optString("format") != "eta-kb-bundle") {
                    ImportResult(false, error = "不是有效的知识库备份包")
                } else {
                    val n = KnowledgeBase.importBundle(context, bundle)
                    if (n == 0) ImportResult(false, error = "备份包里没有可导入的文档")
                    else ImportResult(true, title = "知识库备份包（$n 篇）", chars = 0)
                }
            }
            lower.endsWith(".docx") || mime.contains("wordprocessingml") -> {
                val md = parseDocx(bytes)
                if (md.isBlank()) ImportResult(false, error = "DOCX 未提取到文本") else importText(context, name.substringBeforeLast('.'), md)
            }
            lower.endsWith(".html") || lower.endsWith(".htm") || mime.contains("html") -> {
                val md = htmlToMarkdown(String(bytes, Charsets.UTF_8))
                importText(context, name.substringBeforeLast('.'), md)
            }
            lower.endsWith(".pdf") || mime == "application/pdf" -> ImportResult(false, error = "PDF 暂未支持（需 PDF 文本提取/OCR 运行时）")
            lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".markdown") || mime.startsWith("text/") -> {
                importText(context, name.substringBeforeLast('.'), String(bytes, Charsets.UTF_8))
            }
            else -> {
                // 未知二进制按 UTF-8 尝试文本
                val text = String(bytes, Charsets.UTF_8)
                if (text.count { it == '\uFFFD' } > text.length / 10) ImportResult(false, error = "不支持的文件类型：$name")
                else importText(context, name.substringBeforeLast('.'), text)
            }
        }
    }.getOrElse { ImportResult(false, error = it.message ?: "导入失败") }

    fun importUrl(context: Context, rawUrl: String): ImportResult = runCatching {
        val urlText = rawUrl.trim()
        if (!urlText.startsWith("http://") && !urlText.startsWith("https://")) return ImportResult(false, error = "URL 需以 http(s) 开头")
        val conn = (URL(urlText).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 Fta-KnowledgeImporter")
        }
        val code = conn.responseCode
        if (code !in 200..299) { conn.disconnect(); return ImportResult(false, error = "HTTP $code") }
        val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val doc = Jsoup.parse(html, urlText)
        doc.select("script,style,noscript,iframe,svg").remove()
        val title = doc.title().trim().ifBlank { urlText.substringAfterLast('/').ifBlank { "网页资料" } }
        val md = htmlToMarkdown(doc)
        if (md.isBlank()) ImportResult(false, error = "网页未提取到正文") else importText(context, title.take(120), md)
    }.getOrElse { ImportResult(false, error = it.message ?: "网页导入失败") }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment

    private fun htmlToMarkdown(html: String): String {
        val doc = Jsoup.parse(html)
        return htmlToMarkdown(doc)
    }

    private fun htmlToMarkdown(doc: org.jsoup.nodes.Document): String {
        val sb = StringBuilder()
        fun walk(node: org.jsoup.nodes.Element, level: Int) {
            node.children().forEach { child ->
                when (child.tagName().lowercase()) {
                    "h1", "h2", "h3", "h4", "h5", "h6" -> {
                        val lv = child.tagName().substring(1).toIntOrNull() ?: 1
                        val text = child.text().trim()
                        if (text.isNotEmpty()) sb.append("\n").append("#".repeat(lv)).append(" ").append(text).append("\n\n")
                    }
                    "p", "li", "blockquote", "pre" -> {
                        val text = if (child.tagName() == "pre") child.wholeText().trim() else child.text().trim()
                        if (text.isNotEmpty()) sb.append(text).append("\n\n")
                    }
                    "table" -> {
                        val rows = child.select("tr")
                        if (rows.isNotEmpty()) {
                            val headers = rows.firstOrNull()?.select("th,td")?.map { it.text().trim().replace("|", "\\|") }.orEmpty()
                            if (headers.isNotEmpty()) {
                                sb.append("\n| ").append(headers.joinToString(" | ")).append(" |\n")
                                sb.append("| ").append(headers.joinToString(" | ") { "---" }).append(" |\n")
                                rows.drop(1).forEach { row ->
                                    val cells = row.select("td,th").map { it.text().trim().replace("|", "\\|") }
                                    if (cells.isNotEmpty()) sb.append("| ").append(cells.joinToString(" | ")).append(" |\n")
                                }
                                sb.append("\n")
                            }
                        }
                    }
                    "ul", "ol", "div", "section", "article", "main", "body" -> walk(child, level)
                    else -> {
                        val text = child.text().trim()
                        if (text.isNotEmpty()) sb.append(text).append("\n\n")
                    }
                }
            }
        }
        val body = doc.body() ?: return ""
        walk(body, 0)
        return sb.toString().trim()
    }

    /** 解析 DOCX 的 word/document.xml：保留标题样式/段落换行/简单表格。 */
    private fun parseDocx(bytes: ByteArray): String {
        var xml: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val out = ByteArrayOutputStream()
                    zip.copyTo(out)
                    xml = out.toByteArray()
                    break
                }
                entry = zip.nextEntry
            }
        }
        val data = xml ?: return ""
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
            setInput(ByteArrayInputStream(data), "UTF-8")
        }
        val sb = StringBuilder()
        var inText = false
        var paragraph = StringBuilder()
        var headingLevel = 0
        var inTable = false
        var tableRows = mutableListOf<List<String>>()
        var rowCells = mutableListOf<String>()
        var cell = StringBuilder()
        var inCell = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "w:p" -> { paragraph = StringBuilder(); headingLevel = 0 }
                    "w:pStyle" -> {
                        val valAttr = parser.getAttributeValue(null, "w:val").orEmpty()
                        val lv = Regex("Heading(\\d)|标题(\\d)").find(valAttr)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toIntOrNull()
                        if (lv != null) headingLevel = lv.coerceIn(1, 6)
                    }
                    "w:t" -> inText = true
                    "w:tbl" -> { inTable = true; tableRows = mutableListOf() }
                    "w:tr" -> rowCells = mutableListOf()
                    "w:tc" -> { inCell = true; cell = StringBuilder() }
                }
                XmlPullParser.TEXT -> {
                    if (inText) {
                        paragraph.append(parser.text)
                        if (inCell) cell.append(parser.text)
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "w:t" -> inText = false
                    "w:p" -> {
                        val text = paragraph.toString().trim()
                        if (text.isNotEmpty()) {
                            if (headingLevel > 0) sb.append("#".repeat(headingLevel)).append(" ").append(text).append("\n\n")
                            else sb.append(text).append("\n\n")
                        }
                    }
                    "w:tc" -> { inCell = false; rowCells.add(cell.toString().trim().replace("|", "\\|")) }
                    "w:tr" -> if (rowCells.isNotEmpty()) tableRows.add(rowCells)
                    "w:tbl" -> {
                        inTable = false
                        if (tableRows.isNotEmpty()) {
                            val headers = tableRows.first()
                            sb.append("\n| ").append(headers.joinToString(" | ")).append(" |\n")
                            sb.append("| ").append(headers.joinToString(" | ") { "---" }).append(" |\n")
                            tableRows.drop(1).forEach { row ->
                                sb.append("| ").append(row.joinToString(" | ")).append(" |\n")
                            }
                            sb.append("\n")
                        }
                    }
                }
            }
            event = parser.next()
        }
        return sb.toString().trim()
    }
}
