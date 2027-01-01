package io.github.mangi.eta.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupMeasurementPolicyTest {
    @Test
    fun firstClickWithoutMeasurementTriggersRemeasure() {
        assertTrue(popupMeasurementNeedsRemeasure(0f, show = true))
        assertTrue(popupMeasurementNeedsRemeasure(-1f, show = true))
        assertFalse(popupMeasurementNeedsRemeasure(0f, show = false))
        assertFalse(popupMeasurementNeedsRemeasure(420f, show = true))
        assertTrue(popupMeasurementSessionChanged("session-a", "session-b"))
        assertFalse(popupMeasurementSessionChanged("session-a", "session-a"))
        assertFalse(popupMeasurementSessionChanged(null, null))
    }
}
