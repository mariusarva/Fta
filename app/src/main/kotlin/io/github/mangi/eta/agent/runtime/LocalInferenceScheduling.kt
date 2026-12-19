package io.github.mangi.eta.agent.runtime

import android.content.Context
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

/** 本地模型推理调度：Fta 精简版，只保留 warmUp / stopModel 与活动状态快照。 */
internal object LocalInferenceScheduling {
    @Volatile private var context: Context? = null
    private val active = ConcurrentHashMap<String, AgentRunController>()

    @Synchronized
    fun initialize(value: Context) {
        context = value.applicationContext
    }

    fun pressureChanged() {}
    fun foregroundBusy(): Boolean = active.isNotEmpty()
    fun snapshot(): JSONObject = JSONObject().put("active", active.keys.toList())

    suspend fun <T> warmUp(modelId: String, automatic: Boolean, block: suspend () -> T): T {
        val controller = AgentRunController()
        active[modelId] = controller
        try {
            return block()
        } catch (failure: AgentRunCancelledException) {
            throw kotlinx.coroutines.CancellationException("Local model warmup cancelled", failure)
        } finally {
            active.remove(modelId, controller)
        }
    }

    fun stopModel(modelId: String): AutoCloseable {
        val owners = active.filterKeys { it == modelId }.values.toList()
        owners.forEach { it.cancel() }
        val closed = AtomicBoolean(false)
        return AutoCloseable { if (closed.compareAndSet(false, true)) owners.forEach { it.cancel() } }
    }
}
