package io.github.mangi.eta.agent.workflow

import android.content.Context
import io.github.mangi.eta.agent.tool.AgentTaskListStore
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject

/**
 * 持久目标与计划笔记本，同时也是**唯一**的任务清单数据源。
 *
 * 落盘口径对齐 Nexo `WorkflowStateFiles`：主路径 `files/workflow-state/<scopeId>.json`。
 * 读时若新文件不存在但旧 `files/workflow/<scopeId>.json` 存在，读旧文件并回写新路径
 * （一次性迁移，旧文件保留不删）；写只写新路径。
 *
 * 步骤字段对齐 Nexo `PlanStep` / `PlanStepProgress`（GoalContracts.kt）：
 * `required_capabilities` / `effect` / `estimated_cost` / `reversible` /
 * `detail`（= 旧 note，双写）/ `evidence_ref` / `recovery_verification`。
 * 对外 JSON 状态写 Nexo 口径 `pending|running|done|blocked`，读入兼容 Fta 旧写法。
 */
internal object WorkflowStore {
    private const val DIR = "workflow-state"
    private const val LEGACY_DIR = "workflow"
    const val MAX_TITLE = 300
    const val MAX_DETAIL = 8_000
    /** 单张清单最多 40 步（与 Nexo `CHECKLIST_SIZE_INVALID` 口径一致）。 */
    const val MAX_STEPS = 40
    const val MIN_STEPS = 1
    const val REVISION_KEY = "revision"
    /** 完成态 dock 收敛记忆：仅记 UI 已收敛的 revision，不改 revision、不触发 stale 合并。 */
    const val DISMISSED_REVISION_KEY = "ui_dismissed_revision"
    const val TITLE_KEY = "title"
    const val EVIDENCE_CALL_ID_KEY = "evidence_call_id"
    const val PROPOSAL_KEY = "proposal"
    const val ORIGINAL_REQUEST_KEY = "original_request"
    const val REVIEW_ONLY_KEY = "review_only"
    /** Nexo `PlanDocument.planId`：计划稳定标识，`plan-<uuid>`，clearSteps 时移除。 */
    const val PLAN_ID_KEY = "plan_id"
    /** Nexo `PlanDocument.executionRunId`：最近一次推进该计划的 run id。 */
    const val EXECUTION_RUN_ID_KEY = "execution_run_id"

    /** scopeId → 当前 run id（`AgentRuntimeRunExecutor` 每轮开头 noteRun 写入）。 */
    private val runIds = ConcurrentHashMap<String, String>()

    /** 记录当前 scope 正在跑的 run id，供 setPlanSteps / updateStep / adopt 落盘 execution_run_id。 */
    fun noteRun(scopeId: String, runId: String?) {
        if (scopeId.isBlank() || runId.isNullOrBlank()) return
        val previous = runIds.put(scopeId, runId)
        if (previous != runId) {
            // 新一轮开始：上一轮的清单不再占 dock（磁盘数据保留，历史可查）
            AgentTaskListStore.publish(AgentTaskListStore.scopeKey(scopeId), emptyList())
        }
    }

    /** 当前 scope 的 run id；没记录过返回 null（调用方保留旧值）。 */
    fun currentRunId(scopeId: String): String? = runIds[scopeId]?.takeIf { it.isNotBlank() }
    /** 核验文案缺省值：等于它时 UI 不额外展示「核验 · …」。 */
    const val DEFAULT_VERIFICATION = "核对执行结果"

    val GOAL_ACTIVE = "active"
    val GOAL_PAUSED = "paused"
    val GOAL_DONE = "done"
    val STEP_PENDING = "pending"
    val STEP_ACTIVE = "in_progress"
    val STEP_DONE = "completed"
    val STEP_BLOCKED = "blocked"

    /** Nexo `PlanStepState` 对外写法。 */
    val EXT_PENDING = "pending"
    val EXT_RUNNING = "running"
    val EXT_DONE = "done"
    val EXT_BLOCKED = "blocked"

    const val CODE_SIZE = "CHECKLIST_SIZE_INVALID"
    const val CODE_STEP_UNKNOWN = "CHECKLIST_STEP_UNKNOWN"
    const val CODE_CYCLE = "CHECKLIST_CYCLE"
    const val CODE_ID_DUPLICATE = "CHECKLIST_STEP_ID_DUPLICATE"
    const val CODE_MULTIPLE_RUNNING = "CHECKLIST_MULTIPLE_RUNNING"
    const val CODE_REVISION_CONFLICT = "CHECKLIST_REVISION_CONFLICT"

    data class WorkflowStep(
        val id: String,
        val title: String,
        val status: String = STEP_PENDING,
        val note: String = "",
        val description: String = "",
        val verification: String = "",
        val dependsOn: List<String> = emptyList(),
        val requiredCapabilities: List<String> = emptyList(),
        val effectClass: String? = null,
        val estimatedCost: String? = null,
        val reversible: Boolean? = null,
        val evidenceRef: String? = null,
        val recoveryVerification: String? = null,
    )

