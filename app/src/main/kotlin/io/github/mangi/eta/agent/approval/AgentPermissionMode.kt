package io.github.mangi.eta.agent.approval

import android.content.Context

/**
 * 三档审批模式。
 *
 * 参考 Nexo 的 AgentPermissionMode（wireValue 保持一致，便于以后互通），
 * 但存储走独立 SharedPreferences，不动 [io.github.mangi.eta.config.Prefs] 的既有键。
 */
internal enum class AgentPermissionMode(
    val wireValue: String,
    val label: String,
    val summary: String,
) {
    FULL_ACCESS(
        wireValue = "full_access",
        label = "完全访问",
        summary = "除硬红线外不打断，适合自己长期使用的设备",
    ),
    SMART_APPROVAL(
        wireValue = "smart_approval",
        label = "智能审批",
        summary = "只读放行，写入、破坏性、凭据与系统操作先问你",
    ),
    MANUAL_APPROVAL(
        wireValue = "manual_approval",
        label = "手动审批",
        summary = "除纯读取外，每次工具调用都要你点确认",
    ),
    ;

    companion object {
        fun fromWire(value: String?): AgentPermissionMode =
            entries.firstOrNull { it.wireValue == value } ?: SMART_APPROVAL
    }
}

/** 审批模式的持久化。独立 prefs 文件，避免与既有配置键冲突。 */
internal object ApprovalSettings {
    private const val FILE = "eta_approval"
    private const val KEY_MODE = "permission_mode"
    private const val KEY_LAST_GRANT_REVISION = "last_grant_revision"

    /**
     * 每次都直接读 SharedPreferences，不做进程内缓存。
     *
     * 之前缓存过一份，导致改了配置（设置页之外，比如脚本或调试）必须重启 App 才生效，
     * 测试时只能靠 force-stop 杀进程——SharedPreferences 自己就有内存缓存，这里再缓一层没有收益。
     */
    fun mode(context: Context): AgentPermissionMode {
        val raw = runCatching {
            prefs(context).getString(KEY_MODE, null)
        }.getOrNull()
        return AgentPermissionMode.fromWire(raw)
    }

    fun setMode(context: Context, mode: AgentPermissionMode) {
        runCatching { prefs(context).edit().putString(KEY_MODE, mode.wireValue).apply() }
    }

    fun revision(context: Context): Long =
        runCatching { prefs(context).getLong(KEY_LAST_GRANT_REVISION, 0L) }.getOrDefault(0L)

    fun bumpRevision(context: Context): Long {
        val next = revision(context) + 1
        runCatching { prefs(context).edit().putLong(KEY_LAST_GRANT_REVISION, next).apply() }
        return next
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
