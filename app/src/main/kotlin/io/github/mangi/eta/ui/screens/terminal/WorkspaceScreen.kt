package io.github.mangi.eta.ui.screens.terminal
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.foundation.layout.Row
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.agent.terminal.WorkspaceRoot
import io.github.mangi.eta.ui.app.WorkspaceEntry
import io.github.mangi.eta.ui.app.WorkspaceFileStore
import io.github.mangi.eta.ui.components.EtaPreferenceGroupItem
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.AdaptiveTopAppBar
import io.github.mangi.eta.ui.components.MiuixBackButton
import io.github.mangi.eta.ui.components.coui.CouiScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiPageDefaults
import io.github.mangi.eta.ui.components.coui.CouiPreference
import io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup
import io.github.mangi.eta.ui.components.coui.CouiSectionTitle
import io.github.mangi.eta.ui.components.coui.CouiSettingsIcon
import io.github.suqi8.coui.kmp.theme.COUITheme as CouiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.Folder

/**
 * 工作文件夹的纯内容视图，不带自己的页面外壳。
 *
 * 抽出来是为了两处复用：
 * 1. 二级页 [WorkspaceScreen]（顶栏进入，有返回按钮）；
 * 2. 对话页横向 Pager 的左页（内嵌，无返回按钮，标题由外层提供）。
 *
 * 两处共用同一份状态逻辑，避免两套实现后续走偏。
 */



/** 兜底：当前工作目录已自定义，且默认工作区 /data/local/tmp/eta 还在且有内容 → 视为可删的旧目录。 */
private fun detectLeftoverDefaultWorkspace(context: android.content.Context): String? {
    val current = io.github.mangi.eta.agent.terminal.WorkspaceRoot.custom(context)
    if (current.isBlank()) return null
    val defaultDir = java.io.File(io.github.mangi.eta.agent.terminal.TerminalRuntime.ROOT_WORKSPACE_PATH)
    if (!defaultDir.isDirectory) return null
    if (defaultDir.absolutePath == current) return null
    // 空壳不算旧目录：终端 / 守护任务会按需重建空目录，删掉后不该反复弹出「删除旧目录」。
    val children = defaultDir.list()
    if (children == null || children.isEmpty()) return null
    return defaultDir.absolutePath
}

/** 迁移结果里的字节数展示。 */
private fun formatBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

