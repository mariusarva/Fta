package io.github.mangi.eta.ui.components

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * 系统 Photo Picker 选图失败时的降级通道（移植 eta-flat v4.2.1）：
 * 识别 `content://media/picker/...` 这类系统相册 URI，读取失败时通知选图入口弹出
 * 「改用文件选择器」的对话框，避免用户只看到一句读图失败。
 */
internal object PhotoPickerFallback {
    private val mutableEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val events: SharedFlow<Unit> = mutableEvents.asSharedFlow()

    fun notify(): Boolean = mutableEvents.tryEmit(Unit)

    fun isSystemPhotoPickerUri(rawUri: String): Boolean {
        val normalized = rawUri.trim().lowercase()
        if (!normalized.startsWith("content://")) return false
        val afterScheme = normalized.removePrefix("content://")
        val authority = afterScheme.substringBefore('/')
        val path = "/" + afterScheme.substringAfter('/', "")
        return (authority == "media" || authority.endsWith(".media")) &&
            (path.startsWith("/picker/") || path.startsWith("/picker_get_content/"))
    }
}
