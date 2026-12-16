package io.github.mangi.eta.ui.screens.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 浏览器主页上的一个快捷方式。 */
internal data class BrowserShortcut(
    val id: String,
    val title: String,
    val url: String,
)

/** 快捷方式的本地存储：SharedPreferences 里存一个 JSON 数组，量小、同步读写即可。 */
internal object BrowserShortcutStore {
    private const val FILE = "eta_browser_shortcuts"
    private const val KEY = "items"

    fun load(context: Context): List<BrowserShortcut> {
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
                        BrowserShortcut(
                            id = obj.optString("id").ifBlank { "sc-$index" },
                            title = obj.optString("title").trim().ifBlank { url },
                            url = url,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, items: List<BrowserShortcut>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("url", item.url),
            )
        }
        context.applicationContext
            .getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, array.toString())
            .apply()
    }
}

/** 把用户输入的地址补成可导航的 URL（非 http(s) 自动补 https://，空则返回 null）。 */
internal fun normalizeShortcutUrl(input: String): String? {
    val trimmed = input.trim()
    if (trimmed.isBlank()) return null
    return when {
        trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
        trimmed.contains(" ").not() && trimmed.contains('.') -> "https://$trimmed"
        else -> "https://$trimmed"
    }
}
