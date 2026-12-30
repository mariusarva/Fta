package io.github.mangi.eta.agent.tool

import android.content.Context
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.AgentToolSchema
import io.github.mangi.eta.agent.tasklist.TaskListItemSnapshot
import io.github.mangi.eta.agent.tasklist.TaskListItemStatus
import io.github.mangi.eta.agent.tasklist.TaskListSnapshot
import io.github.mangi.eta.agent.workflow.WorkflowEvidence
import io.github.mangi.eta.agent.workflow.WorkflowStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

internal enum class AgentTaskStatus(val raw: String) {
    PENDING("pending"),
    IN_PROGRESS("in_progress"),
    COMPLETED("completed"),
    BLOCKED("blocked");

    companion object {
        /** 读旧数据兼容 pending / active / done / in_progress / completed / blocked / failed。 */
        fun from(raw: String?): AgentTaskStatus = when (raw?.trim()?.lowercase()) {
            "in_progress", "active", "running", "doing", "working" -> IN_PROGRESS
            "completed", "done", "complete", "finished", "success", "succeeded" -> COMPLETED
            "blocked", "failed", "fail", "error", "cancelled", "canceled" -> BLOCKED
            else -> PENDING
        }
    }
}

internal data class AgentTaskItem(
    val id: String,
    val title: String,
    val status: AgentTaskStatus = AgentTaskStatus.PENDING,
    val note: String? = null,
    val description: String? = null,
    val verification: String? = null,
    val dependsOn: List<String> = emptyList(),
    /** Nexo `PlanStep.required_capabilities`。 */
    val requiredCapabilities: List<String> = emptyList(),
    /** Nexo `PlanStep.effect`（READ / REVERSIBLE_WRITE / …）。 */
    val effectClass: String? = null,
    val estimatedCost: String? = null,
    val reversible: Boolean? = null,
    /** Nexo `PlanStepProgress.evidenceRef`。 */
    val evidenceRef: String? = null,
    /** Nexo `PlanStepProgress.recoveryVerification`（"true" 表示只核对不重发）。 */
    val recoveryVerification: String? = null,
)

/** `AgentTaskItem` ↔ 持久化模型（`files/workflow-state/<scopeId>.json` 的 steps[]）。 */
internal fun AgentTaskItem.toWorkflowStep(): WorkflowStore.WorkflowStep =
    WorkflowStore.WorkflowStep(
        id = id,
        title = title,
        status = WorkflowStore.stepStatusOf(status.raw),
        note = note.orEmpty(),
        description = description.orEmpty(),
        verification = verification.orEmpty(),
        dependsOn = dependsOn,
        requiredCapabilities = requiredCapabilities,
        effectClass = effectClass,
        estimatedCost = estimatedCost,
        reversible = reversible,
        evidenceRef = evidenceRef,
        recoveryVerification = recoveryVerification,
    )

internal fun WorkflowStore.WorkflowStep.toTaskItem(): AgentTaskItem =
    AgentTaskItem(
        id = id,
        title = title,
        status = AgentTaskStatus.from(status),
        note = note.takeIf { it.isNotBlank() },
        description = description.takeIf { it.isNotBlank() },
        verification = verification.takeIf { it.isNotBlank() },
        dependsOn = dependsOn,
        requiredCapabilities = requiredCapabilities,
        effectClass = effectClass,
        estimatedCost = estimatedCost,
        reversible = reversible,
        evidenceRef = evidenceRef,
        recoveryVerification = recoveryVerification,
    )

/**
 * 任务清单的 UI 投影：数据本体在 [WorkflowStore]（`files/workflow-state/<scopeId>.json`），
 * 这里只维护「scopeId → 当前清单」的 StateFlow 供 `TaskProgressBar` 收集。
 *
 * `update_task_list` / `plan_manage` 写盘后都经 [publish] 落到同一份投影，所以两条链路
 * 写出来的步骤在进度条里看到的是同一张清单。
 */
