package io.github.mangi.eta.agent.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayCapsuleLayoutPolicyTest {

    @Test
    fun defaultPositionCentersHorizontallyBelowTopInset() {
        val pos = OverlayCapsuleLayoutPolicy.defaultPosition(
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            topInsetPx = 100,
            bottomInsetPx = 80,
            windowWidthPx = 600,
        )
        assertEquals(240, pos.xPx)
        assertEquals(100, pos.yPx)
        assertEquals(OverlayDockEdge.NONE, pos.dockEdge)
    }

    @Test
    fun settleSnapsToLeftOrRightEdgeWhenDraggedPastThreshold() {
        val left = OverlayCapsuleLayoutPolicy.settlePosition(
            rawXPx = -90,
            rawYPx = 500,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            topInsetPx = 100,
            bottomInsetPx = 80,
            windowWidthPx = 600,
            collapsedHeightPx = 160,
            dockWindowWidthPx = 100,
            dockHeightPx = 140,
            dockTriggerPx = 60,
        )
        assertEquals(OverlayDockEdge.LEFT, left.dockEdge)
        assertEquals(0, left.xPx)

        val right = OverlayCapsuleLayoutPolicy.settlePosition(
            rawXPx = 560, // 560 + 600 - 1080 = 80 >= 60
            rawYPx = 500,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            topInsetPx = 100,
            bottomInsetPx = 80,
            windowWidthPx = 600,
            collapsedHeightPx = 160,
            dockWindowWidthPx = 100,
            dockHeightPx = 140,
            dockTriggerPx = 60,
        )
        assertEquals(OverlayDockEdge.RIGHT, right.dockEdge)
        assertEquals(980, right.xPx)
    }

    @Test
    fun undockRestoresFullWindowInsideScreen() {
        val dockedRight = OverlayCapsulePosition(xPx = 980, yPx = 700, dockEdge = OverlayDockEdge.RIGHT)
        val restored = OverlayCapsuleLayoutPolicy.undockPosition(
            dockedPosition = dockedRight,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            topInsetPx = 100,
            bottomInsetPx = 80,
            windowWidthPx = 600,
            collapsedHeightPx = 160,
            edgeMarginPx = 16,
        )
        assertEquals(OverlayDockEdge.NONE, restored.dockEdge)
        assertEquals(464, restored.xPx)
        assertEquals(700, restored.yPx)
    }

    @Test
    fun expansionDirectionSwitchesUpwardNearBottomAndKeepsBoundsSafe() {
        assertFalse(
            OverlayCapsuleLayoutPolicy.shouldExpandUpward(
                anchorYPx = 120,
                collapsedHeightPx = 160,
                expandedHeightPx = 900,
                screenHeightPx = 2400,
                bottomInsetPx = 80,
            )
        )
        assertTrue(
            OverlayCapsuleLayoutPolicy.shouldExpandUpward(
                anchorYPx = 1800,
                collapsedHeightPx = 160,
                expandedHeightPx = 900,
                screenHeightPx = 2400,
                bottomInsetPx = 80,
            )
        )
        val topY = OverlayCapsuleLayoutPolicy.expandedWindowTopY(
            anchorYPx = 2000,
            collapsedHeightPx = 160,
            expandedHeightPx = 900,
            screenHeightPx = 2400,
            topInsetPx = 100,
            bottomInsetPx = 80,
            expandUpward = true,
        )
        assertEquals(1260, topY)
        assertTrue(topY >= 100)
        assertTrue(topY + 900 <= 2400 - 80)
    }

    @Test
    fun normalizedRoundTripPreservesRelativePositionAcrossSizes() {
        val original = OverlayCapsulePosition(xPx = 240, yPx = 1200, dockEdge = OverlayDockEdge.NONE)
        val norm = OverlayCapsuleLayoutPolicy.toNormalized(
            position = original,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            topInsetPx = 100,
            bottomInsetPx = 80,
            windowWidthPx = 600,
            collapsedHeightPx = 160,
        )
        assertEquals(0.5f, norm.xFraction, 0.01f)
        val landscape = OverlayCapsuleLayoutPolicy.fromNormalized(
            normalized = norm,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            topInsetPx = 40,
            bottomInsetPx = 40,
            windowWidthPx = 600,
            collapsedHeightPx = 160,
            dockWindowWidthPx = 100,
            dockHeightPx = 140,
        )
        assertEquals(900, landscape.xPx)
        assertEquals(OverlayDockEdge.NONE, landscape.dockEdge)
    }

    @Test
    fun coverAlphasClampEachFactorBeforeMultiplying() {
        val top = resolveCoverAlphas(miniProgress = 0f, peekProgress = 0f, expandProgress = 0f)
        assertEquals(1f, top.capsule, 0.001f)
        assertEquals(0f, top.mini, 0.001f)
        assertEquals(0f, top.peek, 0.001f)

        val draggingIntoPeek = resolveCoverAlphas(miniProgress = 1f, peekProgress = 0.85f, expandProgress = 0f)
        assertEquals(0f, draggingIntoPeek.capsule, 0.001f)
        assertEquals(0f, draggingIntoPeek.mini, 0.001f)
        assertTrue(draggingIntoPeek.peek > 0.7f)

        val crossExtreme = resolveCoverAlphas(miniProgress = 0f, peekProgress = 1f, expandProgress = 0f)
        assertEquals(0f, crossExtreme.capsule, 0.001f)
        assertEquals(0f, crossExtreme.mini, 0.001f)
        assertEquals(1f, crossExtreme.peek, 0.001f)

        val expanded = resolveCoverAlphas(miniProgress = 1f, peekProgress = 1f, expandProgress = 1f)
        assertEquals(0f, expanded.capsule, 0.001f)
        assertEquals(0f, expanded.mini, 0.001f)
        assertEquals(0f, expanded.peek, 0.001f)

        // 超出 [0,1] 的观测进度必须被截断，不得负负得正
        val overflowed = resolveCoverAlphas(miniProgress = 3f, peekProgress = 3f, expandProgress = 0f)
        assertEquals(0f, overflowed.capsule, 0.001f)
        assertEquals(0f, overflowed.mini, 0.001f)
    }
}
