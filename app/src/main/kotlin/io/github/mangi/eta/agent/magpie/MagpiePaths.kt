package io.github.mangi.eta.agent.magpie

import android.content.Context

/**
 * Magpie App 模式的安装位置。
 *
 * 为什么可配：默认的 `/data/local/tmp/fta-magpie` 在不少「一键清理 / 深度清理」里会被扫掉，
 * 整个目录连 bin、data、插件一起消失。允许换成 `/data/adb/fta-magpie` 这类不被清理器
 * 扫到的地方。
 *
 * 只允许改**父目录**，目录名固定 `fta-magpie`：
 * 模块脚本里对进程的匹配是 `*fta-magpie*`（安装时由 `*magpie*` 改写而来），
 * 守护、复活、watchdog 都依赖这个名字；把名字也开放会让这些判断全部失效。
 *
 * 读值不缓存到进程变量，直接问 SharedPreferences（它自己有缓存），
 * 这样切换目录后立刻生效，不需要重启 App。
 */
internal object MagpiePaths {

    /** 目录名固定，别改。 */
    const val DIR_NAME = "fta-magpie"

    /** 旧版目录名（品牌从 eta 改到 fta 之前用的），仅用于首次安装时继承数据。 */
    const val LEGACY_DIR_NAME = "eta-magpie"

    /** 默认父目录（清理器常扫）。 */
    const val DEFAULT_PARENT = "/data/local/tmp"

    /** 预设：默认、不会被清理器扫到的 adb 目录、以及 tmp 下的子目录。 */
    val PRESET_PARENTS = listOf(
        DEFAULT_PARENT,
        "/data/adb",
        "/data/local/tmp/fta",
    )

    private const val PREFS = "eta_magpie"
    private const val KEY_PARENT = "install_parent"

    @Volatile
    private var appContext: Context? = null

    /**
     * 进程内挂一次应用上下文。
     *
     * 控制面（[MagpieController]）与看门狗是无 context 的 object，靠这里拿 prefs；
     * UI、Service、Receiver 在调它们之前先 attach 一次即可。未 attach 时退回默认路径，
     * 不会抛异常——最坏情况是读到默认目录。
     */
    fun attach(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    fun parent(): String {
        val context = appContext ?: return DEFAULT_PARENT
        val stored = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PARENT, null)
        }.getOrNull()
        return sanitize(stored)
    }

    fun root(): String = "${parent()}/$DIR_NAME"

    /** 旧目录（eta-magpie）；首次换到新名字时把里面的 data 带过来。 */
    fun legacyRoot(): String = "${parent()}/$LEGACY_DIR_NAME"

    /** 只接受绝对路径；`/` 结尾会被去掉，空值/相对路径退回默认。 */
    fun sanitize(raw: String?): String {
        val value = raw?.trim()?.trimEnd('/') ?: return DEFAULT_PARENT
        if (!value.startsWith("/") || value.isEmpty()) return DEFAULT_PARENT
        if (value == "/") return DEFAULT_PARENT
        return value
    }

    fun setParent(context: Context, raw: String): String {
        attach(context)
        val value = sanitize(raw)
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_PARENT, value).apply()
        }
        return value
    }
}
