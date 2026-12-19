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
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiConfirmDialog
import io.github.mangi.eta.ui.components.coui.CouiPageBottomSpacer
import io.github.mangi.eta.ui.components.coui.CouiPreference
import io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup
import io.github.mangi.eta.ui.components.coui.CouiScaffoldPage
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun DataBackupScreen(
    context: Context,
    onBack: () -> Unit,
    onExport: suspend (OutputStream) -> EtaBackupSummary,
    onImport: suspend (InputStream) -> EtaBackupSummary,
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
        scope.launch {
            autoBusy = true
            val result = runCatching { AutoBackupRunner.maybeRun(context, force = true) }
                .getOrElse { AutoBackupResult.Failed(it.message ?: context.getString(R.string.data_backup_failed)) }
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
                            title = stringResource(R.string.data_backup_warning_title),
                            summary = stringResource(R.string.data_backup_warning_summary),
                            showChevron = false,
                        )
                    }
                }
                CouiPreferenceGroup(title = stringResource(R.string.data_backup_actions)) {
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
                    item {
                        CouiPreference(
                            title = "备份历史",
                            value = "${autoBackups.size} 份",
                            onClick = { showHistoryDialog = true },
                        )
                    }
                    item {
                        CouiPreference(
                            title = "最近一次备份/恢复报告",
                            summary = "记录每次操作的跳过项与失败原因",
                            onClick = { showBackupReport(context) },
                        )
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
                item(key = "warning") {
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(top = 8.dp, bottom = 12.dp),
                    ) {
                        BasicComponent(
                            title = stringResource(R.string.data_backup_warning_title),
                            summary = stringResource(R.string.data_backup_warning_summary),
                        )
                    }
                }
                item(key = "actions") {
                    SmallTitle(stringResource(R.string.data_backup_actions))
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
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
                item(key = "auto") {
                    SmallTitle("自动备份")
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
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
                        ArrowPreference(
                            title = "备份历史",
                            endActions = { Text("${autoBackups.size} 份") },
                            onClick = { showHistoryDialog = true },
                        )
                        ArrowPreference(
                            title = "最近一次备份/恢复报告",
                            endActions = { Text("查看") },
                            onClick = { showBackupReport(context) },
                        )
                    }
                }
            }
        }
    }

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
