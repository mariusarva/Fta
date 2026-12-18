package io.github.mangi.eta.agent.connector

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

/**
 * 自定义网站连接器：只需要站点名称与登录页链接。
 * 自动提取 Cookie 根域，生成一个带登录态的「抓取页面」连接器，不依赖插件运行时。
 */
internal object CustomWebConnectorGenerator {
    private val SECOND_LEVEL_PUBLIC_SUFFIXES = setOf(
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn",
        "co.jp", "ne.jp", "or.jp",
        "co.uk", "org.uk", "ac.uk",
        "com.hk", "com.tw", "com.sg", "co.kr", "com.au", "com.br",
    )

    fun rootDomain(host: String): String {
        val parts = host.lowercase(Locale.ROOT).trimEnd('.').split('.')
        if (parts.size <= 2) return parts.joinToString(".")
        val lastTwo = parts.takeLast(2).joinToString(".")
        return if (lastTwo in SECOND_LEVEL_PUBLIC_SUFFIXES && parts.size >= 3) {
            parts.takeLast(3).joinToString(".")
        } else {
            lastTwo
        }
    }

    fun generate(
        rawName: String,
        rawLoginUrl: String,
        rawDescription: String = "",
    ): ConnectorRegistry.Connector {
        val cleanName = rawName.trim().take(48)
        require(cleanName.isNotEmpty()) { "请输入站点名称" }
        val normalized = normalizeUrl(rawLoginUrl) ?: throw IllegalArgumentException("请输入合法的 http:// 或 https:// 登录网址")
        val parsed = normalized.toHttpUrlOrNull() ?: throw IllegalArgumentException("无法解析网站地址，请检查格式")
        val host = parsed.host.lowercase(Locale.ROOT).trimEnd('.')
        require(host.isNotBlank() && (!host.contains(".."))) { "网址域名格式不合法" }
        val root = rootDomain(host)
        val domains = buildList {
            add(root)
            if (host != root) add(host)
        }
        val slug = root.replace(Regex("[^a-z0-9]"), "_").trim('_').take(28).ifEmpty { "site" }
        val id = "web_$slug"
        val description = rawDescription.trim().take(200).ifEmpty {
            "自定义网站连接器（$host）：在登录页登录后，用 web_fetch_page 携带 Cookie 抓取本站页面。"
        }
        val origin = "${parsed.scheme}://$host"
        return ConnectorRegistry.Connector(
            id = id,
            name = cleanName,
            baseUrl = origin,
            authHeader = "",
            authValue = "",
            operations = listOf(
                ConnectorRegistry.Operation(
                    id = ConnectorRegistry.WEB_FETCH_OPERATION,
                    method = "GET",
                    path = "/",
                    summary = "抓取 $host 指定 URL 的页面（带登录态 Cookie）",
                ),
            ),
            description = description,
            authMode = ConnectorRegistry.AUTH_COOKIE,
            loginUrl = normalized,
            cookieDomains = domains,
        )
    }

    private fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val parsed = withScheme.toHttpUrlOrNull() ?: return null
        if (parsed.host.isBlank()) return null
        return parsed.toString()
    }
}
