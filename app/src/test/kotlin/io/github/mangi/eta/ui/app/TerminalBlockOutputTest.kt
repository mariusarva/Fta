package io.github.mangi.eta.ui.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalBlockOutputTest {
    private fun block(output: String = "") = TerminalBlockUi(id = 1L, output = output)

    @Test
    fun appendUnderLimitKeepsAllAndAdvancesRevision() {
        val next = appendTerminalBlockOutput(block("abc"), "def", maxChars = 10)
        assertEquals("abcdef", next.output)
        assertEquals(1L, next.revision)
        assertFalse(next.truncated)
    }

    @Test
    fun appendOverLimitKeepsTailAndMarksTruncated() {
        val next = appendTerminalBlockOutput(block("0123456789"), "abcdefghij", maxChars = 10)
        assertEquals(10, next.output.length)
        assertTrue(next.output.endsWith("abcdefghij"))
        assertTrue(next.truncated)
        assertEquals(1L, next.revision)
        val again = appendTerminalBlockOutput(next, "K", maxChars = 10)
        assertEquals(2L, again.revision)
        assertTrue(again.output.endsWith("K"))
    }

    @Test
    fun appendAlignsToNewlineBoundaryWhenClose() {
        val head = "x".repeat(50) + "\n" + "y".repeat(45)
        val next = appendTerminalBlockOutput(block(head), "y".repeat(5), maxChars = 95)
        assertEquals("y".repeat(50), next.output)
        assertTrue(next.truncated)
    }

    @Test
    fun appendDoesNotStartInsideAnsiCsiSequence() {
        val prefix = "a".repeat(10)
        val ansi = "\u001B[31m"
        val text = prefix + ansi + "hello"
        val next = appendTerminalBlockOutput(block(text), "", maxChars = 10)
        assertEquals(text, next.output)
        val cut = appendTerminalBlockOutput(block(text), "!", maxChars = 10)
        assertFalse(cut.output.startsWith("["))
        assertFalse(cut.output.startsWith("31m"))
        assertTrue(cut.output.endsWith("!"))
    }
}
