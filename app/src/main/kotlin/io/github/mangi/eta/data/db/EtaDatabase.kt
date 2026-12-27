package io.github.mangi.eta.data.db

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        AgentTextChunkEntity::class,
        ConversationEntity::class,
        ConversationContextCheckpointEntity::class,
        ConversationMessageEntity::class,
        ConversationStateEntity::class,
        ProviderEntity::class,
        ProviderModelEntity::class,
        RuntimeResultEntity::class,
        RuntimeArchiveRunEntity::class,
        RuntimeArchiveEventEntity::class,
        RuntimeInFlightRunEntity::class,
        RuntimeInFlightEventEntity::class,
        SkillRegistryEntity::class,
        McpServerEntity::class,
        ConversationCategoryEntity::class,
        CharacterEntity::class,
        UserPersonaEntity::class,
        ScheduledTaskEntity::class,
        ScheduledTaskRunEntity::class,
        TokenUsageEntity::class,
        ProjectEntity::class,
        MindIngestWatermarkEntity::class,
        MindSuppressionTombstoneEntity::class,
        MindProactiveDispatchEntity::class,
    ],
    version = 36,
    exportSchema = false,
)
internal abstract class EtaDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun providerDao(): ProviderDao
    abstract fun runtimeRunDao(): RuntimeRunDao
    abstract fun skillDao(): SkillDao
    abstract fun mcpServerDao(): McpServerDao
    abstract fun characterDao(): CharacterDao
    abstract fun scheduledTaskDao(): ScheduledTaskDao
    abstract fun tokenUsageDao(): TokenUsageDao
    abstract fun projectDao(): ProjectDao
    abstract fun mindDao(): MindDao

    companion object {
        @Volatile
        private var instance: EtaDatabase? = null

        fun get(context: Context): EtaDatabase =
            instance ?: synchronized(this) {
                if (instance == null) {
                    guardAgainstDowngrade(context.applicationContext)
                    snapshotBeforeOpen(context.applicationContext)
                }
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    EtaDatabase::class.java,
                    "eta.db",
                )
                    .addMigrations(
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16,
                        MIGRATION_16_17,
                        MIGRATION_17_18,
                        MIGRATION_18_19,
                        MIGRATION_19_20,
                        MIGRATION_20_21,
                        MIGRATION_21_22,
                        MIGRATION_22_23,
                        MIGRATION_23_24,
                        MIGRATION_24_25,
                        MIGRATION_25_26,
                        MIGRATION_26_27,
                        MIGRATION_27_28,
                        MIGRATION_28_29,
                        MIGRATION_29_30,
                        MIGRATION_30_31,
                        MIGRATION_31_32,
                        MIGRATION_32_33,
                        MIGRATION_33_34,
                        MIGRATION_34_35,
                        MIGRATION_35_36,
                    )
                    .addCallback(object : Callback() {
                        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                            createTextChunkCleanup(db)
                            createMindCleanup(db)
                        }
                        override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                            createTextChunkCleanup(db)
                            createMindCleanup(db)
                        }
                    })
                    // 不用 fallbackToDestructiveMigration：缺迁移时 Room 会静默 dropAllTables，
                    // 用户只会看到「数据没了」而没有任何提示（fork.21 降级那次就是这样）。
                    // 现在缺迁移会直接抛 IllegalStateException，配合上面的降级保护，
                    // 宁可起不来也不清库。
                    .build()
                    .also { instance = it }
            }

        /**
         * 当前 schema 版本，**必须与上方 `@Database(version = ...)` 一致**。
         *
         * 不能用 `EtaDatabase::class.java.getAnnotation(Database::class.java)` 反射读：
         * Room 的 `@Database` 是 `AnnotationRetention.BINARY`，只写进 class 文件、
         * 不进运行时注解表，`getAnnotation` 在 Android 上恒为 null。
         * fork.23 就是这么崩的（`error("EtaDatabase 缺少 @Database 注解")` →
         * `ExceptionInInitializerError` → `NoClassDefFoundError`，启动即闪退）。
         *
         * 手改上方 `version = N` 时务必同步改这里；改动前快照与降级保护都用它。
         */
        internal const val DB_VERSION: Int = 36

        /** 迁移前快照保留份数。 */
        private const val SNAPSHOT_KEEP = 3

        /**
         * 降级保护：磁盘上的库版本**高于**当前 schema 时直接拒绝启动。
         *
         * 场景：先装高版本（库升到 vN），再装回低版本（schema 是 vN-1）。
         * Room 不支持向下迁移，而本库又配了 `fallbackToDestructiveMigration`，
         * 结果就是静默清空所有表——fork.23 → fork.21 这次的数据丢失就是这么来的。
         * 这里在交给 Room 之前拦下，宁可起不来也不清库。
         */
        private fun guardAgainstDowngrade(context: Context) {
            runCatching {
                val dbFile = context.getDatabasePath("eta.db")
                if (!dbFile.exists() || dbFile.length() == 0L) return
                val onDisk = android.database.sqlite.SQLiteDatabase.openDatabase(
                    dbFile.path,
                    null,
                    android.database.sqlite.SQLiteDatabase.OPEN_READWRITE,
                ).use { database -> database.version }
                if (onDisk > DB_VERSION) {
                    throw IllegalStateException(
                        "数据库版本 v" + onDisk + " 高于当前应用支持的 v" + DB_VERSION +
                            "，请升级到更高版本的应用；为保护数据本次不做任何迁移。",
                    )
                }
            }.onFailure { error ->
                if (error is IllegalStateException) throw error
                io.github.mangi.eta.core.AndroidAgentLogger.warn(
                    "Database downgrade guard skipped: type=" + error.javaClass.simpleName
                )
            }
        }

        /**
         * 打开前兜底：库版本与当前 schema 不一致时，先把原库复制一份再交给 Room。
         *
         * 曾经用 `fallbackToDestructiveMigration(dropAllTables = true)`：版本对不上又没有
         * 可用迁移时会直接清空所有表且没有任何提示（fork.21 降级那次就是这么丢的数据）。
         * 该配置已移除，但快照仍然保留——迁移脚本本身写错时还能把文件换回去。
         * 只在真要迁移时拷贝；复制前先 checkpoint WAL，否则还留在 wal 里的数据不会进快照。
         */
        private fun snapshotBeforeOpen(context: Context) {
            runCatching {
                val dbFile = context.getDatabasePath("eta.db")
                if (!dbFile.exists() || dbFile.length() == 0L) return
                val version = android.database.sqlite.SQLiteDatabase.openDatabase(
                    dbFile.path,
                    null,
                    android.database.sqlite.SQLiteDatabase.OPEN_READWRITE,
                ).use { database ->
                    val current = database.version
                    runCatching { database.execSQL("PRAGMA wal_checkpoint(TRUNCATE)") }
                    current
                }
                // 只在真正向上迁移时留快照。同版本不复制（fork.22 就是常量漏改导致
                // 每次启动都误判、反复复制同一版本的库，把 3 个槽位刷满挤掉旧快照）；
                // 库版本更高由 guardAgainstDowngrade 拦截，这里也不会走到。
                if (version >= DB_VERSION) return
                val dir = java.io.File(context.filesDir, "db-snapshot").apply { mkdirs() }
                val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                    .format(java.util.Date())
                val target = java.io.File(dir, "eta-v" + version + "-" + stamp + ".db")
                dbFile.copyTo(target, overwrite = false)
                io.github.mangi.eta.core.AndroidAgentLogger.info(
                    "Database snapshot before migration: v" + version + " -> v" + DB_VERSION +
                        ", size=~" + (target.length() / 1024 / 1024) + "MB"
                )
                dir.listFiles { file -> file.isFile && file.name.startsWith("eta-v") && file.name.endsWith(".db") }
                    ?.sortedByDescending { it.name }
                    ?.drop(SNAPSHOT_KEEP)
                    ?.forEach { it.delete() }
            }.onFailure { error ->
                io.github.mangi.eta.core.AndroidAgentLogger.warn(
                    "Database snapshot skipped: type=" + error.javaClass.simpleName
                )
            }
        }

        @VisibleForTesting
        internal fun closeForTests() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }

        /**
         * 把 WAL 落盘到主库文件。
         *
         * 全量备份直接复制 `databases/` 目录：如果新数据还留在 `-wal` 里，复制出的 `eta.db`
         * 是旧快照，而恢复端会删掉 `-wal`（避免旧库配新日志），那部分数据就丢了。
         * 导出前先 checkpoint 一次，保证主库文件是完整的。
         */
        internal fun checkpointForBackup(context: Context) {
            runCatching {
                val dbFile = context.getDatabasePath("eta.db")
                if (!dbFile.exists()) return
                android.database.sqlite.SQLiteDatabase.openDatabase(
                    dbFile.path,
                    null,
                    android.database.sqlite.SQLiteDatabase.OPEN_READWRITE,
                ).use { database ->
                    runCatching { database.execSQL("PRAGMA wal_checkpoint(TRUNCATE)") }
                }
            }.onFailure {
                io.github.mangi.eta.core.AndroidAgentLogger.warn(
                    "Backup checkpoint skipped: type=" + it.javaClass.simpleName,
                )
            }
        }

        internal val MIGRATION_19_20 = Migration(19, 20) { database ->
            database.execSQL("ALTER TABLE conversation_context_checkpoints ADD COLUMN journal_json TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE runtime_inflight_runs ADD COLUMN transcript_json TEXT NOT NULL DEFAULT '[]'")
            database.execSQL("CREATE TABLE IF NOT EXISTS agent_text_chunks (" +
                "owner_table TEXT NOT NULL, owner_id TEXT NOT NULL, field TEXT NOT NULL, " +
                "chunk_index INTEGER NOT NULL, content TEXT NOT NULL, " +
                "PRIMARY KEY(owner_table, owner_id, field, chunk_index))")
            database.execSQL("UPDATE conversation_context_checkpoints SET journal_json = history_json")
            HistoryPayloadMigration.migrate(database)
            createTextChunkCleanup(database)
        }

        internal val MIGRATION_20_21 = Migration(20, 21) { database ->
            database.execSQL("ALTER TABLE conversations ADD COLUMN roleplay_json TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE conversations ADD COLUMN revisions_json TEXT NOT NULL DEFAULT ''")
            listOf("runtime_results", "runtime_archive_runs", "runtime_inflight_runs").forEach { table ->
                database.execSQL("ALTER TABLE $table ADD COLUMN rewrite_target_message_id TEXT")
            }
            database.execSQL("CREATE TABLE IF NOT EXISTS roleplay_characters (" +
                "id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, card_json TEXT NOT NULL, " +
                "avatar_path TEXT, archived INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)")
            database.execSQL("CREATE TABLE IF NOT EXISTS roleplay_user_persona (" +
                "id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, description TEXT NOT NULL)")
            createTextChunkCleanup(database)
        }

        internal val MIGRATION_21_22 = Migration(21, 22) { database ->
            database.execSQL("ALTER TABLE conversations ADD COLUMN model_id TEXT")
        }

        internal val MIGRATION_22_23 = Migration(22, 23) { database ->
            database.execSQL("ALTER TABLE model_providers ADD COLUMN auth_mode TEXT NOT NULL DEFAULT 'api_key'")
        }

        internal val MIGRATION_23_24 = Migration(23, 24) { database ->
            database.execSQL("ALTER TABLE conversations ADD COLUMN is_pinned INTEGER NOT NULL DEFAULT 0")
        }

        internal val MIGRATION_24_25 = Migration(24, 25) { database ->
            database.execSQL("ALTER TABLE conversation_messages ADD COLUMN step_count INTEGER")
            database.execSQL("ALTER TABLE conversation_messages ADD COLUMN llm_ms INTEGER")
            database.execSQL("ALTER TABLE conversation_messages ADD COLUMN tool_ms INTEGER")
            database.execSQL("ALTER TABLE conversation_messages ADD COLUMN ttft_ms INTEGER")
            database.execSQL("ALTER TABLE conversation_messages ADD COLUMN ttft_steps INTEGER")
            database.execSQL("ALTER TABLE conversation_messages ADD COLUMN decode_ms INTEGER")
            database.execSQL("ALTER TABLE conversation_messages ADD COLUMN decode_tokens INTEGER")
        }

        internal val MIGRATION_25_26 = Migration(25, 26) { database ->
            database.execSQL("ALTER TABLE conversation_messages ADD COLUMN cache_write_tokens INTEGER")
            database.execSQL("ALTER TABLE conversation_messages ADD COLUMN compaction_archive_id TEXT")
        }

        internal val MIGRATION_26_27 = Migration(26, 27) { database ->
            database.execSQL("ALTER TABLE mcp_servers ADD COLUMN tools_truncation_reason TEXT")
        }

        internal val MIGRATION_27_28 = Migration(27, 28) { database ->
            database.execSQL("ALTER TABLE model_providers ADD COLUMN vertex_project TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE model_providers ADD COLUMN vertex_location TEXT NOT NULL DEFAULT 'global'")
        }

        internal val MIGRATION_28_29 = Migration(28, 29) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS scheduled_tasks (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "prompt TEXT NOT NULL, " +
                    "enabled INTEGER NOT NULL, " +
                    "trigger_kind TEXT NOT NULL, " +
                    "schedule_json TEXT NOT NULL, " +
                    "misfire_policy TEXT NOT NULL, " +
                    "misfire_window_minutes INTEGER NOT NULL, " +
                    "quiet_hours_json TEXT NOT NULL, " +
                    "delivery_mode TEXT NOT NULL, " +
                    "session_mode TEXT NOT NULL, " +
                    "dedicated_conversation_key TEXT, " +
                    "model_id TEXT, " +
                    "reasoning_effort TEXT, " +
                    "capabilities_json TEXT NOT NULL, " +
                    "timeout_seconds INTEGER NOT NULL, " +
                    "memo TEXT NOT NULL, " +
                    "memo_updated_at INTEGER NOT NULL, " +
                    "next_run_at INTEGER, " +
                    "last_run_at INTEGER, " +
                    "last_status TEXT, " +
                    "last_summary TEXT NOT NULL, " +
                    "consecutive_failures INTEGER NOT NULL, " +
                    "auto_disabled_reason TEXT, " +
                    "created_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_tasks_enabled_next_run_at " +
                    "ON scheduled_tasks (enabled, next_run_at)"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS scheduled_task_runs (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "task_id TEXT NOT NULL, " +
                    "trigger_source TEXT NOT NULL, " +
                    "scheduled_for_at INTEGER, " +
                    "started_at INTEGER NOT NULL, " +
                    "finished_at INTEGER, " +
                    "status TEXT NOT NULL, " +
                    "summary TEXT NOT NULL, " +
                    "notified INTEGER NOT NULL, " +
                    "archive_conversation_key TEXT, " +
                    "model_label TEXT NOT NULL, " +
                    "FOREIGN KEY(task_id) REFERENCES scheduled_tasks(id) ON DELETE CASCADE)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_task_runs_task_id_started_at " +
                    "ON scheduled_task_runs (task_id, started_at)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_task_runs_status " +
                    "ON scheduled_task_runs (status)"
            )
        }

        internal val MIGRATION_29_30 = Migration(29, 30) { database ->
            database.execSQL(
                "ALTER TABLE scheduled_tasks ADD COLUMN show_running_notification INTEGER NOT NULL DEFAULT 0"
            )
        }

        /**
         * 本 fork 的分类与消息时间列。
         *
         * 前置的「补齐」是给从本 fork 旧版本升上来的库：那些库的 user_version 也是 30，
         * 但内容是分类方案，没有上游 28/29/30 的 scheduled_tasks 与 vertex 列。
         * 全部用 IF NOT EXISTS / 忽略重复列，保证两边来源都能升到 31。
         */
        internal val MIGRATION_30_31 = Migration(30, 31) { database ->
            // 补上游 27→28：Vertex 配置列
            runCatching {
                database.execSQL("ALTER TABLE model_providers ADD COLUMN vertex_project TEXT NOT NULL DEFAULT ''")
            }
            runCatching {
                database.execSQL("ALTER TABLE model_providers ADD COLUMN vertex_location TEXT NOT NULL DEFAULT 'global'")
            }
            // 补上游 28→29：定时任务表
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS scheduled_tasks (" +
                    "id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, prompt TEXT NOT NULL, " +
                    "enabled INTEGER NOT NULL, trigger_kind TEXT NOT NULL, schedule_json TEXT NOT NULL, " +
                    "misfire_policy TEXT NOT NULL, misfire_window_minutes INTEGER NOT NULL, " +
                    "quiet_hours_json TEXT NOT NULL, delivery_mode TEXT NOT NULL, session_mode TEXT NOT NULL, " +
                    "dedicated_conversation_key TEXT, model_id TEXT, reasoning_effort TEXT, " +
                    "capabilities_json TEXT NOT NULL, timeout_seconds INTEGER NOT NULL, memo TEXT NOT NULL, " +
                    "memo_updated_at INTEGER NOT NULL, next_run_at INTEGER, last_run_at INTEGER, " +
                    "last_status TEXT, last_summary TEXT NOT NULL, consecutive_failures INTEGER NOT NULL, " +
                    "auto_disabled_reason TEXT, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_tasks_enabled_next_run_at " +
                    "ON scheduled_tasks (enabled, next_run_at)"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS scheduled_task_runs (" +
                    "id TEXT NOT NULL PRIMARY KEY, task_id TEXT NOT NULL, trigger_source TEXT NOT NULL, " +
                    "scheduled_for_at INTEGER, started_at INTEGER NOT NULL, finished_at INTEGER, " +
                    "status TEXT NOT NULL, summary TEXT NOT NULL, notified INTEGER NOT NULL, " +
                    "archive_conversation_key TEXT, model_label TEXT NOT NULL, " +
                    "FOREIGN KEY(task_id) REFERENCES scheduled_tasks(id) ON DELETE CASCADE)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_task_runs_task_id_started_at " +
                    "ON scheduled_task_runs (task_id, started_at)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_task_runs_status " +
                    "ON scheduled_task_runs (status)"
            )
            runCatching {
                database.execSQL(
                    "ALTER TABLE scheduled_tasks ADD COLUMN show_running_notification INTEGER NOT NULL DEFAULT 0"
                )
            }
            // 本 fork：消息落库时间
            runCatching {
                database.execSQL(
                    "ALTER TABLE conversation_messages ADD COLUMN created_at INTEGER NOT NULL DEFAULT 0"
                )
            }
            // 本 fork：会话分类
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS conversation_categories (" +
                    "id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, " +
                    "sort_order INTEGER NOT NULL, created_at INTEGER NOT NULL)"
            )
            runCatching {
                database.execSQL("ALTER TABLE conversations ADD COLUMN category_id TEXT")
            }
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_conversations_category_id ON conversations (category_id)"
            )
        }

        /**
         * 31 → 32：给消息表加参考来源列。
         *
         * 上游在 30 → 31 里做这件事，但 fork 的 30 → 31 被「补 Vertex 配置列 + 建定时任务表」
         * 占用了，所以这里单开一版。`runCatching` 是为了兼容那些被
         * 旧的 `fallbackToDestructiveMigration` 重建过、已经带该列的表。
         */
        internal val MIGRATION_32_33 = Migration(32, 33) { database ->
            database.execSQL("ALTER TABLE provider_models ADD COLUMN max_output_tokens INTEGER")
            database.execSQL("ALTER TABLE provider_models ADD COLUMN max_output_tokens_override INTEGER")
        }

        internal val MIGRATION_31_32 = Migration(31, 32) { database ->
            runCatching {
                database.execSQL(
                    "ALTER TABLE conversation_messages ADD COLUMN sources_json TEXT NOT NULL DEFAULT '[]'"
                )
            }
        }

        /**
         * 33 → 34：平铺 UI 线带来的 Token 用量账本与项目分组。
         *
         * 账本表结构与 flat 的 32 → 33 一致（本仓 32 → 33 被 max_output_tokens 占用），
         * 项目表 + conversations.project_id 同 flat 的 33 → 34。
         */
        /** 34 → 35：项目支持手动排序，新增 sort_order 列，按原有显示顺序初始化。 */
        internal val MIGRATION_34_35 = Migration(34, 35) { database ->
            database.execSQL("ALTER TABLE projects ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0")
            database.execSQL(
                "UPDATE projects SET sort_order = (" +
                    "SELECT COUNT(*) FROM projects p2 WHERE " +
                    "p2.updated_at > projects.updated_at OR " +
                    "(p2.updated_at = projects.updated_at AND p2.id < projects.id))"
            )
        }

        internal val MIGRATION_35_36 = Migration(35, 36) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS mind_ingest_watermarks (" +
                    "source_key TEXT NOT NULL, " +
                    "source_kind TEXT NOT NULL, " +
                    "conversation_id TEXT, " +
                    "last_timestamp_ms INTEGER NOT NULL, " +
                    "last_sort_index INTEGER NOT NULL, " +
                    "last_record_id TEXT NOT NULL, " +
                    "digest_sha256 TEXT NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY(source_key))"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_mind_ingest_watermarks_conversation_id " +
                    "ON mind_ingest_watermarks(conversation_id)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_mind_ingest_watermarks_source_kind_updated_at " +
                    "ON mind_ingest_watermarks(source_kind, updated_at)"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS mind_suppression_tombstones (" +
                    "fingerprint_sha256 TEXT NOT NULL, " +
                    "scope TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "expires_at INTEGER NOT NULL, " +
                    "PRIMARY KEY(fingerprint_sha256))"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_mind_suppression_tombstones_expires_at " +
                    "ON mind_suppression_tombstones(expires_at)"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS mind_proactive_dispatches (" +
                    "id TEXT NOT NULL, " +
                    "topic_key TEXT NOT NULL, " +
                    "title TEXT NOT NULL, " +
                    "preview TEXT NOT NULL, " +
                    "origin_summary TEXT NOT NULL, " +
                    "delivery_tier TEXT NOT NULL, " +
                    "status TEXT NOT NULL, " +
                    "archive_conversation_key TEXT, " +
                    "conversation_id TEXT, " +
                    "brief_slug TEXT, " +
                    "pending_action_json TEXT, " +
                    "notified INTEGER NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "resolved_at INTEGER, " +
                    "PRIMARY KEY(id))"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_mind_proactive_dispatches_status_created_at " +
                    "ON mind_proactive_dispatches(status, created_at)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_mind_proactive_dispatches_topic_key_created_at " +
                    "ON mind_proactive_dispatches(topic_key, created_at)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_mind_proactive_dispatches_archive_conversation_key " +
                    "ON mind_proactive_dispatches(archive_conversation_key)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_mind_proactive_dispatches_conversation_id " +
                    "ON mind_proactive_dispatches(conversation_id)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_mind_proactive_dispatches_brief_slug " +
                    "ON mind_proactive_dispatches(brief_slug)"
            )
            createMindCleanup(database)
        }

        internal val MIGRATION_33_34 = Migration(33, 34) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS token_usage_ledger (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "entry_key TEXT NOT NULL, " +
                    "conversation_id TEXT NOT NULL, " +
                    "conversation_title TEXT NOT NULL, " +
                    "message_id TEXT NOT NULL, " +
                    "provider_id TEXT NOT NULL, " +
                    "provider_name TEXT NOT NULL, " +
                    "model_id TEXT NOT NULL, " +
                    "model_name TEXT NOT NULL, " +
                    "request_kind TEXT NOT NULL, " +
                    "input_tokens INTEGER NOT NULL, " +
                    "output_tokens INTEGER NOT NULL, " +
                    "reasoning_tokens INTEGER NOT NULL, " +
                    "cached_tokens INTEGER NOT NULL, " +
                    "cache_write_tokens INTEGER NOT NULL, " +
                    "context_tokens INTEGER NOT NULL, " +
                    "step_count INTEGER NOT NULL, " +
                    "llm_ms INTEGER NOT NULL, " +
                    "tool_ms INTEGER NOT NULL, " +
                    "ttft_ms INTEGER NOT NULL, " +
                    "ttft_steps INTEGER NOT NULL, " +
                    "decode_ms INTEGER NOT NULL, " +
                    "decode_tokens INTEGER NOT NULL, " +
                    "timestamp_ms INTEGER NOT NULL, " +
                    "day_key TEXT NOT NULL)"
            )
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_token_usage_ledger_entry_key " +
                    "ON token_usage_ledger (entry_key)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_token_usage_ledger_timestamp_ms " +
                    "ON token_usage_ledger (timestamp_ms)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_token_usage_ledger_day_key " +
                    "ON token_usage_ledger (day_key)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_token_usage_ledger_conversation_id " +
                    "ON token_usage_ledger (conversation_id)"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS projects (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "instructions TEXT NOT NULL, " +
                    "working_dir_kind TEXT NOT NULL DEFAULT 'none', " +
                    "working_dir_path TEXT, " +
                    "created_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL)"
            )
            runCatching { database.execSQL("ALTER TABLE conversations ADD COLUMN project_id TEXT") }
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_conversations_project_id ON conversations (project_id)"
            )
        }

        private fun createMindCleanup(database: androidx.sqlite.db.SupportSQLiteDatabase) {
            if (!hasTable(database, "mind_ingest_watermarks")) return
            database.execSQL(
                "CREATE TRIGGER IF NOT EXISTS conversations_mind_watermark_cleanup AFTER DELETE ON conversations " +
                    "BEGIN DELETE FROM mind_ingest_watermarks " +
                    "WHERE conversation_id = OLD.id OR source_key = ('conv:' || OLD.id); END"
            )
        }

        private fun hasTable(database: androidx.sqlite.db.SupportSQLiteDatabase, name: String): Boolean =
            database.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?",
                arrayOf(name),
            ).use { it.moveToFirst() }

        private fun createTextChunkCleanup(database: androidx.sqlite.db.SupportSQLiteDatabase) {
            mapOf("runtime_results" to "run_id", "runtime_archive_runs" to "archive_run_id",
                "runtime_inflight_runs" to "run_id", "conversation_context_checkpoints" to "conversation_id",
                "conversation_messages" to "id", "conversations" to "id",
                "mcp_servers" to "id")
                .plus(if (database.version >= 21 || database.query(
                    "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'roleplay_characters'"
                ).use { it.moveToFirst() }) mapOf("roleplay_characters" to "id", "roleplay_user_persona" to "id") else emptyMap())
                .forEach { (table, key) ->
                    database.execSQL("CREATE TRIGGER IF NOT EXISTS ${table}_text_cleanup AFTER DELETE ON $table " +
                        "BEGIN DELETE FROM agent_text_chunks WHERE owner_table = '$table' AND owner_id = OLD.$key; END")
                }
        }

        internal val MIGRATION_18_19 = Migration(18, 19) { database ->
            listOf("runtime_results", "runtime_archive_runs", "runtime_inflight_runs").forEach { table ->
                database.execSQL("ALTER TABLE $table ADD COLUMN context_snapshot_json TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE $table ADD COLUMN operation TEXT NOT NULL DEFAULT 'chat'")
            }
        }

        internal val MIGRATION_6_7 = Migration(6, 7) { database ->
            database.execSQL(
                "ALTER TABLE runtime_results ADD COLUMN transcript_json TEXT NOT NULL DEFAULT '[]'"
            )
            database.execSQL(
                "ALTER TABLE runtime_archive_runs ADD COLUMN transcript_json TEXT NOT NULL DEFAULT '[]'"
            )
        }

        internal val MIGRATION_16_17 = Migration(16, 17) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS mcp_servers (" +
                    "id TEXT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "url TEXT NOT NULL, " +
                    "enabled INTEGER NOT NULL, " +
                    "protocol_mode TEXT NOT NULL, " +
                    "authorization_type TEXT NOT NULL, " +
                    "tools_json TEXT NOT NULL, " +
                    "enabled_tool_names_json TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "sort_order INTEGER NOT NULL, " +
                    "last_refreshed_at INTEGER, " +
                    "last_protocol_version TEXT, " +
                    "PRIMARY KEY(id))"
            )
        }

        internal val MIGRATION_17_18 = Migration(17, 18) { database ->
            database.execSQL("ALTER TABLE mcp_servers ADD COLUMN tools_expire_at INTEGER")
        }

        internal val MIGRATION_7_8 = Migration(7, 8) { database ->
            database.execSQL(
                "ALTER TABLE conversations ADD COLUMN " +
                    "applied_runtime_run_ids_json TEXT NOT NULL DEFAULT '[]'"
            )
        }

        internal val MIGRATION_8_9 = Migration(8, 9) { database ->
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN source TEXT NOT NULL DEFAULT 'manual'"
            )
            database.execSQL(
                "UPDATE provider_models SET source = 'catalog' WHERE is_built_in = 1"
            )
            // 旧版“添加自定义模型”会在打开编辑框时提前落下一条空记录。
            database.execSQL("DELETE FROM provider_models WHERE TRIM(model_id) = ''")
            // 只清理由旧版“新建对话”产生、且用户从未真正使用或命名过的占位记录。
            database.execSQL(
                "DELETE FROM conversations " +
                    "WHERE title = '新对话' " +
                    "AND TRIM(history_json) = '[]' " +
                    "AND TRIM(applied_runtime_run_ids_json) = '[]' " +
                    "AND NOT EXISTS (" +
                    "SELECT 1 FROM conversation_messages " +
                    "WHERE conversation_messages.conversation_id = conversations.id)"
            )
            database.execSQL(
                "DELETE FROM conversation_state WHERE selected_conversation_id NOT IN " +
                    "(SELECT id FROM conversations)"
            )
        }

        internal val MIGRATION_9_10 = Migration(9, 10) { database ->
            database.execSQL(
                "ALTER TABLE conversations ADD COLUMN " +
                    "reasoning_effort TEXT NOT NULL DEFAULT 'default'"
            )
            database.execSQL(
                "UPDATE conversations SET reasoning_effort = " +
                    "CASE WHEN thinking_enabled = 1 THEN 'default' ELSE 'off' END"
            )
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN " +
                    "reasoning_capabilities_json TEXT NOT NULL DEFAULT 'null'"
            )
        }

        internal val MIGRATION_10_11 = Migration(10, 11) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS conversation_context_checkpoints (" +
                    "conversation_id TEXT NOT NULL, " +
                    "history_json TEXT NOT NULL, " +
                    "PRIMARY KEY(conversation_id), " +
                    "FOREIGN KEY(conversation_id) REFERENCES conversations(id) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            database.execSQL(
                "INSERT INTO conversation_context_checkpoints (conversation_id, history_json) " +
                    "SELECT id, history_json FROM conversations"
            )
            // SQL 内搬移完整正文；后续分块迁移负责行大小，不能因旧字段过大丢弃历史。
            database.execSQL("UPDATE conversations SET history_json = '[]'")
        }

        internal val MIGRATION_11_12 = Migration(11, 12) { database ->
            database.execSQL(
                "ALTER TABLE conversation_messages ADD COLUMN " +
                    "is_edited INTEGER NOT NULL DEFAULT 0"
            )
        }

        internal val MIGRATION_12_13 = Migration(12, 13) { database ->
            database.execSQL(
                "ALTER TABLE model_providers ADD COLUMN " +
                    "hosted_web_search_enabled INTEGER NOT NULL DEFAULT 0"
            )
        }

        internal val MIGRATION_13_14 = Migration(13, 14) { database ->
            database.execSQL(
                "ALTER TABLE runtime_archive_runs ADD COLUMN " +
                    "user_image_previews_json TEXT NOT NULL DEFAULT '[]'"
            )
        }

        internal val MIGRATION_14_15 = Migration(14, 15) { database ->
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN context_window_override INTEGER"
            )
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN reasoning_override INTEGER"
            )
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN " +
                    "reasoning_capabilities_override_json TEXT NOT NULL DEFAULT 'null'"
            )
        }

        internal val MIGRATION_15_16 = Migration(15, 16) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS runtime_inflight_runs (" +
                    "run_id TEXT NOT NULL, " +
                    "owner_instance_id TEXT NOT NULL, " +
                    "handoff_id TEXT NOT NULL, " +
                    "handoff_source TEXT NOT NULL, " +
                    "handoff_payload TEXT NOT NULL, " +
                    "dismiss_entry_surface INTEGER NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY(run_id))"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS runtime_inflight_events (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "run_id TEXT NOT NULL, " +
                    "sort_index INTEGER NOT NULL, " +
                    "event_json TEXT NOT NULL, " +
                    "FOREIGN KEY(run_id) REFERENCES runtime_inflight_runs(run_id) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_runtime_inflight_events_run_id " +
                    "ON runtime_inflight_events(run_id)"
            )
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS " +
                    "index_runtime_inflight_events_run_id_sort_index " +
                    "ON runtime_inflight_events(run_id, sort_index)"
            )
        }
    }
}
