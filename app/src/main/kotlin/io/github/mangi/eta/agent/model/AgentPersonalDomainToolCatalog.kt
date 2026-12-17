package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * 减工具第五批（领域化）：日历 / 闹钟 / 便签，17 个入口压成 3 个。
 *
 * | 新入口 | selector | 原工具 |
 * |---|---|---|
 * | calendar | list_calendars（默认） | list_calendars |
 * |          | search | search_calendar_events |
 * |          | read | read_calendar_event |
 * |          | create | create_calendar_event |
 * |          | batch_create | create_calendar_events |
 * |          | update | update_calendar_event |
 * |          | delete | delete_calendar_event |
 * | alarm | list_alarms（默认） | list_alarms |
 * |       | list_timers | list_active_timers |
 * |       | create_alarm | set_alarm |
 * |       | create_timer | set_timer |
 * |       | update_time | update_alarm_time |
 * |       | set_enabled | set_alarm_enabled |
 * |       | delete | delete_alarm |
 * | note | search（默认） | search_notes |
 * |      | read | read_note |
 * |      | create | create_note |
 * |      | delete | delete_note |
 *
 * ## propertyMembers（借鉴上游 Eta Flat）
 * 每个参数标注它属于哪些 selector。目录装配时只保留「该 selector 可见」的参数，
 * 避免把 12 个日历参数平铺给只做一次 list 的调用。
 *
 * ## root 档位
 * 三组旧工具档位不一：日历是 PARTIAL，闹钟/便签是 REQUIRED + ColorOS。
 * 三个新入口各自按**组内最严档**登记，见 AgentToolRequirements。
 *
 * 旧名字不再进工具清单，但 `AgentLocalTools` 分发与 `ApprovalRules` 仍认它们，保证历史会话可回放。
 */
internal object AgentPersonalDomainToolCatalog {

    /** 一批合并的规格：入口名、判别器名、selector→旧工具名、参数归属。 */
    internal data class Spec(
        val name: String,
        val discriminator: String,
        val members: Map<String, String>,
        val propertyMembers: Map<String, Set<String>>,
        val defaultSelector: String,
    )

    private val CALENDAR = Spec(
        name = "calendar",
        discriminator = "action",
        defaultSelector = "list_calendars",
        members = linkedMapOf(
            "list_calendars" to "list_calendars",
            "search" to "search_calendar_events",
            "read" to "read_calendar_event",
            "create" to "create_calendar_event",
            "batch_create" to "create_calendar_events",
            "update" to "update_calendar_event",
            "delete" to "delete_calendar_event",
        ),
        propertyMembers = mapOf(
            "calendar_id" to setOf("create", "batch_create"),
            "event_id" to setOf("read", "update", "delete"),
            "title" to setOf("create", "update"),
            "start_time" to setOf("search", "create", "update"),
            "end_time" to setOf("search", "create", "update"),
            "timezone" to setOf("create", "update"),
            "all_day" to setOf("create", "update"),
            "location" to setOf("create", "update"),
            "description" to setOf("create", "update"),
            "reminder_minutes" to setOf("create", "update"),
            "events" to setOf("batch_create"),
            "scope" to setOf("delete"),
            "query" to setOf("search"),
            "limit" to setOf("search"),
            "offset" to setOf("search"),
            "sort" to setOf("search"),
        ),
    )

    private val ALARM = Spec(
        name = "alarm",
        discriminator = "action",
        defaultSelector = "list_alarms",
        members = linkedMapOf(
            "list_alarms" to "list_alarms",
            "list_timers" to "list_active_timers",
            "create_alarm" to "set_alarm",
            "create_timer" to "set_timer",
            "update_time" to "update_alarm_time",
            "set_enabled" to "set_alarm_enabled",
            "delete" to "delete_alarm",
        ),
        propertyMembers = mapOf(
            "alarm_id" to setOf("update_time", "set_enabled", "delete"),
            "hour" to setOf("create_alarm", "update_time"),
            "minute" to setOf("create_alarm", "update_time"),
            "label" to setOf("create_alarm", "create_timer"),
            "repeat_days" to setOf("create_alarm"),
            "vibrate" to setOf("create_alarm"),
            "duration_seconds" to setOf("create_timer"),
            "enabled" to setOf("set_enabled"),
            "enabled_only" to setOf("list_alarms"),
            "query" to setOf("list_alarms"),
            "offset" to setOf("list_alarms"),
            "limit" to setOf("list_alarms", "list_timers"),
        ),
    )

    private val NOTE = Spec(
        name = "note",
        discriminator = "action",
        defaultSelector = "search",
        members = linkedMapOf(
            "search" to "search_notes",
            "read" to "read_note",
            "create" to "create_note",
            "delete" to "delete_note",
        ),
        propertyMembers = mapOf(
            "note_id" to setOf("read", "delete"),
            "title" to setOf("create"),
            "content" to setOf("create"),
            "query" to setOf("search"),
            "start_time" to setOf("search"),
            "end_time" to setOf("search"),
            "limit" to setOf("search"),
            "offset" to setOf("search"),
            "sort" to setOf("search"),
            "current_only" to setOf("search"),
        ),
    )

    val specs: List<Spec> = listOf(CALENDAR, ALARM, NOTE)

