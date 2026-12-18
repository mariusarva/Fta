package io.github.mangi.eta.agent.connector

import android.content.Context
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import org.json.JSONArray
import org.json.JSONObject

/**
 * 通用 API 连接器：把一份 OpenAPI 描述变成可调用的操作。
 *
 * 设计上刻意只用**三个固定工具**（install / list / call），不给每个 operation 生成独立工具名。
 * 原因：Fta 的 `AgentToolRequirements` 要求工具必须先登记，动态工具名没法预登记，
 * 一旦漏登记就会在运行时抛 `Missing tool requirements`（fork.30 踩过这个坑）。
 *
 * 存储走独立 SharedPreferences（`eta_connectors`），不建新表：
 * connector 数量级很小（个位数），JSON 足够；加字段也不需要迁移。
 */
internal object ConnectorRegistry {
    private const val FILE = "eta_connectors"
    private const val KEY = "connectors_json"
    const val MAX_CONNECTORS = 12
    const val MAX_OPERATIONS = 40
    const val AUTH_NONE = "none"
    const val AUTH_HEADER = "header"
    const val AUTH_COOKIE = "cookie"
    const val WEB_FETCH_OPERATION = "web_fetch_page"

    data class Operation(
        val id: String,
        val method: String,
        val path: String,
        val summary: String,
    )

    data class Connector(
        val id: String,
        val name: String,
        val baseUrl: String,
        val authHeader: String,
        val authValue: String,
        val operations: List<Operation>,
        val description: String = "",
        val authMode: String = "",
        val loginUrl: String = "",
        val cookieDomains: List<String> = emptyList(),
    )

