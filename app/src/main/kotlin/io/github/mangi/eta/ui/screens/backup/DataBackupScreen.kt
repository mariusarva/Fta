package io.github.mangi.eta.ui.screens.backup

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.core.safeStackTrace
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.data.repository.EtaBackupSummary
import io.github.mangi.eta.data.repository.EtaModuleBackup
import io.github.mangi.eta.data.repository.EtaModuleBackupInfo
import io.github.mangi.eta.data.repository.EtaModuleProjectOption
import io.github.mangi.eta.data.repository.EtaModuleSelection
import io.github.mangi.eta.data.repository.EtaModuleSummary
import io.github.mangi.eta.data.repository.EtaModuleUnitOption
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiConfirmDialog
import io.github.mangi.eta.ui.components.coui.CouiPageBottomSpacer
import io.github.mangi.eta.ui.components.coui.CouiPreference
import io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup
import io.github.mangi.eta.ui.components.coui.CouiScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiText
import io.github.mangi.eta.ui.components.coui.CouiTextKind
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import io.github.mangi.eta.data.model.AutoBackupSettings
import io.github.mangi.eta.agent.automation.AutoBackupAlarm
import io.github.mangi.eta.data.repository.AutoBackupRunner
import io.github.mangi.eta.data.repository.BackupReports
import io.github.mangi.eta.data.repository.AutoBackupResult
import io.github.mangi.eta.data.repository.AutoBackupFile
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.ui.components.coui.CouiSwitchPreference
import io.github.mangi.eta.ui.components.coui.CouiNoticeDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import android.content.Intent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun DataBackupScreen(
    context: Context,
    onBack: () -> Unit,
    onExport: suspend (OutputStream) -> EtaBackupSummary,
    onImport: suspend (InputStream) -> EtaBackupSummary,
    onExportModuleBackup: suspend (EtaModuleSelection, OutputStream) -> EtaModuleSummary,
    onInspectModuleBackup: suspend (InputStream) -> EtaModuleBackupInfo,
    onImportModuleBackup: suspend (InputStream, EtaModuleSelection, Boolean) -> EtaModuleSummary,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }

    // 自动备份
    var autoSettings by remember { mutableStateOf(AutoBackupSettings()) }
    var autoBusy by remember { mutableStateOf(false) }
    var autoStatusText by remember { mutableStateOf("") }
    var autoLocation by remember { mutableStateOf("") }
    var showIntervalDialog by remember { mutableStateOf(false) }
    var showKeepDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showFormatDialog by remember { mutableStateOf(false) }
    var showAutoPage by remember { mutableStateOf(false) }
    var showRecordsPage by remember { mutableStateOf(false) }
    var showLegacySection by remember { mutableStateOf(false) }
    var showWarningDialog by remember { mutableStateOf(false) }
    var autoBackups by remember { mutableStateOf<List<AutoBackupFile>>(emptyList()) }
    fun applyAuto(transform: (AutoBackupSettings) -> AutoBackupSettings) {
        scope.launch {
            SettingsDataStore.updateAutoBackupSettings { transform(it).normalized() }
            autoSettings = runCatching { SettingsDataStore.autoBackupSettings() }.getOrDefault(autoSettings)
            AutoBackupAlarm.refresh(context)
            autoLocation = AutoBackupRunner.locationLabel(context, autoSettings)
            autoStatusText = autoStatusLabel(autoSettings)
        }
    }

    fun runAutoNow() {
        if (autoBusy) return
        autoBusy = true
        AutoBackupRunner.launchManual(context) { result ->
            scope.launch {
                autoSettings = runCatching { SettingsDataStore.autoBackupSettings() }
                    .getOrDefault(autoSettings)
                autoBackups = runCatching { AutoBackupRunner.backups(context, autoSettings) }.getOrDefault(emptyList())
                autoStatusText = when (result) {
                    is AutoBackupResult.Done -> "已备份 ${result.fileName}（${result.sizeBytes / 1024} KB）"
                    is AutoBackupResult.Skipped -> "已跳过：${result.reason}"
                    is AutoBackupResult.Failed -> "失败：${result.message}"
                }
                autoBusy = false
            }
        }
    }

    val directoryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            applyAuto { it.copy(directoryUri = uri.toString()) }
        }
    }

    LaunchedEffect(Unit) {
        autoSettings = runCatching { SettingsDataStore.autoBackupSettings() }
            .getOrDefault(AutoBackupSettings())
        autoLocation = AutoBackupRunner.locationLabel(context, autoSettings)
        autoBackups = runCatching { AutoBackupRunner.backups(context, autoSettings) }.getOrDefault(emptyList())
        autoStatusText = autoStatusLabel(autoSettings)
    }



    fun showFailure(throwable: Throwable) {
        if (throwable is CancellationException) throw throwable
        AndroidAgentLogger.error("Agent backup UI failed: type=${throwable.safeLogType()}\n${throwable.safeStackTrace()}")
        Toast.makeText(
            context,
            throwable.message ?: context.getString(R.string.data_backup_failed),
            Toast.LENGTH_LONG,
        ).show()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            try {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: error(context.getString(R.string.data_backup_file_open_failed))
                val summary = output.use { onExport(it) }
                Toast.makeText(
                    context,
                    context.getString(
                        R.string.data_backup_exported,
                        summary.conversationCount,
                        summary.providerCount,
                        summary.projectCount,
                    ),
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (throwable: Throwable) {
                showFailure(throwable)
            } finally {
                busy = false
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingImportUri = uri
            showImportDialog = true
        }
    }

    // ---- 按单元备份 / 按单元恢复 ----
    var moduleProjects by remember { mutableStateOf<List<EtaModuleProjectOption>>(emptyList()) }
    var moduleUnits by remember { mutableStateOf<List<EtaModuleUnitOption>>(emptyList()) }
    var showModuleExportDialog by remember { mutableStateOf(false) }
    var moduleExportSelection by remember { mutableStateOf(EtaModuleSelection.defaults()) }
    var moduleExportPending by remember { mutableStateOf<EtaModuleSelection?>(null) }
    var showModuleRestoreDialog by remember { mutableStateOf(false) }
    var moduleRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var moduleRestoreInfo by remember { mutableStateOf<EtaModuleBackupInfo?>(null) }
    var moduleRestoreUnits by remember { mutableStateOf<List<String>>(emptyList()) }
    var moduleRestoreSelection by remember { mutableStateOf(EtaModuleSelection.defaults()) }
    var moduleRestoreOverwrite by remember { mutableStateOf(false) }

    val moduleExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        val selection = moduleExportPending
        moduleExportPending = null
        if (uri != null && selection != null) {
            scope.launch {
                busy = true
                try {
                    val output = context.contentResolver.openOutputStream(uri)
                        ?: error(context.getString(R.string.data_backup_file_open_failed))
                    val summary = output.use { onExportModuleBackup(selection, it) }
                    val lines = buildList {
                        add(
                            context.getString(R.string.backup_module_group_projects) +
                                "：" + summary.projectCount +
                                "　会话：" + summary.conversationCount +
                                "　消息：" + summary.messageCount,
                        )
                        add(
                            "文件：" + summary.fileCount +
                                "（" + (summary.fileBytes / 1024L) + " KB）",
                        )
                        add(
                            "模型提供商：" + summary.providerCount +
                                "　角色：" + summary.characterCount +
                                "　技能：" + summary.skillCount +
                                "　MCP：" + summary.mcpCount +
                                "　定时任务：" + summary.taskCount,
                        )
                        addAll(summary.warnings)
                    }
                    showModuleReport(
                        context = context,
                        title = context.getString(R.string.backup_module_export_done),
                        lines = lines,
                        needsRestart = false,
                    )
                } catch (throwable: Throwable) {
                    showFailure(throwable)
                } finally {
                    busy = false
                }
            }
        }
    }

    val moduleRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                try {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: error(context.getString(R.string.data_backup_file_open_failed))
                    val info = input.use { onInspectModuleBackup(it) }
                    if (info.format != EtaModuleBackup.FORMAT) {
                        Toast.makeText(context, R.string.backup_module_invalid_file, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    val units = EtaModuleBackup.presentUnits(info)
                    if (units.isEmpty()) {
                        Toast.makeText(context, R.string.backup_module_nothing_selected, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    moduleRestoreUri = uri
                    moduleRestoreInfo = info
                    moduleRestoreUnits = units
                    moduleRestoreSelection = info.selection
                    moduleRestoreOverwrite = false
                    showModuleRestoreDialog = true
                } catch (throwable: Throwable) {
                    showFailure(throwable)
                } finally {
                    busy = false
                }
            }
        }
    }

    val openModuleExport: () -> Unit = {
        if (!busy) {
            scope.launch {
                moduleProjects = runCatching { EtaModuleBackup.projectOptions(context) }.getOrDefault(emptyList())
                moduleUnits = runCatching { EtaModuleBackup.unitOptions() }.getOrDefault(emptyList())
                moduleExportSelection = EtaModuleSelection.defaults()
                showModuleExportDialog = true
            }
        }
    }

    val openModuleRestore: () -> Unit = {
        if (!busy) {
            moduleRestoreLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
        }
    }

    val onConfirmModuleExport: () -> Unit = {
        val selection = moduleExportSelection
        if (selection.checkedUnitCount() == 0) {
            Toast.makeText(context, R.string.backup_module_nothing_selected, Toast.LENGTH_SHORT).show()
        } else if (!busy) {
            showModuleExportDialog = false
            moduleExportPending = selection
            moduleExportLauncher.launch(defaultModuleBackupFileName())
        }
    }

    val onConfirmModuleRestore: () -> Unit = {
        val uri = moduleRestoreUri
        val info = moduleRestoreInfo
        if (uri != null && info != null && !busy) {
            val selection = moduleRestoreSelection
            val overwrite = moduleRestoreOverwrite
            if (selection.checkedUnitCount() == 0) {
                Toast.makeText(context, R.string.backup_module_nothing_selected, Toast.LENGTH_SHORT).show()
            } else {
                showModuleRestoreDialog = false
                val runRestore: () -> Unit = {
                    scope.launch {
                        busy = true
                        try {
                            // SAF 的 InputStream 只能读一次：每次恢复重新 openInputStream。
                            val input = context.contentResolver.openInputStream(uri)
                                ?: error(context.getString(R.string.data_backup_file_open_failed))
                            val summary = input.use { onImportModuleBackup(it, selection, overwrite) }
                            val lines = buildList {
                                add(
                                    context.getString(R.string.backup_module_group_projects) +
                                        "：" + summary.projectCount +
                                        "　会话：" + summary.conversationCount +
                                        "　消息：" + summary.messageCount,
                                )
                                add(
                                    "文件：" + summary.fileCount +
                                        "（" + (summary.fileBytes / 1024L) + " KB）",
                                )
                                add(
                                    "跳过文本：" + summary.skippedTextCount +
                                        "　跳过图片：" + summary.strippedImageCount,
                                )
                                addAll(summary.warnings)
                                if (summary.pendingRestart) {
                                    add(context.getString(R.string.backup_module_restore_pending_restart))
                                }
                            }
                            showModuleReport(
                                context = context,
                                title = context.getString(R.string.backup_module_restore_done),
                                lines = lines,
                                needsRestart = summary.pendingRestart,
                            )
                        } catch (throwable: Throwable) {
                            showFailure(throwable)
                        } finally {
                            moduleRestoreUri = null
                            moduleRestoreInfo = null
                            busy = false
                        }
                    }
                }
                if (selection.memory) {
                    runCatching {
                        android.app.AlertDialog.Builder(context)
                            .setTitle(R.string.backup_module_restore)
                            .setMessage(R.string.backup_module_memory_overwrite_warning)
                            .setPositiveButton(R.string.backup_module_confirm_restore) { _, _ -> runRestore() }
                            .setNegativeButton(R.string.action_cancel, null)
                            .show()
                    }.onFailure {
                        Toast.makeText(context, R.string.backup_module_memory_overwrite_warning, Toast.LENGTH_LONG).show()
                    }
                } else {
                    runRestore()
                }
            }
        }
    }

    val confirmImportText = if (busy) {
        stringResource(R.string.data_backup_working)
    } else {
        stringResource(R.string.action_import)
    }
    val onDismissImport: () -> Unit = {
        if (!busy) {
            showImportDialog = false
            pendingImportUri = null
        }
    }
    val onConfirmImport: () -> Unit = {
        val uri = pendingImportUri
        if (uri != null) {
            showImportDialog = false
            scope.launch {
                busy = true
                try {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: error(context.getString(R.string.data_backup_file_open_failed))
                    val summary = input.use { onImport(it) }
                    val base = if (summary.pendingRestart) {
                        context.getString(
                            R.string.data_backup_imported_restart,
                            summary.conversationCount,
                            summary.providerCount,
                            summary.projectCount,
                        )
                    } else {
                        context.getString(
                            R.string.data_backup_imported,
                            summary.conversationCount,
                            summary.providerCount,
                            summary.projectCount,
                        )
                    }
                    val notes = buildList {
                        if (summary.droppedFields.isNotEmpty()) {
                            add("备份里有当前版本不认识的字段（${summary.droppedFields.joinToString("、")}），已忽略")
                        }
                        addAll(summary.warnings)
                        if (summary.pendingRestart) {
                            add("私有文件已解包到暂存区，需要重启 App 才会覆盖到正式目录")
                        }
                    }
                    if (notes.isEmpty()) {
                        Toast.makeText(context, base, Toast.LENGTH_LONG).show()
                    } else {
                        showImportReport(context, base, notes, summary.pendingRestart)
                    }
                } catch (throwable: Throwable) {
                    showFailure(throwable)
                } finally {
                    pendingImportUri = null
                    busy = false
                }
            }
        }
    }

    val lastBackupText = remember(autoBackups, autoSettings) {
        val latestAt = autoBackups.mapNotNull { backup ->
            Regex("(\\d{8})-(\\d{6})").find(backup.name)?.value?.let { stamp ->
                runCatching { SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).parse(stamp)?.time }.getOrNull()
            }
        }.maxOrNull() ?: autoSettings.lastAt.takeIf { it > 0L }
        if (latestAt != null) {
            SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(latestAt))
        } else {
            "暂无"
        }
    }
    val autoSummaryText = "每 ${autoSettings.intervalHours} 小时 · 保留 ${autoSettings.keepCount} 份 · " +
        (if (autoSettings.format == AutoBackupSettings.FORMAT_FULL) "全量 zip" else "仅数据 JSON") +
        " · " + autoLocation

    if (showAutoPage) {
        when (LocalUiStyle.current) {
            AppearanceUiStyle.COUI -> {
                CouiScaffoldPage(
                    title = "自动备份",
                    onBack = { showAutoPage = false },
                    overlay = {},
                ) {
                    CouiPreferenceGroup(title = "自动备份") {
                        item {
                            CouiSwitchPreference(
                                title = "启用自动备份",
                                summary = if (autoBusy) stringResource(R.string.data_backup_working) else autoStatusText,
                                checked = autoSettings.enabled,
                                enabled = !autoBusy,
                                onCheckedChange = { value -> applyAuto { it.copy(enabled = value) } },
                            )
                        }
                        item {
                            CouiPreference(
                                title = "备份间隔",
                                value = "${autoSettings.intervalHours} 小时",
                                onClick = { showIntervalDialog = true },
                            )
                        }
                        item {
                            CouiPreference(
                                title = "保留份数",
                                value = "${autoSettings.keepCount} 份",
                                onClick = { showKeepDialog = true },
                            )
                        }
                        item {
                            CouiPreference(
                                title = "备份格式",
                                value = if (autoSettings.format == AutoBackupSettings.FORMAT_FULL) "全量 zip" else "仅数据 JSON",
                                onClick = { showFormatDialog = true },
                            )
                        }
                        item {
                            CouiPreference(
                                title = "保存位置",
                                summary = autoLocation,
                                onClick = { directoryPicker.launch(null) },
                            )
                        }
                        item {
                            CouiPreference(
                                title = "立即备份一次",
                                enabled = !autoBusy,
                                onClick = { runAutoNow() },
                            )
                        }
                    }
                    CouiPageBottomSpacer()
                }
            }

            AppearanceUiStyle.MIUIX -> {
                MiuixScaffoldPage(
                    title = "自动备份",
                    onBack = { showAutoPage = false },
                    overlay = {},
                ) {
                    item(key = "auto_settings") {
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .padding(top = 8.dp, bottom = 12.dp),
                        ) {
                            SwitchPreference(
                                title = "启用自动备份",
                                summary = if (autoBusy) {
                                    stringResource(R.string.data_backup_working)
                                } else {
                                    autoStatusText
                                },
                                checked = autoSettings.enabled,
                                enabled = !autoBusy,
                                onCheckedChange = { value -> applyAuto { it.copy(enabled = value) } },
                            )
                            ArrowPreference(
                                title = "备份间隔",
                                endActions = { Text("${autoSettings.intervalHours} 小时") },
                                onClick = { showIntervalDialog = true },
                            )
                            ArrowPreference(
                                title = "保留份数",
                                endActions = { Text("${autoSettings.keepCount} 份") },
                                onClick = { showKeepDialog = true },
                            )
                            ArrowPreference(
                                title = "备份格式",
                                endActions = {
                                    Text(
                                        if (autoSettings.format == AutoBackupSettings.FORMAT_FULL) "全量 zip" else "仅数据 JSON"
                                    )
                                },
                                onClick = { showFormatDialog = true },
                            )
                            ArrowPreference(
                                title = "保存位置",
                                summary = autoLocation,
                                onClick = { directoryPicker.launch(null) },
                            )
                            ArrowPreference(
                                title = "立即备份一次",
                                enabled = !autoBusy,
                                onClick = { runAutoNow() },
                            )
                        }
                    }
                }
            }
        }
    } else if (showRecordsPage) {
        when (LocalUiStyle.current) {
            AppearanceUiStyle.COUI -> {
                CouiScaffoldPage(
                    title = "备份记录",
                    onBack = { showRecordsPage = false },
                    overlay = {},
                ) {
                    CouiPreferenceGroup(title = "备份记录") {
                        item {
                            CouiPreference(
                                title = "最近一次备份/恢复报告",
                                summary = "记录每次操作的跳过项与失败原因",
                                onClick = { showBackupReport(context) },
                            )
                        }
                        item {
                            CouiPreference(
                                title = "备份历史",
                                value = "${autoBackups.size} 份",
                                onClick = { showHistoryDialog = true },
                            )
                        }
                    }
                    CouiPageBottomSpacer()
                }
            }

            AppearanceUiStyle.MIUIX -> {
                MiuixScaffoldPage(
                    title = "备份记录",
                    onBack = { showRecordsPage = false },
                    overlay = {},
                ) {
                    item(key = "records") {
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .padding(top = 8.dp, bottom = 12.dp),
                        ) {
                            ArrowPreference(
                                title = "最近一次备份/恢复报告",
                                summary = "记录每次操作的跳过项与失败原因",
                                onClick = { showBackupReport(context) },
                            )
                            ArrowPreference(
                                title = "备份历史",
                                endActions = { Text("${autoBackups.size} 份") },
                                onClick = { showHistoryDialog = true },
                            )
                        }
                    }
                }
            }
        }
    } else {
        when (LocalUiStyle.current) {
            AppearanceUiStyle.COUI -> {
                CouiScaffoldPage(
                    title = stringResource(R.string.data_backup_title),
                    onBack = onBack,
                    overlay = {
                        CouiConfirmDialog(
                            visible = showImportDialog,
                            title = stringResource(R.string.data_backup_import_confirm_title),
                            message = stringResource(R.string.data_backup_import_confirm_summary),
                            confirmText = confirmImportText,
                            confirmEnabled = !busy,
                            cancelEnabled = !busy,
                            destructive = true,
                            onConfirm = onConfirmImport,
                            onDismissRequest = onDismissImport,
                        )
                    },
                ) {
                    CouiPreferenceGroup {
                        item {
                            CouiPreference(
                                title = "上次备份",
                                summary = lastBackupText,
                                enabled = !autoBusy,
                                trailing = {
                                    CouiText(
                                        text = "立即备份",
                                        kind = CouiTextKind.ItemValue,
                                        color = COUITheme.colorScheme.primary,
                                    )
                                },
                                onClick = { if (!autoBusy) runAutoNow() },
                            )
                        }
                        item {
                            CouiPreference(
                                title = "自动备份",
                                summary = autoSummaryText,
                                onClick = { showAutoPage = true },
                            )
                        }
                    }
                    CouiPreferenceGroup {
                        item {
                            CouiPreference(
                                title = stringResource(R.string.data_backup_warning_title),
                                summary = null,
                                showChevron = false,
                                onClick = { showWarningDialog = true },
                            )
                        }
                        item {
                            CouiPreference(
                                title = stringResource(R.string.backup_module_export),
                                summary = if (busy) {
                                    stringResource(R.string.data_backup_working)
                                } else {
                                    null
                                },
                                enabled = !busy,
                                onClick = openModuleExport,
                            )
                        }
                        item {
                            CouiPreference(
                                title = stringResource(R.string.backup_module_restore),
                                enabled = !busy,
                                onClick = openModuleRestore,
                            )
                        }
                    }
                    CouiPreferenceGroup {
                        item {
                            CouiSwitchPreference(
                                title = "自动备份",
                                summary = autoSummaryText,
                                checked = autoSettings.enabled,
                                enabled = !autoBusy,
                                onCheckedChange = { value -> applyAuto { it.copy(enabled = value) } },
                            )
                        }
                        item {
                            CouiPreference(
                                title = "自动备份设置",
                                summary = "间隔 · 份数 · 格式 · 保存位置",
                                onClick = { showAutoPage = true },
                            )
                        }
                    }
                    CouiPreferenceGroup {
                        item {
                            CouiPreference(
                                title = "备份记录",
                                value = "${autoBackups.size} 份",
                                onClick = { showRecordsPage = true },
                            )
                        }
                    }
                    CouiPreferenceGroup {
                        item {
                            CouiPreference(
                                title = "兼容旧版（整体 JSON 导出 / 整体恢复）",
                                summary = null,
                                showChevron = true,
                                onClick = { showLegacySection = !showLegacySection },
                            )
                        }
                        if (showLegacySection) {
                            item {
                                CouiPreference(
                                    title = stringResource(R.string.data_backup_export),
                                    summary = if (busy) {
                                        stringResource(R.string.data_backup_working)
                                    } else {
                                        stringResource(R.string.data_backup_export_summary)
                                    },
                                    enabled = !busy,
                                    trailing = if (busy) {
                                        { InfiniteProgressIndicator(size = 20.dp) }
                                    } else {
                                        null
                                    },
                                    onClick = { exportLauncher.launch(defaultBackupFileName()) },
                                )
                            }
                            item {
                                CouiPreference(
                                    title = stringResource(R.string.data_backup_import),
                                    summary = stringResource(R.string.data_backup_import_summary),
                                    enabled = !busy,
                                    onClick = {
                                        importLauncher.launch(arrayOf("application/json", "text/plain", "application/zip", "application/octet-stream"))
                                    },
                                )
                            }
                        }
                    }
                    CouiPageBottomSpacer()
                }
            }

            AppearanceUiStyle.MIUIX -> {
                MiuixScaffoldPage(
                    title = stringResource(R.string.data_backup_title),
                    onBack = onBack,
                    overlay = {
                        GlassDialog(
                            show = showImportDialog,
                            backdrop = currentGlassOverlayBackdrop(),
                            title = stringResource(R.string.data_backup_import_confirm_title),
                            summary = stringResource(R.string.data_backup_import_confirm_summary),
                            onDismissRequest = onDismissImport,
                        ) {
                            MiuixDialogActions(
                                confirmText = confirmImportText,
                                destructive = true,
                                cancelEnabled = !busy,
                                confirmEnabled = !busy,
                                onCancel = onDismissImport,
                                onConfirm = onConfirmImport,
                            )
                        }
                    },
                ) {
                    item(key = "status") {
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .padding(top = 8.dp, bottom = 12.dp),
                        ) {
                            ArrowPreference(
                                title = "上次备份",
                                summary = lastBackupText,
                                enabled = !autoBusy,
                                endActions = { Text("立即备份") },
                                onClick = { if (!autoBusy) runAutoNow() },
                            )
                            ArrowPreference(
                                title = "自动备份",
                                summary = autoSummaryText,
                                onClick = { showAutoPage = true },
                            )
                        }
                    }
                    item(key = "warning") {
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                        ) {
                            ArrowPreference(
                                title = stringResource(R.string.data_backup_warning_title),
                                endActions = { Text("详情") },
                                onClick = { showWarningDialog = true },
                            )
                        }
                    }
                    item(key = "modules") {
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                        ) {
                            ArrowPreference(
                                title = stringResource(R.string.backup_module_export),
                                summary = if (busy) stringResource(R.string.data_backup_working) else "",
                                enabled = !busy,
                                onClick = openModuleExport,
                            )
                            ArrowPreference(
                                title = stringResource(R.string.backup_module_restore),
                                enabled = !busy,
                                onClick = openModuleRestore,
                            )
                        }
                    }
                    item(key = "auto") {
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                        ) {
                            SwitchPreference(
                                title = "自动备份",
                                summary = autoSummaryText,
                                checked = autoSettings.enabled,
                                enabled = !autoBusy,
                                onCheckedChange = { value -> applyAuto { it.copy(enabled = value) } },
                            )
                            ArrowPreference(
                                title = "自动备份设置",
                                summary = "间隔 · 份数 · 格式 · 保存位置",
                                onClick = { showAutoPage = true },
                            )
                        }
                    }
                    item(key = "records") {
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                        ) {
                            ArrowPreference(
                                title = "备份记录",
                                endActions = { Text("${autoBackups.size} 份") },
                                onClick = { showRecordsPage = true },
                            )
                        }
                    }
                    item(key = "legacy") {
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                        ) {
                            ArrowPreference(
                                title = "兼容旧版（整体 JSON 导出 / 整体恢复）",
                                onClick = { showLegacySection = !showLegacySection },
                            )
                            if (showLegacySection) {
                                ArrowPreference(
                                    title = stringResource(R.string.data_backup_export),
                                    summary = if (busy) {
                                        stringResource(R.string.data_backup_working)
                                    } else {
                                        stringResource(R.string.data_backup_export_summary)
                                    },
                                    enabled = !busy,
                                    endActions = {
                                        if (busy) {
                                            InfiniteProgressIndicator(size = 20.dp)
                                        }
                                    },
                                    onClick = {
                                        exportLauncher.launch(defaultBackupFileName())
                                    },
                                )
                                ArrowPreference(
                                    title = stringResource(R.string.data_backup_import),
                                    summary = stringResource(R.string.data_backup_import_summary),
                                    enabled = !busy,
                                    onClick = {
                                        importLauncher.launch(arrayOf("application/json", "text/plain", "application/zip", "application/octet-stream"))
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- 按单元备份 / 按单元恢复对话框 ----
    ModuleExportDialog(
        show = showModuleExportDialog,
        uiStyle = LocalUiStyle.current,
        selection = moduleExportSelection,
        projects = moduleProjects,
        units = moduleUnits,
        busy = busy,
        onChange = { moduleExportSelection = it },
        onDismiss = { if (!busy) showModuleExportDialog = false },
        onConfirm = onConfirmModuleExport,
    )
    ModuleRestoreDialog(
        show = showModuleRestoreDialog,
        uiStyle = LocalUiStyle.current,
        info = moduleRestoreInfo,
        units = moduleRestoreUnits,
        selection = moduleRestoreSelection,
        overwrite = moduleRestoreOverwrite,
        busy = busy,
        onChange = { moduleRestoreSelection = it },
        onOverwriteChange = { moduleRestoreOverwrite = it },
        onDismiss = { if (!busy) showModuleRestoreDialog = false },
        onConfirm = onConfirmModuleRestore,
    )

    // ---- 自动备份对话框 ----
    AutoBackupChoiceDialog(
        show = showIntervalDialog,
        uiStyle = LocalUiStyle.current,
        title = "备份间隔",
        summary = "备份间隔越短，越费电；1 小时档不看内容指纹，每次都会写一份。",
        options = AutoBackupSettings.INTERVAL_OPTIONS.map { it.toString() to "$it 小时" },
        selected = autoSettings.intervalHours.toString(),
        onDismiss = { showIntervalDialog = false },
        onPick = { value ->
            showIntervalDialog = false
            applyAuto { it.copy(intervalHours = value.toIntOrNull() ?: it.intervalHours) }
        },
        customInput = AutoBackupCustomInput(
            label = "自定义间隔",
            placeholder = "1–720",
            current = autoSettings.intervalHours.toString(),
            range = AutoBackupSettings.MIN_INTERVAL_HOURS..AutoBackupSettings.MAX_INTERVAL_HOURS,
            suffix = "小时",
        ),
    )
    AutoBackupChoiceDialog(
        show = showKeepDialog,
        uiStyle = LocalUiStyle.current,
        title = "保留份数",
        summary = "超出的按时间戳倒序删除最旧的。预设之外可直接输入 1–60 的任意份数。",
        options = AutoBackupSettings.KEEP_OPTIONS.map { it.toString() to "$it 份" },
        selected = autoSettings.keepCount.toString(),
        onDismiss = { showKeepDialog = false },
        onPick = { value ->
            showKeepDialog = false
            applyAuto { it.copy(keepCount = value.toIntOrNull() ?: it.keepCount) }
        },
        customInput = AutoBackupCustomInput(
            label = "自定义份数",
            placeholder = "1–60",
            current = autoSettings.keepCount.toString(),
            range = AutoBackupSettings.MIN_KEEP_COUNT..AutoBackupSettings.MAX_KEEP_COUNT,
            suffix = "份",
        ),
    )
    AutoBackupChoiceDialog(
        show = showFormatDialog,
        uiStyle = LocalUiStyle.current,
        title = "备份格式",
        summary = "全量 zip 会一并打包私有文件（模型、日志、技能），体积更大。",
        options = listOf(
            AutoBackupSettings.FORMAT_JSON to "仅数据 JSON",
            AutoBackupSettings.FORMAT_FULL to "全量 zip",
        ),
        selected = autoSettings.format,
        onDismiss = { showFormatDialog = false },
        onPick = { value ->
            showFormatDialog = false
            applyAuto { it.copy(format = value) }
        },
    )
    AutoBackupHistoryDialog(
        show = showHistoryDialog,
        uiStyle = LocalUiStyle.current,
        backups = autoBackups,
        onDismiss = { showHistoryDialog = false },
        onDelete = { backup ->
            runCatching { backup.delete() }
            autoBackups = runCatching { AutoBackupRunner.backups(context, autoSettings) }
                .getOrDefault(emptyList())
        },
    )

    // ---- 警告详情弹窗 ----
    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> CouiNoticeDialog(
            visible = showWarningDialog,
            title = stringResource(R.string.data_backup_warning_title),
            message = stringResource(R.string.data_backup_warning_summary),
            confirmText = stringResource(R.string.action_close),
            onDismissRequest = { showWarningDialog = false },
        )

        AppearanceUiStyle.MIUIX -> GlassDialog(
            show = showWarningDialog,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.data_backup_warning_title),
            summary = stringResource(R.string.data_backup_warning_summary),
            onDismissRequest = { showWarningDialog = false },
        ) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.action_close),
                onCancel = { showWarningDialog = false },
                onConfirm = { showWarningDialog = false },
            )
        }
    }
}

