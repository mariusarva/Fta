package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.agent.tool.AgentTaskListTools
import io.github.mangi.eta.agent.connector.ConnectorTools
import io.github.mangi.eta.agent.knowledge.KnowledgeTools
import io.github.mangi.eta.agent.workflow.WorkflowTools
import io.github.mangi.eta.config.Prefs
import org.json.JSONArray

/** 声明模型可见的工具及其 JSON Schema；不包含任何执行逻辑。 */
internal object AgentToolCatalog {
    fun build(
        terminalTools: Boolean,
        browserTools: Boolean,
        deviceDirectTools: Boolean = true,
        deviceSensitiveReadTools: Boolean = false,
        deviceSensitiveActionTools: Boolean = false,
        appInspectTools: Boolean = false,
        appInspectAdvanced: Boolean = false,
        skillGitHubDiscovery: Boolean = false,
        skillGitHubInstall: Boolean = false,
        memoryTools: Boolean = false,
        memoryWritable: Boolean = true,
        capabilities: AgentToolCapabilities = AgentToolCapabilities(rootAvailable = true),
        localWebSearch: Boolean = true,
        disabledTools: Set<String> = emptySet(),
    ): JSONArray =
        capabilities.project(JSONArray().also { tools ->
            AgentContextAppToolCatalog.appendTo(tools)
            AgentTaskListTools.appendTo(tools)
            WorkflowTools.appendTo(tools)
            ConnectorTools.appendTo(tools)
            KnowledgeTools.appendTo(tools)
            AgentGestureToolCatalog.appendTo(tools)
            AgentTextSystemToolCatalog.appendTo(tools)
            // 减工具第一批：screen / pointer / element 三个入口替换 13 个旧工具
            AgentScreenToolCatalog.removeConsolidated(tools)
            AgentScreenToolCatalog.appendTo(tools)
            // 减工具第二批：input / clipboard 两个入口替换 4 个旧工具
            AgentInputToolCatalog.removeConsolidated(tools)
            AgentInputToolCatalog.appendTo(tools)
            // 减工具第三批：app / present 两个入口替换 6 个旧工具
            AgentAppToolCatalog.removeConsolidated(tools)
            AgentAppToolCatalog.appendTo(tools)
            if (appInspectTools) {
                io.github.mangi.eta.agent.inspect.AppInspectToolCatalog.appendTo(tools, advanced = appInspectAdvanced)
            }
            AgentDeviceToolCatalog.appendTo(
                tools,
                directTools = deviceDirectTools,
                sensitiveReadTools = deviceSensitiveReadTools,
                sensitiveActionTools = deviceSensitiveActionTools,
            )
            if (browserTools) {
                AgentWebToolCatalog.appendTo(tools, includeSearch = localWebSearch)
                AgentBrowserToolCatalog.appendTo(tools)
            }
            AgentSkillToolCatalog.appendTo(
                tools,
                githubDiscovery = skillGitHubDiscovery,
                githubInstall = skillGitHubInstall,
            )
            if (memoryTools) AgentMemoryToolCatalog.appendTo(tools, writable = memoryWritable)
            if (terminalTools) {
                AgentFileVisionToolCatalog.appendTo(tools)
                AgentTerminalToolCatalog.appendTo(tools)
                AgentFileToolCatalog.appendTo(tools)
            }
            // 减工具第四批（领域化）：device_info / device_control 替换 22 个设备工具。
            // 必须放在 AgentDeviceToolCatalog.appendTo 之后 —— 它会把 get_setting / set_device_state /
            // inspect_app 等旧工具重新加回清单，提前剔除等于白剔（1.2.11 首次验证即栽在这）。
            AgentDeviceConsolidatedToolCatalog.removeConsolidated(tools)
            AgentDeviceConsolidatedToolCatalog.appendTo(tools)
            // 减工具第五批（领域化）：calendar / alarm / note 替换 17 个个人域工具。
            // 同样必须在 AgentDeviceToolCatalog.appendTo 之后。
            AgentPersonalDomainToolCatalog.removeConsolidated(tools)
            AgentPersonalDomainToolCatalog.appendTo(tools)
            // 减工具第六批（领域化）：personal_search 替换 26 个个人数据检索工具。
            // 同样必须在所有 appendTo 之后。
            AgentPersonalSearchConsolidatedCatalog.removeConsolidated(tools)
            AgentPersonalSearchConsolidatedCatalog.appendTo(tools)
            // 减工具第七批（领域化）：personal_activity / read_credentials 替换 6 个工具。
            AgentActivityCredentialCatalog.removeConsolidated(tools)
            AgentActivityCredentialCatalog.appendTo(tools)
        }).let { projected ->
            if (disabledTools.isEmpty()) {
                projected
            } else {
                JSONArray().also { filtered ->
                    for (index in 0 until projected.length()) {
                        val tool = projected.getJSONObject(index)
                        val name = tool.getJSONObject("function").getString("name")
                        if (Prefs.isToolEnabledInSet(name, disabledTools)) {
                            filtered.put(tool)
                        }
                    }
                }
            }
        }
}
