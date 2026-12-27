package io.github.mangi.eta.agent.tasklist

import io.github.mangi.eta.agent.tool.AgentTaskItem
import io.github.mangi.eta.agent.tool.AgentTaskStatus
import io.github.mangi.eta.agent.tool.TaskListPolicy
import io.github.mangi.eta.agent.tool.TaskListWriteResult
import io.github.mangi.eta.agent.workflow.WorkflowStore
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 任务清单工具规则单测：全部走 [TaskListPolicy] 纯函数，不碰 Android Context / 磁盘。
 */
class TaskListToolsTest {

    private fun json(raw: String): JSONArray = JSONArray(raw)

    private fun items(count: Int): JSONArray = JSONArray().also { array ->
        (1..count).forEach { index ->
            array.put(
                org.json.JSONObject()
                    .put("id", "s$index")
                    .put("title", "步骤 $index")
                    .put("status", "pending"),
            )
        }
    }

    // ---- P1-5 四态解析 ----

    @Test
    fun taskStatusParsesFourStatesAndLegacySpellings() {
        assertEquals(AgentTaskStatus.PENDING, AgentTaskStatus.from("pending"))
        assertEquals(AgentTaskStatus.IN_PROGRESS, AgentTaskStatus.from("in_progress"))
        assertEquals(AgentTaskStatus.IN_PROGRESS, AgentTaskStatus.from("active"))
        assertEquals(AgentTaskStatus.IN_PROGRESS, AgentTaskStatus.from("running"))
        assertEquals(AgentTaskStatus.COMPLETED, AgentTaskStatus.from("completed"))
        assertEquals(AgentTaskStatus.COMPLETED, AgentTaskStatus.from("done"))
        assertEquals(AgentTaskStatus.BLOCKED, AgentTaskStatus.from("blocked"))
        assertEquals(AgentTaskStatus.BLOCKED, AgentTaskStatus.from("failed"))
        assertEquals(AgentTaskStatus.PENDING, AgentTaskStatus.from("whatever"))
        assertEquals(AgentTaskStatus.PENDING, AgentTaskStatus.from(null))

        // 落盘状态字符串与枚举同口径
        assertEquals(WorkflowStore.STEP_PENDING, WorkflowStore.stepStatusOf("pending"))
        assertEquals(WorkflowStore.STEP_ACTIVE, WorkflowStore.stepStatusOf("active"))
        assertEquals(WorkflowStore.STEP_DONE, WorkflowStore.stepStatusOf("done"))
        assertEquals(WorkflowStore.STEP_BLOCKED, WorkflowStore.stepStatusOf("blocked"))
        assertEquals(WorkflowStore.STEP_BLOCKED, WorkflowStore.stepStatusOf("failed"))
    }

    // ---- P0-3 / P1-8 id 缺省与去重 ----

    @Test
    fun missingIdsFallBackToSequentialDefaults() {
        val parsed = TaskListPolicy.parseItems(
            json("""[{"title":"甲","status":"pending"},{"title":"乙","status":"pending"}]"""),
        )
        assertEquals(listOf("s1", "s2"), parsed.map { it.id })
    }

    @Test
    fun duplicateIdsGetNumericSuffixes() {
        val parsed = TaskListPolicy.parseItems(
            json(
                """[{"id":"t1","title":"甲","status":"pending"},""" +
                    """{"id":"t1","title":"乙","status":"pending"},""" +
                    """{"id":"t1","title":"丙","status":"pending"}]""",
            ),
        )
        assertEquals(listOf("t1", "t1-2", "t1-3"), parsed.map { it.id })
    }

    // ---- P0-3 空表 = clear ----

    @Test
    fun emptyTasksArrayClearsTheList() {
        val result = TaskListPolicy.applySet(
            tasks = json("[]"),
            existing = listOf(AgentTaskItem("s1", "旧步骤", AgentTaskStatus.COMPLETED)),
            currentRevision = 7,
            expectedRevision = null,
        )
        val ok = result as TaskListWriteResult.Ok
        assertTrue(ok.cleared)
        assertTrue(ok.items.isEmpty())
    }

    // ---- P1-7 revision 冲突与 stale 合并 ----

    @Test
    fun futureRevisionIsRejectedAsConflict() {
        val result = TaskListPolicy.applySet(
            tasks = items(2),
            existing = emptyList(),
            currentRevision = 3,
            expectedRevision = 5,
        )
        assertEquals("CHECKLIST_REVISION_CONFLICT", (result as TaskListWriteResult.Failure).code)
    }

    @Test
    fun olderRevisionMergesStaleNotesAndStatusesById() {
        val existing = listOf(
            AgentTaskItem("s1", "步骤 1", AgentTaskStatus.COMPLETED, note = "已跑完"),
            AgentTaskItem("s2", "步骤 2", AgentTaskStatus.IN_PROGRESS, note = "正在跑"),
        )
        val result = TaskListPolicy.applySet(
            tasks = json("""[{"id":"s1","title":"步骤 1","status":"pending"},{"id":"s2","title":"步骤 2","status":"pending"}]"""),
            existing = existing,
            currentRevision = 4,
            expectedRevision = 1,
        )
        val ok = result as TaskListWriteResult.Ok
        assertTrue(ok.staleMerged)
        assertEquals(AgentTaskStatus.COMPLETED, ok.items[0].status)
        assertEquals("已跑完", ok.items[0].note)
        assertEquals(AgentTaskStatus.IN_PROGRESS, ok.items[1].status)
    }

    // ---- P1-8 校验：数量 / 依赖 / 成环 ----