internal object AgentTaskListStore {
    /** 无会话 ID 时统一落到这个 scope（与 `WorkflowStore` 文件名口径一致）。 */
    const val DEFAULT_SCOPE = "default"

    private val _all = MutableStateFlow<Map<String, List<AgentTaskItem>>>(emptyMap())
    val all: StateFlow<Map<String, List<AgentTaskItem>>> = _all

    fun scopeKey(conversationId: String?): String =
        conversationId?.takeIf { it.isNotBlank() } ?: DEFAULT_SCOPE

    fun tasks(conversationId: String): List<AgentTaskItem> =
        _all.value[scopeKey(conversationId)].orEmpty()

    /** 首次组合 / 切会话时从磁盘补齐当前 scope，保证重启后进度条还在。 */
    fun refresh(context: Context, conversationId: String) {
        val scope = scopeKey(conversationId)
        val snapshot = runCatching { WorkflowStore.snapshot(context, scope) }.getOrNull()
        val steps = if (snapshot != null && snapshot.revision > 0L && snapshot.revision <= snapshot.dismissedRevision) {
            emptyList()
        } else {
            snapshot?.steps.orEmpty()
        }
        publish(scope, steps)
    }

    /** `WorkflowStore` 每次落盘后回调：同一份数据只推一次。 */
    fun publish(scopeId: String, steps: List<WorkflowStore.WorkflowStep>) {
        val key = scopeKey(scopeId)
        val items = steps.map { it.toTaskItem() }
        _all.value = if (items.isEmpty()) _all.value - key else _all.value + (key to items)
    }
}

/** 写入结果：与存储、Context 无关的纯数据，便于单测。 */
internal sealed interface TaskListWriteResult {
    data class Ok(
        val items: List<AgentTaskItem>,
        val cleared: Boolean = false,
        val staleMerged: Boolean = false,
    ) : TaskListWriteResult

    data class Failure(val code: String, val message: String) : TaskListWriteResult
}

/**
 * 任务清单的校验与合并规则（照 Nexo `WorkflowChecklist` 口径，去掉审批相关部分）：
 * - 步骤数 1..40；空表等价 clear；
 * - 重复 id 自动加 `-2` / `-3` 后缀；
 * - `depends_on` 必须指向存在的步骤，依赖图无环；
 * - 同一时刻最多一个 `in_progress`，多余降为 `pending`；
 * - `expected_revision` 大于当前版本报 `CHECKLIST_REVISION_CONFLICT`；小于当前版本按 stale 合并。
 * 全部是纯函数，不碰 Android Context。
 */
internal object TaskListPolicy {
    const val CODE_SIZE_INVALID = "CHECKLIST_SIZE_INVALID"
    const val CODE_STEP_UNKNOWN = "CHECKLIST_STEP_UNKNOWN"
    const val CODE_CYCLE = "CHECKLIST_CYCLE"
    const val CODE_REVISION_CONFLICT = "CHECKLIST_REVISION_CONFLICT"

    fun failure(code: String, message: String): TaskListWriteResult.Failure =
        TaskListWriteResult.Failure(code, message)

