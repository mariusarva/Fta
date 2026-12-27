package io.github.mangi.eta.agent.workflow

import android.content.Context
import io.github.mangi.eta.agent.tool.AgentTaskListStore
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * 持久目标与计划笔记本，同时也是**唯一**的任务清单数据源。
 *
 * 为什么要它：Fta 以前有两套清单——会话内 `AgentTaskListStore`（纯内存，关会话就没了）
 * 和这里的 `files/workflow/<scopeId>.json`（落盘，但只有 prompt 注入、没有 UI）。
 * 现在 `update_task_list` 与 `plan_manage` 读写同一份 JSON，`AgentTaskListStore` 退化成
 * 这份数据的 UI 投影（StateFlow），所以 `plan_manage` 写的步骤进度条能直接看到。
 *
 * 存储用 JSON 文件而不是新开 Room 表：结构会继续演进，文件加字段不需要迁移；
 * 并发靠 synchronized——写入频率很低，够用。
 */
internal object WorkflowStore {
    private const val DIR = "workflow"
    const val MAX_TITLE = 300
    const val MAX_DETAIL = 8_000
    /** 单张清单最多 40 步（与 Nexo `CHECKLIST_SIZE_INVALID` 口径一致）。 */
    const val MAX_STEPS = 40
    const val MIN_STEPS = 1
    const val REVISION_KEY = "revision"
    const val TITLE_KEY = "title"
    /** 核验文案缺省值：等于它时 UI 不额外展示「核验 · …」。 */
    const val DEFAULT_VERIFICATION = "核对执行结果"

    val GOAL_ACTIVE = "active"
    val GOAL_PAUSED = "paused"
    val GOAL_DONE = "done"
    val STEP_PENDING = "pending"
    val STEP_ACTIVE = "in_progress"
    val STEP_DONE = "completed"
    val STEP_BLOCKED = "blocked"

    data class WorkflowStep(
        val id: String,
        val title: String,
        val status: String = STEP_PENDING,
        val note: String = "",
        val description: String = "",
        val verification: String = "",
        val dependsOn: List<String> = emptyList(),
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
        /** 清单标题（`update_task_list` 的 title），为空表示没设。 */
        val title: String? = null,
    ) {
        val isEmpty: Boolean get() = goal == null && steps.isEmpty()
    }

