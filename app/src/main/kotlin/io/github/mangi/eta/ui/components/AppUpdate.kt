package io.github.mangi.eta.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.data.update.AppLatestRelease
import io.github.mangi.eta.data.update.AppUpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 自动检测更新的设置与调度。
 *
 * 复用项目里已有的 [AppUpdateChecker]（`data.update`，带 fork 序列比较与限流区分），
 * 这里只负责三件事：开关、24 小时节流、以及「已忽略的版本不再提示」。
 *
 * 注意：现有的 [AppUpdateChecker.fetchLatest] 返回的是 Release 页面地址，
 * 不是 APK 直链，所以这里不自己下载安装，只把用户带到下载页——
 * 与设置里「检查更新」的既有行为保持一致，避免两套更新通道。
 */
internal object AutoUpdatePrefs {

    private const val PREFS = "eta_auto_update"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST_CHECK = "last_check_at"
    private const val KEY_IGNORED = "ignored_version"
    private const val INTERVAL_MS = 12L * 60 * 60 * 1000

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /** 关掉开关时同时清掉节流时间，下次打开会立刻检查一次。 */
    fun resetThrottle(context: Context) {
        prefs(context).edit().remove(KEY_LAST_CHECK).apply()
    }

    fun shouldCheck(context: Context): Boolean {
        if (!isEnabled(context)) return false
        return System.currentTimeMillis() - prefs(context).getLong(KEY_LAST_CHECK, 0L) >= INTERVAL_MS
    }

    fun markChecked(context: Context) {
        prefs(context).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
    }

    fun isIgnored(context: Context, version: String): Boolean =
        prefs(context).getString(KEY_IGNORED, null) == version

    fun ignore(context: Context, version: String) {
        prefs(context).edit().putString(KEY_IGNORED, version).apply()
    }
}

/** 有新版本时的提示：只提供「前往下载」与「不再提示此版本」。 */
@Composable
internal fun AutoUpdateDialog(
    release: AppLatestRelease,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    EtaWindowDialog(show = true, title = "发现新版本 v${release.version}", onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "当前版本 ${BuildConfig.VERSION_NAME}",
                style = MiuixTheme.textStyles.footnote2,
            )
            Text(
                text = "更新会在浏览器打开 Release 页，下载 APK 后手动安装。可在设置 → 关于 里关闭自动检测。",
                style = MiuixTheme.textStyles.footnote1,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FileCardPill("前往下载", selected = true) {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(release.url),
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    onDismiss()
                }
                FileCardPill("不再提示此版本") {
                    AutoUpdatePrefs.ignore(context, release.version)
                    onDismiss()
                }
                FileCardPill("稍后") { onDismiss() }
            }
        }
    }
}

/**
 * 启动后按需检查一次：开关打开、距上次 ≥12 小时、且该版本没被忽略才发请求。
 * 网络失败静默——自动检查不该在启动时弹错误。
 */
@Composable
internal fun rememberAutoUpdateRelease(): AppLatestRelease? {
    val context = LocalContext.current
    var release by remember { mutableStateOf<AppLatestRelease?>(null) }
    LaunchedEffect(Unit) {
        if (!AutoUpdatePrefs.shouldCheck(context)) return@LaunchedEffect
        AutoUpdatePrefs.markChecked(context)
        val latest = withContext(Dispatchers.IO) {
            runCatching { AppUpdateChecker.fetchLatest() }.getOrNull()
        } ?: return@LaunchedEffect
        if (AutoUpdatePrefs.isIgnored(context, latest.version)) return@LaunchedEffect
        if (AppUpdateChecker.isNewer(latest.version, BuildConfig.VERSION_NAME)) {
            release = latest
        }
    }
    return release
}

/** 设置页用：一个开关的状态与写回，带 SharedPreferences 监听。 */
@Composable
internal fun rememberAutoUpdateEnabled(): Pair<Boolean, (Boolean) -> Unit> {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AutoUpdatePrefs.isEnabled(context)) }
    DisposableEffect(context) {
        val prefs = context.applicationContext.getSharedPreferences("eta_auto_update", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == "enabled") enabled = changed.getBoolean("enabled", true)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return enabled to { value: Boolean ->
        AutoUpdatePrefs.setEnabled(context, value)
        if (!value) AutoUpdatePrefs.resetThrottle(context)
        enabled = value
    }
}
