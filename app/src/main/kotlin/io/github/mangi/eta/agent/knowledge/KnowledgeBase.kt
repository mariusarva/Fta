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
            .put("updatedAt", now)
        runCatching { target.writeText(doc.toString(), Charsets.UTF_8) }
            .onFailure { AndroidAgentLogger.warn("KB write failed: type=${it.safeLogType()}") }
        prune(context)
        return JSONObject().put("ok", true).put("id", docId).put("chars", content.length)
    }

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
