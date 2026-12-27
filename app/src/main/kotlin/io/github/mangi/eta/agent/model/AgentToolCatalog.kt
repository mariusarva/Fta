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
            AgentContextAppToolCatalog.appendAppFunctions(
                tools = tools,
                allowList = deviceDirectTools,
                allowExecute = deviceSensitiveActionTools,
            )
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
            if (memoryTools) {
                AgentMemoryToolCatalog.appendTo(tools, writable = memoryWritable)
                AgentMindToolCatalog.appendTo(tools, writable = memoryWritable)
            }
            if (terminalTools) {
                AgentFileVisionToolCatalog.appendTo(tools)
                AgentTerminalToolCatalog.appendTo(tools)
                AgentFileToolCatalog.appendTo(tools)
            }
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
