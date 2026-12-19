package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class TaskCardSpec(val title: String, val date: String?, val status: String?, val steps: List<String>)

internal fun parseTaskCardSpec(content: String): TaskCardSpec? {
    val trimmed = content.trim()
    if (!trimmed.startsWith("```eta-task") && !trimmed.startsWith("```task")) return null
    val firstLineEnd = trimmed.indexOf('\n')
    val body = if (firstLineEnd >= 0) trimmed.substring(firstLineEnd + 1) else ""
    val endFence = body.lastIndexOf("```")
    val raw = (if (endFence >= 0) body.substring(0, endFence) else body).trim()
    if (raw.isEmpty()) return null
    if (raw.startsWith("{")) {
        return runCatching {
            val o = JSONObject(raw)
            val steps = o.optJSONArray("steps")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
            TaskCardSpec(
                title = o.optString("title").ifBlank { "里程碑" },
                date = o.optString("date").takeIf { it.isNotBlank() },
                status = o.optString("status").takeIf { it.isNotBlank() },
                steps = steps,
            )
        }.getOrNull()
    }
    val lines = raw.lines().map { it.trim().removePrefix("-").trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return null
    return TaskCardSpec(
        title = lines.first().removePrefix("#").trim(),
        date = lines.firstOrNull { it.startsWith("日期") }?.substringAfter("：", "")?.trim()?.takeIf { it.isNotBlank() }
            ?: lines.firstOrNull { it.startsWith("日期") }?.substringAfter(":", "")?.trim()?.takeIf { it.isNotBlank() },
        status = lines.firstOrNull { it.startsWith("状态") }?.substringAfter("：", "")?.trim()?.takeIf { it.isNotBlank() }
            ?: lines.firstOrNull { it.startsWith("状态") }?.substringAfter(":", "")?.trim()?.takeIf { it.isNotBlank() },
        steps = lines.drop(1).filterNot { it.startsWith("日期") || it.startsWith("状态") },
    )
}

@Composable
internal fun RichTaskCardBlock(spec: TaskCardSpec, modifier: Modifier = Modifier) {
    val scheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(themedContentSurface(scheme.surfaceContainerHigh))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🏁", style = MiuixTheme.textStyles.footnote1.copy(fontSize = 16.sp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = spec.title,
                style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            spec.status?.let {
                Text(
                    text = it,
                    style = MiuixTheme.textStyles.footnote2.copy(fontSize = 10.5.sp),
                    color = scheme.primary,
                )
            }
        }
        spec.date?.let {
            Text(
                text = it,
                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp),
                color = scheme.onSurfaceVariantSummary,
            )
        }
        spec.steps.forEach { step ->
            Row(verticalAlignment = Alignment.Top) {
                Text("✓", style = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.sp), color = scheme.primary)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = step,
                    style = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.sp, lineHeight = 18.sp),
                    color = scheme.onSurface,
                )
            }
        }
        Spacer(Modifier.height(0.dp))
    }
}
