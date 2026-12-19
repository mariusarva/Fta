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
    const val READ_SECTION = "kb_read_section"
    const val TABLE_QUERY = "kb_table_query"
    const val TABLE_UPSERT = "kb_table_upsert"

    val names = setOf(INGEST, SEARCH, LIST, READ_SECTION, TABLE_QUERY, TABLE_UPSERT)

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
        tools.put(
            AgentToolSchema.function(
                name = READ_SECTION,
                description = "读取知识库文档的章节目录或某一章节正文。section 为空返回目录；否则按序号(0 起)或标题关键字定位。",
                parameters = JSONObject().put("type", "object").put(
                    "properties",
                    JSONObject()
                        .put("id", JSONObject().put("type", "string").put("description", "文档 id 或标题"))
                        .put("section", JSONObject().put("type", "string").put("description", "章节序号或标题关键字；留空返回目录")),
                ).put("required", JSONArray().put("id")),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = TABLE_QUERY,
                description = "查询知识库文档里的微表（Markdown 表格解析或 kb_table_upsert 写入）。table 可为序号/表 id/标题；query 按关键词过滤行。",
                parameters = JSONObject().put("type", "object").put(
                    "properties",
                    JSONObject()
                        .put("id", JSONObject().put("type", "string").put("description", "文档 id 或标题"))
                        .put("table", JSONObject().put("type", "string").put("description", "表序号/表 id/标题关键字"))
                        .put("query", JSONObject().put("type", "string").put("description", "可选，关键词过滤"))
                        .put("limit", JSONObject().put("type", "integer").put("description", "最多返回行数，默认 20")),
                ).put("required", JSONArray().put("id")),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = TABLE_UPSERT,
                description = "向知识库文档的微表追加或覆盖行。table 为空时用第 0 张表，不存在则新建。headers 可选；replace=true 覆盖整表行。",
                parameters = JSONObject().put("type", "object").put(
                    "properties",
                    JSONObject()
                        .put("id", JSONObject().put("type", "string").put("description", "文档 id 或标题"))
                        .put("table", JSONObject().put("type", "string").put("description", "表序号/表 id/标题；不存在则新建"))
                        .put("headers", JSONObject().put("type", "array").put("description", "表头字符串数组")
                            .put("items", JSONObject().put("type", "string")))
                        .put("rows", JSONObject().put("type", "array").put("description", "行数组，每行是字符串数组")
                            .put("items", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))))
                        .put("replace", JSONObject().put("type", "boolean").put("description", "true 覆盖整表行，默认 false 追加")),
                ).put("required", JSONArray().put("id").put("rows")),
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
            READ_SECTION -> {
                val docRef = args.optString("id").takeIf { it.isNotBlank() }
                    ?: return failure("id 必填")
                KnowledgeBase.readSection(context, resolveDocId(context, docRef), args.optString("section"))
            }
            TABLE_QUERY -> {
                val docRef = args.optString("id").takeIf { it.isNotBlank() }
                    ?: return failure("id 必填")
                KnowledgeBase.tableQuery(
                    context,
                    resolveDocId(context, docRef),
                    args.optString("table"),
                    args.optString("query"),
                    args.optInt("limit", 20),
                )
            }
            TABLE_UPSERT -> {
                val docRef = args.optString("id").takeIf { it.isNotBlank() }
                    ?: return failure("id 必填")
                val rows = args.optJSONArray("rows") ?: return failure("rows 必填")
                KnowledgeBase.tableUpsert(
                    context,
                    resolveDocId(context, docRef),
                    args.optString("table"),
                    args.optJSONArray("headers"),
                    rows,
                    args.optBoolean("replace", false),
                )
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

    /** 先按 id 精确匹配；找不到时按标题匹配（同名/标题都接受）。 */
    private fun resolveDocId(context: Context, ref: String): String {
        val direct = io.github.mangi.eta.agent.knowledge.KnowledgeBase.exists(context, ref)
        if (direct) return ref
        val byTitle = io.github.mangi.eta.agent.knowledge.KnowledgeBase.list(context)
            .firstOrNull { (_, title) -> title.equals(ref, ignoreCase = true) || title.contains(ref, ignoreCase = true) }
        return byTitle?.first ?: ref
    }

    private fun failure(message: String): JSONObject =
        JSONObject().put("ok", false).put("error", message)
}