/** 自定义数值输入：预设档位之外的任意值，越界时按区间夹紧。 */
private data class AutoBackupCustomInput(
    val label: String,
    val placeholder: String,
    val current: String,
    val range: IntRange,
    val suffix: String,
)

/**
 * 自动备份的档位选择弹窗：值与文案成对传入，选中后立即落库。
 *
 * 弹窗按当前 UI 样式分派：COUI 走 COUI 的 OverlayDialog，MIUIX 走 GlassDialog。
 * 之前只写 GlassDialog，在 COUI 样式下没有 Miuix 弹窗宿主，点上去完全没反应。
 */
@Composable
private fun AutoBackupChoiceDialog(
    show: Boolean,
    uiStyle: AppearanceUiStyle,
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    summary: String? = null,
    customInput: AutoBackupCustomInput? = null,
) {
    when (uiStyle) {
        AppearanceUiStyle.COUI -> CouiNoticeDialog(
            visible = show,
            title = title,
            message = summary,
            confirmText = stringResource(R.string.action_close),
            onDismissRequest = onDismiss,
        ) {
            AutoBackupChoiceList(
                options = options,
                selected = selected,
                onPick = onPick,
                customInput = customInput,
                textColor = COUITheme.colorScheme.labelPrimary,
                accentColor = COUITheme.colorScheme.primary,
                textStyle = COUITheme.textStyles.bodyM,
                valueStyle = COUITheme.textStyles.bodyM,
            )
        }
        AppearanceUiStyle.MIUIX -> GlassDialog(
            show = show,
            backdrop = currentGlassOverlayBackdrop(),
            title = title,
            summary = summary,
            onDismissRequest = onDismiss,
        ) {
            AutoBackupChoiceList(
                options = options,
                selected = selected,
                onPick = onPick,
                customInput = customInput,
                textColor = MiuixTheme.colorScheme.onSurface,
                accentColor = MiuixTheme.colorScheme.primary,
                textStyle = MiuixTheme.textStyles.body2,
                valueStyle = MiuixTheme.textStyles.footnote1,
            )
        }
    }
}

