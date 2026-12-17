package io.github.mangi.eta.agent.approval

/**
 * 审批策略引擎：纯函数，不碰 Android API，方便单测。
 *
 * 三档模式的行为：
 * - 完全访问：只拦硬红线，其余一律放行
 * - 智能审批：只读放行；写入、破坏性、凭据、系统级先问
 * - 手动审批：只读放行；其余全部先问
 *
 * 硬红线优先于任何模式：命中即拒绝，且不给用户批准入口。
 */
internal object PolicyEngine {

    /** 工作区 shell：危险命令已由硬红线覆盖，智能审批下不值得每次都打断。 */
    private val shellTools = setOf("terminal", "terminal_job", "terminal_daemon")

    fun evaluate(
        toolName: String,
        argumentsJson: String,
        mode: AgentPermissionMode,
    ): PolicyVerdict {
        val assessment = ApprovalRules.assess(toolName, argumentsJson)
        if (assessment.redLine != null) {
            return PolicyVerdict.Deny(
                code = "HARD_RED_LINE",
                message = "该操作命中硬红线（${assessment.redLine}），已拒绝执行",
            )
        }
        return when (mode) {
            AgentPermissionMode.FULL_ACCESS -> PolicyVerdict.Allow
            AgentPermissionMode.SMART_APPROVAL -> when {
                assessment.risk.allowedInSmartMode -> PolicyVerdict.Allow
                toolName in shellTools -> PolicyVerdict.Allow
                else -> PolicyVerdict.AskUser(assessment)
            }
            AgentPermissionMode.MANUAL_APPROVAL ->
                if (assessment.risk == ApprovalRisk.SAFE) PolicyVerdict.Allow
                else PolicyVerdict.AskUser(assessment)
        }
    }

    /**
     * 待审时给用户看的参数摘要。
     *
     * 之前直接把整段 JSON 铺出来：一条 shell 命令会折六七行，还带 \n、\" 转义，
     * 用户根本看不出要干什么。现在按工具类型只取关键字段（命令 / 路径 / 检索词），
     * 其余情况才退回到压缩后的 JSON。
     */
    fun summarizeArguments(toolName: String, argumentsJson: String, limit: Int = 160): String {
        val raw = argumentsJson.ifBlank { "{}" }
        val obj = runCatching { org.json.JSONObject(raw) }.getOrNull()
        if (obj == null || obj.length() == 0) return "（无参数）"
        val primary = when (toolName) {
            "terminal", "terminal_job", "terminal_daemon" -> obj.optString("command").trim()
            "write_file", "edit_file", "read_file", "stat_file", "list_directory", "glob_files", "grep_files" ->
                obj.optString("path").trim()
            "connector_call" -> listOf(obj.optString("connector_id"), obj.optString("operation_id"))
                .filter { it.isNotBlank() }.joinToString(" / ")
            "connector_install" -> listOf(obj.optString("name"), obj.optString("base_url"))
                .filter { it.isNotBlank() }.joinToString(" · ")
            "kb_ingest" -> obj.optString("title").trim()
            "kb_search" -> obj.optString("query").trim()
            else -> ""
        }
        if (primary.isNotBlank()) {
            // JSONObject 已处理转义，这里的换行是真实换行；只取首行并截断。
            val firstLine = primary.lineSequence().first().trim()
            return if (firstLine.length <= limit) firstLine else firstLine.take(limit) + "…"
        }
        val compact = raw.replace(Regex("\\s+"), " ").trim()
        return if (compact.length <= limit) compact else compact.take(limit) + "…"
    }
}
