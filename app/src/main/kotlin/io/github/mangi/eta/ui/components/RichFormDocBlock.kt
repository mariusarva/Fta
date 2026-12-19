package io.github.mangi.eta.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.ui.components.custom.LocalCustomComposer
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class FormField(
    val id: String,
    val label: String,
    val type: String,
    val options: List<String> = emptyList(),
    val min: Float = 0f,
    val max: Float = 100f,
    val step: Float = 1f,
    val unit: String = "",
)

internal data class FormSpec(val title: String?, val fields: List<FormField>, val submitLabel: String)
internal data class DocSpec(val title: String?, val body: String, val kind: String?)

private fun fenceSupported(trimmed: String, vararg tags: String): Boolean =
    tags.any { trimmed.startsWith("```$it") }

internal fun parseFormSpec(content: String): FormSpec? {
    val trimmed = content.trim()
    if (!fenceSupported(trimmed, "form", "eta-ui")) return null
    val start = trimmed.indexOf('{'); val end = trimmed.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    return runCatching {
        val o = JSONObject(trimmed.substring(start, end + 1))
        val arr = o.optJSONArray("fields") ?: return null
        val fields = List(arr.length()) { i ->
            val f = arr.getJSONObject(i)
            FormField(
                id = f.optString("id").ifBlank { "f$i" },
                label = f.optString("label").ifBlank { "字段 ${i + 1}" },
                type = f.optString("type", "text").lowercase(),
                options = f.optJSONArray("options")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty(),
                min = f.optDouble("min", 0.0).toFloat(),
                max = f.optDouble("max", 100.0).toFloat(),
                step = f.optDouble("step", 1.0).toFloat().takeIf { it > 0f } ?: 1f,
                unit = f.optString("unit"),
            )
        }
        if (fields.isEmpty()) return null
        FormSpec(
            title = o.optString("title").takeIf { it.isNotBlank() },
            fields = fields,
            submitLabel = o.optString("submitLabel").takeIf { it.isNotBlank() } ?: "提交",
        )
    }.getOrNull()
}

internal fun parseDocSpec(content: String): DocSpec? {
    val trimmed = content.trim()
    if (!fenceSupported(trimmed, "doc", "eta-doc")) return null
    val start = trimmed.indexOf('{'); val end = trimmed.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    return runCatching {
        val o = JSONObject(trimmed.substring(start, end + 1))
        val body = o.optString("body")
        if (body.isBlank()) return null
        DocSpec(
            title = o.optString("title").takeIf { it.isNotBlank() },
            body = body,
            kind = o.optString("kind").takeIf { it.isNotBlank() },
        )
    }.getOrNull()
}

