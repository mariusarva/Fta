package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.prompt.AgentToolPolicy
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.agent.tool.AgentToolRequirements
import io.github.mangi.eta.agent.tool.RootRequirement
import io.github.mangi.eta.data.model.AsrProvider
import io.github.mangi.eta.agent.accessibility.UiSettleGate
import io.github.mangi.eta.agent.accessibility.UiSettleProfile
import io.github.mangi.eta.ui.components.buildRoundBudgetFromDraft
import io.github.mangi.eta.ui.components.chat.shell.resolveChatPopoverControlAlpha
import io.github.mangi.eta.ui.components.isCollapseFooterVisible
import io.github.mangi.eta.ui.components.isRoundBudgetDraftValid
import io.github.mangi.eta.ui.components.shouldShowFloatingCollapse
import io.github.mangi.eta.ui.components.shouldShowFloatingScrollToTop
import io.github.mangi.eta.ui.components.isWorkProcessWorking
import io.github.mangi.eta.ui.components.resolveChatPageSwipe
import io.github.mangi.eta.ui.components.ChatPageSwipeTarget
import io.github.mangi.eta.ui.components.taskListHeaderState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FtaSyncFeaturesTest {
    private fun schema(name: String): JSONObject = JSONObject().put("type", "function").put(
        "function", JSONObject().put("name", name)
            .put("parameters", JSONObject().put("type", "object").put("properties", JSONObject()))
    )

    private fun names(tools: JSONArray): List<String> = (0 until tools.length()).map {
        tools.getJSONObject(it).getJSONObject("function").getString("name")
    }

    @Test
    fun dataUrlImageParsesBase64AndRejectsNonImageWhenRequired() {
        val ok = DataUrlImage.parseBase64("data:image/png;base64,QUJD")
        assertNotNull(ok)
        assertEquals("image/png", ok!!.mimeType)
        assertEquals("QUJD", ok.base64Data)
        val upper = DataUrlImage.parseBase64("DATA:image/jpeg;BASE64,eA==")
        assertEquals("image/jpeg", upper!!.mimeType)
        assertEquals("eA==", upper.base64Data)
        assertNull(DataUrlImage.parseBase64("data:image/png,QUJD"))
        assertNull(DataUrlImage.parseBase64("data:image/png;base64,"))
        assertNull(DataUrlImage.parseBase64("data:text/plain;base64,QUJD", requireImageMediaType = true))
        assertEquals("image/jpeg", DataUrlImage.parseBase64("data:;base64,QUJD")!!.mimeType)
    }

    @Test
    fun appInspectIsRegisteredAndProjectedByRootAvailability() {
        assertEquals(RootRequirement.REQUIRED, AgentToolRequirements.rootRequirement("app_inspect"))
        assertTrue("app_inspect" in AgentToolRequirements.toolNames)
        val input = JSONArray().put(schema("app_inspect")).put(schema("read_file"))
        assertEquals(listOf("read_file"), names(AgentToolRequirements.project(input, rootAvailable = false)))
        assertEquals(listOf("app_inspect", "read_file"), names(AgentToolRequirements.project(input, rootAvailable = true)))
    }

    @Test
    fun devToolProfileKeepsDeveloperToolsAndDropsDeviceTools() {
        assertEquals(LocalToolProfile.DEV, LocalToolProfile.fromId("dev"))
        assertEquals(LocalToolProfile.FULL, LocalToolProfile.fromId("legacy"))
        val caps = AgentToolCapabilities(rootAvailable = true, accessibilityAvailable = true)
        fun build(profile: LocalToolProfile) = names(
            AgentToolDirectory.build(
                terminalTools = true, browserTools = true, deviceDirectTools = true,
                deviceSensitiveReadTools = true, deviceSensitiveActionTools = true,
                appInspectTools = true, appInspectAdvanced = true,
                skillGitHubDiscovery = true, skillGitHubInstall = true,
                memoryTools = true, memoryWritable = true, capabilities = caps,
                localWebSearch = true, localProfile = profile, policy = AgentToolPolicy(),
            )
        )
        val dev = build(LocalToolProfile.DEV)
        assertTrue("read_file" in dev)
        assertTrue("terminal" in dev)
        assertTrue("app_inspect" in dev)
        assertTrue("kb_search" in dev)
        assertTrue("connector_call" in dev)
        assertTrue("update_task_list" in dev)
        assertFalse("observe_screen" in dev)
        assertFalse("screen" in dev)
        assertFalse("tap" in dev)
        assertFalse("get_current_context" in dev)
        assertFalse("search_personal_orders" in dev)
        val full = build(LocalToolProfile.FULL)
        // 减工具收口后 full 暴露的是聚合入口 screen/pointer/element，不再是 observe_screen
        assertTrue("screen" in full)
        assertTrue("pointer" in full)
        assertTrue("get_current_context" in full)
        assertTrue(build(LocalToolProfile.CHAT).isEmpty())
    }

    @Test
    fun loopGuardNoProgressSoftRemindThenHardStopAndReset() {
        val guard = AgentLoopGuard(
            AgentLoopGuard.Config(
                softReminderRound = 0, hardStopRound = 0, softConsecutiveFailures = 99,
                hardConsecutiveFailures = 99, hardConsecutiveTimeouts = 99,
                hardRepeatedFailureSignature = 99, noProgressRoundLimit = 4,
            )
        )
        val ok = AgentLoopGuard.ToolObservation("read_file", "same", ok = true, timedOut = false)
        assertEquals(AgentLoopGuard.GuardDecision.Continue, guard.onToolBatchCompleted(1, listOf(ok)))
        assertEquals(AgentLoopGuard.GuardDecision.Continue, guard.onToolBatchCompleted(2, listOf(ok)))
        val soft = guard.onToolBatchCompleted(3, listOf(ok))
        assertTrue(soft is AgentLoopGuard.GuardDecision.SoftRemind)
        assertEquals(AgentLoopGuard.REASON_SOFT_NO_PROGRESS, (soft as AgentLoopGuard.GuardDecision.SoftRemind).reasonCode)
        assertEquals(AgentLoopGuard.GuardDecision.Continue, guard.onToolBatchCompleted(4, listOf(ok)))
        val hard = guard.onToolBatchCompleted(5, listOf(ok))
        assertTrue(hard is AgentLoopGuard.GuardDecision.HardStop)
        assertEquals(AgentLoopGuard.REASON_NO_PROGRESS, (hard as AgentLoopGuard.GuardDecision.HardStop).reasonCode)
        guard.reset()
        assertEquals(AgentLoopGuard.GuardDecision.Continue, guard.onToolBatchCompleted(1, listOf(ok)))
    }

    @Test
    fun loopGuardRepeatedFailureTimeoutsAndCustomSoftMessage() {
        val repeatGuard = AgentLoopGuard(
            AgentLoopGuard.Config(
                softReminderRound = 0, softConsecutiveFailures = 99, hardConsecutiveFailures = 99,
                hardConsecutiveTimeouts = 99, noProgressRoundLimit = 0,
            )
        )
        val fail = AgentLoopGuard.ToolObservation("terminal", "cmd", ok = false, timedOut = false, errorCode = "E")
        assertEquals(AgentLoopGuard.GuardDecision.Continue, repeatGuard.onToolBatchCompleted(1, listOf(fail)))
        val repeat = repeatGuard.onToolBatchCompleted(2, listOf(fail))
        assertTrue(repeat is AgentLoopGuard.GuardDecision.HardStop)
        assertEquals(AgentLoopGuard.REASON_REPEATED_FAILURE, (repeat as AgentLoopGuard.GuardDecision.HardStop).reasonCode)

        val timeoutGuard = AgentLoopGuard(
            AgentLoopGuard.Config(
                softReminderRound = 0, softConsecutiveFailures = 99, hardConsecutiveFailures = 99,
                hardRepeatedFailureSignature = 99, noProgressRoundLimit = 0,
            )
        )
        assertEquals(
            AgentLoopGuard.GuardDecision.Continue,
            timeoutGuard.onToolBatchCompleted(1, listOf(AgentLoopGuard.ToolObservation("t", "a", ok = false, timedOut = true))),
        )
        val timeout = timeoutGuard.onToolBatchCompleted(2, listOf(AgentLoopGuard.ToolObservation("t", "b", ok = false, timedOut = true)))
        assertTrue(timeout is AgentLoopGuard.GuardDecision.HardStop)
        assertEquals(AgentLoopGuard.REASON_CONSECUTIVE_TIMEOUTS, (timeout as AgentLoopGuard.GuardDecision.HardStop).reasonCode)

        val softGuard = AgentLoopGuard(
            AgentLoopGuard.Config(
                softReminderRound = 2, hardStopRound = 0, softConsecutiveFailures = 99,
                noProgressRoundLimit = 0, softReminderMessage = "自定义提醒",
            )
        )
        softGuard.onToolBatchCompleted(1, listOf(AgentLoopGuard.ToolObservation("r", "1", ok = true, timedOut = false)))
        val soft = softGuard.onToolBatchCompleted(2, listOf(AgentLoopGuard.ToolObservation("r", "2", ok = true, timedOut = false)))
        assertTrue(soft is AgentLoopGuard.GuardDecision.SoftRemind)
        assertEquals("自定义提醒", (soft as AgentLoopGuard.GuardDecision.SoftRemind).reminderText)
    }

    @Test
    fun roundBudgetPresetsAndNonWorkTools() {
        val off = AgentRoundBudget.DEFAULT
        assertEquals(AgentRoundBudget.Preset.OFF, off.preset)
        assertEquals(0, off.effectiveNormalHardStop)
        assertEquals(0, off.effectiveExecutorHardStop)
        assertEquals(3, off.effectiveOrchestratorMaxCycles)
        assertEquals(off, AgentRoundBudget.fromJson(null))
        val heavy = AgentRoundBudget.fromJson(AgentRoundBudget(preset = AgentRoundBudget.Preset.HEAVY).toJson())
        assertEquals(35, heavy.effectiveNormalHardStop)
        assertEquals(50, heavy.effectiveExecutorHardStop)
        assertEquals(10, heavy.effectiveOrchestratorMaxCycles)
        val custom = AgentRoundBudget(
            preset = AgentRoundBudget.Preset.CUSTOM,
            customNormalHardStop = 999,
            customExecutorHardStop = 1,
            customOrchestratorMaxCycles = 99,
        ).sanitized()
        assertEquals(120, custom.effectiveNormalHardStop)
        assertEquals(8, custom.effectiveExecutorHardStop)
        assertEquals(20, custom.effectiveOrchestratorMaxCycles)

        val guard = AgentLoopGuard(
            AgentLoopGuard.Config(
                softReminderRound = 0, hardStopRound = 2, softConsecutiveFailures = 99,
                hardConsecutiveFailures = 99, hardConsecutiveTimeouts = 99,
                hardRepeatedFailureSignature = 99, noProgressRoundLimit = 0,
            )
        )
        val nonWork = AgentLoopGuard.ToolObservation("update_task_list", "{}", ok = true, timedOut = false)
        assertEquals(AgentLoopGuard.GuardDecision.Continue, guard.onToolBatchCompleted(1, listOf(nonWork)))
        assertEquals(AgentLoopGuard.GuardDecision.Continue, guard.onToolBatchCompleted(2, listOf(nonWork)))
        assertEquals(AgentLoopGuard.GuardDecision.Continue, guard.onToolBatchCompleted(3, listOf(nonWork)))
        assertEquals(
            AgentLoopGuard.GuardDecision.Continue,
            guard.onToolBatchCompleted(4, listOf(AgentLoopGuard.ToolObservation("read_file", "a", ok = true, timedOut = false))),
        )
        val stop = guard.onToolBatchCompleted(5, listOf(AgentLoopGuard.ToolObservation("read_file", "b", ok = true, timedOut = false)))
        assertTrue(stop is AgentLoopGuard.GuardDecision.HardStop)
        assertEquals(AgentLoopGuard.REASON_MAX_ROUNDS, (stop as AgentLoopGuard.GuardDecision.HardStop).reasonCode)
    }

    @Test
    fun backupJsonLimitIsRaisedToTwoGiB() {
        assertEquals(2048L * 1024L * 1024L, io.github.mangi.eta.data.repository.EtaBackupJsonStreams.MAX_BACKUP_BYTES)
    }

    @Test
    fun systemAsrProviderIsSelectable() {
        assertTrue(AsrProvider.SYSTEM in AsrProvider.selectable)
        assertEquals(AsrProvider.SYSTEM, AsrProvider.SYSTEM.canonical)
        assertEquals(AsrProvider.LOCAL, AsrProvider.SHERPA_NCNN.canonical)
    }

    @Test
    fun openAiToolSchemasNormalizeShorthandRootUnionsAtSendBoundary() {
        val catalog = JSONArray().also { AgentWebToolCatalog.appendTo(it) }
        val fetch = (0 until catalog.length()).map { catalog.getJSONObject(it).getJSONObject("function") }
            .single { it.getString("name") == "fetch_url" }.getJSONObject("parameters")
        assertFalse(fetch.has("oneOf"))
        assertFalse(fetch.has("anyOf"))
        val fetchProperties = fetch.getJSONObject("properties")
        for (prop in listOf("url", "document_id", "offset_chars", "max_chars")) {
            assertTrue(prop, fetchProperties.has(prop))
        }

        val shorthand = JSONObject(
            """{"type":"function","function":{"name":"mcp_fetch","description":"外部工具",
            "parameters":{"type":"object","properties":{"url":{"type":"string"},"document_id":{"type":"string"}},
            "oneOf":[{"required":["url"]},{"required":["document_id"]}],"additionalProperties":false}}}""",
        )
        val request = OpenAiChatCompletionsProvider.buildRequestJson(
            config = AgentModelClient.ModelConfig(
                baseUrl = "https://relay.example.test/v1",
                apiKey = "test-key",
                model = "grok-4.7",
                systemPrompt = "",
            ),
            messages = JSONArray().put(AgentConversationCodec.userTextMessage("读取网页")),
            tools = JSONArray().put(shorthand),
        )
        val sent = request.getJSONArray("tools").getJSONObject(0)
            .getJSONObject("function").getJSONObject("parameters")
        val branches = sent.getJSONArray("oneOf")
        assertEquals(2, branches.length())
        for (index in 0 until branches.length()) {
            val branch = branches.getJSONObject(index)
            assertEquals("object", branch.getString("type"))
            assertFalse(branch.getBoolean("additionalProperties"))
            assertTrue(branch.getJSONObject("properties").has("url"))
            assertTrue(branch.getJSONObject("properties").has("document_id"))
        }
        assertFalse(
            shorthand.getJSONObject("function").getJSONObject("parameters")
                .getJSONArray("oneOf").getJSONObject(0).has("type"),
        )
    }

    @Test
    fun vertexKeepsToolResponsesSeparateFromSteeringUserTurnAndOrdersByCall() {
        val assistantParts = JSONArray()
            .put(
                JSONObject().put(
                    "functionCall",
                    JSONObject().put("name", "read_file").put("args", JSONObject()).put("id", "native-1"),
                ),
            )
            .put(
                JSONObject().put(
                    "functionCall",
                    JSONObject().put("name", "write_file").put("args", JSONObject()).put("id", "native-2"),
                ),
            )
        val assistant = JSONObject()
            .put("role", "assistant")
            .put("content", "")
            .put(
                "tool_calls",
                JSONArray()
                    .put(
                        JSONObject().put("id", "c1").put("type", "function").put(
                            "function",
                            JSONObject().put("name", "read_file").put("arguments", "{}"),
                        ),
                    )
                    .put(
                        JSONObject().put("id", "c2").put("type", "function").put(
                            "function",
                            JSONObject().put("name", "write_file").put("arguments", "{}"),
                        ),
                    ),
            )
            .put("_eta_vertex_parts", assistantParts)
        val messages = JSONArray()
            .put(JSONObject().put("role", "user").put("content", "开始").put("_eta_gemini_run_start", true))
            .put(assistant)
            .put(JSONObject().put("role", "user").put("content", "steering 补充"))
            .put(JSONObject().put("role", "tool").put("tool_call_id", "c2").put("content", "{\"ok\":true}"))
            .put(JSONObject().put("role", "tool").put("tool_call_id", "c1").put("content", "{\"ok\":true}"))

        val contents = VertexContentHistory.contents(messages)

        assertEquals(4, contents.length())
        assertEquals("user", contents.getJSONObject(0).getString("role"))
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        val toolTurn = contents.getJSONObject(2)
        assertEquals("user", toolTurn.getString("role"))
        val responseParts = toolTurn.getJSONArray("parts")
        assertEquals(2, responseParts.length())
        assertEquals(
            "read_file",
            responseParts.getJSONObject(0).getJSONObject("functionResponse").getString("name"),
        )
        assertEquals(
            "write_file",
            responseParts.getJSONObject(1).getJSONObject("functionResponse").getString("name"),
        )
        for (index in 0 until responseParts.length()) {
            assertTrue(responseParts.getJSONObject(index).has("functionResponse"))
            assertFalse(responseParts.getJSONObject(index).has("text"))
        }
        val steering = contents.getJSONObject(3)
        assertEquals("user", steering.getString("role"))
        assertEquals("steering 补充", steering.getJSONArray("parts").getJSONObject(0).getString("text"))
    }

    @Test
    fun runtimeDetachOutcomeIsExplicit() {
        val outcomes: List<io.github.mangi.eta.agent.runtime.AgentRuntimeClient.RunOutcome> = listOf(
            io.github.mangi.eta.agent.runtime.AgentRuntimeClient.RunOutcome.Detached,
            io.github.mangi.eta.agent.runtime.AgentRuntimeClient.RunOutcome.Completed(
                io.github.mangi.eta.agent.runtime.AgentRuntimeWire.RunResult("run-1", true, "ok", ""),
            ),
        )
        assertEquals(
            io.github.mangi.eta.agent.runtime.AgentRuntimeClient.RunOutcome.Detached,
            outcomes[0],
        )
        assertTrue(
            outcomes[1] is io.github.mangi.eta.agent.runtime.AgentRuntimeClient.RunOutcome.Completed,
        )
    }

    @Test
    fun chatPopoverCardAlphaFollowsCardAlphaAcrossFullRange() {
        fun alpha(settings: io.github.mangi.eta.data.model.ChatBackgroundSettings): Float =
            io.github.mangi.eta.ui.components.chat.shell.resolveChatPopoverCardAlpha(settings)
        val translucent = io.github.mangi.eta.data.model.ChatBackgroundSettings(
            type = io.github.mangi.eta.data.model.ChatBackgroundType.CUSTOM_IMAGE,
            surfaceStyle = io.github.mangi.eta.data.model.ChatMessageSurfaceStyle.TRANSLUCENT_CARD,
        )
        // 无背景 / 非轻透明底板：浮层保持不透明
        assertEquals(1f, alpha(io.github.mangi.eta.data.model.ChatBackgroundSettings()), 0f)
        assertEquals(
            1f,
            alpha(translucent.copy(surfaceStyle = io.github.mangi.eta.data.model.ChatMessageSurfaceStyle.SOLID_CARD)),
            0f,
        )
        assertEquals(
            1f,
            alpha(translucent.copy(surfaceStyle = io.github.mangi.eta.data.model.ChatMessageSurfaceStyle.TRANSPARENT)),
            0f,
        )
        // 轻透明底板：0..1 全量跟随 cardAlpha（低于旧 NOTICE 下限 0.25 也要跟着变）
        assertEquals(0f, alpha(translucent.copy(cardAlpha = 0f)), 0f)
        assertEquals(0.1f, alpha(translucent.copy(cardAlpha = 0.1f)), 0f)
        assertEquals(0.3996f, alpha(translucent.copy(cardAlpha = 0.3996f)), 0f)
        assertEquals(1f, alpha(translucent.copy(cardAlpha = 1f)), 0f)
        assertEquals(0f, alpha(translucent.copy(cardAlpha = -0.2f)), 0f)
        assertEquals(1f, alpha(translucent.copy(cardAlpha = 1.4f)), 0f)
    }

    @Test
    fun chatPopoverControlAlphaMatchesCardAlpha() {
        fun control(settings: io.github.mangi.eta.data.model.ChatBackgroundSettings): Float =
            io.github.mangi.eta.ui.components.chat.shell.resolveChatPopoverControlAlpha(settings)
        val translucent = io.github.mangi.eta.data.model.ChatBackgroundSettings(
            type = io.github.mangi.eta.data.model.ChatBackgroundType.CUSTOM_IMAGE,
            surfaceStyle = io.github.mangi.eta.data.model.ChatMessageSurfaceStyle.TRANSLUCENT_CARD,
        )
        // 非轻透明底板：按钮底色返回 1（保持原实色可读）
        assertEquals(1f, control(io.github.mangi.eta.data.model.ChatBackgroundSettings()), 0f)
        assertEquals(
            1f,
            control(translucent.copy(surfaceStyle = io.github.mangi.eta.data.model.ChatMessageSurfaceStyle.SOLID_CARD)),
            0f,
        )
        // 轻透明底板：与卡片同源同值，0..1 全量跟随，无硬编码下限
        assertEquals(0f, control(translucent.copy(cardAlpha = 0f)), 0f)
        assertEquals(0.1f, control(translucent.copy(cardAlpha = 0.1f)), 0f)
        assertEquals(0.3996f, control(translucent.copy(cardAlpha = 0.3996f)), 0f)
        assertEquals(1f, control(translucent.copy(cardAlpha = 1f)), 0f)
    }

    @Test
    fun modelFailureClassifiesTransientPermanentAndContextOverflow() {
        // 临时错误（过载/断流/服务不可用）可重试
        assertTrue(AgentModelFailure.stream(JSONObject().put("type", "service_unavailable_error"), "不可用").retryable)
        assertTrue(AgentModelFailure.stream(JSONObject().put("code", "SERVICE_UNAVAILABLE"), "不可用").retryable)
        assertTrue(
            AgentModelFailure.stream(
                JSONObject().put("message", "stream disconnected before completion"),
                "断流",
            ).retryable,
        )
        // 永久错误（套餐/额度）不重试
        assertFalse(
            AgentModelFailure.stream(
                JSONObject().put("type", "FreeUsageLimitError").put("message", "The service is temporarily unavailable"),
                "套餐限额",
            ).retryable,
        )
        // 上下文超限归类为 CONTEXT_OVERFLOW 且不重试
        val overflow = AgentModelFailure.http(413, "")
        assertEquals("CONTEXT_OVERFLOW", overflow.code)
        assertFalse(overflow.retryable)
        assertEquals(
            "CONTEXT_OVERFLOW",
            AgentModelFailure.http(400, """{"error":{"message":"decoded body exceeds 50331648 bytes"}}""").code,
        )
        // 限流文案含 "Too many tokens" 不得误判为上下文超限
        val throttled = AgentModelFailure.http(
            429,
            """{"error":{"message":"ThrottlingException: Too many tokens, please wait before trying again."}}""",
        )
        assertEquals("HTTP_429", throttled.code)
        assertTrue(throttled.retryable)
    }

    @Test
    fun imageCopyReadLimitUsesLongWithoutSigned32BitWrap() {
        // 2^31 字节在 mksh 32 位下回绕为负数；Kotlin Long 运算保持正数并 +1 作为截断上限
        assertEquals(2_147_483_649L, io.github.mangi.eta.agent.tool.AgentImageTools.imageCopyReadLimit(2_147_483_648L))
        assertEquals(200_000_000_001L, io.github.mangi.eta.agent.tool.AgentImageTools.imageCopyReadLimit(200_000_000_000L))
        assertEquals(Long.MAX_VALUE, io.github.mangi.eta.agent.tool.AgentImageTools.imageCopyReadLimit(Long.MAX_VALUE))
    }

    @Test
    fun openAiToolSchemaProjectsShorthandBranchesAsCompleteObjects() {
        val source = JSONObject(
            """{"type":"object","properties":{"url":{"type":"string"},"document_id":{"type":"string"}},
            "required":["url"],"oneOf":[{"required":["url"]},{"required":["document_id"]}],"additionalProperties":false}""",
        )
        val projected = OpenAiToolSchema.normalize(source)
        val branches = projected.getJSONArray("oneOf")
        assertEquals(2, branches.length())
        for (index in 0 until branches.length()) {
            val branch = branches.getJSONObject(index)
            assertEquals("object", branch.getString("type"))
            assertFalse(branch.getBoolean("additionalProperties"))
            assertTrue(branch.getJSONObject("properties").has("url"))
            assertTrue(branch.getJSONObject("properties").has("document_id"))
            assertEquals(
                if (index == 0) """["url"]""" else """["url","document_id"]""",
                branch.getJSONArray("required").toString(),
            )
        }
        // 入参不被改写
        assertFalse(source.getJSONArray("oneOf").getJSONObject(0).has("type"))
        // 工具数组投影只改 function.parameters
        val tools = JSONArray().put(
            JSONObject().put("type", "function").put(
                "function",
                JSONObject().put("name", "mcp_fetch").put("parameters", source),
            ),
        )
        val normalizedTools = OpenAiToolSchema.normalizeTools(tools)
        val sentParams = normalizedTools.getJSONObject(0).getJSONObject("function").getJSONObject("parameters")
        assertEquals("object", sentParams.getJSONArray("oneOf").getJSONObject(0).getString("type"))
    }

    @Test
    fun chatControlSurfaceAlphaFollowsChatBackgroundRole() {
        val base = androidx.compose.ui.graphics.Color(0xFF202124.toInt())
        val translucent = io.github.mangi.eta.data.model.ChatBackgroundSettings(
            type = io.github.mangi.eta.data.model.ChatBackgroundType.CUSTOM_IMAGE,
            surfaceStyle = io.github.mangi.eta.data.model.ChatMessageSurfaceStyle.TRANSLUCENT_CARD,
            cardAlpha = 0.5f,
        )
        val alpha = io.github.mangi.eta.ui.components.chat.shell.resolveChatControlSurfaceColor(
            base,
            translucent,
        ).alpha
        // Compose Color 经 8 位分量量化，0.5 落库为 128/255≈0.50196，容差放到 0.01 仍能区分是否跟随 cardAlpha。
        assertEquals(0.5f, alpha, 0.01f)
        // 无背景保持原实色
        val solid = io.github.mangi.eta.ui.components.chat.shell.resolveChatControlSurfaceColor(
            base,
            io.github.mangi.eta.data.model.ChatBackgroundSettings(),
        )
        assertEquals(1f, solid.alpha, 0f)
    }

    @Test
    fun floatingCollapseCapsuleIsMutuallyExclusiveWithFooterRow() {
        assertFalse(shouldShowFloatingCollapse(expandedCount = 0, footerVisible = false))
        assertFalse(shouldShowFloatingCollapse(expandedCount = 0, footerVisible = true))
        assertFalse(shouldShowFloatingCollapse(expandedCount = 1, footerVisible = true))
        assertTrue(shouldShowFloatingCollapse(expandedCount = 1, footerVisible = false))
        assertTrue(shouldShowFloatingCollapse(expandedCount = 2, footerVisible = false))
        assertFalse(shouldShowFloatingCollapse(expandedCount = 2, footerVisible = true))
    }

    @Test
    fun collapseFooterVisibleDetectsExpandedItemBottomInViewport() {
        val expanded = setOf("work-a", "work-b")
        // 展开项底边在视口内 → 末尾收起行可见，胶囊隐藏
        assertTrue(
            isCollapseFooterVisible(
                visibleItemKeysAndEnds = listOf("msg-1" to 900, "work-a" to 1000),
                expandedIds = expanded,
                viewportEndOffset = 1000,
            )
        )
        // 展开项底边超出视口 → 末尾收起行不可见，胶囊出现
        assertFalse(
            isCollapseFooterVisible(
                visibleItemKeysAndEnds = listOf("msg-1" to 900, "work-a" to 1400),
                expandedIds = expanded,
                viewportEndOffset = 1000,
            )
        )
        // 未展开条目不算
        assertFalse(
            isCollapseFooterVisible(
                visibleItemKeysAndEnds = listOf("msg-1" to 500),
                expandedIds = expanded,
                viewportEndOffset = 1000,
            )
        )
        // 展开项滚出视口（不在可见列表）→ 不可见
        assertFalse(
            isCollapseFooterVisible(
                visibleItemKeysAndEnds = listOf("msg-2" to 300),
                expandedIds = expanded,
                viewportEndOffset = 1000,
            )
        )
        // 24px 容差边界
        assertTrue(
            isCollapseFooterVisible(
                visibleItemKeysAndEnds = listOf("work-b" to 1024),
                expandedIds = expanded,
                viewportEndOffset = 1000,
            )
        )
        assertFalse(
            isCollapseFooterVisible(
                visibleItemKeysAndEnds = listOf("work-b" to 1025),
                expandedIds = expanded,
                viewportEndOffset = 1000,
            )
        )
    }

    @Test
    fun sourcesPillAlphaFollowsChatPopoverControlAlpha() {
        // 无背景（默认 NONE + SOLID_CARD）保持原实色 1
        assertEquals(
            1f,
            resolveChatPopoverControlAlpha(io.github.mangi.eta.data.model.ChatBackgroundSettings()),
            0f,
        )
        // 自定义背景 + SOLID_CARD 仍为实色，不跟随 cardAlpha
        assertEquals(
            1f,
            resolveChatPopoverControlAlpha(
                io.github.mangi.eta.data.model.ChatBackgroundSettings(
                    type = io.github.mangi.eta.data.model.ChatBackgroundType.CUSTOM_IMAGE,
                    surfaceStyle = io.github.mangi.eta.data.model.ChatMessageSurfaceStyle.SOLID_CARD,
                    cardAlpha = 0.4f,
                )
            ),
            0f,
        )
        // 自定义背景 + TRANSLUCENT_CARD 跟随 cardAlpha 0..1
        fun translucent(value: Float) = resolveChatPopoverControlAlpha(
            io.github.mangi.eta.data.model.ChatBackgroundSettings(
                type = io.github.mangi.eta.data.model.ChatBackgroundType.CUSTOM_IMAGE,
                surfaceStyle = io.github.mangi.eta.data.model.ChatMessageSurfaceStyle.TRANSLUCENT_CARD,
                cardAlpha = value,
            )
        )
        assertEquals(0f, translucent(0f), 0.001f)
        assertEquals(0.4f, translucent(0.4f), 0.001f)
        assertEquals(1f, translucent(1f), 0.001f)
    }

    @Test
    fun uiSettleProfilesMatchUpstreamDesign() {
        assertEquals(UiSettleProfile.TAP, UiSettleProfile.forTool("tap"))
        assertEquals(UiSettleProfile.TAP, UiSettleProfile.forTool("long_press"))
        assertEquals(UiSettleProfile.TAP, UiSettleProfile.forTool("press_key"))
        assertEquals(UiSettleProfile.SWIPE, UiSettleProfile.forTool("swipe"))
        assertEquals(UiSettleProfile.INPUT, UiSettleProfile.forTool("input_text"))
        assertEquals(UiSettleProfile.INPUT, UiSettleProfile.forTool("replace_text"))
        assertEquals(UiSettleProfile.DEFAULT, UiSettleProfile.forTool("screen"))
        assertEquals(60L, UiSettleProfile.TAP.minWaitMs)
        assertEquals(480L, UiSettleProfile.TAP.maxWaitMs)
        assertEquals(650L, UiSettleProfile.SWIPE.maxWaitMs)
        assertEquals(420L, UiSettleProfile.INPUT.maxWaitMs)
        assertEquals(300L, UiSettleProfile.DEFAULT.maxWaitMs)
    }

    @Test
    fun uiSettleGateWaitsForQuietWindowAfterFreshActivity() {
        var now = 0L
        val gate = UiSettleGate(clockMs = { now += 3L; now })
        assertEquals(0L, gate.currentSequence())
        gate.recordActivity()
        assertEquals(1L, gate.currentSequence())
        val profile = UiSettleProfile(
            minWaitMs = 10L,
            firstEventWaitMs = 20L,
            quietWindowMs = 15L,
            maxWaitMs = 100L,
        )
        val elapsed = gate.awaitSettled(sinceSequence = 0L, profile = profile)
        // 有新鲜事件：至少等到 minWaitMs 与 quietWindow 收敛，且不超过 maxWaitMs 的定义语义
        assertTrue("elapsed=$elapsed", elapsed >= profile.minWaitMs)
        assertTrue("elapsed=$elapsed", elapsed <= profile.maxWaitMs + 30L)
    }

    @Test
    fun uiSettleGateReturnsAtFirstEventDeadlineWithoutActivity() {
        var now = 0L
        val gate = UiSettleGate(clockMs = { now += 3L; now })
        val profile = UiSettleProfile(
            minWaitMs = 10L,
            firstEventWaitMs = 24L,
            quietWindowMs = 8L,
            maxWaitMs = 120L,
        )
        // 没有超过 sinceSequence 的新事件：等到 firstEventWaitMs 后返回
        val elapsed = gate.awaitSettled(sinceSequence = 0L, profile = profile)
        assertTrue("elapsed=$elapsed", elapsed >= profile.firstEventWaitMs)
        assertTrue("elapsed=$elapsed", elapsed <= profile.maxWaitMs + 30L)
    }

    @Test
    fun uiSettleGateHonorsMaxWaitTimeout() {
        var now = 0L
        val gate = UiSettleGate(clockMs = { now += 5L; now })
        gate.recordActivity()
        val profile = UiSettleProfile(
            minWaitMs = 40L,
            firstEventWaitMs = 80L,
            quietWindowMs = 60L,
            maxWaitMs = 45L,
        )
        val elapsed = gate.awaitSettled(sinceSequence = 0L, profile = profile)
        assertTrue("elapsed=$elapsed", elapsed >= profile.maxWaitMs)
        assertTrue("elapsed=$elapsed", elapsed <= profile.maxWaitMs + 40L)
    }

    @Test
    fun uiSettleGateQuietIfActiveSkipsDelayWhenIdleAndWaitsWhenRecent() {
        var now = 1_000L
        val gate = UiSettleGate(clockMs = { now += 2L; now })
        val profile = UiSettleProfile(
            minWaitMs = 8L,
            firstEventWaitMs = 12L,
            quietWindowMs = 8L,
            maxWaitMs = 40L,
        )
        // 从未有事件：立即返回 0
        assertEquals(0L, gate.awaitQuietIfActive(profile))
        // 刚有事件：进入收敛等待
        gate.recordActivity()
        val elapsed = gate.awaitQuietIfActive(profile)
        assertTrue("elapsed=$elapsed", elapsed >= profile.minWaitMs)
        // 事件已经过期（超过 80ms 窗口）：立即返回 0
        now += 500L
        assertEquals(0L, gate.awaitQuietIfActive(profile))
    }

    @Test
    fun roundBudgetDialogDraftValidationAndClamp() {
        // 非自定义预设直接可确认，空草稿也不影响
        assertTrue(isRoundBudgetDraftValid(AgentRoundBudget.Preset.OFF, null, null, null))
        assertTrue(isRoundBudgetDraftValid(AgentRoundBudget.Preset.LIGHT, null, null, null))
        assertTrue(isRoundBudgetDraftValid(AgentRoundBudget.Preset.CUSTOM, 6, 8, 1))
        assertTrue(isRoundBudgetDraftValid(AgentRoundBudget.Preset.CUSTOM, 120, 150, 20))
        assertFalse(isRoundBudgetDraftValid(AgentRoundBudget.Preset.CUSTOM, 5, 8, 1))
        assertFalse(isRoundBudgetDraftValid(AgentRoundBudget.Preset.CUSTOM, 6, 7, 1))
        assertFalse(isRoundBudgetDraftValid(AgentRoundBudget.Preset.CUSTOM, 6, 8, 0))
        assertFalse(isRoundBudgetDraftValid(AgentRoundBudget.Preset.CUSTOM, 121, 8, 1))
        assertFalse(isRoundBudgetDraftValid(AgentRoundBudget.Preset.CUSTOM, null, 8, 1))
    }

    @Test
    fun roundBudgetDialogBuildClampsCustomAndPreservesValuesOnPresetSwitch() {
        val current = AgentRoundBudget.DEFAULT
        val clampedHigh = buildRoundBudgetFromDraft(
            preset = AgentRoundBudget.Preset.CUSTOM,
            normal = 999,
            executor = 999,
            cycles = 99,
            current = current,
        )
        assertEquals(AgentRoundBudget.Preset.CUSTOM, clampedHigh.preset)
        assertEquals(AgentRoundBudget.MAX_NORMAL_ROUNDS, clampedHigh.effectiveNormalHardStop)
        assertEquals(AgentRoundBudget.MAX_EXECUTOR_ROUNDS, clampedHigh.effectiveExecutorHardStop)
        assertEquals(AgentRoundBudget.MAX_ORCHESTRATOR_CYCLES, clampedHigh.effectiveOrchestratorMaxCycles)

        val clampedLow = buildRoundBudgetFromDraft(
            preset = AgentRoundBudget.Preset.CUSTOM,
            normal = 1,
            executor = 2,
            cycles = 0,
            current = current,
        )
        assertEquals(AgentRoundBudget.MIN_NORMAL_ROUNDS, clampedLow.effectiveNormalHardStop)
        assertEquals(AgentRoundBudget.MIN_EXECUTOR_ROUNDS, clampedLow.effectiveExecutorHardStop)
        assertEquals(AgentRoundBudget.MIN_ORCHESTRATOR_CYCLES, clampedLow.effectiveOrchestratorMaxCycles)

        val custom = buildRoundBudgetFromDraft(
            preset = AgentRoundBudget.Preset.CUSTOM,
            normal = 42,
            executor = 70,
            cycles = 9,
            current = current,
        )
        val switched = buildRoundBudgetFromDraft(
            preset = AgentRoundBudget.Preset.LIGHT,
            normal = null,
            executor = null,
            cycles = null,
            current = custom,
        )
        assertEquals(AgentRoundBudget.Preset.LIGHT, switched.preset)
        assertEquals(12, switched.effectiveNormalHardStop)
        assertEquals(18, switched.effectiveExecutorHardStop)
        assertEquals(4, switched.effectiveOrchestratorMaxCycles)
        // 自定义数值保留，便于再次切回自定义
        assertEquals(42, switched.customNormalHardStop)
        assertEquals(70, switched.customExecutorHardStop)
        assertEquals(9, switched.customOrchestratorMaxCycles)
    }

    @Test
    fun roundBudgetSerializationRoundTripCoversOffAndCustom() {
        val off = AgentRoundBudget(preset = AgentRoundBudget.Preset.OFF)
        val restoredOff = AgentRoundBudget.fromJson(off.toJson())
        assertEquals(AgentRoundBudget.Preset.OFF, restoredOff.preset)
        assertEquals(0, restoredOff.effectiveNormalHardStop)
        assertEquals(0, restoredOff.effectiveExecutorHardStop)
        assertEquals(3, restoredOff.effectiveOrchestratorMaxCycles)

        val custom = AgentRoundBudget(
            preset = AgentRoundBudget.Preset.CUSTOM,
            customNormalHardStop = 42,
            customExecutorHardStop = 70,
            customOrchestratorMaxCycles = 9,
        )
        val restoredCustom = AgentRoundBudget.fromJson(custom.toJson())
        assertEquals(custom, restoredCustom)
        assertEquals(42, restoredCustom.effectiveNormalHardStop)
        assertEquals(70, restoredCustom.effectiveExecutorHardStop)
        assertEquals(9, restoredCustom.effectiveOrchestratorMaxCycles)
        assertEquals(AgentRoundBudget.PREF_KEY, "agent_round_budget")
        assertEquals(6, AgentRoundBudget.MIN_NORMAL_ROUNDS)
        assertEquals(120, AgentRoundBudget.MAX_NORMAL_ROUNDS)
        assertEquals(8, AgentRoundBudget.MIN_EXECUTOR_ROUNDS)
        assertEquals(150, AgentRoundBudget.MAX_EXECUTOR_ROUNDS)
        assertEquals(1, AgentRoundBudget.MIN_ORCHESTRATOR_CYCLES)
        assertEquals(20, AgentRoundBudget.MAX_ORCHESTRATOR_CYCLES)
    }

    @Test
    fun workProcessStaysWorkingWhileSessionRunsOnTrailingEntry() {
        // 会话运行中，本轮末尾工作过程即使没有 running step（步骤间隙或末尾已是流式正文）也按进行态渲染
        assertTrue(
            isWorkProcessWorking(
                sessionRunning = true,
                isTrailingWorkProcess = true,
                active = false,
                hasRunningStep = false,
            )
        )
        // 会话运行中，历史（非本轮末尾）工作过程不受影响
        assertFalse(
            isWorkProcessWorking(
                sessionRunning = true,
                isTrailingWorkProcess = false,
                active = false,
                hasRunningStep = false,
            )
        )
        // 会话已结束，末尾工作过程落回完成摘要
        assertFalse(
            isWorkProcessWorking(
                sessionRunning = false,
                isTrailingWorkProcess = true,
                active = false,
                hasRunningStep = false,
            )
        )
        // 有 running step 时始终进行态
        assertTrue(
            isWorkProcessWorking(
                sessionRunning = false,
                isTrailingWorkProcess = false,
                active = false,
                hasRunningStep = true,
            )
        )
    }

    @Test
    fun taskListHeaderRequiresStoppedSessionForCompleted() {
        // 条目全绿但会话仍在运行：不显示已完成，进度条不满格
        val running = taskListHeaderState(completedCount = 8, total = 8, sessionRunning = true)
        assertFalse(running.isDone)
        assertTrue(running.isRunning)
        assertTrue(running.progressFraction < 1f)
        // 会话停止且条目全完成：已完成，进度条满格
        val done = taskListHeaderState(completedCount = 8, total = 8, sessionRunning = false)
        assertTrue(done.isDone)
        assertFalse(done.isRunning)
        assertEquals(1f, done.progressFraction, 0.0001f)
        // 会话停止但仍有未完成步骤：未完成
        val partial = taskListHeaderState(completedCount = 7, total = 8, sessionRunning = false)
        assertFalse(partial.isDone)
        assertEquals(7f / 8f, partial.progressFraction, 0.0001f)
        // 空清单：未完成，进度为 0
        val empty = taskListHeaderState(completedCount = 0, total = 0, sessionRunning = false)
        assertFalse(empty.isDone)
        assertEquals(0f, empty.progressFraction, 0.0001f)
    }

    @Test
    fun chatPageSwipeDisabledWhileDrawerOpen() {
        val conversation = 0
        val workspace = 1
        assertEquals(
            ChatPageSwipeTarget.NONE,
            resolveChatPageSwipe(
                currentPage = conversation, conversationOrdinal = conversation, workspaceOrdinal = workspace,
                dx = -800f, dy = 0f, thresholdPx = 110f, drawerOpen = true, consumed = false,
            ),
        )
        assertEquals(
            ChatPageSwipeTarget.NONE,
            resolveChatPageSwipe(
                currentPage = workspace, conversationOrdinal = conversation, workspaceOrdinal = workspace,
                dx = 800f, dy = 0f, thresholdPx = 110f, drawerOpen = true, consumed = false,
            ),
        )
    }

    @Test
    fun chatPageSwipeDisabledWhenGestureConsumed() {
        assertEquals(
            ChatPageSwipeTarget.NONE,
            resolveChatPageSwipe(
                currentPage = 0, conversationOrdinal = 0, workspaceOrdinal = 1,
                dx = -800f, dy = 0f, thresholdPx = 110f, drawerOpen = false, consumed = true,
            ),
        )
    }

    @Test
    fun chatPageSwipeConversationToWorkspaceOnlyOnLongLeftSwipe() {
        assertEquals(
            ChatPageSwipeTarget.WORKSPACE,
            resolveChatPageSwipe(
                currentPage = 0, conversationOrdinal = 0, workspaceOrdinal = 1,
                dx = -300f, dy = 10f, thresholdPx = 110f, drawerOpen = false, consumed = false,
            ),
        )
        // 右滑不翻页（留给侧栏打开手势）
        assertEquals(
            ChatPageSwipeTarget.NONE,
            resolveChatPageSwipe(
                currentPage = 0, conversationOrdinal = 0, workspaceOrdinal = 1,
                dx = 300f, dy = 10f, thresholdPx = 110f, drawerOpen = false, consumed = false,
            ),
        )
        // 未超阈值不翻页
        assertEquals(
            ChatPageSwipeTarget.NONE,
            resolveChatPageSwipe(
                currentPage = 0, conversationOrdinal = 0, workspaceOrdinal = 1,
                dx = -110f, dy = 0f, thresholdPx = 110f, drawerOpen = false, consumed = false,
            ),
        )
    }

    @Test
    fun chatPageSwipeWorkspaceBackToConversationOnlyOnLongRightSwipe() {
        assertEquals(
            ChatPageSwipeTarget.CONVERSATION,
            resolveChatPageSwipe(
                currentPage = 1, conversationOrdinal = 0, workspaceOrdinal = 1,
                dx = 300f, dy = 10f, thresholdPx = 110f, drawerOpen = false, consumed = false,
            ),
        )
        assertEquals(
            ChatPageSwipeTarget.NONE,
            resolveChatPageSwipe(
                currentPage = 1, conversationOrdinal = 0, workspaceOrdinal = 1,
                dx = -300f, dy = 10f, thresholdPx = 110f, drawerOpen = false, consumed = false,
            ),
        )
    }

    @Test
    fun chatPageSwipeIgnoresVerticallyDominatedGesture() {
        assertEquals(
            ChatPageSwipeTarget.NONE,
            resolveChatPageSwipe(
                currentPage = 0, conversationOrdinal = 0, workspaceOrdinal = 1,
                dx = -200f, dy = 600f, thresholdPx = 110f, drawerOpen = false, consumed = false,
            ),
        )
        assertEquals(
            ChatPageSwipeTarget.NONE,
            resolveChatPageSwipe(
                currentPage = 1, conversationOrdinal = 0, workspaceOrdinal = 1,
                dx = 200f, dy = 600f, thresholdPx = 110f, drawerOpen = false, consumed = false,
            ),
        )
    }

    @Test
    fun floatingScrollToTopOnlyShowsWhenListLeftTop() {
        assertFalse(shouldShowFloatingScrollToTop(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0))
        assertFalse(shouldShowFloatingScrollToTop(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0))
        assertTrue(shouldShowFloatingScrollToTop(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 0))
        assertTrue(shouldShowFloatingScrollToTop(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 12))
    }
}
