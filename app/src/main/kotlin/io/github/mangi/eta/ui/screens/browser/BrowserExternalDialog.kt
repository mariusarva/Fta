package io.github.mangi.eta.ui.screens.browser

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 一个可选的「外部浏览器」应用项。 */
internal data class ExternalBrowserEntry(
    val label: String,
    val packageName: String,
    val activityName: String,
)

/** 列出本机所有能处理 http(s) 链接的应用（Via、小米浏览器、Chrome…），由用户自选。 */
internal fun queryExternalBrowsers(context: Context): List<ExternalBrowserEntry> {
    val pm = context.packageManager
    fun resolve(scheme: String): List<android.content.pm.ResolveInfo> {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("$scheme://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        return runCatching { pm.queryIntentActivities(probe, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY) }
            .getOrDefault(emptyList())
    }
    fun key(info: android.content.pm.ResolveInfo): String? {
        val activity = info.activityInfo ?: return null
        return activity.packageName + "/" + activity.name
    }
    // 真浏览器同时声明 http 与 https；只声明 https 的通常是 App Link / 深链（如电商 App），会冒充「浏览器」
    val httpKeys = resolve("http").mapNotNull(::key).toSet()
    val httpsList = resolve("https")
    val filtered = httpsList.filter { info -> key(info)?.let { it in httpKeys } == true }
    val picked = filtered.ifEmpty { httpsList }
    return picked.mapNotNull { info ->
        val activity = info.activityInfo ?: return@mapNotNull null
        val label = runCatching { info.loadLabel(pm)?.toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: activity.packageName
        ExternalBrowserEntry(label, activity.packageName, activity.name)
    }.distinctBy { it.packageName + "/" + it.activityName }
        .sortedBy { it.label }
}

internal fun launchExternalBrowser(context: Context, entry: ExternalBrowserEntry, url: String): Boolean =
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setClassName(entry.packageName, entry.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

@Composable
internal fun BrowserExternalDialog(
    browsers: List<ExternalBrowserEntry>,
    onDismiss: () -> Unit,
    onPick: (ExternalBrowserEntry) -> Unit,
) {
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
                text = "用其他应用打开",
                style = MiuixTheme.textStyles.title3.copy(fontWeight = FontWeight.SemiBold),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            if (browsers.isEmpty()) {
                Text(
                    text = "没有找到可用的浏览器",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            browsers.forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onPick(entry) }
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.label,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "取消",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
