package io.github.mangi.eta.data.repository

import android.content.Context
import io.github.mangi.eta.agent.storage.StorageUsageScanner
import io.github.mangi.eta.agent.storage.StorageUsageSettings
import io.github.mangi.eta.agent.storage.StorageUsageSnapshot
import java.time.LocalDate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 空间占用快照的内存缓存。
 *
 * 并发调用串行化（Mutex）；[snapshot] 默认命中缓存，[snapshot] 传 force = true 重扫。
 */
internal object StorageUsageRepository {

    const val CACHE_TTL_MS = 5 * 60 * 1000L

    @Volatile
    private var cached: StorageUsageSnapshot? = null

    @Volatile
    private var appContext: Context? = null

    private val mutex = Mutex()

    fun attach(context: Context) {
        if (appContext == null) appContext = context.applicationContext ?: context
    }

    fun peek(): StorageUsageSnapshot? = cached

    fun isStale(): Boolean = cached?.let {
        System.currentTimeMillis() - it.scannedAtMs > CACHE_TTL_MS
    } ?: true

    suspend fun snapshot(force: Boolean = false): StorageUsageSnapshot {
        val hit = cached
        if (hit != null && !force) return hit
        return mutex.withLock {
            val again = cached
            if (again != null && !force) return@withLock again
            val context = appContext ?: throw IllegalStateException("StorageUsageRepository 未初始化")
            val fresh = StorageUsageScanner.scan(context)
            runCatching {
                StorageUsageSettings.recordUsage(
                    context,
                    LocalDate.now().toString(),
                    fresh.totalBytes,
                    fresh.volumeFreeBytes,
                )
            }
            cached = fresh
            fresh
        }
    }

    fun clearCache() {
        cached = null
    }
}
