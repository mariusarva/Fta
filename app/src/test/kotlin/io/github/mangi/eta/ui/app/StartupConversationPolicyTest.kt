package io.github.mangi.eta.ui.app

import android.content.Context
import android.os.Bundle
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.model.StartupConversationMode
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS")
class StartupConversationPolicyTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        Prefs.initLocal(context)
        Prefs.localAgentPreferences()?.edit()?.clear()?.commit()
    }

    @Test
    fun legacyStartInNewChatBooleanMapsToStartupMode() {
        Prefs.localAgentPreferences()
            ?.edit()?.putBoolean(Prefs.Keys.AGENT_START_IN_NEW_CHAT, true)?.commit()
        assertEquals(StartupConversationMode.NEW_CONVERSATION, Prefs.startupConversationMode())
        Prefs.localAgentPreferences()
            ?.edit()?.putBoolean(Prefs.Keys.AGENT_START_IN_NEW_CHAT, false)?.commit()
        assertEquals(StartupConversationMode.RESUME_LAST, Prefs.startupConversationMode())
    }

    @Test
    fun startupModePersistsAndSyncsLegacySwitch() {
        Prefs.setStartupConversationMode(StartupConversationMode.RESUME_LAST)
        assertEquals(StartupConversationMode.RESUME_LAST, Prefs.startupConversationMode())
        assertEquals(false, Prefs.isEnabled(Prefs.Keys.AGENT_START_IN_NEW_CHAT))
        Prefs.setStartupConversationMode(StartupConversationMode.NEW_CONVERSATION)
        assertEquals(StartupConversationMode.NEW_CONVERSATION, Prefs.startupConversationMode())
        assertEquals(true, Prefs.isEnabled(Prefs.Keys.AGENT_START_IN_NEW_CHAT))
    }

    @Test
    fun coldStartFollowsStartupMode() {
        assertEquals(
            AgentConversationStore.InitialSelection.Blank,
            resolveStartupConversationSelection(null, StartupConversationMode.NEW_CONVERSATION),
        )
        assertEquals(
            AgentConversationStore.InitialSelection.Persisted,
            resolveStartupConversationSelection(null, StartupConversationMode.RESUME_LAST),
        )
    }

    @Test
    fun processDeathRestorationPreservesActiveConversationOrBlankDraft() {
        val activeSession = Bundle().apply {
            putString(AgentAppViewModel.KEY_SELECTED_CONVERSATION_ID, "conv-active")
        }
        assertEquals(
            AgentConversationStore.InitialSelection.Specific("conv-active"),
            resolveStartupConversationSelection(activeSession, StartupConversationMode.NEW_CONVERSATION),
        )
        assertEquals(
            AgentConversationStore.InitialSelection.Specific("conv-active"),
            resolveStartupConversationSelection(activeSession, StartupConversationMode.RESUME_LAST),
        )
        val blankSession = Bundle().apply {
            putString(AgentAppViewModel.KEY_SELECTED_CONVERSATION_ID, null)
        }
        assertEquals(
            AgentConversationStore.InitialSelection.Blank,
            resolveStartupConversationSelection(blankSession, StartupConversationMode.RESUME_LAST),
        )
    }

    @Test
    fun startupModeFromPersistedValueFallsBackToNewConversation() {
        assertEquals(
            StartupConversationMode.NEW_CONVERSATION,
            StartupConversationMode.fromPersistedValue(null),
        )
        assertEquals(
            StartupConversationMode.RESUME_LAST,
            StartupConversationMode.fromPersistedValue("resume_last"),
        )
        assertEquals(
            StartupConversationMode.NEW_CONVERSATION,
            StartupConversationMode.fromPersistedValue("unknown"),
        )
    }
}
