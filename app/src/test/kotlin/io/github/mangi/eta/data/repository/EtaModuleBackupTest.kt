package io.github.mangi.eta.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 模块备份纯逻辑单测：选择集、文件单元路径映射、会话合并决策。不依赖 Android 运行时。 */
class EtaModuleBackupTest {

    @Test
    fun defaultsKeepOptionalUnitsOff() {
        val defaults = EtaModuleSelection.defaults()
        assertTrue(defaults.projectIds.isEmpty())
        assertFalse(defaults.ungrouped)
        assertTrue(defaults.providers)
        assertTrue(defaults.roleplay)
        assertTrue(defaults.memory)
        assertTrue(defaults.skills)
        assertTrue(defaults.mcp)
        assertTrue(defaults.scheduled)
        assertTrue(defaults.settings)
        assertTrue(defaults.runtime)
        assertTrue(defaults.tokenUsage)
        assertTrue(defaults.skillFiles)
        assertTrue(defaults.promptSnapshots)
        assertTrue(defaults.workflow)
        assertTrue(defaults.kb)
        assertTrue(defaults.generatedImages)
        assertTrue(defaults.attachments)
        assertTrue(defaults.chatBackgrounds)
        assertTrue(defaults.notificationHistory)
        assertTrue(defaults.browserData)
        assertTrue(defaults.uiPrefs)
        assertFalse(defaults.diagnostics)
        assertFalse(defaults.credentials)
    }

    @Test
    fun selectAllTurnsOnEveryUnitIncludingDiagnosticsAndCredentials() {
        val selected = EtaModuleSelection(projectIds = setOf("p1", "p2")).selectAll()
        assertTrue(selected.ungrouped)
        assertTrue(selected.providers)
        assertTrue(selected.roleplay)
        assertTrue(selected.memory)
        assertTrue(selected.skills)
        assertTrue(selected.mcp)
        assertTrue(selected.scheduled)
        assertTrue(selected.settings)
        assertTrue(selected.runtime)
        assertTrue(selected.tokenUsage)
        assertTrue(selected.skillFiles)
        assertTrue(selected.promptSnapshots)
        assertTrue(selected.workflow)
        assertTrue(selected.kb)
        assertTrue(selected.generatedImages)
        assertTrue(selected.attachments)
        assertTrue(selected.chatBackgrounds)
        assertTrue(selected.notificationHistory)
        assertTrue(selected.browserData)
        assertTrue(selected.uiPrefs)
        assertTrue(selected.diagnostics)
        assertTrue(selected.credentials)
        assertEquals(setOf("p1", "p2"), selected.projectIds)
    }

    @Test
    fun selectNoneClearsEveryUnit() {
        val none = EtaModuleSelection(projectIds = setOf("p1")).selectAll().selectNone()
        assertTrue(none.projectIds.isEmpty())
        assertFalse(none.ungrouped)
        assertFalse(none.providers)
        assertFalse(none.roleplay)
        assertFalse(none.memory)
        assertFalse(none.skills)
        assertFalse(none.mcp)
        assertFalse(none.scheduled)
        assertFalse(none.settings)
        assertFalse(none.runtime)
        assertFalse(none.tokenUsage)
        assertFalse(none.skillFiles)
        assertFalse(none.promptSnapshots)
        assertFalse(none.workflow)
        assertFalse(none.kb)
        assertFalse(none.generatedImages)
        assertFalse(none.attachments)
        assertFalse(none.chatBackgrounds)
        assertFalse(none.notificationHistory)
        assertFalse(none.browserData)
        assertFalse(none.uiPrefs)
        assertFalse(none.diagnostics)
        assertFalse(none.credentials)
    }

    @Test
    fun fileUnitMappingCoversExpectedSources() {
        val units = moduleFileUnits().associateBy { it.id }
        assertEquals(
            listOf("files/skills", "files/skills-disabled"),
            units.getValue("skillFiles").roots.map { it.sourceRelative },
        )
        assertEquals(
            listOf("files/prompt-snapshots"),
            units.getValue("promptSnapshots").roots.map { it.sourceRelative },
        )
        assertEquals(
            listOf("files/workflow-state", "files/workflow"),
            units.getValue("workflow").roots.map { it.sourceRelative },
        )
        assertEquals(listOf("files/kb"), units.getValue("kb").roots.map { it.sourceRelative })
        assertEquals(
            listOf("files/generated_images"),
            units.getValue("generatedImages").roots.map { it.sourceRelative },
        )
        assertEquals(
            listOf("files/agent-attachments"),
            units.getValue("attachments").roots.map { it.sourceRelative },
        )
        assertEquals(
            listOf("files/chat_backgrounds"),
            units.getValue("chatBackgrounds").roots.map { it.sourceRelative },
        )
        assertEquals(
            listOf(
                "databases/eta_notification_history.db",
                "databases/eta_notification_history.db-journal",
                "databases/eta_notification_history.db-wal",
                "databases/eta_notification_history.db-shm",
            ),
            units.getValue("notificationHistory").roots.map { it.sourceRelative },
        )
        assertEquals(
            listOf(
                "shared_prefs/eta_browser_history.xml",
                "shared_prefs/eta_browser_bookmarks.xml",
                "shared_prefs/eta_browser_shortcuts.xml",
                "shared_prefs/eta_browser_search_engine.xml",
                "shared_prefs/eta_browser_external_browser.xml",
                "shared_prefs/eta_browser_prefs.xml",
            ),
            units.getValue("browserData").roots.map { it.sourceRelative },
        )
        assertEquals(
            listOf(
                "shared_prefs/eta_chat_drafts.xml",
                "shared_prefs/eta_input_bar.xml",
                "shared_prefs/eta_model_picker_groups.xml",
                "shared_prefs/eta_agent_preferences.xml",
                "shared_prefs/eta_connectors.xml",
                "shared_prefs/eta_token_pricing.xml",
            ),
            units.getValue("uiPrefs").roots.map { it.sourceRelative },
        )
        assertEquals(
            listOf("files/logs", "files/crash_reports", "files/diagnostics", "files/backup-reports"),
            units.getValue("diagnostics").roots.map { it.sourceRelative },
        )
        assertEquals(
            listOf(
                "shared_prefs/eta_mcp_secrets.xml",
                "shared_prefs/eta_image_gen_secrets.xml",
                "shared_prefs/eta_speech_secrets.xml",
                "shared_prefs/eta_github_account.xml",
                "shared_prefs/eta_root_access.xml",
                "shared_prefs/eta_test_consent.xml",
            ),
            units.getValue("credentials").roots.map { it.sourceRelative },
        )
    }