@Composable
internal fun WorkspacePanelContent(
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    // 自定义工作目录：切换后要重建 store 并回到根目录，否则列表还停在旧目录的相对路径上。
    var workspaceRootVersion by remember { mutableIntStateOf(0) }
    var customRoot by remember { mutableStateOf(WorkspaceRoot.custom(context)) }
    // 手动输入路径：Android 11+ 的 SAF 不允许把存储根（/storage/emulated/0 本身）
    // 选成 tree，只能选子目录；想直接用存储根当工作区必须手输。
    var manualOpen by remember { mutableStateOf(false) }
    var manualText by remember { mutableStateOf("") }
    // 设置区默认收起：四块设置曾占掉页面六成高度，文件列表只剩一屏不到。
    var settingsExpanded by rememberSaveable { mutableStateOf(false) }
    val store = remember(context.applicationContext, workspaceRootVersion) { WorkspaceFileStore(context) }
    val scope = rememberCoroutineScope()
    var path by rememberSaveable { mutableStateOf("") }
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<WorkspaceEntry>?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<WorkspaceMessage?>(null) }
    // 选好新目录后先挂起，询问是否把旧内容迁过去；确认复制并校验通过才真正切换。
    var pendingRoot by remember { mutableStateOf<String?>(null) }
    // 迁移成功后的旧目录路径：持久化在 agent prefs；没有记录时兜底检测「默认工作区还在、当前已换到别处」。
    var migratedOldRoot by remember {
        mutableStateOf(
            io.github.mangi.eta.config.Prefs.localAgentPreferences()
                ?.getString(io.github.mangi.eta.config.Prefs.Keys.AGENT_WORKSPACE_OLD_ROOT, null)
                ?.takeIf { it.isNotBlank() }
                ?: detectLeftoverDefaultWorkspace(context),
        )
    }
    // 点「删除旧目录」后待确认的路径（弹确认框，不直接删）。
    var deleteOldRoot by remember { mutableStateOf<String?>(null) }
    // 确认框里的可跳过目录候选 + 用户勾选（默认全选：跳过体积大且可重建的目录）。
    var skipCandidates by remember { mutableStateOf<List<String>>(emptyList()) }
    var skipSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 待迁移目标（选完跳过目录后再真正开始迁移）。
    var pendingSkipTarget by remember { mutableStateOf<String?>(null) }
    // 迁移进度：copy 阶段显示百分比与已复制文件数；null 表示没在迁移。
    var migrateProgress by remember { mutableStateOf<io.github.mangi.eta.agent.terminal.WorkspaceMigrator.Progress?>(null) }
    val applyRoot: (String, Boolean, Set<String>) -> Unit = { target, migrate, skipPaths ->
        scope.launch {
            busy = true
            try {
                if (migrate) {
                    val oldRoot = WorkspaceRoot.resolve(context).absolutePath
                    val result = io.github.mangi.eta.agent.terminal.WorkspaceMigrator.migrateAndApply(
                        context, java.io.File(target), skipPaths,
                    ) { progress -> migrateProgress = progress }
                    if (result.ok) {
                        val oldPath = oldRoot.takeIf { it != target }
                        migratedOldRoot = oldPath
                        io.github.mangi.eta.config.Prefs.localAgentPreferences()?.edit()
                            ?.putString(io.github.mangi.eta.config.Prefs.Keys.AGENT_WORKSPACE_OLD_ROOT, oldPath.orEmpty())
                            ?.apply()
                        // 迁移成功后直接弹「删除旧目录」确认框，不用再进设置里找入口。
                        deleteOldRoot = oldPath
                        message = WorkspaceMessage(
                            resources.getString(
                                R.string.capability_workspace_root_migrate_done,
                                result.movedFiles,
                                formatBytes(result.movedBytes),
                                target,
                            ),
                            isError = false,
                        )
                    } else {
                        message = WorkspaceMessage(
                            resources.getString(
                                R.string.capability_workspace_root_migrate_failed,
                                result.error ?: "unknown",
                            ),
                            isError = true,
                        )
                        return@launch
                    }
                } else {
                    WorkspaceRoot.save(context, target)
                    message = WorkspaceMessage(
                        resources.getString(R.string.capability_workspace_root_applied, target),
                        isError = false,
                    )
                }
                customRoot = target
                path = ""
                revision++
                workspaceRootVersion++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                message = WorkspaceMessage(
                    resources.getString(R.string.capability_workspace_root_migrate_failed, t.message ?: "error"),
                    isError = true,
                )
            } finally {
                migrateProgress = null
                busy = false
            }
        }
    }
    var publicAccess by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    val accessLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        publicAccess = Environment.isExternalStorageManager()
    }
    val rootPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val mapped = WorkspaceRoot.fromTreeUri(context, uri)
        if (mapped == null) {
            message = WorkspaceMessage(resources.getString(R.string.capability_workspace_root_unsupported), isError = true)
            return@rememberLauncherForActivityResult
        }
        pendingRoot = mapped
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            try {
                var succeeded = 0
                uris.forEach { if (store.importFile(it)) succeeded++ }
                message = if (succeeded == uris.size) {
                    WorkspaceMessage(resources.getString(R.string.capability_workspace_imported), isError = false)
                } else {
                    WorkspaceMessage(
                        resources.getQuantityString(R.plurals.capability_workspace_partial_import, succeeded, succeeded),
                        isError = true,
                    )
                }
                if (succeeded > 0) path = "imports"
                revision++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
            } finally {
                busy = false
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val source = pendingExport
        pendingExport = null
        if (uri != null && source != null) scope.launch {
            busy = true
            try {
                store.exportFile(source, uri)
                message = WorkspaceMessage(resources.getString(R.string.capability_workspace_exported), isError = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(path) { entries = null }
    LaunchedEffect(path, revision) {
        try {
            entries = store.list(path)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            entries = emptyList()
            message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
        }
    }
    val uiStyle = LocalUiStyle.current
    val onOpenPublicAccess: () -> Unit = {
        try {
            accessLauncher.launch(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        } catch (_: android.content.ActivityNotFoundException) {
            message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
        }
    }

    // 跳过目录选择：迁移前问一句，默认勾选体积大且可重建的目录。
    pendingSkipTarget?.let { target ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { pendingSkipTarget = null }) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = resources.getString(R.string.capability_workspace_root_migrate_skip_title),
                    style = MiuixTheme.textStyles.title4,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = resources.getString(R.string.capability_workspace_root_migrate_skip_summary),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    skipCandidates.forEach { path ->
                        val checked = path in skipSelected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                .clickable {
                                    skipSelected = if (checked) skipSelected - path else skipSelected + path
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            top.yukonga.miuix.kmp.basic.Checkbox(
                                state = if (checked) androidx.compose.ui.state.ToggleableState.On
                                else androidx.compose.ui.state.ToggleableState.Off,
                                onClick = null,
                            )
                            Text(
                                text = path,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 10.dp),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        text = resources.getString(R.string.capability_workspace_root_cancel),
                        onClick = { pendingSkipTarget = null },
                        minWidth = 0.dp,
                        minHeight = 34.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.textButtonColors(),
                    )
                    TextButton(
                        text = resources.getString(R.string.capability_workspace_root_migrate_confirm),
                        onClick = {
                            val targetPath = target
                            val selected = skipSelected
                            pendingSkipTarget = null
                            applyRoot(targetPath, true, selected)
                        },
                        minWidth = 0.dp,
                        minHeight = 34.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }

    // 迁移确认：确认后才复制并校验，校验通过才切到新目录。
    pendingRoot?.let { target ->
        val currentPath = WorkspaceRoot.displayPath(context)
        androidx.compose.ui.window.Dialog(onDismissRequest = { pendingRoot = null }) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = resources.getString(R.string.capability_workspace_root_migrate_title),
                    style = MiuixTheme.textStyles.title4,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = resources.getString(
                        R.string.capability_workspace_root_migrate_message,
                        currentPath,
                        target,
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        text = resources.getString(R.string.capability_workspace_root_cancel),
                        onClick = { pendingRoot = null },
                        minWidth = 0.dp,
                        minHeight = 34.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.textButtonColors(),
                    )
                    TextButton(
                        text = resources.getString(R.string.capability_workspace_root_migrate_switch_only),
                        onClick = {
                            pendingRoot = null
                            applyRoot(target, false, emptySet())
                        },
                        minWidth = 0.dp,
                        minHeight = 34.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.textButtonColors(),
                    )
                    TextButton(
                        text = resources.getString(R.string.capability_workspace_root_migrate_confirm),
                        onClick = {
                            pendingRoot = null
                            busy = true
                            scope.launch {
                                val candidates = withContext(Dispatchers.IO) {
                                    io.github.mangi.eta.agent.terminal.WorkspaceMigrator
                                        .suggestSkipPaths(WorkspaceRoot.resolve(context))
                                }
                                busy = false
                                skipCandidates = candidates
                                skipSelected = candidates.toSet()
                                if (candidates.isEmpty()) {
                                    applyRoot(target, true, emptySet())
                                } else {
                                    pendingSkipTarget = target
                                }
                            }
                        },
                        minWidth = 0.dp,
                        minHeight = 34.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }

    // 迁移进度：复制期间显示百分比与文件数，结束后自动消失。
    migrateProgress?.let { progress ->
        androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = when (progress.phase) {
                        "scan" -> "正在扫描旧目录…"
                        "verify" -> "正在校验复制结果…"
                        else -> "正在迁移…"
                    },
                    style = MiuixTheme.textStyles.title4,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = when (progress.phase) {
                        "scan" -> "已发现 ${progress.scannedFiles} 个文件"
                        "verify" -> "已复制 ${progress.copiedFiles} 个文件，正在逐项比对"
                        else -> "${progress.percent}% · ${progress.copiedFiles} 个文件 · ${formatBytes(progress.copiedBytes)}"
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    progress = progress.percent / 100f,
                )
            }
        }
    }

    // 删除旧目录确认：只有「迁移并切换」成功后 migratedOldRoot 才会被赋值，这个弹窗也才可能出现。
    deleteOldRoot?.let { oldDir ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { deleteOldRoot = null }) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = resources.getString(R.string.capability_workspace_root_delete_old_confirm_title),
                    style = MiuixTheme.textStyles.title4,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = resources.getString(
                        R.string.capability_workspace_root_delete_old_confirm_message, oldDir,
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        text = resources.getString(R.string.capability_workspace_root_cancel),
                        onClick = { deleteOldRoot = null },
                        minWidth = 0.dp,
                        minHeight = 34.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.textButtonColors(),
                    )
                    TextButton(
                        text = resources.getString(R.string.capability_workspace_root_delete_old_confirm_delete),
                        onClick = {
                            deleteOldRoot = null
                            scope.launch {
                                busy = true
                                try {
                                    val current = WorkspaceRoot.resolve(context).absolutePath
                                    if (java.io.File(oldDir).absolutePath == current) {
                                        message = WorkspaceMessage(
                                            resources.getString(
                                                R.string.capability_workspace_root_delete_old_failed,
                                                "不能删除当前工作目录",
                                            ),
                                            isError = true,
                                        )
                                        return@launch
                                    }
                                    val removed = io.github.mangi.eta.agent.terminal.WorkspaceMigrator
                                        .deleteTree(context, oldDir)
                                    if (removed == null) {
                                        migratedOldRoot = null
                                        io.github.mangi.eta.config.Prefs.localAgentPreferences()?.edit()
                                            ?.remove(io.github.mangi.eta.config.Prefs.Keys.AGENT_WORKSPACE_OLD_ROOT)
                                            ?.apply()
                                        message = WorkspaceMessage(
                                            resources.getString(
                                                R.string.capability_workspace_root_delete_old_done, oldDir,
                                            ),
                                            isError = false,
                                        )
                                    } else {
                                        message = WorkspaceMessage(
                                            resources.getString(
                                                R.string.capability_workspace_root_delete_old_failed, removed,
                                            ),
                                            isError = true,
                                        )
                                    }
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        minWidth = 0.dp,
                        minHeight = 34.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }

    val listContent: LazyListScope.() -> Unit = {
        // 折叠头：一行显示当前生效路径 + 展开/收起入口。
        // 展开前不渲染下面四块设置，把高度全让给文件列表。
        item(key = "workspace-settings-header") {
            val currentPath = customRoot.ifBlank { WorkspaceRoot.displayPath(context) }
            val expandLabel = if (settingsExpanded) "收起设置" else "工作目录"
            if (uiStyle == AppearanceUiStyle.COUI) {
                CouiPreferenceGroup {
                    item {
                        CouiPreference(
                            title = expandLabel,
                            summary = currentPath,
                            onClick = { settingsExpanded = !settingsExpanded },
                        )
                    }
                }
            } else {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(top = 8.dp, bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = expandLabel,
                        summary = currentPath,
                        onClick = { settingsExpanded = !settingsExpanded },
                    )
                }
            }
        }
        // 换目录是高频操作，从折叠区里提出来单独一行：不用先展开设置再找入口。
        item(key = "workspace-change-root") {
            if (uiStyle == AppearanceUiStyle.COUI) {
                CouiPreferenceGroup {
                    item {
                        CouiPreference(
                            title = "更换目录",
                            summary = "点这里挑一个新位置，或展开设置手动输入路径",
                            onClick = { rootPicker.launch(null) },
                        )
                    }
                }
            } else {
                Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    ArrowPreference(
                        title = "更换目录",
                        summary = "点这里挑一个新位置，或展开设置手动输入路径",
                        onClick = { rootPicker.launch(null) },
                    )
                }
            }
        }
        // 待删旧目录：迁移成功后提到折叠区外，一眼能看到；重启/离开页面后仍在。
        migratedOldRoot?.let { oldDir ->
            item(key = "workspace-delete-old-top") {
                val title = resources.getString(R.string.capability_workspace_root_delete_old_title)
                val summary = resources.getString(
                    R.string.capability_workspace_root_delete_old_summary, oldDir,
                )
                if (uiStyle == AppearanceUiStyle.COUI) {
                    CouiPreferenceGroup {
                        item {
                            CouiPreference(
                                title = title,
                                summary = summary,
                                enabled = !busy,
                                onClick = { deleteOldRoot = oldDir },
                            )
                        }
                    }
                } else {
                    Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                        ArrowPreference(
                            title = title,
                            summary = summary,
                            onClick = { deleteOldRoot = oldDir },
                        )
                    }
                }
            }
        }
        if (settingsExpanded) {
        item(key = "workspace-root") {
            val rootSummary = if (customRoot.isBlank()) {
                stringResource(R.string.capability_workspace_root_summary_default)
            } else {
                stringResource(R.string.capability_workspace_root_summary_custom, customRoot)
            }
            val resetLabel = stringResource(R.string.capability_workspace_root_reset)
            if (uiStyle == AppearanceUiStyle.COUI) {
                CouiPreferenceGroup {
                    item {
                        CouiPreference(
                            title = stringResource(R.string.capability_workspace_root),
                            summary = rootSummary,
                            onClick = { rootPicker.launch(null) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.capability_workspace_root_manual),
                            onClick = { manualOpen = !manualOpen; manualText = customRoot },
                        )
                    }
                    if (manualOpen) {
                        item {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                BasicTextField(
                                    value = manualText,
                                    onValueChange = { manualText = it.take(400) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = MiuixTheme.colorScheme.onSurface,
                                        fontSize = 15.sp,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                    decorationBox = { inner ->
                                        if (manualText.isEmpty()) {
                                            Text(
                                                text = stringResource(R.string.capability_workspace_root_manual_hint),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            )
                                        }
                                        inner()
                                    },
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(
                                        text = stringResource(R.string.capability_workspace_root_cancel),
                                        onClick = { manualOpen = false },
                                        minWidth = 0.dp,
                                        minHeight = 34.dp,
                                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.textButtonColors(),
                                    )
                                    TextButton(
                                        text = stringResource(R.string.capability_workspace_root_confirm),
                                        onClick = {
                                            val error = WorkspaceRoot.validateManualPath(manualText)
                                            if (error != null) {
                                                message = WorkspaceMessage(
                                                    resources.getString(
                                                        R.string.capability_workspace_root_manual_invalid,
                                                        manualText.trim(),
                                                    ),
                                                    isError = true,
                                                )
                                            } else {
                                                val target = manualText.trim()
                                                manualOpen = false
                                                pendingRoot = target
                                            }
                                        },
                                        minWidth = 0.dp,
                                        minHeight = 34.dp,
                                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.textButtonColorsPrimary(),
                                    )
                                }
                            }
                        }
                    }
                    if (customRoot.isNotBlank()) {
                        item {
                            CouiPreference(
                                title = resetLabel,
                                onClick = {
                                    WorkspaceRoot.save(context, "")
                                    customRoot = ""
                                    path = ""
                                    revision++
                                    workspaceRootVersion++
                                },
                            )
                        }
                    }
                    migratedOldRoot?.let { oldDir ->
                        item {
                            CouiPreference(
                                title = resources.getString(R.string.capability_workspace_root_delete_old_title),
                                summary = resources.getString(
                                    R.string.capability_workspace_root_delete_old_summary, oldDir,
                                ),
                                enabled = !busy,
                                onClick = { deleteOldRoot = oldDir },
                            )
                        }
                    }
                }
            } else {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = stringResource(R.string.capability_workspace_root),
                        summary = rootSummary,
                        onClick = { rootPicker.launch(null) },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.capability_workspace_root_manual),
                        onClick = { manualOpen = !manualOpen; manualText = customRoot },
                    )
                    if (manualOpen) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            BasicTextField(
                                value = manualText,
                                onValueChange = { manualText = it.take(400) },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = 15.sp,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    if (manualText.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.capability_workspace_root_manual_hint),
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                    inner()
                                },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    text = stringResource(R.string.capability_workspace_root_cancel),
                                    onClick = { manualOpen = false },
                                    minWidth = 0.dp,
                                    minHeight = 34.dp,
                                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.textButtonColors(),
                                )
                                TextButton(
                                    text = stringResource(R.string.capability_workspace_root_confirm),
                                    onClick = {
                                        val error = WorkspaceRoot.validateManualPath(manualText)
                                        if (error != null) {
                                            message = WorkspaceMessage(
                                                resources.getString(
                                                    R.string.capability_workspace_root_manual_invalid,
                                                    manualText.trim(),
                                                ),
                                                isError = true,
                                            )
                                        } else {
                                            val target = manualText.trim()
                                            manualOpen = false
                                            pendingRoot = target
                                        }
                                    },
                                    minWidth = 0.dp,
                                    minHeight = 34.dp,
                                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                )
                            }
                        }
                    }
                    if (customRoot.isNotBlank()) {
                        ArrowPreference(
                            title = resetLabel,
                            onClick = {
                                WorkspaceRoot.save(context, "")
                                customRoot = ""
                                path = ""
                                revision++
                                workspaceRootVersion++
                            },
                        )
                    }
                    migratedOldRoot?.let { oldDir ->
                        ArrowPreference(
                            title = resources.getString(R.string.capability_workspace_root_delete_old_title),
                            summary = resources.getString(
                                R.string.capability_workspace_root_delete_old_summary, oldDir,
                            ),
                            onClick = { deleteOldRoot = oldDir },
                        )
                    }
                }
            }
        }
        item(key = "actions") {
            val publicSummary = if (publicAccess) {
                stringResource(R.string.capability_workspace_public_granted)
            } else {
                stringResource(R.string.capability_workspace_public_summary)
            }
            if (uiStyle == AppearanceUiStyle.COUI) {
                CouiPreferenceGroup {
                    item {
                        CouiPreference(
                            title = stringResource(R.string.capability_workspace_import),
                            enabled = !busy,
                            trailing = if (busy) {
                                { InfiniteProgressIndicator(size = 20.dp) }
                            } else {
                                null
                            },
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                        )
                    }
                    item {
                        CouiPreference(
                            title = stringResource(R.string.capability_workspace_public),
                            summary = publicSummary,
                            onClick = onOpenPublicAccess,
                        )
                    }
                }
            } else {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = stringResource(R.string.capability_workspace_import),
                        enabled = !busy,
                        endActions = {
                            if (busy) {
                                InfiniteProgressIndicator(size = 20.dp)
                            }
                        },
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.capability_workspace_public),
                        summary = publicSummary,
                        onClick = onOpenPublicAccess,
                    )
                }
            }
        }
        }  // end settingsExpanded
        message?.let { current ->
            item(key = "message") {
                if (uiStyle == AppearanceUiStyle.COUI) {

                    CouiPreferenceGroup(modifier = Modifier.animateItem()) {
                        item {
                            CouiPreference(
                                title = current.text,
                                titleColor = if (current.isError) CouiTheme.colorScheme.error else Color.Unspecified,
                                showChevron = false,
                                trailing = {
                                    IconButton(onClick = { message = null }) {
                                        Icon(
                                            imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close1),
                                            contentDescription = stringResource(R.string.action_close),
                                            modifier = Modifier.size(18.dp),
                                            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                        )
                                    }
                                },
                            )
                        }
                    }
                } else {
                    Card(
                        modifier = Modifier
                            .animateItem()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        BasicComponent(
                            title = current.text,
                            titleColor = BasicComponentDefaults.titleColor(
                                color = if (current.isError) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onBackground,
                            ),
                            endActions = {
                                IconButton(onClick = { message = null }) {
                                    Icon(
                                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close1),
                                        contentDescription = stringResource(R.string.action_close),
                                        modifier = Modifier.size(18.dp),
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
        item(key = "path") {
            val sectionText = if (path.isBlank()) stringResource(R.string.capability_workspace_files) else path
            if (uiStyle == AppearanceUiStyle.COUI) {
                CouiSectionTitle(text = sectionText)
            } else {
                SmallTitle(sectionText)
            }
        }
        val currentEntries = entries
        val hasParent = path.isNotBlank()
        if (hasParent) {
            item(key = "parent") {
                EtaPreferenceGroupItem(
                    isFirst = true,
                    isLast = currentEntries.isNullOrEmpty(),
                    hasLeadingIcon = true,
                ) {
                    if (uiStyle == AppearanceUiStyle.COUI) {
                        val colors = CouiPageDefaults.themeColors()
                        CouiPreference(
                            title = stringResource(R.string.capability_workspace_parent),
                            icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Folder), colors.accent) },
                            onClick = { path = path.substringBeforeLast('/', "") },
                        )
                    } else {
                        ArrowPreference(
                            title = stringResource(R.string.capability_workspace_parent),
                            startAction = {
                                Icon(
                                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Folder),
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 8.dp).size(24.dp),
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            },
                            onClick = { path = path.substringBeforeLast('/', "") },
                        )
                    }
                }
            }
        }
        when {
            currentEntries == null -> item(key = "loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator(size = 24.dp)
                }
            }
            currentEntries.isEmpty() -> item(key = "empty") {
                ListEmptyState(
                    title = stringResource(R.string.capability_workspace_empty),
                    summary = stringResource(R.string.capability_workspace_empty_summary),
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Folder),
                )
            }
            else -> itemsIndexed(currentEntries, key = { _, entry -> entry.path }) { index, entry ->
                val summary = if (entry.directory) stringResource(R.string.capability_workspace_directory)
                else stringResource(
                    R.string.capability_workspace_file_export,
                    Formatter.formatShortFileSize(context, entry.size),
                )
                val icon = if (entry.directory) rememberSymbolVector(MiuixIcons.Symbol.Folder) else rememberSymbolVector(MiuixIcons.Symbol.File)
                val onEntryClick: () -> Unit = {
                    if (entry.directory) {
                        path = entry.path
                    } else {
                        pendingExport = entry.path
                        exportLauncher.launch(entry.name)
                    }
                }
                EtaPreferenceGroupItem(
                    isFirst = index == 0 && !hasParent,
                    isLast = index == currentEntries.lastIndex,
                    hasLeadingIcon = true,
                ) {
                    if (uiStyle == AppearanceUiStyle.COUI) {
                        val colors = CouiPageDefaults.themeColors()
                        CouiPreference(
                            title = entry.name,
                            summary = summary,
                            icon = {
                                CouiSettingsIcon(
                                    icon = icon,
                                    tint = if (entry.directory) colors.accent else colors.summary,
                                )
                            },
                            enabled = !busy,
                            onClick = onEntryClick,
                        )
                    } else {
                        ArrowPreference(
                            title = entry.name,
                            summary = summary,
                            startAction = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 8.dp).size(24.dp),
                                    tint = if (entry.directory) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantActions,
                                )
                            },
                            enabled = !busy,
                            onClick = onEntryClick,
                        )
                    }
                }
            }
        }
    }

    androidx.compose.foundation.lazy.LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = androidx.compose.foundation.lazy.rememberLazyListState(),
    ) {
        if (header != null) {
            item(key = "workspace-header") { header() }
        }
        listContent()
    }
}

