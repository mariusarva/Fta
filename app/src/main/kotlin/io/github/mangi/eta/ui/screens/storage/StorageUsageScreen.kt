package io.github.mangi.eta.ui.screens.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.agent.storage.StorageUsageSnapshot
import io.github.mangi.eta.data.repository.StorageUsageRepository
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import kotlinx.coroutines.launch
import java.util.Locale

/** 空间管理（M1）：只读总览 + 分类统计，不提供清理动作。 */
@Composable
internal fun StorageUsageScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var snapshot by remember { mutableStateOf<StorageUsageSnapshot?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        StorageUsageRepository.attach(context)
        snapshot = StorageUsageRepository.snapshot(false)
    }

    MiuixScaffoldPage(title = "空间管理", onBack = onBack) {
        item(key = "storage-overview") {
            val current = snapshot
            EtaPreferenceGroup {
                if (current == null) {
                    EtaPreference(
                        title = "正在扫描…",
                        summary = "统计 Fta 各模块占用与可用空间",
                    )
                } else {
                    EtaPreference(
                        title = "Fta 总占用 " + formatStorageBytes(current.totalBytes),
                        summary = "设备可用 " + formatStorageBytes(current.volumeFreeBytes) +
                            " \/ 总 " + formatStorageBytes(current.volumeTotalBytes),
                    )
                    EtaPreferenceDivider()
                    EtaArrowPreference(
                        title = if (refreshing) "正在扫描…" else "重新扫描",
                        summary = "重新统计各分类占用",
                        enabled = !refreshing,
                        onClick = {
                            if (!refreshing) {
                                refreshing = true
                                scope.launch {
                                    snapshot = StorageUsageRepository.snapshot(true)
                                    refreshing = false
                                }
                            }
                        },
                    )
                }
            }
        }
        item(key = "storage-categories") {
            val current = snapshot
            if (current != null) {
                EtaPreferenceGroup {
                    current.categories.forEachIndexed { index, category ->
                        if (index > 0) EtaPreferenceDivider()
                        val suffix = buildString {
                            if (category.requiresRoot && category.bytes == 0L) append(" · 需 Root")
                        }
                        val detailSuffix = if (category.detail.isNotBlank()) " · " + category.detail else ""
                        EtaArrowPreference(
                            title = category.label,
                            summary = formatStorageBytes(category.bytes) + suffix + detailSuffix,
                            onClick = null,
                        )
                    }
                }
            }
        }
    }
}

private fun formatStorageBytes(bytes: Long): String {
    val value = bytes.coerceAtLeast(0L)
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        value >= gb -> String.format(Locale.US, "%.2f GB", value / gb)
        value >= mb -> String.format(Locale.US, "%.1f MB", value / mb)
        value >= kb -> String.format(Locale.US, "%.1f KB", value / kb)
        else -> "$value B"
    }
}
