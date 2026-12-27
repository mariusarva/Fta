package io.github.mangi.eta.agent.workflow

import android.content.Context
import io.github.mangi.eta.agent.approval.AgentRunMode
import io.github.mangi.eta.agent.approval.RunModeSettings
import io.github.mangi.eta.agent.model.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/**
 * 持久目标与计划的工具面（动作集对齐 Nexo `AgentWorkflowToolCatalog.planSchema`）。
 *
 * 两个工具刻意分开：
 * - `goal_manage` 管「要达成什么」，跨轮次存活，注入 system prompt
 * - `plan_manage` 管「怎么达成」，是目标下的步骤清单
 *
 * `plan_manage` 与 `update_task_list` 读写同一份落盘数据（`files/workflow-state/<scopeId>.json`），
 * 任一侧写入都会推到 `TaskProgressBar`；`goal_manage` 仍只有 prompt 注入、没有 UI。
 *
 * plan_manage 动作集：
 * - `status`（别名 `get`）/ `revision`：只读
 * - `set` / `replace`：整表写入（steps 支持字符串或对象）
 * - `propose`：计划模式只读规划期提交待审阅计划（Nexo 口径：写盘 + revision+1 + review_only=true，等用户确认）
 * - `update_step`（别名 `step` / `progress`）：单步状态与 detail/evidence 更新
 * - `adopt`：中断恢复（running/blocked 非 READ 步骤转 blocked + recovery_verification=true）
 */
internal object WorkflowTools {
    const val GOAL = "goal_manage"
    const val PLAN = "plan_manage"

    val names = setOf(GOAL, PLAN)