    data class WorkflowGoal(
        val title: String,
        val detail: String = "",
        val status: String = GOAL_ACTIVE,
        /** 0 表示不设上限；>0 时用于提醒与预算追加审批。 */
        val roundBudget: Int = 0,
        val roundsUsed: Int = 0,
        val createdAt: Long = 0,
        val updatedAt: Long = 0,
    )

    data class Snapshot(
        val goal: WorkflowGoal? = null,
        val steps: List<WorkflowStep> = emptyList(),
        /** 每会话单调递增的版本号；每次成功写入 +1，随 JSON 落盘。 */
        val revision: Long = 0,
        /** 完成态 dock 已收敛到的 revision；仅 UI 投影记忆，不参与 revision 递增与 stale 合并。 */
        val dismissedRevision: Long = 0,
        /** 清单标题（`update_task_list` 的 title），为空表示没设。 */
        val title: String? = null,
        /** 根级工具回执编号（Nexo `evidence_call_id`）。 */
        val evidenceCallId: String? = null,
        /** Nexo `proposal`：待审阅方案正文（propose 写入）。 */
        val proposal: String? = null,
        /** Nexo `original_request`：提交计划时的原始需求。 */
        val originalRequest: String? = null,
        /** Nexo `review_only`：true 表示该计划等待用户确认，未执行。 */
        val reviewOnly: Boolean = false,
        /** Nexo `PlanDocument.planId`。 */
        val planId: String? = null,
        /** Nexo `PlanDocument.executionRunId`。 */
        val executionRunId: String? = null,
    ) {
        val isEmpty: Boolean get() = goal == null && steps.isEmpty()
    }

    fun snapshot(context: Context, scopeId: String): Snapshot = synchronized(this) {
        readSnapshot(context, scopeId)
    }

    /** 完成态 dock 5 秒后收敛：记下已收敛 revision（不改 revision、不触发 stale 合并），重启/切会话不复现。 */
    fun markDismissed(context: Context, scopeId: String, revision: Long) = synchronized(this) {
        if (scopeId.isBlank() || revision <= 0L) return@synchronized
        val root = read(context, scopeId)
        val prev = root.optLong(DISMISSED_REVISION_KEY, 0L).coerceAtLeast(0L)
        if (revision <= prev) return@synchronized
        root.put(DISMISSED_REVISION_KEY, revision)
        write(context, scopeId, root)
    }

    /** 只读步骤列表，供 UI 首次组合/切会话补齐。 */
    fun steps(context: Context, scopeId: String): List<WorkflowStep> = snapshot(context, scopeId).steps

    fun setGoal(
        context: Context,
        scopeId: String,
        title: String? = null,
        detail: String? = null,
        status: String? = null,
        roundBudget: Int? = null,
    ): Snapshot = synchronized(this) {
        val root = read(context, scopeId)
        val now = System.currentTimeMillis()
        val existing = root.optJSONObject("goal")
        val goal = existing ?: JSONObject().apply {
            put("createdAt", now)
            put("roundsUsed", 0)
        }
        title?.let { goal.put("title", it.take(MAX_TITLE)) }
        detail?.let { goal.put("detail", it.take(MAX_DETAIL)) }
        status?.let { goal.put("status", it) }
        roundBudget?.let { goal.put("roundBudget", it.coerceAtLeast(0)) }
        if (!goal.has("title") || goal.optString("title").isBlank()) {
            throw IllegalArgumentException("目标标题不能为空")
        }
        goal.put("updatedAt", now)
        root.put("goal", goal)
        write(context, scopeId, root)
        readSnapshot(context, scopeId)
    }

    fun clearGoal(context: Context, scopeId: String): Snapshot = synchronized(this) {
        val root = read(context, scopeId)
        root.remove("goal")
        write(context, scopeId, root)
        readSnapshot(context, scopeId)
    }

    /** `plan_manage set` 兼容入口：按标题复用步骤 id，进度类字段一律重置（不继承旧状态）。 */
    fun setPlan(context: Context, scopeId: String, titles: List<String>): Snapshot = synchronized(this) {
        val existing = snapshot(context, scopeId).steps.associateBy { it.title }
        val steps = titles.map(String::trim).filter(String::isNotBlank).distinct().take(MAX_STEPS).map { title ->
            val previous = existing[title]
            previous?.copy(
                title = title.take(MAX_TITLE),
                status = STEP_PENDING,
                note = "",
                evidenceRef = null,
                recoveryVerification = null,
            ) ?: WorkflowStep(id = UUID.randomUUID().toString(), title = title.take(MAX_TITLE))
        }
        writeSteps(context, scopeId, steps)
    }