@Composable
private fun AutoBackupChoiceList(
    options: List<Pair<String, String>>,
    selected: String,
    onPick: (String) -> Unit,
    customInput: AutoBackupCustomInput?,
    textColor: Color,
    accentColor: Color,
    textStyle: TextStyle,
    valueStyle: TextStyle,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        options.forEach { (value, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPick(value) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = textStyle,
                    color = textColor,
                    modifier = Modifier.weight(1f),
                )
                if (value == selected) {
                    Text(text = "已选", style = valueStyle, color = accentColor)
                }
            }
        }
        if (customInput != null) {
            var draft by remember(customInput.current, selected) {
                mutableStateOf(customInput.current)
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = customInput.label,
                    style = textStyle,
                    color = textColor,
                    modifier = Modifier.weight(1f),
                )
                BasicTextField(
                    value = draft,
                    onValueChange = { raw -> draft = raw.filter(Char::isDigit).take(3) },
                    singleLine = true,
                    textStyle = textStyle.copy(color = textColor),
                    cursorBrush = SolidColor(accentColor),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .width(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    decorationBox = { inner ->
                        Box {
                            if (draft.isEmpty()) {
                                Text(
                                    text = customInput.placeholder,
                                    style = textStyle,
                                    color = textColor.copy(alpha = 0.4f),
                                )
                            }
                            inner()
                        }
                    },
                )
                Spacer(Modifier.width(6.dp))
                Text(text = customInput.suffix, style = valueStyle, color = accentColor)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "应用",
                    style = valueStyle,
                    color = if (draft.toIntOrNull() != null) accentColor else textColor.copy(alpha = 0.35f),
                    modifier = Modifier.clickable(enabled = draft.toIntOrNull() != null) {
                        val parsed = draft.toIntOrNull() ?: return@clickable
                        onPick(parsed.coerceIn(customInput.range.first, customInput.range.last).toString())
                    },
                )
            }
        }
    }
}

