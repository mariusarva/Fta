package io.github.mangi.eta.agent.model.format

import kotlinx.serialization.Serializable

/**
 * 回答里引用的一条参考来源。
 *
 * 与旧实现（把 `[[1]](url)` 角标直接插进正文）不同，这里只保留结构化字段：
 * 正文保持干净，来源由 UI 单独展示成可点开的列表。
 *
 * 来源有两个出处：
 * 1. provider 返回的引用标注（Gemini 的 `url_citation`、OpenAI Responses 的 `annotations`）；
 * 2. 本地 `web_search` / `fetch_url` 工具的真实返回（不依赖模型自己写链接）。
 */
@Serializable
data class CitationSource(
    val url: String,
    val title: String = "",
)
