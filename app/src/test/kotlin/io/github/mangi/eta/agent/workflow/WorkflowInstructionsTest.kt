package io.github.mangi.eta.agent.workflow

import io.github.mangi.eta.agent.approval.AgentRunMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** `WorkflowInstructions.forRun` 纯文本断言：PLAN 三态 / GOAL / NORMAL / SIMPLE / checkpoint。 */
class WorkflowInstructionsTest {

    private fun run(
        mode: AgentRunMode,
        reviewOnly: Boolean = false,
        planReviewStage: Boolean = false,
        approved: WorkflowStore.Snapshot? = null,
        waiting: String? = null,
        toolsSupported: Boolean = true,
        goalObjective: String? = null,
        goalConstraints: List<String> = emptyList(),
        completionCriteria: List<String> = emptyList(),
        checkpoint: WorkflowStore.Snapshot? = null,
    ): String = WorkflowInstructions.forRun(
        mode = mode,
        reviewOnly = reviewOnly,
        planReviewStage = planReviewStage,
        approved = approved,
        waiting = waiting,
        toolsSupported = toolsSupported,
        goalObjective = goalObjective,
        goalConstraints = goalConstraints,
        completionCriteria = completionCriteria,
        checkpoint = checkpoint,
    )

    @Test
    fun planReviewStageIsReadOnlyAndProposes() {
        val hint = run(AgentRunMode.PLAN, planReviewStage = true)
        assertTrue(hint.contains("只读规划期"))
        assertTrue(hint.contains("plan_manage(action=\"propose\""))
        assertTrue(hint.contains("禁止执行任何写入或副作用操作"))
        assertFalse(hint.contains("request_user_input"))
        assertFalse(hint.contains("deliver_file"))
    }

    @Test
    fun planApprovedStageInjectsObjectiveAndCheckpoint() {
        val snapshot = WorkflowStore.Snapshot(
            steps = listOf(
                WorkflowStore.WorkflowStep("s1", "读取配置", status = WorkflowStore.STEP_ACTIVE),
                WorkflowStore.WorkflowStep("s2", "改写参数", status = WorkflowStore.STEP_DONE, note = "已改完"),
                WorkflowStore.WorkflowStep(
                    "s3",
                    "核对副作用",
                    status = WorkflowStore.STEP_BLOCKED,
                    recoveryVerification = "true",
                ),
            ),
            proposal = "1. 读取配置\n核验：核对输出",
            originalRequest = "先出计划给我看，改完配置",
        )
        val hint = run(AgentRunMode.PLAN, approved = snapshot)
        assertTrue(hint.contains("已获批执行期"))
        assertTrue(hint.contains("原始需求：改完配置"))
        assertTrue(hint.contains("已批方案"))
        assertTrue(hint.contains("- [RUNNING] s1 读取配置"))
        assertTrue(hint.contains("- [DONE] s2 改写参数（已改完）"))
        assertTrue(hint.contains("- [BLOCKED] s3 核对副作用 [仅只读核对，不重发操作]"))
    }

    @Test
    fun planDirectStageTellsModelToSetSteps() {
        val hint = run(AgentRunMode.PLAN)
        assertTrue(hint.contains("直接执行"))
        assertTrue(hint.contains("plan_manage(action=\"set\""))
    }

    @Test
    fun goalUsesCompleteAndPauseActions() {
        val hint = run(
            AgentRunMode.GOAL,
            goalObjective = "把构建修好",
            completionCriteria = listOf("单测全绿", "真机跑一次"),
        )
        assertTrue(hint.contains("持久目标模式"))
        assertTrue(hint.contains("目标：把构建修好"))
        assertTrue(hint.contains("验收条件："))
        assertTrue(hint.contains("- 单测全绿"))
        assertTrue(hint.contains("goal_manage(action=\"complete\", detail="))
        assertTrue(hint.contains("goal_manage(action=\"pause\")"))
        assertFalse(hint.contains("criteria_evidence"))
        assertFalse(hint.contains("action=\"finish\""))
        assertFalse(hint.contains("reason="))
    }

    @Test
    fun goalReviewOnlyIsReadOnly() {
        val hint = run(AgentRunMode.GOAL, reviewOnly = true)
        assertTrue(hint.contains("只读审阅"))
    }

    @Test
    fun normalModeMentionsPlanManage() {
        val hint = run(AgentRunMode.NORMAL)
        assertTrue(hint.contains("普通会话"))
        assertTrue(hint.contains("plan_manage(action=\"set\""))
        assertTrue(hint.contains("ask_user"))
    }

    @Test
    fun simpleModeReturnsEmptyString() {
        assertEquals("", run(AgentRunMode.SIMPLE))
        assertEquals("", run(AgentRunMode.SIMPLE, toolsSupported = false))
    }

    @Test
    fun waitingReturnsReadOnlyNotice() {
        val hint = run(AgentRunMode.NORMAL, waiting = "等待用户确认。")
        assertTrue(hint.startsWith("本轮只读。等待用户确认。"))
        assertTrue(hint.contains("不启动新的修改"))
    }

    @Test
    fun checkpointOnlyMarksRecoveryVerificationWhenTrue() {
        val snapshot = WorkflowStore.Snapshot(
            steps = listOf(
                WorkflowStore.WorkflowStep("s1", "普通步骤", status = WorkflowStore.STEP_PENDING),
                WorkflowStore.WorkflowStep(
                    "s2",
                    "恢复步骤",
                    status = WorkflowStore.STEP_BLOCKED,
                    description = "写文件",
                    recoveryVerification = "true",
                ),
            ),
        )
        val hint = run(AgentRunMode.GOAL, checkpoint = snapshot)
        assertTrue(hint.contains("- [PENDING] s1 普通步骤"))
        assertTrue(hint.contains("- [BLOCKED] s2 恢复步骤：写文件 [仅只读核对，不重发操作]"))
        assertEquals(1, Regex("仅只读核对，不重发操作").findAll(hint).count())
    }
}
