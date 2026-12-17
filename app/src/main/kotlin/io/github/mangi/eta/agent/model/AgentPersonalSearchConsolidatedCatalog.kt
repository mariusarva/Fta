package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.context.PersonalSearchTools
import org.json.JSONArray
import org.json.JSONObject

/**
 * 减工具第六批（领域化）：个人数据检索，26 个入口压成 1 个 `personal_search`。
 *
 * ## 为什么用属性分组而不是逐个体收窄
 * 26 个来源的参数集分三种形态：
 * - **SIMPLE**：只有 `query` + `limit`（15 个，如 messages / downloads / contacts）
 * - **FULL**：查询词 + 时间窗 + 分页 + 排序（11 个，如 system_memories / media / files / bills）
 * - **MATCH**：FULL 再加 `match`（2 个：media / files）
 *
 * 合并后若把全部参数平铺，模型给 `search_messages` 传 `start_time` 会被旧执行体忽略，
 * 但更重要的是**参数表会膨胀到 7 个**，模型选错来源的概率上升。
 * 这里用 [Spec.propertyMembers] 逐参数标注归属，装配时精确裁剪。
 *
 * ## 判别器
 * 用 `source` 而非 `action` —— 语义更贴（`personal_search(source=messages)` 比 `action=messages` 自然），
 * 也避开与既有工具 `action` 参数撞名（沿用上游 Eta Flat 的做法）。
 *
 * ## 特殊成员
 * `read_personal_item` / `summarize_bills` 不在本批合并范围：
 * 前者要 `ref` 单参、后者是账单汇总而非检索，语义与检索不同，保留独立入口。
 *
 * 旧名字不再进工具清单，但 `AgentLocalTools` 分发与 `ApprovalRules` 仍认它们，保证历史会话可回放。
 */
internal object AgentPersonalSearchConsolidatedCatalog {

    /** 参数形态：决定 [Spec.propertyMembers] 的分组。 */
    enum class Shape { SIMPLE, FULL, MATCH }

    internal data class Spec(
        val name: String = "personal_search",
        val discriminator: String = "source",
        val members: Map<String, String>,
        val shapes: Map<String, Shape>,
        val defaultSource: String,
    ) {
        /** 参数 → 允许使用它的 source 集合（由 shapes 反推，避免两处手工维护）。 */
        val propertyMembers: Map<String, Set<String>> = run {
            val simple = shapes.filterValues { it == Shape.SIMPLE }.keys
            val full = shapes.filterValues { it == Shape.FULL || it == Shape.MATCH }.keys
            val match = shapes.filterValues { it == Shape.MATCH }.keys
            buildMap {
                put("query", simple + full)
                put("limit", simple + full)
                put("start_time", full)
                put("end_time", full)
                put("offset", full)
                put("sort", full)
                put("match", match)
            }
        }
    }

    /** source → 旧工具名 + 该来源的参数形态。顺序即目录里的 enum 顺序。 */
    private val MEMBERS: List<Triple<String, String, Shape>> = listOf(
        // —— FULL：PersonalSearchTools 的 8 个（全部 6 参数）——
        Triple("bills", "search_bills", Shape.FULL),
        Triple("todos", "search_todos", Shape.FULL),
        Triple("calendar_todos", "search_calendar_todos", Shape.FULL),
        Triple("memory_collections", "search_memory_collections", Shape.FULL),
        Triple("daily_events", "search_daily_events", Shape.FULL),
        Triple("flights", "search_flights", Shape.FULL),
        Triple("hotels", "search_hotels", Shape.FULL),
        Triple("trains", "search_trains", Shape.FULL),
        // —— FULL / MATCH：DeviceCatalog 里的完整型 ——
        Triple("system_memories", "search_system_memories", Shape.FULL),
        Triple("media", "search_media", Shape.MATCH),
        Triple("files", "search_files", Shape.MATCH),
        // —— SIMPLE：query + limit ——
        Triple("clipboard_history", "search_clipboard_history", Shape.SIMPLE),
        Triple("audio", "search_audio", Shape.SIMPLE),
        Triple("recordings", "search_recordings", Shape.SIMPLE),
        Triple("contacts", "search_contacts", Shape.SIMPLE),
        Triple("call_history", "search_call_history", Shape.SIMPLE),
        Triple("messages", "search_messages", Shape.SIMPLE),
        Triple("downloads", "search_downloads", Shape.SIMPLE),
        Triple("coloros_recordings", "search_coloros_recordings", Shape.SIMPLE),
        Triple("recording_summaries", "search_recording_summaries", Shape.SIMPLE),
        Triple("saved_places", "search_saved_places", Shape.SIMPLE),
        Triple("personal_orders", "search_personal_orders", Shape.SIMPLE),
        Triple("qq_chat_images", "search_qq_chat_images", Shape.SIMPLE),
        Triple("wechat_chat_images", "search_wechat_chat_images", Shape.SIMPLE),
        Triple("notification_history", "search_notification_history", Shape.SIMPLE),
        Triple("active_notifications", "recent_notifications", Shape.SIMPLE),
    )