/** 备份历史：列出文件并可单份删除。 */
@Composable
private fun AutoBackupHistoryDialog(
    show: Boolean,
    uiStyle: AppearanceUiStyle,
    backups: List<AutoBackupFile>,
    onDismiss: () -> Unit,
    onDelete: (AutoBackupFile) -> Unit,
) {
    val summary = if (backups.isEmpty()) "还没有备份文件。" else "点击删除单份备份。"
    when (uiStyle) {
        AppearanceUiStyle.COUI -> CouiNoticeDialog(
            visible = show,
            title = "备份历史",
            message = summary,
            confirmText = stringResource(R.string.action_close),
            onDismissRequest = onDismiss,
        ) {
            AutoBackupHistoryList(
                backups = backups,
                onDelete = onDelete,
                textColor = COUITheme.colorScheme.labelPrimary,
                accentColor = COUITheme.colorScheme.primary,
                textStyle = COUITheme.textStyles.bodyM,
            )
        }
        AppearanceUiStyle.MIUIX -> GlassDialog(
            show = show,
            backdrop = currentGlassOverlayBackdrop(),
            title = "备份历史",
            summary = summary,
            onDismissRequest = onDismiss,
        ) {
            AutoBackupHistoryList(
                backups = backups,
                onDelete = onDelete,
                textColor = MiuixTheme.colorScheme.onSurface,
                accentColor = MiuixTheme.colorScheme.primary,
                textStyle = MiuixTheme.textStyles.footnote1,
            )
        }
    }
}

