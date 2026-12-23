package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentOrchestratorTest {
    private fun tool(name: String): JSONObject = JSONObject().put(
        "type", "function"
    ).put(
        "function", JSONObject().put("name", name).put("description", name)
            .put("parameters", JSONObject().put("type", "object"))
    )

    private fun names(tools: JSONArray): List<String> = (0 until tools.length()).map {
        tools.getJSONObject(it).getJSONObject("function").getString("name")
    }

    @Test
    fun plannerKeepsOnlyReadOnlyToolsAndAppendsHandoffOnce() {
        val input = JSONArray()
        listOf("get_current_context", "read_file", "terminal", "write_file", "ask_user", "app_inspect", "read_file")
            .forEach { input.put(tool(it)) }
        val out = names(AgentOrchestrator.filterPlannerTools(input))
        assertEquals(listOf("get_current_context", "read_file", "app_inspect", AgentOrchestrator.HANDOFF_TOOL_NAME), out)
    }

    @Test
    fun executorDropsHandoffAndInteractiveToolsAndAppendsReport() {
        val input = JSONArray()
        listOf(
            "terminal", "write_file", "ask_user", "ask_user_question", "subagent", "subagent_profile",
            AgentOrchestrator.HANDOFF_TOOL_NAME, "terminal"
        ).forEach { input.put(tool(it)) }
        val out = names(AgentOrchestrator.filterExecutorTools(input))
        assertEquals(listOf("terminal", "write_file", AgentOrchestrator.REPORT_TOOL_NAME), out)
    }

    @Test
    fun handoffSchemaCarriesVerificationAndReplanConditions() {
        val fn = AgentOrchestrator.plannerToolSchema().getJSONObject("function")
        assertEquals(AgentOrchestrator.HANDOFF_TOOL_NAME, fn.getString("name"))
        val params = fn.getJSONObject("parameters")
        val props = params.getJSONObject("properties")
        assertTrue(props.has("goal"))
        assertTrue(props.has("plan"))
        assertTrue(props.has("steps"))
        assertTrue(props.has("verification"))
        assertTrue(props.has("replan_conditions"))
        val required = (0 until params.getJSONArray("required").length()).map { params.getJSONArray("required").getString(it) }
        assertEquals(listOf("goal", "plan"), required)
    }

    @Test
    fun reportSchemaOnlyAllowsDoneOrBlocked() {
        val fn = AgentOrchestrator.reportToolSchema().getJSONObject("function")
        assertEquals(AgentOrchestrator.REPORT_TOOL_NAME, fn.getString("name"))
        val status = fn.getJSONObject("parameters").getJSONObject("properties").getJSONObject("status")
        val values = (0 until status.getJSONArray("enum").length()).map { status.getJSONArray("enum").getString(it) }
        assertEquals(listOf("done", "blocked"), values)
    }

    @Test
    fun executorPromptRendersVerificationAndReplanConditions() {
        val prompt = AgentOrchestrator.executorPrompt(
            goal = "修构建",
            plan = "改文件再编译",
            steps = listOf("改 A.kt", "跑 gradle"),
            verification = "gradle 通过",
            replanConditions = listOf("依赖缺失", "路径不存在"),
        )
        assertTrue(prompt.contains("目标：修构建"))
        assertTrue(prompt.contains("1. 改 A.kt"))
        assertTrue(prompt.contains("2. 跑 gradle"))
        assertTrue(prompt.contains("验收标准：gradle 通过"))
        assertTrue(prompt.contains("- 依赖缺失"))
        assertTrue(prompt.contains("- 路径不存在"))
        assertTrue(prompt.contains("status=blocked"))
        assertFalse(prompt.contains("<orchestrator_planner_mode>"))
    }

    @Test
    fun plannerGuidanceMentionsBothToolsAndSimpleQuestionShortcut() {
        val guidance = AgentOrchestrator.plannerGuidance()
        assertTrue(guidance.contains(AgentOrchestrator.HANDOFF_TOOL_NAME))
        assertTrue(guidance.contains(AgentOrchestrator.REPORT_TOOL_NAME))
        assertTrue(guidance.contains("规划层"))
        assertTrue(guidance.contains("直接回答"))
    }

    @Test
    fun roundToolCatalogListsToolsAndPhaseRule() {
        val planner = AgentOrchestrator.roundToolCatalog(setOf("read_file", "get_current_context"), "planner")
        assertTrue(planner.startsWith(AgentOrchestrator.ROUND_CATALOG_START))
        assertTrue(planner.contains("本轮可用工具：get_current_context, read_file"))
        assertTrue(planner.contains(AgentOrchestrator.HANDOFF_TOOL_NAME))
        assertFalse(planner.contains("terminal"))

        val executor = AgentOrchestrator.roundToolCatalog(setOf("terminal", "write_file"), "executor")
        assertTrue(executor.contains("本轮可用工具：terminal, write_file"))
        assertTrue(executor.contains(AgentOrchestrator.REPORT_TOOL_NAME))
    }

    @Test
    fun unavailableToolMessageKeepsCodeAndCarriesAvailableListAndNextStep() {
        val message = AgentOrchestrator.unavailableToolMessage(
            toolName = "terminal",
            code = "TOOL_NOT_AVAILABLE",
            availableNames = setOf("read_file", "get_current_context"),
            consolidationHint = "「tap」已合并到 pointer（action=tap）；",
            mode = "planner",
        )
        assertTrue(message.contains("code=TOOL_NOT_AVAILABLE"))
        assertTrue(message.contains("tool=terminal"))
        assertTrue(message.contains("本轮可用：get_current_context, read_file"))
        assertTrue(message.contains(AgentOrchestrator.HANDOFF_TOOL_NAME))
        assertTrue(message.contains("pointer（action=tap）"))

        val executor = AgentOrchestrator.unavailableToolMessage(
            toolName = "terminal",
            code = "TOOL_NOT_AVAILABLE",
            availableNames = setOf("report_to_planner"),
            mode = "executor",
        )
        assertTrue(executor.contains(AgentOrchestrator.REPORT_TOOL_NAME))
    }
}
