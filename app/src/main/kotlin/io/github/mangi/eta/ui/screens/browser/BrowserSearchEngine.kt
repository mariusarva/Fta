package io.github.mangi.eta.ui.screens.browser

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 搜索引擎：模板里 %s 是查询词占位。 */
internal data class BrowserSearchEngine(
    val id: String,
    val name: String,
    val template: String,
)

internal object BrowserSearchEngineStore {
    const val CUSTOM_ID = "custom"
    private const val FILE = "eta_browser_search_engine"
    private const val KEY_ID = "engine_id"
    private const val KEY_CUSTOM = "custom_template"

    val presets: List<BrowserSearchEngine> = listOf(
        BrowserSearchEngine("bing", "Bing", "https://www.bing.com/search?q=%s"),
        BrowserSearchEngine("baidu", "百度", "https://www.baidu.com/s?wd=%s"),
        BrowserSearchEngine("sogou", "搜狗", "https://www.sogou.com/web?query=%s"),
        BrowserSearchEngine("so360", "360 搜索", "https://www.so.com/s?q=%s"),
        BrowserSearchEngine("google", "Google", "https://www.google.com/search?q=%s"),
        BrowserSearchEngine("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    )

    /** 默认用 Bing（国内可直连；Google 常打不开）。 */
    val defaultEngine: BrowserSearchEngine = presets.first()

    fun customEngine(template: String): BrowserSearchEngine =
        BrowserSearchEngine(CUSTOM_ID, "自定义", template)

    fun load(context: Context): BrowserSearchEngine {
        val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val id = prefs.getString(KEY_ID, defaultEngine.id) ?: defaultEngine.id
        val custom = prefs.getString(KEY_CUSTOM, "").orEmpty()
        if (id == CUSTOM_ID && custom.contains("%s")) return customEngine(custom)
        return presets.firstOrNull { it.id == id } ?: defaultEngine
    }

    fun save(context: Context, engine: BrowserSearchEngine) {
        context.applicationContext
            .getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ID, engine.id)
            .putString(KEY_CUSTOM, if (engine.id == CUSTOM_ID) engine.template else "")
            .apply()
    }

    fun searchUrl(engine: BrowserSearchEngine, query: String): String =
        engine.template.replace("%s", Uri.encode(query))
}

/** 「搜索引擎」设置弹窗：预设单选 + 自定义模板输入。 */
@Composable
internal fun BrowserSearchEngineDialog(
    show: Boolean,
    current: BrowserSearchEngine,
    onDismiss: () -> Unit,
    onConfirm: (BrowserSearchEngine) -> Unit,
) {
    if (!show) return
    var selectedId by remember(show) { mutableStateOf(current.id) }
    var customTemplate by remember(show) {
        mutableStateOf(
            if (current.id == BrowserSearchEngineStore.CUSTOM_ID) current.template else "https://www.baidu.com/s?wd=%s",
        )
    }
    var error by remember(show) { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 28.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(MiuixTheme.colorScheme.surface)
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "搜索引擎",
                style = MiuixTheme.textStyles.title3.copy(fontWeight = FontWeight.SemiBold),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            BrowserSearchEngineStore.presets.forEach { engine ->
                EngineRow(
                    label = engine.name,
                    selected = selectedId == engine.id,
                    onClick = { selectedId = engine.id },
                )
            }
            EngineRow(
                label = "自定义",
                selected = selectedId == BrowserSearchEngineStore.CUSTOM_ID,
                onClick = { selectedId = BrowserSearchEngineStore.CUSTOM_ID },
            )
            if (selectedId == BrowserSearchEngineStore.CUSTOM_ID) {
                Spacer(Modifier.height(4.dp))
                BasicTextField(
                    value = customTemplate,
                    onValueChange = {
                        customTemplate = it
                        error = null
                    },
                    singleLine = true,
                    textStyle = MiuixTheme.textStyles.body2.copy(color = MiuixTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                )
                Text(
                    text = "模板里用 %s 表示查询词的位置，例如 https://www.baidu.com/s?wd=%s",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            error?.let {
                Text(
                    text = it,
                    style = MiuixTheme.textStyles.footnote2,
                    color = Color(0xFFD34747),
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SearchEngineButton(text = "取消", onClick = onDismiss)
                SearchEngineButton(text = "保存", onClick = {
                    if (selectedId == BrowserSearchEngineStore.CUSTOM_ID) {
                        val template = customTemplate.trim()
                        if (!template.contains("%s")) {
                            error = "模板必须包含 %s（查询词的位置）"
                        } else {
                            onConfirm(BrowserSearchEngineStore.customEngine(template))
                        }
                    } else {
                        val engine = BrowserSearchEngineStore.presets.firstOrNull { it.id == selectedId }
                        if (engine != null) onConfirm(engine)
                    }
                })
            }
        }
    }
}

@Composable
private fun EngineRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(18.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(
                    if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .width(8.dp)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MiuixTheme.colorScheme.surface),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SearchEngineButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(start = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.primary,
        )
    }
}
