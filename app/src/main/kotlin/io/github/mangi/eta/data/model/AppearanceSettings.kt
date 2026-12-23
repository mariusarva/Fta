package io.github.mangi.eta.data.model

import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

const val MIN_APPEARANCE_DENSITY_SCALE = 0.8f
const val MAX_APPEARANCE_DENSITY_SCALE = 1.1f
const val DEFAULT_APPEARANCE_DENSITY_SCALE = 1f

fun normalizeAppearanceDensityScale(value: Float): Float {
    if (!value.isFinite()) return DEFAULT_APPEARANCE_DENSITY_SCALE
    val clamped = value.coerceIn(MIN_APPEARANCE_DENSITY_SCALE, MAX_APPEARANCE_DENSITY_SCALE)
    return (clamped * 100f).roundToInt() / 100f
}

const val MIN_INTERFACE_SCALE = 0.75f
const val MAX_INTERFACE_SCALE = 1.20f
const val DEFAULT_INTERFACE_SCALE = 1.0f
const val MIN_MESSAGE_MENU_ALPHA = 0.4f

fun normalizeInterfaceScale(value: Float): Float =
    if (value.isFinite()) {
        val clamped = value.coerceIn(MIN_INTERFACE_SCALE, MAX_INTERFACE_SCALE)
        (clamped * 100f).roundToInt() / 100f
    } else {
        DEFAULT_INTERFACE_SCALE
    }


@Serializable
enum class ChatBackgroundType(val persistedValue: String) {
    NONE("none"),
    PRESET_GRADIENT("preset_gradient"),
    CUSTOM_IMAGE("custom_image");

    companion object {
        fun fromPersistedValue(value: String?): ChatBackgroundType =
            entries.firstOrNull { it.persistedValue == value } ?: NONE
    }
}

@Serializable
enum class ChatMessageSurfaceStyle(val persistedValue: String) {
    TRANSPARENT("transparent"),
    SOLID_CARD("solid_card"),
    TRANSLUCENT_CARD("translucent_card");

    companion object {
        fun fromPersistedValue(value: String?): ChatMessageSurfaceStyle =
            entries.firstOrNull { it.persistedValue == value } ?: SOLID_CARD
    }
}

@Serializable
data class ChatBackgroundSettings(
    val type: ChatBackgroundType = ChatBackgroundType.NONE,
    val presetId: String = "mist_blue",
    val customImagePath: String? = null,
    val blurDp: Float = 0f,
    val dimAlpha: Float = 0.16f,
    val surfaceStyle: ChatMessageSurfaceStyle = ChatMessageSurfaceStyle.SOLID_CARD,
    val cardAlpha: Float = 0.92f,
)

