package io.github.mangi.eta.agent.model.format

/**
 * 参考来源的归一化：过滤非 HTTP(S)、按 URL 去重、限制条数与长度。
 *
 * 与旧版本的区别：**不再把角标拼进正文**。旧实现往文本里插 `[[n]](url)`，
 * 复制正文会带出一串链接，而且模型自带的假链接也会被当成来源。
 * 现在只产出 [CitationSource] 列表，交给 UI 的 [MessageSourcesPill] 展示。
 */
internal object CitationFormatter {
    const val MAX_SOURCES = 64
    private const val MAX_URL_CHARS = 2048
    private const val MAX_TITLE_CHARS = 240
    private val WHITESPACE_REGEX = Regex("\\s+")

    /** 去重并裁剪；先出现的先保留，同 URL 后到的非空标题可以补上。 */
    fun normalize(sources: Iterable<CitationSource>): List<CitationSource> {
        val seen = LinkedHashMap<String, CitationSource>()
        for (source in sources) {
            if (seen.size >= MAX_SOURCES) break
            val url = source.url.trim()
            if (url.length > MAX_URL_CHARS || !isHttpUrl(url)) continue
            val title = normalizeTitle(source.title)
            val existing = seen[url]
            if (existing == null) {
                seen[url] = CitationSource(url = url, title = title)
            } else if (existing.title.isBlank() && title.isNotBlank()) {
                seen[url] = existing.copy(title = title)
            }
        }
        return seen.values.toList()
    }

    /** 合并两批来源，保持「先出现的在前」。 */
    fun merge(first: List<CitationSource>, second: List<CitationSource>): List<CitationSource> {
        if (first.isEmpty()) return normalize(second)
        if (second.isEmpty()) return normalize(first)
        return normalize(first + second)
    }

    private fun isHttpUrl(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

    private fun normalizeTitle(raw: String): String =
        raw.replace(WHITESPACE_REGEX, " ").trim().take(MAX_TITLE_CHARS)
}