    /** 解析 `tasks` 数组：缺 id 用 `s1..`、缺 title 给「步骤 N」，状态走 4 态归一，重复 id 去重。 */
    fun parseItems(array: JSONArray): List<AgentTaskItem> {
        val raw = ArrayList<AgentTaskItem>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val title = o.optString("title").ifBlank { "步骤 ${i + 1}" }
            val id = o.optString("id").ifBlank { WorkflowStore.defaultStepId(i) }
            val status = AgentTaskStatus.from(o.optString("status"))
            val note = o.optString("note").ifBlank { o.optString("detail") }.takeIf { it.isNotBlank() }
            raw += AgentTaskItem(
                id = id,
                title = title,
                status = status,
                note = note,
                description = o.optString("description").takeIf { it.isNotBlank() },
                verification = o.optString("verification").takeIf { it.isNotBlank() },
                dependsOn = readStringArray(o, "depends_on", "dependsOn"),
                requiredCapabilities = readStringArray(o, "required_capabilities", "requiredCapabilities"),
                effectClass = when {
                    o.has("effect") -> o.optString("effect").trim().takeIf { it.isNotEmpty() }
                    o.has("effect_class") -> o.optString("effect_class").trim().takeIf { it.isNotEmpty() }
                    else -> null
                },
                estimatedCost = when {
                    o.has("estimated_cost") -> o.optString("estimated_cost").trim().takeIf { it.isNotEmpty() }
                    o.has("estimatedCost") -> o.optString("estimatedCost").trim().takeIf { it.isNotEmpty() }
                    else -> null
                },
                reversible = if (o.has("reversible") && !o.isNull("reversible")) o.optBoolean("reversible") else null,
                evidenceRef = when {
                    o.has("evidence_ref") -> o.optString("evidence_ref").trim().takeIf { it.isNotEmpty() }
                    o.has("evidence_call_id") -> o.optString("evidence_call_id").trim().takeIf { it.isNotEmpty() }
                    else -> null
                },
                recoveryVerification = recoveryOf(o),
            )
        }
        return dedupeIds(raw)
    }

    private fun recoveryOf(o: JSONObject): String? {
        val raw = when {
            o.has("recovery_verification") && !o.isNull("recovery_verification") -> o.opt("recovery_verification")
            o.has("recoveryVerification") && !o.isNull("recoveryVerification") -> o.opt("recoveryVerification")
            else -> null
        }
        return when (raw) {
            null -> null
            is Boolean -> raw.toString()
            is String -> raw.trim().takeIf { it.isNotEmpty() }
            else -> raw.toString()
        }
    }

    private fun readStringArray(o: JSONObject, vararg keys: String): List<String> {
        for (key in keys) {
            val array = o.optJSONArray(key) ?: continue
            return (0 until array.length())
                .mapNotNull { i -> array.optString(i).trim().takeIf { it.isNotEmpty() } }
                .distinct()
        }
        return emptyList()
    }

    /** 重复 id 自动加 `-2` / `-3` 后缀（第一份保持原 id）。 */
    fun dedupeIds(items: List<AgentTaskItem>): List<AgentTaskItem> {
        val used = HashSet<String>()
        return items.map { item ->
            var candidate = item.id
            if (!used.add(candidate)) {
                var suffix = 2
                while (!used.add("${item.id}-$suffix")) suffix++
                candidate = "${item.id}-$suffix"
            }
            if (candidate == item.id) item else item.copy(id = candidate)
        }
    }

    /** stale 写入（旧版本号）：按 id 合并，保留旧步骤的 note/status/描述/核验/能力与回执字段。 */
    fun mergeStale(incoming: List<AgentTaskItem>, existing: List<AgentTaskItem>): List<AgentTaskItem> {
        if (existing.isEmpty()) return incoming
        val byId = existing.associateBy { it.id }
        return incoming.map { item ->
            val old = byId[item.id] ?: return@map item
            item.copy(
                status = old.status,
                note = old.note ?: item.note,
                description = item.description ?: old.description,
                verification = item.verification ?: old.verification,
                requiredCapabilities = item.requiredCapabilities.ifEmpty { old.requiredCapabilities },
                effectClass = item.effectClass ?: old.effectClass,
                estimatedCost = item.estimatedCost ?: old.estimatedCost,
                reversible = item.reversible ?: old.reversible,
                evidenceRef = old.evidenceRef ?: item.evidenceRef,
                recoveryVerification = old.recoveryVerification ?: item.recoveryVerification,
            )
        }
    }

    fun revisionConflict(expectedRevision: Long?, currentRevision: Long): TaskListWriteResult.Failure? =
        if (expectedRevision != null && expectedRevision > currentRevision) {
            failure(CODE_REVISION_CONFLICT, "expected_revision=$expectedRevision 大于当前版本 $currentRevision")
        } else {
            null
        }

    fun validateSize(items: List<AgentTaskItem>): TaskListWriteResult.Failure? =
        if (items.size < WorkflowStore.MIN_STEPS || items.size > WorkflowStore.MAX_STEPS) {
            failure(
                CODE_SIZE_INVALID,
                "步骤数须在 ${WorkflowStore.MIN_STEPS}..${WorkflowStore.MAX_STEPS} 之间，当前 ${items.size}",
            )
        } else {
            null
        }

    fun validateDependencies(items: List<AgentTaskItem>): TaskListWriteResult.Failure? {
        val ids = items.mapTo(HashSet()) { it.id }
        items.forEach { item ->
            item.dependsOn.forEach { dep ->
                if (dep !in ids) {
                    return failure(CODE_STEP_UNKNOWN, "步骤 ${item.id} 依赖不存在的步骤 $dep")
                }
            }
        }
        return if (hasCycle(items)) failure(CODE_CYCLE, "步骤依赖成环") else null
    }

    fun hasCycle(items: List<AgentTaskItem>): Boolean {
        val ids = items.mapTo(HashSet()) { it.id }
        val edges = items.associate { item -> item.id to item.dependsOn.filter { it in ids && it != item.id } }
        // 自依赖直接算环
        if (items.any { item -> item.dependsOn.contains(item.id) }) return true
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
        return items.any { visit(it.id) }
    }

    /** 同一时刻只允许一个 in_progress：优先保留 [preferredId]，否则保留列表里第一个。 */
    fun demoteExtraInProgress(items: List<AgentTaskItem>, preferredId: String? = null): List<AgentTaskItem> {
        val keeper = items.firstOrNull { it.status == AgentTaskStatus.IN_PROGRESS && (preferredId == null || it.id == preferredId) }?.id
            ?: items.firstOrNull { it.status == AgentTaskStatus.IN_PROGRESS }?.id
        return items.map { item ->
            if (item.status == AgentTaskStatus.IN_PROGRESS && item.id != keeper) {
                item.copy(status = AgentTaskStatus.PENDING)
            } else {
                item
            }
        }
    }

    /** 单条非空清单的统一归一：数量 → 依赖 → in_progress 降级。 */
    fun normalize(items: List<AgentTaskItem>, preferredInProgressId: String? = null): TaskListWriteResult {
        validateSize(items)?.let { return it }
        validateDependencies(items)?.let { return it }
        return TaskListWriteResult.Ok(demoteExtraInProgress(items, preferredInProgressId))
    }

    /** `action=set`：整表替换（空数组 = clear），stale 时按 id 合并旧步。 */
    fun applySet(
        tasks: JSONArray,
        existing: List<AgentTaskItem>,
        currentRevision: Long,
        expectedRevision: Long?,
    ): TaskListWriteResult {
        revisionConflict(expectedRevision, currentRevision)?.let { return it }
        val parsed = parseItems(tasks)
        if (parsed.isEmpty()) {
            return TaskListWriteResult.Ok(emptyList(), cleared = true)
        }
        val stale = expectedRevision != null && expectedRevision < currentRevision
        val merged = if (stale) mergeStale(parsed, existing) else parsed
        val normalized = normalize(merged)
        return if (stale && normalized is TaskListWriteResult.Ok) {
            normalized.copy(staleMerged = true)
        } else {
            normalized
        }
    }

    /** `action=update_step`：按 step_id 匹配（找不到再按 title），只改该步并保留其余步顺序。 */
    fun applyUpdateStep(
        existing: List<AgentTaskItem>,
        stepId: String?,
        title: String?,
        status: AgentTaskStatus?,
        note: String?,
        hasNote: Boolean,
        currentRevision: Long,
        expectedRevision: Long?,
        evidenceRef: String? = null,
        hasEvidenceRef: Boolean = false,
        recoveryVerification: String? = null,
        hasRecoveryVerification: Boolean = false,
    ): TaskListWriteResult {
        revisionConflict(expectedRevision, currentRevision)?.let { return it }
        if (existing.isEmpty()) {
            return failure(CODE_STEP_UNKNOWN, "清单为空，没有可更新的步骤")
        }
        var index = if (!stepId.isNullOrBlank()) existing.indexOfFirst { it.id == stepId } else -1
        if (index < 0 && !title.isNullOrBlank()) {
            index = existing.indexOfFirst { it.title == title }
        }
        if (index < 0) {
            return failure(CODE_STEP_UNKNOWN, "找不到步骤 ${stepId ?: title ?: "(未指定 step_id)"}")
        }
        val targetId = existing[index].id
        val updated = existing.mapIndexed { i, item ->
            if (i != index) {
                item
            } else {
                item.copy(
                    status = status ?: item.status,
                    note = if (hasNote) note?.takeIf { it.isNotBlank() } else item.note,
                    evidenceRef = if (hasEvidenceRef) {
                        evidenceRef?.takeIf { it.isNotBlank() } ?: item.evidenceRef
                    } else {
                        item.evidenceRef
                    },
                    recoveryVerification = if (hasRecoveryVerification) {
                        recoveryVerification?.takeIf { it.isNotBlank() }
                    } else {
                        item.recoveryVerification
                    },
                )
            }
        }
        return normalize(updated, preferredInProgressId = targetId)
    }
}