/**
 * 二级页外壳：顶栏进入，带返回按钮。
 *
 * 内容与 Pager 左页共用 [WorkspacePanelContent]（它自带 LazyColumn），
 * 所以这里用非 Lazy 的 [CouiScaffoldPage] 承接；MIUIX 侧没有等价的非 Lazy 外壳，
 * 用 Miuix Scaffold 手搭顶栏。两处都把标题栏作为 header 插槽传进同一个内容函数，
 * 避免把 LazyColumn 嵌进另一个 LazyColumn 造成无限高度测量崩溃。
 */
@Composable
internal fun WorkspaceScreen(onBack: () -> Unit) {
    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> {
            CouiScaffoldPage(
                title = stringResource(R.string.capability_workspace),
                onBack = onBack,
            ) {
                WorkspacePanelContent()
            }
        }
        AppearanceUiStyle.MIUIX -> {
            top.yukonga.miuix.kmp.basic.Scaffold(
                topBar = {
                    AdaptiveTopAppBar(
                        title = stringResource(R.string.capability_workspace),
                        navigationIcon = { MiuixBackButton(onClick = onBack) },
                    )
                },
            ) { padding ->
                Box(modifier = Modifier.padding(padding)) {
                    WorkspacePanelContent()
                }
            }
        }
    }
}

private data class WorkspaceMessage(val text: String, val isError: Boolean)
