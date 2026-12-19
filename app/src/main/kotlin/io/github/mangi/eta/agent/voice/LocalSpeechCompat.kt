package io.github.mangi.eta.agent.voice

import io.github.mangi.eta.data.model.SpeechSettings
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** 本地文本模型接入时保留的最小语音模型占位：Fta 暂无 Nexo 的本地语音包注册体系。 */
internal enum class LocalSpeechKind { TTS, ASR }

internal data class SpeechModelSpec(
    val kind: LocalSpeechKind,
    val root: File,
)

internal object SpeechModelPackage {
    fun isArchive(name: String): Boolean =
        name.endsWith(".zip", ignoreCase = true) || name.endsWith(".onnx", ignoreCase = true)

    fun inspect(root: File): SpeechModelSpec? = null

    fun findImportRoot(directory: File): SpeechModelSpec? = null

    /** 通用 zip 解包（MNN 模型包导入也走这里）：防路径穿越、限制体积。 */
    fun extract(
        input: InputStream,
        name: String,
        target: File,
        maxBytes: Long,
        checkActive: () -> Unit = {},
    ): File {
        if (!target.exists()) target.mkdirs()
        val root = target.canonicalFile
        var total = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                checkActive()
                val entry = zip.nextEntry ?: break
                val out = File(root, entry.name).canonicalFile
                require(out.path.startsWith(root.path + File.separator) || out == root) {
                    "压缩包包含非法路径：${entry.name}"
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { stream ->
                        val buf = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            checkActive()
                            val n = zip.read(buf)
                            if (n < 0) break
                            total += n
                            require(total <= maxBytes) { "模型包超过允许体积上限" }
                            stream.write(buf, 0, n)
                        }
                    }
                }
            }
        }
        val children = root.listFiles().orEmpty()
        return if (children.size == 1 && children[0].isDirectory) children[0] else root
    }

    fun directoryHash(root: File): String = root.name

    fun directorySize(root: File): Long =
        root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

internal object LocalSpeechRuntime {
    val states: Map<String, Any> get() = emptyMap()
    fun initialize(context: android.content.Context) {}
    suspend fun warmUp(settings: SpeechSettings, kind: LocalSpeechKind) {}
    suspend fun stop(recordId: String) {}
    suspend fun whileStopped(recordId: String, block: suspend () -> Unit) { block() }
    fun releaseForMemory(setting: Int) {}
}

internal fun localSpeechKind(record: io.github.mangi.eta.data.repository.LocalModelRecord): LocalSpeechKind? = null
