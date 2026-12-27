package io.github.mangi.eta.agent.workflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `WorkflowRequirements` 纯函数单测（org.json + 纯 JVM，不碰 Context）。 */
class WorkflowRequirementsTest {

    @Test
    fun criteriaExtractsListItemsAndDropsEmptyResult() {
        val request = "把配置改完\n- 构建通过\n1. 单测全绿\n说明文字\n2、真机跑一次"
        assertEquals(listOf("构建通过", "单测全绿", "真机跑一次"), WorkflowRequirements.criteria(request))
        assertTrue(WorkflowRequirements.criteria("没有列表的一段话").isEmpty())
    }

    @Test
    fun modifiesPlanDetectsRevisionIntent() {
        assertTrue(WorkflowRequirements.modifiesPlan("把第 2 步改成导出日志"))
        assertTrue(WorkflowRequirements.modifiesPlan("调整一下计划"))
        assertFalse(WorkflowRequirements.modifiesPlan("帮我查一下今天的天气"))
    }

    @Test
    fun structuredPlanParsesNumberedStepsWithVerification() {
        val body = """
            ## 执行计划
            1. 读取配置文件
            核验：核对 diff 输出
            2. 改写参数
            核验：跑单测确认通过
        """.trimIndent()
        val steps = WorkflowRequirements.structuredPlan(body)
        assertEquals(2, steps!!.length())
        assertEquals("s1", steps.getJSONObject(0).getString("id"))
        assertEquals("读取配置文件", steps.getJSONObject(0).getString("title"))
        assertEquals("核对 diff 输出", steps.getJSONObject(0).getString("verification"))
        assertEquals("s2", steps.getJSONObject(1).getString("id"))
        assertEquals("跑单测确认通过", steps.getJSONObject(1).getString("verification"))
    }

    @Test
    fun structuredPlanRejectsPlaceholderVerification() {
        val body = "1. 读取配置\n核验：核对执行结果"
        assertNull(WorkflowRequirements.structuredPlan(body))
    }

    @Test
    fun structuredPlanRejectsNonActionTitle() {
        val body = "1. 无法执行\n核验：核对 diff 输出"
        assertNull(WorkflowRequirements.structuredPlan(body))
    }

    @Test
    fun structuredPlanRejectsMoreThanFortySteps() {
        val body = (1..41).joinToString("\n") { index ->
            "$index. 步骤$index 处理文件\n核验：检查步骤$index 的输出"
        }
        assertNull(WorkflowRequirements.structuredPlan(body))
    }

    @Test
    fun isExecutableReviewRequiresActionableTitleAndConcreteCheck() {
        val good = listOf(
            WorkflowStore.WorkflowStep("s1", "读取配置", verification = "核对 diff 输出"),
            WorkflowStore.WorkflowStep("s2", "改写参数", verification = "跑单测确认通过"),
        )
        assertTrue(WorkflowRequirements.isExecutableReview(good))
        assertFalse(
            WorkflowRequirements.isExecutableReview(
                listOf(WorkflowStore.WorkflowStep("s1", "读取配置", verification = "核对执行结果")),
            ),
        )
        assertFalse(
            WorkflowRequirements.isExecutableReview(
                listOf(WorkflowStore.WorkflowStep("s1", "无法执行", verification = "核对 diff 输出")),
            ),
        )
        assertFalse(WorkflowRequirements.isExecutableReview(emptyList()))
    }

    @Test
    fun projectionUsesSavedStepsWhenPresent() {
        val saved = listOf(
            WorkflowStore.WorkflowStep(
                id = "keep-me",
                title = "步骤 1",
                description = "读配置",
                verification = "核对输出",
                dependsOn = listOf("s0"),
                requiredCapabilities = listOf("net"),
                effectClass = "READ",
                estimatedCost = "low",
                reversible = true,
            ),
        )
        val array = WorkflowRequirements.projection("1. 别的标题", saved)
        assertEquals(1, array.length())
        val item = array.getJSONObject(0)
        assertEquals("keep-me", item.getString("id"))
        assertEquals("步骤 1", item.getString("title"))
        assertEquals("核对输出", item.getString("verification"))
        assertEquals("READ", item.getString("effect"))
        assertEquals("low", item.getString("estimated_cost"))
        assertEquals(true, item.getBoolean("reversible"))
        assertEquals("s0", item.getJSONArray("depends_on").getString(0))
    }

    @Test
    fun projectionFallsBackToMarkdownListItems() {
        val array = WorkflowRequirements.projection("- 读取配置\n- 改写参数", null)
        assertEquals(2, array.length())
        assertEquals("s1", array.getJSONObject(0).getString("id"))
        assertEquals("读取配置", array.getJSONObject(0).getString("title"))
        assertEquals("核对实际结果", array.getJSONObject(0).getString("verification"))
        assertEquals("s2", array.getJSONObject(1).getString("id"))
    }

    @Test
    fun executionObjectiveStripsPlanRequestTailAndFallsBackToTitles() {
        val steps = listOf(
            WorkflowStore.WorkflowStep("s1", "读取配置", description = "读 yaml"),
            WorkflowStore.WorkflowStep("s2", "改写参数"),
        )
        val objective = WorkflowRequirements.executionObjective(steps, "先出计划给我看，改完配置")
        assertEquals("改完配置\n读取配置 读 yaml\n改写参数 ", objective)

        val fallback = WorkflowRequirements.executionObjective(steps, null)
        assertEquals("读取配置 读 yaml\n改写参数 ", fallback)
    }
}
