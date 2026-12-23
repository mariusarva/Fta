package io.github.mangi.eta.data.repository

import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.db.ConversationEntity
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.ProjectEntity
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 按单元备份/恢复的 Robolectric 端到端往返：导出 zip → inspect → 清库 → 按单元恢复。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EtaModuleBackupRoundTripTest {
    private val context = RuntimeEnvironment.getApplication()

    private val selection = EtaModuleSelection.defaults().copy(
        projectIds = setOf("p1"),
        providers = false,
        roleplay = false,
        memory = true,
        skills = false,
        mcp = false,
        scheduled = false,
        settings = false,
        runtime = false,
        tokenUsage = false,
        promptSnapshots = false,
        workflow = false,
        kb = false,
        generatedImages = false,
        attachments = false,
        chatBackgrounds = false,
        notificationHistory = false,
        browserData = false,
        uiPrefs = false,
        diagnostics = false,
        credentials = false,
        skillFiles = true,
    )

    private val skillFile: File
        get() = File(context.dataDir, "files/skills/demo/SKILL.md")

    @Before
    fun setUp() {
        EtaDatabase.closeForTests()
        context.deleteDatabase("eta.db")
        SettingsDataStore.init(context)
        runBlocking {
            SettingsDataStore.setSelection(null, null)
            SettingsDataStore.setOfficialModelCatalogRevision(0)
        }
        ProviderRepository.init(context)
        AgentMemoryRepository.init(context)
        CharacterRepository.initialize(context)
        seed()
    }

    @Test
    fun exportSelectedAndInspectRoundTrip() = runBlocking {
        val bytes = export(selection)
        val entries = zipEntries(bytes)
        assertTrue(entries.containsKey("manifest.json"))
        assertTrue(entries.containsKey("backup.json"))
        assertTrue(entries.containsKey("files/skillFiles/skills/demo/SKILL.md"))
        assertEquals("hello", entries.getValue("files/skillFiles/skills/demo/SKILL.md").toString(Charsets.UTF_8))
        val backupJson = entries.getValue("backup.json").toString(Charsets.UTF_8)
        assertFalse(backupJson.contains("conv-p2"))
        assertFalse(backupJson.contains("msg-p2"))

        val info = EtaModuleBackup.inspect(context, ByteArrayInputStream(bytes))
        assertEquals("eta-module-backup", info.format)
        assertEquals(setOf("p1"), info.selection.projectIds)
        assertEquals(1, info.counts.projectCount)
        assertEquals(1, info.counts.conversationCount)
        assertEquals(1, info.counts.messageCount)
        assertEquals(1, info.counts.fileCount)
    }

    @Test
    fun importRestoresSelectedProjectAndFile() = runBlocking {
        val bytes = export(selection)
        wipeDatabaseAndSkillFile()
        assertFalse(skillFile.exists())

        val summary = EtaModuleBackup.importSelected(
            context,
            ByteArrayInputStream(bytes),
            selection,
            overwrite = false,
        )
        assertEquals(1, summary.projectCount)
        assertEquals(1, summary.conversationCount)
        assertEquals(1, summary.messageCount)
        assertEquals(1, summary.fileCount)

        val db = EtaDatabase.get(context)
        assertEquals(listOf("p1"), db.projectDao().projects().map { it.id })
        val conversations = db.conversationDao().conversationEntities()
        assertEquals(listOf("conv-p1"), conversations.map { it.id })
        assertEquals("p1", conversations.single().projectId)
        assertTrue(skillFile.isFile)
        assertEquals("hello", skillFile.readText())
    }

    @Test
    fun importSkipsExistingWhenNotOverwriting() = runBlocking {
        val bytes = export(selection)
        wipeDatabaseAndSkillFile()
        val first = EtaModuleBackup.importSelected(
            context,
            ByteArrayInputStream(bytes),
            selection,
            overwrite = false,
        )
        assertEquals(1, first.conversationCount)
        assertEquals(1, first.messageCount)

        val dao = EtaDatabase.get(context).conversationDao()
        val before = dao.messages().size
        val second = EtaModuleBackup.importSelected(
            context,
            ByteArrayInputStream(bytes),
            selection,
            overwrite = false,
        )
        assertEquals(0, second.conversationCount)
        assertEquals(0, second.messageCount)
        assertTrue(second.warnings.isNotEmpty())
        assertTrue(second.warnings.any { it.contains("跳过") })
        assertEquals(before, dao.messages().size)
    }

    @Test
    fun importOverwritesWhenAsked() = runBlocking {
        val bytes = export(selection)
        wipeDatabaseAndSkillFile()
        EtaModuleBackup.importSelected(
            context,
            ByteArrayInputStream(bytes),
            selection,
            overwrite = false,
        )

        val dao = EtaDatabase.get(context).conversationDao()
        dao.insertMessages(
            listOf(
                ConversationMessageEntity(
                    id = "extra-msg",
                    conversationId = "conv-p1",
                    sortIndex = 99,
                    type = "user",
                    content = "额外消息",
                ),
            ),
        )
        assertEquals(2, dao.messages().size)

        val summary = EtaModuleBackup.importSelected(
            context,
            ByteArrayInputStream(bytes),
            selection,
            overwrite = true,
        )
        assertEquals(1, summary.conversationCount)
        val messages = dao.messages()
        assertEquals(1, messages.size)
        assertEquals("msg-p1", messages.single().id)
        assertFalse(messages.any { it.id == "extra-msg" })
    }

    @Test
    fun selectAllExportCoversOptionalUnits() = runBlocking {
        val all = EtaModuleSelection(projectIds = setOf("p1")).selectAll()
        val bytes = export(all)
        val info = EtaModuleBackup.inspect(context, ByteArrayInputStream(bytes))
        assertTrue(info.selection.diagnostics)
        assertTrue(info.selection.credentials)
        assertEquals(setOf("p1"), info.selection.projectIds)
        assertTrue(info.counts.projectCount >= 1)
    }

    private fun seed() {
        val db = EtaDatabase.get(context)
        runBlocking {
            val projectDao = db.projectDao()
            projectDao.upsert(ProjectEntity(id = "p1", name = "项目一", createdAt = 1, updatedAt = 1))
            projectDao.upsert(ProjectEntity(id = "p2", name = "项目二", createdAt = 1, updatedAt = 1))
            val dao = db.conversationDao()
            dao.insertConversations(
                listOf(
                    ConversationEntity(
                        id = "conv-p1",
                        title = "会话一",
                        thinkingEnabled = false,
                        createdAt = 1,
                        updatedAt = 2,
                        projectId = "p1",
                    ),
                    ConversationEntity(
                        id = "conv-p2",
                        title = "会话二",
                        thinkingEnabled = false,
                        createdAt = 1,
                        updatedAt = 2,
                        projectId = "p2",
                    ),
                ),
            )
            dao.insertMessages(
                listOf(
                    ConversationMessageEntity(
                        id = "msg-p1",
                        conversationId = "conv-p1",
                        sortIndex = 0,
                        type = "user",
                        content = "来自项目一",
                    ),
                    ConversationMessageEntity(
                        id = "msg-p2",
                        conversationId = "conv-p2",
                        sortIndex = 0,
                        type = "user",
                        content = "来自项目二",
                    ),
                ),
            )
        }
        val file = skillFile
        file.parentFile?.mkdirs()
        file.writeText("hello")
    }

    private suspend fun export(selection: EtaModuleSelection): ByteArray {
        val output = ByteArrayOutputStream()
        EtaModuleBackup.exportSelected(context, selection, output)
        return output.toByteArray()
    }

    private suspend fun wipeDatabaseAndSkillFile() {
        val db = EtaDatabase.get(context)
        val dao = db.conversationDao()
        dao.deleteMessages()
        dao.deleteContextCheckpoints()
        dao.deleteConversations()
        dao.deleteState()
        db.projectDao().deleteAll()
        skillFile.delete()
    }

    private fun zipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val result = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) result[entry.name] = zip.readBytes()
            }
        }
        return result
    }
}