    /**
     * `plan_manage set` / `replace` / `propose`：整表写入。
     * - `expected_revision` 大于当前版本 → 抛 [PlanConflictException]（CHECKLIST_REVISION_CONFLICT）；
     * - 小于当前版本 → stale 合并：旧步骤全保留，仅追加 incoming 里新 id 的步骤（Nexo `WorkflowChecklist.replace` 口径）；
     * - 校验：id 唯一、依赖存在、无环、步骤数 1..40、同时 RUNNING≤1（多余降级 pending）。
     */
    fun setPlanSteps(
        context: Context,
        scopeId: String,
        steps: List<WorkflowStep>,
        title: String? = null,
        expectedRevision: Long? = null,
        reviewOnly: Boolean = false,
        proposal: String? = null,
        originalRequest: String? = null,
        evidenceCallId: String? = null,
    ): Snapshot = synchronized(this) {
        val current = readSnapshot(context, scopeId)
        if (expectedRevision != null && expectedRevision > current.revision) {
            throw PlanConflictException("$CODE_REVISION_CONFLICT：expected_revision=$expectedRevision 大于当前版本 ${current.revision}")
        }
        val stale = expectedRevision != null && expectedRevision < current.revision
        val merged = if (stale) {
            current.steps + steps.filter { incoming -> current.steps.none { it.id == incoming.id } }
        } else {
            steps
        }
        val normalized = normalizeSteps(merged)
        validateSteps(normalized)?.let { code ->
            throw PlanInvalidException(code)
        }
        val root = read(context, scopeId)
        val next = current.revision + 1L
        root.put(REVISION_KEY, next)
        val planId = current.planId?.takeIf { it.isNotBlank() } ?: ("plan-" + UUID.randomUUID())
        root.put(PLAN_ID_KEY, planId)
        (currentRunId(scopeId) ?: current.executionRunId)?.let { root.put(EXECUTION_RUN_ID_KEY, it) }
        if (title != null) root.put(TITLE_KEY, title.take(MAX_TITLE))
        if (proposal != null) root.put(PROPOSAL_KEY, proposal)
        if (originalRequest != null) root.put(ORIGINAL_REQUEST_KEY, originalRequest)
        root.put(REVIEW_ONLY_KEY, reviewOnly)
        evidenceCallId?.let { root.put(EVIDENCE_CALL_ID_KEY, it) }
        if (normalized.isEmpty()) root.remove("steps") else root.put("steps", encodeSteps(normalized))
        write(context, scopeId, root)
        publish(scopeId, normalized)
        readSnapshot(context, scopeId)
    }

    /**
     * `plan_manage update_step`（Nexo `WorkflowChecklist.progress` 口径）：
     * - step_id 先按 id 精确匹配，再按 title 忽略大小写匹配；
     * - `expected_revision` 不等于当前版本且该步已 DONE 而新状态非 done → 不动；
     * - `recovery_verification=true` 的步骤：置 pending 无效；置 done 必须带 evidence_call_id；
     * - 置 running 且 `verified_not_applied=true` 且带 evidence → 清掉 recovery_verification；
     * - blocked 缺 detail 时默认「当前步骤受阻」；
     * - 同一时刻最多一个 running，其它 running 降级 pending。
     */
    fun updateStep(
        context: Context,
        scopeId: String,
        stepId: String,
        status: String? = null,
        note: String? = null,
        evidenceRef: String? = null,
        recoveryVerification: String? = null,
        verifiedNotApplied: Boolean = false,
        expectedRevision: Long? = null,
        evidenceCallId: String? = null,
        titleFallback: String? = null,
    ): Snapshot = synchronized(this) {
        val current = readSnapshot(context, scopeId)
        var index = current.steps.indexOfFirst { it.id == stepId }
        if (index < 0 && titleFallback != null) {
            index = current.steps.indexOfFirst { it.title.equals(titleFallback, ignoreCase = true) }
        }
        if (index < 0) return current
        val previous = current.steps[index]
        val nextStatus = status?.let(::stepStatusOf) ?: previous.status
        val stale = expectedRevision != null && expectedRevision != current.revision
        if (stale && previous.status == STEP_DONE && nextStatus != STEP_DONE) return current
        if (previous.recoveryVerification == "true" && nextStatus == STEP_PENDING) return current
        if (nextStatus == STEP_DONE && previous.recoveryVerification == "true" && evidenceRef.isNullOrBlank()) {
            return current
        }
        val nextNote = when {
            note != null -> note.take(MAX_DETAIL)
            nextStatus == STEP_DONE -> previous.note
            nextStatus == STEP_BLOCKED -> "当前步骤受阻"
            else -> previous.note
        }
        val clearRecovery = nextStatus == STEP_ACTIVE && previous.recoveryVerification == "true" &&
            verifiedNotApplied && !evidenceRef.isNullOrBlank()
        val nextRecovery = when {
            recoveryVerification != null -> recoveryVerification
            clearRecovery -> null
            else -> previous.recoveryVerification
        }
        val updatedStep = previous.copy(
            status = nextStatus,
            note = nextNote,
            evidenceRef = evidenceRef?.takeIf { it.isNotBlank() } ?: previous.evidenceRef,
            recoveryVerification = nextRecovery,
        )
        if (updatedStep == previous) return current
        val updated = current.steps.mapIndexed { i, step -> if (i == index) updatedStep else step }
        val keeper = updatedStep.id.takeIf { nextStatus == STEP_ACTIVE }
        val normalized = if (keeper == null) {
            updated
        } else {
            updated.map { step ->
                if (step.id != keeper && step.status == STEP_ACTIVE) step.copy(status = STEP_PENDING) else step
            }
        }
        val root = read(context, scopeId)
        root.put(REVISION_KEY, current.revision + 1L)
        root.put(REVIEW_ONLY_KEY, false)
        if (root.optString(PLAN_ID_KEY).isBlank()) {
            root.put(PLAN_ID_KEY, current.planId?.takeIf { it.isNotBlank() } ?: ("plan-" + UUID.randomUUID()))
        }
        currentRunId(scopeId)?.let { root.put(EXECUTION_RUN_ID_KEY, it) }
        if (current.proposal != null && !root.has(PROPOSAL_KEY)) root.put(PROPOSAL_KEY, current.proposal)
        if (current.originalRequest != null && !root.has(ORIGINAL_REQUEST_KEY)) {
            root.put(ORIGINAL_REQUEST_KEY, current.originalRequest)
        }
        evidenceCallId?.takeIf { it.isNotBlank() }?.let { root.put(EVIDENCE_CALL_ID_KEY, it) }
        root.put("steps", encodeSteps(normalized))
        write(context, scopeId, root)
        publish(scopeId, normalized)
        readSnapshot(context, scopeId)
    }

