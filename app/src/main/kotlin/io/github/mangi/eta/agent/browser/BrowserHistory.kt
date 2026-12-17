package io.github.mangi.eta.agent.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 一条浏览历史。 */
internal data class BrowserHistoryEntry(
    val url: String,
    val title: String,
    val visitedAt: Long,
)

/** 浏览历史存储（SharedPreferences 里的 JSON 数组，最多 300 条，同 URL 去重按最新时间排）。 */
internal object BrowserHistoryStore {
    private const val FILE = "eta_browser_history"
    private const val KEY = "items"
    private const val MAX_ENTRIES = 300

    fun load(context: Context): List<BrowserHistoryEntry> {
        val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val obj = array.optJSONObject(index) ?: continue
                    val url = obj.optString("url").trim()
                    if (url.isBlank()) continue
                    add(
                        BrowserHistoryEntry(
                            url = url,
                            title = obj.optString("title").trim().ifBlank { url },
                            visitedAt = obj.optLong("visitedAt", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun record(context: Context, url: String, title: String) {
        val trimmedUrl = url.trim()
        if (trimmedUrl.isBlank()) return
        if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) return
        val existing = load(context)
        val entry = BrowserHistoryEntry(
            url = trimmedUrl,
            title = title.trim().ifBlank { trimmedUrl },
            visitedAt = System.currentTimeMillis(),
        )
        val merged = (listOf(entry) + existing.filterNot { it.url == trimmedUrl }).take(MAX_ENTRIES)
        save(context, merged)
    }

    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().remove(KEY).apply()
    }

    private fun save(context: Context, entries: List<BrowserHistoryEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("url", entry.url)
                    .put("title", entry.title)
                    .put("visitedAt", entry.visitedAt),
            )
        }
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY, array.toString()).apply()
    }
}
