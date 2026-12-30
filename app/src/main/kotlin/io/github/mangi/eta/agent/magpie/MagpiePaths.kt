package io.github.mangi.eta.agent.magpie

import android.content.Context
import io.github.mangi.eta.agent.device.RootAccess
import java.io.File

/**
 * Magpie App 模式的安装目录。
 *
 * 语义：存的是**完整安装目录**，不是父目录。
 * 早期版本存的是父目录、再拼一层 `fta-magpie`，结果是用户填 `/data/local/tmp/eta-magpie`
 * 这种「已经是目录」的路径时，会被拼成 `.../eta-magpie/fta-magpie`，原来的目录反而读不到。
 * 现在库里存整路径；只在最后一段不含 `magpie` 时才当作父目录、补一层目录名。
 *
 * 为什么目录名必须含 `magpie`：模块脚本对进程的匹配由 `*magpie*` 改写为 `*-magpie*`，
 * 守护、复活、watchdog 全靠它认进程。名字里没有 magpie 的路径装进去就管不住进程，
 * 所以填父目录时统一补 `fta-magpie`。
 *
 * 兼容旧键 `install_parent`：如果它存的是完整路径（最后一段含 magpie），直接当根用。
 */
internal object MagpiePaths {

    /** 默认目录名；只用于"填了父目录"时的补全。 */
    const val DIR_NAME = "fta-magpie"

    /** 默认父目录（清理器常扫）。 */
    const val DEFAULT_PARENT = "/data/local/tmp"

    /** 旧版目录名（品牌从 eta 改到 fta 之前），只在首次安装时搬数据用。 */
    const val LEGACY_DIR_NAME = "eta-magpie"

    /** 旧版默认安装位置：换目录重装时兜底从这里搬数据。 */
    const val CLASSIC_LEGACY_ROOT = "/data/local/tmp/eta-magpie"

    /** 预设：完整安装目录。 */
    val PRESET_ROOTS = listOf(
        "$DEFAULT_PARENT/$DIR_NAME",
        "/data/adb/$DIR_NAME",
    )

    private const val PREFS = "eta_magpie"
    private const val KEY_ROOT = "install_root"
    private const val KEY_PARENT = "install_parent"

    @Volatile
    private var appContext: Context? = null

    fun attach(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    internal fun contextOrNull(): Context? = appContext

    /** 当前安装目录（完整路径）。 */
    /** 无 Root 时的默认安装目录：应用私有 filesDir 下，App 自身 UID 可读写执行。 */
    fun appPrivateRoot(context: Context): String = File(context.filesDir, DIR_NAME).absolutePath

    fun root(): String {
        val context = appContext ?: return "$DEFAULT_PARENT/$DIR_NAME"
        if (!RootAccess.isGranted && !isConfigured()) return appPrivateRoot(context)
        val prefs = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }.getOrNull() ?: return if (RootAccess.isGranted) "$DEFAULT_PARENT/$DIR_NAME" else appPrivateRoot(context)

        val storedRoot = prefs.getString(KEY_ROOT, null)
        if (!storedRoot.isNullOrBlank()) {
            val value = sanitizePath(storedRoot) ?: return "$DEFAULT_PARENT/$DIR_NAME"
            return value
        }

        // 旧键：可能是父目录，也可能被当成完整路径填过
        val legacyParent = prefs.getString(KEY_PARENT, null)
        if (!legacyParent.isNullOrBlank()) {
            val path = sanitizePath(legacyParent) ?: return "$DEFAULT_PARENT/$DIR_NAME"
            val last = path.substringAfterLast('/')
            return if (last.contains("magpie")) path else "$path/$DIR_NAME"
        }

        return "$DEFAULT_PARENT/$DIR_NAME"
    }

    /** 是否已有显式配置（新旧键任一存在）；false 时上层可以按已知位置探测。 */
    fun isConfigured(): Boolean {
        val context = appContext ?: return false
        val prefs = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }.getOrNull() ?: return false
        val root = prefs.getString(KEY_ROOT, null)
        val parent = prefs.getString(KEY_PARENT, null)
        return !root.isNullOrBlank() || !parent.isNullOrBlank()
    }

    /** 当前安装目录的父目录（给日志/展示用）。 */
    fun parent(): String = root().substringBeforeLast('/').ifBlank { "/" }

    /** 旧目录（同一父目录下的 eta-magpie）；首次换名安装时把数据带过来。 */
    fun legacyRoot(): String = "${parent()}/$LEGACY_DIR_NAME"

    /** 写完整安装目录；填父目录时自动补 `fta-magpie`。返回最终采用的路径。 */
    fun setRoot(context: Context, raw: String): String {
        attach(context)
        val value = normalizeRoot(raw)
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_ROOT, value).apply()
        }
        return value
    }

    /** 用户输入 → 最终目录：绝对路径；最后一段不含 magpie 就补一层。 */
    fun normalizeRoot(raw: String?): String {
        val path = sanitizePath(raw) ?: return "$DEFAULT_PARENT/$DIR_NAME"
        val last = path.substringAfterLast('/')
        return if (last.contains("magpie")) path else "$path/$DIR_NAME"
    }

    /** 只接受绝对路径，去掉结尾 `/`；空值/相对路径返回 null。 */
    private fun sanitizePath(raw: String?): String? {
        val value = raw?.trim()?.trimEnd('/') ?: return null
        if (!value.startsWith("/") || value == "/") return null
        return value
    }
}