package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * 双阶段编排器（简化版）：规划层只读摸底并冻结方案 → handoff_to_executor 交接 →
 * 执行层在同 run 内用完整工具落地 → report_to_planner 汇报收尾。
 */
internal object AgentOrchestrator {
    const val PREF_KEY = "agent_two_phase_orchestrator"
    const val HANDOFF_TOOL_NAME = "handoff_to_executor"
    const val REPORT_TOOL_NAME = "report_to_planner"

    private val PLANNER_READ_ONLY_EXTRA = setOf(
        "conversation_history", "read_image", "skills_search", "skills_inspect",
        "skills_list", "skills_read", "skills_read_resource", "skills_list_curated",
        "skills_inspect_github", "grep_files", "glob_files", "list_directory",
        "read_file", "stat_file", "web_search", "fetch_url", "get_current_context",
        "device_info", "personal_search", "personal_activity", "memory_get",
        "kb_search", "kb_list", "kb_read_section", "kb_table_query", "app_inspect",
    )

    private val EXECUTOR_FORBIDDEN = setOf(
        HANDOFF_TOOL_NAME, "ask_user", "ask_user_question", "subagent", "subagent_profile",
    )

    fun plannerGuidance(): String = buildString {
        appendLine("<orchestrator_planner_mode>")
        appendLine("当前会话已开启「双阶段编排」：你担任规划层（Planner），负责只读摸底、方案决策与交接。")
        appendLine("- 规划阶段只开放只读工具与 $HANDOFF_TOOL_NAME；禁止直接写文件、运行写命令或操作手机界面。")
        appendLine("- 简单闲聊或只读工具即可回答的问题，直接回答，不要调用 $HANDOFF_TOOL_NAME。")
        appendLine("- 需要修改/执行的任务：先用只读工具确认路径与现状，再调用 $HANDOFF_TOOL_NAME，把完整冻结方案（goal / plan / steps）交给执行层；执行层看不到规划过程，必须写清精确路径、改法、命令与约束。")
        appendLine("- 执行层完成后会调用 $REPORT_TOOL_NAME 汇报，你基于其摘要向用户给出最终结论。")
        appendLine("- 按阶段切片派发：涉及环境/工具安装 + 改代码 + 写脚本 + 编译验错的重型任务，优先拆成聚焦的多次交接（如先改代码、再构建验证），不要把重活全塞进单次派发。")
        appendLine("- 断点续接不返工：若执行层因轮次上限或插话暂停回交，先核对已完成步骤与工具轨迹，下一次 $HANDOFF_TOOL_NAME 只派发尚未完成的增量步骤，绝不从头重复已完成工作。")
        appendLine("</orchestrator_planner_mode>")
    }.trim()

    fun executorPrompt(
        goal: String,
        plan: String,
        steps: List<String>,
        verification: String = "",
        replanConditions: List<String> = emptyList(),
    ): String = buildString {
        appendLine("【执行层任务】现在进入双阶段编排的执行层（Executor）。")
        if (goal.isNotBlank()) appendLine("目标：$goal")
        if (plan.isNotBlank()) appendLine("冻结方案：\n$plan")
        if (steps.isNotEmpty()) {
            appendLine("步骤：")
            steps.forEachIndexed { index, step -> appendLine("${index + 1}. $step") }
        }
        if (verification.isNotBlank()) appendLine("验收标准：$verification")
        if (replanConditions.isNotEmpty()) {
            appendLine("遇到以下情况立即停止并调用 $REPORT_TOOL_NAME 汇报 status=blocked 交回规划层：")
            replanConditions.forEach { appendLine("- $it") }
        }
        appendLine("请严格按方案执行；完成后调用 $REPORT_TOOL_NAME 汇报 status 与 summary，不要向用户直接提问。")
    }.trim()

