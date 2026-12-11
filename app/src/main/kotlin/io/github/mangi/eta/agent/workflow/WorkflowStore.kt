package io.github.mangi.eta.agent.workflow

import android.content.Context
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * 持久目标与计划笔记本。
 *
 * 为什么要它：Fta 现在只有会话内任务清单（`AgentTaskListStore`），关掉会话就没了。
 * 长任务真正需要的是「目标跨轮次存活 + 计划可被逐步推进」，所以这里落盘到
 * `files/workflow/<scopeId>.json`，scopeId 通常就是 conversationId。
 *
 * 存储用 JSON 文件而不是新开 Room 表：目标结构会继续演进（后面还要接预算与审批），
 * 文件的好处是加字段不需要迁移，坏处是并发要靠 synchronized——目标写入频率很低，够用。
 */
internal object WorkflowStore {
    private const val DIR = "workflow"
    private const val MAX_STEPS = 60
    private const val MAX_TITLE = 300
    private const val MAX_DETAIL = 8_000

    val GOAL_ACTIVE = "active"
    val GOAL_PAUSED = "paused"
    val GOAL_DONE = "done"
    val STEP_PENDING = "pending"
    val STEP_ACTIVE = "in_progress"
    val STEP_DONE = "completed"

    data class WorkflowStep(
        val id: String,
        val title: String,
        val status: String = STEP_PENDING,
        val note: String = "",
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
    ) {
        val isEmpty: Boolean get() = goal == null && steps.isEmpty()
    }

    fun snapshot(context: Context, scopeId: String): Snapshot = synchronized(this) {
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
        val steps = root.optJSONArray("steps")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { obj ->
                    WorkflowStep(
                        id = obj.optString("id"),
                        title = obj.optString("title"),
                        status = obj.optString("status", STEP_PENDING),
                        note = obj.optString("note"),
                    )
                }
            }
        }.orEmpty()
        Snapshot(goal, steps)
    }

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
        snapshot(context, scopeId)
    }

    fun clearGoal(context: Context, scopeId: String): Snapshot = synchronized(this) {
        val root = read(context, scopeId)
        root.remove("goal")
        write(context, scopeId, root)
        snapshot(context, scopeId)
    }

    fun setPlan(context: Context, scopeId: String, titles: List<String>): Snapshot = synchronized(this) {
        val root = read(context, scopeId)
        val existing = snapshot(context, scopeId).steps.associateBy { it.title }
        val array = JSONArray()
        titles.map(String::trim).filter(String::isNotBlank).distinct().take(MAX_STEPS).forEach { title ->
            val previous = existing[title]
            array.put(
                JSONObject().apply {
                    put("id", previous?.id ?: UUID.randomUUID().toString())
                    put("title", title.take(MAX_TITLE))
                    put("status", previous?.status ?: STEP_PENDING)
                    put("note", previous?.note.orEmpty())
                },
            )
        }
        root.put("steps", array)
        write(context, scopeId, root)
        snapshot(context, scopeId)
    }

    fun updateStep(
        context: Context,
        scopeId: String,
        stepId: String,
        status: String? = null,
        note: String? = null,
    ): Snapshot = synchronized(this) {
        val root = read(context, scopeId)
        val array = root.optJSONArray("steps") ?: JSONArray()
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: continue
            if (obj.optString("id") != stepId) continue
            status?.let { obj.put("status", it) }
            note?.let { obj.put("note", it.take(MAX_DETAIL)) }
            array.put(index, obj)
            break
        }
        root.put("steps", array)
        write(context, scopeId, root)
        snapshot(context, scopeId)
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

    /** 注入 prompt 的摘要；空快照返回空串，不占 token。 */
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
                append("\n## 计划（")
                append(done)
                append("/")
                append(snapshot.steps.size)
                append("）\n")
                snapshot.steps.forEach { step ->
                    append(
                        when (step.status) {
                            STEP_DONE -> "[x] "
                            STEP_ACTIVE -> "[>] "
                            else -> "[ ] "
                        },
                    )
                    append(step.title)
                    if (step.note.isNotBlank()) {
                        append(" —— ")
                        append(step.note.take(120))
                    }
                    append("\n")
                }
            }
        }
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

    fun stepStatusOf(raw: String?): String = when (raw) {
        STEP_DONE, "done", "completed" -> STEP_DONE
        STEP_ACTIVE, "active", "in_progress" -> STEP_ACTIVE
        else -> STEP_PENDING
    }

    fun goalStatusOf(raw: String?): String = when (raw) {
        GOAL_PAUSED, "pause", "paused" -> GOAL_PAUSED
        GOAL_DONE, "done", "complete", "completed" -> GOAL_DONE
        else -> GOAL_ACTIVE
    }
}