    fun authModeOf(connector: Connector): String = connector.authMode.ifBlank {
        if (connector.authHeader.isNotBlank() || connector.authValue.isNotBlank()) AUTH_HEADER else AUTH_NONE
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun list(context: Context): List<Connector> = runCatching {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        decode(raw)
    }.getOrElse {
        AndroidAgentLogger.warn("Connector list read failed: type=${it.safeLogType()}")
        emptyList()
    }

    fun save(context: Context, connectors: List<Connector>) {
        runCatching {
            prefs(context).edit().putString(KEY, encode(connectors).toString()).apply()
        }.onFailure {
            AndroidAgentLogger.warn("Connector save failed: type=${it.safeLogType()}")
        }
    }

    /** 安装/更新：解析 OpenAPI，抽取 operations。 */
    fun install(
        context: Context,
        name: String,
        baseUrl: String,
        openApiJson: String,
        authHeader: String? = null,
        authValue: String? = null,
    ): Connector {
        val trimmedBase = baseUrl.trim().trimEnd('/')
        require(trimmedBase.startsWith("http://") || trimmedBase.startsWith("https://")) {
            "base_url 必须以 http:// 或 https:// 开头"
        }
        val operations = parseOperations(openApiJson)
        require(operations.isNotEmpty()) { "OpenAPI 里没有可用的 operation" }
        val id = slug(name)
        val connector = Connector(
            id = id,
            name = name.take(80),
            baseUrl = trimmedBase,
            authHeader = authHeader?.trim().orEmpty(),
            authValue = authValue?.trim().orEmpty(),
            operations = operations.take(MAX_OPERATIONS),
        )
        val next = list(context).filterNot { it.id == id } + connector
        save(context, next.takeLast(MAX_CONNECTORS))
        return connector
    }

    fun upsert(context: Context, connector: Connector) {
        val next = list(context).filterNot { it.id == connector.id } + connector
        save(context, next.takeLast(MAX_CONNECTORS))
    }

    fun remove(context: Context, id: String): Boolean {
        val current = list(context)
        val next = current.filterNot { it.id == id }
        if (next.size == current.size) return false
        save(context, next)
        return true
    }

    fun find(context: Context, id: String): Connector? =
        list(context).firstOrNull { it.id == id || it.name.equals(id, ignoreCase = true) }

    /**
     * 极简 OpenAPI 解析：只看 `paths` 下的 method 与 operationId/summary/parameters。
     * 不解析 $ref、security scheme、requestBody 结构——调用时由模型按 summary 自己拼参数。
     */
    fun parseOperations(openApiJson: String): List<Operation> {
        val root = JSONObject(openApiJson)
        val paths = root.optJSONObject("paths") ?: return emptyList()
        val result = mutableListOf<Operation>()
        val methods = listOf("get", "post", "put", "patch", "delete")
        val keys = paths.keys()
        while (keys.hasNext()) {
            val path = keys.next()
            val item = paths.optJSONObject(path) ?: continue
            methods.forEach { method ->
                val op = item.optJSONObject(method) ?: return@forEach
                val opId = op.optString("operationId").ifBlank {
                    // 兜底 id 必须 slug 化：原始 path 里的 / 与 {} 会让模型抄错
                    slug("${method}_$path")
                }
                val summary = op.optString("summary").ifBlank {
                    op.optString("description").lineSequence().firstOrNull().orEmpty()
                }
                result += Operation(
                    id = opId.take(60),
                    method = method.uppercase(),
                    path = path,
                    summary = summary.take(200),
                )
            }
        }
        return result
    }

    fun encode(connectors: List<Connector>): JSONArray = JSONArray().apply {
        connectors.forEach { connector ->
            put(
                JSONObject()
                    .put("id", connector.id)
                    .put("name", connector.name)
                    .put("baseUrl", connector.baseUrl)
                    .put("authHeader", connector.authHeader)
                    .put("authValue", connector.authValue)
                    .put("description", connector.description)
                    .put("authMode", authModeOf(connector))
                    .put("loginUrl", connector.loginUrl)
                    .put("cookieDomains", JSONArray(connector.cookieDomains))
                    .put(
                        "operations",
                        JSONArray().apply {
                            connector.operations.forEach { op ->
                                put(
                                    JSONObject()
                                        .put("id", op.id)
                                        .put("method", op.method)
                                        .put("path", op.path)
                                        .put("summary", op.summary),
                                )
                            }
                        },
                    ),
            )
        }
    }

    private fun decode(raw: String): List<Connector> {
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val ops = obj.optJSONArray("operations")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { o ->
                        Operation(
                            id = o.optString("id"),
                            method = o.optString("method", "GET"),
                            path = o.optString("path"),
                            summary = o.optString("summary"),
                        )
                    }
                }
            }.orEmpty()
            val domains = obj.optJSONArray("cookieDomains")?.let { arr ->
                (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
            }.orEmpty()
            Connector(
                id = obj.optString("id"),
                name = obj.optString("name"),
                baseUrl = obj.optString("baseUrl"),
                authHeader = obj.optString("authHeader"),
                authValue = obj.optString("authValue"),
                operations = ops,
                description = obj.optString("description"),
                authMode = obj.optString("authMode"),
                loginUrl = obj.optString("loginUrl"),
                cookieDomains = domains,
            )
        }
    }

    fun slug(value: String): String {
        val ascii = value.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        // 纯中文名清洗后为空，用哈希兜底；固定的 "conn_x" 会让多个中文连接器互相覆盖。
        return if (ascii.length >= 2) ascii.take(40)
        else "conn_" + Integer.toHexString(value.hashCode()).takeLast(6)
    }

    /** 给模型看的清单；不含 authValue。 */
    fun describe(connectors: List<Connector>): String = buildString {
        if (connectors.isEmpty()) {
            append("（还没有安装任何连接器）")
            return@buildString
        }
        connectors.forEach { connector ->
            append("- ")
            append(connector.id)
            append("（")
            append(connector.name)
            append("）")
            append(connector.baseUrl)
            append("，")
            append(connector.operations.size)
            append(" 个操作")
            if (connector.authHeader.isNotBlank()) append("，需鉴权")
            append("\n")
            connector.operations.take(12).forEach { op ->
                append("    · ")
                append(op.id)
                append(" [")
                append(op.method)
                append(" ")
                append(op.path)
                append("]")
                if (op.summary.isNotBlank()) {
                    append(" ")
                    append(op.summary)
                }
                append("\n")
            }
            if (connector.operations.size > 12) append("    · …还有 ${connector.operations.size - 12} 个\n")
        }
    }
}
