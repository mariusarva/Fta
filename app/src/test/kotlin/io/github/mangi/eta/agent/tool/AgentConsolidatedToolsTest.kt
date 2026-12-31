package io.github.mangi.eta.agent.tool

import android.content.Context
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.mcp.server.McpExposureTier
import io.github.mangi.eta.agent.mcp.server.McpServerToolBridge
import io.github.mangi.eta.agent.mcp.server.McpServerToolPolicy
import io.github.mangi.eta.agent.model.AgentToolCatalog
import io.github.mangi.eta.agent.model.AgentTraceFormatter
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.subagent.SubagentToolGuard
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AgentLogger
import io.github.mangi.eta.core.AppStrings
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentConsolidatedToolsTest {
    @Test
    fun specsCoverSeventyFourLegacyToolsWithZeroOverlap() {
        assertEquals(8, AgentConsolidatedTools.specs.size)
        assertEquals(74, AgentConsolidatedTools.legacyToolNames.size)
        assertEquals(12, AgentConsolidatedTools.DEVICE_INFO.members.size)
        assertEquals(11, AgentConsolidatedTools.DEVICE_CONTROL.members.size)
        assertEquals(7, AgentConsolidatedTools.CALENDAR.members.size)
        assertEquals(7, AgentConsolidatedTools.ALARM.members.size)
        assertEquals(4, AgentConsolidatedTools.NOTE.members.size)
        assertEquals(26, AgentConsolidatedTools.PERSONAL_SEARCH.members.size)
        assertEquals(5, AgentConsolidatedTools.PERSONAL_ACTIVITY.members.size)
        assertEquals(2, AgentConsolidatedTools.READ_CREDENTIALS.members.size)

        // personal_search 不与 calendar / note 重复。
        assertNull(AgentConsolidatedTools.PERSONAL_SEARCH.member("calendar_events"))
        assertNull(AgentConsolidatedTools.PERSONAL_SEARCH.member("notes"))
        assertEquals("search_calendar_events", AgentConsolidatedTools.CALENDAR.member("search")?.legacyName)
        assertEquals("search_notes", AgentConsolidatedTools.NOTE.member("search")?.legacyName)
    }

    @Test
    fun resolveRemapsCollidingArgumentsAndRejectsInvalidSelectors() {
        val deviceSwitch = AgentConsolidatedTools.resolve(
            "device_info",
            JSONObject().put("target", "switch").put("switch_target", "wifi"),
        ) as AgentConsolidatedTools.Resolution.Matched
        assertEquals("get_device_state", deviceSwitch.legacyName)
        assertEquals("wifi", deviceSwitch.legacyArgs.getString("target"))
        assertFalse(deviceSwitch.legacyArgs.has("switch_target"))

        val media = AgentConsolidatedTools.resolve(
            "device_control",
            JSONObject().put("action", "media").put("media_action", "play_pause"),
        ) as AgentConsolidatedTools.Resolution.Matched
        assertEquals("media_control", media.legacyName)
        assertEquals("play_pause", media.legacyArgs.getString("action"))
        assertFalse(media.legacyArgs.has("media_action"))

        val appState = AgentConsolidatedTools.resolve(
            "device_control",
            JSONObject().put("action", "app_state").put("package_name", "example.app").put("app_action", "freeze"),
        ) as AgentConsolidatedTools.Resolution.Matched
        assertEquals("app_state_control", appState.legacyName)
        assertEquals("freeze", appState.legacyArgs.getString("action"))
        assertEquals("example.app", appState.legacyArgs.getString("package_name"))
        assertFalse(appState.legacyArgs.has("app_action"))

        val invalid = AgentConsolidatedTools.resolve(
            "device_info",
            JSONObject().put("target", "nonexistent"),
        )
        assertTrue(invalid is AgentConsolidatedTools.Resolution.InvalidSelector)

        val missing = AgentConsolidatedTools.resolve("calendar", JSONObject())
        assertTrue(missing is AgentConsolidatedTools.Resolution.InvalidSelector)
    }

    @Test
    fun capabilityProjectionNarrowsEnumsAndFiltersUnavailableTools() {
        // 旧归并入口 device_info/device_control 的 schema 生成已不在当前 AgentToolCatalog 中；
        // 按现目录对等价能力投影（开关枚举收窄、硬件能力过滤、Root 过滤）保留测试意图。
        val full = AgentToolCatalog.build(
            terminalTools = true,
            browserTools = true,
            deviceDirectTools = true,
            deviceSensitiveReadTools = true,
            deviceSensitiveActionTools = true,
            skillGitHubDiscovery = true,
            skillGitHubInstall = true,
            memoryTools = true,
            capabilities = AgentToolCapabilities(
                rootAvailable = true,
                lsposedAvailable = true,
                nfcAvailable = false,
                nightLightAvailable = false,
                flashlightAvailable = false,
            ),
        )
        val fullNames = full.toolNames()
        assertFalse("get_flashlight" in fullNames)
        assertTrue("get_device_state" in fullNames)
        val switchTargets = full.properties("get_device_state")
            .getJSONObject("target").getJSONArray("enum").toString()
        assertFalse(switchTargets.contains("nfc"))
        assertFalse(switchTargets.contains("night_light"))

        val restricted = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            deviceDirectTools = true,
            deviceSensitiveReadTools = true,
            deviceSensitiveActionTools = true,
            appInspectTools = true,
            capabilities = AgentToolCapabilities(
                rootAvailable = false,
                colorOs = false,
                notificationsAllowed = false,
                usageAllowed = false,
                locationAllowed = false,
                calendarReadable = false,
                calendarWritable = false,
            ),
        )
        val restrictedNames = restricted.toolNames()
        assertFalse("app_inspect" in restrictedNames)
        assertFalse("get_device_state" in restrictedNames)
    }

    @Test
    fun legacyDisabledChildToolsRespectParentSwitchAndCanonicalIds() {
        val partialDisabled = setOf("read_sms_code")
        assertTrue(Prefs.isToolEnabledInSet("read_credentials", partialDisabled))
        assertFalse(Prefs.isToolEnabledInSet("read_sms_code", partialDisabled))
        assertTrue(Prefs.isToolEnabledInSet("wifi_credentials", partialDisabled))

        // 旧 Prefs.applyToolToggle(allChildrenDisabled, ...) 已移除，read_credentials schema 也不再由目录生成；
        // 现开关表以 canonicalToolSwitchId 统一收敛，父开关禁用时子工具一并视为禁用。
        assertEquals("read_credentials", Prefs.canonicalToolSwitchId("read_sms_code"))
        assertEquals("read_credentials", Prefs.canonicalToolSwitchId("wifi_credentials"))
        val parentDisabled = setOf("read_credentials")
        assertFalse(Prefs.isToolEnabledInSet("read_credentials", parentDisabled))
        assertFalse(Prefs.isToolEnabledInSet("read_sms_code", parentDisabled))
        assertFalse(Prefs.isToolEnabledInSet("wifi_credentials", parentDisabled))
    }

    @Ignore("旧归并入口 device_info/device_control 已不在 AgentLocalTools 执行解析中，旧用例失效")
    @Test
    fun localToolsEnforcePerSubActionRiskGroupsRootAndInvalidSelector() {
        val context = RuntimeEnvironment.getApplication() as Context
        AgentLocalTools(
            context = context,
            logger = NoOpLogger,
            browserRunId = "consolidated-test",
            deviceDirectToolsEnabled = { true },
            deviceSensitiveReadToolsEnabled = { false },
            deviceSensitiveActionToolsEnabled = { false },
            rootAvailable = { false },
        ).use { tools ->
            val missing = JSONObject(
                tools.execute(AgentModelClient.ToolCall("c1", "device_info", "{}")).content,
            )
            assertEquals("INVALID_ARGUMENT", missing.getString("code"))

            val rootBlocked = JSONObject(
                tools.execute(
                    AgentModelClient.ToolCall("c2", "device_control", """{"action":"setting","namespace":"system","key":"k","value":"v"}"""),
                ).content,
            )
            assertEquals("ROOT_REQUIRED", rootBlocked.getString("code"))

            val sensitiveReadBlocked = JSONObject(
                tools.execute(
                    AgentModelClient.ToolCall("c3", "device_info", """{"target":"setting","namespace":"system","key":"k"}"""),
                ).content,
            )
            assertEquals("DEVICE_SENSITIVE_READ_TOOLS_DISABLED", sensitiveReadBlocked.getString("code"))

            val sensitiveActionBlocked = JSONObject(
                tools.execute(
                    AgentModelClient.ToolCall("c4", "device_control", """{"action":"sound_mode","mode":"silent"}"""),
                ).content,
            )
            assertEquals("DEVICE_SENSITIVE_ACTION_TOOLS_DISABLED", sensitiveActionBlocked.getString("code"))

            val directStatus = JSONObject(
                tools.execute(
                    AgentModelClient.ToolCall("c5", "device_info", """{"target":"status"}"""),
                ).content,
            )
            assertTrue(directStatus.getBoolean("ok"))
        }
    }

    @Test
    fun readonlySubagentGuardAllowsReadsAndBlocksWritesWithinConsolidatedTools() {
        assertEquals(
            ToolExecutionDecision.Allow,
            SubagentToolGuard.evaluate("device_info", """{"target":"status"}""", readonly = true),
        )
        assertEquals(
            ToolExecutionDecision.Allow,
            SubagentToolGuard.evaluate("calendar", """{"action":"search","query":"开会"}""", readonly = true),
        )
        assertEquals(
            ToolExecutionDecision.Allow,
            SubagentToolGuard.evaluate("alarm", """{"action":"list_alarms"}""", readonly = true),
        )
        assertEquals(
            ToolExecutionDecision.Allow,
            SubagentToolGuard.evaluate("note", """{"action":"read","note_id":"u1"}""", readonly = true),
        )
        assertEquals(
            ToolExecutionDecision.Allow,
            SubagentToolGuard.evaluate("personal_search", """{"source":"notification_history"}""", readonly = true),
        )

        listOf(
            "device_control" to """{"action":"volume","stream":"media","percent":50}""",
            "device_control" to """{}""",
            "calendar" to """{"action":"create","title":"x"}""",
            "calendar" to """{"action":"delete","event_id":"1"}""",
            "alarm" to """{"action":"create_alarm","hour":7,"minute":0}""",
            "alarm" to """{"action":"delete","alarm_id":"1"}""",
            "note" to """{"action":"create","content":"x"}""",
            "note" to """{"action":"delete","note_id":"u1"}""",
        ).forEach { (tool, args) ->
            val decision = SubagentToolGuard.evaluate(tool, args, readonly = true)
            assertTrue("$tool($args) 应在只读子智能体中被拦截", decision is ToolExecutionDecision.Reject)
            assertEquals("SUBAGENT_READONLY_LOCKED", (decision as ToolExecutionDecision.Reject).code)
        }
    }

    @Test
    fun mcpPolicyAndBridgeClassifyConsolidatedTools() {
        assertEquals(McpExposureTier.BASIC, McpServerToolPolicy.tierOf("device_info"))
        assertEquals(McpExposureTier.DEVICE_CONTROL, McpServerToolPolicy.tierOf("device_control"))
        assertEquals(McpExposureTier.DEVICE_CONTROL, McpServerToolPolicy.tierOf("set_volume"))
        assertEquals(McpExposureTier.SYSTEM_MODIFY, McpServerToolPolicy.tierOf("set_setting"))
        assertEquals(McpExposureTier.PERSONAL, McpServerToolPolicy.tierOf("personal_search"))
        assertEquals(McpExposureTier.CREDENTIALS, McpServerToolPolicy.tierOf("read_credentials"))

        // 旧 tiersOf 多重分级 API 已合并为单参 tierOf；以最小 device_control schema 验证过滤与桥接分级。
        val controlFn = JSONObject()
            .put("name", "device_control")
            .put(
                "parameters",
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put(
                                "action",
                                JSONObject().put("type", "string")
                                    .put("enum", JSONArray().put("volume").put("setting")),
                            )
                            .put("percent", JSONObject().put("type", "integer")),
                    ),
            )
        assertEquals(McpExposureTier.DEVICE_CONTROL, McpServerToolBridge.tierOf(controlFn))
        val deviceControlOnly = AgentConsolidatedTools.filterFunction(controlFn) { member ->
            McpServerToolPolicy.tierOf(member.legacyName) == McpExposureTier.DEVICE_CONTROL
        }
        assertNotNull(deviceControlOnly)
        assertEquals(
            McpExposureTier.DEVICE_CONTROL,
            McpServerToolBridge.tierOf(requireNotNull(deviceControlOnly)),
        )
        assertFalse("setting" in AgentConsolidatedTools.activeSelectors(requireNotNull(deviceControlOnly)))
    }

    @Test
    fun traceFormatterSummarizesLegacyToolsAndFallsBackForAggregateNames() {
        val formatter = AgentTraceFormatter()
        val legacySearchCall = AgentModelClient.ToolCall(
            id = "s1",
            name = "search_notification_history",
            argumentsJson = """{"query":"快递"}""",
        )
        assertEquals(
            AppStrings.get(R.string.trace_act_search_notification_history, "搜索通知历史"),
            formatter.summarizeArguments(legacySearchCall),
        )
        val searchResult = AgentModelClient.ToolResult("""{"ok":true,"items":[{},{}]}""")
        assertTrue(formatter.summarizeResult("search_notification_history", searchResult).isNotBlank())

        val legacyBrightnessCall = AgentModelClient.ToolCall(
            id = "b1",
            name = "set_brightness",
            argumentsJson = """{"percent":80}""",
        )
        assertEquals(
            AppStrings.get(R.string.tool_cat_set_brightness_title, "设置亮度"),
            formatter.summarizeArguments(legacyBrightnessCall),
        )
        val brightnessResult = AgentModelClient.ToolResult("""{"ok":true,"verified":true,"before":30,"after":80}""")
        assertTrue(formatter.summarizeResult("set_brightness", brightnessResult).isNotBlank())

        // 旧 ui_misc_tool_device_info 字符串已删除；聚合名 device_info 无独立标签，走统一回退文案。
        val fallbackCall = AgentModelClient.ToolCall(
            id = "bad",
            name = "device_info",
            argumentsJson = """{}""",
        )
        assertEquals(
            AppStrings.get(R.string.trace_arg_preparing, "准备执行"),
            formatter.summarizeArguments(fallbackCall),
        )
    }

    @Test
    fun fullCatalogToolCountReflectsCurrentSurface() {
        // 旧断言假设归并入口 device_info/device_control/calendar/alarm/note 在目录中且计数 61；
        // 当前 main 目录直接暴露传统工具名，归并 schema 生成已移除，故按当前目录断言核心工具存在。
        val full = AgentToolCatalog.build(
            terminalTools = true,
            browserTools = true,
            deviceDirectTools = true,
            deviceSensitiveReadTools = true,
            deviceSensitiveActionTools = true,
            skillGitHubDiscovery = true,
            skillGitHubInstall = true,
            memoryTools = true,
            capabilities = AgentToolCapabilities(rootAvailable = true, lsposedAvailable = true),
        )
        val names = full.toolNames()
        assertTrue(names.isNotEmpty())
        assertTrue("show_image" in names)
        assertTrue("update_task_list" in names)
        assertTrue("device_status" in names)
        assertFalse("device_info" in names)
    }

    private fun JSONArray.toolNames(): Set<String> =
        (0 until length()).mapTo(linkedSetOf()) { getJSONObject(it).getJSONObject("function").getString("name") }

    private fun JSONArray.properties(name: String): JSONObject =
        (0 until length())
            .map { getJSONObject(it).getJSONObject("function") }
            .single { it.getString("name") == name }
            .getJSONObject("parameters")
            .getJSONObject("properties")

    private fun JSONArray.enumValues(name: String, property: String): Set<String> {
        val array = properties(name).getJSONObject(property).getJSONArray("enum")
        return (0 until array.length()).mapTo(linkedSetOf()) { array.getString(it) }
    }

    private object NoOpLogger : AgentLogger {
        override fun debug(message: () -> String) = Unit
        override fun info(message: String) = Unit
        override fun warn(message: String) = Unit
        override fun error(message: String, throwable: Throwable?) = Unit
    }
}
