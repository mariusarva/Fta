package io.github.mangi.eta.agent.subagent

import io.github.mangi.eta.agent.model.AgentDeviceConsolidatedToolCatalog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 子代理工具可见性回归测试。
 *
 * 历史实现是「黑名单 + 放行分支」，每新增一个 GUI／设备入口就得记得往 FORBIDDEN_TOOLS 补一次，
 * 漏一个就是给子代理开后门。改成默认拒绝之后，这里把两条边界钉死：
 * 1. 所有聚合入口（含以后新增的写入口）默认拿不到；
 * 2. 只读聚合入口（device_info）与基础只读工具仍然可用，不因收口把子代理饿死。
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class SubagentToolAllowlistTest {

    private val explore = SubagentProfile.BUILTIN_PROFILES.first { it.name == SubagentProfile.TYPE_EXPLORE }
    private val coder = SubagentProfile.BUILTIN_PROFILES.first { it.name == SubagentProfile.TYPE_CODER }

    @Test
    fun allGuiAndDeviceWriteEntriesAreDenied() {
        val denied = listOf(
            // GUI 三批
            "screen", "pointer", "element", "input", "clipboard", "app", "present",
            // 设备写入口
            "device_control",
        )
        listOf(explore, coder).forEach { profile ->
            denied.forEach {
                assertFalse("${profile.name} 不应拿到 $it", profile.isToolAllowed(it))
            }
        }
    }

    @Test
    fun readOnlyDeviceEntryStaysAvailableForExplore() {
        assertTrue("device_info 是只读聚合入口，应保留", explore.isToolAllowed("device_info"))
    }

    @Test
    fun everyConsolidatedWriteEntryIsForbidden() {
        // 四批里聚合出来的写入口，只要不是只读语义，就该被 FORBIDDEN_TOOLS 兜住。
        listOf(
            "screen", "pointer", "element", "input", "clipboard", "app", "present", "device_control",
        ).forEach { name ->
            assertTrue("$name 应在 FORBIDDEN_TOOLS 里做二次保险", name in SubagentProfile.FORBIDDEN_TOOLS)
        }
    }

    @Test
    fun unknownToolIsDeniedByDefault() {
        // 白名单制的核心：没登记过的新工具默认拒绝，而不是默认放行。
        listOf("some_future_gui_tool", "tap_future", "device_write_future").forEach {
            assertFalse("${it} 未登记应默认拒绝", explore.isToolAllowed(it))
            assertFalse("${it} 未登记应默认拒绝", coder.isToolAllowed(it))
        }
    }

    @Test
    fun deviceConsolidatedCatalogStillTargetsLegacyNames() {
        // 守卫：设备组合并清单必须仍包含旧名，否则 removeConsolidated 会把它们放回模型目录。
        assertTrue("get_device_state" in AgentDeviceConsolidatedToolCatalog.consolidatedNames)
        assertTrue("media_control" in AgentDeviceConsolidatedToolCatalog.consolidatedNames)
    }
}