internal object AgentTaskListTools {
    const val NAME = "update_task_list"

    fun appendTo(tools: JSONArray) {
        val statusEnum = JSONArray()
            .put(AgentTaskStatus.PENDING.raw)
            .put(AgentTaskStatus.IN_PROGRESS.raw)
            .put(AgentTaskStatus.COMPLETED.raw)
            .put(AgentTaskStatus.BLOCKED.raw)
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray().put("set").put("update_step"))
                    .put("description", "set（默认）整体替换清单；update_step 只更新一个步骤"),
            )
            .put("title", JSONObject().put("type", "string").put("description", "清单标题（可选，set 时生效）"))
            .put(
                "tasks",
                JSONObject()
                    .put("type", "array")
                    .put("description", "完整步骤列表（set 用；空数组等价清空清单），最多 ${WorkflowStore.MAX_STEPS} 条")
                    .put(
                        "items",
                        JSONObject()
                            .put("type", "object")
                            .put(
                                "properties",
                                JSONObject()
                                    .put("id", JSONObject().put("type", "string").put("description", "稳定唯一标识，缺省自动生成 s1, s2, …；重复自动加 -2/-3"))
                                    .put("title", JSONObject().put("type", "string").put("description", "步骤标题"))
                                    .put("status", JSONObject().put("type", "string").put("enum", statusEnum).put("description", "pending / in_progress / completed / blocked"))
                                    .put("note", JSONObject().put("type", "string").put("description", "可选备注或结论（detail 的兼容别名）"))
                                    .put("detail", JSONObject().put("type", "string").put("description", "可选进度说明或阻塞原因（Nexo 口径，≤1000 字）"))
                                    .put("description", JSONObject().put("type", "string").put("description", "可选补充说明（步内展开可见）"))
                                    .put("verification", JSONObject().put("type", "string").put("description", "可选核验方式；缺省按「${WorkflowStore.DEFAULT_VERIFICATION}」处理"))
                                    .put(
                                        "depends_on",
                                        JSONObject()
                                            .put("type", "array")
                                            .put("description", "依赖的步骤 id 列表；必须指向本清单里存在的步骤且不成环")
                                            .put("items", JSONObject().put("type", "string")),
                                    )
                                    .put(
                                        "required_capabilities",
                                        JSONObject()
                                            .put("type", "array")
                                            .put("description", "所需能力标签（Nexo 键名）")
                                            .put("items", JSONObject().put("type", "string")),
                                    )
                                    .put("effect", JSONObject().put("type", "string").put("description", "副作用等级（Nexo 键名 effect / effect_class）：READ / REVERSIBLE_WRITE / IDEMPOTENT_WRITE / NON_IDEMPOTENT_WRITE / DESTRUCTIVE / EXTERNAL_SIDE_EFFECT / GUI_ACTION / HIGH_RISK"))
                                    .put("estimated_cost", JSONObject().put("type", "string").put("description", "预估代价（Nexo 键名）"))
                                    .put("reversible", JSONObject().put("type", "boolean").put("description", "该步骤是否可回滚（Nexo 键名）"))
                                    .put("evidence_ref", JSONObject().put("type", "string").put("description", "工具回执编号（Nexo 键名 evidence_ref / evidence_call_id）"))
                                    .put("recovery_verification", JSONObject().put("type", "string").put("description", "中断恢复核对标记（Nexo 键名 recovery_verification，true 表示只核对不重发）")),
                            )
                            .put("required", JSONArray().put("title").put("status")),
                    ),
            )
            .put("step_id", JSONObject().put("type", "string").put("description", "update_step 的目标步骤 id（找不到再按 title）"))
            .put("status", JSONObject().put("type", "string").put("enum", statusEnum).put("description", "update_step 的新状态"))
            .put("note", JSONObject().put("type", "string").put("description", "update_step 的新备注"))
            .put("detail", JSONObject().put("type", "string").put("description", "update_step 的新进度说明（note 的 Nexo 别名）"))
            .put("evidence_call_id", JSONObject().put("type", "string").put("description", "工具回执编号（Nexo 键名）；写入步骤 evidence_ref 并回显在返回 content 里"))
            .put("evidence_ref", JSONObject().put("type", "string").put("description", "同 evidence_call_id（Nexo 文档键名）"))
            .put("recovery_verification", JSONObject().put("type", "string").put("description", "中断恢复核对标记"))
            .put(
                "expected_revision",
                JSONObject()
                    .put("type", "integer")
                    .put("description", "乐观并发版本号；缺省取当前版本。大于当前版本报 CHECKLIST_REVISION_CONFLICT，小于当前版本按 stale 合并"),
            )
        tools.put(
            AgentToolSchema.function(
                name = NAME,
                description = "维护当前任务的多步执行清单（与 plan_manage 共用同一份持久化计划数据）。" +
                    "action=set（缺省）传完整 tasks 整体替换，旧步骤按 id 保留 note/status；" +
                    "action=update_step 只改一个步骤（step_id 匹配，找不到再按 title），其余步骤保持原样。" +
                    "状态四态：pending / in_progress / completed / blocked；同一时刻最多一个 in_progress；步骤数 1..${WorkflowStore.MAX_STEPS}；" +
                    "空 tasks 等价清空。用户能在输入框上方看到实时进度。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", properties),
            ),
        )
    }

    fun execute(context: Context, conversationId: String?, args: JSONObject): AgentModelClient.ToolResult {
        val scopeId = AgentTaskListStore.scopeKey(conversationId)
        val state = WorkflowStore.snapshot(context, scopeId)
        val currentRevision = state.revision
        val existing = state.steps.map { it.toTaskItem() }
        val expected = if (args.has("expected_revision")) args.optLong("expected_revision", currentRevision) else null
        val action = args.optString("action").trim().lowercase().ifBlank { "set" }
        var resolvedEvidenceRef: String? = null

        val outcome = when (action) {
            "update_step" -> {
                val statusRaw = args.optString("status").takeIf { it.isNotBlank() }
                val detail = when {
                    args.has("detail") -> args.optString("detail")
                    args.has("note") -> args.optString("note")
                    else -> null
                }
                val hasDetail = args.has("detail") || args.has("note")
                val evidenceCallId = args.optString("evidence_call_id").takeIf { it.isNotBlank() }
                    ?: args.optString("evidence_ref").takeIf { it.isNotBlank() }
                val targetStepId = args.optString("step_id").takeIf { it.isNotBlank() }
                    ?: existing.firstOrNull { it.title.equals(args.optString("title").trim(), ignoreCase = true) }?.id
                val evidence = WorkflowEvidence.reference(scopeId, evidenceCallId.orEmpty(), targetStepId.orEmpty())
                resolvedEvidenceRef = evidence
                TaskListPolicy.applyUpdateStep(
                    existing = existing,
                    stepId = args.optString("step_id").takeIf { it.isNotBlank() },
                    title = args.optString("title").takeIf { it.isNotBlank() },
                    status = statusRaw?.let(AgentTaskStatus::from),
                    note = detail,
                    hasNote = hasDetail,
                    currentRevision = currentRevision,
                    expectedRevision = expected,
                    evidenceRef = evidence,
                    hasEvidenceRef = evidence != null,
                    recoveryVerification = args.optString("recovery_verification").takeIf { args.has("recovery_verification") },
                    hasRecoveryVerification = args.has("recovery_verification"),
                )
            }
            "set", "" -> {
                val array = args.optJSONArray("tasks") ?: args.optJSONArray("items")
                    ?: return toolResult(
                        JSONObject()
                            .put("ok", false)
                            .put("code", "INVALID_ARGUMENT")
                            .put("error", "tasks 或 items 是必填数组"),
                    )
                TaskListPolicy.applySet(
                    tasks = array,
                    existing = existing,
                    currentRevision = currentRevision,
                    expectedRevision = expected,
                )
            }
            else -> TaskListWriteResult.Failure("UNKNOWN_ACTION", "未知 action：$action（支持 set / update_step）")
        }

        val ok = when (outcome) {
            is TaskListWriteResult.Failure -> return toolResult(
                JSONObject()
                    .put("ok", false)
                    .put("code", outcome.code)
                    .put("error", outcome.message),
            )
            is TaskListWriteResult.Ok -> outcome
        }
        val title = if (action == "set" || action.isEmpty()) {
            args.optString("title").takeIf { it.isNotBlank() } ?: state.title
        } else {
            state.title
        }
        val evidenceCallId = args.optString("evidence_call_id").takeIf { it.isNotBlank() }
            ?: args.optString("evidence_ref").takeIf { it.isNotBlank() }
        val written = if (ok.cleared) {
            WorkflowStore.clearSteps(context, scopeId)
        } else {
            WorkflowStore.writeSteps(context, scopeId, ok.items.map { it.toWorkflowStep() }, title, evidenceCallId)
        }
        val finalItems = if (ok.cleared) emptyList() else ok.items
        val payload = JSONObject()
            .put("ok", true)
            .put("count", finalItems.size)
            .put("revision", written.revision)
            .put("stale_merged", ok.staleMerged)
            .put("evidence_call_id", evidenceCallId ?: written.evidenceCallId ?: JSONObject.NULL)
            .put("evidence_ref", resolvedEvidenceRef ?: JSONObject.NULL)
        if (ok.cleared) {
            payload.put("cleared", true)
        } else {
            payload
                .put("completed", finalItems.count { it.status == AgentTaskStatus.COMPLETED })
                .put("blocked", finalItems.count { it.status == AgentTaskStatus.BLOCKED })
                .put("current", finalItems.firstOrNull { it.status == AgentTaskStatus.IN_PROGRESS }?.title ?: JSONObject.NULL)
        }
        val snapshot = TaskListSnapshot(
            title = written.title,
            items = finalItems.map { it.toSnapshotItem() },
        )
        return AgentModelClient.ToolResult(
            content = payload.toString(),
            command = snapshot.encode(),
        )
    }

    private fun toolResult(payload: JSONObject): AgentModelClient.ToolResult =
        AgentModelClient.ToolResult(content = payload.toString())
}

/** 4 态 → 归档快照的 4 态（受阻塞的步骤在归档行与旧进度条里按 FAILED 高亮）。 */
internal fun AgentTaskItem.toSnapshotItem(): TaskListItemSnapshot = TaskListItemSnapshot(
    id = id,
    title = title,
    status = when (status) {
        AgentTaskStatus.PENDING -> TaskListItemStatus.PENDING
        AgentTaskStatus.IN_PROGRESS -> TaskListItemStatus.IN_PROGRESS
        AgentTaskStatus.COMPLETED -> TaskListItemStatus.COMPLETED
        AgentTaskStatus.BLOCKED -> TaskListItemStatus.FAILED
    },
    detail = note,
    evidenceRef = evidenceRef,
)