    @Test
    fun stepCountOutsideOneToFortyIsRejected() {
        val tooMany = TaskListPolicy.applySet(items(41), emptyList(), 0, null)
        assertEquals("CHECKLIST_SIZE_INVALID", (tooMany as TaskListWriteResult.Failure).code)

        val forty = TaskListPolicy.applySet(items(40), emptyList(), 0, null)
        val fortyOk = forty as TaskListWriteResult.Ok
        assertEquals(40, fortyOk.items.size)
    }

    @Test
    fun dependencyOnUnknownStepIsRejected() {
        val result = TaskListPolicy.applySet(
            json("""[{"id":"a","title":"A","status":"pending","depends_on":["ghost"]}]"""),
            emptyList(),
            0,
            null,
        )
        assertEquals("CHECKLIST_STEP_UNKNOWN", (result as TaskListWriteResult.Failure).code)
    }

    @Test
    fun dependencyCycleIsRejected() {
        val result = TaskListPolicy.applySet(
            json(
                """[{"id":"a","title":"A","status":"pending","depends_on":["b"]},""" +
                    """{"id":"b","title":"B","status":"pending","depends_on":["a"]}]""",
            ),
            emptyList(),
            0,
            null,
        )
        assertEquals("CHECKLIST_CYCLE", (result as TaskListWriteResult.Failure).code)
        assertTrue(TaskListPolicy.hasCycle(listOf(
            AgentTaskItem("a", "A", dependsOn = listOf("b")),
            AgentTaskItem("b", "B", dependsOn = listOf("a")),
        )))
        assertFalse(TaskListPolicy.hasCycle(listOf(
            AgentTaskItem("a", "A"),
            AgentTaskItem("b", "B", dependsOn = listOf("a")),
        )))
    }

    // ---- P0-3 单步更新保序 ----

    @Test
    fun singleStepUpdateKeepsOrderAndOtherSteps() {
        val existing = listOf(
            AgentTaskItem("a", "甲", AgentTaskStatus.PENDING, note = "旧备注"),
            AgentTaskItem("b", "乙", AgentTaskStatus.IN_PROGRESS, note = "正在做"),
            AgentTaskItem("c", "丙", AgentTaskStatus.COMPLETED, note = "已完成"),
        )
        val result = TaskListPolicy.applyUpdateStep(
            existing = existing,
            stepId = "b",
            title = null,
            status = AgentTaskStatus.COMPLETED,
            note = "做完了",
            hasNote = true,
            currentRevision = 2,
            expectedRevision = 2,
        )
        val ok = result as TaskListWriteResult.Ok
        assertEquals(listOf("a", "b", "c"), ok.items.map { it.id })
        assertEquals(AgentTaskStatus.PENDING, ok.items[0].status)
        assertEquals("旧备注", ok.items[0].note)
        assertEquals(AgentTaskStatus.COMPLETED, ok.items[1].status)
        assertEquals("做完了", ok.items[1].note)
        assertEquals(AgentTaskStatus.COMPLETED, ok.items[2].status)
    }

    @Test
    fun singleStepUpdateMatchesByTitleThenFailsUnknown() {
        val existing = listOf(AgentTaskItem("a", "甲", AgentTaskStatus.PENDING))
        val byTitle = TaskListPolicy.applyUpdateStep(
            existing = existing,
            stepId = "not-exist",
            title = "甲",
            status = AgentTaskStatus.BLOCKED,
            note = null,
            hasNote = false,
            currentRevision = 1,
            expectedRevision = null,
        )
        val byTitleOk = byTitle as TaskListWriteResult.Ok
        assertEquals(AgentTaskStatus.BLOCKED, byTitleOk.items.single().status)

        val unknown = TaskListPolicy.applyUpdateStep(
            existing = existing,
            stepId = "zzz",
            title = "不存在",
            status = AgentTaskStatus.COMPLETED,
            note = null,
            hasNote = false,
            currentRevision = 1,
            expectedRevision = null,
        )
        assertEquals("CHECKLIST_STEP_UNKNOWN", (unknown as TaskListWriteResult.Failure).code)
    }

    // ---- P1-8 同一时刻最多一个 in_progress ----

    @Test
    fun extraInProgressStepsAreDemotedToPending() {
        val parsed = TaskListPolicy.applySet(
            json(
                """[{"id":"a","title":"A","status":"in_progress"},""" +
                    """{"id":"b","title":"B","status":"in_progress"},""" +
                    """{"id":"c","title":"C","status":"completed"}]""",
            ),
            emptyList(),
            0,
            null,
        )
        val parsedOk = parsed as TaskListWriteResult.Ok
        assertEquals(AgentTaskStatus.IN_PROGRESS, parsedOk.items[0].status)
        assertEquals(AgentTaskStatus.PENDING, parsedOk.items[1].status)
        assertEquals(AgentTaskStatus.COMPLETED, parsedOk.items[2].status)

        // 单步更新把另一个步骤拉成 in_progress：保新点的那一步，旧的降级
        val updated = TaskListPolicy.applyUpdateStep(
            existing = listOf(
                AgentTaskItem("a", "A", AgentTaskStatus.IN_PROGRESS),
                AgentTaskItem("b", "B", AgentTaskStatus.PENDING),
            ),
            stepId = "b",
            title = null,
            status = AgentTaskStatus.IN_PROGRESS,
            note = null,
            hasNote = false,
            currentRevision = 1,
            expectedRevision = null,
        )
        val updatedOk = updated as TaskListWriteResult.Ok
        assertEquals(AgentTaskStatus.PENDING, updatedOk.items[0].status)
        assertEquals(AgentTaskStatus.IN_PROGRESS, updatedOk.items[1].status)
    }
}