@Composable
private fun AutoBackupHistoryList(
    backups: List<AutoBackupFile>,
    onDelete: (AutoBackupFile) -> Unit,
    textColor: Color,
    accentColor: Color,
    textStyle: TextStyle,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        backups.take(20).forEach { backup ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = backup.name,
                    style = textStyle,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "删除",
                    style = textStyle,
                    color = accentColor,
                    modifier = Modifier.clickable { onDelete(backup) },
                )
            }
        }
    }
}

/** 自动备份状态一行文案：优先显示失败原因，其次显示上次成功时间。 */
private fun autoStatusLabel(settings: AutoBackupSettings): String = when {
    settings.lastError.isNotBlank() -> "上次失败：${settings.lastError}"
    // 带年份：跨年备份只看 MM-dd 会误读。
    settings.lastAt > 0L -> "上次备份：" + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        .format(Date(settings.lastAt))
    else -> "还没有备份过。"
}

private fun defaultBackupFileName(): String =
    "Fta-backup-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.eta-backup.json"

/**
 * 恢复完成后的诊断报告。
 *
 * 之前恢复「看起来没反应」或「数据少了」时，用户拿不到任何线索：
 * 超长字段被静默跳过、未知字段被丢弃、私有文件要重启才生效，全都没有提示。
 * 这里一次性把摘要和逐条说明摆出来，需要重启的直接给按钮。
 */
