package io.github.mangi.eta.agent.proactive

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.provider.CalendarContract
import io.github.mangi.eta.agent.device.AgentNotificationHistoryService
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 主动助手设置/提案/摘要与调度（精简移植自 Nexo Proactive*）。 */
internal data class ProactiveSettings(
    val enabled: Boolean = false,
    val digestHour: Int = 8,
    val digestMinute: Int = 30,
    val dndStartMinutes: Int = 23 * 60,
    val dndEndMinutes: Int = 7 * 60,
    val lastDigestAt: Long = 0L,
    val lastDigestText: String = "",
)

internal data class ProactiveProposal(
    val id: String,
    val kind: String,
    val title: String,
    val detail: String,
    val createdAt: Long,
)

internal data class ProactiveDigestResult(
    val text: String,
    val proposals: List<ProactiveProposal>,
    val notificationCount: Int,
    val importantCount: Int,
    val eventCount: Int,
)

internal object ProactiveAssistant {
    private const val PREFS = "eta_proactive"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HOUR = "digest_hour"
    private const val KEY_MINUTE = "digest_minute"
    private const val KEY_DND_START = "dnd_start"
    private const val KEY_DND_END = "dnd_end"
    private const val KEY_LAST_AT = "last_digest_at"
    private const val KEY_LAST_TEXT = "last_digest_text"
    private const val KEY_PROPOSALS = "proposals"
    private const val CHANNEL_ID = "eta_proactive"
    private const val NOTIFY_ID = 0x0F71
    private const val REQUEST_CODE = 0x0F7A
    private const val ACTION_DIGEST = "io.github.mangi.eta.action.PROACTIVE_DIGEST"
    private const val DB_NAME = "eta_notification_history.db"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadSettings(context: Context): ProactiveSettings {
        val p = prefs(context)
        return ProactiveSettings(
            enabled = p.getBoolean(KEY_ENABLED, false),
            digestHour = p.getInt(KEY_HOUR, 8).coerceIn(0, 23),
            digestMinute = p.getInt(KEY_MINUTE, 30).coerceIn(0, 59),
            dndStartMinutes = p.getInt(KEY_DND_START, 23 * 60).coerceIn(0, 1439),
            dndEndMinutes = p.getInt(KEY_DND_END, 7 * 60).coerceIn(0, 1439),
            lastDigestAt = p.getLong(KEY_LAST_AT, 0L),
            lastDigestText = p.getString(KEY_LAST_TEXT, "").orEmpty(),
        )
    }

