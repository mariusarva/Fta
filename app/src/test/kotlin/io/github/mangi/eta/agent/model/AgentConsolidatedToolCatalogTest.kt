package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 减工具四批的装配回归测试。
 *
 * 这里守的是 1.2.7–1.2.9 那个真实事故：`removeConsolidated` 读 `item.optString("name")`，
 * 而工具 schema 的 name 在 `function` 子对象里，导致恒为空串、一个旧工具都没删掉，
 * 新入口加了进去、旧入口原样留着。装包后模型同时看到新旧两套名字。
 */
class AgentConsolidatedToolCatalogTest {

    /** 一批合并的四个入参打包，避免四个 catalog 各写一份测试。 */
    private class Batch(
        val label: String,
        val legacyNames: Set<String>,
        val append: (JSONArray) -> Unit,
        val remove: (JSONArray) -> Unit,
    )

    private val batches = listOf(
        Batch("screen 组", AgentScreenToolCatalog.consolidatedNames,
            AgentScreenToolCatalog::appendTo, AgentScreenToolCatalog::removeConsolidated),
        Batch("input 组", AgentInputToolCatalog.consolidatedNames,
            AgentInputToolCatalog::appendTo, AgentInputToolCatalog::removeConsolidated),
        Batch("app 组", AgentAppToolCatalog.consolidatedNames,
            AgentAppToolCatalog::appendTo, AgentAppToolCatalog::removeConsolidated),
        Batch("device 组", AgentDeviceConsolidatedToolCatalog.consolidatedNames,
            AgentDeviceConsolidatedToolCatalog::appendTo, AgentDeviceConsolidatedToolCatalog::removeConsolidated),
        Batch("个人域组", AgentPersonalDomainToolCatalog.consolidatedNames,
            AgentPersonalDomainToolCatalog::appendTo, AgentPersonalDomainToolCatalog::removeConsolidated),
        Batch("个人检索组", AgentPersonalSearchConsolidatedCatalog.consolidatedNames,
            AgentPersonalSearchConsolidatedCatalog::appendTo, AgentPersonalSearchConsolidatedCatalog::removeConsolidated),
        Batch("活动凭据组", AgentActivityCredentialCatalog.consolidatedNames,
            AgentActivityCredentialCatalog::appendTo, AgentActivityCredentialCatalog::removeConsolidated),
    )

    private fun schemaOf(name: String): JSONObject =
        JSONObject()
            .put("type", "function")
            .put(
                "function",
                JSONObject()
                    .put("name", name)
                    .put("description", "probe $name")
                    .put("parameters", JSONObject().put("type", "object")),
            )

    private fun JSONArray.toolNames(): List<String> =
        (0 until length()).mapNotNull {
            optJSONObject(it)?.optJSONObject("function")?.optString("name")?.takeIf(String::isNotBlank)
        }

    @Test
    fun removeConsolidatedActuallyRemovesLegacyNames() {
        batches.forEach { batch ->
            val tools = JSONArray()
            batch.legacyNames.sorted().forEach { tools.put(schemaOf(it)) }
            tools.put(schemaOf("keep_me"))

            assertEquals(
                "${batch.label} 前置：应装配 ${batch.legacyNames.size + 1} 个",
                batch.legacyNames.size + 1,
                tools.length(),
            )

            batch.remove(tools)
            val names = tools.toolNames()

            assertEquals("${batch.label} 旧名一个都不该留下", listOf("keep_me"), names)
            batch.legacyNames.forEach { assertFalse("${batch.label} 残留旧名 $it", it in names) }
        }
    }

    @Test
    fun removeConsolidatedKeepsNonConsolidatedOrderStable() {
        batches.forEach { batch ->
            val tools = JSONArray()
            batch.legacyNames.firstOrNull()?.let { tools.put(schemaOf(it)) }
            listOf("alpha", "beta", "gamma").forEach { tools.put(schemaOf(it)) }

            batch.remove(tools)

            assertEquals("${batch.label} 顺序必须保持", listOf("alpha", "beta", "gamma"), tools.toolNames())
        }
    }

    @Test
    fun appendedEntriesUseFunctionWrappedSchema() {
        // appendTo 产出的每一项都必须是 {"type":"function","function":{"name":...}}，
        // 否则 removeConsolidated 又会失效 —— 这是同一件事的两面。
        batches.forEach { batch ->
            val tools = JSONArray()
            batch.append(tools)
            assertTrue("${batch.label} appendTo 应有产出", tools.length() > 0)
            for (i in 0 until tools.length()) {
                val item = tools.getJSONObject(i)
                assertEquals("${batch.label} 第 $i 项 type", "function", item.optString("type"))
                val name = item.optJSONObject("function")?.optString("name").orEmpty()
                assertTrue("${batch.label} 第 $i 项缺 function.name", name.isNotBlank())
            }
        }
    }

    @Test
    fun everyBatchHasEntriesToRemove() {
        batches.forEach { batch ->
            assertTrue("${batch.label} 旧名清单不应为空", batch.legacyNames.isNotEmpty())
        }
        // 四批合计 22 + 4 + 6 + 22 个旧入口
        assertEquals(103, batches.sumOf { it.legacyNames.size })
    }

    @Test
    fun deviceConsolidatedCoversExpectedLegacyTools() {
        // 设备组合并范围固定为 22 个；数字变化时必须同步改这里，防止静默漏并。
        assertEquals(22, AgentDeviceConsolidatedToolCatalog.consolidatedNames.size)
        listOf(
            "get_device_state", "set_device_state", "get_display_state", "set_brightness",
            "get_sound_state", "set_sound_mode", "set_do_not_disturb",
            "get_flashlight", "set_flashlight", "get_hotspot", "set_hotspot",
            "get_setting", "set_setting", "media_control", "set_volume",
            "inspect_app", "device_status", "network_info",
            "top_memory_apps", "top_storage_apps", "app_state_control", "set_screen_timeout",
        ).forEach { assertTrue("设备组应包含 $it", it in AgentDeviceConsolidatedToolCatalog.consolidatedNames) }
    }

    @Test
    fun builtCatalogHasNoLegacyNames() {
        // 装配链回归：AgentToolCatalog.build() 产出的最终清单里，44 个旧名必须一个不剩。
        // 1.2.11 首次验证就是栽在这 —— 剔除放在了 AgentDeviceToolCatalog.appendTo 之前，
        // 旧工具被重新加回，模型同时看到新旧两套名字。
        val tools = AgentToolCatalog.build(terminalTools = true, browserTools = true)
        val names = tools.toolNames().toSet()

        assertTrue("清单不应为空", names.isNotEmpty())
        val leftovers = batches.flatMap { it.legacyNames }.filter { it in names }
        assertTrue("最终清单残留旧工具: $leftovers", leftovers.isEmpty())
    }

    @Test
    fun builtCatalogExposesAllEightConsolidatedEntries() {
        val tools = AgentToolCatalog.build(terminalTools = true, browserTools = true)
        val names = tools.toolNames().toSet()
        listOf(
            "screen", "pointer", "element", "input", "clipboard", "app", "present",
            "device_info", "device_control", "calendar", "alarm", "note", "personal_search",
            "personal_activity", "read_credentials",
        ).forEach { assertTrue("最终清单缺少聚合入口 $it", it in names) }
    }
}