    /** 整表替换步骤（`update_task_list set` / 清空 都走这里）。 */
    fun writeSteps(
        context: Context,
        scopeId: String,
        steps: List<WorkflowStep>,
        title: String? = null,
        evidenceCallId: String? = null,
    ): Snapshot = synchronized(this) {
        val root = read(context, scopeId)
        val next = root.optLong(REVISION_KEY, 0L) + 1L
        root.put(REVISION_KEY, next)
        if (title != null) root.put(TITLE_KEY, title.take(MAX_TITLE))
        evidenceCallId?.takeIf { it.isNotBlank() }?.let { root.put(EVIDENCE_CALL_ID_KEY, it) }
        if (steps.isEmpty()) {
            root.remove("steps")
            root.remove(PLAN_ID_KEY)
            root.remove(EXECUTION_RUN_ID_KEY)
            root.remove(DISMISSED_REVISION_KEY)
        } else {
            root.put("steps", encodeSteps(steps))
            if (root.optString(PLAN_ID_KEY).isBlank()) root.put(PLAN_ID_KEY, "plan-" + UUID.randomUUID())
            currentRunId(scopeId)?.let { root.put(EXECUTION_RUN_ID_KEY, it) }
        }
        write(context, scopeId, root)
        publish(scopeId, steps)
        readSnapshot(context, scopeId)
    }

    /** 清空清单：步骤清空但 revision 仍 +1，防止旧版本的迟来写入复活清单；plan_id / execution_run_id 一并移除。 */
    fun clearSteps(context: Context, scopeId: String): Snapshot = synchronized(this) {
        val snapshot = writeSteps(context, scopeId, emptyList())
        val root = read(context, scopeId)
        if (root.has(PLAN_ID_KEY) || root.has(EXECUTION_RUN_ID_KEY) || root.has(DISMISSED_REVISION_KEY)) {
            root.remove(PLAN_ID_KEY)
            root.remove(EXECUTION_RUN_ID_KEY)
            root.remove(DISMISSED_REVISION_KEY)
            write(context, scopeId, root)
            readSnapshot(context, scopeId)
        } else {
            snapshot
        }
    }

    /** 每次 run 开始时累加轮次，供预算提醒使用。 */
    fun bumpRound(context: Context, scopeId: String) {
        synchronized(this) {
            val root = read(context, scopeId)
            val goal = root.optJSONObject("goal") ?: return
            goal.put("roundsUsed", goal.optInt("roundsUsed", 0) + 1)
            root.put("goal", goal)
            write(context, scopeId, root)
        }
    }

    /** 注入 prompt 的摘要；空快照返回空串，不占 token。同一份数据只输出一次。 */
    fun contextSummary(context: Context, scopeId: String): String {
        val snapshot = runCatching { snapshot(context, scopeId) }.getOrNull() ?: return ""
        return contextSummary(snapshot)
    }