    fun snapshot(context: Context, scopeId: String): Snapshot = synchronized(this) {
        readSnapshot(context, scopeId)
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

    /** `plan_manage set`：按标题保留同名步骤的 id/状态/备注，其余重建。 */
    fun setPlan(context: Context, scopeId: String, titles: List<String>): Snapshot = synchronized(this) {
        val existing = snapshot(context, scopeId).steps.associateBy { it.title }
        val steps = titles.map(String::trim).filter(String::isNotBlank).distinct().take(MAX_STEPS).map { title ->
            val previous = existing[title]
            WorkflowStep(
                id = previous?.id ?: UUID.randomUUID().toString(),
                title = title.take(MAX_TITLE),
                status = previous?.status ?: STEP_PENDING,
                note = previous?.note.orEmpty(),
                description = previous?.description.orEmpty(),
                verification = previous?.verification.orEmpty(),
                dependsOn = previous?.dependsOn.orEmpty(),
            )
        }
        writeSteps(context, scopeId, steps)
    }

    fun updateStep(
        context: Context,
        scopeId: String,
        stepId: String,
        status: String? = null,
        note: String? = null,
    ): Snapshot = synchronized(this) {
        val current = snapshot(context, scopeId)
        val index = current.steps.indexOfFirst { it.id == stepId }
        if (index < 0) return current
        val updated = current.steps.mapIndexed { i, step ->
            if (i != index) step
            else step.copy(
                status = status ?: step.status,
                note = note?.take(MAX_DETAIL) ?: step.note,
            )
        }
        // 同一时刻最多一个 in_progress：把别的步骤降回 pending，保住刚点的这一步。
        val keeper = updated.getOrNull(index)?.takeIf { it.status == STEP_ACTIVE }?.id
        val normalized = if (keeper == null) {
            updated
        } else {
            updated.map { step ->
                if (step.id != keeper && step.status == STEP_ACTIVE) step.copy(status = STEP_PENDING) else step
            }
        }
        writeSteps(context, scopeId, normalized)
    }

    /** 整表替换步骤（`update_task_list set` / 清空 / `plan_manage set` 都走这里）。 */
    fun writeSteps(
        context: Context,
        scopeId: String,
        steps: List<WorkflowStep>,
        title: String? = null,
    ): Snapshot = synchronized(this) {
        val root = read(context, scopeId)
        val next = root.optLong(REVISION_KEY, 0L) + 1L
        root.put(REVISION_KEY, next)
        if (title != null) root.put(TITLE_KEY, title.take(MAX_TITLE))
        if (steps.isEmpty()) root.remove("steps") else root.put("steps", encodeSteps(steps))
        write(context, scopeId, root)
        publish(scopeId, steps)
        readSnapshot(context, scopeId)
    }

    /** 清空清单：步骤清空但 revision 仍 +1，防止旧版本的迟来写入复活清单。 */
    fun clearSteps(context: Context, scopeId: String): Snapshot = synchronized(this) {
        writeSteps(context, scopeId, emptyList())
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

    // ---- 步骤编解码：纯函数，单测直接调 ----

    fun encodeSteps(steps: List<WorkflowStep>): JSONArray = JSONArray().apply {
        steps.forEach { step ->
            put(
                JSONObject().apply {
                    put("id", step.id)
                    put("title", step.title)
                    put("status", step.status)
                    put("note", step.note)
                    if (step.description.isNotBlank()) put("description", step.description.take(MAX_DETAIL))
                    if (step.verification.isNotBlank()) put("verification", step.verification.take(MAX_TITLE))
                    if (step.dependsOn.isNotEmpty()) put("depends_on", JSONArray(step.dependsOn))
                },
            )
        }
    }

    /** 读旧 JSON：缺字段给默认值，状态兼容 pending/active/done/in_progress/completed/blocked/failed。 */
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
            val title = obj.optString("title").ifBlank { "步骤 ${index + 1}" }
            out += WorkflowStep(
                id = obj.optString("id").ifBlank { defaultStepId(index) },
                title = title.take(MAX_TITLE),
                status = stepStatusOf(obj.optString("status")),
                note = obj.optString("note").take(MAX_DETAIL),
                description = obj.optString("description").take(MAX_DETAIL),
                verification = obj.optString("verification").take(MAX_TITLE),
                dependsOn = readStringArray(obj, "depends_on", "dependsOn"),
            )
        }
        return out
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
            title = root.optString(TITLE_KEY).takeIf { it.isNotBlank() },
        )
    }

    private fun publish(scopeId: String, steps: List<WorkflowStep>) {
        runCatching { AgentTaskListStore.publish(scopeId, steps) }
    }

    private fun file(context: Context, scopeId: String): File =
        File(File(context.filesDir, DIR), "${scopeId.ifBlank { "default" }}.json")

    private fun read(context: Context, scopeId: String): JSONObject = runCatching {
        val target = file(context, scopeId)
        if (!target.isFile) return@runCatching JSONObject()
        JSONObject(target.readText(Charsets.UTF_8))
    }.getOrElse {
        AndroidAgentLogger.warn("Workflow state read failed: type=${it.safeLogType()}")
        JSONObject()
    }

    private fun write(context: Context, scopeId: String, root: JSONObject) {
        runCatching {
            val target = file(context, scopeId)
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, "${target.name}.tmp")
            temp.writeText(root.toString(), Charsets.UTF_8)
            if (!temp.renameTo(target)) {
                target.writeText(root.toString(), Charsets.UTF_8)
                temp.delete()
            }
        }.onFailure {
            AndroidAgentLogger.warn("Workflow state write failed: type=${it.safeLogType()}")
        }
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
}
