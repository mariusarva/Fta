package io.github.mangi.eta.agent.storage

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 空间管理 M3：启动时自动清理。
 * 白名单之外绝不触碰（生成图片 / 工作区 / 对话数据库）。
 */
internal object StorageAutoClean {

    /** 白名单：只清这几条。 */
    private val WHITELIST = listOf(
        "logs" to "older_7d",
        "app_cache" to "clear",
        "linux_env" to "clear_artifacts",
        "magpie" to "clear_old",
    )

    private const val MIN_INTERVAL_MS = 24L * 60L * 60L * 1000L

    /** 自动清理入口：开关开启且距上次 ≥24h 才跑；跑完写 lastAutoCleanAt；返回总释放字节数。 */
    suspend fun maybeRun(context: Context): Long = withContext(Dispatchers.IO) {
        runCatching {
            val app = context.applicationContext ?: context
            if (!StorageUsageSettings.autoCleanEnabled(app)) return@runCatching 0L
            val now = System.currentTimeMillis()
            val last = StorageUsageSettings.lastAutoCleanAt(app)
            if (last > 0L && now - last < MIN_INTERVAL_MS) return@runCatching 0L
            var totalFreed = 0L
            WHITELIST.forEach { (categoryId, actionId) ->
                val outcome = runCatching {
                    StorageUsageCleaner.clean(app, categoryId, actionId)
                }.getOrNull()
                if (outcome != null) {
                    totalFreed += outcome.freedBytes.coerceAtLeast(0L)
                }
            }
            StorageUsageSettings.setLastAutoCleanAt(app, now)
            totalFreed
        }.getOrDefault(0L)
    }
}
