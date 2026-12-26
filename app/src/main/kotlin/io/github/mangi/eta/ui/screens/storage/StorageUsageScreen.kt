package io.github.mangi.eta.ui.screens.storage

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.agent.storage.StorageCleanAction
import io.github.mangi.eta.agent.storage.StorageCleanOutcome
import io.github.mangi.eta.agent.storage.StorageUsageCleaner
import io.github.mangi.eta.agent.storage.StorageUsageSettings
import io.github.mangi.eta.agent.storage.StorageUsageSnapshot
import io.github.mangi.eta.data.repository.StorageUsageRepository
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 空间管理（M2）：总览 + 分类明细页 + 分类清理动作。 */
@Composable
internal fun StorageUsageScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val uiContext = LocalContext.current
    var snapshot by remember { mutableStateOf<StorageUsageSnapshot?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var detailId by remember { mutableStateOf<String?>(null) }
    var busyAction by remember { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf<StorageCleanAction?>(null) }
    var autoClean by remember { mutableStateOf(StorageUsageSettings.autoCleanEnabled(context)) }
    var records by remember { mutableStateOf(StorageUsageSettings.records(context)) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        StorageUsageRepository.attach(context)
        snapshot = StorageUsageRepository.snapshot(false)
    }

    val activeDetailId = detailId
    if (activeDetailId == null) {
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
                                " / 总 " + formatStorageBytes(current.volumeTotalBytes),
                        )
                        val thresholdBytes = StorageUsageSettings.freeThresholdBytes(context)
                        if (current.volumeFreeBytes < thresholdBytes) {
                            EtaPreferenceDivider()
                            EtaPreference(
                                title = "可用空间不足",
                                summary = "剩余 " + formatStorageBytes(current.volumeFreeBytes) +
                                    "，低于阈值 " + formatStorageBytes(thresholdBytes) + "，建议清理",
                            )
                        }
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
                                onClick = { detailId = category.id },
                            )
                        }
                    }
                }
            }
            item(key = "storage-auto-clean") {
                EtaPreferenceGroup {
                    EtaSwitchPreference(
                        title = "自动清理",
                        summary = "每日最多一次：清理日志 / 应用缓存 / Linux 安装缓存 / Magpie 旧包；不动生成图片、工作区、对话数据库",
                        checked = autoClean,
                        onCheckedChange = { checked ->
                            autoClean = checked
                            StorageUsageSettings.setAutoCleanEnabled(context, checked)
                        },
                    )
                }
            }
            item(key = "storage-clean-records") {
                EtaPreferenceGroup {
                    if (records.isEmpty()) {
                        EtaPreference(title = "清理记录", summary = "暂无清理记录")
                    } else {
                        val formatter = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
                        records.forEachIndexed { index, record ->
                            if (index > 0) EtaPreferenceDivider()
                            EtaPreference(
                                title = record.label,
                                summary = formatStorageBytes(record.freedBytes) + " · " +
                                    formatter.format(Date(record.atMs)),
                            )
                        }
                    }
                }
            }
        }
    } else {
        val category = snapshot?.categories?.firstOrNull { it.id == activeDetailId }
        MiuixScaffoldPage(title = category?.label ?: "分类明细", onBack = { detailId = null }) {
            item(key = "storage-detail-info") {
                if (category == null) {
                    EtaPreferenceGroup {
                        EtaPreference(
                            title = "读取中…",
                            summary = "正在读取该分类的占用数据",
                        )
                    }
                } else {
                    EtaPreferenceGroup {
                        EtaPreference(title = "占用 " + formatStorageBytes(category.bytes))
                        EtaPreferenceDivider()
                        EtaPreference(title = "条目数 " + category.itemCount)
                        EtaPreferenceDivider()
                        EtaPreference(title = "路径", summary = category.detail.ifBlank { "—" })
                        if (category.requiresRoot && category.bytes == 0L) {
                            EtaPreferenceDivider()
                            EtaPreference(title = "需 Root", summary = "该分类占用统计依赖 Root 权限")
                        }
                    }
                }
            }
            item(key = "storage-detail-actions") {
                if (category != null) {
                    val actions = StorageUsageCleaner.actionsFor(category.id)
                    EtaPreferenceGroup {
                        if (actions.isEmpty()) {
                            EtaPreference(
                                title = "暂不支持清理",
                                summary = "该分类的清理动作将在后续版本提供",
                            )
                        } else {
                            actions.forEachIndexed { index, action ->
                                if (index > 0) EtaPreferenceDivider()
                                EtaArrowPreference(
                                    title = action.label,
                                    summary = action.summary,
                                    enabled = busyAction == null,
                                    onClick = { pendingAction = action },
                                )
                            }
                            if (busyAction != null) {
                                EtaPreferenceDivider()
                                EtaPreference(
                                    title = "正在清理…",
                                    summary = "完成后自动重新扫描占用",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingAction?.let { action ->
        val category = snapshot?.categories?.firstOrNull { it.id == activeDetailId }
        android.app.AlertDialog.Builder(uiContext)
            .setTitle(action.label)
            .setMessage(
                action.summary + "\n\n当前占用 " + formatStorageBytes(category?.bytes ?: 0L) + "，确认执行？",
            )
            .setPositiveButton("执行") { _, _ ->
                val categoryId = category?.id
                if (categoryId != null) {
                    pendingAction = null
                    busyAction = action.id
                    scope.launch {
                        val outcome = runCatching {
                            StorageUsageCleaner.clean(context, categoryId, action.id)
                        }.getOrElse { error ->
                            StorageCleanOutcome(
                                freedBytes = 0L,
                                removedCount = 0,
                                message = "清理失败：" + (error.message ?: error.javaClass.simpleName),
                            )
                        }
                        snapshot = StorageUsageRepository.snapshot(true)
                        records = StorageUsageSettings.records(context)
                        busyAction = null
                        Toast.makeText(uiContext, outcome.message, Toast.LENGTH_LONG).show()
                    }
                } else {
                    pendingAction = null
                }
            }
            .setNegativeButton("取消") { _, _ -> pendingAction = null }
            .show()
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
