package io.github.mangi.eta.agent.mcp.server

import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.AgentPhoneToolCatalog
import io.github.mangi.eta.agent.tool.AgentToolRequirements
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class McpServerToolPolicyTest {
    /** 新增本地工具时必须显式决定是否对外：要么归入分级，要么登记在这里的不对外清单。 */
    @Test
    fun everyLocalToolIsClassifiedOrExplicitlyExcluded() {
        val excluded = setOf(
            "memory_get", "memory_write", "character_memory_get", "character_memory_write",
            "mind_read", "mind_update", "mind_write_brief", "mind_forget",
            "skills_list", "skills_read", "skills_read_resource", "skills_list_curated",
            "skills_inspect_github", "skills_install_from_github", "generate_image", "show_image",
            "skills_search", "skills_inspect", "update_task_list", "goal_manage", "plan_manage",
            "connector_install", "connector_list", "connector_call",
            "kb_ingest", "kb_search", "kb_list", "kb_read_section", "kb_table_query", "kb_table_upsert",
        )
        val unclassified = AgentToolRequirements.toolNames - McpServerToolPolicy.classifiedToolNames - excluded
        assertEquals(emptySet<String>(), unclassified)
        excluded.forEach { assertNull(it, McpServerToolPolicy.tierOf(it)) }
    }

    /**
     * 回归 1.6.2 崩溃：McpServerToolPolicy 的 <clinit> 里 check(put(name, tier) == null)
     * 对重复登记抛 IllegalStateException: Duplicate MCP exposure tier: get_flashlight。
     * get_flashlight / get_display_state / get_sound_state 只由 AgentPhoneToolCatalog
     * 的 direct && !write 这一条路径登记，显式清单不得再写一遍。
     */
    @Test
    fun exposureTiersInitializeWithoutDuplicateNames() {
        val names = McpServerToolPolicy.classifiedToolNames
        assertTrue(names.isNotEmpty())
        assertEquals(McpExposureTier.BASIC, McpServerToolPolicy.tierOf("get_flashlight"))
        val catalogReadOnly = AgentPhoneToolCatalog.entries.filter { it.direct && !it.write }
        val expectedNames = catalogReadOnly.map { it.name }.sorted()
        assertEquals(
            listOf("get_device_state", "get_display_state", "get_flashlight", "get_hotspot", "get_sound_state"),
            expectedNames,
        )
        catalogReadOnly.forEach { entry ->
            assertEquals(McpExposureTier.BASIC, McpServerToolPolicy.tierOf(entry.name))
        }
    }

    @Test
    fun toolResultMapsErrorsAndDataUrlImages() {
        val result = McpServerToolBridge.toCallToolResult(
            AgentModelClient.ToolResult(
                content = JSONObject().put("ok", false).put("code", "NO_OBSERVATION").toString(),
                images = listOf(
                    AgentModelClient.ModelImage(reference = "data:image/png;base64,AAAA", mimeType = "image/png", bytes = 3),
                    AgentModelClient.ModelImage(reference = "/sdcard/a.png", mimeType = "image/png", bytes = 3),
                ),
            ),
        )
        assertTrue(result.getBoolean("isError"))
        val content = result.getJSONArray("content")
        assertEquals(3, content.length())
        assertEquals("NO_OBSERVATION", JSONObject(content.getJSONObject(0).getString("text")).getString("code"))
        assertEquals("image", content.getJSONObject(1).getString("type"))
        assertEquals("image/png", content.getJSONObject(1).getString("mimeType"))
        assertEquals("AAAA", content.getJSONObject(1).getString("data"))
        assertEquals("text", content.getJSONObject(2).getString("type"))

        val ok = McpServerToolBridge.toCallToolResult(AgentModelClient.ToolResult("{\"ok\":true}"))
        assertFalse(ok.getBoolean("isError"))
    }
}
