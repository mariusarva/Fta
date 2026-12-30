package io.github.mangi.eta.agent.tool

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** 读取经过真机验证的固定数据库；路径、表、字段与查询均不接受模型输入。 */
internal class AgentPrivateDatabaseTools(
    private val context: Context,
    private val root: BoundedRootCommandExecutor,
) {
    fun execute(name: String, args: JSONObject): AgentModelClient.ToolResult? = when (name) {
        "list_alarms" -> sensitive(listAlarmsWithFallback(args))
        "list_active_timers" -> sensitive(readClockDatabase("CLOCK_DATA_UNAVAILABLE") { listTimers(it, args) })
        "search_clipboard_history" -> sensitive(readDatabase(CLIPBOARD_DATABASE, "CLIPBOARD_HISTORY_UNAVAILABLE") { searchClipboard(it, args) })
        "get_health_summary" -> sensitive(readDatabase(HEALTH_DATABASE, "HEALTH_DATA_UNAVAILABLE") { healthSummary(it, args) })
        else -> null
    }

    /**
     * 闹钟读取按「公开 API → dumpsys → 私有库」三级降级。
     *
     * 私有库那条路有三道坎：包名因机型而异、su 的 mount namespace 是空 tmpfs、
     * root 复制出来的文件 SELinux MLS 类别与 app 进程不一致导致自己都打不开。
     * 而 `AlarmManager.getNextAlarmClock()` 是 API 21 起的公开接口，不需要 Root，
     * 也不受上面任何一条影响——日常「今天有没有闹钟」的需求它足够。
     */
    private fun listAlarmsWithFallback(args: JSONObject): String {
        val limit = args.optInt("limit", 20).coerceIn(1, 50)
        val next = nextAlarmClock()
        // 数据库可用时给完整列表（含已关闭的），并把公开 API 的下一次响铃附在结果里。
        val fromDatabase = runCatching {
            readClockDatabase("CLOCK_DATA_UNAVAILABLE") { database -> listAlarms(database, args) }
        }.getOrNull()
        if (fromDatabase != null) {
            val parsed = runCatching { JSONObject(fromDatabase) }.getOrNull()
            if (parsed?.optBoolean("ok") == true) {
                next?.let { parsed.put("next_alarm", it) }
                return parsed.toString()
            }
        }
        // 数据库读不到：至少把系统里真正会响的那一个闹铃报出来。
        val fromDump = nextAlarmClockFromDumpsys()
        if (next != null || fromDump != null) {
            val items = JSONArray()
            (fromDump ?: next)?.let { items.put(it) }
            return JSONObject()
                .put("ok", true)
                .put("tool", "list_alarms")
                .put("items", items)
                .put("count", items.length())
                .put("truncated", false)
                .put("source", "alarm_manager")
                .put("note", "只返回系统排定的下一个闹铃；完整闹钟列表需要读取时钟数据库")
                .toString()
        }
        return error("CLOCK_DATA_UNAVAILABLE", CLOCK_UNAVAILABLE_MESSAGE)
    }

    /** 公开接口：系统排定的下一个闹铃（含触发时刻与来源包名）。 */
    private fun nextAlarmClock(): JSONObject? = runCatching {
        val alarmManager = context.getSystemService(android.app.AlarmManager::class.java) ?: return null
        val info = alarmManager.nextAlarmClock ?: return null
        val triggerAt = info.triggerTime
        JSONObject()
            .put("trigger_at_millis", triggerAt)
            .put("trigger_at", formatTime(triggerAt))
            .put("package", info.showIntent?.creatorPackage.orEmpty())
    }.getOrNull()

    /** 兜底：解析 dumpsys alarm 的 Next alarm clock 段，拿不到 API 结果时用。 */
    private fun nextAlarmClockFromDumpsys(): JSONObject? = runCatching {
        val result = root.execute("dumpsys alarm 2>/dev/null | head -c 65536", timeoutMillis = 8_000L)
        if (!result.ok) return null
        val line = result.stdout.lineSequence().firstOrNull { it.contains("Next alarm clock information") }
            ?: return null
        // 下一行形如：user:0 pendingSend:false time:1796220900000 = 2026-12-02 22:15:00
        val timeMillis = Regex("time:(\\d{10,})").find(result.stdout.substringAfter(line))?.groupValues?.get(1)
            ?.toLongOrNull() ?: return null
        JSONObject()
            .put("trigger_at_millis", timeMillis)
            .put("trigger_at", formatTime(timeMillis))
            .put("package", "")
    }.getOrNull()

    private fun formatTime(millis: Long): String = runCatching {
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date(millis))
    }.getOrDefault(millis.toString())

    private fun listAlarms(database: SQLiteDatabase, args: JSONObject): String {
        if (!database.hasColumns("alarms", setOf("_id", "hour", "minutes", "enabled"))) {
            return error("CLOCK_SCHEMA_UNSUPPORTED", "当前时钟数据库结构暂不受支持")
        }
        val limit = args.optInt("limit", 20).coerceIn(1, 50)
        val items = database.rows(
            table = "alarms",
            columns = listOf(
                "_id", "hour", "minutes", "daysofweek", "alarmtime", "enabled", "message",
                "vibrate", "deleteAfterUse", "workdaySwitch", "holidaySwitch", "snoozeTime",
            ),
            selection = if (args.optBoolean("enabled_only", true)) "enabled=1" else null,
            order = "enabled DESC, alarmtime ASC",
            limit = limit,
        )
        return ok("list_alarms", items, limit)
    }

    private fun listTimers(database: SQLiteDatabase, args: JSONObject): String {
        val limit = args.optInt("limit", 20).coerceIn(1, 50)
        // ColorOS：timer_schedule 带运行状态，只取未停止的。
        if (database.hasColumns("timer_schedule", setOf("_id", "duration", "state"))) {
            val items = database.rows(
                table = "timer_schedule",
                columns = listOf(
                    "_id", "description", "duration", "state", "first_start_time", "start_time",
                    "remain_time", "pause_remain_time", "alert_time",
                ),
                selection = "state<>0",
                order = "alert_time ASC",
                limit = limit,
            )
            return ok("list_active_timers", items, limit)
        }
        // AOSP / HyperOS：timers 只有预设的时长，没有运行状态字段；
        // 运行中的倒计时在 AlarmManager 里，由 stopwatchs / dumpsys 另行体现。
        if (database.hasColumns("timers", setOf("_id", "duration"))) {
            val items = database.rows(
                table = "timers",
                columns = listOf("_id", "duration", "label"),
                selection = null,
                order = "_id ASC",
                limit = limit,
            )
            return ok("list_active_timers", items, limit, runningStateUnsupported = true)
        }
        return error("CLOCK_SCHEMA_UNSUPPORTED", "当前时钟数据库结构暂不受支持")
    }

    private fun searchClipboard(database: SQLiteDatabase, args: JSONObject): String {
        if (!database.hasColumns("CLIPBOARD_ITEM", setOf("TIME", "CONTENT"))) {
            return error("CLIPBOARD_SCHEMA_UNSUPPORTED", "当前剪贴板历史结构暂不受支持")
        }
        val limit = args.optInt("limit", 20).coerceIn(1, 50)
        val query = args.optString("query").trim()
        val items = database.rows(
            table = "CLIPBOARD_ITEM",
            columns = listOf("TIME", "CONTENT"),
            selection = query.takeIf(String::isNotBlank)?.let { "CONTENT LIKE ? ESCAPE '\\' COLLATE NOCASE" },
            selectionArgs = query.takeIf(String::isNotBlank)?.let { arrayOf("%${it.escapeLike()}%") },
            order = "TIME DESC",
            limit = limit,
        )
        return ok("search_clipboard_history", items, limit)
    }

    private fun healthSummary(database: SQLiteDatabase, args: JSONObject): String {
        val days = args.optInt("days", 7).coerceIn(1, 30)
        val cutoff = System.currentTimeMillis() - days * DAY_MS
        val summary = JSONObject()
        database.aggregate(
            "steps_record_table",
            "SELECT COUNT(*), COALESCE(SUM(count),0) FROM steps_record_table WHERE end_time>=?",
            cutoff,
        )?.let { summary.put("steps", JSONObject().put("records", it[0]).put("count", it[1])) }
        database.aggregate(
            "sleep_session_record_table",
            "SELECT COUNT(*), COALESCE(SUM(end_time-start_time),0) FROM sleep_session_record_table WHERE end_time>=?",
            cutoff,
        )?.let { summary.put("sleep", JSONObject().put("sessions", it[0]).put("duration_ms", it[1])) }
        database.aggregate(
            "exercise_session_record_table",
            "SELECT COUNT(*), COALESCE(SUM(end_time-start_time),0) FROM exercise_session_record_table WHERE end_time>=?",
            cutoff,
        )?.let { summary.put("exercise", JSONObject().put("sessions", it[0]).put("duration_ms", it[1])) }
        if (
            database.hasColumns("heart_rate_record_table", setOf("row_id", "end_time")) &&
            database.hasColumns("heart_rate_record_series_table", setOf("parent_key", "beats_per_minute"))
        ) {
            database.rawQuery(
                "SELECT COUNT(*), MIN(beats_per_minute), MAX(beats_per_minute), AVG(beats_per_minute) " +
                    "FROM heart_rate_record_series_table WHERE parent_key IN " +
                    "(SELECT row_id FROM heart_rate_record_table WHERE end_time>=?)",
                arrayOf(cutoff.toString()),
            ).use { cursor ->
                if (cursor.moveToFirst() && cursor.getLong(0) > 0) {
                    summary.put(
                        "heart_rate",
                        JSONObject()
                            .put("samples", cursor.getLong(0))
                            .put("min_bpm", cursor.getLong(1))
                            .put("max_bpm", cursor.getLong(2))
                            .put("avg_bpm", cursor.getDouble(3)),
                    )
                }
            }
        }
        database.latestMeasurement("weight_record_table", "time", "weight", cutoff)
            ?.let { summary.put("latest_weight_kg", it / 1_000.0) }
        database.latestMeasurement("oxygen_saturation_record_table", "time", "percentage", cutoff)
            ?.let { summary.put("latest_oxygen_saturation", it) }
        return JSONObject()
            .put("ok", true)
            .put("tool", "get_health_summary")
            .put("window_days", days)
            .put("summary", summary)
            .toString()
    }

    /**
     * 时钟数据库：不同厂商包名与路径都不同，且 KernelSU / Magisk 的 su 会话
     * 跑在独立 mount namespace 里，`/data/data`、`/data/user_de` 是空 tmpfs。
     * 因此逐个候选路径尝试，每个都先试原路径、失败再走 init 的根（/proc/1/root）。
     */
    private fun readClockDatabase(unavailableCode: String, block: (SQLiteDatabase) -> String): String =
        synchronized(snapshotLock) {
            val userId = context.dataDir.parentFile?.name?.toIntOrNull()
                ?: return@synchronized error(unavailableCode, "无法确定当前 Android 用户")
            var snapshot: File? = null
            for (candidate in CLOCK_DATABASES) {
                val path = candidate.replace("{user}", userId.toString())
                snapshot = createSnapshot(path, CLOCK_MAX_BYTES)
                if (snapshot == null) snapshot = createSnapshot("/proc/1/root" + path, CLOCK_MAX_BYTES)
                if (snapshot != null) break
            }
            snapshot ?: return@synchronized error(unavailableCode, CLOCK_UNAVAILABLE_MESSAGE)
            try {
                runCatching {
                    SQLiteDatabase.openDatabase(
                        snapshot.absolutePath,
                        null,
                        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                    ).use(block)
                }.getOrElse { error(unavailableCode, CLOCK_UNAVAILABLE_MESSAGE) }
            } finally {
                deleteSnapshot(snapshot)
            }
        }

    private fun readDatabase(source: DatabaseSource, unavailableCode: String, block: (SQLiteDatabase) -> String): String =
        synchronized(snapshotLock) {
            val userId = context.dataDir.parentFile?.name?.toIntOrNull()
                ?: return@synchronized error(unavailableCode, "无法确定当前 Android 用户")
            val sourcePath = source.path.replace("{user}", userId.toString())
            val snapshot = createSnapshot(sourcePath, source.maxBytes)
                ?: createSnapshot("/proc/1/root" + sourcePath, source.maxBytes)
                ?: return@synchronized error(unavailableCode, source.unavailableMessage)
            try {
                runCatching {
                    SQLiteDatabase.openDatabase(
                        snapshot.absolutePath,
                        null,
                        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                    ).use(block)
                }.getOrElse { error(unavailableCode, source.unavailableMessage) }
            } finally {
                deleteSnapshot(snapshot)
            }
        }

    private fun createSnapshot(source: String, maxBytes: Long): File? {
        cleanupStaleSnapshots()
        val snapshot = runCatching { File.createTempFile(SNAPSHOT_PREFIX, ".db", context.cacheDir) }.getOrNull()
            ?: return null
        val command = buildString {
            append("[ -f ").append(shellQuote(source)).append(" ] || exit 21; ")
            append("[ ! -L ").append(shellQuote(source)).append(" ] || exit 22; ")
            append("[ \"\$(stat -c %s ").append(shellQuote(source)).append(")\" -le ").append(maxBytes).append(" ] || exit 23; ")
            // 必须用 `cat src > dst` 而不是 `cp src dst`：目标文件是 app 自己 createTempFile
            // 出来的，inode 与 SELinux MLS 类别都属于 app 进程；`cp` 会替换成 root 新建的文件，
            // 落到 s0 而 app 在 s0:c…，MLS 禁止读下，结果 app 连自己 cacheDir 里的文件都打不开。
            append("cat ").append(shellQuote(source)).append(" > ").append(shellQuote(snapshot.absolutePath)).append(" || exit 24; ")
            listOf("-wal", "-shm", "-journal").forEach { suffix ->
                val extraSource = source + suffix
                val extraTarget = snapshot.absolutePath + suffix
                append("if [ -f ").append(shellQuote(extraSource)).append(" ]; then ")
                append("[ ! -L ").append(shellQuote(extraSource)).append(" ] || exit 25; ")
                append("[ \"\$(stat -c %s ").append(shellQuote(extraSource)).append(")\" -le ").append(maxBytes).append(" ] || exit 26; ")
                append(": > ").append(shellQuote(extraTarget)).append("; ")
                append("cat ").append(shellQuote(extraSource)).append(" >> ").append(shellQuote(extraTarget)).append(" || exit 25; fi; ")
            }
        }
        val result = root.execute(command, timeoutMillis = 15_000L, maxOutputBytes = 8 * 1024)
        if (result.ok) return snapshot
        deleteSnapshot(snapshot)
        return null
    }

    private fun SQLiteDatabase.rows(
        table: String,
        columns: List<String>,
        selection: String?,
        selectionArgs: Array<String>? = null,
        order: String,
        limit: Int,
    ): JSONArray {
        val available = tableColumns(table)
        val projection = columns.filter(available::contains)
        return JSONArray().also { rows ->
            query(table, projection.toTypedArray(), selection, selectionArgs, null, null, order, limit.toString()).use { cursor ->
                while (cursor.moveToNext()) rows.put(cursor.toJson())
            }
        }
    }

    private fun SQLiteDatabase.aggregate(table: String, query: String, cutoff: Long): LongArray? {
        if (tableColumns(table).isEmpty()) return null
        return runCatching {
            rawQuery(query, arrayOf(cutoff.toString())).use { cursor ->
                if (!cursor.moveToFirst()) null else longArrayOf(cursor.getLong(0), cursor.getLong(1))
            }
        }.getOrNull()
    }

    private fun SQLiteDatabase.latestMeasurement(table: String, timeColumn: String, valueColumn: String, cutoff: Long): Double? {
        if (!hasColumns(table, setOf(timeColumn, valueColumn))) return null
        return rawQuery(
            "SELECT $valueColumn FROM $table WHERE $timeColumn>=? ORDER BY $timeColumn DESC LIMIT 1",
            arrayOf(cutoff.toString()),
        ).use { cursor -> if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getDouble(0) else null }
    }

    private fun SQLiteDatabase.hasColumns(table: String, required: Set<String>): Boolean =
        tableColumns(table).containsAll(required)

    private fun SQLiteDatabase.tableColumns(table: String): Set<String> = runCatching {
        rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val name = cursor.getColumnIndex("name")
            buildSet { while (cursor.moveToNext()) add(cursor.getString(name)) }
        }
    }.getOrDefault(emptySet())

    private fun Cursor.toJson(): JSONObject = JSONObject().also { row ->
        for (index in 0 until columnCount) {
            if (isNull(index)) continue
            val value: Any = when (getType(index)) {
                Cursor.FIELD_TYPE_INTEGER -> getLong(index)
                Cursor.FIELD_TYPE_FLOAT -> getDouble(index)
                Cursor.FIELD_TYPE_STRING -> getString(index).take(MAX_FIELD_CHARS)
                else -> continue
            }
            row.put(getColumnName(index), value)
        }
    }

    private fun ok(
        tool: String,
        items: JSONArray,
        limit: Int,
        runningStateUnsupported: Boolean = false,
    ): String = JSONObject()
        .put("ok", true)
        .put("tool", tool)
        .put("items", items)
        .put("count", items.length())
        .put("truncated", items.length() == limit)
        .apply { if (runningStateUnsupported) put("running_state_unsupported", true) }
        .toString()

    private fun cleanupStaleSnapshots() {
        context.cacheDir.listFiles()?.filter { it.name.startsWith(SNAPSHOT_PREFIX) }?.forEach(File::delete)
    }

    private fun deleteSnapshot(snapshot: File) {
        listOf("", "-wal", "-shm", "-journal").forEach { File(snapshot.absolutePath + it).delete() }
    }

    private fun String.escapeLike(): String = replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
    private fun error(code: String, message: String): String = JSONObject().put("ok", false).put("code", code).put("message", message).toString()
    private fun sensitive(content: String) = AgentModelClient.ToolResult(content = content, sensitive = true)

    private data class DatabaseSource(val path: String, val maxBytes: Long, val unavailableMessage: String)

    private companion object {
        val snapshotLock = Any()
        const val SNAPSHOT_PREFIX = "eta-private-data-"
        const val MAX_FIELD_CHARS = 4_000
        const val DAY_MS = 24L * 60 * 60 * 1_000
        const val CLOCK_MAX_BYTES = 32L * 1024 * 1024
        const val CLOCK_UNAVAILABLE_MESSAGE = "时钟数据暂时不可访问（需要 Root，且系统时钟应用需已启动过）"
        /** 按优先级排列：小米 / 澎湃、AOSP、ColorOS、ColorOS 国际版。 */
        val CLOCK_DATABASES = listOf(
            "/data/user_de/{user}/com.android.deskclock/databases/alarms.db",
            "/data/data/{user}/com.android.deskclock/databases/alarms.db",
            "/data/user_de/{user}/com.coloros.alarmclock/databases/alarms.db",
            "/data/data/{user}/com.oplus.alarmclock/databases/alarms.db",
        )
        val CLIPBOARD_DATABASE = DatabaseSource(
            "/data/user/{user}/com.sohu.inputmethod.sogouoem/databases/clipboard_db",
            32L * 1024 * 1024,
            "当前输入法没有可访问的剪贴板历史",
        )
        val HEALTH_DATABASE = DatabaseSource(
            "/data/system_ce/{user}/healthconnect/healthconnect.db",
            256L * 1024 * 1024,
            "系统健康数据暂时不可访问",
        )
    }
}
