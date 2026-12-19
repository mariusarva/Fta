package io.github.mangi.eta.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class ChartSeries(val name: String, val values: List<Float>)
internal data class ChartSpec(
    val type: String,
    val title: String?,
    val labels: List<String>,
    val series: List<ChartSeries>,
)

internal fun parseChartSpec(content: String): ChartSpec? {
    val trimmed = content.trim()
    if (!trimmed.startsWith("```chart") && !trimmed.startsWith("```eta-chart")) return null
    val start = trimmed.indexOf('{')
    val end = trimmed.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    return runCatching {
        val o = JSONObject(trimmed.substring(start, end + 1))
        val labels = o.optJSONArray("labels")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
        val series = mutableListOf<ChartSeries>()
        val arr = o.optJSONArray("series")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val vs = s.optJSONArray("values")?.let { a -> List(a.length()) { a.optDouble(it, 0.0).toFloat() } }.orEmpty()
                if (vs.isNotEmpty()) series += ChartSeries(s.optString("name", "系列${i + 1}"), vs)
            }
        }
        if (series.isEmpty()) {
            val vs = o.optJSONArray("values")?.let { a -> List(a.length()) { a.optDouble(it, 0.0).toFloat() } }.orEmpty()
            if (vs.isNotEmpty()) series += ChartSeries(o.optString("name", "数值"), vs)
        }
        if (series.isEmpty()) return null
        ChartSpec(
            type = o.optString("type", "bar").lowercase(),
            title = o.optString("title").takeIf { it.isNotBlank() },
            labels = labels,
            series = series,
        )
    }.getOrNull()
}

private val ChartPalette = listOf(
    Color(0xFF5B8DEF), Color(0xFF8E7CF3), Color(0xFF63C7B2),
    Color(0xFFF2A65A), Color(0xFFE06C9F), Color(0xFF6FB1FC),
)

@Composable
internal fun RichChartBlock(spec: ChartSpec, modifier: Modifier = Modifier) {
    val scheme = MiuixTheme.colorScheme
    val cardBg = themedContentSurface(scheme.surfaceContainerHigh)
    val primarySeries = spec.series.first()
    var cursorFraction by remember(spec) { mutableStateOf<Float?>(null) }
    var canvasWidth by remember(spec) { mutableStateOf(1f) }
    val cursorIndex = cursorFraction?.let { f ->
        val n = primarySeries.values.size
        if (n <= 1) 0 else (f * (n - 1)).toInt().coerceIn(0, n - 1)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .padding(14.dp),
    ) {
        spec.title?.let {
            Text(
                text = it,
                style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (spec.series.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                spec.series.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(modifier = Modifier.width(8.dp).height(8.dp)) {
                            drawCircle(ChartPalette[i % ChartPalette.size])
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(s.name, style = MiuixTheme.textStyles.footnote2.copy(fontSize = 10.sp), color = scheme.onSurfaceVariantSummary)
                    }
                }
            }
        }
        val grid = scheme.onSurface.copy(alpha = 0.12f)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .pointerInput(spec) {
                    detectTapGestures { off -> cursorFraction = (off.x / size.width).coerceIn(0f, 1f) }
                }
                .pointerInput(spec) {
                    detectDragGestures { change, _ ->
                        cursorFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        change.consume()
                    }
                },
        ) {
            canvasWidth = size.width
            val w = size.width
            val h = size.height
            when (spec.type) {
                "pie", "donut" -> {
                    val total = primarySeries.values.sum().takeIf { it > 0f } ?: 1f
                    val diameter = minOf(w, h) * 0.86f
                    val topLeft = Offset((w - diameter) / 2f, (h - diameter) / 2f)
                    var startAngle = -90f
                    primarySeries.values.forEachIndexed { i, v ->
                        val sweep = v / total * 360f
                        drawArc(
                            color = ChartPalette[i % ChartPalette.size],
                            startAngle = startAngle,
                            sweepAngle = sweep - 1.2f,
                            useCenter = spec.type == "pie",
                            topLeft = topLeft,
                            size = Size(diameter, diameter),
                        )
                        startAngle += sweep
                    }
                    if (spec.type == "donut") {
                        drawCircle(color = cardBg, radius = diameter * 0.30f, center = center)
                    }
                }
                else -> {
                    val all = spec.series.flatMap { it.values }
                    val maxV = all.maxOrNull()?.takeIf { it > 0f } ?: 1f
                    val usableH = h - 8f
                    for (g in 0..4) {
                        val y = usableH * g / 4f
                        drawLine(grid, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    }
                    if (spec.type == "line") {
                        val n = primarySeries.values.size
                        val step = if (n > 1) w / (n - 1) else w
                        spec.series.forEachIndexed { si, s ->
                            val color = ChartPalette[si % ChartPalette.size]
                            val pts = s.values.mapIndexed { i, v -> Offset(i * step, usableH * (1f - v / maxV)) }
                            if (pts.size > 1) {
                                val path = Path().apply {
                                    moveTo(pts.first().x, pts.first().y)
                                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(path, color = color, style = Stroke(width = 4f, cap = StrokeCap.Round))
                            }
                            pts.forEach { drawCircle(color, radius = 4.5f, center = it) }
                        }
                        cursorFraction?.let { f ->
                            val x = f * w
                            drawLine(
                                color = scheme.onSurface.copy(alpha = 0.35f),
                                start = Offset(x, 0f),
                                end = Offset(x, usableH),
                                strokeWidth = 1.5f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                            )
                            cursorIndex?.let { idx ->
                                spec.series.forEachIndexed { si, s ->
                                    s.values.getOrNull(idx)?.let { v ->
                                        drawCircle(
                                            color = ChartPalette[si % ChartPalette.size],
                                            radius = 7f,
                                            center = Offset(idx * step, usableH * (1f - v / maxV)),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val vals = primarySeries.values
                        val gap = w / (vals.size * 5f)
                        val barW = (w - gap * (vals.size + 1)) / vals.size
                        vals.forEachIndexed { i, v ->
                            val left = gap + i * (barW + gap)
                            val bh = usableH * (v / maxV)
                            drawRoundRect(
                                color = ChartPalette[i % ChartPalette.size],
                                topLeft = Offset(left, usableH - bh),
                                size = Size(barW, bh),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f),
                            )
                        }
                    }
                }
            }
        }
        if (cursorIndex != null && spec.type == "line") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                spec.labels.getOrNull(cursorIndex)?.let {
                    Text("$it", style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp), color = scheme.onSurface)
                }
                spec.series.forEachIndexed { i, s ->
                    s.values.getOrNull(cursorIndex)?.let { v ->
                        Text(
                            text = "${s.name}: ${formatChartValue(v)}",
                            style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp),
                            color = ChartPalette[i % ChartPalette.size],
                        )
                    }
                }
            }
        }
        if (spec.labels.isNotEmpty() && spec.type != "pie" && spec.type != "donut") {
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                spec.labels.take(12).forEach { label ->
                    Text(
                        text = label,
                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 10.sp),
                        color = scheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun formatChartValue(v: Float): String =
    if (v == v.toInt().toFloat()) v.toInt().toString() else String.format("%.1f", v)
