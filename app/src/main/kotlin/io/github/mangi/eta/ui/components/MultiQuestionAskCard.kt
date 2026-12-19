package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.ask.AskQuestion
import io.github.mangi.eta.agent.ask.PendingAsk
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 多题选择题卡片（对应 `ask_user_question`）：1~4 道题，每题各自单选/多选，
 * 末尾带「其他」输入框。提交后把每题结果拼成一段文本，走既有的自由文本回灌通道。
 */
@Composable
internal fun MultiQuestionAskCard(
    ask: PendingAsk,
    onSubmit: (String) -> Unit,
    onSkip: () -> Unit,
    onEditingChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // 每题已选中的选项 id 集合；key = question.id
    var picked by remember(ask.token) { mutableStateOf(emptyMap<String, Set<String>>()) }
    var others by remember(ask.token) { mutableStateOf(emptyMap<String, String>()) }
    var editing by remember(ask.token) { mutableStateOf(false) }
    var answeredExpanded by remember(ask.token) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val shape = RoundedCornerShape(18.dp)

    LaunchedEffect(editing) { onEditingChanged(editing) }
    LaunchedEffect(editing) {
        if (editing) runCatching { focusRequester.requestFocus() }
    }

    val answer = ask.answer
    if (answer != null && !answeredExpanded) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(color = themedContentSurface(), shape = shape)
                .border(0.5.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.35f), shape)
                .clickable { answeredExpanded = true }
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = ask.question,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = if (answer.skipped) "已跳过" else "已选择：" + answer.labels.joinToString(" | "),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(color = themedContentSurface(), shape = shape)
            .border(0.5.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.35f), shape)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = ask.question,
            style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
            color = MiuixTheme.colorScheme.onSurface,
        )
        if (ask.body.isNotBlank()) {
            Text(
                text = ask.body,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        ask.questions.forEachIndexed { index, question ->
            QuestionBlock(
                index = index,
                question = question,
                picked = picked[question.id].orEmpty(),
                otherText = others[question.id].orEmpty(),
                onToggle = { optionId ->
                    val current = picked[question.id].orEmpty()
                    val next = if (question.multiSelect) {
                        if (optionId in current) current - optionId else current + optionId
                    } else {
                        if (optionId in current) emptySet() else setOf(optionId)
                    }
                    picked = picked + (question.id to next)
                },
                onOtherChange = { text ->
                    others = others + (question.id to text)
                    editing = text.isNotEmpty()
                },
                focusRequester = focusRequester,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "跳过",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier
                    .clickable { onSkip() }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
            Spacer(Modifier.weight(1f))
            val canSubmit = ask.questions.any { q ->
                picked[q.id].orEmpty().isNotEmpty() || others[q.id].orEmpty().isNotBlank()
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (canSubmit) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                        },
                    )
                    .clickable(enabled = canSubmit) {
                        onSubmit(buildMultiAnswerText(ask.questions, picked, others))
                    }
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            ) {
                Text(
                    text = "提交选择",
                    style = MiuixTheme.textStyles.body2,
                    color = if (canSubmit) {
                        MiuixTheme.colorScheme.onPrimary
                    } else {
                        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                    },
                )
            }
        }
    }
}

@Composable
private fun QuestionBlock(
    index: Int,
    question: AskQuestion,
    picked: Set<String>,
    otherText: String,
    onToggle: (String) -> Unit,
    onOtherChange: (String) -> Unit,
    focusRequester: FocusRequester,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${index + 1}. ${question.question}",
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (question.multiSelect) "多选" else "单选",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        question.options.forEach { option ->
            val selected = option.id in picked
            val optionShape = RoundedCornerShape(12.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(optionShape)
                    .background(
                        if (selected) {
                            MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                        } else {
                            MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f)
                        },
                    )
                    .border(
                        width = if (selected) 1.dp else 0.5.dp,
                        color = if (selected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.outline.copy(alpha = 0.3f)
                        },
                        shape = optionShape,
                    )
                    .clickable { onToggle(option.id) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = option.label,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    if (option.recommended) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "推荐",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
                if (option.description.isNotBlank()) {
                    Text(
                        text = option.description,
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        BasicTextField(
            value = otherText,
            onValueChange = onOtherChange,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            textStyle = MiuixTheme.textStyles.body2.copy(color = MiuixTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            singleLine = true,
            decorationBox = { inner ->
                Box {
                    if (otherText.isEmpty()) {
                        Text(
                            text = "其他（自己填写）",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.6f),
                        )
                    }
                    inner()
                }
            },
        )
    }
}

private fun buildMultiAnswerText(
    questions: List<AskQuestion>,
    picked: Map<String, Set<String>>,
    others: Map<String, String>,
): String = buildString {
    questions.forEachIndexed { index, q ->
        if (index > 0) append("\n")
        val labels = q.options.filter { it.id in picked[q.id].orEmpty() }.map { it.label }.toMutableList()
        val other = others[q.id].orEmpty().trim()
        if (other.isNotEmpty()) labels += "其他：$other"
        append(if (labels.isEmpty()) "${index + 1}. ${q.question}：跳过" else "${index + 1}. ${q.question}：" + labels.joinToString("、"))
    }
}
