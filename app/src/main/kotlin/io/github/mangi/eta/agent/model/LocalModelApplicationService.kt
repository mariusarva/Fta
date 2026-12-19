package io.github.mangi.eta.agent.model

import android.content.Context
import io.github.mangi.eta.agent.runtime.LocalInferenceScheduling
import io.github.mangi.eta.data.repository.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** 现有 UI 与启动入口共用同一组原生运行时句柄和模型槽位（Fta 精简版：仅文本/向量模型）。 */
internal class LocalModelApplicationService(
    private val registerTextAction: suspend (String) -> Any? = { LocalModelRepository.activateBuiltInRuntime(it) },
    private val selectBuiltInRuntimeAction: suspend (String, Long) -> Any? = { id, revision ->
        LocalModelRepository.selectBuiltInRuntime(id, revision)
    },
    private val readSelectionRevision: suspend () -> Long = { 0L },
) {
    val embeddingState get() = LocalEmbeddingRuntime.state

    private fun appContext(): Context = LocalModelRepository.applicationContextOrThrow()

    suspend fun startEmbedding(record: LocalModelRecord) {
        val context = appContext()
        NexoLocalEngines.bindContext(context)
        LocalEmbeddingRuntime.warmUp(context, record)
    }

    suspend fun embed(
        recordId: String,
        text: String,
        requestId: String = UUID.randomUUID().toString(),
    ): LocalEmbeddingResult {
        val record = LocalModelRepository.record(recordId) ?: throw IllegalArgumentException("本地向量模型记录不存在")
        return LocalEmbeddingRuntime.embed(appContext(), record, text, requestId)
    }

    suspend fun stopEmbedding(recordId: String) {
        stopIsolatedEngine(LocalEngineKind.EMBEDDING, recordId)
    }

    /** Make the model available without loading it or changing the default selection. */
    suspend fun registerText(recordId: String) = registerTextAction(recordId)

    suspend fun refreshCatalog(context: Context) {
        withContext(Dispatchers.IO) { LocalModelRepository.init(context.applicationContext) }
        LocalModelRepository.refresh()
    }

    suspend fun benchmark(record: LocalModelRecord) {
        val result = LocalModelPerformanceMonitor.benchmark(record)
        LocalModelRepository.recordBenchmark(record.id, result)
    }

    private companion object { val textSelectionIntent = AtomicLong() }

    suspend fun startText(record: LocalModelRecord, automatic: Boolean = false): LocalModelRuntimeSnapshot {
        val ticket = textSelectionIntent.incrementAndGet()
        registerText(record.id)
        return loadText(record) {
            if (textSelectionIntent.get() != ticket) {
                throw CancellationException("Local model start superseded")
            }
        }
    }

    /** Explicitly promotes a built-in local text model to the global primary chat model. */
    suspend fun setAsPrimary(record: LocalModelRecord) {
        val revision = readSelectionRevision()
        val registered = record.runtime in setOf(
            LocalModelRuntime.BUILT_IN_LITERT_LM,
            LocalModelRuntime.BUILT_IN_LLAMA_CPP,
            LocalModelRuntime.BUILT_IN_MNN,
        ) && record.boundProviderId != null && record.boundModelSelectionId != null
        if (!registered) registerText(record.id)
        selectBuiltInRuntimeAction(record.id, revision)
    }

    private suspend fun loadText(
        record: LocalModelRecord,
        beforeLoad: suspend () -> Unit,
    ): LocalModelRuntimeSnapshot {
        val kind = NexoLocalEngines.textEngineKindFor(record.format)
            ?: throw IllegalArgumentException("LOCAL_TEXT_FORMAT_UNSUPPORTED")
        return LocalInferenceScheduling.warmUp(record.id, automatic = false) {
            beforeLoad()
            NexoLocalEngines.arbiter.acquireText(kind, record.id, NativeLaunchKind.USER)
            LocalModelRepository.runtime.value
        }
    }

    suspend fun stop(record: LocalModelRecord) {
        if ("embedding" in record.outputModalities) {
            stopIsolatedEngine(LocalEngineKind.EMBEDDING, record.id)
            return
        }
        val kind = NexoLocalEngines.textEngineKindFor(record.format) ?: return
        stopIsolatedEngine(kind, record.id)
    }

    private suspend fun stopIsolatedEngine(kind: LocalEngineKind, recordId: String) {
        val capturedPid = NexoLocalEngines.activeHostPid(kind, recordId)
        var completed = false
        try {
            LocalInferenceScheduling.stopModel(recordId).use {
                withContext(Dispatchers.IO) {
                    withTimeout(5_000) {
                        NexoLocalEngines.arbiter.stop(kind, recordId)
                    }
                }
            }
            completed = true
        } finally {
            withContext(NonCancellable) {
                val currentPid = NexoLocalEngines.activeHostPid(kind, recordId)
                val pidToReap = capturedPid ?: currentPid
                if (pidToReap != null && (!completed || currentPid == pidToReap)) {
                    LocalHostProcessReaper.reap(pidToReap)
                }
            }
        }
    }

    suspend fun delete(context: Context, record: LocalModelRecord) {
        if ("embedding" in record.outputModalities) {
            LocalInferenceScheduling.stopModel(record.id).use {
                LocalEmbeddingRuntime.stop(record.id)
                LocalModelRepository.delete(context, record.id)
            }
        } else {
            LocalInferenceScheduling.stopModel(record.id).use {
                stop(record)
                LocalModelRepository.delete(context, record.id)
            }
        }
    }
}
