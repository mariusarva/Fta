package io.github.mangi.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mangi.eta.data.model.CustomQuickPrompt
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 空状态自定义快捷词编辑器：每行一条，格式「标题｜提示词」，最多 6 条，留空即清空。
 * 双 UI 通用（不依赖 miuix / coui 偏好组件），配色跟随系统深浅色。
 */
@Composable
internal fun QuickPromptsEditorDialog(
    show: Boolean,
    prompts: List<CustomQuickPrompt>,
    onDismiss: () -> Unit,
    onSave: (List<CustomQuickPrompt>) -> Unit,
) {
    if (!show) return
    var draft by remember(show) {
        mutableStateOf(prompts.joinToString("\n") { "${it.title}｜${it.prompt}" })
    }
    var error by remember(show) { mutableStateOf<String?>(null) }
    val dark = isSystemInDarkTheme()
    val surface = if (dark) Color(0xFF242428) else Color(0xFFF4F4F7)
    val fieldSurface = if (dark) Color(0xFF303034) else Color.White
    val ink = if (dark) Color(0xFFEDEDF0) else Color(0xFF1B1B1F)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val formWidth = minOf(maxWidth * 0.92f, 460.dp)
            Box(
                modifier = Modifier
                    .width(formWidth)
                    .clip(RoundedCornerShape(24.dp))
                    .background(surface),
            ) {
                Column {
                    Text(
                        text = "自定义快捷词",
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp),
                        style = MiuixTheme.textStyles.title2.copy(
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = ink,
                    )
                    Text(
                        text = "每行一条，写成「标题｜提示词」，最多 6 条。这些词只在空状态建议选「自定义」时出现。",
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                        style = MiuixTheme.textStyles.footnote1.copy(
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        ),
                        color = ink.copy(alpha = 0.62f),
                    )
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        BasicTextField(
                            value = draft,
                            onValueChange = {
                                draft = it
                                error = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(fieldSurface, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                                .heightIn(min = 132.dp)
                                .verticalScroll(rememberScrollState()),
                            textStyle = TextStyle(color = ink, fontSize = 14.sp, lineHeight = 21.sp),
                        )
                        error?.let {
                            Text(
                                text = it,
                                modifier = Modifier.padding(top = 8.dp),
                                style = MiuixTheme.textStyles.footnote1.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                ),
                                color = Color(0xFFD34747),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        EditorButton(text = "取消", secondary = true, ink = ink, onClick = onDismiss)
                        EditorButton(text = "保存", secondary = false, ink = ink) {
                            val parsed = parseQuickPrompts(draft)
                            if (parsed == null) {
                                error = "格式不对：每行都要有「标题｜提示词」，标题和提示词都不能空"
                            } else {
                                onSave(parsed)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 解析失败返回 null；空文本返回空列表（等于清空）。 */
private fun parseQuickPrompts(raw: String): List<CustomQuickPrompt>? {
    val rows = raw.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
    if (rows.isEmpty()) return emptyList()
    val limited = rows.take(6)
    val out = ArrayList<CustomQuickPrompt>(limited.size)
    limited.forEachIndexed { index, line ->
        val cut = line.indexOf('｜').takeIf { it >= 0 } ?: line.indexOf('|')
        if (cut <= 0) return null
        val title = line.substring(0, cut).trim()
        val prompt = line.substring(cut + 1).trim()
        if (title.isEmpty() || prompt.isEmpty()) return null
        out.add(
            CustomQuickPrompt(
                id = "custom-${index + 1}",
                title = title,
                prompt = prompt,
                sendImmediately = false,
            ),
        )
    }
    return out
}

@Composable
private fun EditorButton(
    text: String,
    secondary: Boolean,
    ink: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .padding(start = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (secondary) ink.copy(alpha = 0.08f) else Color(0xFF3B6EF5).copy(alpha = 0.92f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2.copy(
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = if (secondary) ink.copy(alpha = 0.8f) else Color.White,
        )
    }
}
