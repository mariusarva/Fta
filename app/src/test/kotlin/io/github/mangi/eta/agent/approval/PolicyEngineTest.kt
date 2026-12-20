package io.github.mangi.eta.agent.approval

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyEngineTest {

    @Test
    fun fullAccessAllowsWrites() {
        val verdict = PolicyEngine.evaluate("write_file", "{}", AgentPermissionMode.FULL_ACCESS)
        assertEquals(PolicyVerdict.Allow, verdict)
    }

    @Test
    fun smartApprovalAllowsReadsAndAsksForWrites() {
        assertEquals(
            PolicyVerdict.Allow,
            PolicyEngine.evaluate("observe_screen", "{}", AgentPermissionMode.SMART_APPROVAL),
        )
        assertEquals(
            PolicyVerdict.Allow,
            PolicyEngine.evaluate("read_file", "{}", AgentPermissionMode.SMART_APPROVAL),
        )
        assertTrue(
            PolicyEngine.evaluate("write_file", "{}", AgentPermissionMode.SMART_APPROVAL)
                is PolicyVerdict.AskUser,
        )
    }

    @Test
    fun manualApprovalAsksEvenForPersonalReads() {
        assertTrue(
            PolicyEngine.evaluate("read_file", "{}", AgentPermissionMode.MANUAL_APPROVAL)
                is PolicyVerdict.AskUser,
        )
        assertEquals(
            PolicyVerdict.Allow,
            PolicyEngine.evaluate("observe_screen", "{}", AgentPermissionMode.MANUAL_APPROVAL),
        )
    }

    @Test
    fun hardRedLineDeniesInEveryMode() {
        val command = """{"command":"rm -rf /"}"""
        AgentPermissionMode.entries.forEach { mode ->
            val verdict = PolicyEngine.evaluate("terminal", command, mode)
            assertTrue("mode=$mode", verdict is PolicyVerdict.Deny)
        }
    }

    @Test
    fun credentialToolsAreTreatedAsCredentialRisk() {
        val assessment = ApprovalRules.assess("wifi_credentials", "{}")
        assertEquals(ApprovalRisk.CREDENTIAL, assessment.risk)
    }

    @Test
    fun unknownToolFallsBackToWriteRisk() {
        val assessment = ApprovalRules.assess("some_future_tool", "{}")
        assertEquals(ApprovalRisk.SENSITIVE_WRITE, assessment.risk)
    }

    @Test
    fun smartApprovalAllowsShellButStillAsksForWrites() {
        // 实测发现：智能审批下每次 terminal 都弹窗会让日常使用不可用，
        // 危险命令由硬红线兜底，因此 shell 直接放行。
        assertEquals(
            PolicyVerdict.Allow,
            PolicyEngine.evaluate("terminal", """{"command":"ls"}""", AgentPermissionMode.SMART_APPROVAL),
        )
        assertTrue(
            PolicyEngine.evaluate("edit_file", "{}", AgentPermissionMode.SMART_APPROVAL)
                is PolicyVerdict.AskUser,
        )
    }

    @Test
    fun manualApprovalStillAsksForShell() {
        assertTrue(
            PolicyEngine.evaluate("terminal", """{"command":"ls"}""", AgentPermissionMode.MANUAL_APPROVAL)
                is PolicyVerdict.AskUser,
        )
    }

    @Test
    fun redLineDoesNotFlagNormalWorkspaceCleanup() {
        // 回归：旧实现用 contains("rm -rf /")，把 rm -rf /workspace/临时/x 一起拦了。
        val assorted = listOf(
            """{"command":"rm -rf /workspace/临时/f27"}""",
            """{"command":"rm -f /storage/emulated/0/Download/x.apk"}""",
            """{"command":"rm -rf /data/local/tmp/eta/cache"}""",
            """{"command":"dd if=/dev/zero of=/dev/null bs=1M count=1"}""",
        )
        assorted.forEach { args ->
            val verdict = PolicyEngine.evaluate("terminal", args, AgentPermissionMode.FULL_ACCESS)
            assertEquals("args=$args", PolicyVerdict.Allow, verdict)
        }
    }

    @Test
    fun redLineStillCatchesRealDanger() {
        val dangerous = listOf(
            """{"command":"rm -rf /"}""",
            """{"command":"rm -rf /*"}""",
            """{"command":"cd / && rm -rf /"}""",
            """{"command":"mkfs.ext4 /dev/block/sda1"}""",
            """{"command":"dd if=/dev/zero of=/dev/block/sda"}""",
            """{"command":"pm uninstall io.github.mangi.eta"}""",
        )
        dangerous.forEach { args ->
            val verdict = PolicyEngine.evaluate("terminal", args, AgentPermissionMode.FULL_ACCESS)
            assertTrue("args=$args", verdict is PolicyVerdict.Deny)
        }
    }

    @Test
    fun argumentsSummaryIsTruncated() {
        val long = "{\"command\":\"" + "a".repeat(400) + "\"}"
        val summary = PolicyEngine.summarizeArguments("terminal", long)
        assertTrue(summary.length <= 201)
        assertTrue(summary.endsWith("…"))
    }
}
