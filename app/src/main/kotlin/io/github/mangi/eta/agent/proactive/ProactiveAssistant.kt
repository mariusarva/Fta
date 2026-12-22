package io.github.mangi.eta.agent.proactive

import io.github.mangi.eta.ui.icon.AppIconManager
import io.github.mangi.eta.R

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
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.runBlocking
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
    val llmSummaryEnabled: Boolean = false,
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
    private const val KEY_LLM_SUMMARY = "llm_summary"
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
            llmSummaryEnabled = p.getBoolean(KEY_LLM_SUMMARY, false),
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
            .putBoolean(KEY_LLM_SUMMARY, settings.llmSummaryEnabled)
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

    private data class ExtractedInfo(val kind: String, val label: String, val value: String)

    private val pickupCodeRegex = Regex("(?:取件码|提货码|取货码)[^A-Za-z0-9]{0,6}([A-Za-z0-9-]{3,16})", RegexOption.IGNORE_CASE)
    private val amountRegex = Regex("[¥￥]\\s*(\\d+(?:\\.\\d{1,2})?)|(\\d+(?:\\.\\d{1,2})?)\\s*元")
    private val flightRegex = Regex("(?:航班号?)[^A-Z0-9]{0,4}([A-Z0-9]{2}\\d{3,4})", RegexOption.IGNORE_CASE)
    private val trainRegex = Regex("(?:车次)[^A-Z0-9]{0,4}([GDCZTK]\\d{1,4})", RegexOption.IGNORE_CASE)
    private val timeRegex = Regex("(?:今天|明天|后天)?\\s*(\\d{1,2}[:：]\\d{2})")
    private val travelContext = listOf("航班", "车次", "检票", "登机", "出发", "行程", "酒店", "预约")

    /** 通知结构化提取：取件码/金额/航班车次/时间；验证码通知直接跳过，避免落摘要。 */
    private fun extractInfo(packageName: String, title: String, text: String): List<ExtractedInfo> {
        val body = "$title $text"
        if (body.contains("验证码") || body.contains("校验码") || body.contains("动态码")) return emptyList()
        val out = mutableListOf<ExtractedInfo>()
        pickupCodeRegex.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let {
            out += ExtractedInfo("pickup", "取件码", it)
        }
        amountRegex.find(body)?.let { m ->
            val amount = m.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?: m.groupValues.getOrNull(2).orEmpty()
            if (amount.isNotBlank()) out += ExtractedInfo("amount", "金额", "$amount 元")
        }
        flightRegex.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let {
            out += ExtractedInfo("travel", "航班", it)
        }
        trainRegex.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let {
            out += ExtractedInfo("travel", "车次", it)
        }
        if (travelContext.any { body.contains(it, ignoreCase = true) } || calendarWords.any { body.contains(it) }) {
            timeRegex.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let {
                out += ExtractedInfo("time", "时间", it.replace('：', ':'))
            }
        }
        return out
    }

    private fun appLabel(pkg: String): String = when (pkg) {
        "com.tencent.mm" -> "微信"
        "com.tencent.mobileqq" -> "QQ"
        "com.android.mms", "com.google.android.apps.messaging" -> "短信"
        "com.eg.android.alipaygphone" -> "支付宝"
        "com.taobao.taobao" -> "淘宝"
        "com.jingdong.app.mall" -> "京东"
        "com.sina.weibo" -> "微博"
        "com.ss.android.ugc.aweme" -> "抖音"
        else -> pkg.substringAfterLast('.').ifBlank { pkg }
    }

    /** 例程推断：用近 7 天通知时间分布 + 常用应用，给出活跃时段/安静时段建议。 */
    private fun inferRoutine(context: Context, now: Long): List<String> {
        val week = readRecentNotifications(context, now - 7L * 24 * 60 * 60 * 1000, 2000)
        if (week.size < 10) return listOf("近 7 天通知样本不足（${week.size} 条），继续积累后可给出例程建议")
        val byHour = IntArray(24)
        val byPackage = mutableMapOf<String, Int>()
        val cal = Calendar.getInstance()
        week.forEach { n ->
            cal.timeInMillis = n.postedAt
            byHour[cal.get(Calendar.HOUR_OF_DAY)]++
            if (n.packageName.isNotBlank()) byPackage[n.packageName] = (byPackage[n.packageName] ?: 0) + 1
        }
        val peakHour = byHour.indices.maxByOrNull { byHour[it] } ?: 0
        val quietRun = longestQuietHours(byHour)
        val out = mutableListOf<String>()
        val peakStart = "%02d:00".format(peakHour)
        val peakEnd = "%02d:00".format((peakHour + 1) % 24)
        val avgPerDay = "%.1f".format(byHour[peakHour] / 7.0)
        out += "通知高峰时段约 $peakStart-$peakEnd（该小时均值 $avgPerDay 条）"
        if (quietRun != null) {
            val qStart = "%02d:00".format(quietRun.first)
            val qEnd = "%02d:00".format(quietRun.second)
            out += "通知最少时段约 $qStart-$qEnd，适合作为免打扰候选"
        }
        byPackage.entries.sortedByDescending { it.value }.take(3).forEach { (pkg, count) ->
            out += "常用来源：${appLabel(pkg)}（近 7 天 $count 条）"
        }
        return out
    }

    private fun longestQuietHours(byHour: IntArray): Pair<Int, Int>? {
        var bestStart = -1
        var bestLen = 0
        // 从 22 点开始环形扫描 24 小时，优先识别夜间
        var runStart = -1
        var runLen = 0
        for (offset in 0 until 24) {
            val h = (22 + offset) % 24
            if (byHour[h] <= 1) {
                if (runLen == 0) runStart = h
                runLen++
                if (runLen > bestLen) {
                    bestLen = runLen
                    bestStart = runStart
                }
            } else {
                runLen = 0
            }
        }
        if (bestLen < 3 || bestStart < 0) return null
        val end = (bestStart + bestLen) % 24
        return bestStart to end
    }

    private fun llmEnhanceSummary(context: Context, localText: String): String? {
        return runCatching {
            val config = runBlocking { RuntimeConfigRepository.currentRuntimeConfig() } ?: return null
            val prompt = "请把下面的主动助手本地摘要整理成简洁自然的中文要点，保留数字、时间、取件码、车次和金额，不要编造事实，不要调用工具，不要添加寒暄：\n\n$localText"
            val response = AgentModelClient.complete(
                config = config,
                prompt = prompt,
                toolExecutor = AgentModelClient.ToolExecutor {
                    AgentModelClient.ToolResult(content = OTP_PLACEHOLDER_RESULT)
                },
                sessionChatOnly = true,
                operationId = "proactive-digest-${System.currentTimeMillis()}",
            )
            response.content.trim().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private const val OTP_PLACEHOLDER_RESULT = "{\"ok\":false,\"error\":\"tools disabled\"}"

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
        val extracted = notifications.flatMap { n -> extractInfo(n.packageName, n.title, n.text) }.distinctBy { it.kind + it.value }
        val routineLines = inferRoutine(context, now)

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

        if (extracted.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("【通知提取】")
            extracted.take(8).forEach { sb.appendLine("- ${it.label}：${it.value}") }
        }
        sb.appendLine()
        sb.appendLine("【例程观察】")
        routineLines.forEach { sb.appendLine("- $it") }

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
            proposals += proposal("repeated", "${appLabel(pkg)} 有 ${items.size} 条通知", items.take(3).joinToString("；") { it.title.ifBlank { it.text } }.take(120), now)
        }
        extracted.filter { it.kind == "pickup" }.take(2).forEach { info ->
            proposals += proposal("pickup", "待取快递：${info.value}", "从近期通知提取到取件码", now)
        }
        extracted.filter { it.kind == "travel" }.take(2).forEach { info ->
            proposals += proposal("travel", "出行信息：${info.label} ${info.value}", "从近期通知提取到行程信息", now)
        }
        val routineQuiet = routineLines.firstOrNull { it.contains("免打扰") }
        if (routineQuiet != null) {
            proposals += proposal("routine", "例程建议", routineQuiet, now)
        }

        var text = sb.toString().trim()
        if (settings.llmSummaryEnabled) {
            llmEnhanceSummary(context, text)?.let { enhanced ->
                text = enhanced + "\n\n（由当前模型润色）"
            }
        }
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
            .setSmallIcon(AppIconManager.currentNotificationSmallIcon(context))
            .setLargeIcon(AppIconManager.squareNotificationLargeIcon(context))
            .setColor(0xFFFFFFFF.toInt())
            .setContentTitle("主动助手 · 每日摘要")
            .setContentText(preview.lineSequence().firstOrNull().orEmpty())
            .setStyle(android.app.Notification.BigTextStyle().bigText(preview))
            .setAutoCancel(true)
            .apply { if (contentIntent != null) setContentIntent(contentIntent) }
            .build()
        runCatching { manager.notify(NOTIFY_ID, notification) }
    }
}
