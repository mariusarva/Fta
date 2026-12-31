package io.github.mangi.eta.agent.terminal.linux

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Debian/Alpine 及包档案、APK 工具链安装共用一把全局包管理锁，避免并发 apt/apk 互相抢占 dpkg 锁。 */
internal object LinuxAptGate {
    private val mutex = Mutex()

    suspend fun <T> withAptLock(block: suspend () -> T): T = mutex.withLock { block() }
}