    val spec: Spec = Spec(
        members = MEMBERS.associate { (src, legacy, _) -> src to legacy },
        shapes = MEMBERS.associate { (src, _, shape) -> src to shape },
        defaultSource = "bills",
    )

    /** 被合并掉的旧工具名：装配时从清单里剔除，模型不再看到。 */
    val consolidatedNames: Set<String> = spec.members.values.toSet()

    fun appendTo(tools: JSONArray) {
        tools.put(schemaOf(spec))
    }

    /** 从已装配的清单里删掉旧名字（保留顺序，不动其它工具）。 */
    fun removeConsolidated(tools: JSONArray) {
        val kept = JSONArray()
        for (i in 0 until tools.length()) {
            val item = tools.optJSONObject(i) ?: continue
            // 工具 schema 是 {"type":"function","function":{"name":...}}，name 在 function 子对象里
            val name = item.optJSONObject("function")?.optString("name").orEmpty()
            if (name.isEmpty() || name !in consolidatedNames) kept.put(item)
        }
        while (tools.length() > 0) tools.remove(tools.length() - 1)
        for (i in 0 until kept.length()) tools.put(kept.get(i))
    }

    fun resolveLegacyName(toolName: String, source: String): String? =
        if (toolName == spec.name) spec.members[source] else null

    /** 该 source 允许的参数集合；用于分发前清洗旧工具不认的参数。 */
    fun allowedArgs(source: String): Set<String> =
        spec.propertyMembers.filterValues { source in it }.keys

    private fun schemaOf(spec: Spec): JSONObject {
        val properties = JSONObject()
            .put(
                spec.discriminator,
                JSONObject()
                    .put("type", "string")
                    .put("description", "要检索的数据来源；默认 ${spec.defaultSource}。")
                    .put("enum", JSONArray().apply { spec.members.keys.forEach { put(it) } }),
            )
        spec.propertyMembers.keys.forEach { key ->
            properties.put(key, propertySchema(key))
        }
        return AgentToolSchema.function(
            name = spec.name,
            description =
                "按来源检索本机个人数据（source：${spec.members.keys.joinToString("|")}）。" +
                    "结果是历史索引与系统库的混合，可能延迟；需要最新状态时用对应领域工具。不读取 Agent 自己的长期记忆。",
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun propertySchema(key: String): JSONObject = when (key) {
        "query" -> JSONObject().put("type", "string")
            .put("description", "可选关键词，最多 200 字。")
            .put("maxLength", 200)
        "limit" -> JSONObject().put("type", "integer")
            .put("description", "最多返回数量，默认 10。")
            .put("minimum", 1).put("maximum", 30)
        "offset" -> JSONObject().put("type", "integer")
            .put("description", "分页起点。")
            .put("minimum", 0).put("maximum", 10000)
        "sort" -> JSONObject().put("type", "string")
            .put("description", "排序方向。")
            .put("enum", JSONArray().put("newest").put("oldest"))
        "start_time" -> JSONObject().put("type", "string")
            .put("description", "包含的起始时间，带时区偏移的 ISO 8601。")
            .put("maxLength", 64)
        "end_time" -> JSONObject().put("type", "string")
            .put("description", "不包含的结束时间，带时区偏移的 ISO 8601。")
            .put("maxLength", 64)
        "match" -> JSONObject().put("type", "string")
            .put("description", "name 查当前文件名；content 查历史内容索引。")
            .put("enum", JSONArray().put("name").put("content"))
        else -> JSONObject().put("type", "string")
    }

    /** `PersonalSearchTools` 的别名工具（历史会话里可能出现的旧名）也一并认。 */
    val legacyAliases: Set<String> = PersonalSearchTools.aliases.keys
}