private fun showImportReport(
    context: Context,
    title: String,
    notes: List<String>,
    needsRestart: Boolean,
) {
    val body = notes.joinToString("\n\n") { "• $it" }
    val builder = android.app.AlertDialog.Builder(context)
        .setTitle(title)
        .setMessage(body)
        .setPositiveButton(if (needsRestart) "立即重启" else "知道了") { _, _ ->
            if (needsRestart) restartApp(context)
        }
    if (needsRestart) builder.setNegativeButton("稍后", null)
    runCatching { builder.show() }
        .onFailure {
            Toast.makeText(context, "$title\n$body", Toast.LENGTH_LONG).show()
        }
}

/** 重启到主界面：先起 launcher intent，再结束当前进程，确保 applyPendingRestore 跑在 Room 打开之前。 */
private fun restartApp(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    runCatching { context.startActivity(launch) }
    android.os.Process.killProcess(android.os.Process.myPid())
}

/**
 * 最近一次备份 / 恢复报告。
 *
 * logcat 是环形缓冲，进程重启就没了；报告落盘在 `files/backup-reports/`，
 * 这里直接读出来展示，失败原因和跳过项不用再靠回忆。
 */
private fun showBackupReport(context: Context) {
    val text = BackupReports.latestText(context)
    if (text.isNullOrBlank()) {
        Toast.makeText(context, "还没有备份报告", Toast.LENGTH_SHORT).show()
        return
    }
    val builder = android.app.AlertDialog.Builder(context)
        .setTitle("最近一次备份/恢复报告")
        .setMessage(text)
        .setPositiveButton("关闭", null)
        .setNeutralButton("复制") { _, _ ->
            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("eta-backup-report", text))
            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
        }
    runCatching { builder.show() }.onFailure {
        Toast.makeText(context, text.take(500), Toast.LENGTH_LONG).show()
    }
}

