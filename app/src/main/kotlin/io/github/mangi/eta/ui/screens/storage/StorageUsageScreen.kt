package io.github.mangi.eta.ui.screens.storage

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import io.github.mangi.eta.agent.storage.StorageCleanAction
import io.github.mangi.eta.agent.storage.StorageCleanOutcome
import io.github.mangi.eta.agent.storage.StorageUsageCleaner
import io.github.mangi.eta.agent.storage.StorageUsageReport
import io.github.mangi.eta.agent.storage.StorageUsageSettings
import io.github.mangi.eta.agent.storage.StorageUsageSnapshot
import io.github.mangi.eta.data.repository.StorageUsageRepository
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 空间管理（M5）：总览 → 分类占用 → 分类明细 三级导航，清理记录 / 占用趋势为二级页。 */
@Composable
internal fun StorageUsageScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val uiContext = LocalContext.current
    val pageStack = remember { mutableStateListOf<String>() }
    var snapshot by remember { mutableStateOf<StorageUsageSnapshot?>(StorageUsageRepository.peek()) }
    var refreshing by remember { mutableStateOf(false) }
    var busyAction by remember { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf<StorageCleanAction?>(null) }
    var pendingCategoryId by remember { mutableStateOf<String?>(null) }
    var autoClean by remember { mutableStateOf(StorageUsageSettings.autoCleanEnabled(context)) }
    var records by remember { mutableStateOf(StorageUsageSettings.records(context)) }
    var history by remember { mutableStateOf(StorageUsageSettings.history(context)) }
    val scope = rememberCoroutineScope()

    val currentPage = pageStack.lastOrNull()
    val pop: () -> Unit = {
        if (pageStack.isNotEmpty()) pageStack.removeAt(pageStack.lastIndex)
    }

    BackHandler(enabled = pageStack.isNotEmpty() && pendingAction == null) {
        if (pageStack.isNotEmpty()) pageStack.removeAt(pageStack.lastIndex)
    }

    LaunchedEffect(Unit) {
        StorageUsageRepository.attach(context)
        val cached = snapshot
        if (cached == null) {
            snapshot = StorageUsageRepository.snapshot(false)
        } else if (System.currentTimeMillis() - cached.scannedAtMs > StorageUsageRepository.CACHE_TTL_MS) {
            snapshot = StorageUsageRepository.snapshot(true)
        }
        history = StorageUsageSettings.history(context)
        records = StorageUsageSettings.records(context)
        while (true) {
            delay(StorageUsageRepository.CACHE_TTL_MS)
            val cur = snapshot
            if (cur != null && pendingAction == null && busyAction == null && !refreshing &&
                System.currentTimeMillis() - cur.scannedAtMs > StorageUsageRepository.CACHE_TTL_MS
            ) {
                runCatching { StorageUsageRepository.snapshot(true) }.getOrNull()?.let { fresh ->
                    snapshot = fresh
                    history = StorageUsageSettings.history(context)
                    records = StorageUsageSettings.records(context)
                }
            }
        }
    }

    when {
        currentPage == null -> {
            MiuixScaffoldPage(title = "空间管理", onBack = onBack) {
                item(key = "overview") {
                    val current = snapshot
                    EtaPreferenceGroup {
                        if (current == null) {
                            EtaPreference(
                                title = "正在扫描…",
                                summary = "统计 Fta 各模块占用与可用空间",
                            )
                        } else {
                            EtaArrowPreference(
                                title = "Fta 总占用 " + formatStorageBytes(current.totalBytes),
                                summary = "设备可用 " + formatStorageBytes(current.volumeFreeBytes) +
                                    " / 总 " + formatStorageBytes(current.volumeTotalBytes),
                                onClick = { pageStack.add("categories") },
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
                                summary = "上次扫描 " + fmtTime(current.scannedAtMs) + " · 重新统计各分类占用",
                                enabled = !refreshing,
                                onClick = {
                                    if (!refreshing) {
                                        refreshing = true
                                        scope.launch {
                                            snapshot = StorageUsageRepository.snapshot(true)
                                            history = StorageUsageSettings.history(context)
                                            records = StorageUsageSettings.records(context)
                                            refreshing = false
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
                item(key = "actions") {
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
                        EtaPreferenceDivider()
                        EtaArrowPreference(
                            title = "清理记录",
                            summary = records.firstOrNull()?.let { record ->
                                record.label + " · " + formatStorageBytes(record.freedBytes) +
                                    " · " + fmtTime(record.atMs)
                            } ?: "暂无清理记录",
                            onClick = { pageStack.add("records") },
                        )
                        EtaPreferenceDivider()
                        EtaArrowPreference(
                            title = "导出空间报告",
                            summary = "生成文本报告并分享",
                            onClick = {
                                scope.launch {
                                    val file = runCatching {
                                        StorageUsageReport.export(context, snapshot, history)
                                    }.getOrNull()
                                    if (file == null) {
                                        Toast.makeText(uiContext, "导出失败", Toast.LENGTH_SHORT).show()
                                    } else {
                                        runCatching {
                                            val uri = FileProvider.getUriForFile(
                                                uiContext,
                                                uiContext.packageName + ".fileprovider",
                                                file,
                                            )
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            uiContext.startActivity(Intent.createChooser(intent, "分享空间报告"))
                                        }.onFailure { error ->
                                            Toast.makeText(
                                                uiContext,
                                                "分享失败：" + (error.message ?: error.javaClass.simpleName),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
                item(key = "trend-entry") {
                    EtaPreferenceGroup {
                        val trendSummary = if (history.size < 2) {
                            "数据积累中（已有 " + history.size + " 天）"
                        } else {
                            val minTotal = history.minOf { it.totalBytes }
                            val maxTotal = history.maxOf { it.totalBytes }
                            "近 " + history.size + " 天 · 总占用 " +
                                formatStorageBytes(minTotal) + " ~ " + formatStorageBytes(maxTotal) +
                                " · 可用 " + formatStorageBytes(history.first().freeBytes) + " → " +
                                formatStorageBytes(history.last().freeBytes)
                        }
                        EtaArrowPreference(
                            title = "占用趋势",
                            summary = trendSummary,
                            onClick = { pageStack.add("trend") },
                        )
                    }
                }
            }
        }

        currentPage == "categories" -> {
            val current = snapshot
            MiuixScaffoldPage(title = "分类占用", onBack = pop) {
                item(key = "categories-list") {
                    if (current == null) {
                        EtaPreferenceGroup {
                            EtaPreference(
                                title = "正在扫描…",
                                summary = "统计 Fta 各模块占用与可用空间",
                            )
                        }
                    } else {
                        EtaPreferenceGroup {
                            current.categories.sortedByDescending { it.bytes }
                                .forEachIndexed { index, category ->
                                    if (index > 0) EtaPreferenceDivider()
                                    val suffix = if (category.requiresRoot && category.bytes == 0L) {
                                        " · 需 Root"
                                    } else {
                                        ""
                                    }
                                    EtaArrowPreference(
                                        title = category.label,
                                        summary = formatStorageBytes(category.bytes) + " · " +
                                            storagePct(category.bytes, current.totalBytes) + suffix,
                                        onClick = { pageStack.add("cat:" + category.id) },
                                    )
                                }
                        }
                    }
                }
            }
        }

        currentPage == "records" -> {
            MiuixScaffoldPage(title = "清理记录", onBack = pop) {
                item(key = "records-list") {
                    EtaPreferenceGroup {
                        if (records.isEmpty()) {
                            EtaPreference(title = "清理记录", summary = "暂无清理记录")
                        } else {
                            records.forEachIndexed { index, record ->
                                if (index > 0) EtaPreferenceDivider()
                                EtaPreference(
                                    title = record.label,
                                    summary = formatStorageBytes(record.freedBytes) + " · " +
                                        fmtTime(record.atMs),
                                )
                            }
                        }
                    }
                }
            }
        }

        currentPage == "trend" -> {
            MiuixScaffoldPage(title = "占用趋势", onBack = pop) {
                item(key = "trend-list") {
                    EtaPreferenceGroup {
                        if (history.size < 2) {
                            EtaPreference(
                                title = "数据积累中（已有 " + history.size + " 天）",
                            )
                        } else {
                            val minTotal = history.minOf { it.totalBytes }
                            val maxTotal = history.maxOf { it.totalBytes }
                            EtaPreference(
                                title = "近 " + history.size + " 天趋势",
                                summary = "总占用 " + formatStorageBytes(minTotal) + " ~ " +
                                    formatStorageBytes(maxTotal) + " · 可用 " +
                                    formatStorageBytes(history.first().freeBytes) + " → " +
                                    formatStorageBytes(history.last().freeBytes),
                            )
                            history.takeLast(30).forEach { point ->
                                EtaPreferenceDivider()
                                val dayShort = if (point.day.length >= 10) {
                                    point.day.substring(5)
                                } else {
                                    point.day
                                }
                                EtaPreference(
                                    title = dayShort,
                                    summary = "总占用 " + formatStorageBytes(point.totalBytes) +
                                        " · 可用 " + formatStorageBytes(point.freeBytes),
                                )
                            }
                        }
                    }
                }
            }
        }

        else -> {
            val detailId = currentPage.removePrefix("cat:")
            val category = snapshot?.categories?.firstOrNull { it.id == detailId }
            MiuixScaffoldPage(title = category?.label ?: "分类明细", onBack = pop) {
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
                                        onClick = {
                                            pendingCategoryId = category.id
                                            pendingAction = action
                                        },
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
    }

    pendingAction?.let { action ->
        val category = snapshot?.categories?.firstOrNull { it.id == pendingCategoryId }
        android.app.AlertDialog.Builder(uiContext)
            .setTitle(action.label)
            .setMessage(
                action.summary + "\n\n当前占用 " + formatStorageBytes(category?.bytes ?: 0L) + "，确认执行？",
            )
            .setPositiveButton("执行") { _, _ ->
                val categoryId = pendingCategoryId ?: category?.id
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
                        history = StorageUsageSettings.history(context)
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

private fun storagePct(bytes: Long, total: Long): String =
    ((bytes.coerceAtLeast(0L) * 100L) / total.coerceAtLeast(1L)).toString() + "%"

private fun fmtTime(atMs: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(atMs))
