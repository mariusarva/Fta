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
        explicitUserIntentText: String = "",
        origin: PolicyOrigin = PolicyOrigin.LOCAL_USER,
    ): PolicyVerdict {
        val assessment = ApprovalRules.assess(toolName, argumentsJson)
        if (assessment.redLine != null) {
            return PolicyVerdict.Deny(
                code = "HARD_RED_LINE",
                message = "该操作命中硬红线（${assessment.redLine}），已拒绝执行",
            )
        }
        // 四红线场景检测（移植自 Nexo HardRedLineDetector）：命中即强制弹确认，且不进入“本次任务允许”自动放行。
        val request = buildPolicyRequest(toolName, argumentsJson, assessment, explicitUserIntentText, origin)
        val sceneRedLine = HardRedLineDetector.detect(request)
        if (sceneRedLine != null) {
            val risk = when (sceneRedLine) {
                HardRedLine.MASS_IRREVERSIBLE_DESTRUCTION -> ApprovalRisk.DESTRUCTIVE
                HardRedLine.SENSITIVE_DATA_EXTERNAL_EGRESS -> ApprovalRisk.CREDENTIAL
                else -> ApprovalRisk.SENSITIVE_WRITE
            }
            return PolicyVerdict.AskUser(
                ApprovalAssessment(risk, sceneRedLine.reason(), redLine = sceneRedLine.displayLabel),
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

    private val guiActionTools = setOf(
        "pointer", "element", "input", "tap", "tap_element", "tap_area", "long_press", "swipe",
        "press_key", "type_text", "input_text", "set_clipboard",
    )
    private val egressTools = setOf(
        "fetch_url", "web_search", "image_search", "download_url", "connector_call",
    )

    private fun buildPolicyRequest(
        toolName: String,
        argumentsJson: String,
        assessment: ApprovalAssessment,
        explicitUserIntentText: String,
        origin: PolicyOrigin,
    ): PolicyRequest {
        val obj = runCatching { org.json.JSONObject(argumentsJson.ifBlank { "{}" }) }.getOrNull()
        fun pick(vararg keys: String): String? {
            if (obj == null) return null
            for (key in keys) {
                val value = obj.optString(key, "").trim()
                if (value.isNotEmpty()) return value
            }
            return null
        }
        val targetPackage = pick("package_name", "package", "app_package", "target_package")
        val buttonLabel = pick("text", "label", "content_description", "description", "button_text")
        val urlOrRecipient = pick("url", "to", "recipient", "email", "phone", "address")
        val risk = when (assessment.risk) {
            ApprovalRisk.SAFE, ApprovalRisk.SENSITIVE_READ -> PolicyRisk.READ_ONLY
            ApprovalRisk.DESTRUCTIVE -> PolicyRisk.HIGH_RISK_IRREVERSIBLE
            else -> PolicyRisk.STANDARD_WRITE
        }
        val effectClass = when {
            risk == PolicyRisk.READ_ONLY -> EffectClass.READ
            toolName in egressTools || toolName.startsWith("mcp_") -> EffectClass.EXTERNAL_SIDE_EFFECT
            assessment.risk == ApprovalRisk.DESTRUCTIVE -> EffectClass.DESTRUCTIVE
            toolName in guiActionTools -> EffectClass.GUI_ACTION
            else -> EffectClass.REVERSIBLE_WRITE
        }
        return PolicyRequest(
            origin = origin,
            actionName = toolName,
            risk = risk,
            effectClass = effectClass,
            dataSensitivity = DataSensitivityClassifier.classifyTool(toolName, argumentsJson),
            target = buttonLabel ?: targetPackage ?: urlOrRecipient.orEmpty(),
            argumentsSummary = argumentsJson,
            targetPackage = targetPackage,
            buttonOrControlLabel = buttonLabel,
            urlOrRecipient = urlOrRecipient,
            explicitUserIntentText = explicitUserIntentText,
        )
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
            "kb_read_section", "kb_table_query", "kb_table_upsert" ->
                listOf(obj.optString("id"), obj.optString("section"), obj.optString("table")).filter { it.isNotBlank() }.joinToString(" / ")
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