/** 「按单元备份」弹窗：COUI 走 CouiConfirmDialog，MIUIX 走 GlassDialog。 */
@Composable
private fun ModuleExportDialog(
    show: Boolean,
    uiStyle: AppearanceUiStyle,
    selection: EtaModuleSelection,
    projects: List<EtaModuleProjectOption>,
    units: List<EtaModuleUnitOption>,
    busy: Boolean,
    onChange: (EtaModuleSelection) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val confirmText = stringResource(R.string.backup_module_confirm_export)
    val confirmEnabled = !busy && selection.checkedUnitCount() > 0
    when (uiStyle) {
        AppearanceUiStyle.COUI -> CouiConfirmDialog(
            visible = show,
            title = stringResource(R.string.backup_module_export),
            message = null,
            confirmText = confirmText,
            confirmEnabled = confirmEnabled,
            cancelEnabled = !busy,
            onConfirm = onConfirm,
            onDismissRequest = onDismiss,
        ) {
            ModuleExportList(
                selection = selection,
                projects = projects,
                units = units,
                onChange = onChange,
                scrollable = false,
                textColor = COUITheme.colorScheme.labelPrimary,
                accentColor = COUITheme.colorScheme.primary,
                textStyle = COUITheme.textStyles.bodyM,
                valueStyle = COUITheme.textStyles.bodyM,
            )
        }
        AppearanceUiStyle.MIUIX -> GlassDialog(
            show = show,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.backup_module_export),
            summary = null,
            onDismissRequest = onDismiss,
        ) {
            ModuleExportList(
                selection = selection,
                projects = projects,
                units = units,
                onChange = onChange,
                scrollable = true,
                textColor = MiuixTheme.colorScheme.onSurface,
                accentColor = MiuixTheme.colorScheme.primary,
                textStyle = MiuixTheme.textStyles.body2,
                valueStyle = MiuixTheme.textStyles.footnote1,
            )
            MiuixDialogActions(
                confirmText = confirmText,
                cancelEnabled = !busy,
                confirmEnabled = confirmEnabled,
                onCancel = onDismiss,
                onConfirm = onConfirm,
            )
        }
    }
}

@Composable
private fun ModuleExportList(
    selection: EtaModuleSelection,
    projects: List<EtaModuleProjectOption>,
    units: List<EtaModuleUnitOption>,
    onChange: (EtaModuleSelection) -> Unit,
    scrollable: Boolean,
    textColor: Color,
    accentColor: Color,
    textStyle: TextStyle,
    valueStyle: TextStyle,
) {
    val allProjectIds = projects.map { it.id }.toSet()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (scrollable) {
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())
                } else {
                    Modifier
                },
            ),
    ) {
        // 顶部操作行：全选 / 全不选 / 恢复默认 + 已选计数
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.backup_module_select_all),
                style = valueStyle,
                color = accentColor,
                modifier = Modifier.clickable { onChange(selection.selectAll().copy(projectIds = allProjectIds)) },
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.backup_module_select_none),
                style = valueStyle,
                color = accentColor,
                modifier = Modifier.clickable { onChange(selection.selectNone()) },
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.backup_module_reset_default),
                style = valueStyle,
                color = accentColor,
                modifier = Modifier.clickable { onChange(EtaModuleSelection.defaults()) },
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.backup_module_selected_count, selection.checkedUnitCount()),
                style = valueStyle,
                color = textColor.copy(alpha = 0.65f),
            )
        }
        Spacer(Modifier.height(10.dp))
        // 项目分组
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.backup_module_group_projects),
                style = textStyle,
                color = textColor,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.backup_module_select_all),
                style = valueStyle,
                color = accentColor,
                modifier = Modifier.clickable { onChange(selection.copy(projectIds = allProjectIds)) },
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.backup_module_select_none),
                style = valueStyle,
                color = accentColor,
                modifier = Modifier.clickable { onChange(selection.copy(projectIds = emptySet())) },
            )
        }
        if (projects.isEmpty()) {
            Text(
                text = "—",
                style = valueStyle,
                color = textColor.copy(alpha = 0.5f),
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        projects.forEach { project ->
            val checked = project.id in selection.projectIds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onChange(
                            selection.copy(
                                projectIds = if (checked) {
                                    selection.projectIds - project.id
                                } else {
                                    selection.projectIds + project.id
                                },
                            ),
                        )
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (checked) "✓" else "○",
                    style = valueStyle,
                    color = accentColor,
                    modifier = Modifier.width(22.dp),
                )
                Text(
                    text = project.name,
                    style = textStyle,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.backup_module_project_conversations, project.conversationCount),
                    style = valueStyle,
                    color = textColor.copy(alpha = 0.6f),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        // 全局单元分组：23 行
        Text(
            text = stringResource(R.string.backup_module_group_units),
            style = textStyle,
            color = textColor,
        )
        units.forEach { unit ->
            val checked = selection.isUnitSelected(unit.unitId)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onChange(selection.withUnitSelected(unit.unitId, !checked, allProjectIds)) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (checked) "✓" else "○",
                    style = valueStyle,
                    color = accentColor,
                    modifier = Modifier.width(22.dp),
                )
                Text(
                    text = stringResource(unitLabelRes(unit.unitId)),
                    style = textStyle,
                    color = textColor,
                    modifier = Modifier.weight(1f),
                )
                if (unit.sensitive) {
                    Text(
                        text = stringResource(R.string.backup_module_sensitive),
                        style = valueStyle,
                        color = accentColor,
                    )
                }
            }
        }
    }
}

/** 「按单元恢复」弹窗：列出包内单元 + 冲突选项。 */
@Composable
private fun ModuleRestoreDialog(
    show: Boolean,
    uiStyle: AppearanceUiStyle,
    info: EtaModuleBackupInfo?,
    units: List<String>,
    selection: EtaModuleSelection,
    overwrite: Boolean,
    busy: Boolean,
    onChange: (EtaModuleSelection) -> Unit,
    onOverwriteChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val confirmText = stringResource(R.string.backup_module_confirm_restore)
    val confirmEnabled = !busy && selection.checkedUnitCount() > 0
    when (uiStyle) {
        AppearanceUiStyle.COUI -> CouiConfirmDialog(
            visible = show,
            title = stringResource(R.string.backup_module_restore),
            message = null,
            confirmText = confirmText,
            confirmEnabled = confirmEnabled,
            cancelEnabled = !busy,
            onConfirm = onConfirm,
            onDismissRequest = onDismiss,
        ) {
            ModuleRestoreList(
                info = info,
                units = units,
                selection = selection,
                overwrite = overwrite,
                onChange = onChange,
                onOverwriteChange = onOverwriteChange,
                scrollable = false,
                textColor = COUITheme.colorScheme.labelPrimary,
                accentColor = COUITheme.colorScheme.primary,
                textStyle = COUITheme.textStyles.bodyM,
                valueStyle = COUITheme.textStyles.bodyM,
            )
        }
        AppearanceUiStyle.MIUIX -> GlassDialog(
            show = show,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.backup_module_restore),
            summary = null,
            onDismissRequest = onDismiss,
        ) {
            ModuleRestoreList(
                info = info,
                units = units,
                selection = selection,
                overwrite = overwrite,
                onChange = onChange,
                onOverwriteChange = onOverwriteChange,
                scrollable = true,
                textColor = MiuixTheme.colorScheme.onSurface,
                accentColor = MiuixTheme.colorScheme.primary,
                textStyle = MiuixTheme.textStyles.body2,
                valueStyle = MiuixTheme.textStyles.footnote1,
            )
            MiuixDialogActions(
                confirmText = confirmText,
                cancelEnabled = !busy,
                confirmEnabled = confirmEnabled,
                onCancel = onDismiss,
                onConfirm = onConfirm,
            )
        }
    }
}

