package io.github.mangi.eta.data.db

import android.database.Cursor
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.mangi.eta.core.AndroidAgentLogger

/** 每行有界，文档总长不限；避免完整历史占用单个 CursorWindow 行。 */
@Entity(tableName = "agent_text_chunks", primaryKeys = ["owner_table", "owner_id", "field", "chunk_index"])
internal data class AgentTextChunkEntity(
    @ColumnInfo(name = "owner_table") val ownerTable: String,
    @ColumnInfo(name = "owner_id") val ownerId: String,
    val field: String,
    @ColumnInfo(name = "chunk_index") val chunkIndex: Int,
    val content: String,
)

/** 由业务 DAO 在同一 Room 事务内写入主记录与分块，不暴露存储引用给领域层。 */
internal interface ChunkedTextDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTextChunk(chunk: AgentTextChunkEntity)

    @Query("DELETE FROM agent_text_chunks WHERE owner_table = :table AND owner_id = :owner AND field = :field")
    suspend fun deleteTextChunks(table: String, owner: String, field: String)

    @Query("SELECT * FROM agent_text_chunks WHERE owner_table = :table AND owner_id = :owner AND field = :field ORDER BY chunk_index LIMIT :limit OFFSET :offset")
    suspend fun textChunks(table: String, owner: String, field: String, limit: Int, offset: Int): List<AgentTextChunkEntity>

    @Query("SELECT chunk_index, content FROM agent_text_chunks WHERE owner_table = :table AND owner_id = :owner AND field = :field ORDER BY chunk_index")
    fun textChunkCursor(table: String, owner: String, field: String): Cursor

    suspend fun storeText(table: String, owner: String, field: String, text: String): String {
        deleteTextChunks(table, owner, field)
        val bounded = if (table == "conversation_messages") {
            BoundedTextSanitizer.sanitizeText(text)
        } else {
            text
        }
        if (bounded.length <= CHUNK_CHARS && !bounded.startsWith(REFERENCE_PREFIX)) return bounded
        var count = 0
        var offset = 0
        while (offset < bounded.length) {
            // 不把 UTF-16 代理对拆到两个 SQLite TEXT 中。
            var end = minOf(offset + CHUNK_CHARS, bounded.length)
            if (end < bounded.length && bounded[end - 1].isHighSurrogate()) end--
            insertTextChunk(AgentTextChunkEntity(table, owner, field, count++, bounded.substring(offset, end)))
            offset = end
        }
        return "$REFERENCE_PREFIX$count:${bounded.length}"
    }

    suspend fun restoreText(
        table: String,
        owner: String,
        field: String,
        stored: String,
        maxChars: Int = Int.MAX_VALUE,
    ): String {
        if (!stored.startsWith(REFERENCE_PREFIX)) return stored
        val parts = stored.removePrefix(REFERENCE_PREFIX).split(':')
        if (parts.size != 2) return ""
        val count = parts[0].toIntOrNull() ?: return ""
        val length = parts[1].toIntOrNull() ?: return ""
        if (count <= 0 || length <= 0) return ""
        if (length > maxChars) {
            // 超大分块文本（单条 26M 字符的 journal 就是这种）在恢复时必然要把整串
            // 拼进内存：CharArray 一份 + String 一份 = 体积的两倍，直接顶穿 256MB
            // growth limit，备份整个失败。调用方传上限时按「跳过」处理并记日志。
            AndroidAgentLogger.warn(
                "Chunked text skipped: " + table + "/" + field + " chars=" + length + " limit=" + maxChars,
            )
            return ""
        }
        // 按引用里记录的精确长度预分配 CharArray，避免 StringBuilder 扩容翻倍：
        // 26M 字符扩容时会一次性申请约 106MB（26M -> 53M 字符 x 2 字节）。
        val buffer = CharArray(length)
        var written = 0
        var offset = 0
        while (offset < count && written < length) {
            val page = textChunks(table, owner, field, minOf(8, count - offset), offset)
            // 分块缺失时返回已恢复的部分，不让整次读取失败：
            // 历史数据里存在悬空引用（例如 images_json 引用分块但分块被清理掉），
            // 抛异常会让整个备份/导出直接中断，代价远大于丢掉个别字段。
            if (page.isEmpty()) break
            var progressed = false
            page.forEach { chunk ->
                if (chunk.chunkIndex != offset) return@forEach
                offset++
                progressed = true
                val text = chunk.content
                val room = length - written
                if (text.length <= room) {
                    text.toCharArray(buffer, written, 0, text.length)
                    written += text.length
                } else {
                    // 数据比记录的 length 长（历史脏数据）：只取装得下的部分。
                    text.toCharArray(buffer, written, 0, room)
                    written += room
                }
            }
            if (!progressed) break
        }
        return if (written == length) String(buffer) else String(buffer, 0, written)
    }

    /** 分块文本的原始字符数；非分块引用返回 null。 */
    fun chunkedTextLength(stored: String): Int? {
        if (!stored.startsWith(REFERENCE_PREFIX)) return null
        val parts = stored.removePrefix(REFERENCE_PREFIX).split(':')
        if (parts.size != 2) return null
        return parts[1].toIntOrNull()
    }

    companion object {
        private const val CHUNK_CHARS = 16_384
        const val REFERENCE_PREFIX = "@eta:chunks:v1:"
    }
}
