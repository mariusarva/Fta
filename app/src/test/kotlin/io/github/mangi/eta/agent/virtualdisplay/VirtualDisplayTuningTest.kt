package io.github.mangi.eta.agent.virtualdisplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualDisplayTuningTest {
    @Test
    fun resolutionAndRefreshPresetsResolveAndClamp() {
        val main = VirtualDisplayTuning.resolve(1260, 2800, 480, VirtualDisplayTuning.RESOLUTION_MAIN, VirtualDisplayTuning.REFRESH_MAIN, 120f)
        assertEquals(1260, main.width)
        assertEquals(2800, main.height)
        assertEquals(480, main.densityDpi)
        assertEquals(120f, main.requestedRefreshRateHz)

        val fhd = VirtualDisplayTuning.resolve(1260, 2800, 480, VirtualDisplayTuning.RESOLUTION_1080P, VirtualDisplayTuning.REFRESH_60)
        assertEquals(1080, fhd.width)
        assertEquals(2400, fhd.height)
        assertEquals(60f, fhd.requestedRefreshRateHz)

        val hd = VirtualDisplayTuning.resolve(1260, 2800, 480, VirtualDisplayTuning.RESOLUTION_720P, VirtualDisplayTuning.REFRESH_30)
        assertEquals(720, hd.width)
        assertEquals(1600, hd.height)
        assertEquals(30f, hd.requestedRefreshRateHz)

        assertEquals(480, VirtualDisplayTuning.clampWidth(100))
        assertEquals(1440, VirtualDisplayTuning.clampWidth(4000))
        assertEquals(800, VirtualDisplayTuning.clampHeight(100))
        assertEquals(3200, VirtualDisplayTuning.clampHeight(9000))
        assertEquals(160, VirtualDisplayTuning.clampDpi(80))
        assertEquals(640, VirtualDisplayTuning.clampDpi(900))
    }

    @Test
    fun previewTargetsScaleByPresetAndKeepAspectRatio() {
        assertEquals(1080, VirtualDisplayTuning.previewTargetHeight(true, VirtualDisplayTuning.PREVIEW_BALANCED))
        assertEquals(480, VirtualDisplayTuning.previewTargetHeight(false, VirtualDisplayTuning.PREVIEW_BALANCED))
        assertEquals(720, VirtualDisplayTuning.previewTargetHeight(false, VirtualDisplayTuning.PREVIEW_HIGH))
        assertEquals(360, VirtualDisplayTuning.previewTargetHeight(false, VirtualDisplayTuning.PREVIEW_SAVER))
        assertTrue(
            VirtualDisplayTuning.previewIntervalMs(false, VirtualDisplayTuning.PREVIEW_SAVER) >
                VirtualDisplayTuning.previewIntervalMs(false, VirtualDisplayTuning.PREVIEW_HIGH),
        )
        val (w, h) = VirtualDisplayTuning.previewTargetSize(1080, 2400, 480)
        assertEquals(216, w)
        assertEquals(480, h)
        assertEquals(1080 to 2400, VirtualDisplayTuning.previewTargetSize(1080, 2400, 1080))
        assertEquals(VirtualDisplayTuning.RESOLUTION_MAIN, VirtualDisplayTuning.cycleResolution(VirtualDisplayTuning.RESOLUTION_720P))
        assertEquals(VirtualDisplayTuning.REFRESH_MAIN, VirtualDisplayTuning.cycleRefresh(VirtualDisplayTuning.REFRESH_30))
        assertEquals(VirtualDisplayTuning.PREVIEW_BALANCED, VirtualDisplayTuning.cyclePreview(VirtualDisplayTuning.PREVIEW_SAVER))
    }
}
