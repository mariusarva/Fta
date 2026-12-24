package io.github.mangi.eta.agent.web

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BingWebSearchTest {
    private val searchUrl = "https://cn.bing.com/search?q=example&mkt=zh-CN"

    @Test
    fun queryIsEncodedWithMarketAndValidated() {
        val query = "  文档 + examples & locale=zh ? # x  "
        val url = BingWebSearch.searchUrl(query, 3).toHttpUrlOrNull()!!
        assertEquals("https", url.scheme)
        assertEquals("cn.bing.com", url.host)
        assertEquals("/search", url.encodedPath)
        assertEquals(setOf("q", "mkt"), url.queryParameterNames)
        assertEquals(query.trim(), url.queryParameter("q"))
        assertEquals("zh-CN", url.queryParameter("mkt"))

        listOf(" ", "x".repeat(2_001), "bad\u0000query", "bad\uD800query").forEach { bad ->
            assertFailure("INVALID_ARGUMENT") { BingWebSearch.searchUrl(bad) }
        }
        assertFailure("INVALID_ARGUMENT") { BingWebSearch.searchUrl("example", 0) }
        assertFailure("INVALID_ARGUMENT") { BingWebSearch.searchUrl("example", 11) }
    }

    @Test
    fun parsesObservedBingMarkupAndDecodesEntities() {
        val html = page(
            result("Eta <b>&amp;</b> 客户端", "https://github.com/example/Eta", "摘要 <b>示例</b> &amp; 指南") +
                "<li class='b_algo'><h2><a href='https://example.test/second'>Second</a></h2><p>Alt structure</p></li>",
        )
        val parsed = BingWebSearch.parse(html, searchUrl)
        assertEquals("bing_html", parsed.provider)
        assertEquals(searchUrl, parsed.searchUrl)
        assertFalse(parsed.limited)
        assertEquals(listOf(
            SearchResult("Eta & 客户端", "https://github.com/example/Eta", "摘要 示例 & 指南"),
            SearchResult("Second", "https://example.test/second", ""),
        ), parsed.results)
    }

    @Test
    fun deduplicatesUrlsSkipsNonHttpLinksAndFiltersAds() {
        val invalid = listOf(
            "javascript:alert(1)", "mailto:a@example.test", "https://user:pass@example.test/",
        )
        val html = page(
            "<li class='b_ad b_algo'><div class='b_algoheader'><a href='https://ad.example.test'><h2>Ad</h2></a></div></li>" +
                result("First", "https://example.test/a", "one") +
                result("Dup", "https://example.test/a", "two") +
                invalid.joinToString("") { result("Bad", it, "") },
        )
        val parsed = BingWebSearch.parse(html, searchUrl, 10)
        assertEquals(listOf("https://example.test/a"), parsed.results.map { it.url })
        assertEquals(invalid.size, parsed.skippedResults)
        assertTrue(parsed.limited)
        assertTrue("invalid_result" in parsed.limitReasons)
    }

    @Test
    fun rejectsNonBingFinalUrlIncludingLookalikeHost() {
        listOf("https://notbing.com/search?q=x", "https://example.test/search", "not a url").forEach { url ->
            assertFailure("SEARCH_PARSE_FAILED") { BingWebSearch.parse(page(result("A", "https://example.test", "")), url) }
        }
        assertEquals("bing_html", BingWebSearch.parse(page(result("A", "https://example.test", "")), "https://www.bing.com/search?q=x").provider)
    }

    @Test
    fun challengeAndRateLimitProduceExplicitErrors() {
        assertFailure("SEARCH_CHALLENGE") {
            BingWebSearch.parse(page("<div id='b_captcha'>Verify you are human</div>"), searchUrl)
        }
        assertFailure("SEARCH_CHALLENGE") {
            BingWebSearch.parse(page("<form action='https://cn.bing.com/captcha/verify'></form>"), searchUrl)
        }
        assertFailure("SEARCH_RATE_LIMITED") {
            BingWebSearch.parse("<title>429 Too Many Requests</title><h1>Too Many Requests</h1>", searchUrl)
        }
    }

    @Test
    fun explicitNoResultsReturnsEmptyOtherwiseThrows() {
        val empty = BingWebSearch.parse(page("<div class='b_no'><p>没有与 example 相关的结果。</p></div>"), searchUrl)
        assertTrue(empty.results.isEmpty())
        assertFalse(empty.limited)
        val emptyText = BingWebSearch.parse(page("<p>No results found for example</p>"), searchUrl)
        assertTrue(emptyText.results.isEmpty())
        assertFalse(emptyText.limited)

        listOf("", "<p>just some random page</p>", result("Broken", "javascript:void(0)", "")).forEach { html ->
            assertFailure("SEARCH_PARSE_FAILED") { BingWebSearch.parse(page(html), searchUrl) }
        }
    }

    @Test
    fun textAndResultLimitsAreReportedWithoutSplittingSurrogates() {
        val html = page(
            result("x".repeat(511) + "😺 tail", "https://example.test/1", "y".repeat(1199) + "😺 tail") +
                result("Second", "https://example.test/2", "") +
                result("Third", "https://example.test/3", ""),
        )
        val parsed = BingWebSearch.parse(html, searchUrl, 2)
        assertEquals(2, parsed.results.size)
        assertEquals(511, parsed.results[0].title.length)
        assertEquals(1199, parsed.results[0].snippet.length)
        assertTrue(parsed.limited)
        assertTrue(parsed.limitReasons.containsAll(listOf("result_limit", "text_limit")))
        assertFailure("SEARCH_RESPONSE_TOO_LARGE") { BingWebSearch.parse("x".repeat(512_001), searchUrl) }
    }

    private fun result(title: String, url: String, snippet: String) =
        "<li class='b_algo'><div class='b_algoheader'><a href='$url'><h2>$title</h2></a></div>" +
            "<div class='b_caption'><p>$snippet</p></div></li>"

    private fun page(body: String) = "<html><head><title>example - 搜索</title></head><body><ol id='b_results'>$body</ol></body></html>"

    private fun assertFailure(code: String, block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected WebSearchException($code)")
        } catch (error: WebSearchException) {
            assertEquals(code, error.code)
        }
    }
}
