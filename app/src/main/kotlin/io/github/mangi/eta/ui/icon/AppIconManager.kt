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
 * 桌面图标切换：8 个 activity-alias 各带 LAUNCHER，靠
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

    /** 兼容入口：旧调用点（非运行态通知）统一走方形预设图标。 */
    fun currentNotificationSmallIcon(context: Context): Icon = squareNotificationSmallIcon(context)

    /**
     * 非运行态通知小图标：当前所选图标预设的彩色方形位图（144×144），
     * 与桌面/设置选中的图标一致；不采用固定黑曜石。
     */
    fun squareNotificationSmallIcon(context: Context): Icon {
        val p = AppIconCatalog.findById(currentActiveId(context, AppIconCatalog.DEFAULT_ID))
        val b = AppIconCatalog.renderPreviewBitmap(context, p, sizePx = 144)
        return if (b != null) Icon.createWithBitmap(b) else Icon.createWithResource(context, p.mipmapRes)
    }

    /**
     * 固定圆形白：思考中(agent run) 与 Magpie 网关守护专用。
     *
     * 必须用位图：`ic_notification` 是纯白 vector，走 `Icon.createWithResource` 时
     * HyperOS 会把通知小图标按单色重绘进自己的深色圆角容器（≈#323336），
     * 在通知中心看起来就是一个「黑曜石」方块。改成 144×144 位图后系统按位图渲染，
     * 保留圆形白本身，不再套深色容器。
     */
    fun circularNotificationSmallIcon(context: Context): Icon {
        val bitmap = runCatching {
            val drawable = ContextCompat.getDrawable(context, R.drawable.ic_notification) ?: return@runCatching null
            val sizePx = 144
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            bmp
        }.getOrNull()
        return if (bitmap != null) Icon.createWithBitmap(bitmap) else Icon.createWithResource(context, R.drawable.ic_notification)
    }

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

    /**
     * ComponentName 的 className 需要完整类名。AppIconCatalog 里存的就是
     * 按 namespace 展开的完整类名（io.github.mangi.eta.ui.LauncherIconXxx），
     * 直接使用；pkg 取 applicationId（io.github.spfn.eta）。两者拼起来正好等于
     * PMS 注册的组件标识 io.github.spfn.eta/io.github.mangi.eta.ui.LauncherIconXxx。
     */
    private fun componentOf(pkg: String, className: String): ComponentName =
        ComponentName(pkg, className)
}
