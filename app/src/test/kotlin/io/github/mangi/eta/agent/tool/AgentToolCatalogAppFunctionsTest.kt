package io.github.mangi.eta.agent.tool

import io.github.mangi.eta.agent.model.AgentToolCatalog
import org.json.JSONArray
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 上游 8a82c9e 的 AgentConsolidatedToolsTest 断言 app_functions 进入全量工具目录。
 * fork 采用扁平 JSONArray 目录（无 AgentConsolidatedTools 对象），故按 fork 真实结构改写为
 * 直接校验 AgentToolCatalog.build 的产出，保留核心 assertion：app_functions 已纳入目录且受设备开关控制。
 */
class AgentToolCatalogAppFunctionsTest {
    private fun toolNames(tools: JSONArray): Set<String> {
        val out = mutableSetOf<String>()
        for (i in 0 until tools.length()) {
            tools.optJSONObject(i)?.optJSONObject("function")?.optString("name")
                ?.takeIf { it.isNotBlank() }?.let(out::add)
        }
        return out
    }

    @Test
    fun appFunctionsRegisteredWhenDirectToolsEnabled() {
        val tools = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            deviceDirectTools = true,
        )
        assertTrue("app_functions 应出现在设备直达工具目录", "app_functions" in toolNames(tools))
    }

    @Test
    fun appFunctionsAbsentWhenDirectAndActionDisabled() {
        val tools = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            deviceDirectTools = false,
            deviceSensitiveActionTools = false,
        )
        assertTrue("app_functions 不应出现在关闭设备直达与敏感操作时", "app_functions" !in toolNames(tools))
    }
}
