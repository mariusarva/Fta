package io.github.mangi.eta.agent.knowledge

import android.content.Context
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * 轻量知识库：把资料存成文件，按关键词打分检索。
 *
 * 刻意不引入 embedding：那要额外调模型、加向量表和迁移，收益对「几十篇笔记」的量级不明显。
 * 这里用「词频 + 长度归一 + 位置加权」的朴素打分，中文按二元组切分，英文按词切分，
 * 对中文资料的实际命中率够用，而且零依赖、可解释。
 */
internal object KnowledgeBase {
    private const val DIR = "kb"
    private const val MAX_DOCS = 200
    private const val MAX_CONTENT = 200_000
    private const val SNIPPET_RADIUS = 120

    /** 单字兜底时忽略的高频虚词，否则「的/是/在」会把所有文档都拉进来。 */
    private val stopChars = "的了是在和有就不我你他她它这那什么怎么为与及等把被让给对从向于".toSet()

    data class Hit(val id: String, val title: String, val score: Double, val snippet: String)

    fun ingest(context: Context, title: String, content: String, id: String? = null): JSONObject {
        val docId = (id ?: title).let(::slug)
        val target = File(File(context.filesDir, DIR), "$docId.json")
        target.parentFile?.mkdirs()
        val now = System.currentTimeMillis()
        val doc = JSONObject()
            .put("id", docId)
            .put("title", title.take(200))
            .put("content", content.take(MAX_CONTENT))
            .put("sections", parseSections(content.take(MAX_CONTENT)))
            .put("tables", parseTables(content.take(MAX_CONTENT)))
            .put("updatedAt", now)
        runCatching { target.writeText(doc.toString(), Charsets.UTF_8) }
            .onFailure { AndroidAgentLogger.warn("KB write failed: type=${it.safeLogType()}") }
        prune(context)
        return JSONObject().put("ok", true).put("id", docId).put("chars", content.length)
    }

    /** 导出整库：把全部文档（含 sections/tables）打成一个可回灌的 JSON 备份包。 */
    fun exportBundle(context: Context): JSONObject {
        val all = docs(context)
        return JSONObject()
            .put("format", "eta-kb-bundle")
            .put("version", 1)
            .put("exportedAt", System.currentTimeMillis())
            .put("count", all.size)
            .put("docs", JSONArray().apply { all.forEach { put(it) } })
    }