    /** 已有快照时的摘要（调用方只读一次盘，同时喂 `WorkflowInstructions.forRun`）。 */
    fun contextSummary(snapshot: Snapshot): String {
        if (snapshot.isEmpty) return ""
        return buildString {
            snapshot.goal?.let { goal ->
                append("## 当前目标\n")
                append(goal.title)
                if (goal.detail.isNotBlank()) {
                    append("\n")
                    append(goal.detail)
                }
                append("\n状态：")
                append(
                    when (goal.status) {
                        GOAL_PAUSED -> "已暂停"
                        GOAL_DONE -> "已完成"
                        else -> "进行中"
                    },
                )
                if (goal.roundBudget > 0) {
                    append("；轮次预算 ")
                    append(goal.roundsUsed)
                    append("/")
                    append(goal.roundBudget)
                    if (goal.roundsUsed > goal.roundBudget) {
                        append("\n**预算已超出**：不要继续自作主张推进。先用 ask_user 或直接询问用户，")
                        append("确认是追加预算（goal_manage set 提高 round_budget）还是收尾（goal_manage complete）。")
                    }
                }
                append("\n")
            }
            if (snapshot.steps.isNotEmpty()) {
                val done = snapshot.steps.count { it.status == STEP_DONE }
                val blocked = snapshot.steps.count { it.status == STEP_BLOCKED }
                append("\n## 计划（")
                append(done)
                append("/")
                append(snapshot.steps.size)
                if (blocked > 0) {
                    append("，受阻 ")
                    append(blocked)
                }
                append("）\n")
                snapshot.steps.forEach { step ->
                    append(
                        when (step.status) {
                            STEP_DONE -> "[x] "
                            STEP_ACTIVE -> "[>] "
                            STEP_BLOCKED -> "[!] "
                            else -> "[ ] "
                        },
                    )
                    append(step.id)
                    append(" ")
                    append(step.title)
                    if (step.dependsOn.isNotEmpty()) {
                        append("（依赖 ")
                        append(step.dependsOn.joinToString(", "))
                        append("）")
                    }
                    if (step.note.isNotBlank()) {
                        append(" —— ")
                        append(step.note.replace('\n', ' ').take(120))
                    }
                    append("\n")
                }
            }
        }
    }

    // ---- 纯函数：状态口径 / 步骤编解码 / 校验 / 方案文本 ----

    /** 内部状态 → Nexo 对外写法 `pending|running|done|blocked`。 */
    fun externalStatus(status: String?): String = when (stepStatusOf(status)) {
        STEP_ACTIVE -> EXT_RUNNING
        STEP_DONE -> EXT_DONE
        STEP_BLOCKED -> EXT_BLOCKED
        else -> EXT_PENDING
    }

    /** 状态归一：pending / in_progress（active、running）/ completed（done）/ blocked（failed）。 */
    fun stepStatusOf(raw: String?): String = when (raw?.trim()?.lowercase()) {
        STEP_DONE, "done", "complete", "finished", "success", "succeeded" -> STEP_DONE
        STEP_ACTIVE, "active", "running", "doing", "working" -> STEP_ACTIVE
        STEP_BLOCKED, "failed", "fail", "error", "cancelled", "canceled" -> STEP_BLOCKED
        else -> STEP_PENDING
    }

    fun goalStatusOf(raw: String?): String = when (raw) {
        GOAL_PAUSED, "pause", "paused" -> GOAL_PAUSED
        GOAL_DONE, "done", "complete", "completed" -> GOAL_DONE
        else -> GOAL_ACTIVE
    }

    fun encodeSteps(steps: List<WorkflowStep>): JSONArray = JSONArray().apply {
        steps.forEach { step ->
            put(
                JSONObject().apply {
                    put("id", step.id)
                    put("title", step.title)
                    put("status", externalStatus(step.status))
                    // 双写 note / detail（Nexo 读 detail，Fta 旧数据读 note）
                    put("note", step.note)
                    put("detail", step.note)
                    if (step.description.isNotBlank()) put("description", step.description.take(MAX_DETAIL))
                    if (step.verification.isNotBlank()) put("verification", step.verification.take(MAX_TITLE))
                    if (step.dependsOn.isNotEmpty()) put("depends_on", JSONArray(step.dependsOn))
                    if (step.requiredCapabilities.isNotEmpty()) {
                        put("required_capabilities", JSONArray(step.requiredCapabilities))
                    }
                    step.effectClass?.takeIf { it.isNotBlank() }?.let { put("effect", it) }
                    step.estimatedCost?.takeIf { it.isNotBlank() }?.let { put("estimated_cost", it) }
                    step.reversible?.let { put("reversible", it) }
                    step.evidenceRef?.takeIf { it.isNotBlank() }?.let { put("evidence_ref", it) }
                    step.recoveryVerification?.takeIf { it.isNotBlank() }?.let { value ->
                        val flag = value.toBooleanStrictOrNull()
                        if (flag != null) put("recovery_verification", flag) else put("recovery_verification", value)
                    }
                },
            )
        }
    }

