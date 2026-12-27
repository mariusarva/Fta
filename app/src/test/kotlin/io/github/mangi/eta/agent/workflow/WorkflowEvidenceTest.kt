package io.github.mangi.eta.agent.workflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `WorkflowEvidence` 回执系统单测：按 scope 分桶，纯 JVM。 */
class WorkflowEvidenceTest {

    private fun scope(tag: String) = "test-$tag-${System.nanoTime()}"

    private fun sequenceOf(label: String): Int = label.removePrefix("e").toInt()

    @Test
    fun labelsIncrementWithinScope() {
        val scope = scope("increment")
        val first = WorkflowEvidence.record(scope, "call-1", "第一份回执", "shell", "{\"cmd\":\"ls\"}", "s1")
        val second = WorkflowEvidence.record(scope, "call-2", "第二份回执", "shell", "{\"cmd\":\"pwd\"}", "s2")
        assertNotNull(first)
        assertNotNull(second)
        assertTrue(first!!.label.startsWith("e"))
        assertEquals(sequenceOf(first.label) + 1, sequenceOf(second!!.label))
        assertEquals(first.label, WorkflowEvidence.label(scope, "call-1"))
        assertEquals(second.label, WorkflowEvidence.label(scope, "call-2"))
        WorkflowEvidence.clear(scope)
    }

    @Test
    fun sameCallIdDoesNotRecordTwice() {
        val scope = scope("dedupe")
        val first = WorkflowEvidence.record(scope, "call-1", "回执原文", "shell", "args", "s1")
        val again = WorkflowEvidence.record(scope, "call-1", "回执原文", "shell", "args", "s1")
        assertEquals(first!!.label, again!!.label)
        assertEquals(first.signature, again.signature)
        // 未记录 / 空 callId 返回 null
        assertNull(WorkflowEvidence.record(scope, "", "x", "shell", "args", "s1"))
        assertNull(WorkflowEvidence.label(scope, "missing"))
        WorkflowEvidence.clear(scope)
    }

    @Test
    fun referenceMatchesByLabelItemOrBlankId() {
        val scope = scope("reference")
        val receipt = WorkflowEvidence.record(scope, "call-1", "回执原文", "shell", "args", "s1")!!
        // 按 label 命中
        assertEquals("回执原文", WorkflowEvidence.reference(scope, receipt.label, "s1"))
        // 按回执原文命中
        assertEquals("回执原文", WorkflowEvidence.reference(scope, "回执原文", "s1"))
        // id 空：取该 step 最后一条
        val second = WorkflowEvidence.record(scope, "call-2", "第二份回执", "shell", "args2", "s1")!!
        assertEquals("第二份回执", WorkflowEvidence.reference(scope, "", "s1"))
        // 未命中：别的 step / 别的 id
        assertNull(WorkflowEvidence.reference(scope, receipt.label, "s2"))
        assertNull(WorkflowEvidence.reference(scope, "e999999", "s1"))
        assertNull(WorkflowEvidence.reference(scope(second.label), receipt.label, "s1"))
        WorkflowEvidence.clear(scope)
    }

    @Test
    fun forgetDropsReceiptsOfStepOnly() {
        val scope = scope("forget")
        WorkflowEvidence.record(scope, "call-1", "步骤一回执", "shell", "args", "s1")
        WorkflowEvidence.record(scope, "call-2", "步骤二回执", "shell", "args", "s2")
        WorkflowEvidence.forget(scope, "s1")
        assertNull(WorkflowEvidence.reference(scope, "", "s1"))
        assertEquals("步骤二回执", WorkflowEvidence.reference(scope, "", "s2"))
        WorkflowEvidence.clear(scope)
    }

    @Test
    fun nudgeFiresOncePerNewReceipt() {
        val scope = scope("nudge")
        assertFalse(WorkflowEvidence.nudge(scope))
        WorkflowEvidence.record(scope, "call-1", "回执原文", "shell", "args", "s1")
        assertTrue(WorkflowEvidence.nudge(scope))
        assertFalse(WorkflowEvidence.nudge(scope))
        WorkflowEvidence.record(scope, "call-2", "第二份回执", "shell", "args2", "s1")
        assertTrue(WorkflowEvidence.nudge(scope))
        WorkflowEvidence.clear(scope)
    }
}
