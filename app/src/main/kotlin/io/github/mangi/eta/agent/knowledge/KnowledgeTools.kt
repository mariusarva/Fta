package io.github.mangi.eta.agent.knowledge

import android.content.Context
import io.github.mangi.eta.agent.model.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/** 知识库工具面：收录、检索、列目录。 */
internal object KnowledgeTools {
    const val INGEST = "kb_ingest"
    const val SEARCH = "kb_search"
    const val LIST = "kb_list"

    val names = setOf(INGEST, SEARCH, LIST)

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = INGEST,
                description = "把一段资料收录进本地知识库，之后用 kb_search 检索。同名会覆盖。" +
                    "适合长期要反复查的参考：接口文档、项目约定、排查记录。",
                parameters = JSONObject().put("type", "object").put(
                    "properties",
                    JSONObject()
                        .put("title", JSONObject().put("type", "string").put("description", "文档标题，也是默认 id"))
                        .put("content", JSONObject().put("type", "string").put("description", "正文，纯文本或 Markdown"))
                        .put("id", JSONObject().put("type", "string").put("description", "可选，自定义 id")),
                ).put("required", JSONArray().put("title").put("content")),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = SEARCH,
                description = "在知识库里按关键词检索，返回最相关的片段。中文按二元组匹配，英文按词匹配。",
                parameters = JSONObject().put("type", "object").put(
                    "properties",
                    JSONObject()
                        .put("query", JSONObject().put("type", "string").put("description", "检索词"))
                        .put("limit", JSONObject().put("type", "integer").put("description", "返回条数，默认 5")),
                ).put("required", JSONArray().put("query")),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = LIST,
                description = "列出知识库里的所有文档标题。",
                parameters = JSONObject().put("type", "object").put("properties", JSONObject()),
            ),
        )
    }

    fun execute(context: Context, toolName: String, args: JSONObject): JSONObject = runCatching {
        when (toolName) {
            INGEST -> {
                val title = args.optString("title").takeIf { it.isNotBlank() }
                    ?: return failure("title 必填")
                val content = args.optString("content").takeIf { it.isNotBlank() }
                    ?: return failure("content 必填")
                KnowledgeBase.ingest(context, title, content, args.optString("id").takeIf { it.isNotBlank() })
            }
            SEARCH -> {
                val query = args.optString("query").takeIf { it.isNotBlank() }
                    ?: return failure("query 必填")
                val limit = if (args.has("limit")) args.optInt("limit", 5) else 5
                val hits = KnowledgeBase.search(context, query, limit)
                JSONObject().put("ok", true).put("count", hits.size)
                    .put("hits", KnowledgeBase.encodeHits(hits))
            }
            else -> {
                val docs = KnowledgeBase.list(context)
                JSONObject().put("ok", true).put("count", docs.size)
                    .put("documents", JSONArray().apply {
                        docs.forEach { (id, title) ->
                            put(JSONObject().put("id", id).put("title", title))
                        }
                    })
            }
        }
    }.getOrElse { failure(it.message ?: "知识库工具失败") }

    private fun failure(message: String): JSONObject =
        JSONObject().put("ok", false).put("error", message)
}