    @Test
    fun fileUnitPathMappingRoundTrips() {
        val skillRoot = moduleFileUnitById("skillFiles")!!.roots.first { it.zipPrefix == "skills" }
        assertEquals(
            "files/skillFiles/skills/demo/SKILL.md",
            moduleFileEntryPath("skillFiles", skillRoot, "demo/SKILL.md"),
        )
        assertEquals(
            "files/skills/demo/SKILL.md",
            moduleFileTargetRelativePath("skillFiles", "skills/demo/SKILL.md"),
        )
        assertEquals(
            "files/skills-disabled/old/SKILL.md",
            moduleFileTargetRelativePath("skillFiles", "skills-disabled/old/SKILL.md"),
        )
        assertEquals(
            "databases/eta_notification_history.db",
            moduleFileTargetRelativePath("notificationHistory", "eta_notification_history.db"),
        )
        assertEquals(
            "shared_prefs/eta_chat_drafts.xml",
            moduleFileTargetRelativePath("uiPrefs", "eta_chat_drafts.xml"),
        )
        assertEquals(
            "files/logs/app.log",
            moduleFileTargetRelativePath("diagnostics", "logs/app.log"),
        )
        assertNull(moduleFileTargetRelativePath("skillFiles", "../escape/SKILL.md"))
        assertNull(moduleFileTargetRelativePath("skillFiles", "skills/../escape"))
        assertNull(moduleFileTargetRelativePath("skillFiles", "/abs/path"))
        assertNull(moduleFileTargetRelativePath("unknownUnit", "a.txt"))
        assertNull(moduleFileTargetRelativePath("uiPrefs", "eta_not_in_list.xml"))
    }

    @Test
    fun selectedFileUnitsFollowSelection() {
        val defaults = selectedModuleFileUnits(EtaModuleSelection.defaults()).map { it.id }
        assertEquals(10, defaults.size)
        assertFalse(defaults.contains("diagnostics"))
        assertFalse(defaults.contains("credentials"))
        val all = selectedModuleFileUnits(EtaModuleSelection.defaults().selectAll()).map { it.id }
        assertEquals(12, all.size)
        assertTrue(all.contains("diagnostics"))
        assertTrue(all.contains("credentials"))
        assertTrue(selectedModuleFileUnits(EtaModuleSelection.defaults().selectNone()).isEmpty())
    }

    @Test
    fun mergePlanSkipsExistingWhenNotOverwriting() {
        val plan = planConversationMerge(
            localIds = setOf("a", "b"),
            incomingIds = setOf("b", "c"),
            overwrite = false,
        )
        assertEquals(setOf("b"), plan.skippedIds)
        assertTrue(plan.replacedIds.isEmpty())
        assertEquals(setOf("c"), plan.insertedIds)
        assertEquals(setOf("c"), plan.writableIds)
    }

    @Test
    fun mergePlanReplacesExistingWhenOverwriting() {
        val plan = planConversationMerge(
            localIds = setOf("a", "b"),
            incomingIds = setOf("b", "c"),
            overwrite = true,
        )
        assertTrue(plan.skippedIds.isEmpty())
        assertEquals(setOf("b"), plan.replacedIds)
        assertEquals(setOf("c"), plan.insertedIds)
        assertEquals(setOf("b", "c"), plan.writableIds)
    }

    @Test
    fun mergePlanWithNoOverlapInsertsEverything() {
        val plan = planConversationMerge(
            localIds = emptySet(),
            incomingIds = setOf("x", "y"),
            overwrite = false,
        )
        assertTrue(plan.skippedIds.isEmpty())
        assertTrue(plan.replacedIds.isEmpty())
        assertEquals(setOf("x", "y"), plan.insertedIds)
    }
}