@Composable
private fun ModuleRestoreList(
    info: EtaModuleBackupInfo?,
    units: List<String>,
    selection: EtaModuleSelection,
    overwrite: Boolean,
    onChange: (EtaModuleSelection) -> Unit,
    onOverwriteChange: (Boolean) -> Unit,
    scrollable: Boolean,
    textColor: Color,
    accentColor: Color,
    textStyle: TextStyle,
    valueStyle: TextStyle,
) {
    val packageProjectIds = info?.selection?.projectIds ?: emptySet()
    fun toggleAll(checked: Boolean) {
        var next = selection
        units.forEach { unitId ->
            next = if (unitId == "projects") {
                next.copy(projectIds = if (checked) packageProjectIds else emptySet())
            } else {
                next.withUnitSelected(unitId, checked)
            }
        }
        onChange(next)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (scrollable) {
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.backup_module_select_all),
                style = valueStyle,
                color = accentColor,
                modifier = Modifier.clickable { toggleAll(true) },
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.backup_module_select_none),
                style = valueStyle,
                color = accentColor,
                modifier = Modifier.clickable { toggleAll(false) },
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.backup_module_selected_count, selection.checkedUnitCount()),
                style = valueStyle,
                color = textColor.copy(alpha = 0.65f),
            )
        }
        Spacer(Modifier.height(10.dp))
        units.forEach { unitId ->
            val checked = selection.isUnitSelected(unitId)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onChange(
                            if (unitId == "projects") {
                                selection.withUnitSelected("projects", !checked, packageProjectIds)
                            } else {
                                selection.withUnitSelected(unitId, !checked)
                            },
                        )
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (checked) "✓" else "○",
                    style = valueStyle,
                    color = accentColor,
                    modifier = Modifier.width(22.dp),
                )
                Text(
                    text = stringResource(unitLabelRes(unitId)),
                    style = textStyle,
                    color = textColor,
                    modifier = Modifier.weight(1f),
                )
                val count = info?.let { unitCountLabel(unitId, it.counts) }
                if (count != null) {
                    Text(
                        text = count,
                        style = valueStyle,
                        color = textColor.copy(alpha = 0.6f),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOverwriteChange(false) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (!overwrite) "✓" else "○",
                style = valueStyle,
                color = accentColor,
                modifier = Modifier.width(22.dp),
            )
            Text(
                text = stringResource(R.string.backup_module_conflict_skip),
                style = textStyle,
                color = textColor,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOverwriteChange(true) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (overwrite) "✓" else "○",
                style = valueStyle,
                color = accentColor,
                modifier = Modifier.width(22.dp),
            )
            Text(
                text = stringResource(R.string.backup_module_conflict_overwrite),
                style = textStyle,
                color = textColor,
            )
        }
    }
}

/** unitId → 文案资源。 */
private fun unitLabelRes(unitId: String): Int = when (unitId) {
    "projects" -> R.string.backup_unit_projects
    "ungrouped" -> R.string.backup_unit_ungrouped
    "providers" -> R.string.backup_unit_providers
    "roleplay" -> R.string.backup_unit_roleplay
    "memory" -> R.string.backup_unit_memory
    "skills" -> R.string.backup_unit_skills
    "mcp" -> R.string.backup_unit_mcp
    "scheduled" -> R.string.backup_unit_scheduled
    "settings" -> R.string.backup_unit_settings
    "runtime" -> R.string.backup_unit_runtime
    "tokenUsage" -> R.string.backup_unit_token_usage
    "skillFiles" -> R.string.backup_unit_skill_files
    "promptSnapshots" -> R.string.backup_unit_prompt_snapshots
    "workflow" -> R.string.backup_unit_workflow
    "kb" -> R.string.backup_unit_kb
    "generatedImages" -> R.string.backup_unit_generated_images
    "attachments" -> R.string.backup_unit_attachments
    "chatBackgrounds" -> R.string.backup_unit_chat_backgrounds
    "notificationHistory" -> R.string.backup_unit_notification_history
    "browserData" -> R.string.backup_unit_browser_data
    "uiPrefs" -> R.string.backup_unit_ui_prefs
    "diagnostics" -> R.string.backup_unit_diagnostics
    "credentials" -> R.string.backup_unit_credentials
    else -> R.string.backup_unit_projects
}

/** 包内单元的数量标签：能显示几个算几个，无计数返回 null。 */
private fun unitCountLabel(unitId: String, counts: EtaModuleSummary): String? = when (unitId) {
    "projects" -> counts.projectCount.toString()
    "ungrouped" -> counts.conversationCount.toString()
    "providers" -> counts.providerCount.toString()
    "roleplay" -> counts.characterCount.toString()
    "skills" -> counts.skillCount.toString()
    "mcp" -> counts.mcpCount.toString()
    "scheduled" -> counts.taskCount.toString()
    "runtime" -> counts.runtimeCount.toString()
    "tokenUsage" -> counts.tokenUsageCount.toString()
    else -> null
}

private fun defaultModuleBackupFileName(): String =
    "eta-modules-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.zip"

/** 按单元备份 / 恢复的结果摘要。 */
private fun showModuleReport(
    context: Context,
    title: String,
    lines: List<String>,
    needsRestart: Boolean,
) {
    val body = lines.joinToString("\n") { "• $it" }
    val builder = android.app.AlertDialog.Builder(context)
        .setTitle(title)
        .setMessage(body)
        .setPositiveButton(if (needsRestart) "立即重启" else "知道了") { _, _ ->
            if (needsRestart) restartApp(context)
        }
    if (needsRestart) builder.setNegativeButton("稍后", null)
    runCatching { builder.show() }
        .onFailure {
            Toast.makeText(context, "$title\n$body", Toast.LENGTH_LONG).show()
        }
}
