package io.github.mangi.eta.agent.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 一条书签。 */
internal data class BrowserBookmark(
    val id: String,
    val title: String,
    val url: String,
    val createdAt: Long,
)

/** 书签存储（SharedPreferences `eta_browser_bookmarks`，JSON 数组，同 url 去重）。 */
internal object BrowserBookmarkStore {
    private const val FILE = "eta_browser_bookmarks"
    private const val KEY = "items"

    fun load(context: Context): List<BrowserBookmark> {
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
                        BrowserBookmark(
                            id = obj.optString("id").ifBlank { "bm-" + index },
                            title = obj.optString("title").trim().ifBlank { url },
                            url = url,
                            createdAt = obj.optLong("createdAt", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun contains(context: Context, url: String): Boolean =
        load(context).any { it.url == url.trim() }

    fun add(context: Context, url: String, title: String): Boolean {
        val trimmedUrl = url.trim()
        if (trimmedUrl.isBlank()) return false
        val existing = load(context)
        if (existing.any { it.url == trimmedUrl }) return false
        val entry = BrowserBookmark(
            id = "bm-" + System.currentTimeMillis().toString(36) + "-" + (0..999).random(),
            title = title.trim().ifBlank { trimmedUrl },
            url = trimmedUrl,
            createdAt = System.currentTimeMillis(),
        )
        save(context, listOf(entry) + existing)
        return true
    }

    fun remove(context: Context, id: String) {
        save(context, load(context).filterNot { it.id == id })
    }

    private fun save(context: Context, entries: List<BrowserBookmark>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("title", entry.title)
                    .put("url", entry.url)
                    .put("createdAt", entry.createdAt),
            )
        }
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY, array.toString()).apply()
    }
}