    /** 被合并掉的旧工具名：装配时从清单里剔除，模型不再看到。 */
    val consolidatedNames: Set<String> = specs.flatMap { it.members.values }.toSet()

    fun appendTo(tools: JSONArray) {
        specs.forEach { tools.put(schemaOf(it)) }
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

    /** 供分发与审批复用：入口名 + selector → 旧工具名；未命中返回 null。 */
    fun resolveLegacyName(toolName: String, selector: String): String? =
        specs.firstOrNull { it.name == toolName }?.members?.get(selector)

    fun specOf(toolName: String): Spec? = specs.firstOrNull { it.name == toolName }

    private fun schemaOf(spec: Spec): JSONObject {
        val selectors = spec.members.keys.toList()
        val properties = JSONObject()
            .put(
                spec.discriminator,
                JSONObject()
                    .put("type", "string")
                    .put("description", "Action to perform; defaults to ${spec.defaultSelector}.")
                    .put("enum", JSONArray().apply { selectors.forEach { put(it) } }),
            )
            .put(
                "user_id",
                JSONObject().put("type", "integer")
                    .put("description", "Android user id; other users return USER_SCOPE_UNSUPPORTED."),
            )

        // 只保留「至少有一个 selector 会用到」的参数；参数名与旧工具保持一致，无需重命名
        CALENDAR_PROPERTIES.filterKeys { spec.propertyMembers.containsKey(it) }.forEach { (key, schema) ->
            properties.put(key, schema)
        }
        return AgentToolSchema.function(
            name = spec.name,
            description = descriptionOf(spec),
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun descriptionOf(spec: Spec): String = when (spec.name) {
        "calendar" ->
            "Read and write calendar events (actions: list_calendars|search|read|create|batch_create|update|delete). " +
                "list_calendars returns writable calendar ids; read needs the raw event_id, never a search index. " +
                "batch_create accepts 1..30 events. Times are ISO 8601 with offset."
        "alarm" ->
            "Manage system alarms and timers (actions: list_alarms|list_timers|create_alarm|create_timer|update_time|set_enabled|delete). " +
                "Ids are the raw alarm ids from list_alarms; hour/minute use device local time."
        "note" ->
            "Search, read, create and recycle notes (actions: search|read|create|delete). " +
                "read/delete need the raw note_id UUID, not a DMP document id. delete moves to the recycle bin."
        else -> spec.name
    }

    /** 参数 schema 池：全部来自旧工具的字面定义，保证语义不漂移。 */
    private val CALENDAR_PROPERTIES: Map<String, JSONObject> = run {
        fun text(desc: String, max: Int) =
            JSONObject().put("type", "string").put("description", desc).put("maxLength", max)
        fun integer(desc: String, min: Int, max: Int) =
            JSONObject().put("type", "integer").put("description", desc).put("minimum", min).put("maximum", max)
        mapOf(
            "calendar_id" to text("可写日历 ID，来自 list_calendars；仅一个日历时可省略", 19),
            "event_id" to text("原始事件 ID，不能使用检索结果序号", 36),
            "note_id" to text("原始便签 UUID，不能使用 DMP 文档 ID", 36),
            "title" to text("标题", 200),
            "content" to text("正文", 8000),
            "start_time" to text("带偏移的 ISO 8601 起始时间", 64),
            "end_time" to text("带偏移的 ISO 8601 结束时间", 64),
            "timezone" to text("IANA 时区，如 Asia/Shanghai", 80),
            "all_day" to JSONObject().put("type", "boolean").put("description", "全天事件使用零点到排他零点"),
            "location" to text("地点", 500),
            "description" to text("说明", 8000),
            "reminder_minutes" to JSONObject().put("type", "array")
                .put("description", "提前提醒分钟数，最多 5 个")
                .put("items", integer("分钟", 0, 40320))
                .put("maxItems", 5),
            "events" to JSONObject().put("type", "array")
                .put("description", "1 到 30 条日程")
                .put("minItems", 1).put("maxItems", 30)
                .put("items", JSONObject().put("type", "object")),
            "scope" to JSONObject().put("type", "string")
                .put("enum", JSONArray().put("event").put("series"))
                .put("description", "delete: 单个实例或整个重复序列"),
            "query" to text("可选关键词，最多 200 字", 200),
            "limit" to integer("最多返回数量", 1, 30),
            "offset" to integer("分页起点", 0, 10000),
            "sort" to JSONObject().put("type", "string")
                .put("enum", JSONArray().put("newest").put("oldest"))
                .put("description", "排序方式"),
            "current_only" to JSONObject().put("type", "boolean")
                .put("description", "仅使用当前原始便签来源，不回退历史索引"),
            "alarm_id" to text("原始闹钟 ID", 36),
            "hour" to integer("0 到 23，设备本地时间", 0, 23),
            "minute" to integer("0 到 59", 0, 59),
            "label" to text("标签，最多 100 字", 100),
            "repeat_days" to JSONObject().put("type", "array")
                .put("description", "重复星期，mon..sun")
                .put("items", JSONObject().put("type", "string"))
                .put("maxItems", 7),
            "vibrate" to JSONObject().put("type", "boolean"),
            "duration_seconds" to integer("计时秒数", 1, 86400),
            "enabled" to JSONObject().put("type", "boolean"),
            "enabled_only" to JSONObject().put("type", "boolean"),
        )
    }
}
