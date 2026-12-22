package io.github.mangi.eta.ui.icon

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import io.github.mangi.eta.R

/**
 * 预设图标元数据。
 * bgRes/fgRes 是 mipmap-anydpi-v26/ic_launcher*.xml 里 adaptive-icon 的 background/foreground
 * 资源名（1.6.12 查表确认，见各 xml），通知卡片方形位图按这两层显式叠画：
 * 直接对 AdaptiveIconDrawable 调 draw() 会得到白板（1.6.10 的坑）。
 */
@Immutable
internal data class AppIconPreset(
    val id: String,
    val aliasClassName: String,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val mipmapRes: Int,
    @param:DrawableRes val bgRes: Int,
    @param:DrawableRes val fgRes: Int,
)

internal object AppIconCatalog {
    const val DEFAULT_ID = "default"

    // namespace 是 io.github.mangi.eta（build.gradle.kts），manifest 的相对类名
    // 按 namespace 展开，而不是按 applicationId（io.github.spfn.eta）。
    // 这里直接写完整类名（dumpsys 证实为 io.github.spfn.eta/io.github.mangi.eta.ui.LauncherIconXxx）。
    private const val ALIAS_PREFIX = "io.github.mangi.eta.ui."

    val presets: List<AppIconPreset> = listOf(
        AppIconPreset(
            "default", "${ALIAS_PREFIX}LauncherIconDefault",
            R.string.app_icon_default, R.mipmap.ic_launcher,
            R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground,
        ),
        AppIconPreset(
            "obsidian", "${ALIAS_PREFIX}LauncherIconObsidian",
            R.string.app_icon_obsidian, R.mipmap.ic_launcher_obsidian,
            R.drawable.ic_launcher_bg_obsidian, R.drawable.ic_launcher_fg_obsidian,
        ),
        AppIconPreset(
            "liquid_glass", "${ALIAS_PREFIX}LauncherIconLiquidGlass",
            R.string.app_icon_liquid_glass, R.mipmap.ic_launcher_liquid_glass,
            R.drawable.ic_launcher_bg_liquid_glass, R.drawable.ic_launcher_fg_liquid_glass,
        ),
        AppIconPreset(
            "aurora", "${ALIAS_PREFIX}LauncherIconAurora",
            R.string.app_icon_aurora, R.mipmap.ic_launcher_aurora,
            R.drawable.ic_launcher_bg_aurora, R.drawable.ic_launcher_fg_aurora,
        ),
        AppIconPreset(
            "sunset", "${ALIAS_PREFIX}LauncherIconSunset",
            R.string.app_icon_sunset, R.mipmap.ic_launcher_sunset,
            R.drawable.ic_launcher_bg_sunset, R.drawable.ic_launcher_fg_sunset,
        ),
        AppIconPreset(
            "mint", "${ALIAS_PREFIX}LauncherIconMint",
            R.string.app_icon_mint, R.mipmap.ic_launcher_mint,
            R.drawable.ic_launcher_bg_mint, R.drawable.ic_launcher_fg_mint,
        ),
        AppIconPreset(
            "terminal", "${ALIAS_PREFIX}LauncherIconTerminal",
            R.string.app_icon_terminal, R.mipmap.ic_launcher_terminal,
            R.drawable.ic_launcher_bg_terminal, R.drawable.ic_launcher_fg_terminal,
        ),
        AppIconPreset(
            "minimal", "${ALIAS_PREFIX}LauncherIconMinimal",
            R.string.app_icon_minimal, R.mipmap.ic_launcher_minimal,
            R.drawable.ic_launcher_bg_minimal, R.drawable.ic_launcher_fg_minimal,
        ),
    )

    fun findById(id: String?): AppIconPreset =
        presets.firstOrNull { it.id == id } ?: presets.first()

    fun renderPreviewBitmap(context: Context, preset: AppIconPreset, sizePx: Int = 160): Bitmap? =
        runCatching {
            val drawable = ContextCompat.getDrawable(context, preset.mipmapRes) ?: return@runCatching null
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            bitmap
        }.getOrNull()
}
