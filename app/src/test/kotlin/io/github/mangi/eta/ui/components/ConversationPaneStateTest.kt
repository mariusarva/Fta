package io.github.mangi.eta.ui.components

import androidx.compose.foundation.MutatePriority
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationPaneStateTest {
    @Test
    fun closingMidOpeningAnimationPreemptsAndSettlesClosed() = runBlocking {
        withTimeout(5_000) {
            val paneState = ConversationPaneState(initialOpen = false)
            paneState.updatePaneWidth(320f)
            val clock = TestFrameClock()

            // 模拟手势滑开或按钮打开动画尚未落稳，抽屉位于中途且仍在运行打开弹簧。
            val openJob = launch(clock, start = CoroutineStart.UNDISPATCHED) {
                paneState.open()
            }
            try {
                clock.send(0L)
                yield()
                clock.send(80_000_000L)
                yield()
                flushSnapshots()

                assertTrue(paneState.isOpen)
                assertTrue(paneState.isRevealed)
                assertTrue(paneState.offset in 1f..319f)

                // 动画中途点击对话调用 close()：立刻抢占并平滑收起，绝不被旧动画拉回 Open。
                val closeJob = launch(clock, start = CoroutineStart.UNDISPATCHED) {
                    paneState.close()
                }
                openJob.join()
                assertTrue(openJob.isCancelled)
                assertFalse(paneState.isOpen)

                var timeNanos = 96_000_000L
                repeat(120) {
                    if (closeJob.isCompleted) return@repeat
                    clock.send(timeNanos)
                    timeNanos += 16_000_000L
                    yield()
                }
                closeJob.join()
                flushSnapshots()

                assertFalse(paneState.isOpen)
                assertFalse(paneState.isRevealed)
                assertEquals(0f, paneState.offset, 0.5f)
            } finally {
                openJob.cancelAndJoin()
            }
        }
    }

    @Test
    fun interruptedOpeningResynchronizesClosedAndCanOpenAgain() = verifyInterruptedTransition(
        initialOpen = false,
        targetOpen = true,
    )

    @Test
    fun interruptedClosingResynchronizesOpenAndCanCloseAgain() = verifyInterruptedTransition(
        initialOpen = true,
        targetOpen = false,
    )

    @Test
    fun commandsBeforeFirstMeasurementApplyWhenWidthArrives() = runBlocking {
        val paneState = ConversationPaneState(initialOpen = false)
        assertFalse(paneState.isOpen)
        assertFalse(paneState.isRevealed)

        paneState.open()
        assertTrue(paneState.isOpen)
        assertTrue(paneState.isRevealed)

        paneState.updatePaneWidth(300f)
        assertTrue(paneState.isOpen)
        assertTrue(paneState.isRevealed)
        assertEquals(300f, paneState.offset, 0.5f)

        paneState.snapTo(false)
        assertFalse(paneState.isOpen)
        assertFalse(paneState.isRevealed)
        assertEquals(0f, paneState.offset, 0.5f)
    }

}
