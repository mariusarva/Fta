package io.github.mangi.eta.data.repository

import android.content.Context
import org.json.JSONObject

/** 每百万 token 的自定义单价（币种默认 CNY）；按 modelId 存 SharedPreferences，不改数据库 schema。 */
internal data class TokenPriceRule(
    val currency: String = "CNY",
    val inputPerMillion: Double = 0.0,
    val outputPerMillion: Double = 0.0,
    val cacheReadPerMillion: Double? = null,
    val cacheWritePerMillion: Double? = null,
) {
    val valid: Boolean get() = inputPerMillion >= 0.0 && outputPerMillion >= 0.0 &&
        (cacheReadPerMillion == null || cacheReadPerMillion >= 0.0) &&
        (cacheWritePerMillion == null || cacheWritePerMillion >= 0.0)

    fun estimate(
        uncachedInputTokens: Long,
        cachedTokens: Long,
        cacheWriteTokens: Long,
        outputTokens: Long,
    ): Double {
        val inputRate = inputPerMillion
        val readRate = cacheReadPerMillion ?: inputRate
        val writeRate = cacheWritePerMillion ?: inputRate
        return (uncachedInputTokens / 1_000_000.0) * inputRate +
            (cachedTokens / 1_000_000.0) * readRate +
            (cacheWriteTokens / 1_000_000.0) * writeRate +
            (outputTokens / 1_000_000.0) * outputPerMillion
    }
}

internal object TokenPricingStore {
    private const val PREFS = "eta_token_pricing"
    private const val KEY = "rules_json"

    fun load(context: Context): Map<String, TokenPriceRule> = runCatching {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null) ?: return emptyMap()
        val root = JSONObject(raw)
        val out = mutableMapOf<String, TokenPriceRule>()
        val it = root.keys()
        while (it.hasNext()) {
            val modelId = it.next()
            val obj = root.optJSONObject(modelId) ?: continue
            out[modelId] = TokenPriceRule(
                currency = obj.optString("currency", "CNY").ifBlank { "CNY" },
                inputPerMillion = obj.optDouble("input", 0.0).takeIf { it.isFinite() } ?: 0.0,
                outputPerMillion = obj.optDouble("output", 0.0).takeIf { it.isFinite() } ?: 0.0,
                cacheReadPerMillion = obj.optString("cacheRead").toDoubleOrNull(),
                cacheWritePerMillion = obj.optString("cacheWrite").toDoubleOrNull(),
            )
        }
        out
    }.getOrDefault(emptyMap())

    fun save(context: Context, modelId: String, rule: TokenPriceRule) {
        val cleanId = modelId.trim()
        if (cleanId.isEmpty() || !rule.valid) return
        val current = load(context).toMutableMap()
        current[cleanId] = rule.copy(currency = rule.currency.trim().uppercase().ifBlank { "CNY" })
        persist(context, current)
    }

    fun remove(context: Context, modelId: String) {
        val current = load(context).toMutableMap()
        if (current.remove(modelId.trim()) != null) persist(context, current)
    }

    private fun persist(context: Context, rules: Map<String, TokenPriceRule>) {
        val root = JSONObject()
        rules.forEach { (modelId, rule) ->
            root.put(modelId, JSONObject().apply {
                put("currency", rule.currency)
                put("input", rule.inputPerMillion)
                put("output", rule.outputPerMillion)
                rule.cacheReadPerMillion?.let { put("cacheRead", it) }
                rule.cacheWritePerMillion?.let { put("cacheWrite", it) }
            })
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, root.toString()).apply()
    }
}
