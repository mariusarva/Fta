package io.github.mangi.eta.agent.virtualdisplay

import kotlin.math.max
import kotlin.math.roundToInt

/** 虚拟屏分辨率、刷新率与预览缩放档位的纯换算/钳位策略。 */
internal object VirtualDisplayTuning {
    const val RESOLUTION_MAIN = "main"
    const val RESOLUTION_1080P = "1080p"
    const val RESOLUTION_720P = "720p"
    const val PREVIEW_HIGH = "high"
    const val PREVIEW_BALANCED = "balanced"
    const val PREVIEW_SAVER = "saver"
    const val REFRESH_MAIN = "main"
    const val REFRESH_60 = "60"
    const val REFRESH_30 = "30"

    data class DisplaySpec(
        val width: Int,
        val height: Int,
        val densityDpi: Int,
        val requestedRefreshRateHz: Float?,
    )

    fun resolve(
        mainWidth: Int,
        mainHeight: Int,
        mainDensityDpi: Int,
        resolutionKey: String,
        refreshKey: String,
        mainRefreshRateHz: Float = 60f,
    ): DisplaySpec {
        val width: Int
        val height: Int
        when (resolutionKey) {
            RESOLUTION_1080P -> { width = 1080; height = 2400 }
            RESOLUTION_720P -> { width = 720; height = 1600 }
            else -> {
                width = clampWidth(mainWidth)
                height = clampHeight(mainHeight)
            }
        }
        val refresh = when (refreshKey) {
            REFRESH_30 -> 30f
            REFRESH_60 -> 60f
            else -> mainRefreshRateHz.takeIf { it > 0f }
        }
        return DisplaySpec(width, height, clampDpi(mainDensityDpi), refresh)
    }

    fun clampWidth(width: Int): Int = width.coerceIn(480, 1440)
    fun clampHeight(height: Int): Int = height.coerceIn(800, 3200)
    fun clampDpi(dpi: Int): Int = dpi.coerceIn(160, 640)

    fun previewTargetHeight(expanded: Boolean, previewKey: String): Int = when (previewKey) {
        PREVIEW_HIGH -> if (expanded) 1080 else 720
        PREVIEW_SAVER -> if (expanded) 720 else 360
        else -> if (expanded) 1080 else 480
    }

    fun previewIntervalMs(expanded: Boolean, previewKey: String): Long = when (previewKey) {
        PREVIEW_HIGH -> if (expanded) 30L else 100L
        PREVIEW_SAVER -> if (expanded) 60L else 250L
        else -> if (expanded) 30L else 160L
    }

    fun previewTargetSize(sourceWidth: Int, sourceHeight: Int, maxHeight: Int): Pair<Int, Int> {
        if (sourceWidth <= 0 || sourceHeight <= 0) return 1 to 1
        val safeMax = maxHeight.coerceAtLeast(1)
        if (sourceHeight <= safeMax) return sourceWidth to sourceHeight
        val ratio = safeMax.toFloat() / sourceHeight.toFloat()
        return max(1, (sourceWidth * ratio).roundToInt()) to safeMax
    }

    fun cycleResolution(current: String): String = when (current) {
        RESOLUTION_MAIN -> RESOLUTION_1080P
        RESOLUTION_1080P -> RESOLUTION_720P
        else -> RESOLUTION_MAIN
    }

    fun cycleRefresh(current: String): String = when (current) {
        REFRESH_MAIN -> REFRESH_60
        REFRESH_60 -> REFRESH_30
        else -> REFRESH_MAIN
    }

    fun cyclePreview(current: String): String = when (current) {
        PREVIEW_BALANCED -> PREVIEW_HIGH
        PREVIEW_HIGH -> PREVIEW_SAVER
        else -> PREVIEW_BALANCED
    }

    fun resolutionLabel(key: String): String = when (key) {
        RESOLUTION_1080P -> "1080p"
        RESOLUTION_720P -> "720p"
        else -> "跟随主屏"
    }

    fun refreshLabel(key: String): String = when (key) {
        REFRESH_60 -> "60Hz"
        REFRESH_30 -> "30Hz"
        else -> "跟随主屏"
    }

    fun previewLabel(key: String): String = when (key) {
        PREVIEW_HIGH -> "流畅"
        PREVIEW_SAVER -> "省电"
        else -> "标准"
    }
}
