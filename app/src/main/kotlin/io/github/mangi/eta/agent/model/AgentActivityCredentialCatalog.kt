package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * 减工具第七批（领域化）：个人活动 + 凭据/日志，6 个入口压成 2 个。
 *
 * | 新入口 | selector | 原工具 | 参数 |
 * |---|---|---|---|
 * | personal_activity | recent_apps（默认） | recent_app_activity | package_name, max_age_hours, limit |
 * |                   | app_usage | app_usage_summary | max_age_hours, limit |
 * |                   | health | get_health_summary | days |
 * | read_credentials | wifi（默认） | wifi_credentials | ssid |
 * |                  | sms_code | read_sms_code | max_age_minutes |
 * |                  | logcat | get_logcat | query, max_lines, scan_lines, pid, tag, level, buffer, since |
 *
 * ## 审批：两个入口都落凭据档
 * 六个旧工具里 `wifi_credentials` / `read_sms_code` / `get_logcat` 本来就是凭据档，
 * `app_usage_summary` / `recent_app_activity` 是敏感读，`get_health_summary` 是敏感读。
 * 合并后按**入口级**统一走：
 * - `personal_activity` → `SENSITIVE_READ`（只是使用统计与健康汇总，不含凭据）
 * - `read_credentials` → `CREDENTIAL`（Wi-Fi 密码、短信验证码、日志均属凭据级）
 * 分发时仍按 selector 还原成旧名，`ApprovalRules.resolveConsolidated` 负责细分。
 *
 * ## 为什么 get_logcat 不并入 device_info
 * 它有 8 个专用参数，塞进 `device_info` 会让那个入口的参数表从 13 膨胀到 21，
 * 而 logcat 是排障专用、日常几乎不用。单独归到 `read_credentials(logcat)` 更合理 ——
 * 它与 Wi-Fi 密码、短信验证码同属「读系统/凭据」语义。
 *
 * 旧名字不再进工具清单，但 `AgentLocalTools` 分发与 `ApprovalRules` 仍认它们，保证历史会话可回放。
 */
internal object AgentActivityCredentialCatalog {

    internal data class Spec(
        val name: String,
        val members: Map<String, String>,
        val propertyMembers: Map<String, Set<String>>,
        val defaultSelector: String,
    )

    private val ACTIVITY = Spec(
        name = "personal_activity",
        defaultSelector = "recent_apps",
        members = linkedMapOf(
            "recent_apps" to "recent_app_activity",
            "app_usage" to "app_usage_summary",
            "health" to "get_health_summary",
        ),
        propertyMembers = mapOf(
            "package_name" to setOf("recent_apps"),
            "max_age_hours" to setOf("recent_apps", "app_usage"),
            "limit" to setOf("recent_apps", "app_usage"),
            "days" to setOf("health"),
        ),
    )

    private val CREDENTIALS = Spec(
        name = "read_credentials",
        defaultSelector = "wifi",
        members = linkedMapOf(
            "wifi" to "wifi_credentials",
            "sms_code" to "read_sms_code",
            "logcat" to "get_logcat",
        ),
        propertyMembers = mapOf(
            "ssid" to setOf("wifi"),
            "max_age_minutes" to setOf("sms_code"),
            "query" to setOf("logcat"),
            "max_lines" to setOf("logcat"),
            "scan_lines" to setOf("logcat"),
            "pid" to setOf("logcat"),
            "tag" to setOf("logcat"),
            "level" to setOf("logcat"),
            "buffer" to setOf("logcat"),
            "since" to setOf("logcat"),
        ),
    )

    val specs: List<Spec> = listOf(ACTIVITY, CREDENTIALS)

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

    fun resolveLegacyName(toolName: String, selector: String): String? =
        specs.firstOrNull { it.name == toolName }?.members?.get(selector)

    fun specOf(toolName: String): Spec? = specs.firstOrNull { it.name == toolName }

