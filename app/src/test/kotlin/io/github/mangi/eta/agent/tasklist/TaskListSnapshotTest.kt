package io.github.mangi.eta.agent.tasklist

import io.github.mangi.eta.agent.tool.AgentTaskItem
import io.github.mangi.eta.agent.tool.AgentTaskStatus
import io.github.mangi.eta.agent.tool.toSnapshotItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 归档快照（`ToolResult.command` 载荷）编解码单测：纯 kotlinx.serialization，不依赖 Android Context。
 */
class TaskListSnapshotTest {

    // ---- fromArgumentsJson 五键兼容 ----

    @Test
    fun fromArgumentsJsonAcceptsAllFiveStepKeys() {
        listOf("items", "steps", "tasks", "todos", "subtasks").forEach { key ->
            val raw = """{"title":"清单标题","$key":[{"id":"a","title":"甲","status":"pending"}]}"""
            val snapshot = TaskListSnapshot.fromArgumentsJson(raw)
            assertNotNull("key=$key 应能解析", snapshot)
            val parsed = snapshot!!
            assertEquals("清单标题", parsed.title)
            assertEquals(1, parsed.totalCount)
            assertEquals("a", parsed.items.single().id)
            assertEquals("甲", parsed.items.single().title)
        }
    }

    // ---- 24 条截断 ----

    @Test
    fun fromArgumentsJsonTruncatesToTwentyFourItems() {
        val items = (1..30).joinToString(",") { index ->
            """{"id":"s$index","title":"步骤 $index","status":"pending"}"""
        }
        val snapshot = TaskListSnapshot.fromArgumentsJson("""{"items":[$items]}""")
        assertNotNull(snapshot)
        val parsed = snapshot!!
        assertEquals(24, parsed.totalCount)
        assertEquals("s24", parsed.items.last().id)
    }

    // ---- 4 态映射 ----

    @Test
    fun fromArgumentsJsonMapsFourStatuses() {
        val raw = """{"items":[""" +
            """{"id":"a","title":"进行中","status":"in_progress"},""" +
            """{"id":"b","title":"完成","status":"completed"},""" +
            """{"id":"c","title":"受阻","status":"blocked"},""" +
            """{"id":"d","title":"失败","status":"failed"},""" +
            """{"id":"e","title":"未知","status":"weird"}""" +
            """]}"""
        val snapshot = TaskListSnapshot.fromArgumentsJson(raw)!!
        assertEquals(
            listOf(
                TaskListItemStatus.IN_PROGRESS,
                TaskListItemStatus.COMPLETED,
                TaskListItemStatus.FAILED,
                TaskListItemStatus.FAILED,
                TaskListItemStatus.PENDING,
            ),
            snapshot.items.map { it.status },
        )
    }

    // ---- 4 态 → 归档快照（BLOCKED 落 FAILED）----

    @Test
    fun blockedTaskMapsToFailedSnapshotStatus() {
        val item = AgentTaskItem("a", "甲", AgentTaskStatus.BLOCKED, note = "等权限")
        val snapshotItem = item.toSnapshotItem()
        assertEquals(TaskListItemStatus.FAILED, snapshotItem.status)
        assertEquals("等权限", snapshotItem.detail)
        assertEquals(TaskListItemStatus.COMPLETED, AgentTaskItem("b", "乙", AgentTaskStatus.COMPLETED).toSnapshotItem().status)
        assertEquals(TaskListItemStatus.IN_PROGRESS, AgentTaskItem("c", "丙", AgentTaskStatus.IN_PROGRESS).toSnapshotItem().status)
        assertEquals(TaskListItemStatus.PENDING, AgentTaskItem("d", "丁", AgentTaskStatus.PENDING).toSnapshotItem().status)
    }

    // ---- encode / decode 往返 ----

    @Test
    fun encodeDecodeRoundTripKeepsTitleItemsAndDetail() {
        val snapshot = TaskListSnapshot(
            title = "发布检查",
            items = listOf(
                TaskListItemSnapshot("s1", "构建", TaskListItemStatus.COMPLETED, "通过"),
                TaskListItemSnapshot("s2", "巡检", TaskListItemStatus.FAILED, "受阻"),
            ),
        )
        val decoded = TaskListSnapshot.decode(snapshot.encode())
        assertNotNull(decoded)
        val restored = decoded!!
        assertEquals("发布检查", restored.title)
        assertEquals(2, restored.totalCount)
        assertEquals(1, restored.completedCount)
        assertEquals(1, restored.failedCount)
        assertEquals("受阻", restored.items[1].detail)
        // 空清单快照不还原成归档行
        assertNull(TaskListSnapshot.decode(TaskListSnapshot(title = "空").encode()))
    }

    // ---- Nexo 字段：evidence_ref 兼容与旧快照解码 ----

    @Test
    fun snapshotItemCarriesEvidenceRefAndDecodesLegacyJson() {
        val item = AgentTaskItem("s1", "构建", AgentTaskStatus.COMPLETED, note = "通过", evidenceRef = "e5")
        val snapshotItem = item.toSnapshotItem()
        assertEquals("e5", snapshotItem.evidenceRef)

        val snapshot = TaskListSnapshot(title = "发布", items = listOf(snapshotItem))
        val restored = TaskListSnapshot.decode(snapshot.encode())!!
        assertEquals("e5", restored.items.single().evidenceRef)
        assertEquals("通过", restored.items.single().detail)

        // 旧快照（无 evidenceRef 字段）仍能解码
        val legacy = """{"version":1,"title":"旧","items":[{"id":"s1","title":"甲","status":"COMPLETED","detail":"完成"}]}"""
        val decoded = TaskListSnapshot.decode(legacy)!!
        assertEquals("旧", decoded.title)
        assertEquals("s1", decoded.items.single().id)
        assertNull(decoded.items.single().evidenceRef)
    }

    @Test
    fun fromArgumentsJsonReadsEvidenceRefAndNexoStatusNames() {
        val raw = """{"title":"Nexo","steps":[{"id":"s1","title":"甲","status":"running","detail":"跑着","evidence_ref":"e2"}]}"""
        val snapshot = TaskListSnapshot.fromArgumentsJson(raw)!!
        val item = snapshot.items.single()
        assertEquals(TaskListItemStatus.IN_PROGRESS, item.status)
        assertEquals("跑着", item.detail)
        assertEquals("e2", item.evidenceRef)
    }
}
