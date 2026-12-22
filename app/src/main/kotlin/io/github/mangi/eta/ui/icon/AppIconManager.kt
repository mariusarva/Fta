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
     * 方形通知小图标（1.6.12）：**跟随当前桌面图标预设**（不再固定液态玻璃）。
     *
     * 为什么显式 bg+fg 绘制：`mipmap/ic_launcher_*` 是 AdaptiveIconDrawable，
     * 直接 `drawable.draw(canvas)` 会落成白板（1.6.10 运行中卡片就是这么白掉的）。
     * 这里按 [AppIconCatalog] 里查表得到的 bg/fg 两层资源自己叠画 144×144 位图，
     * 失败时回落 mipmap 资源，保证卡片绝不会是白板。
     */
    fun squareNotificationSmallIcon(context: Context): Icon = squarePresetIcon(context, 144)

    /**
     * 方形通知大图标（1.6.12 新增）：与 [squareNotificationSmallIcon] 同一套「当前预设
     * bg+fg 分层」逻辑，144px 方形位图。
     *
     * 为什么必须显式给 largeIcon：通知没有 largeIcon 时 HyperOS 会回退显示
     * AndroidManifest 里固定的 application icon（@mipmap/ic_launcher_sunset），
     * 于是卡片左侧永远是一块琥珀色，smallIcon 改成什么都被盖住。
     * 显式给位图后卡片才真正跟随所选桌面预设。
     */
    fun squareNotificationLargeIcon(context: Context): Icon = squarePresetIcon(context, 144)

    /** 当前生效预设的方形位图图标；bg/fg 查表取层，失败回落 mipmap 资源。 */
    private fun squarePresetIcon(context: Context, sizePx: Int): Icon {
        val preset = AppIconCatalog.findById(currentActiveId(context, AppIconCatalog.DEFAULT_ID))
        val bitmap = runCatching {
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            var drewAny = false
            val pairs = listOf(
                preset.bgRes to 0xFFEAF3FF.toInt(),
                preset.fgRes to 0,
            )
            pairs.forEach { (res, fallbackColor) ->
                val layer = if (res != 0) ContextCompat.getDrawable(context, res) else null
                if (layer != null) {
                    layer.setBounds(0, 0, sizePx, sizePx)
                    layer.draw(canvas)
                    drewAny = true
                } else if (fallbackColor != 0) {
                    canvas.drawColor(fallbackColor)
                    drewAny = true
                }
            }
            if (drewAny) bmp else null
        }.getOrNull()
        return bitmap?.let { Icon.createWithBitmap(it) }
            ?: Icon.createWithResource(context, preset.mipmapRes)
    }

    /**
     * 固定圆形白：思考中 / 运行中 (AgentExecutionService status != null) 与 MCP 四处专用。
     * 1.6.11 恢复 1.6.9 验证正确的实现。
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
     * 固定圆形白大图标：运行中 / 思考中（AgentExecutionService status != null）专用。
     * 1.6.12 从 1.6.7 的 f89e564 实现恢复；1.6.8 曾把 largeIcon 整体删掉，结果
     * HyperOS 回退显示 AndroidManifest 里固定的 application icon（琥珀色 sunset），
     * 卡片左侧就固定成琥珀方块。显式给位图后不会再回退。
     */
    fun circularNotificationLargeIcon(context: Context): Icon {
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
