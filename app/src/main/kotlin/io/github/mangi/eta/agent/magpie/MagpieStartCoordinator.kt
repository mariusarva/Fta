package io.github.mangi.eta.agent.magpie

import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.core.AgentLogger
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 合并并发的按需拉起请求：同一时间仅运行一轮启动，
 * 单个调用方取消时立即解除阻塞而不中断其他仍在等待的请求。
 */
internal class MagpieStartCoordinator(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val logger: AgentLogger = AndroidAgentLogger,
) {
    private val lock = Any()
    private var inFlight: CompletableFuture<MagpieActionResult>? = null

    fun awaitStart(
        controller: AgentRunController,
        starter: suspend () -> MagpieActionResult,
    ): MagpieActionResult {
        controller.throwIfCancelled()
        val future = synchronized(lock) {
            inFlight?.takeIf { !it.isDone } ?: launchStartLocked(starter)
        }
        val latch = CountDownLatch(1)
        future.whenComplete { _, _ -> latch.countDown() }
        val cancelBinding = controller.register { latch.countDown() }
        try {
            controller.throwIfCancelled()
            latch.await()
            controller.throwIfCancelled()
            return future.getNow(MagpieActionResult.Failed("START_FAILED"))
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw AgentRunCancelledException()
        } finally {
            cancelBinding.close()
        }
    }

    private fun launchStartLocked(
        starter: suspend () -> MagpieActionResult,
    ): CompletableFuture<MagpieActionResult> {
        val future = CompletableFuture<MagpieActionResult>()
        inFlight = future
        val job = scope.launch {
            val outcome = try {
                starter()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                logger.warn(
                    "Magpie host action=auto_start outcome=failed errorType=${throwable.safeLogType()}",
                )
                MagpieActionResult.Failed("START_FAILED")
            }
            future.complete(outcome)
        }
        job.invokeOnCompletion {
            if (!future.isDone) {
                future.complete(MagpieActionResult.Failed("START_FAILED"))
            }
            synchronized(lock) {
                if (inFlight === future) inFlight = null
            }
        }
        return future
    }
}
