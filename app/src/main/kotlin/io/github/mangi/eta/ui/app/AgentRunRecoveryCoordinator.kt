package io.github.mangi.eta.ui.app

import android.content.Context
import io.github.mangi.eta.agent.model.AgentContextSnapshot
import io.github.mangi.eta.agent.model.AgentConversationCodec
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentRunCheckpointStore
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.RuntimeResultEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 用持久 checkpoint、终态 outbox 与 Runtime 活跃状态共同判定恢复动作。 */
internal object AgentRunRecoveryCoordinator {
    data class Completed(
        val result: AgentRuntimeWire.CompletedRun,
        val checkpoint: AgentRunCheckpointStore.Checkpoint?,
    )

    data class Plan(
        val completed: List<Completed>,
        val reattach: List<AgentRunCheckpointStore.Checkpoint>,
        val interrupted: List<AgentRunCheckpointStore.Checkpoint>,
    )

    /**
     * 按 `handoff_source = "agent_ui"` 独立拉取待恢复的主聊天终态结果，
     * 防止大量外部/后台 `handoff_source` 结果堆积在全局 `runtime_results` 队头时造成主聊天恢复饥饿。
     */
    suspend fun loadPendingUiCompletedRuns(
        context: Context,
        limit: Int = 16,
    ): List<AgentRuntimeWire.CompletedRun> = withContext(Dispatchers.IO) {
        val dao = EtaDatabase.get(context.applicationContext).runtimeRunDao()
        val headers = dao.pendingResultHeadersBySource(
            source = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
            limit = limit,
        )
        headers.mapNotNull { header ->
            dao.ownedResult(header.runId, header.handoffPayload)?.toCompletedRun()
        }
    }

    fun plan(
        checkpoints: List<AgentRunCheckpointStore.Checkpoint>,
        completedRuns: List<AgentRuntimeWire.CompletedRun>,
        activeStateKnown: Boolean,
        terminalStateKnown: Boolean,
        activeRunIds: Set<String>,
        locallyObservedRunIds: Set<String>,
        now: Long = System.currentTimeMillis(),
        staleThresholdMs: Long = DEFAULT_STALE_THRESHOLD_MS,
    ): Plan {
        val uiCheckpoints = checkpoints
            .filter { it.handoff.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
            .associateBy { it.runId }
        val completed = completedRuns
            .asSequence()
            .filter { it.handoff.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
            .filterNot { it.stableRunId in locallyObservedRunIds }
            .sortedBy { it.createdAt }
            .map { run -> Completed(run, uiCheckpoints[run.stableRunId]) }
            .toList()
        val completedRunIds = completed.mapTo(mutableSetOf()) { it.result.stableRunId }
        val unresolved = uiCheckpoints.values
            .filterNot { it.runId in locallyObservedRunIds || it.runId in completedRunIds }
            .sortedBy { it.createdAt }
        val active = if (activeStateKnown) unresolved.filter { it.runId in activeRunIds } else emptyList()

        val staleCutoff = now - staleThresholdMs
        return Plan(
            completed = completed,
            reattach = active,
            interrupted = if (activeStateKnown && terminalStateKnown) {
                unresolved.filterNot { it.runId in activeRunIds }
            } else {
                // Runtime 状态未知时只接管明确陈旧的 checkpoint，避免把仍在跑的 run 误判为中断。
                unresolved.filter { checkpoint ->
                    checkpoint.runId !in activeRunIds &&
                        maxOf(checkpoint.createdAt, checkpoint.updatedAt) <= staleCutoff
                }
            },
        )
    }

    const val DEFAULT_STALE_THRESHOLD_MS = 10L * 60L * 1000L

    internal val AgentRuntimeWire.CompletedRun.stableRunId: String
        get() = result.runId.ifBlank { handoff.id }

    private fun RuntimeResultEntity.toCompletedRun(): AgentRuntimeWire.CompletedRun {
        val decodedTranscript = AgentConversationCodec.decodeTranscript(transcriptJson).ifEmpty {
            if (!ok || content.isBlank()) {
                emptyList()
            } else {
                listOf(
                    AgentModelClient.ConversationMessage(
                        role = "assistant",
                        content = content,
                        reasoningContent = reasoningContent,
                    ),
                )
            }
        }
        return AgentRuntimeWire.CompletedRun(
            handoff = AgentRuntimeWire.EntryHandoff(
                id = handoffId,
                source = handoffSource,
                payload = handoffPayload,
                dismissEntrySurfaceOnForegroundOperation = dismissEntrySurface,
            ),
            result = AgentRuntimeWire.RunResult(
                runId = runId,
                ok = ok,
                content = content,
                error = error,
                reasoningContent = reasoningContent,
                contextSnapshot = AgentContextSnapshot.decode(contextSnapshotJson),
                operation = operation,
                rewriteTargetMessageId = rewriteTargetMessageId,
                transcript = decodedTranscript,
            ),
            createdAt = createdAt,
        )
    }
}