    /** 读旧 JSON：缺字段给默认值，状态兼容 pending/active/running/in_progress/completed/done/blocked/failed/error。 */
    fun parseSteps(array: JSONArray?): List<WorkflowStep> {
        if (array == null) return emptyList()
        val out = ArrayList<WorkflowStep>(array.length())
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index)
            if (obj == null) {
                val title = array.optString(index).trim()
                if (title.isNotEmpty()) {
                    out += WorkflowStep(id = defaultStepId(index), title = title.take(MAX_TITLE))
                }
                continue
            }
            out += parseStepObject(obj, index, base = null)
        }
        return out
    }

    /**
     * `set` / `propose` 的 steps 解析：字符串元素或没写 id 的对象，按标题继承旧步骤的
     * 身份与计划内容（id / 依赖 / 能力 / 副作用 / 说明 / 核验），**进度类字段一律重置**：
     * status 只认本次显式传入（缺省 pending），note / evidenceRef / recoveryVerification
     * 不带旧回执（同名步骤重发 set 不能一上来全显示完成）。
     */
    fun buildSetSteps(array: JSONArray, existing: List<WorkflowStep>): List<WorkflowStep> {
        val out = ArrayList<WorkflowStep>(array.length())
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index)
            if (obj == null) {
                val title = array.optString(index).trim()
                if (title.isEmpty()) continue
                val previous = existing.firstOrNull { it.title == title }
                out += previous?.copy(
                    title = title.take(MAX_TITLE),
                    status = STEP_PENDING,
                    note = "",
                    evidenceRef = null,
                    recoveryVerification = null,
                ) ?: WorkflowStep(id = defaultStepId(index), title = title.take(MAX_TITLE))
                continue
            }
            val title = obj.optString("title").trim()
            if (title.isEmpty()) continue
            val previous = existing.firstOrNull { it.title == title }
            out += parseStepObject(obj, index, base = previous)
        }
        return out
    }

    private fun parseStepObject(obj: JSONObject, index: Int, base: WorkflowStep?): WorkflowStep {
        val title = obj.optString("title").trim().ifBlank { "步骤 ${index + 1}" }
        val explicitId = obj.optString("id").trim().takeIf { it.isNotEmpty() }
        // 进度类字段只认本次显式传入：不从 base 继承，避免旧进度被新清单继承。
        val status = if (obj.has("status")) stepStatusOf(obj.optString("status")) else STEP_PENDING
        val note = when {
            obj.has("detail") -> obj.optString("detail").take(MAX_DETAIL)
            obj.has("note") -> obj.optString("note").take(MAX_DETAIL)
            else -> ""
        }
        val description = if (obj.has("description")) obj.optString("description").take(MAX_DETAIL)
        else base?.description.orEmpty()
        val verification = if (obj.has("verification")) obj.optString("verification").take(MAX_TITLE)
        else base?.verification.orEmpty()
        val dependsOn = if (obj.has("depends_on") || obj.has("dependsOn")) {
            readStringArray(obj, "depends_on", "dependsOn")
        } else {
            base?.dependsOn.orEmpty()
        }
        val capabilities = if (obj.has("required_capabilities") || obj.has("requiredCapabilities")) {
            readStringArray(obj, "required_capabilities", "requiredCapabilities")
        } else {
            base?.requiredCapabilities.orEmpty()
        }
        val effectClass = when {
            obj.has("effect") -> obj.optString("effect").trim().takeIf { it.isNotEmpty() }
            obj.has("effect_class") -> obj.optString("effect_class").trim().takeIf { it.isNotEmpty() }
            else -> base?.effectClass
        }
        val estimatedCost = when {
            obj.has("estimated_cost") -> obj.optString("estimated_cost").trim().takeIf { it.isNotEmpty() }
            obj.has("estimatedCost") -> obj.optString("estimatedCost").trim().takeIf { it.isNotEmpty() }
            else -> base?.estimatedCost
        }
        val reversible = if (obj.has("reversible") && !obj.isNull("reversible")) {
            obj.optBoolean("reversible")
        } else {
            base?.reversible
        }
        val evidenceRef = when {
            obj.has("evidence_ref") -> obj.optString("evidence_ref").trim().takeIf { it.isNotEmpty() }
            obj.has("evidence_call_id") -> obj.optString("evidence_call_id").trim().takeIf { it.isNotEmpty() }
            else -> null
        }
        val recovery = when {
            obj.has("recovery_verification") && !obj.isNull("recovery_verification") ->
                normalizeRecovery(obj.opt("recovery_verification"))
            obj.has("recoveryVerification") && !obj.isNull("recoveryVerification") ->
                normalizeRecovery(obj.opt("recoveryVerification"))
            else -> null
        }
        return WorkflowStep(
            id = explicitId ?: base?.id ?: defaultStepId(index),
            title = title.take(MAX_TITLE),
            status = status,
            note = note,
            description = description,
            verification = verification,
            dependsOn = dependsOn,
            requiredCapabilities = capabilities,
            effectClass = effectClass,
            estimatedCost = estimatedCost,
            reversible = reversible,
            evidenceRef = evidenceRef,
            recoveryVerification = recovery,
        )
    }

    private fun normalizeRecovery(value: Any?): String? = when (value) {
        null -> null
        is Boolean -> value.toString()
        is String -> value.trim().takeIf { it.isNotEmpty() }
        else -> value.toString()
    }

    /** 缺省步骤 id：Nexo 口径 s1, s2, … */
    fun defaultStepId(index: Int): String = "s${index + 1}"

    private fun readStringArray(obj: JSONObject, vararg keys: String): List<String> {
        for (key in keys) {
            val array = obj.optJSONArray(key) ?: continue
            return (0 until array.length())
                .mapNotNull { i -> array.optString(i).trim().takeIf { it.isNotEmpty() } }
                .distinct()
        }
        return emptyList()
    }

    /** 归一：重复 id 加 `-2`/`-3` 后缀；同时最多一个 running（保列表里第一个）。 */
    fun normalizeSteps(steps: List<WorkflowStep>): List<WorkflowStep> {
        val used = HashSet<String>()
        val deduped = steps.map { step ->
            var candidate = step.id
            if (!used.add(candidate)) {
                var suffix = 2
                while (!used.add("${step.id}-$suffix")) suffix++
                candidate = "${step.id}-$suffix"
            }
            if (candidate == step.id) step else step.copy(id = candidate)
        }
        val keeper = deduped.firstOrNull { it.status == STEP_ACTIVE }?.id
        return deduped.map { step ->
            if (keeper != null && step.status == STEP_ACTIVE && step.id != keeper) {
                step.copy(status = STEP_PENDING)
            } else {
                step
            }
        }
    }

    /** 校验（Nexo `PlanDocument` init 口径）：1..40、id 唯一、依赖存在、无环、同时 RUNNING≤1。 */
    fun validateSteps(steps: List<WorkflowStep>): String? {
        if (steps.size !in MIN_STEPS..MAX_STEPS) return CODE_SIZE
        val ids = steps.map { it.id }
        if (ids.toSet().size != ids.size) return CODE_ID_DUPLICATE
        val idSet = ids.toSet()
        if (steps.any { step -> step.dependsOn.any { it !in idSet } }) return CODE_STEP_UNKNOWN
        if (hasCycle(steps)) return CODE_CYCLE
        if (steps.count { it.status == STEP_ACTIVE } > 1) return CODE_MULTIPLE_RUNNING
        return null
    }

    fun hasCycle(steps: List<WorkflowStep>): Boolean {
        val idSet = steps.mapTo(HashSet()) { it.id }
        if (steps.any { it.dependsOn.contains(it.id) }) return true
        val edges = steps.associate { it.id to it.dependsOn.filter { dep -> dep in idSet && dep != it.id } }
        val state = HashMap<String, Int>()
        fun visit(id: String): Boolean {
            when (state[id]) {
                1 -> return true
                2 -> return false
            }
            state[id] = 1
            edges[id].orEmpty().forEach { dep -> if (visit(dep)) return true }
            state[id] = 2
            return false
        }
        return steps.any { visit(it.id) }
    }

    /**
     * Nexo `WorkflowStepRecovery.adopt`：中断恢复只本地改状态，不重放操作。
     * - running 且 effect=READ（或未标 effect）→ 可重新调度，退回 pending；
     * - running / blocked 且 effect 非 READ → blocked + recovery_verification=true。
     */
    fun adoptSteps(steps: List<WorkflowStep>): List<WorkflowStep> = steps.map { step ->
        val effect = step.effectClass?.trim()?.uppercase()
        val readOnly = effect == null || effect == "READ"
        when {
            step.status == STEP_ACTIVE && readOnly -> step.copy(status = STEP_PENDING)
            step.status == STEP_ACTIVE -> step.copy(
                status = STEP_BLOCKED,
                note = "上次可能已执行；本轮只核对实际结果，不重复操作",
                recoveryVerification = "true",
            )
            step.status == STEP_BLOCKED && !readOnly && step.recoveryVerification != "true" ->
                step.copy(recoveryVerification = "true")
            else -> step
        }
    }

    /** Nexo `propose` 的方案正文口径：标题（默认「可执行计划」）+ summary + 编号步骤 + 核验行。 */
    fun buildProposalText(title: String?, summary: String?, steps: List<WorkflowStep>): String = buildString {
        appendLine(title?.takeIf { it.isNotBlank() } ?: "可执行计划")
        summary?.takeIf { it.isNotBlank() }?.let { appendLine(it) }
        steps.forEachIndexed { index, step ->
            appendLine("${index + 1}. ${step.title}")
            appendLine("核验：${step.verification}")
        }
    }.trim()

    /** Nexo `WorkflowRequirements.isExecutableReview`：每步要有可执行标题与具体核验。 */
    fun isExecutableProposal(steps: List<WorkflowStep>): Boolean = WorkflowRequirements.isExecutableReview(steps)

    /** 数据模型 ↔ 磁盘 JSON 的读写路径（纯函数，单测可脱离 Context）。 */
    fun stateFile(filesDir: File, scopeId: String): File =
        File(File(filesDir, DIR), "${scopeId.ifBlank { "default" }}.json")

    fun legacyStateFile(filesDir: File, scopeId: String): File =
        File(File(filesDir, LEGACY_DIR), "${scopeId.ifBlank { "default" }}.json")

    /**
     * 读根 JSON：新路径优先；新文件不存在而旧路径存在时读旧文件并回写新路径
     * （一次性迁移，旧文件保留不删）。纯函数，单测直接调。
     */
    fun readWithMigration(target: File, legacy: File): JSONObject {
        if (target.isFile) {
            return runCatching { JSONObject(target.readText(Charsets.UTF_8)) }.getOrDefault(JSONObject())
        }
        if (!legacy.isFile) return JSONObject()
        val root = runCatching { JSONObject(legacy.readText(Charsets.UTF_8)) }.getOrDefault(JSONObject())
        if (root.length() > 0) writeJsonFile(target, root)
        return root
    }

    fun writeJsonFile(target: File, root: JSONObject) {
        runCatching {
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, "${target.name}.tmp")
            temp.writeText(root.toString(), Charsets.UTF_8)
            if (!temp.renameTo(target)) {
                target.writeText(root.toString(), Charsets.UTF_8)
                temp.delete()
            }
        }
    }

    // ---- 读写 ----

    private fun readSnapshot(context: Context, scopeId: String): Snapshot {
        val root = read(context, scopeId)
        val goal = root.optJSONObject("goal")?.let { obj ->
            WorkflowGoal(
                title = obj.optString("title"),
                detail = obj.optString("detail"),
                status = obj.optString("status", GOAL_ACTIVE),
                roundBudget = obj.optInt("roundBudget", 0),
                roundsUsed = obj.optInt("roundsUsed", 0),
                createdAt = obj.optLong("createdAt"),
                updatedAt = obj.optLong("updatedAt"),
            )
        }
        return Snapshot(
            goal = goal,
            steps = parseSteps(root.optJSONArray("steps")),
            revision = root.optLong(REVISION_KEY, 0L).coerceAtLeast(0L),
            dismissedRevision = root.optLong(DISMISSED_REVISION_KEY, 0L).coerceAtLeast(0L),
            title = root.optString(TITLE_KEY).takeIf { it.isNotBlank() },
            evidenceCallId = root.optString(EVIDENCE_CALL_ID_KEY).takeIf { it.isNotBlank() },
            proposal = root.optString(PROPOSAL_KEY).takeIf { it.isNotBlank() },
            originalRequest = root.optString(ORIGINAL_REQUEST_KEY).takeIf { it.isNotBlank() },
            reviewOnly = root.optBoolean(REVIEW_ONLY_KEY, false),
            planId = root.optString(PLAN_ID_KEY).takeIf { it.isNotBlank() },
            executionRunId = root.optString(EXECUTION_RUN_ID_KEY).takeIf { it.isNotBlank() },
        )
    }

    private fun publish(scopeId: String, steps: List<WorkflowStep>) {
        runCatching { AgentTaskListStore.publish(scopeId, steps) }
    }

    private fun read(context: Context, scopeId: String): JSONObject = runCatching {
        readWithMigration(stateFile(context.filesDir, scopeId), legacyStateFile(context.filesDir, scopeId))
    }.getOrElse {
        AndroidAgentLogger.warn("Workflow state read failed: type=${it.safeLogType()}")
        JSONObject()
    }

    private fun write(context: Context, scopeId: String, root: JSONObject) {
        runCatching {
            writeJsonFile(stateFile(context.filesDir, scopeId), root)
        }.onFailure {
            AndroidAgentLogger.warn("Workflow state write failed: type=${it.safeLogType()}")
        }
    }

    class PlanConflictException(message: String) : IllegalArgumentException(message)
    class PlanInvalidException(val code: String) : IllegalArgumentException(code)
}
