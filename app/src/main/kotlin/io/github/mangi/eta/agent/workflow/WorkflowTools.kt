package io.github.mangi.eta.agent.workflow

import android.content.Context
import io.github.mangi.eta.agent.model.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/**
 * 持久目标与计划的工具面。
 *
 * 两个工具刻意分开：
 * - `goal_manage` 管「要达成什么」，跨轮次存活，注入 system prompt
 * - `plan_manage` 管「怎么达成」，是目标下的步骤清单
 *
 * 会话内的一次性进度仍然用 `update_task_list`，不要混用：任务清单关掉会话就没了。
 */
internal object WorkflowTools {
    const val GOAL = "goal_manage"
    const val PLAN = "plan_manage"

    val names = setOf(GOAL, PLAN)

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
                description = "维护目标下的执行计划。set 用一组步骤标题整体替换计划（会保留同名步骤的状态），" +
                    "step 更新单个步骤的状态与备注，get 只读。步骤状态：pending / in_progress / completed。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put(
                                "action",
                                JSONObject().put("type", "string")
                                    .put("enum", JSONArray().put("get").put("set").put("step")),
                            )
                            .put(
                                "steps",
                                JSONObject().put("type", "array")
                                    .put("description", "步骤标题列表，按执行顺序；最多 60 条")
                                    .put("items", JSONObject().put("type", "string")),
                            )
                            .put("step_id", JSONObject().put("type", "string").put("description", "步骤 ID，由 set 返回"))
                            .put(
                                "status",
                                JSONObject().put("type", "string")
                                    .put("enum", JSONArray().put("pending").put("in_progress").put("completed")),
                            )
                            .put("note", JSONObject().put("type", "string").put("description", "该步骤的备注或结论")),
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
        return runCatching {
            when (args.optString("action")) {
                "set" -> {
                    val array = args.optJSONArray("steps") ?: return failure("set 需要 steps 数组")
                    val titles = (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
                    if (titles.isEmpty()) return failure("steps 不能为空")
                    result("ok", WorkflowStore.setPlan(context, scopeId, titles))
                }
                "step" -> {
                    val stepId = args.optString("step_id").takeIf { it.isNotBlank() }
                        ?: return failure("step 需要 step_id")
                    val status = args.optString("status").takeIf { it.isNotBlank() }
                        ?.let(WorkflowStore::stepStatusOf)
                    val note = args.optString("note").takeIf { args.has("note") }
                    result("ok", WorkflowStore.updateStep(context, scopeId, stepId, status, note))
                }
                else -> result("ok", WorkflowStore.snapshot(context, scopeId))
            }
        }.getOrElse { failure(it.message ?: "plan_manage 失败") }
    }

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
        put(
            "steps",
            JSONArray().apply {
                snapshot.steps.forEach { step ->
                    put(
                        JSONObject()
                            .put("id", step.id)
                            .put("title", step.title)
                            .put("status", step.status)
                            .put("note", step.note),
                    )
                }
            },
        )
        put("completed", snapshot.steps.count { it.status == WorkflowStore.STEP_DONE })
        put("total", snapshot.steps.size)
    }

    private fun failure(message: String): JSONObject =
        JSONObject().put("ok", false).put("error", message)
}
