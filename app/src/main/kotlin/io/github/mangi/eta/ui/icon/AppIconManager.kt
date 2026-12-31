package io.github.mangi.eta.ui.icon

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import androidx.core.content.ContextCompat
import io.github.mangi.eta.R

/**
 * 桌面图标切换：9 个 activity-alias 各带 LAUNCHER，靠
 * setComponentEnabledSetting 启用目标 alias 并禁用其余。
 * alias 在 AndroidManifest 里用相对名（前导点，按 applicationId 展开）；
 * Kotlin 侧必须手拼全限定名（componentOf），ComponentName 不会自动展开。
 */
internal object AppIconManager {

    fun currentActiveId(context: Context, fallbackId: String): String {
        val pm = context.packageManager
        val pkg = context.packageName
        val fallback = AppIconCatalog.findById(fallbackId)
        val isEnabled = { preset: AppIconPreset -> runCatching {
            pm.getComponentEnabledSetting(componentOf(pkg, preset.aliasClassName))
        }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }
        if (isEnabled(fallback)) return fallback.id
        AppIconCatalog.presets.forEach { preset -> if (isEnabled(preset)) return preset.id }
        return fallback.id
    }

    /** 兼容入口：旧调用点（非运行态通知）统一走方形固定液态玻璃图标。 */
    fun currentNotificationSmallIcon(context: Context): Icon = squareNotificationSmallIcon(context)

    /**
     * 方形通知小图标：**固定为飞牛 A 方案**，不再跟随桌面图标预设切换，也不读 currentActiveId。
     *
     * 为什么用透明底白牛角位图：HyperOS 对通知 smallIcon 按 alpha 单色化，若位图带不透明
     * 深墨蓝底（v1.9.17 的 bg+fg 叠画），整块会被渲染成纯白方块。这里把透明底的
     * `ic_notification`（三条 #FFFFFF 1.0x 牛角，108 viewport）画到 144×144 ARGB_8888 位图，
     * 透明区域 alpha 保持 0，单色化后只留白色牛角轮廓；失败回落同款 vector 资源
     * `ic_notification`，不向通知传入 adaptive-icon。
     */
    fun squareNotificationSmallIcon(context: Context): Icon {
        val bitmap = runCatching {
            val size = 144
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val fg = ContextCompat.getDrawable(context, R.drawable.ic_notification)
                ?: error("ic_notification drawable missing")
            fg.setBounds(0, 0, size, size)
            fg.draw(canvas)
            Icon.createWithBitmap(bmp)
        }.getOrNull()
        return bitmap ?: Icon.createWithResource(context, R.drawable.ic_notification)
    }

    /**
     * 思考中 / 运行中 (AgentExecutionService status != null) 与 MCP 四处专用通知小图标。
     * 直接复用 [squareNotificationSmallIcon]：透明底白色牛角 144×144 位图（`ic_notification` 1.0x），
     * 避免系统单色化把不透明底渲染成白方块；fallback 为 `ic_notification`。
     */
    fun circularNotificationSmallIcon(context: Context): Icon = squareNotificationSmallIcon(context)

    /**
     * 先启用目标 alias，再禁用其余 alias，始终附带 `DONT_KILL_APP`，
     * 并保持 `.ui.MainActivity` 本体长期处于启用状态，确保通知与分享跳转绝不失效。
     */
    fun applyIcon(context: Context, iconId: String): Boolean {
        val target = AppIconCatalog.findById(iconId)
        val pm = context.packageManager
        val pkg = context.packageName
        return runCatching {
            pm.setComponentEnabledSetting(
                componentOf(pkg, target.aliasClassName),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            AppIconCatalog.presets.forEach { preset ->
                if (preset.id != target.id) {
                    pm.setComponentEnabledSetting(
                        componentOf(pkg, preset.aliasClassName),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
            true
        }.getOrDefault(false)
    }

    /** 桌面图标一次性迁移标记：旧版显式启用旧 alias 的状态跨升级保留，
     *  不做一次性覆盖时 normalizeOnStartup 会把它当「用户选择」继续保留旧图标。 */
    private const val MIGRATION_PREFS = "fta_app_icon_migration"
    private const val KEY_FEINIU_MIGRATED = "feiniu_migrated_v1"

    /**
     * v2.0.3：老用户启动时一次性强制切到飞牛图标。
     * applyIcon 成功后写标记，之后启动走 [normalizeOnStartup] 不再覆盖用户状态；
     * 失败不置位，下次启动重试。
     */
    fun migrateToFeiniuOnce(context: Context) {
        val prefs = context.getSharedPreferences(MIGRATION_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_FEINIU_MIGRATED, false)) return
        if (applyIcon(context, AppIconCatalog.DEFAULT_ID)) {
            prefs.edit().putBoolean(KEY_FEINIU_MIGRATED, true).apply()
        }
    }

    /**
     * 启动归一化：新增默认飞牛 alias 后，若包内不存在任何显式 ENABLED 的 alias
     * （例如从旧版升级上来，仅隐式默认旧 alias），直接启用飞牛；
     * 否则保持用户已选 alias，只把其余 alias 统一禁用，避免双桌面图标。
     */
    fun normalizeOnStartup(context: Context) {
        val hasExplicitEnabled = AppIconCatalog.presets.any { preset ->
            runCatching {
                context.packageManager.getComponentEnabledSetting(
                    componentOf(context.packageName, preset.aliasClassName),
                )
            }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        val target = if (hasExplicitEnabled) {
            currentActiveId(context, AppIconCatalog.DEFAULT_ID)
        } else {
            AppIconCatalog.DEFAULT_ID
        }
        applyIcon(context, target)
    }

    /**
     * ComponentName 的 className 需要完整类名。AppIconCatalog 里存的就是
     * 按 namespace 展开的完整类名（io.github.mangi.eta.ui.LauncherIconXxx），
     * 直接使用；pkg 取 applicationId（io.github.spfn.eta）。两者拼起来正好等于
     * PMS 注册的组件标识 io.github.spfn.eta/io.github.mangi.eta.ui.LauncherIconXxx。
     */
    private fun componentOf(pkg: String, className: String): ComponentName =
        ComponentName(pkg, className)
}
