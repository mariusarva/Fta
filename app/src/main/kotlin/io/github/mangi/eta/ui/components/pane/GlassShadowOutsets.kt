package io.github.mangi.eta.ui.components.pane

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows

@Composable
internal fun rememberGlassShadowOutsets(shadow: top.yukonga.miuix.kmp.material.GlassShadow = GlassShadows.Regular): LayerOutsets =
    remember(shadow) {
        val reach = (shadow.radius / GlassDefaults.SourceDensity).dp
        val offsetX = (shadow.offsetX / GlassDefaults.SourceDensity).dp
        val offsetY = (shadow.offsetY / GlassDefaults.SourceDensity).dp
        LayerOutsets(
            left = (reach - offsetX).coerceAtLeast(0.dp),
            top = (reach - offsetY).coerceAtLeast(0.dp),
            right = (reach + offsetX).coerceAtLeast(0.dp),
            bottom = (reach + offsetY).coerceAtLeast(0.dp),
        )
    }
