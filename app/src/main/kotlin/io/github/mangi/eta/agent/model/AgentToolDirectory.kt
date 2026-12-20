package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.prompt.AgentToolPolicy
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import org.json.JSONArray

/**
 * 工具目录的唯一构建入口。
 *
 * 请求侧（[AgentModelClient]）与「当前生效提示词」预览共用这一份，
 * 避免两处各写一份 flag 导致"预览 19 个、实际发 34 个"这类对不上。
 */
internal object AgentToolDirectory {
    fun build(
        terminalTools: Boolean,
        browserTools: Boolean,
        deviceDirectTools: Boolean,
        deviceSensitiveReadTools: Boolean,
        deviceSensitiveActionTools: Boolean,
        appInspectTools: Boolean = false,
        appInspectAdvanced: Boolean = false,
        skillGitHubDiscovery: Boolean,
        skillGitHubInstall: Boolean,
        memoryTools: Boolean,
        memoryWritable: Boolean,
        capabilities: AgentToolCapabilities,
        localWebSearch: Boolean,
        localProfile: LocalToolProfile,
        policy: AgentToolPolicy,
        additionalTools: JSONArray? = null,
        restrictedToolNames: Set<String>? = null,
        rewriteReply: Boolean = false,
    ): JSONArray {
        if (rewriteReply) return JSONArray()
        // 纯聊天档不声明任何工具，请求里也不会带 tools 字段。
        if (localProfile == LocalToolProfile.CHAT) return JSONArray()
        val tools = AgentToolCatalog.build(
            terminalTools = terminalTools,
            browserTools = browserTools,
            deviceDirectTools = deviceDirectTools,
            deviceSensitiveReadTools = deviceSensitiveReadTools,
            deviceSensitiveActionTools = deviceSensitiveActionTools,
            appInspectTools = appInspectTools,
            appInspectAdvanced = appInspectAdvanced,
            skillGitHubDiscovery = skillGitHubDiscovery,
            skillGitHubInstall = skillGitHubInstall,
            memoryTools = memoryTools,
            memoryWritable = memoryWritable,
            capabilities = capabilities,
            localWebSearch = localWebSearch,
        )
        if (additionalTools != null) {
            for (index in 0 until additionalTools.length()) {
                tools.put(additionalTools.opt(index))
            }
        }
        val policyTools = policy.filterTools(tools)
        if (localProfile == LocalToolProfile.DEV) {
            return JSONArray().also { filtered ->
                for (index in 0 until policyTools.length()) {
                    val schema = policyTools.getJSONObject(index)
                    val name = schema.optJSONObject("function")?.optString("name").orEmpty()
                    if (name in DEV_TOOL_NAMES) filtered.put(schema)
                }
            }
        }
        return if (restrictedToolNames == null) {
            policyTools
        } else JSONArray().also { filtered ->
            for (index in 0 until policyTools.length()) {
                val schema = policyTools.getJSONObject(index)
                if (schema.optJSONObject("function")?.optString("name") in restrictedToolNames) filtered.put(schema)
            }
        }
    }

    /** 开发档保留的工具集合：文件、终端、网页、图像、技能、子代理、计划与历史。 */
    private val DEV_TOOL_NAMES: Set<String> = setOf(
        "read_file", "write_file", "edit_file", "stat_file",
        "list_directory", "glob_files", "grep_files",
        "terminal", "terminal_job", "terminal_daemon", "run_command",
        "web_search", "fetch_url", "browser_use", "read_image", "download_url",
        "skills_list", "skills_read", "skills_read_resource", "skills_search", "skills_inspect",
        "subagent", "conversation_history", "goal_manage", "plan_manage", "task_list", "update_task_list",
        "ask_user", "ask_user_question", "memory_get", "memory_write",
        "kb_ingest", "kb_search", "kb_list", "kb_read_section", "kb_table_query", "kb_table_upsert",
        "connector_install", "connector_list", "connector_call",
        "update_task_list", "app_inspect",
        "skills_list_curated", "skills_inspect_github", "skills_install_from_github",
        "terminal", "terminal_job", "terminal_daemon", "run_command",
    )
}
