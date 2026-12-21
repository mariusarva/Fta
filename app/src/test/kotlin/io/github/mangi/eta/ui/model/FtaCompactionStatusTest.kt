package io.github.mangi.eta.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 纯 JVM 门禁：上下文压缩终态判定（移植自 Mangi-11/Eta 531c4d6b 的 CompactionStatus）。
 */
class FtaCompactionStatusTest {
    @Test
    fun runningWinsOverEverything() {
        assertEquals(
            CompactionStatus.Running,
            resolveCompactionStatus(
                running = true,
                outcome = CompactionOutcome.Failed,
                detail = "上下文压缩失败",
            ),
        )
    }

    @Test
    fun explicitOutcomeBeatsLegacyDetailText() {
        assertEquals(
            CompactionStatus.Succeeded,
            resolveCompactionStatus(
                running = false,
                outcome = CompactionOutcome.Succeeded,
                detail = "上下文压缩失败",
            ),
        )
        assertEquals(
            CompactionStatus.Failed,
            resolveCompactionStatus(
                running = false,
                outcome = CompactionOutcome.Failed,
                archiveId = "fold-3",
                detail = "上下文已压缩",
            ),
        )
    }

    @Test
    fun legacyFailureTextWithoutOutcomeIsFailed() {
        for (detail in listOf(
            "上下文压缩失败",
            "上下文压缩已中断",
            "上下文压缩已停止",
            "Context compaction failed",
            "Context compaction interrupted",
        )) {
            assertEquals(
                "detail=$detail",
                CompactionStatus.Failed,
                resolveCompactionStatus(running = false, outcome = null, detail = detail),
            )
        }
    }

    @Test
    fun structuredSuccessEvidenceIsSucceeded() {
        assertEquals(
            CompactionStatus.Succeeded,
            resolveCompactionStatus(running = false, outcome = null, archiveId = "fold-2"),
        )
        assertEquals(
            CompactionStatus.Succeeded,
            resolveCompactionStatus(
                running = false,
                outcome = null,
                summaryText = "### 当前目标\n- 继续构建",
            ),
        )
        assertEquals(
            CompactionStatus.Succeeded,
            resolveCompactionStatus(running = false, outcome = null, coveredUserTurns = 4),
        )
        assertEquals(
            CompactionStatus.Succeeded,
            resolveCompactionStatus(running = false, outcome = null, contextTokens = 18_000),
        )
    }

    @Test
    fun emptyDetailOrLegacySuccessTextIsSucceeded() {
        assertEquals(
            CompactionStatus.Succeeded,
            resolveCompactionStatus(running = false, outcome = null, detail = ""),
        )
        assertEquals(
            CompactionStatus.Succeeded,
            resolveCompactionStatus(running = false, outcome = null, detail = "上下文已压缩"),
        )
        assertEquals(
            CompactionStatus.Succeeded,
            resolveCompactionStatus(running = false, outcome = null, detail = "Context compacted"),
        )
    }

    @Test
    fun unknownDetailTextFallsBackToFailed() {
        assertEquals(
            CompactionStatus.Failed,
            resolveCompactionStatus(running = false, outcome = null, detail = "网络连接中断"),
        )
    }

    @Test
    fun wireValueRoundTripAndUnknown() {
        assertEquals(CompactionOutcome.Succeeded, CompactionOutcome.fromWireValue("succeeded"))
        assertEquals(CompactionOutcome.Failed, CompactionOutcome.fromWireValue("failed"))
        assertNull(CompactionOutcome.fromWireValue("unknown"))
        assertNull(CompactionOutcome.fromWireValue(null))
    }

    @Test
    fun systemNoticeMessageExposesCompactionStatus() {
        val notice = SystemNoticeMessageUi(
            id = "n1",
            code = SystemNoticeCode.ContextCompaction,
            detail = "上下文压缩失败",
            compactionOutcome = CompactionOutcome.Failed,
        )
        assertEquals(CompactionStatus.Failed, notice.compactionStatus())

        val legacy = SystemNoticeMessageUi(
            id = "n2",
            code = SystemNoticeCode.ContextCompaction,
            detail = null,
            archiveId = "fold-9",
        )
        assertEquals(CompactionStatus.Succeeded, legacy.compactionStatus())
    }
}