    /** 导入备份包：按每篇 content 重算章节与微表，返回成功导入的篇数。 */
    fun importBundle(context: Context, bundle: JSONObject): Int {
        val arr = bundle.optJSONArray("docs") ?: return 0
        var n = 0
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            val title = d.optString("title").ifBlank { d.optString("id") }
            val content = d.optString("content")
            if (title.isBlank() || content.isBlank()) continue
            ingest(context, title, content, d.optString("id").takeIf { it.isNotBlank() })
            n++
        }
        return n
    }

    fun exists(context: Context, docId: String): Boolean =
        File(File(context.filesDir, DIR), "${slug(docId)}.json").isFile

    fun list(context: Context): List<Pair<String, String>> =
        docs(context).map { it.optString("id") to it.optString("title") }

    fun delete(context: Context, id: String): Boolean =
        File(File(context.filesDir, DIR), "${slug(id)}.json").delete()

    fun search(context: Context, query: String, limit: Int = 5): List<Hit> {
        val terms = tokenize(query)
        if (terms.isEmpty()) return emptyList()
        return docs(context).mapNotNull { doc ->
            val content = doc.optString("content")
            if (content.isBlank()) return@mapNotNull null
            var score = 0.0
            terms.forEach { term ->
                val hit = countOccurrences(content, term)
                score += hit * term.length
                // 中文近义/别名兜不住（「缺少」不会匹配「缺失」），退回单字降权兜底。
                if (hit == 0 && term.length >= 2 && term.any { it.code > 0x2E80 }) {
                    term.filterNot { it in stopChars }.forEach { ch ->
                        score += countOccurrences(content, ch.toString()) * 0.3
                    }
                }
            }
            if (score <= 0.0) return@mapNotNull null
            // 长度归一：避免长文档无脑霸榜
            score /= (1.0 + content.length / 2000.0)
            val snippet = snippetAround(content, terms.first())
            Hit(doc.optString("id"), doc.optString("title"), score, snippet)
        }.sortedByDescending { it.score }.take(limit.coerceIn(1, 20))
    }

    /** 读取文档的章节目录或指定章节正文；sectionRef 可为序号（0 起）或标题关键字。 */
    fun readSection(context: Context, docId: String, sectionRef: String = ""): JSONObject {
        val doc = loadDoc(context, docId) ?: return JSONObject().put("ok", false).put("error", "文档不存在：$docId")
        val sections = sectionsOf(doc)
        if (sectionRef.isBlank()) {
            return JSONObject().put("ok", true).put("id", docId)
                .put("title", doc.optString("title"))
                .put("count", sections.length())
                .put("sections", JSONArray().apply {
                    for (i in 0 until sections.length()) {
                        val sec = sections.optJSONObject(i) ?: continue
                        put(JSONObject().put("index", i)
                            .put("heading", sec.optString("heading"))
                            .put("level", sec.optInt("level"))
                            .put("chars", sec.optString("content").length))
                    }
                })
        }
        val ref = sectionRef.trim()
        val index = ref.toIntOrNull()?.takeIf { it in 0 until sections.length() }
            ?: (0 until sections.length()).firstOrNull { i ->
                val h = sections.optJSONObject(i)?.optString("heading").orEmpty()
                h.contains(ref, ignoreCase = true)
            }
            ?: return JSONObject().put("ok", false).put("error", "章节不存在：$ref")
        val sec = sections.optJSONObject(index) ?: return JSONObject().put("ok", false).put("error", "章节读取失败")
        return JSONObject().put("ok", true).put("id", docId)
            .put("title", doc.optString("title"))
            .put("index", index).put("count", sections.length())
            .put("heading", sec.optString("heading"))
            .put("content", sec.optString("content"))
    }

    /** 查询微表：tableRef 可为序号（0 起）、表 id 或标题关键字；query 为空返回前 limit 行。 */
    fun tableQuery(
        context: Context,
        docId: String,
        tableRef: String = "",
        query: String = "",
        limit: Int = 20,
    ): JSONObject {
        val doc = loadDoc(context, docId) ?: return JSONObject().put("ok", false).put("error", "文档不存在：$docId")
        val tables = tablesOf(doc)
        if (tables.length() == 0) return JSONObject().put("ok", false).put("error", "文档里没有表格")
        val index = resolveTableIndex(tables, tableRef)
            ?: return JSONObject().put("ok", false).put("error", "表格不存在：$tableRef")
        val table = tables.optJSONObject(index) ?: return JSONObject().put("ok", false).put("error", "表格读取失败")
        val headers = table.optJSONArray("headers") ?: JSONArray()
        val rows = table.optJSONArray("rows") ?: JSONArray()
        val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val matched = JSONArray()
        val cap = limit.coerceIn(1, 200)
        for (i in 0 until rows.length()) {
            val row = rows.optJSONArray(i) ?: continue
            val rowText = (0 until row.length()).joinToString(" ") { row.optString(it) }.lowercase()
            if (terms.isEmpty() || terms.all { rowText.contains(it) }) {
                matched.put(row)
                if (matched.length() >= cap) break
            }
        }
        return JSONObject().put("ok", true).put("id", docId)
            .put("tableIndex", index).put("tableId", table.optString("id"))
            .put("title", table.optString("title"))
            .put("headers", headers).put("rows", matched)
            .put("matched", matched.length()).put("totalRows", rows.length())
    }

    /** 新增/更新微表行；replace=true 覆盖整表行，否则追加。headers 仅在新建或提供时更新。 */
    fun tableUpsert(context: Context, docId: String, tableRef: String = "", headers: JSONArray?, rows: JSONArray, replace: Boolean): JSONObject {
        val file = File(File(context.filesDir, DIR), "${slug(docId)}.json")
        val doc = loadDoc(context, docId) ?: return JSONObject().put("ok", false).put("error", "文档不存在：$docId")
        val tables = tablesOf(doc)
        var index = if (tableRef.isBlank()) 0.takeIf { tables.length() > 0 } else resolveTableIndex(tables, tableRef)
        val table: JSONObject
        if (index == null) {
            table = JSONObject().put("id", "t${tables.length() + 1}")
                .put("title", tableRef.ifBlank { "表${tables.length() + 1}" })
                .put("headers", headers ?: JSONArray())
                .put("rows", JSONArray())
            tables.put(table)
            index = tables.length() - 1
        } else {
            table = tables.optJSONObject(index) ?: JSONObject()
            if (headers != null && headers.length() > 0) table.put("headers", headers)
        }
        val targetRows = if (replace) JSONArray() else table.optJSONArray("rows") ?: JSONArray()
        for (i in 0 until rows.length()) {
            val row = rows.opt(i)
            if (row is JSONArray) targetRows.put(row)
            else if (row is JSONObject) targetRows.put(row)
        }
        table.put("rows", targetRows)
        doc.put("tables", tables)
        doc.put("updatedAt", System.currentTimeMillis())
        runCatching { file.writeText(doc.toString(), Charsets.UTF_8) }
        return JSONObject().put("ok", true).put("id", docId)
            .put("tableIndex", index).put("tableId", table.optString("id"))
            .put("rows", targetRows.length())
    }

    /** 列出文档的微表摘要：[{index,id,title,headers,rows}]。 */
    fun listTables(context: Context, docId: String): JSONArray {
        val doc = loadDoc(context, docId) ?: return JSONArray()
        val tables = tablesOf(doc)
        return JSONArray().apply {
            for (i in 0 until tables.length()) {
                val t = tables.optJSONObject(i) ?: continue
                put(JSONObject().put("index", i).put("id", t.optString("id"))
                    .put("title", t.optString("title"))
                    .put("rows", t.optJSONArray("rows")?.length() ?: 0))
            }
        }
    }

    private fun loadDoc(context: Context, docId: String): JSONObject? {
        val file = File(File(context.filesDir, DIR), "${slug(docId)}.json")
        if (!file.isFile) return null
        return runCatching { JSONObject(file.readText(Charsets.UTF_8)) }.getOrNull()
    }

    private fun sectionsOf(doc: JSONObject): JSONArray {
        doc.optJSONArray("sections")?.let { if (it.length() > 0) return it }
        return parseSections(doc.optString("content"))
    }

    private fun tablesOf(doc: JSONObject): JSONArray {
        doc.optJSONArray("tables")?.let { return it }
        return parseTables(doc.optString("content"))
    }

    private fun resolveTableIndex(tables: JSONArray, tableRef: String): Int? {
        val ref = tableRef.trim()
        if (ref.isEmpty()) return 0
        ref.toIntOrNull()?.takeIf { it in 0 until tables.length() }?.let { return it }
        return (0 until tables.length()).firstOrNull { i ->
            val t = tables.optJSONObject(i) ?: return@firstOrNull false
            t.optString("id").equals(ref, ignoreCase = true) ||
                t.optString("title").contains(ref, ignoreCase = true)
        }
    }

    private val headingRegex = Regex("^(#{1,6})\\s+(.+)$")

    private fun parseSections(content: String): JSONArray {
        val out = JSONArray()
        var heading = "正文"
        var level = 0
        val buffer = StringBuilder()
        fun flush() {
            val body = buffer.toString().trim()
            if (body.isNotEmpty() || out.length() == 0) {
                out.put(JSONObject().put("heading", heading).put("level", level).put("content", body))
            }
            buffer.setLength(0)
        }
        content.lineSequence().forEach { line ->
            val m = headingRegex.matchEntire(line.trim())
            if (m != null) {
                flush()
                level = m.groupValues[1].length
                heading = m.groupValues[2].trim()
            } else {
                buffer.append(line).append('\n')
            }
        }
        flush()
        return out
    }

    private val tableSepRegex = Regex("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)*\\|?\\s*$")

    private fun splitRow(line: String): JSONArray {
        val cells = line.trim().trim('|').split('|').map { it.trim() }
        return JSONArray().apply { cells.forEach { put(it) } }
    }

    private fun parseTables(content: String): JSONArray {
        val out = JSONArray()
        val lines = content.lines()
        var i = 0
        while (i < lines.size) {
            if (lines[i].contains('|') && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1])) {
                val headers = splitRow(lines[i])
                val rows = JSONArray()
                var j = i + 2
                while (j < lines.size && lines[j].contains('|') && lines[j].isNotBlank()) {
                    rows.put(splitRow(lines[j]))
                    j++
                }
                out.put(JSONObject().put("id", "t${out.length() + 1}")
                    .put("title", headers.optString(0, "表${out.length() + 1}"))
                    .put("headers", headers).put("rows", rows))
                i = j
            } else i++
        }
        return out
    }

    private fun docs(context: Context): List<JSONObject> {
        val dir = File(context.filesDir, DIR)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { file ->
                runCatching { JSONObject(file.readText(Charsets.UTF_8)) }.getOrNull()
            }.orEmpty()
    }

    private fun prune(context: Context) {
        val dir = File(context.filesDir, DIR)
        val files = dir.listFiles { f -> f.isFile }?.sortedByDescending { it.lastModified() } ?: return
        files.drop(MAX_DOCS).forEach { runCatching { it.delete() } }
    }

    /** 中文按二元组，英文按词；去掉空白与常见标点。 */
    fun tokenize(text: String): List<String> {
        val cleaned = text.lowercase().replace(Regex("[\\p{P}\\p{S}\\s]+"), " ").trim()
        if (cleaned.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        cleaned.split(' ').filter(String::isNotBlank).forEach { chunk ->
            if (chunk.any { it.code > 0x2E80 }) {
                if (chunk.length <= 2) result += chunk
                else for (i in 0 until chunk.length - 1) result += chunk.substring(i, i + 2)
            } else if (chunk.length >= 2) {
                result += chunk
            }
        }
        return result.distinct().take(12)
    }

    private fun countOccurrences(haystack: String, needle: String): Int {
        if (needle.isEmpty()) return 0
        val lower = haystack.lowercase()
        var count = 0
        var index = lower.indexOf(needle)
        while (index >= 0) {
            count++
            index = lower.indexOf(needle, index + needle.length)
            if (count > 200) break
        }
        return count
    }

    private fun snippetAround(content: String, term: String): String {
        val index = content.lowercase().indexOf(term)
        if (index < 0) return content.take(SNIPPET_RADIUS * 2)
        val start = (index - SNIPPET_RADIUS).coerceAtLeast(0)
        val end = (index + term.length + SNIPPET_RADIUS).coerceAtMost(content.length)
        return (if (start > 0) "…" else "") + content.substring(start, end) + (if (end < content.length) "…" else "")
    }

    fun slug(value: String): String {
        val ascii = value.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        return if (ascii.length >= 2) ascii.take(60) else "kb_" + Integer.toHexString(value.hashCode())
    }

    fun encodeHits(hits: List<Hit>): JSONArray = JSONArray().apply {
        hits.forEach { hit ->
            put(
                JSONObject()
                    .put("id", hit.id)
                    .put("title", hit.title)
                    .put("score", String.format(java.util.Locale.US, "%.2f", hit.score))
                    .put("snippet", hit.snippet),
            )
        }
    }
}