@Serializable
data class AppearanceSettings(
    val uiStyle: AppearanceUiStyle = AppearanceUiStyle.Default,
    val themeMode: AppearanceThemeMode = AppearanceThemeMode.SYSTEM,
    val monetEnabled: Boolean = false,
    val paletteStyle: AppearancePaletteStyle = AppearancePaletteStyle.TONAL_SPOT,
    val accentColor: AppearanceAccentColor = AppearanceAccentColor.SYSTEM,
    val pureBlackEnabled: Boolean = false,
    val blurEnabled: Boolean = true,
    val progressiveBlurEnabled: Boolean = true,
    val topBarBlurStyle: AppearanceTopBarBlurStyle = AppearanceTopBarBlurStyle.GAUSSIAN,
    val swipeDismissEnabled: Boolean = true,
    val predictiveBackEnabled: Boolean = true,
    /** 消息气泡底部显示发送时间（今天只显 HH:mm，本年显月日，跨年显完整日期）。 */
    val showMessageTimestamp: Boolean = true,
    /** 桌面图标 id：见 AppIconCatalog，默认经典白。 */
    val appIconId: String = "default",
    /** 聊天空状态建议：智能推荐、自定义快捷词或完全隐藏。 */
    val emptyStateSuggestionMode: EmptyStateSuggestionMode = EmptyStateSuggestionMode.SMART,
    /** 自定义快捷词，最多 6 条。 */
    val customQuickPrompts: List<CustomQuickPrompt> = emptyList(),
    /** 回车直接发送（硬件键盘 Shift+Enter 换行）。 */
    val enterToSendEnabled: Boolean = false,
    /** 全局界面缩放 75%–120%，松手生效。 */
    val interfaceScale: Float = DEFAULT_INTERFACE_SCALE,
    /** 显示密度离散档位（80%/90%/100%/110%），与界面缩放相乘。 */
    val densityScale: Float = DEFAULT_APPEARANCE_DENSITY_SCALE,
    /** 隐藏空会话欢迎语（仅在建议模式为隐藏时生效）。 */
    val hideEmptyStateGreeting: Boolean = false,
    /** 每日 Token 预算（0 表示不限额），供 Token 用量页设置。 */
    val dailyTokenBudget: Long = 0L,
    /** 长按菜单面板背景透明度：0.4–1.0，只影响面板背景，不影响文字与图标。 */
    val messageMenuAlpha: Float = 1f,
    /** 聊天自定义背景与消息材质（移植 eta-flat）。 */
    val chatBackground: ChatBackgroundSettings = ChatBackgroundSettings(),
) {
    fun normalized(): AppearanceSettings = copy(
        interfaceScale = normalizeInterfaceScale(interfaceScale),
        densityScale = normalizeAppearanceDensityScale(densityScale),
        dailyTokenBudget = dailyTokenBudget.coerceAtLeast(0L),
        messageMenuAlpha = messageMenuAlpha.coerceIn(MIN_MESSAGE_MENU_ALPHA, 1f),
    )
}

@Serializable
enum class EmptyStateSuggestionMode(val persistedValue: String) {
    SMART("smart"),
    CUSTOM("custom"),
    HIDDEN("hidden");

    companion object {
        fun fromPersistedValue(value: String?): EmptyStateSuggestionMode =
            entries.firstOrNull { it.persistedValue == value } ?: SMART
    }
}

@Serializable
data class CustomQuickPrompt(
    val id: String,
    val title: String,
    val prompt: String,
    val sendImmediately: Boolean = false,
)

@Serializable
enum class AppearanceUiStyle(val persistedValue: String) {
    COUI("coui"),
    MIUIX("miuix");

    val isCoui: Boolean
        get() = this == COUI

    companion object {
        val Default = MIUIX
        // 仅在需要让已有用户重新采用默认样式时递增。
        internal const val DEFAULT_REVISION = 1

        fun fromPersistedValue(value: String?): AppearanceUiStyle =
            entries.firstOrNull { it.persistedValue == value } ?: Default
    }
}

@Serializable
enum class AppearanceThemeMode(val persistedValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceThemeMode =
            entries.firstOrNull { it.persistedValue == value } ?: SYSTEM
    }
}

@Serializable
enum class AppearancePaletteStyle(val persistedValue: String) {
    TONAL_SPOT("tonal_spot"),
    NEUTRAL("neutral"),
    VIBRANT("vibrant"),
    EXPRESSIVE("expressive"),
    RAINBOW("rainbow"),
    FRUIT_SALAD("fruit_salad"),
    MONOCHROME("monochrome"),
    FIDELITY("fidelity"),
    CONTENT("content"),
    CMF("cmf");

    companion object {
        fun fromPersistedValue(value: String?): AppearancePaletteStyle =
            entries.firstOrNull { it.persistedValue == value } ?: TONAL_SPOT
    }
}

@Serializable
enum class AppearanceAccentColor(val persistedValue: String) {
    SYSTEM("system"),
    BLUE("blue"),
    PURPLE("purple"),
    PINK("pink"),
    RED("red"),
    ORANGE("orange"),
    YELLOW("yellow"),
    GREEN("green"),
    TEAL("teal");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceAccentColor =
            entries.firstOrNull { it.persistedValue == value } ?: SYSTEM
    }
}

@Serializable
enum class AppearanceTopBarBlurStyle(val persistedValue: String) {
    GAUSSIAN("gaussian"),
    PROGRESSIVE("progressive");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceTopBarBlurStyle =
            entries.firstOrNull { it.persistedValue == value } ?: GAUSSIAN
    }
}
