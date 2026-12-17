package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.junit.Test

/**
 * 一次性诊断：打印 AgentToolCatalog.build() 的真实产出清单，用于评估还能合并什么。
 * 输出走 stdout，CI 日志里 `--info` 下可见。不参与断言。
 */
class ToolInventoryDumpTest {
    @Test
    fun dumpFullInventory() {
        val tools = AgentToolCatalog.build(terminalTools = true, browserTools = true)
        val names = (0 until tools.length()).mapNotNull {
            tools.optJSONObject(it)?.optJSONObject("function")?.optString("name")?.takeIf(String::isNotBlank)
        }
        println("===== INVENTORY_BEGIN =====")
        println("TOTAL=${names.size}")
        names.sorted().forEach { println("TOOL $it") }
        println("===== INVENTORY_END =====")
    }
}
