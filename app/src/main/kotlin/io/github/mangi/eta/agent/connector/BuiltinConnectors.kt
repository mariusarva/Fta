package io.github.mangi.eta.agent.connector

import android.content.Context

/** 连接器中心内置模板：一键启用，免手写 OpenAPI。 */
internal data class BuiltinConnectorTemplate(
    val id: String,
    val name: String,
    val description: String,
    val baseUrl: String,
    val authMode: String,
    val defaultAuthHeader: String = "",
    val loginUrl: String = "",
    val cookieDomains: List<String> = emptyList(),
    val operations: List<ConnectorRegistry.Operation>,
)

internal object BuiltinConnectors {
    private val webFetch = ConnectorRegistry.Operation(
        id = ConnectorRegistry.WEB_FETCH_OPERATION,
        method = "GET",
        path = "/",
        summary = "抓取指定 URL 的页面正文（带登录态 Cookie）",
    )

    val all: List<BuiltinConnectorTemplate> by lazy {
        listOf(github(), pixiv(), bilibili(), xiaohongshu())
    }

    fun findById(id: String): BuiltinConnectorTemplate? = all.firstOrNull { it.id == id }

    fun enable(context: Context, templateId: String): ConnectorRegistry.Connector? {
        val template = findById(templateId) ?: return null
        val existing = ConnectorRegistry.find(context, template.id)
        val connector = ConnectorRegistry.Connector(
            id = template.id,
            name = template.name,
            baseUrl = template.baseUrl,
            authHeader = existing?.authHeader?.takeIf { it.isNotBlank() } ?: template.defaultAuthHeader,
            authValue = existing?.authValue.orEmpty(),
            operations = template.operations,
            description = template.description,
            authMode = template.authMode,
            loginUrl = template.loginUrl,
            cookieDomains = template.cookieDomains,
        )
        ConnectorRegistry.upsert(context, connector)
        return connector
    }

    private fun github() = BuiltinConnectorTemplate(
        id = "builtin_github",
        name = "GitHub",
        description = "GitHub REST API：账号信息、仓库列表、仓库搜索。在「凭据」里填 Personal Access Token（Bearer xxx）。",
        baseUrl = "https://api.github.com",
        authMode = ConnectorRegistry.AUTH_HEADER,
        defaultAuthHeader = "Authorization",
        operations = listOf(
            ConnectorRegistry.Operation("github_get_user", "GET", "/user", "当前登录用户信息"),
            ConnectorRegistry.Operation("github_list_repos", "GET", "/users/{username}/repos", "某用户的仓库列表"),
            ConnectorRegistry.Operation("github_search_repos", "GET", "/search/repositories", "搜索仓库（query 传 q=关键词）"),
        ),
    )

    private fun pixiv() = BuiltinConnectorTemplate(
        id = "builtin_pixiv",
        name = "Pixiv 插画",
        description = "Pixiv 插画搜索与详情，需先在登录页登录（Cookie 仅保存在本机 WebView）。",
        baseUrl = "https://www.pixiv.net",
        authMode = ConnectorRegistry.AUTH_COOKIE,
        loginUrl = "https://accounts.pixiv.net/login",
        cookieDomains = listOf("pixiv.net", "www.pixiv.net", "pximg.net", "i.pximg.net"),
        operations = listOf(
            ConnectorRegistry.Operation("pixiv_search", "GET", "/ajax/search/artworks/{keyword}", "搜索插画（附带登录态，返回 JSON）"),
            ConnectorRegistry.Operation("pixiv_illust", "GET", "/ajax/illust/{id}", "读取插画详情 JSON"),
            webFetch,
        ),
    )

    private fun bilibili() = BuiltinConnectorTemplate(
        id = "builtin_bilibili",
        name = "哔哩哔哩",
        description = "B 站视频搜索与视频详情；登录后附带 SESSDATA 会话。",
        baseUrl = "https://api.bilibili.com",
        authMode = ConnectorRegistry.AUTH_COOKIE,
        loginUrl = "https://passport.bilibili.com/login",
        cookieDomains = listOf("bilibili.com", "api.bilibili.com", "passport.bilibili.com"),
        operations = listOf(
            ConnectorRegistry.Operation("bili_search", "GET", "/x/web-interface/search/type", "搜索视频（query 传 search_type=video&keyword=关键词）"),
            ConnectorRegistry.Operation("bili_video_info", "GET", "/x/web-interface/view", "视频详情（query 传 bvid=BV号）"),
            webFetch,
        ),
    )

    private fun xiaohongshu() = BuiltinConnectorTemplate(
        id = "builtin_xiaohongshu",
        name = "小红书",
        description = "小红书网页版登录后抓取页面；按关键词搜索请配合 image_search 或 browser_use。",
        baseUrl = "https://www.xiaohongshu.com",
        authMode = ConnectorRegistry.AUTH_COOKIE,
        loginUrl = "https://www.xiaohongshu.com/explore",
        cookieDomains = listOf("xiaohongshu.com", "www.xiaohongshu.com"),
        operations = listOf(
            ConnectorRegistry.Operation(
                ConnectorRegistry.WEB_FETCH_OPERATION,
                "GET",
                "/",
                "抓取小红书页面 HTML（带登录态 Cookie）",
            ),
        ),
    )
}
