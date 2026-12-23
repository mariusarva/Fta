package io.github.mangi.eta.agent.connector

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import io.github.mangi.eta.agent.model.AgentToolSchema
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * 三个固定工具：安装连接器、列出连接器、调用某个操作。
 *
 * 不给每个 operation 生成独立工具名——`AgentToolRequirements` 要求先登记，
 * 动态名没法登记；固定三个工具只需要登记三处，也不会把工具列表撑爆。
 */
internal object ConnectorTools {
    const val INSTALL = "connector_install"
    const val LIST = "connector_list"
    const val CALL = "connector_call"

    val names = setOf(INSTALL, LIST, CALL)

    private const val MAX_RESPONSE_CHARS = 12_000
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; 25113PN0EC) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private fun applySiteHeaders(
        request: Request.Builder,
        baseUrl: String,
        accept: String = "application/json, text/plain;q=0.9, */*;q=0.8",
    ) {
        val origin = baseUrl.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}/" } ?: return
        request.header("User-Agent", BROWSER_UA)
        request.header("Accept", accept)
        request.header("Accept-Language", "zh-CN,zh;q=0.9")
        request.header("Referer", origin)
        request.header("Origin", origin.trimEnd('/'))
    }

    fun cookiePresent(context: Context, connector: ConnectorRegistry.Connector): Boolean =
        runCatching { CookieManager.getInstance().getCookie(connector.baseUrl) }
            .getOrNull()?.isNotBlank() == true

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = INSTALL,
                description = "安装一个 OpenAPI 服务为连接器。提供 base_url 与 OpenAPI 文档" +
                    "（直接贴 openapi_json，或给 openapi_url 由本工具下载）。同名会覆盖。" +
                    "装好后用 connector_list 看有哪些操作，用 connector_call 调用。",
                parameters = JSONObject().put("type", "object").put(
                    "properties",
                    JSONObject()
                        .put("name", JSONObject().put("type", "string").put("description", "连接器名称，如 天气 API"))
                        .put("base_url", JSONObject().put("type", "string").put("description", "服务根地址，如 https://api.example.com"))
                        .put("openapi_json", JSONObject().put("type", "string").put("description", "OpenAPI/Swagger 文档内容"))
                        .put("openapi_url", JSONObject().put("type", "string").put("description", "或给出文档地址，由工具下载"))
                        .put("auth_header", JSONObject().put("type", "string").put("description", "鉴权头名，如 Authorization"))
                        .put("auth_token", JSONObject().put("type", "string").put("description", "鉴权头值，如 Bearer xxx")),
                ).put("required", JSONArray().put("name").put("base_url")),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = LIST,
                description = "列出已安装的连接器及其可用操作（不含凭据）。",
                parameters = JSONObject().put("type", "object").put("properties", JSONObject()),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = CALL,
                description = "调用连接器的一个操作。路径参数与查询/正文参数都放在 arguments 里：\n" +
                    "路径里的 {id} 会用 arguments.id 替换；GET/DELETE 的剩余字段拼成查询串；" +
                    "其余方法把剩余字段作为 JSON 正文。返回响应正文（超长会截断）。",
                parameters = JSONObject().put("type", "object").put(
                    "properties",
                    JSONObject()
                        .put("connector_id", JSONObject().put("type", "string").put("description", "连接器 id 或名称"))
                        .put("operation_id", JSONObject().put("type", "string").put("description", "操作 id"))
                        .put("arguments", JSONObject().put("type", "object").put("description", "该操作的参数")),
                ).put("required", JSONArray().put("connector_id").put("operation_id")),
            ),
        )
    }

    fun execute(context: Context, toolName: String, args: JSONObject): JSONObject = runCatching {
        when (toolName) {
            INSTALL -> install(context, args)
            LIST -> JSONObject().put("ok", true)
                .put("connectors", JSONArray().apply { ConnectorRegistry.list(context).forEach { put(it.id) } })
                .put("detail", ConnectorRegistry.describe(ConnectorRegistry.list(context)))
            else -> call(context, args)
        }
    }.getOrElse { JSONObject().put("ok", false).put("error", it.message ?: "connector 工具失败") }

    private fun install(context: Context, args: JSONObject): JSONObject {
        val name = args.optString("name").takeIf { it.isNotBlank() }
            ?: return JSONObject().put("ok", false).put("error", "name 必填")
        val baseUrl = args.optString("base_url").takeIf { it.isNotBlank() }
            ?: return JSONObject().put("ok", false).put("error", "base_url 必填")
        var doc = args.optString("openapi_json").takeIf { it.isNotBlank() }
        if (doc == null) {
            val url = args.optString("openapi_url").takeIf { it.isNotBlank() }
                ?: return JSONObject().put("ok", false).put("error", "openapi_json 或 openapi_url 至少给一个")
            doc = runCatching { fetchText(url) }.getOrElse {
                return JSONObject().put("ok", false).put("error", "下载 OpenAPI 失败：${it.message}")
            }
        }
        val connector = ConnectorRegistry.install(
            context, name, baseUrl, doc,
            args.optString("auth_header").takeIf { it.isNotBlank() },
            args.optString("auth_token").takeIf { it.isNotBlank() },
        )
        return JSONObject().put("ok", true)
            .put("connector_id", connector.id)
            .put("operations", connector.operations.size)
            .put("detail", ConnectorRegistry.describe(listOf(connector)))
    }

    private fun call(context: Context, args: JSONObject): JSONObject {
        val connectorId = args.optString("connector_id").takeIf { it.isNotBlank() }
            ?: return JSONObject().put("ok", false).put("error", "connector_id 必填")
        val opId = args.optString("operation_id").takeIf { it.isNotBlank() }
            ?: return JSONObject().put("ok", false).put("error", "operation_id 必填")
        val connector = ConnectorRegistry.find(context, connectorId)
            ?: return JSONObject().put("ok", false).put("error", "连接器不存在：$connectorId")
        val op = connector.operations.firstOrNull { it.id == opId }
            ?: return JSONObject().put("ok", false)
                .put("error", "操作不存在：$opId")
                .put("available", JSONArray(connector.operations.map { it.id }))
        if (op.id == ConnectorRegistry.WEB_FETCH_OPERATION) {
            return fetchWeb(context, connector, args)
        }

        val params = args.optJSONObject("arguments") ?: JSONObject()
        var path = op.path
        val remaining = JSONObject()
        val keys = params.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = params.opt(key)
            if (path.contains("{$key}")) {
                path = path.replace("{$key}", Uri.encode(value?.toString().orEmpty()))
            } else {
                remaining.put(key, value)
            }
        }
        val urlBuilder = (connector.baseUrl + path).let { runCatching { it.toHttpUrl() }.getOrNull() }
            ?: return JSONObject().put("ok", false).put("error", "URL 无效：${connector.baseUrl}$path")
        val builder = urlBuilder.newBuilder()
        if (op.method == "GET" || op.method == "DELETE") {
            val queryKeys = remaining.keys()
            while (queryKeys.hasNext()) {
                val key = queryKeys.next()
                builder.addQueryParameter(key, remaining.opt(key)?.toString().orEmpty())
            }
        }
        val requestUrl = builder.build().toString()
        val request = Request.Builder().url(requestUrl)
        attachAuth(context, connector, request, requestUrl)
        applySiteHeaders(request, connector.baseUrl)
        when (op.method) {
            "GET" -> request.get()
            "DELETE" -> request.delete()
            else -> request.method(op.method, remaining.toString().toRequestBody(jsonMedia))
        }
        return executeRequest(request.build())
    }

    private fun fetchWeb(context: Context, connector: ConnectorRegistry.Connector, args: JSONObject): JSONObject {
        val raw = args.optString("url").trim().ifBlank { connector.baseUrl.trimEnd('/') + "/" }
        val target = if (raw.startsWith("http://") || raw.startsWith("https://")) {
            raw
        } else {
            connector.baseUrl.trimEnd('/') + "/" + raw.trimStart('/')
        }
        val url = target.toHttpUrlOrNull()
            ?: return JSONObject().put("ok", false).put("error", "URL 无效：$target")
        val host = url.host.lowercase()
        val baseHost = runCatching { connector.baseUrl.toHttpUrl().host.lowercase() }.getOrNull()
        val allowed = host == baseHost || connector.cookieDomains.any { domain ->
            val d = domain.lowercase().trimStart('.')
            host == d || host.endsWith(".$d")
        }
        if (!allowed) {
            return JSONObject().put("ok", false)
                .put("error", "只允许访问该连接器的站点域名：${connector.cookieDomains.joinToString()}")
        }
        val request = Request.Builder().url(url)
        attachAuth(context, connector, request, url.toString())
        applySiteHeaders(
            request,
            connector.baseUrl,
            "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8",
        )
        return executeRequest(request.get().build())
    }

    private fun attachAuth(
        context: Context,
        connector: ConnectorRegistry.Connector,
        request: Request.Builder,
        url: String,
    ) {
        when (ConnectorRegistry.authModeOf(connector)) {
            ConnectorRegistry.AUTH_COOKIE -> {
                val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
                if (cookie.isNotBlank()) request.header("Cookie", cookie)
            }
            ConnectorRegistry.AUTH_HEADER -> {
                if (connector.authHeader.isNotBlank()) request.header(connector.authHeader, connector.authValue)
            }
        }
    }

    private fun executeRequest(request: Request): JSONObject {
        runCatching { CookieManager.getInstance().flush() }
        return client.newCall(request).execute().use { response ->
            val text = response.body.string().orEmpty()
            val looksHtml = text.trimStart().startsWith("<")
            if (!response.isSuccessful || looksHtml) {
                val reason = when (response.code) {
                    412 -> "站点风控拦截（412）"
                    403 -> "站点拒绝（403）：缺少 Referer/UA 或登录态无效"
                    401 -> "鉴权失败（401）：检查凭据或重新登录"
                    else -> "HTTP ${response.code}"
                }
                return@use JSONObject().put("ok", false).put("status", response.code)
                    .put("error", "$reason" + if (looksHtml) "，返回 HTML 而非 JSON" else "")
                    .put("snippet", text.take(200))
            }
            JSONObject().put("ok", true).put("status", response.code)
                .put(
                    "body",
                    if (text.length <= MAX_RESPONSE_CHARS) text
                    else text.take(MAX_RESPONSE_CHARS) + "\n…（已截断，共 ${text.length} 字符）",
                )
        }
    }

    private fun fetchText(url: String): String {
        require(url.startsWith("http://") || url.startsWith("https://")) { "URL 必须是 http(s)" }
        val request = Request.Builder().url(url).get().build()
        return client.newCall(request).execute().use { response ->
            require(response.isSuccessful) { "HTTP ${response.code}" }
            response.body.string().orEmpty()
        }
    }
}