@Composable
internal fun RichFormBlock(spec: FormSpec, modifier: Modifier = Modifier) {
    val scheme = MiuixTheme.colorScheme
    val checks = remember(spec) { mutableStateMapOf<String, Boolean>() }
    val texts = remember(spec) { mutableStateMapOf<String, String>() }
    val numbers = remember(spec) { mutableStateMapOf<String, Float>() }
    val composer = LocalCustomComposer.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(themedContentSurface(scheme.surfaceContainerHigh))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        spec.title?.let {
            Text(
                text = it,
                style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = scheme.onSurface,
            )
        }
        spec.fields.forEach { field ->
            when (field.type) {
                "checkbox", "toggle" -> {
                    val checked = checks[field.id] == true
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { checks[field.id] = !checked },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(18.dp).height(18.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (checked) scheme.primary else scheme.onSurface.copy(alpha = 0.10f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) Text("✓", style = MiuixTheme.textStyles.footnote2, color = Color.White)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(field.label, style = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.5.sp), color = scheme.onSurface)
                    }
                }
                "segmented", "segment", "radio" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(field.label, style = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.sp), color = scheme.onSurfaceVariantSummary)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(scheme.onSurface.copy(alpha = 0.05f))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            val current = texts[field.id] ?: field.options.firstOrNull()
                            field.options.forEach { option ->
                                val active = current == option
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) scheme.primary else Color.Transparent)
                                        .clickable { texts[field.id] = option }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = option,
                                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.sp),
                                        color = if (active) scheme.onPrimary else scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                "slider" -> {
                    val current = numbers[field.id] ?: field.min
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(field.label, style = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.sp), color = scheme.onSurfaceVariantSummary, modifier = Modifier.weight(1f))
                            Text(
                                text = "${formatNumber(current)}${field.unit}",
                                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
                                color = scheme.onSurface,
                            )
                        }
                        val span = (field.max - field.min).takeIf { it > 0f } ?: 1f
                        val fraction = ((current - field.min) / span).coerceIn(0f, 1f)
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                                .pointerInput(field) {
                                    detectTapGestures { off ->
                                        numbers[field.id] = (field.min + (off.x / size.width).coerceIn(0f, 1f) * span)
                                    }
                                }
                                .pointerInput(field) {
                                    detectDragGestures { change, _ ->
                                        numbers[field.id] = (field.min + (change.position.x / size.width).coerceIn(0f, 1f) * span)
                                        change.consume()
                                    }
                                },
                        ) {
                            val cy = size.height / 2f
                            val trackH = 5.dp.toPx()
                            val knobR = 9.dp.toPx()
                            val usable = (size.width - knobR * 2f).coerceAtLeast(1f)
                            drawRoundRect(
                                color = scheme.onSurface.copy(alpha = 0.12f),
                                topLeft = Offset(knobR, cy - trackH / 2f),
                                size = Size(usable, trackH),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackH / 2f, trackH / 2f),
                            )
                            drawRoundRect(
                                color = scheme.primary,
                                topLeft = Offset(knobR, cy - trackH / 2f),
                                size = Size(usable * fraction, trackH),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackH / 2f, trackH / 2f),
                            )
                            drawCircle(color = scheme.primary, radius = knobR, center = Offset(knobR + usable * fraction, cy))
                            drawCircle(color = Color.White, radius = knobR * 0.5f, center = Offset(knobR + usable * fraction, cy))
                        }
                    }
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(field.label, style = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.sp), color = scheme.onSurfaceVariantSummary)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(scheme.onSurface.copy(alpha = 0.05f))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            BasicTextField(
                                value = texts[field.id].orEmpty(),
                                onValueChange = { texts[field.id] = it },
                                textStyle = MiuixTheme.textStyles.footnote2.copy(color = scheme.onSurface),
                                cursorBrush = SolidColor(scheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.End)
                .clip(CircleShape)
                .background(scheme.primary)
                .clickable {
                    val parts = mutableListOf<String>()
                    spec.fields.forEach { f ->
                        when (f.type) {
                            "checkbox", "toggle" -> if (checks[f.id] == true) parts += "${f.label}: 是"
                            "segmented", "segment", "radio" -> texts[f.id]?.let { parts += "${f.label}: $it" }
                            "slider" -> parts += "${f.label}: ${formatNumber(numbers[f.id] ?: f.min)}${f.unit}"
                            else -> texts[f.id]?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += "${f.label}: $it" }
                        }
                    }
                    val result = "表单填写结果：\n" + parts.joinToString("\n")
                    composer?.edit { replace(0, length, result) }
                }
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(spec.submitLabel, style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium), color = scheme.onPrimary)
        }
    }
}

private fun formatNumber(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else String.format("%.1f", v)

@Composable
internal fun RichDocBlock(spec: DocSpec, modifier: Modifier = Modifier) {
    val scheme = MiuixTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    var expanded by remember(spec) { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(themedContentSurface(scheme.surfaceContainerHigh))
            .clickable { expanded = !expanded }
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = spec.title ?: "文档",
                style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (spec.kind != null) {
                Text(
                    text = spec.kind,
                    style = MiuixTheme.textStyles.footnote2.copy(fontSize = 10.sp),
                    color = scheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(end = 10.dp),
                )
            }
            Text(
                text = "复制",
                style = MiuixTheme.textStyles.footnote2,
                color = scheme.primary,
                modifier = Modifier.clickable { clipboard.setText(AnnotatedString(spec.body)) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = spec.body,
            style = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.5.sp, lineHeight = 20.sp),
            color = scheme.onSurface,
            maxLines = if (expanded) Int.MAX_VALUE else 6,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
