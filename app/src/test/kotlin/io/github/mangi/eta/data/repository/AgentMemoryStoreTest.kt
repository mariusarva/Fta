package io.github.mangi.eta.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentMemoryStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun utf8LimitIsMeasuredInBytesAndFailedWritePreservesOldFile() {
        val store = store()
        val original = store.replaceAll("# 核心记忆\n安全内容")

        assertEquals("# 核心记忆\n安全内容".toByteArray().size, original.byteSize)
        assertThrows(AgentMemoryException::class.java) {
            store.replaceAll("# 核心记忆\n" + "a".repeat(AgentMemoryStore.MAX_FILE_BYTES + 1))
        }

        assertEquals(original, store.snapshot())
        assertThrows(AgentMemoryException::class.java) {
            store.replaceAll("# 核心记忆\n" + "a".repeat(AgentMemoryStore.MAX_FILE_BYTES))
        }
    }

    @Test
    fun supportsPagingCaseInsensitiveSearchAndLineMetadata() {
        val store = store()
        store.replaceAll("# 核心记忆\n喜欢 Kotlin\n## 项目\nEta Agent\n其他")

        val page = store.read(startLine = 3, maxChars = 20)
        assertEquals(3, page.startLine)
        assertTrue(page.content.startsWith("3: ## 项目"))
        assertTrue(page.hasMore)

        val search = store.read(query = "eta agent", maxChars = 200)
        assertEquals(1, search.matchedLines)
        assertTrue(search.content.contains("4: Fta Agent"))
        assertTrue(search.content.contains("3: ## 项目"))
        assertTrue(search.content.contains("5: 其他"))
        assertFalse(search.hasMore)
    }

    @Test
    fun mutationsAreAtomicRevisionCheckedAndCanDeleteOrClear() {
        val store = store()
        val initial = store.replaceAll("# 核心记忆\n旧偏好\n## 项目\n旧项目")

        val replaced = store.mutate(
            AgentMemoryMutation.ReplaceRange(
                revision = initial.revision,
                startLine = 2,
                endLine = 2,
                content = "新偏好",
            ),
        ) as AgentMemoryWriteResult.Success
        assertEquals("# 核心记忆\n新偏好\n## 项目\n旧项目", replaced.snapshot.content)

        val conflict = store.mutate(
            AgentMemoryMutation.Append(initial.revision, "## 冲突追加"),
        ) as AgentMemoryWriteResult.Conflict
        assertEquals(replaced.snapshot.revision, conflict.snapshot.revision)
        assertFalse(store.snapshot().content.contains("冲突追加"))

        val appended = store.mutate(
            AgentMemoryMutation.Append(replaced.snapshot.revision, "## 新章节\n内容"),
        ) as AgentMemoryWriteResult.Success
        val deleted = store.mutate(
            AgentMemoryMutation.ReplaceRange(
                revision = appended.snapshot.revision,
                startLine = 4,
                endLine = 4,
                content = "",
            ),
        ) as AgentMemoryWriteResult.Success
        assertFalse(deleted.snapshot.content.contains("旧项目"))

        val cleared = store.mutate(
            AgentMemoryMutation.Clear(deleted.snapshot.revision),
        ) as AgentMemoryWriteResult.Success
        assertEquals("# 核心记忆\n", cleared.snapshot.content)
        assertEquals("# 核心记忆\n".toByteArray().size, cleared.snapshot.byteSize)
    }

    @Test
    fun structureValidationRejectsMissingRenamedDuplicatedAnchorAndClearKeepsAnchor() {
        val store = store()
        val initial = store.replaceAll("# 核心记忆\n旧偏好\n## 项目\n旧项目")
        fun assertInvalid(mutation: AgentMemoryMutation) {
            val error = assertThrows(AgentMemoryException::class.java) { store.mutate(mutation) }
            assertEquals("MEMORY_STRUCTURE_INVALID", error.code)
        }
        // 删除锚点
        assertInvalid(AgentMemoryMutation.ReplaceRange(initial.revision, 1, 1, ""))
        // 改字：## 核心记忆
        assertInvalid(AgentMemoryMutation.ReplaceRange(initial.revision, 1, 1, "## 核心记忆"))
        // 缺少空格
        assertInvalid(AgentMemoryMutation.ReplaceRange(initial.revision, 1, 1, "#核心记忆"))
        // 重复标题
        assertInvalid(AgentMemoryMutation.Append(initial.revision, "# 核心记忆"))
        // clear 保留锚点
        val cleared = store.mutate(AgentMemoryMutation.Clear(initial.revision)) as AgentMemoryWriteResult.Success
        assertEquals("# 核心记忆\n", cleared.snapshot.content)
    }

    private fun store(): AgentMemoryStore = AgentMemoryStore(temporaryFolder.newFolder())
}
