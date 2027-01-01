package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

internal object AgentTerminalToolCatalog {
    val names = setOf("terminal", "terminal_job", "terminal_daemon")

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = "terminal",
                description = "Execute a shell command. Pass command directly; default environment, identity, and cwd are in <environment>. " +
                    "For long-running builds, tests, or downloads, set background=true: it returns job_id immediately and notifies this conversation automatically when done, so you can end your turn instead of polling. " +
                    "To keep shell state (cd/env), call action=open, run with session_id, then action=close. " +
                    "Use terminal_job to inspect, wait for, or stop background jobs, and terminal_daemon for persistent services. " +
                    "Prefer file tools for reading and editing known files.",
                parameters = parameters(
                    commandProperties()
                        .put("action", action("exec", "open", "close", "check_root")
                            .put("description", "exec (default); open persistent shell; close session; check_root probes/updates Root grant (no command needed, may prompt user)."))
                        .put("session_id", text("Session ID from action=open; inherits its cwd, environment, and identity."))
                        .put("background", bool("Run in a detached background job and return job_id immediately (auto-notifies on completion; default false)."))
                        .put("description", text("Optional short label when background=true.")),
                ),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = "terminal_job",
                description = "Manage detached background commands that outlive the current reply. start returns job_id immediately and notifies this conversation automatically on completion so you can end your turn instead of polling. " +
                    "Actions: start, list, read (status & log tail; full log at output_path), wait (blocks up to wait_ms and returns tail output), stop.",
                parameters = parameters(
                    executionProperties()
                        .put("action", action("start", "list", "read", "wait", "stop"))
                        .put("command", text("Full shell command for start."))
                        .put("description", text("Optional short task label for listing and notification."))
                        .put("timeout_ms", integer("Runtime cap in ms for start (default 600000; 0 for no timeout)."))
                        .put("job_id", text("Job ID from start/list for read, wait, stop."))
                        .put("active_only", bool("For list: return only running jobs (default true)."))
                        .put("max_bytes", integer("For read: log tail bytes (default 32000, max 65536; full log in output_path)."))
                        .put("wait_ms", integer("For wait: max wait ms (default 30000, max 300000; timeout does not stop job).")),
                    "action",
                ),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = "terminal_daemon",
                description = "Manage persistent background services across runs (e.g. web servers). Actions: start (returns task_id), list, logs, stop.",
                parameters = parameters(
                    executionProperties()
                        .put("action", action("start", "list", "logs", "stop"))
                        .put("command", text("Shell command for start."))
                        .put("task_id", text("Task ID from start/list for logs, stop.")),
                    "action",
                ),
            ),
        )
    }

    private fun executionProperties(): JSONObject = JSONObject()
        .put("environment", text("执行环境（默认 android）：操作 Android 系统/应用/设备状态用 android；Git、写代码、运行 Python/Node 脚本、jq/rg/curl、包管理与 APK 分析请显式传 linux。工作区与共享目录在两端映射同一物理文件夹，按命令性质选环境并使用对应路径。")
            .put("enum", JSONArray(listOf("android", "linux"))))
        .put("identity", text("可选的宿主执行身份；Android 已确认 Root 授权时默认 root，否则 user。已授权时无需先尝试 user 或重复检测；显式 user 使用 Fta App UID。Linux 内模拟 root 不提供 Android 特权。")
            .put("enum", JSONArray(listOf("user", "root"))))
        .put("cwd", text("可选工作目录；省略时使用当前环境默认工作区，相对路径也以默认工作区为基准。"))

    private fun commandProperties(): JSONObject = executionProperties()
        .put("command", text("Shell command to execute."))
        .put("timeout_ms", integer("Timeout in ms (default 120000, max 600000; with background=true default 600000, 0 for no timeout)."))
        .put("merge_stderr", bool("Merge stderr into stdout (default false)."))

    private fun parameters(properties: JSONObject, vararg required: String): JSONObject = JSONObject()
        .put("type", "object")
        .put("properties", properties)
        .put("required", JSONArray(required.toList()))
        .put("additionalProperties", false)

    private fun action(vararg values: String): JSONObject = text("Action to perform.")
        .put("enum", JSONArray(values.toList()))

    private fun text(description: String) = JSONObject().put("type", "string").put("description", description)
    private fun bool(description: String) = JSONObject().put("type", "boolean").put("description", description)
    private fun integer(description: String) = JSONObject().put("type", "integer").put("description", description)
}