    fun saveSettings(context: Context, settings: ProactiveSettings) {
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, settings.enabled)
            .putInt(KEY_HOUR, settings.digestHour)
            .putInt(KEY_MINUTE, settings.digestMinute)
            .putInt(KEY_DND_START, settings.dndStartMinutes)
            .putInt(KEY_DND_END, settings.dndEndMinutes)
            .putLong(KEY_LAST_AT, settings.lastDigestAt)
            .putString(KEY_LAST_TEXT, settings.lastDigestText)
            .apply()
    }

    fun loadProposals(context: Context): List<ProactiveProposal> = runCatching {
        val raw = prefs(context).getString(KEY_PROPOSALS, null) ?: return emptyList()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            ProactiveProposal(
                id = o.optString("id"),
                kind = o.optString("kind"),
                title = o.optString("title"),
                detail = o.optString("detail"),
                createdAt = o.optLong("created_at"),
            )
        }
    }.getOrDefault(emptyList())

    fun saveProposals(context: Context, proposals: List<ProactiveProposal>) {
        val arr = JSONArray()
        proposals.take(50).forEach { p ->
            arr.put(JSONObject().put("id", p.id).put("kind", p.kind).put("title", p.title)
                .put("detail", p.detail).put("created_at", p.createdAt))
        }
        prefs(context).edit().putString(KEY_PROPOSALS, arr.toString()).apply()
    }

    fun removeProposal(context: Context, id: String) {
        saveProposals(context, loadProposals(context).filterNot { it.id == id })
    }

    fun notificationAccessGranted(context: Context): Boolean =
        runCatching { AgentNotificationHistoryService.isEnabled(context) }.getOrDefault(false)

    private data class RecentNotification(
        val packageName: String,
        val title: String,
        val text: String,
        val postedAt: Long,
    )

    private fun readRecentNotifications(context: Context, sinceMs: Long, limit: Int = 200): List<RecentNotification> {
        val file = context.getDatabasePath(DB_NAME)
        if (!file.isFile) return emptyList()
        val db = runCatching { SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY) }.getOrNull()
            ?: return emptyList()
        val out = mutableListOf<RecentNotification>()
        runCatching {
            db.rawQuery(
                "SELECT package_name,title,text,posted_at FROM notification_history WHERE posted_at>=? ORDER BY posted_at DESC LIMIT ?",
                arrayOf(sinceMs.toString(), limit.toString()),
            ).use { c ->
                while (c.moveToNext()) {
                    out += RecentNotification(
                        packageName = c.getString(0).orEmpty(),
                        title = c.getString(1).orEmpty(),
                        text = c.getString(2).orEmpty(),
                        postedAt = c.getLong(3),
                    )
                }
            }
        }
        runCatching { db.close() }
        return out
    }

    private enum class Category(val label: String) {
        MESSAGE("消息"), FINANCE("金融/账单"), TRAVEL("出行/快递"), CALENDAR("日程/提醒"),
        SYSTEM("系统"), IMPORTANT("重要"), PROMO("推广"), OTHER("其他"),
    }

    private val promoWords = listOf("优惠", "促销", "秒杀", "折扣", "活动", "红包", "领券", "推荐", "上新", "直播", "广告")
    private val financeWords = listOf("银行", "入账", "支出", "消费", "账单", "还款", "转账", "余额", "支付", "扣款")
    private val travelWords = listOf("快递", "取件", "航班", "车票", "行程", "出行", "打车", "航班", "高铁", "火车", "酒店", "配送")
    private val calendarWords = listOf("会议", "提醒", "日程", "待办", "截止", "预约", "面试", "打卡")
    private val messagePackages = setOf("com.tencent.mm", "com.tencent.mobileqq", "com.android.mms", "com.google.android.apps.messaging")

    private fun classify(packageName: String, title: String, text: String): Category {
        val body = "$title $text".lowercase()
        if (promoWords.any { body.contains(it) }) return Category.PROMO
        if (packageName in messagePackages) return Category.MESSAGE
        if (financeWords.any { body.contains(it) }) return Category.FINANCE
        if (travelWords.any { body.contains(it) }) return Category.TRAVEL
        if (calendarWords.any { body.contains(it) }) return Category.CALENDAR
        if (packageName.startsWith("android") || packageName.contains("systemui")) return Category.SYSTEM
        if (packageName.contains("mail") || packageName.contains("outlook") || packageName.contains("gmail")) return Category.IMPORTANT
        return Category.OTHER
    }

    private data class CalendarEvent(val title: String, val startMs: Long, val endMs: Long)

    private fun readTodayCalendarEvents(context: Context, now: Long): List<CalendarEvent> {
        return runCatching {
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0)
            val dayStart = cal.timeInMillis
            cal.add(Calendar.DAY_OF_YEAR, 1)
            val dayEnd = cal.timeInMillis
            val projection = arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND)
            val uri = CalendarContract.Events.CONTENT_URI.buildUpon().appendQueryParameter("begin", dayStart.toString())
                .appendQueryParameter("end", dayEnd.toString()).build()
            val out = mutableListOf<CalendarEvent>()
            context.contentResolver.query(uri, projection, null, null, "${CalendarContract.Events.DTSTART} ASC")?.use { c ->
                while (c.moveToNext() && out.size < 20) {
                    val title = c.getString(0).orEmpty()
                    val start = c.getLong(1)
                    val end = c.getLong(2)
                    if (title.isNotBlank() && start in dayStart until dayEnd) out += CalendarEvent(title, start, end)
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    fun isInDndWindow(settings: ProactiveSettings, now: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val start = settings.dndStartMinutes
        val end = settings.dndEndMinutes
        if (start == end) return false
        return if (start < end) minutes in start until end else (minutes >= start || minutes < end)
    }

    fun buildDigest(context: Context, now: Long = System.currentTimeMillis(), save: Boolean = true): ProactiveDigestResult {
        val settings = loadSettings(context)
        val since = if (settings.lastDigestAt > 0L) maxOf(settings.lastDigestAt, now - 24L * 60 * 60 * 1000) else now - 24L * 60 * 60 * 1000
        val notifications = readRecentNotifications(context, since)
        val events = readTodayCalendarEvents(context, now)
        val dateFmt = SimpleDateFormat("MM月dd日 HH:mm", Locale.CHINA)
        val timeFmt = SimpleDateFormat("HH:mm", Locale.CHINA)

        val grouped = notifications.groupBy { classify(it.packageName, it.title, it.text) }
        val importantCats = listOf(Category.MESSAGE, Category.FINANCE, Category.TRAVEL, Category.CALENDAR, Category.IMPORTANT)
        val important = notifications.filter { classify(it.packageName, it.title, it.text) in importantCats }

        val sb = StringBuilder()
        val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        val greeting = when (hour) {
            in 5..10 -> "早上好"
            in 11..13 -> "中午好"
            in 14..18 -> "下午好"
            else -> "晚上好"
        }
        sb.appendLine("$greeting，这是 ${dateFmt.format(Date(now))} 的主动摘要。")
        sb.appendLine()
        sb.appendLine("【今日日程】${events.size} 项")
        if (events.isEmpty()) sb.appendLine("- 今天暂无日程")
        else events.take(6).forEach { sb.appendLine("- ${timeFmt.format(Date(it.startMs))} ${it.title}") }
        sb.appendLine()
        sb.appendLine("【近期通知】${notifications.size} 条（${dateFmt.format(Date(since))} 起）")
        if (notifications.isEmpty()) {
            sb.appendLine("- 没有新通知（需授予通知使用权；当前${if (notificationAccessGranted(context)) "已授权" else "未授权"}）")
        } else {
            grouped.entries.sortedByDescending { it.value.size }.take(6).forEach { (cat, items) ->
                sb.appendLine("- ${cat.label}：${items.size} 条")
            }
            if (important.isNotEmpty()) {
                sb.appendLine()
                sb.appendLine("【值得关注】")
                important.take(5).forEach { n ->
                    val line = listOf(n.title, n.text).filter { it.isNotBlank() }.joinToString("：").take(80)
                    sb.appendLine("- $line")
                }
            }
        }

        val proposals = mutableListOf<ProactiveProposal>()
        if (important.isNotEmpty()) {
            val detail = important.take(3).joinToString("\n") { n ->
                listOf(n.title, n.text).filter { it.isNotBlank() }.joinToString("：").take(100)
            }
            proposals += proposal("notifications", "重要通知摘要（${important.size} 条）", detail, now)
        }
        events.firstOrNull { it.startMs >= now && it.startMs - now <= 2 * 60 * 60 * 1000 }?.let { ev ->
            proposals += proposal("calendar", "即将开始的日程：${ev.title}", "开始时间 ${timeFmt.format(Date(ev.startMs))}", now)
        }
        notifications.groupBy { it.packageName }.filter { it.value.size >= 3 }.entries.firstOrNull()?.let { (pkg, items) ->
            proposals += proposal("repeated", "$pkg 有 ${items.size} 条通知", items.take(3).joinToString("；") { it.title.ifBlank { it.text } }.take(120), now)
        }

        val text = sb.toString().trim()
        if (save) {
            val existing = loadProposals(context).toMutableList()
            val existingIds = existing.map { it.id }.toMutableSet()
            proposals.forEach { if (existingIds.add(it.id)) existing.add(0, it) }
            saveProposals(context, existing)
            saveSettings(context, settings.copy(lastDigestAt = now, lastDigestText = text))
        }
        return ProactiveDigestResult(text, proposals, notifications.size, important.size, events.size)
    }

    private fun proposal(kind: String, title: String, detail: String, now: Long): ProactiveProposal =
        ProactiveProposal(
            id = "$kind:${title.hashCode()}:${now / (24L * 60 * 60 * 1000)}",
            kind = kind, title = title, detail = detail, createdAt = now,
        )

    fun refreshSchedule(context: Context) {
        val app = context.applicationContext
        val settings = loadSettings(app)
        val manager = app.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(app)
        if (!settings.enabled) {
            runCatching { manager.cancel(pi) }
            return
        }
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, settings.digestHour)
            set(Calendar.MINUTE, settings.digestMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now + 60_000L) add(Calendar.DAY_OF_YEAR, 1)
        }
        runCatching {
            val exact = runCatching { manager.canScheduleExactAlarms() }.getOrDefault(false)
            if (exact) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, ProactiveReceiver::class.java).setAction(ACTION_DIGEST),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun handleDigestAlarm(context: Context) {
        val app = context.applicationContext
        val settings = loadSettings(app)
        if (!settings.enabled) return
        val result = buildDigest(app)
        if (!isInDndWindow(settings, System.currentTimeMillis())) {
            postDigestNotification(app, result.text)
        }
        refreshSchedule(app)
    }

    private fun postDigestNotification(context: Context, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "主动助手", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "每日主动摘要与提案提醒"
            }
            manager.createNotificationChannel(channel)
        }
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val contentIntent = launch?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val preview = text.lineSequence().filter { it.isNotBlank() }.take(4).joinToString("\n").take(180)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            android.app.Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            android.app.Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("主动助手 · 每日摘要")
            .setContentText(preview.lineSequence().firstOrNull().orEmpty())
            .setStyle(android.app.Notification.BigTextStyle().bigText(preview))
            .setAutoCancel(true)
            .apply { if (contentIntent != null) setContentIntent(contentIntent) }
            .build()
        runCatching { manager.notify(NOTIFY_ID, notification) }
    }
}
