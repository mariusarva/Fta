package io.github.mangi.eta.ui.pages.providers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.model.provider.CustomBodyFilter
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 自定义请求体编辑器：一个 JSON 对象，留空表示不附加。 */
@Composable
internal fun ProviderCustomBodyEditor(
    raw: String,
    onRawChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val error = remember(raw) {
        when (val parsed = CustomBodyFilter.parseJsonObject(raw)) {
            is CustomBodyFilter.ParseResult.Valid -> null
            is CustomBodyFilter.ParseResult.Invalid -> when (val detail = parsed.error) {
                CustomBodyFilter.CustomBodyValidationError.TooLarge -> "JSON 超过 16 KB"
                CustomBodyFilter.CustomBodyValidationError.InvalidJson -> "JSON 格式错误"
                CustomBodyFilter.CustomBodyValidationError.NotJsonObject -> "必须是 JSON 对象"
                CustomBodyFilter.CustomBodyValidationError.BlankKey -> "字段名不能为空"
                is CustomBodyFilter.CustomBodyValidationError.ProtectedKey ->
                    "字段 ${detail.key} 由协议控制，不能覆盖"
            }
        }
    }
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(
            text = "自定义请求体（JSON 对象，留空不启用）",
            style = MiuixTheme.textStyles.body2,
            color = colors.onSurface,
        )
        Text(
            text = "例如 {\"temperature\": 0.3, \"top_p\": 0.9}；模型级会覆盖服务商级。",
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
            modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
        )
        BasicTextField(
            value = raw,
            onValueChange = onRawChange,
            textStyle = MiuixTheme.textStyles.body2.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp)
                .background(colors.onSurface.copy(alpha = 0.06f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp),
        )
        if (error != null) {
            Text(
                text = error,
                style = MiuixTheme.textStyles.footnote2,
                color = Color(0xFFD34747),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