    fun plannerToolSchema(): JSONObject = AgentToolSchema.function(
        name = HANDOFF_TOOL_NAME,
        description = "把冻结后的完整可执行方案交给执行层落地。规划阶段只读，不能直接写文件或操作设备。",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put("goal", JSONObject().put("type", "string").put("description", "一句话核心目标"))
                    .put("plan", JSONObject().put("type", "string").put("description", "完整可执行方案：精确路径、改法、命令与约束"))
                    .put(
                        "steps",
                        JSONObject()
                            .put("type", "array")
                            .put("items", JSONObject().put("type", "string"))
                            .put("description", "执行步骤列表"),
                    )
                    .put(
                        "verification",
                        JSONObject().put("type", "string").put("description", "验收标准：执行层完成后如何验证结果"),
                    )
                    .put(
                        "replan_conditions",
                        JSONObject()
                            .put("type", "array")
                            .put("items", JSONObject().put("type", "string"))
                            .put("description", "需要停止并交回规划层复审的条件列表"),
                    ),
            )
            .put("required", JSONArray().put("goal").put("plan")),
    )

    fun reportToolSchema(): JSONObject = AgentToolSchema.function(
        name = REPORT_TOOL_NAME,
        description = "执行层完成或被阻塞后向规划层汇报结果。",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put("status", JSONObject().put("type", "string").put("enum", JSONArray().put("done").put("blocked")))
                    .put("summary", JSONObject().put("type", "string").put("description", "结果摘要")),
            )
            .put("required", JSONArray().put("status").put("summary")),
    )

    const val ROUND_CATALOG_START = "<round_tool_catalog>"
    const val ROUND_CATALOG_END = "</round_tool_catalog>"

    /**
     * 每轮注入系统提示的「本轮可用工具」目录块：模型只能看到本轮真正可调用的名字，
     * 与 tools 数组同源（都由 roundTools 推导），避免规划层直接发 terminal/写文件再去硬碰错误码。
     */
    fun roundToolCatalog(toolNames: Collection<String>, mode: String): String {
        val names = toolNames.sorted().joinToString(", ")
        val rule = when (mode) {
            "planner" ->
                "只能调用该列表中的工具；需要终端、写文件或操作手机等执行动作时，先调用 $HANDOFF_TOOL_NAME 把冻结方案交给执行层。"
            "executor" ->
                "只能调用该列表中的工具；执行完成后调用 $REPORT_TOOL_NAME 汇报 status 与 summary。"
            else -> "只能调用该列表中的工具；调用列表外的工具会返回 code=TOOL_NOT_AVAILABLE 且本轮不会中断。"
        }
        return buildString {
            appendLine(ROUND_CATALOG_START)
            appendLine("本轮可用工具：$names")
            appendLine("规则：$rule")
            appendLine(ROUND_CATALOG_END)
        }.trim()
    }

    /** 不在本轮目录里的工具调用统一走这条可恢复文案：保留兼容 code，同时给出可用列表与下一步动作。 */
    fun unavailableToolMessage(
        toolName: String,
        code: String,
        availableNames: Collection<String>,
        consolidationHint: String = "",
        mode: String = "off",
    ): String {
        val available = availableNames.sorted().joinToString(", ")
        val next = when (mode) {
            "planner" -> "本轮为规划层（只读），如需写文件、运行命令或操作手机，请调用 $HANDOFF_TOOL_NAME 把方案交给执行层。"
            "executor" -> "本轮为执行层，请改用列表内的工具；完成后调用 $REPORT_TOOL_NAME 汇报。"
            else -> "请改用本轮可用工具重新发起调用。"
        }
        return "${consolidationHint}该工具本轮不可用（code=$code，tool=$toolName）。本轮可用：$available。$next"
    }

    private fun toolName(obj: JSONObject): String? =
        obj.optJSONObject("function")?.optString("name")?.takeIf { it.isNotBlank() }

    fun filterPlannerTools(tools: JSONArray): JSONArray = JSONArray().also { out ->
        val seen = mutableSetOf<String>()
        for (i in 0 until tools.length()) {
            val obj = tools.optJSONObject(i) ?: continue
            val name = toolName(obj) ?: continue
            if (name in PLANNER_READ_ONLY_EXTRA || name in AgentLoop.CONCURRENT_READ_ONLY_TOOLS) {
                if (seen.add(name)) out.put(obj)
            }
        }
        if (seen.add(HANDOFF_TOOL_NAME)) out.put(plannerToolSchema())
    }

    fun filterExecutorTools(tools: JSONArray): JSONArray = JSONArray().also { out ->
        val seen = mutableSetOf<String>()
        for (i in 0 until tools.length()) {
            val obj = tools.optJSONObject(i) ?: continue
            val name = toolName(obj) ?: continue
            if (name !in EXECUTOR_FORBIDDEN && seen.add(name)) out.put(obj)
        }
        if (seen.add(REPORT_TOOL_NAME)) out.put(reportToolSchema())
    }
}
