package io.github.mangi.eta.agent.workflow

import java.security.MessageDigest
import java.util.Base64

/**
 * 工具回执系统（移植 Nexo `WorkflowEvidence`，按会话 scope 分桶）。
 *
 * 只记「工具真实执行成功」的结果，不落盘参数原文：
 * - 同一 scope 同一 callId 不重复记；
 * - label 全局自增（e1 / e2 / …），模型用 label 或回执原文在 update_step 里引用；
 * - signature 用于判重：arguments 为空取回执原文，否则 `tool + ":" + Base64(sha256(arguments))`。
 */
internal object WorkflowEvidence {
    data class Receipt(
        val label: String,
        val item: String,
        val step: String?,
        val tool: String,
        val signature: String,
    )

    private const val MAX_ITEM = 400

    /** scopeId → (callId → 回执)，LinkedHashMap 保持记录顺序。 */
    private val buckets = HashMap<String, LinkedHashMap<String, Receipt>>()
    /** scopeId → 该 scope 已记录条数（用于 nudge 判定）。 */
    private val counts = HashMap<String, Int>()
    private val lastNudge = HashMap<String, Int>()
    private var sequence = 0

    @Synchronized
    fun record(
        scope: String,
        callId: String,
        item: String,
        tool: String,
        arguments: String,
        step: String?,
    ): Receipt? {
        if (scope.isBlank() || callId.isBlank()) return null
        val bucket = buckets.getOrPut(scope) { LinkedHashMap() }
        bucket[callId]?.let { return it }
        val text = item.trim().take(MAX_ITEM)
        val signature = if (arguments.isBlank()) {
            text
        } else {
            val digest = MessageDigest.getInstance("SHA-256").digest(arguments.toByteArray(Charsets.UTF_8))
            tool + ":" + Base64.getEncoder().encodeToString(digest)
        }
        val receipt = Receipt("e" + ++sequence, text, step, tool, signature)
        bucket[callId] = receipt
        counts[scope] = (counts[scope] ?: 0) + 1
        return receipt
    }

    @Synchronized
    fun label(scope: String, callId: String): String? = buckets[scope]?.get(callId)?.label

    /** 取该 scope 中 `step` 相同且（id 空 或 id == label 或 id == item）的最后一条回执原文。 */
    @Synchronized
    fun reference(scope: String, id: String, step: String?): String? =
        buckets[scope]?.values?.lastOrNull { receipt ->
            receipt.step == step && (id.isBlank() || id == receipt.label || id == receipt.item)
        }?.item

    @Synchronized
    fun forget(scope: String, step: String) {
        val bucket = buckets[scope] ?: return
        bucket.values.removeAll { it.step == step }
    }

    /** 上次 nudge 之后是否有新回执。 */
    @Synchronized
    fun nudge(scope: String): Boolean {
        val current = counts[scope] ?: 0
        if ((lastNudge[scope] ?: 0) == current) return false
        lastNudge[scope] = current
        return true
    }

    @Synchronized
    fun clear(scope: String) {
        buckets.remove(scope)
        counts.remove(scope)
        lastNudge.remove(scope)
    }
}
