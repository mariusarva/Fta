package io.github.mangi.eta.agent.tasklist

import io.github.mangi.eta.agent.model.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/**
 * 实时任务清单工具 Schema：供 Agent 在执行多步骤复杂任务时声明并实时更新步骤进度。
 *
 * 字段键名对齐 Nexo `AgentWorkflowToolCatalog.planSchema`：
 * `required_capabilities` / `effect`（别名 `effect_class`）/ `estimated_cost` / `reversible` /
 * `evidence_ref`（别名 `evidence_call_id`）/ `recovery_verification` / `detail`（`note` 的别名）。
 */
internal object AgentTaskListToolCatalog {
    const val TOOL_NAME = "update_task_list"

    private val EFFECT_CLASSES = listOf(
        "READ", "REVERSIBLE_WRITE", "IDEMPOTENT_WRITE", "NON_IDEMPOTENT_WRITE",
        "DESTRUCTIVE", "EXTERNAL_SIDE_EFFECT", "GUI_ACTION", "HIGH_RISK",
    )

    fun appendTo(target: JSONArray) {
        val itemProps = JSONObject()
            .put("id", JSONObject().put("type", "string").put("description", "步骤唯一标识，例如 step_1"))
            .put("title", JSONObject().put("type", "string").put("description", "简短步骤名称"))
            .put(
                "status",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("pending", "in_progress", "completed", "blocked")))
                    .put("description", "步骤状态：pending / in_progress / completed / blocked（Nexo 写法 pending / running / done / blocked 同样接受）"),
            )
            .put("detail", JSONObject().put("type", "string").put("description", "可选的简短结果或进度说明（Nexo 键名）"))
            .put("note", JSONObject().put("type", "string").put("description", "detail 的兼容别名"))
            .put("description", JSONObject().put("type", "string").put("description", "可选补充说明"))
            .put("verification", JSONObject().put("type", "string").put("description", "可选核验方式"))
            .put(
                "depends_on",
                JSONObject().put("type", "array").put("description", "依赖的步骤 id 列表")
                    .put("items", JSONObject().put("type", "string")),
            )
            .put(
                "required_capabilities",
                JSONObject().put("type", "array").put("description", "所需能力标签（Nexo 键名）")
                    .put("items", JSONObject().put("type", "string")),
            )
            .put(
                "effect",
                JSONObject().put("type", "string").put("enum", JSONArray(EFFECT_CLASSES))
                    .put("description", "副作用等级（Nexo 键名 effect / effect_class）"),
            )
            .put("estimated_cost", JSONObject().put("type", "string").put("description", "预估代价（Nexo 键名）"))
            .put("reversible", JSONObject().put("type", "boolean").put("description", "是否可回滚（Nexo 键名）"))
            .put("evidence_ref", JSONObject().put("type", "string").put("description", "工具回执编号（Nexo 键名 evidence_ref / evidence_call_id）"))
            .put(
                "recovery_verification",
                JSONObject().put("type", "string")
                    .put("description", "中断恢复核对标记（Nexo 键名 recovery_verification，true 表示只核对不重发）"),
            )

        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("set", "update_step")))
                    .put("description", "set（默认）整体替换清单；update_step 只更新一个步骤"),
            )
            .put("title", JSONObject().put("type", "string").put("description", "任务总标题（可选）"))
            .put("step_id", JSONObject().put("type", "string").put("description", "update_step 的目标步骤 id"))
            .put(
                "expected_revision",
                JSONObject().put("type", "integer")
                    .put("description", "乐观并发版本号；缺省取当前版本"),
            )
            .put("status", JSONObject().put("type", "string").put("description", "update_step 的新状态"))
            .put("detail", JSONObject().put("type", "string").put("description", "update_step 的进度说明（Nexo 键名）"))
            .put("note", JSONObject().put("type", "string").put("description", "update_step 的备注（detail 的兼容别名）"))
            .put("evidence_call_id", JSONObject().put("type", "string").put("description", "工具回执编号（Nexo 键名），写入 evidence_ref 并回显在返回 content"))
            .put("evidence_ref", JSONObject().put("type", "string").put("description", "同 evidence_call_id（Nexo 文档键名）"))
            .put("recovery_verification", JSONObject().put("type", "string").put("description", "中断恢复核对标记"))
            .put(
                "items",
                JSONObject()
                    .put("type", "array")
                    .put(
                        "items",
                        JSONObject()
                            .put("type", "object")
                            .put("properties", itemProps)
                            .put("required", JSONArray(listOf("title", "status"))),
                    )
                    .put("description", "完整任务步骤列表（每次传入最新完整列表）。"),
            )

        target.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = "创建或更新当前多步骤任务的实时进度清单。" +
                    "当需要执行 3 步及以上连续工具操作时，先调用本工具建立待办步骤，" +
                    "每推进关键阶段或结束时更新各步骤状态，客户端会在底部固定进度条展示并在结束后自动归档。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", properties),
            ),
        )
    }
}
