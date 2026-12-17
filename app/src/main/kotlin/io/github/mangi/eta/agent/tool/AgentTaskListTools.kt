package io.github.mangi.eta.agent.tool

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

internal enum class AgentTaskStatus(val raw: String) {
    PENDING("pending"),
    IN_PROGRESS("in_progress"),
    COMPLETED("completed");

    companion object {
        fun from(raw: String?): AgentTaskStatus =
            entries.firstOrNull { it.raw == raw } ?: PENDING
    }
}

internal data class AgentTaskItem(
    val id: String,
    val title: String,
    val status: AgentTaskStatus,
    val note: String? = null,
)

/** 运行期任务清单：按会话保存，供输入框上方的进度条读取。 */
internal object AgentTaskListStore {
    private val _all = MutableStateFlow<Map<String, List<AgentTaskItem>>>(emptyMap())
    val all: StateFlow<Map<String, List<AgentTaskItem>>> = _all

    fun tasks(conversationId: String): List<AgentTaskItem> =
        _all.value[conversationId].orEmpty()

    fun update(conversationId: String, tasks: List<AgentTaskItem>) {
        _all.value = _all.value + (conversationId to tasks)
    }

    fun clear(conversationId: String) {
        _all.value = _all.value - conversationId
    }
}

internal object AgentTaskListTools {
    const val NAME = "update_task_list"

    fun appendTo(tools: JSONArray) {
        tools.put(
            io.github.mangi.eta.agent.model.AgentToolSchema.function(
                name = NAME,
                description = "维护当前任务的多步执行清单。开始多步任务时先写入全部步骤（pending），" +
                    "执行到某步时把该步置为 in_progress，完成后置为 completed。每次调用传完整清单，" +
                    "会整体替换上一次。用户能在输入框上方看到实时进度。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject().put(
                            "tasks",
                            JSONObject()
                                .put("type", "array")
                                .put(
                                    "items",
                                    JSONObject()
                                        .put("type", "object")
                                        .put(
                                            "properties",
                                            JSONObject()
                                                .put("id", JSONObject().put("type", "string").put("description", "稳定唯一标识，如 t1"))
                                                .put("title", JSONObject().put("type", "string").put("description", "步骤标题"))
                                                .put(
                                                    "status",
                                                    JSONObject().put("type", "string")
                                                        .put("enum", JSONArray().put("pending").put("in_progress").put("completed")),
                                                )
                                                .put("note", JSONObject().put("type", "string").put("description", "可选备注")),
                                        )
                                        .put("required", JSONArray().put("id").put("title").put("status")),
                                ),
                        ),
                    )
                    .put("required", JSONArray().put("tasks")),
            ),
        )
    }

    fun execute(conversationId: String?, args: JSONObject): JSONObject {
        val conv = conversationId?.takeIf { it.isNotBlank() }.orEmpty()
        val array = (args.optJSONArray("tasks") ?: args.optJSONArray("items"))
            ?: return JSONObject().put("ok", false).put("error", "tasks is required")
        val tasks = buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { "t${i + 1}" }
                val title = o.optString("title").ifBlank { "步骤 ${i + 1}" }
                val status = AgentTaskStatus.from(o.optString("status"))
                val note = o.optString("note").takeIf { it.isNotBlank() }
                add(AgentTaskItem(id, title, status, note))
            }
        }
        if (tasks.isEmpty()) {
            AgentTaskListStore.clear(conv)
            return JSONObject().put("ok", true).put("count", 0).put("cleared", true)
        }
        AgentTaskListStore.update(conv, tasks)
        val completed = tasks.count { it.status == AgentTaskStatus.COMPLETED }
        val current = tasks.firstOrNull { it.status == AgentTaskStatus.IN_PROGRESS }?.title
        return JSONObject()
            .put("ok", true)
            .put("count", tasks.size)
            .put("completed", completed)
            .put("current", current ?: JSONObject.NULL)
    }
}
