package io.github.mangi.eta.agent.web

import java.util.Locale
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

internal object BingWebSearch {
    const val PROVIDER = "bing_html"
    private const val MAX_QUERY_CHARS = 2_000
    private const val MAX_URL_CHARS = 8_192
    private const val MAX_HTML_CHARS = 512_000
    private const val MAX_TITLE_CHARS = 512
    private const val MAX_SNIPPET_CHARS = 1_200
    private const val MAX_RESULT_CHARS = 24_000
    private const val MAX_RESULT_BLOCKS = 100
    private const val SEARCH_ENDPOINT = "https://cn.bing.com/search"
    private val NO_RESULTS_REGEX = Regex(
        "没有.{0,12}结果|找不到.{0,12}结果|无相关结果|no results found|there are no results",
        RegexOption.IGNORE_CASE,
    )

    fun searchUrl(query: String, maxResults: Int = 5): String {
        validateLimit(maxResults)
        if (query.isBlank() || query.length > MAX_QUERY_CHARS || '\u0000' in query ||
            !Charsets.UTF_8.newEncoder().canEncode(query)
        ) fail("INVALID_ARGUMENT", "query 必须为 1 到 2000 个字符的有效文本")
        val url = requireNotNull(SEARCH_ENDPOINT.toHttpUrlOrNull()).newBuilder()
            .addQueryParameter("q", query.trim())
            .addQueryParameter("mkt", "zh-CN")
            .build().toString()
        if (url.length > MAX_URL_CHARS) fail("INVALID_ARGUMENT", "查询编码后的网址超过长度限制，请缩短 query")
        return url
    }

    fun parse(
        html: String,
        finalUrl: String,
        maxResults: Int = 5,
        ensureActive: () -> Unit = {},
    ): SearchPage {
        validateLimit(maxResults)
        ensureActive()
        if (html.length > MAX_HTML_CHARS) fail("SEARCH_RESPONSE_TOO_LARGE", "Bing 搜索页面超过解析大小限制")
        val base = httpUrl(finalUrl)?.takeIf { isSearchHost(it.host) }
            ?: fail("SEARCH_PARSE_FAILED", "搜索响应没有来自 Bing 站点")
        val document = Jsoup.parse(html, base.toString())
        ensureActive()
        if (document.selectFirst("#b_captcha, .b_captcha, #challenge-form, .anomaly-modal__modal") != null ||
            document.select("form[action]").any { form ->
                val action = form.attr("action").lowercase(Locale.ROOT)
                action.contains("captcha") || action.contains("challenge") || action.contains("anomaly")
            }
        ) fail("SEARCH_CHALLENGE", "Bing 搜索要求人工验证，请稍后重试")
        if (rateLimited(document)) fail("SEARCH_RATE_LIMITED", "Bing 搜索暂时限制请求，请稍后重试")

        val blocks = document.select("li.b_algo")
            .filterNot { it.hasClass("b_ad") || it.hasClass("b_ans") || it.selectFirst(".b_ad") != null }
        val reasons = linkedSetOf<String>()
        if (blocks.size > MAX_RESULT_BLOCKS) reasons += "scan_limit"
        val results = mutableListOf<SearchResult>()
        val seen = hashSetOf<String>()
        var skipped = 0
        var chars = 0
        for (block in blocks.take(MAX_RESULT_BLOCKS)) {
            ensureActive()
            val anchor = resultAnchor(block)
            val url = anchor?.attr("href")?.let { resultUrl(it, base) }
            val rawTitle = (anchor?.selectFirst("h2") ?: anchor)?.text().orEmpty().trim()
            if (url == null || rawTitle.isBlank()) {
                skipped++
                reasons += "invalid_result"
                continue
            }
            if (!seen.add(url)) continue
            if (results.size >= maxResults) {
                reasons += "result_limit"
                continue
            }
            val rawSnippet = (block.selectFirst(".b_caption p") ?: block.selectFirst(".b_caption"))
                ?.text().orEmpty().trim()
            val title = takeCompleteCharacters(rawTitle, MAX_TITLE_CHARS)
            val snippet = takeCompleteCharacters(rawSnippet, MAX_SNIPPET_CHARS)
            if (title.length != rawTitle.length || snippet.length != rawSnippet.length) reasons += "text_limit"
            val cost = title.length + snippet.length + url.length
            if (chars + cost > MAX_RESULT_CHARS) {
                reasons += "output_limit"
                continue
            }
            results += SearchResult(title, url, snippet)
            chars += cost
        }
        if (results.isEmpty()) {
            val emptyNotice = document.selectFirst(".b_no, #b_no")?.takeIf { it.text().isNotBlank() }
            val textNotice = NO_RESULTS_REGEX.containsMatchIn(document.body()?.text().orEmpty())
            if (blocks.isNotEmpty() || (emptyNotice == null && !textNotice)) {
                fail("SEARCH_PARSE_FAILED", "Bing 未识别到搜索结果或明确的无结果提示，页面结构可能已变化")
            }
        }
        ensureActive()
        return SearchPage(PROVIDER, base.toString(), results, reasons.isNotEmpty(),
            limitReasons = reasons.toList(), skippedResults = skipped)
    }

    private fun resultAnchor(block: Element): Element? =
        block.selectFirst(".b_algoheader a[href]")
            ?: block.selectFirst("h2 a[href]")
            ?: block.selectFirst("h2")?.parent()?.let { parent ->
                if (parent is Element && parent.tagName() == "a" && parent.hasAttr("href")) parent else null
            }

    private fun resultUrl(href: String, base: HttpUrl): String? {
        if (href.isBlank() || href.length > MAX_URL_CHARS || href.any { it == '\r' || it == '\n' || it == '\u0000' }) return null
        val resolved = base.resolve(href) ?: return null
        val url = httpUrl(resolved.toString()) ?: return null
        if (url.scheme != "http" && url.scheme != "https") return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        return url.toString().takeIf { it.length <= MAX_URL_CHARS }
    }

    private fun httpUrl(value: String): HttpUrl? {
        if (value.length > MAX_URL_CHARS || value.any { it == '\r' || it == '\n' || it == '\u0000' }) return null
        return value.toHttpUrlOrNull()
    }

    private fun isSearchHost(host: String): Boolean =
        host == "bing.com" || host.endsWith(".bing.com")

    private fun rateLimited(document: Document): Boolean {
        val headings = listOf(document.title()) + document.select("h1, .error-title, #error-title").map { it.text() }
        return headings.any { text ->
            val normalized = text.trim().lowercase(Locale.ROOT)
            normalized == "too many requests" || normalized == "429 too many requests" ||
                normalized == "rate limit exceeded" || normalized == "rate limited"
        }
    }

    private fun validateLimit(maxResults: Int) {
        if (maxResults !in 1..10) fail("INVALID_ARGUMENT", "max_results 必须为 1 到 10")
    }

    private fun fail(code: String, message: String): Nothing = throw WebSearchException(code, message)
}
