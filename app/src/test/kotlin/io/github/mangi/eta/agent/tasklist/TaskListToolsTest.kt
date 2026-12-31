package io.github.mangi.eta.agent.tasklist

import io.github.mangi.eta.agent.tool.AgentTaskItem
import io.github.mangi.eta.agent.tool.AgentTaskStatus
import io.github.mangi.eta.agent.tool.TaskListPolicy
import io.github.mangi.eta.agent.tool.TaskListWriteResult
import io.github.mangi.eta.agent.tool.toTaskItem
import io.github.mangi.eta.agent.tool.toWorkflowStep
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

    // ---- Nexo 数据层对齐：步骤新字段 / 状态口径 / 落盘路径迁移 / propose ----

    @Test
    fun workflowStepRoundTripsNexoFields() {
        val steps = listOf(
            WorkflowStore.WorkflowStep(
                id = "s1",
                title = "读文件",
                status = WorkflowStore.STEP_ACTIVE,
                note = "正在读",
                description = "读取配置",
                verification = "核对 diff 输出",
                dependsOn = emptyList(),
                requiredCapabilities = listOf("file_read"),
                effectClass = "READ",
                estimatedCost = "low",
                reversible = true,
                evidenceRef = "e3",
                recoveryVerification = "true",
            ),
        )
        val encoded = WorkflowStore.encodeSteps(steps)
        val item = encoded.getJSONObject(0)
        // 对外状态写 Nexo 口径 pending|running|done|blocked
        assertEquals("running", item.getString("status"))
        // note / detail 双写
        assertEquals("正在读", item.getString("note"))
        assertEquals("正在读", item.getString("detail"))
        assertEquals("[\"file_read\"]", item.getJSONArray("required_capabilities").toString())
        assertEquals("READ", item.getString("effect"))
        assertEquals("low", item.getString("estimated_cost"))
        assertTrue(item.getBoolean("reversible"))
        assertEquals("e3", item.getString("evidence_ref"))
        assertTrue(item.getBoolean("recovery_verification"))

        val parsed = WorkflowStore.parseSteps(encoded).single()
        assertEquals(WorkflowStore.STEP_ACTIVE, parsed.status)
        assertEquals("正在读", parsed.note)
        assertEquals(listOf("file_read"), parsed.requiredCapabilities)
        assertEquals("READ", parsed.effectClass)
        assertEquals("low", parsed.estimatedCost)
        assertEquals(true, parsed.reversible)
        assertEquals("e3", parsed.evidenceRef)
        assertEquals("true", parsed.recoveryVerification)
    }

    @Test
    fun legacyStatusAndDetailSpellingsAreNormalized() {
        val legacy = JSONArray(
            """[{"id":"a","title":"甲","status":"completed","note":"旧备注"},""" +
                """{"id":"b","title":"乙","status":"in_progress","detail":"Nexo detail"},""" +
                """{"id":"c","title":"丙","status":"failed"},""" +
                """{"id":"d","title":"丁","status":"active","recovery_verification":true}]""",
        )
        val parsed = WorkflowStore.parseSteps(legacy)
        assertEquals(WorkflowStore.STEP_DONE, parsed[0].status)
        assertEquals("旧备注", parsed[0].note)
        assertEquals(WorkflowStore.STEP_ACTIVE, parsed[1].status)
        assertEquals("Nexo detail", parsed[1].note)
        assertEquals(WorkflowStore.STEP_BLOCKED, parsed[2].status)
        assertEquals(WorkflowStore.STEP_ACTIVE, parsed[3].status)
        assertEquals("true", parsed[3].recoveryVerification)
        // 对外状态映射回四态
        assertEquals("done", WorkflowStore.externalStatus(parsed[0].status))
        assertEquals("running", WorkflowStore.externalStatus(parsed[1].status))
        assertEquals("blocked", WorkflowStore.externalStatus(parsed[2].status))
        assertEquals("pending", WorkflowStore.externalStatus("whatever"))
    }

    @Test
    fun stateFileUsesWorkflowStateDirAndMigratesLegacy() {
        val filesDir = java.io.File(
            System.getProperty("java.io.tmpdir"),
            "eta-workflow-test-" + System.nanoTime(),
        ).apply { mkdirs() }
        try {
            val target = WorkflowStore.stateFile(filesDir, "conv-1")
            val legacy = WorkflowStore.legacyStateFile(filesDir, "conv-1")
            assertEquals("workflow-state", target.parentFile.name)
            assertEquals("conv-1.json", target.name)
            assertEquals("workflow", legacy.parentFile.name)
            assertFalse(target.exists())

            legacy.parentFile.mkdirs()
            legacy.writeText(
                """{"revision":7,"steps":[{"id":"s1","title":"旧步骤","status":"completed"}]}""",
                Charsets.UTF_8,
            )
            val root = WorkflowStore.readWithMigration(target, legacy)
            assertEquals(7L, root.getLong("revision"))
            // 迁移：回写新路径，旧文件保留
            assertTrue(target.isFile)
            assertTrue(legacy.isFile)
            assertEquals(root.toString(), org.json.JSONObject(target.readText(Charsets.UTF_8)).toString())
            // 二次读走新文件
            target.writeText("""{"revision":9,"steps":[]}""", Charsets.UTF_8)
            val again = WorkflowStore.readWithMigration(target, legacy)
            assertEquals(9L, again.getLong("revision"))
            // 两条都不存在：空 JSON
            assertEquals(0, WorkflowStore.readWithMigration(
                WorkflowStore.stateFile(filesDir, "conv-2"),
                WorkflowStore.legacyStateFile(filesDir, "conv-2"),
            ).length())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun buildSetStepsInheritsByTitleAndOverridesExplicitFields() {
        val existing = listOf(
            WorkflowStore.WorkflowStep(
                id = "keep-me",
                title = "步骤 1",
                status = WorkflowStore.STEP_DONE,
                note = "已跑完",
                requiredCapabilities = listOf("net"),
                effectClass = "READ",
            ),
        )
        val array = JSONArray(
            """["步骤 1",{"title":"步骤 2","verification":"核对输出","effect":"REVERSIBLE_WRITE","reversible":false},""" +
                """{"id":"x","title":"步骤 3","status":"running","required_capabilities":["gui"],"estimated_cost":"high"}]""",
        )
        val steps = WorkflowStore.buildSetSteps(array, existing)
        assertEquals(3, steps.size)
        // 字符串元素按标题继承旧 id / 能力，但进度类字段（status / note）一律重置
        assertEquals("keep-me", steps[0].id)
        assertEquals(WorkflowStore.STEP_PENDING, steps[0].status)
        assertEquals("", steps[0].note)
        assertEquals(listOf("net"), steps[0].requiredCapabilities)
        assertEquals("READ", steps[0].effectClass)
        // 对象元素缺 id：自动 s2，新字段解析
        assertEquals("s2", steps[1].id)
        assertEquals("REVERSIBLE_WRITE", steps[1].effectClass)
        assertEquals(false, steps[1].reversible)
        assertEquals("核对输出", steps[1].verification)
        // 显式 id + status + 能力
        assertEquals("x", steps[2].id)
        assertEquals(WorkflowStore.STEP_ACTIVE, steps[2].status)
        assertEquals(listOf("gui"), steps[2].requiredCapabilities)
        assertEquals("high", steps[2].estimatedCost)
    }

    @Test
    fun sameNameSetResetsProgressAndReusesIds() {
        val existing = listOf(
            WorkflowStore.WorkflowStep(
                id = "keep-me",
                title = "步骤 1",
                status = WorkflowStore.STEP_DONE,
                note = "已跑完",
                description = "读配置",
                verification = "核对输出",
                evidenceRef = "e9",
                recoveryVerification = "true",
            ),
        )
        // 同名步骤重发 set（模型只给 title + verification）：id 复用，进度清零
        val steps = WorkflowStore.buildSetSteps(
            JSONArray("""[{"title":"步骤 1","verification":"重新核对输出"}]"""),
            existing,
        )
        val step = steps.single()
        assertEquals("keep-me", step.id)
        assertEquals(WorkflowStore.STEP_PENDING, step.status)
        assertEquals("", step.note)
        assertEquals(null, step.evidenceRef)
        assertEquals(null, step.recoveryVerification)
        // 计划内容（说明 / 核验）显式值覆盖，缺省沿用
        assertEquals("重新核对输出", step.verification)
        assertEquals("读配置", step.description)
    }

    @Test
    fun validateStepsRejectsDuplicatesCyclesAndMultipleRunning() {
        val dup = listOf(
            WorkflowStore.WorkflowStep("s1", "A"),
            WorkflowStore.WorkflowStep("s1", "B"),
        )
        assertEquals(WorkflowStore.CODE_ID_DUPLICATE, WorkflowStore.validateSteps(dup))
        val normalized = WorkflowStore.normalizeSteps(dup)
        assertEquals(listOf("s1", "s1-2"), normalized.map { it.id })
        assertEquals(null, WorkflowStore.validateSteps(normalized))

        val cycle = listOf(
            WorkflowStore.WorkflowStep("a", "A", dependsOn = listOf("b")),
            WorkflowStore.WorkflowStep("b", "B", dependsOn = listOf("a")),
        )
        assertEquals(WorkflowStore.CODE_CYCLE, WorkflowStore.validateSteps(cycle))

        val unknownDep = listOf(WorkflowStore.WorkflowStep("a", "A", dependsOn = listOf("ghost")))
        assertEquals(WorkflowStore.CODE_STEP_UNKNOWN, WorkflowStore.validateSteps(unknownDep))

        val twoRunning = listOf(
            WorkflowStore.WorkflowStep("a", "A", status = WorkflowStore.STEP_ACTIVE),
            WorkflowStore.WorkflowStep("b", "B", status = WorkflowStore.STEP_ACTIVE),
        )
        assertEquals(WorkflowStore.CODE_MULTIPLE_RUNNING, WorkflowStore.validateSteps(twoRunning))
        val demoted = WorkflowStore.normalizeSteps(twoRunning)
        assertEquals(WorkflowStore.STEP_ACTIVE, demoted[0].status)
        assertEquals(WorkflowStore.STEP_PENDING, demoted[1].status)

        assertEquals(WorkflowStore.CODE_SIZE, WorkflowStore.validateSteps(emptyList()))
        val tooMany = (1..41).map { WorkflowStore.WorkflowStep("s$it", "步骤 $it") }
        assertEquals(WorkflowStore.CODE_SIZE, WorkflowStore.validateSteps(tooMany))
    }

    @Test
    fun proposeBuildsNexoProposalTextAndRequiresExecutableSteps() {
        val steps = listOf(
            WorkflowStore.WorkflowStep("s1", "读取配置", verification = "核对 diff 输出"),
            WorkflowStore.WorkflowStep("s2", "改写参数", verification = "跑单测确认通过"),
        )
        val text = WorkflowStore.buildProposalText("整理计划", "分两步落地", steps)
        assertEquals(
            listOf(
                "整理计划",
                "分两步落地",
                "1. 读取配置",
                "核验：核对 diff 输出",
                "2. 改写参数",
                "核验：跑单测确认通过",
            ).joinToString("\n"),
            text,
        )
        // 缺 title/summary：标题回落「可执行计划」，无摘要行
        val minimal = WorkflowStore.buildProposalText(null, null, steps)
        assertTrue(minimal.startsWith("可执行计划\n1. 读取配置"))
        // 占位核验 / 空泛标题不可执行
        assertTrue(WorkflowStore.isExecutableProposal(steps))
        assertFalse(
            WorkflowStore.isExecutableProposal(
                listOf(WorkflowStore.WorkflowStep("s1", "读取配置", verification = "核对执行结果")),
            ),
        )
        assertFalse(
            WorkflowStore.isExecutableProposal(
                listOf(WorkflowStore.WorkflowStep("s1", "无法执行", verification = "核对 diff 输出")),
            ),
        )
    }

    @Test
    fun adoptStepsMarksNonReadRunningAsBlockedWithRecoveryVerification() {
        val steps = listOf(
            WorkflowStore.WorkflowStep("a", "只读", status = WorkflowStore.STEP_ACTIVE, effectClass = "READ"),
            WorkflowStore.WorkflowStep("b", "写入", status = WorkflowStore.STEP_ACTIVE, effectClass = "NON_IDEMPOTENT_WRITE"),
            WorkflowStore.WorkflowStep("c", "未知副作用", status = WorkflowStore.STEP_ACTIVE),
            WorkflowStore.WorkflowStep("d", "已阻塞写", status = WorkflowStore.STEP_BLOCKED, effectClass = "DESTRUCTIVE"),
            WorkflowStore.WorkflowStep("e", "完成", status = WorkflowStore.STEP_DONE, effectClass = "READ"),
        )
        val adopted = WorkflowStore.adoptSteps(steps)
        assertEquals(WorkflowStore.STEP_PENDING, adopted[0].status)
        assertEquals(WorkflowStore.STEP_BLOCKED, adopted[1].status)
        assertEquals("true", adopted[1].recoveryVerification)
        assertEquals("上次可能已执行；本轮只核对实际结果，不重复操作", adopted[1].note)
        assertEquals(WorkflowStore.STEP_PENDING, adopted[2].status)
        assertEquals("true", adopted[3].recoveryVerification)
        assertEquals(WorkflowStore.STEP_DONE, adopted[4].status)
        assertEquals(null, adopted[4].recoveryVerification)
    }

    @Test
    fun parseItemsReadsNexoStepFields() {
        val parsed = TaskListPolicy.parseItems(
            json(
                """[{"id":"s1","title":"甲","status":"running","detail":"跑着","required_capabilities":["file_read","net"],""" +
                    """"effect":"READ","estimated_cost":"low","reversible":true,"evidence_call_id":"e9","recovery_verification":true}]""",
            ),
        ).single()
        assertEquals(AgentTaskStatus.IN_PROGRESS, parsed.status)
        assertEquals("跑着", parsed.note)
        assertEquals(listOf("file_read", "net"), parsed.requiredCapabilities)
        assertEquals("READ", parsed.effectClass)
        assertEquals("low", parsed.estimatedCost)
        assertEquals(true, parsed.reversible)
        assertEquals("e9", parsed.evidenceRef)
        assertEquals("true", parsed.recoveryVerification)
    }

    @Test
    fun updateStepCarriesEvidenceAndRecoveryFields() {
        val existing = listOf(AgentTaskItem("a", "甲", AgentTaskStatus.IN_PROGRESS))
        val result = TaskListPolicy.applyUpdateStep(
            existing = existing,
            stepId = "a",
            title = null,
            status = AgentTaskStatus.COMPLETED,
            note = "做完了",
            hasNote = true,
            currentRevision = 1,
            expectedRevision = null,
            evidenceRef = "e7",
            hasEvidenceRef = true,
            recoveryVerification = null,
            hasRecoveryVerification = true,
        )
        val ok = result as TaskListWriteResult.Ok
        val item = ok.items.single()
        assertEquals("e7", item.evidenceRef)
        assertEquals(null, item.recoveryVerification)
        // 转持久化模型再转回：字段不丢
        val roundTripped = item.toWorkflowStep().toTaskItem()
        assertEquals("e7", roundTripped.evidenceRef)
        assertEquals(item.note, roundTripped.note)
    }
}
