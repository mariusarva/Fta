package io.github.mangi.eta.agent.model.provider.gemini

import io.github.mangi.eta.agent.model.format.CitationFormatter
import io.github.mangi.eta.agent.model.format.CitationSource
import org.json.JSONArray

internal object GeminiCitationFormatter {
    /**
     * 只抽来源，不改正文。
     *
     * 旧实现要把 Gemini 的**字节**偏移换算成字符偏移再往文本里插角标，
     * 换算一旦失败就整体降级成末尾列表；现在偏移完全不用了，
     * 少一段容易出错的逻辑，正文也不会被污染。
     */
    fun extract(annotations: JSONArray): List<CitationSource> {
        if (annotations.length() == 0) return emptyList()
        val sources = (0 until annotations.length()).mapNotNull { index ->
            val annotation = annotations.optJSONObject(index) ?: return@mapNotNull null
            if (annotation.optString("type") != "url_citation") return@mapNotNull null
            CitationSource(
                url = annotation.optString("url"),
                title = annotation.optString("title"),
            )
        }
        return CitationFormatter.normalize(sources)
    }
}