    fun allowedArgs(toolName: String, selector: String): Set<String> =
        specOf(toolName)?.propertyMembers?.filterValues { selector in it }?.keys.orEmpty()

    private fun schemaOf(spec: Spec): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("description", "Action to perform; defaults to ${spec.defaultSelector}.")
                    .put("enum", JSONArray().apply { spec.members.keys.forEach { put(it) } }),
            )
            .put(
                "user_id",
                JSONObject().put("type", "integer")
                    .put("description", "Android user id; other users return USER_SCOPE_UNSUPPORTED."),
            )
        spec.propertyMembers.keys.forEach { properties.put(it, propertySchema(it)) }
        return AgentToolSchema.function(
            name = spec.name,
            description = descriptionOf(spec),
            parameters = JSONObject().put("type", "object").put("properties", properties),
        )
    }

    private fun descriptionOf(spec: Spec): String = when (spec.name) {
        "personal_activity" ->
            "Read personal activity summaries (actions: recent_apps|app_usage|health). " +
                "recent_apps lists recently opened apps in time order; app_usage summarises foreground time; " +
                "health aggregates steps, sleep, workouts, heart rate, weight and blood oxygen without raw series."
        else ->
            "Read credentials, verification codes and device logs (actions: wifi|sms_code|logcat). " +
                "wifi returns saved Wi-Fi names and passwords (not persisted); " +
                "sms_code extracts only 4-8 digit codes from recent SMS with sender and time, never full text; " +
                "logcat returns a bounded sample of the device log ring buffer (requires root)."
    }

    private fun propertySchema(key: String): JSONObject = when (key) {
        "package_name" -> JSONObject().put("type", "string")
            .put("description", "可选精确包名。").put("maxLength", 255)
        "max_age_hours" -> JSONObject().put("type", "integer")
            .put("description", "回溯/统计小时数，默认 24。").put("minimum", 1).put("maximum", 168)
        "limit" -> JSONObject().put("type", "integer")
            .put("description", "最多返回数量，默认 20。").put("minimum", 1).put("maximum", 50)
        "days" -> JSONObject().put("type", "integer")
            .put("description", "汇总最近天数，默认 7。").put("minimum", 1).put("maximum", 30)
        "ssid" -> JSONObject().put("type", "string")
            .put("description", "可选的精确 Wi-Fi 名称。").put("maxLength", 128)
        "max_age_minutes" -> JSONObject().put("type", "integer")
            .put("description", "只检查多少分钟内的短信，默认 10。").put("minimum", 1).put("maximum", 1440)
        "query" -> JSONObject().put("type", "string")
            .put("description", "可选过滤文本。").put("maxLength", 200)
        "max_lines" -> JSONObject().put("type", "integer")
            .put("description", "最多返回匹配行数，默认 200。").put("minimum", 1).put("maximum", 500)
        "scan_lines" -> JSONObject().put("type", "integer")
            .put("description", "最多采集的最近日志行数，默认 2000。").put("minimum", 1).put("maximum", 10000)
        "pid" -> JSONObject().put("type", "integer")
            .put("description", "只采集此进程 PID。").put("minimum", 1)
        "tag" -> JSONObject().put("type", "string")
            .put("description", "精确日志 tag，仅字母、数字、下划线、点或连字符。").put("maxLength", 100)
        "level" -> JSONObject().put("type", "string")
            .put("description", "最低优先级，默认 V。")
            .put("enum", JSONArray().apply { listOf("V", "D", "I", "W", "E", "F").forEach { put(it) } })
        "buffer" -> JSONObject().put("type", "string")
            .put("description", "日志缓冲区，默认 default。")
            .put(
                "enum",
                JSONArray().apply {
                    listOf("main", "system", "crash", "events", "radio", "all", "default").forEach { put(it) }
                },
            )
        "since" -> JSONObject().put("type", "string")
            .put("description", "样本中的起始时间，带时区的 ISO 8601。").put("maxLength", 64)
        else -> JSONObject().put("type", "string")
    }
}
