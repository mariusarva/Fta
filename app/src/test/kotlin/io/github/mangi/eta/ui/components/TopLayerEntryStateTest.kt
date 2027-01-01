package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import org.junit.Assert.assertNotNull
import org.junit.Test

class TopLayerEntryStateTest {
    @Test
    fun contentIsHeldInSnapshotStateSoHostReadsLatestValue() {
        val entry = TopLayerEntry()
        var invoked = false
        val updated: @Composable BoxScope.() -> Unit = { invoked = true }
        entry.contentState.value = updated
        assertNotNull(entry.contentState.value)
        entry.content = updated
        org.junit.Assert.assertSame(updated, entry.content)
        org.junit.Assert.assertTrue(invoked.not())
    }
}
