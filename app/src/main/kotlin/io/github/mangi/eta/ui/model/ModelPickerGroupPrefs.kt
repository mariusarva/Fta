package io.github.mangi.eta.ui.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 模型选择弹层的分组折叠状态与运营商自定义名称持久化。 */
internal object ModelPickerGroupPrefs {
    private const val FILE = "eta_model_picker_groups"
    private const val KEY_COLLAPSED = "collapsed_keys"
    private const val KEY_NAMES = "operator_names"
    private const val KEY_ORDER = "operator_order"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun collapsedKeys(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_COLLAPSED, emptySet())?.toSet() ?: emptySet()

    fun saveCollapsedKeys(context: Context, keys: Set<String>) {
        prefs(context).edit().putStringSet(KEY_COLLAPSED, keys.toSet()).apply()
    }

    fun operatorNames(context: Context): Map<String, String> {
        val raw = prefs(context).getString(KEY_NAMES, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key ->
                    val value = obj.optString(key).trim()
                    if (value.isNotEmpty()) put(key, value)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun operatorOrder(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_ORDER, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotEmpty()) add(value)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveOperatorOrder(context: Context, order: List<String>) {
        val arr = JSONArray()
        order.forEach { key -> if (key.isNotBlank()) arr.put(key) }
        prefs(context).edit().putString(KEY_ORDER, arr.toString()).apply()
    }

    fun saveOperatorNames(context: Context, names: Map<String, String>) {
        val obj = JSONObject()
        names.forEach { (key, value) ->
            val trimmed = value.trim()
            if (trimmed.isNotEmpty()) obj.put(key, trimmed)
        }
        prefs(context).edit().putString(KEY_NAMES, obj.toString()).apply()
    }
}