    private val PLAN_ACTIONS = listOf(
        "status", "get", "set", "propose", "update_step", "step", "replace", "progress", "adopt", "revision",
    )
    private val STEP_STATUSES = listOf("pending", "running", "done", "blocked")
    private val STEP_STATUS_ACCEPTED = setOf(
        "pending", "running", "done", "blocked",
        "in_progress", "active", "completed", "failed", "error",
    )
    private val EFFECT_CLASSES = listOf(
        "READ", "REVERSIBLE_WRITE", "IDEMPOTENT_WRITE", "NON_IDEMPOTENT_WRITE",
        "DESTRUCTIVE", "EXTERNAL_SIDE_EFFECT", "GUI_ACTION", "HIGH_RISK",
    )

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = GOAL,
                description = "维护本会话的持久目标。目标会跨轮次存活并注入到后续每轮的提示里，" +
                    "适合长任务：set 建立或修改目标（title/detail/round_budget），pause 暂停，" +
                    "resume 恢复，complete 标记完成，clear 删除，get 只读当前状态。" +
                    "单次问答不要用这个工具。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put(
                                "action",
                                JSONObject().put("type", "string")
                                    .put("enum", JSONArray().put("get").put("set").put("pause").put("resume").put("complete").put("clear")),
                            )
                            .put("title", JSONObject().put("type", "string").put("description", "目标一句话标题，最长 300 字"))
                            .put("detail", JSONObject().put("type", "string").put("description", "目标的补充说明与验收标准"))
                            .put(
                                "round_budget",
                                JSONObject().put("type", "integer")
                                    .put("description", "轮次预算；0 表示不限制。超出后需要用户追加预算"),
                            ),
                    )
                    .put("required", JSONArray().put("action")),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = PLAN,
                description = "维护目标下的执行计划（与 update_task_list 共用同一份任务清单数据，写入后进度条立即可见）。" +
                    "set / replace 用步骤列表整体替换计划（字符串或对象；缺 id 时按标题复用步骤 id，状态一律从 pending 起，不继承旧进度），" +
                    "propose 在计划模式提交待审阅方案（写盘 + review_only，等用户确认，不执行；steps 缺省可用 Markdown 正文兜底），" +
                    "update_step（别名 step / progress）更新单个步骤的状态与 detail/evidence，" +
                    "adopt 做中断恢复，status / get / revision 只读。" +
                    "步骤状态：pending / running / done / blocked；步骤数 1..${WorkflowStore.MAX_STEPS}，同一时刻最多一个 running。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put(
                                "action",
                                JSONObject().put("type", "string").put("enum", JSONArray(PLAN_ACTIONS)),
                            )
                            .put("goal_id", JSONObject().put("type", "string").put("description", "关联的目标 id（可选）"))
                            .put("plan_id", JSONObject().put("type", "string").put("description", "已有计划 id（可选）"))
                            .put(
                                "expected_revision",
                                JSONObject().put("type", "integer")
                                    .put("description", "乐观并发版本号；大于当前版本报 CHECKLIST_REVISION_CONFLICT，小于当前版本按 stale 合并"),
                            )
                            .put("title", JSONObject().put("type", "string").put("description", "计划标题（propose / set 用）"))
                            .put("summary", JSONObject().put("type", "string").put("description", "计划目标摘要（propose 用）"))
                            .put("proposal", JSONObject().put("type", "string").put("description", "Markdown 计划正文（propose 缺 steps 时兜底，按编号步骤 + 核验行解析）"))
                            .put("review_only", JSONObject().put("type", "boolean").put("description", "只存待审阅，不执行"))
                            .put("original_request", JSONObject().put("type", "string").put("description", "提交计划时的原始需求"))
                            .put("step_id", JSONObject().put("type", "string").put("description", "update_step / progress 的目标步骤 id"))
                            .put(
                                "status",
                                JSONObject().put("type", "string")
                                    .put("enum", JSONArray(STEP_STATUSES))
                                    .put("description", "步骤状态：pending / running / done / blocked"),
                            )
                            .put("detail", JSONObject().put("type", "string").put("description", "该步骤的实际结果、进度或阻塞原因（≤1000 字）"))
                            .put("note", JSONObject().put("type", "string").put("description", "detail 的兼容别名"))
                            .put("evidence_call_id", JSONObject().put("type", "string").put("description", "工具回执编号（done 时作为 evidence_ref）"))
                            .put("verified_not_applied", JSONObject().put("type", "boolean").put("description", "恢复核对确认上次未生效时置 true"))
                            .put(
                                "steps",
                                JSONObject()
                                    .put("type", "array")
                                    .put("description", "有序步骤；元素可为字符串标题或对象，最多 ${WorkflowStore.MAX_STEPS} 条")
                                    .put(
                                        "items",
                                        JSONObject()
                                            .put("type", "object")
                                            .put(
                                                "properties",
                                                JSONObject()
                                                    .put("id", JSONObject().put("type", "string").put("description", "短步骤 id；缺省按标题复用旧 id，否则自动 s1, s2…"))
                                                    .put("title", JSONObject().put("type", "string").put("description", "简短祈使标题"))
                                                    .put("status", JSONObject().put("type", "string").put("enum", JSONArray(STEP_STATUSES)))
                                                    .put("description", JSONObject().put("type", "string").put("description", "该步骤做什么"))
                                                    .put("detail", JSONObject().put("type", "string").put("description", "进度说明或阻塞原因"))
                                                    .put("depends_on", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
                                                    .put("required_capabilities", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
                                                    .put("effect", JSONObject().put("type", "string").put("enum", JSONArray(EFFECT_CLASSES)))
                                                    .put("estimated_cost", JSONObject().put("type", "string"))
                                                    .put("verification", JSONObject().put("type", "string").put("description", "如何核验完成"))
                                                    .put("reversible", JSONObject().put("type", "boolean"))
                                                    .put("evidence_ref", JSONObject().put("type", "string")),
                                            )
                                            .put("required", JSONArray().put("title")),
                                    ),
                            ),
                    )
                    .put("required", JSONArray().put("action")),
            ),
        )
    }

    fun executeGoal(context: Context, conversationId: String?, args: JSONObject): JSONObject {
        val scopeId = scopeOf(conversationId)
        return runCatching {
            when (args.optString("action")) {
                "set" -> {
                    val title = args.optString("title").takeIf { it.isNotBlank() }
                        ?: return failure("set 需要 title")
                    val detail = args.optString("detail").takeIf { args.has("detail") }
                    val budget = if (args.has("round_budget")) args.optInt("round_budget", 0) else null
                    val snapshot = WorkflowStore.setGoal(context, scopeId, title, detail, WorkflowStore.GOAL_ACTIVE, budget)
                    result("ok", snapshot)
                }
                "pause" -> result("ok", WorkflowStore.setGoal(context, scopeId, status = WorkflowStore.GOAL_PAUSED))
                "resume" -> result("ok", WorkflowStore.setGoal(context, scopeId, status = WorkflowStore.GOAL_ACTIVE))
                "complete" -> {
                    val note = args.optString("detail").takeIf { it.isNotBlank() }
                    result("ok", WorkflowStore.setGoal(context, scopeId, detail = note, status = WorkflowStore.GOAL_DONE))
                }
                "clear" -> result("ok", WorkflowStore.clearGoal(context, scopeId))
                else -> result("ok", WorkflowStore.snapshot(context, scopeId))
            }
        }.getOrElse { failure(it.message ?: "goal_manage 失败") }
    }

    fun executePlan(context: Context, conversationId: String?, args: JSONObject): JSONObject {
        val scopeId = scopeOf(conversationId)
        val action = args.optString("action").trim().lowercase().ifBlank { "status" }
        return runCatching {
            when (action) {
                "status", "get" -> {
                    val snapshot = WorkflowStore.snapshot(context, scopeId)
                    result("ok", snapshot).put("current_revision", snapshot.revision)
                        .put("revision_ref", revisionRef(snapshot.revision))
                        .put("projection", WorkflowRequirements.projection("", snapshot.steps))
                }
                "revision" -> {
                    val snapshot = WorkflowStore.snapshot(context, scopeId)
                    JSONObject().put("ok", true).put("revision", snapshot.revision)
                        .put("revision_ref", revisionRef(snapshot.revision))
                        .put("plan_id", snapshot.planId ?: JSONObject.NULL)
                        .put("execution_run_id", snapshot.executionRunId ?: JSONObject.NULL)
                }
                "set", "replace" -> {
                    val array = args.optJSONArray("steps") ?: return failure("INVALID_ARGUMENT", "set 需要 steps 数组")
                    val current = WorkflowStore.snapshot(context, scopeId)
                    val steps = WorkflowStore.buildSetSteps(array, current.steps)
                    if (steps.isEmpty()) {
                        return failure(WorkflowStore.CODE_SIZE, "steps 不能为空（1..${WorkflowStore.MAX_STEPS}）")
                    }
                    val title = args.optString("title").takeIf { args.has("title") }
                    val snapshot = WorkflowStore.setPlanSteps(
                        context = context,
                        scopeId = scopeId,
                        steps = steps,
                        title = title?.takeIf { it.isNotBlank() } ?: current.title,
                        expectedRevision = if (args.has("expected_revision")) args.optLong("expected_revision", 0L) else null,
                        reviewOnly = args.optBoolean("review_only", false),
                        originalRequest = args.optString("original_request").takeIf { it.isNotBlank() },
                        evidenceCallId = args.optString("evidence_call_id").takeIf { it.isNotBlank() },
                    )
                    result("ok", snapshot).put("current_revision", snapshot.revision)
                }
                "propose" -> {
                    // Nexo：propose 只在计划模式只读规划期可用，否则 PLAN_PROPOSAL_REVIEW_REQUIRED。
                    if (RunModeSettings.mode(context) != AgentRunMode.PLAN) {
                        val request = args.optString("original_request").ifBlank { args.optString("summary") }
                        val hint = if (request.isNotBlank() && WorkflowRequirements.modifiesPlan(request)) {
                            "；用户要求修改现有计划，改用 plan_manage(action=set/replace) 或切到计划模式"
                        } else {
                            ""
                        }
                        return failure("PLAN_PROPOSAL_REVIEW_REQUIRED", "propose 仅在计划模式下可用$hint")
                    }
                    val current = WorkflowStore.snapshot(context, scopeId)
                    val array = args.optJSONArray("steps") ?: run {
                        val markdown = listOf("proposal", "plan", "text")
                            .firstNotNullOfOrNull { key -> args.optString(key).takeIf { it.isNotBlank() } }
                            ?: return failure("INVALID_ARGUMENT", "propose 需要 steps 数组或 Markdown 计划正文")
                        WorkflowRequirements.structuredPlan(markdown)
                            ?: return failure("PLAN_STRUCTURED_PROPOSAL_REQUIRED", "每个步骤需要可执行标题与具体核验方式")
                    }
                    val steps = WorkflowStore.buildSetSteps(array, current.steps)
                    if (steps.isEmpty()) {
                        return failure(WorkflowStore.CODE_SIZE, "steps 不能为空（1..${WorkflowStore.MAX_STEPS}）")
                    }
                    if (!WorkflowRequirements.isExecutableReview(steps)) {
                        return failure("PLAN_STRUCTURED_PROPOSAL_REQUIRED", "每个步骤需要可执行标题与具体核验方式")
                    }
                    val proposalText = WorkflowStore.buildProposalText(
                        args.optString("title").takeIf { it.isNotBlank() },
                        args.optString("summary").takeIf { it.isNotBlank() },
                        steps,
                    )
                    val snapshot = WorkflowStore.setPlanSteps(
                        context = context,
                        scopeId = scopeId,
                        steps = steps,
                        title = args.optString("title").takeIf { it.isNotBlank() } ?: current.title,
                        expectedRevision = if (args.has("expected_revision")) args.optLong("expected_revision", 0L) else null,
                        reviewOnly = true,
                        proposal = proposalText,
                        originalRequest = args.optString("original_request").takeIf { it.isNotBlank() } ?: current.originalRequest,
                        evidenceCallId = args.optString("evidence_call_id").takeIf { it.isNotBlank() },
                    )
                    result("ok", snapshot)
                        .put("current_revision", snapshot.revision)
                        .put("review_only", true)
                        .put("awaiting_confirmation", true)
                        .put("proposal", snapshot.proposal ?: JSONObject.NULL)
                }
                "update_step", "step", "progress" -> {
                    val stepId = args.optString("step_id").trim()
                    val titleFallback = args.optString("title").takeIf { it.isNotBlank() }
                    if (stepId.isEmpty() && titleFallback == null) {
                        return failure("INVALID_ARGUMENT", "update_step 需要 step_id")
                    }
                    val statusRaw = args.optString("status").trim().lowercase().takeIf { it.isNotEmpty() }
                    if (statusRaw != null && statusRaw !in STEP_STATUS_ACCEPTED) {
                        return failure("CHECKLIST_STATUS_INVALID", "status 须为 pending / running / done / blocked")
                    }
                    val detail = when {
                        args.has("detail") -> args.optString("detail").take(1000)
                        args.has("note") -> args.optString("note").take(1000)
                        else -> null
                    }
                    val evidenceCallId = args.optString("evidence_call_id").trim().takeIf { it.isNotBlank() }
                    val currentSteps = WorkflowStore.snapshot(context, scopeId).steps
                    val targetStepId = currentSteps.firstOrNull { it.id == stepId }?.id
                        ?: titleFallback?.let { title ->
                            currentSteps.firstOrNull { it.title.equals(title, ignoreCase = true) }?.id
                        }
                        ?: stepId
                    // Nexo：evidence_call_id 只是回执编号，落盘的是按 scope+step 解析出的回执原文。
                    val evidenceRef = WorkflowEvidence.reference(scopeId, evidenceCallId.orEmpty(), targetStepId)
                    val snapshot = WorkflowStore.updateStep(
                        context = context,
                        scopeId = scopeId,
                        stepId = stepId,
                        status = statusRaw,
                        note = detail,
                        evidenceRef = evidenceRef,
                        verifiedNotApplied = args.optBoolean("verified_not_applied", false),
                        expectedRevision = if (args.has("expected_revision")) args.optLong("expected_revision", 0L) else null,
                        evidenceCallId = evidenceCallId,
                        titleFallback = titleFallback,
                    )
                    result("ok", snapshot).put("current_revision", snapshot.revision)
                        .put("evidence_call_id", evidenceCallId ?: JSONObject.NULL)
                        .put("evidence_ref", evidenceRef ?: JSONObject.NULL)
                }
                "adopt" -> {
                    val current = WorkflowStore.snapshot(context, scopeId)
                    if (current.steps.isEmpty()) {
                        return failure("CHECKLIST_REQUIRED", "先用 plan_manage(action=\"set\", steps=[...]) 建立清单")
                    }
                    val adopted = WorkflowStore.adoptSteps(current.steps)
                    val snapshot = if (adopted == current.steps) {
                        current
                    } else {
                        WorkflowStore.setPlanSteps(
                            context = context,
                            scopeId = scopeId,
                            steps = adopted,
                            title = current.title,
                            reviewOnly = false,
                        )
                    }
                    result("ok", snapshot).put("current_revision", snapshot.revision)
                }
                else -> failure("UNKNOWN_PLAN_ACTION", "未知 action：$action（支持 ${PLAN_ACTIONS.joinToString(" / ")}）")
            }
        }.getOrElse { error ->
            when (error) {
                is WorkflowStore.PlanConflictException ->
                    failure(WorkflowStore.CODE_REVISION_CONFLICT, error.message ?: "revision 冲突")
                is WorkflowStore.PlanInvalidException -> failure(error.code, error.code)
                else -> failure("INVALID_ARGUMENT", error.message ?: "plan_manage 失败")
            }
        }
    }

    private fun revisionRef(revision: Long): String = "rev-$revision"

    private fun scopeOf(conversationId: String?): String =
        conversationId?.takeIf { it.isNotBlank() } ?: "default"

    private fun result(key: String, snapshot: WorkflowStore.Snapshot): JSONObject {
        val obj = JSONObject().put("ok", true).put(key, encode(snapshot))
        return obj
    }

    private fun encode(snapshot: WorkflowStore.Snapshot): JSONObject = JSONObject().apply {
        snapshot.goal?.let { goal ->
            put(
                "goal",
                JSONObject()
                    .put("title", goal.title)
                    .put("detail", goal.detail)
                    .put("status", goal.status)
                    .put("roundBudget", goal.roundBudget)
                    .put("roundsUsed", goal.roundsUsed),
            )
        } ?: put("goal", JSONObject.NULL)
        put("revision", snapshot.revision)
        put("title", snapshot.title ?: JSONObject.NULL)
        put("evidence_call_id", snapshot.evidenceCallId ?: JSONObject.NULL)
        put("proposal", snapshot.proposal ?: JSONObject.NULL)
        put("original_request", snapshot.originalRequest ?: JSONObject.NULL)
        put("review_only", snapshot.reviewOnly)
        put("plan_id", snapshot.planId ?: JSONObject.NULL)
        put("execution_run_id", snapshot.executionRunId ?: JSONObject.NULL)
        put(
            "steps",
            JSONArray().apply {
                snapshot.steps.forEach { step ->
                    put(
                        JSONObject()
                            .put("id", step.id)
                            .put("title", step.title)
                            .put("status", WorkflowStore.externalStatus(step.status))
                            .put("detail", step.note)
                            .put("note", step.note)
                            .put("description", step.description)
                            .put("verification", step.verification)
                            .put("depends_on", JSONArray(step.dependsOn))
                            .put("required_capabilities", JSONArray(step.requiredCapabilities))
                            .put("effect", step.effectClass ?: JSONObject.NULL)
                            .put("estimated_cost", step.estimatedCost ?: JSONObject.NULL)
                            .put("reversible", step.reversible ?: JSONObject.NULL)
                            .put("evidence_ref", step.evidenceRef ?: JSONObject.NULL)
                            .put("recovery_verification", step.recoveryVerification ?: JSONObject.NULL),
                    )
                }
            },
        )
        put("completed", snapshot.steps.count { it.status == WorkflowStore.STEP_DONE })
        put("blocked", snapshot.steps.count { it.status == WorkflowStore.STEP_BLOCKED })
        put("total", snapshot.steps.size)
    }

    private fun failure(message: String): JSONObject = failure("INVALID_ARGUMENT", message)

    private fun failure(code: String, message: String): JSONObject =
        JSONObject().put("ok", false).put("code", code).put("error", message)
}
