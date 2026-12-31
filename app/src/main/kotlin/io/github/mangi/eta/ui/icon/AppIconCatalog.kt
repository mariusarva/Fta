package io.github.mangi.eta.ui.icon

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import io.github.mangi.eta.R

@Immutable
internal data class AppIconPreset(
    val id: String,
    val aliasClassName: String,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val mipmapRes: Int,
)

internal object AppIconCatalog {
    const val DEFAULT_ID = "feiniu"

    // namespace 是 io.github.mangi.eta（build.gradle.kts），manifest 的相对类名
    // 按 namespace 展开，而不是按 applicationId（io.github.spfn.eta）。
    // 这里直接写完整类名（dumpsys 证实为 io.github.spfn.eta/io.github.mangi.eta.ui.LauncherIconXxx）。
    private const val ALIAS_PREFIX = "io.github.mangi.eta.ui."

    val presets: List<AppIconPreset> = listOf(
        AppIconPreset("feiniu", "${ALIAS_PREFIX}LauncherIconFeiniu", R.string.app_icon_feiniu, R.mipmap.ic_launcher_feiniu),
        AppIconPreset("default", "${ALIAS_PREFIX}LauncherIconDefault", R.string.app_icon_default, R.mipmap.ic_launcher),
        AppIconPreset("obsidian", "${ALIAS_PREFIX}LauncherIconObsidian", R.string.app_icon_obsidian, R.mipmap.ic_launcher_obsidian),
        AppIconPreset("liquid_glass", "${ALIAS_PREFIX}LauncherIconLiquidGlass", R.string.app_icon_liquid_glass, R.mipmap.ic_launcher_liquid_glass),
        AppIconPreset("aurora", "${ALIAS_PREFIX}LauncherIconAurora", R.string.app_icon_aurora, R.mipmap.ic_launcher_aurora),
        AppIconPreset("sunset", "${ALIAS_PREFIX}LauncherIconSunset", R.string.app_icon_sunset, R.mipmap.ic_launcher_sunset),
        AppIconPreset("mint", "${ALIAS_PREFIX}LauncherIconMint", R.string.app_icon_mint, R.mipmap.ic_launcher_mint),
        AppIconPreset("terminal", "${ALIAS_PREFIX}LauncherIconTerminal", R.string.app_icon_terminal, R.mipmap.ic_launcher_terminal),
        AppIconPreset("minimal", "${ALIAS_PREFIX}LauncherIconMinimal", R.string.app_icon_minimal, R.mipmap.ic_launcher_minimal),
    )

    fun findById(id: String?): AppIconPreset =
        presets.firstOrNull { it.id == id } ?: presets.first()

    fun renderPreviewBitmap(context: Context, preset: AppIconPreset, sizePx: Int = 160): Bitmap? =
        runCatching {
            val drawable = ContextCompat.getDrawable(context, preset.mipmapRes) ?: return@runCatching null
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, sizePx, sizePx)
            if (drawable is AdaptiveIconDrawable) {
                // adaptive-icon 直接 draw 会落成白板；显式拆 bg+fg 两层叠画，
                // 覆盖飞牛在内的 9 套 mipmap 预设，保证设置页预览稳定。
                drawable.background?.let { bg ->
                    bg.setBounds(0, 0, sizePx, sizePx)
                    bg.draw(canvas)
                }
                drawable.foreground?.let { fg ->
                    fg.setBounds(0, 0, sizePx, sizePx)
                    fg.draw(canvas)
                }
            } else {
                drawable.draw(canvas)
            }
            bitmap
        }.getOrNull()
}
