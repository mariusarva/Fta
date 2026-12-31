package io.github.mangi.eta.ui.app

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.widget.ImageView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import io.github.mangi.eta.R
import kotlinx.coroutines.delay

/**
 * 启动期全屏动态 WebP 覆盖层：播放 res/raw/splash_feiniu.webp（竖屏全屏合成动态 WebP，540×1176，36 帧 20fps，约 1800ms，无限循环），
 * 到时淡出 220ms 后回调 onFinished。解码失败直接回调，不阻塞启动流程。
 */
@Composable
internal fun StartupWebpSplash(onFinished: () -> Unit) {
    val context = LocalContext.current
    val decoded = remember {
        runCatching {
            val drawable = ImageDecoder.decodeDrawable(
                ImageDecoder.createSource(context.resources, R.raw.splash_feiniu),
            )
            if (drawable is AnimatedImageDrawable) {
                drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                drawable.start()
            }
            drawable
        }.getOrNull()
    }
    if (decoded == null) {
        LaunchedEffect(Unit) { onFinished() }
        return
    }

    val alpha = remember { Animatable(1f) }
    val interactionSource = remember { MutableInteractionSource() }

    DisposableEffect(decoded) {
        onDispose {
            runCatching {
                if (decoded is AnimatedImageDrawable) decoded.stop()
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(1800L)
        alpha.animateTo(0f, tween(220))
        delay(220)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha.value }
            .background(Color.Black)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {},
            ),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                ImageView(ctx).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(android.graphics.Color.BLACK)
                    setImageDrawable(decoded)
                }
            },
        )
    }
}
