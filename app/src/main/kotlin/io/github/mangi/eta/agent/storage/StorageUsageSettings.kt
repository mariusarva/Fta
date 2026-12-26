package io.github.mangi.eta.agent.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 单条清理记录：时间、动作标签、释放字节数。 */
internal data class StorageCleanRecord(
    val atMs: Long,
    val label: String,
    val freedBytes: Long,
)

/** 空间管理 M3：独立 prefs（storage_usage_settings），不动 Prefs.kt / agent prefs。 */
internal object StorageUsageSettings {

    private const val PREFS_NAME = "storage_usage_settings"
    private const val KEY_AUTO_CLEAN_ENABLED = "auto_clean_enabled"
    private const val KEY_LAST_AUTO_CLEAN_AT = "auto_clean_last_at"
    private const val KEY_FREE_THRESHOLD_MB = "free_threshold_mb"
    private const val KEY_CLEAN_LOG = "clean_log"
    private const val DEFAULT_FREE_THRESHOLD_MB = 2048L
    private const val MAX_RECORDS = 10

    private fun prefs(context: Context) =
        (context.applicationContext ?: context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun autoCleanEnabled(context: Context): Boolean =
        runCatching { prefs(context).getBoolean(KEY_AUTO_CLEAN_ENABLED, false) }
            .getOrDefault(false)

    fun setAutoCleanEnabled(context: Context, enabled: Boolean) {
        runCatching {
            prefs(context).edit().putBoolean(KEY_AUTO_CLEAN_ENABLED, enabled).commit()
        }
    }

    fun lastAutoCleanAt(context: Context): Long =
        runCatching { prefs(context).getLong(KEY_LAST_AUTO_CLEAN_AT, 0L) }
            .getOrDefault(0L)

    fun setLastAutoCleanAt(context: Context, atMs: Long) {
        runCatching {
            prefs(context).edit().putLong(KEY_LAST_AUTO_CLEAN_AT, atMs).commit()
        }
    }

    fun freeThresholdBytes(context: Context): Long {
        val mb = runCatching {
            prefs(context).getLong(KEY_FREE_THRESHOLD_MB, DEFAULT_FREE_THRESHOLD_MB)
        }.getOrDefault(DEFAULT_FREE_THRESHOLD_MB).coerceAtLeast(0L)
        return mb * 1024L * 1024L
    }

    fun records(context: Context): List<StorageCleanRecord> = runCatching {
        val raw = prefs(context).getString(KEY_CLEAN_LOG, null) ?: return@runCatching emptyList()
        val array = JSONArray(raw)
        val list = ArrayList<StorageCleanRecord>(minOf(array.length(), MAX_RECORDS))
        for (index in 0 until array.length()) {
            if (list.size >= MAX_RECORDS) break
            val item = array.optJSONObject(index) ?: continue
            list.add(
                StorageCleanRecord(
                    atMs = item.optLong("at", 0L),
                    label = item.optString("label", ""),
                    freedBytes = item.optLong("freed", 0L),
                )
            )
        }
        list
    }.getOrDefault(emptyList())

    fun appendRecord(context: Context, label: String, freedBytes: Long) {
        runCatching {
            val prefs = prefs(context)
            val array = JSONArray()
            array.put(
                JSONObject()
                    .put("at", System.currentTimeMillis())
                    .put("label", label)
                    .put("freed", freedBytes)
            )
            val existing = prefs.getString(KEY_CLEAN_LOG, null)
            if (!existing.isNullOrBlank()) {
                val old = runCatching { JSONArray(existing) }.getOrNull()
                if (old != null) {
                    for (index in 0 until old.length()) {
                        if (array.length() >= MAX_RECORDS) break
                        val item = old.optJSONObject(index) ?: continue
                        array.put(item)
                    }
                }
            }
            prefs.edit().putString(KEY_CLEAN_LOG, array.toString()).commit()
        }
    }
}
