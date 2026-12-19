package io.github.mangi.eta.ui.screens.localmodel

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.model.LocalModelApplicationService
import io.github.mangi.eta.data.repository.LocalModelCatalogService
import io.github.mangi.eta.data.repository.LocalModelFiles
import io.github.mangi.eta.data.repository.LocalModelPreset
import io.github.mangi.eta.data.repository.LocalModelRecord
import io.github.mangi.eta.data.repository.LocalModelRepository
import io.github.mangi.eta.data.repository.LocalModelRuntime
import io.github.mangi.eta.data.repository.LocalModelRuntimeState
import io.github.mangi.eta.data.repository.LocalRuntimeBackendPolicy
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField

/** 本地模型管理：LiteRT-LM / GGUF( llama.cpp ) / MNN 运行时与模型目录。 */
@Composable
internal fun LocalModelsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val service = remember { LocalModelApplicationService() }
    val models by LocalModelRepository.models.collectAsState()
    val download by LocalModelRepository.download.collectAsState()
    val runtime by LocalModelRepository.runtime.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    val urlState = remember(showUrlDialog) { TextFieldState() }

    val importFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                val result = runCatching { withContext(Dispatchers.IO) { LocalModelCatalogService.importUri(context, uri) } }
                busy = false
                Toast.makeText(
                    context,
                    result.fold({ "已导入：${it.displayName}" }, { "导入失败：${it.message ?: it.javaClass.simpleName}" }),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    val importMnnTreePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                val result = runCatching { withContext(Dispatchers.IO) { LocalModelCatalogService.importMnnTreeUri(context, uri) } }
                busy = false
                Toast.makeText(
                    context,
                    result.fold({ "已导入：${it.displayName}" }, { "MNN 目录导入失败：${it.message ?: it.javaClass.simpleName}" }),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun setAsPrimary(record: LocalModelRecord) {
        scope.launch {
            busy = true
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    service.startText(record)
                    service.setAsPrimary(record)
                }
            }
            busy = false
            Toast.makeText(
                context,
                result.fold({ "已启用并设为主模型：${record.displayName}" }, { "启动失败：${it.message ?: it.javaClass.simpleName}" }),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    MiuixScaffoldPage(title = "本地模型", onBack = onBack) {
        item(key = "lm_runtime_title") { EtaPreferenceGroupTitle("运行时") }
        item(key = "lm_runtime") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = "当前状态：${runtimeStateLabel(runtime.state)}",
                    summary = buildString {
                        append(runtime.recordId?.let { id -> models.firstOrNull { it.id == id }?.displayName ?: id } ?: "未加载模型")
                        if (runtime.backend.isNotBlank()) append(" · ${runtime.backend}")
                        if (runtime.message.isNotBlank()) append(" · ${runtime.message}")
                    },
                    startAction = { EtaPreferenceIcon(icon = Icons.Rounded.Memory, tint = EtaPreferenceColors.Blue) },
                    onClick = {
                        scope.launch {
                            val result = runCatching { service.refreshCatalog(context) }
                            Toast.makeText(
                                context,
                                result.fold({ "目录已刷新" }, { "刷新失败：${it.message}" }),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
                val dl = download
                if (dl.stage != null) {
                    EtaPreferenceDivider(hasLeading = true)
                    val progress = dl.progress?.let { "${(it * 100).toInt()}%" } ?: ""
                    EtaArrowPreference(
                        title = "下载：${dl.displayName.ifBlank { dl.id.orEmpty() }}（${dl.stage.name} $progress）",
                        summary = dl.message.orEmpty(),
                        startAction = { EtaPreferenceIcon(icon = Icons.Rounded.Download, tint = EtaPreferenceColors.Green) },
                        onClick = {
                            LocalModelCatalogService.cancelDownload(context)
                            Toast.makeText(context, "已取消下载", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
        }

        item(key = "lm_presets_title") { EtaPreferenceGroupTitle("下载模型") }
        item(key = "lm_presets") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                LocalModelPreset.all.filter { it.id != LocalModelPreset.Kokoro82M.id }.forEachIndexed { idx, preset ->
                    if (idx > 0) EtaPreferenceDivider(hasLeading = true)
                    EtaArrowPreference(
                        title = preset.displayName.ifBlank { preset.id },
                        summary = buildString {
                            append(preset.id)
                            preset.expectedSizeBytes?.let { append(" · ${LocalModelFiles.formatBytes(it)}") }
                            if (preset.license.isNotBlank()) append(" · ${preset.license}")
                        },
                        startAction = { EtaPreferenceIcon(icon = Icons.Rounded.Download, tint = EtaPreferenceColors.Green) },
                        onClick = {
                            scope.launch {
                                val result = runCatching {
                                    LocalModelCatalogService.startDownload(
                                        context,
                                        preset.displayName.ifBlank { preset.id },
                                        preset.url,
                                    )
                                }
                                Toast.makeText(
                                    context,
                                    result.fold({ "已开始下载" }, { "下载启动失败：${it.message}" }),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        },
                    )
                }
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = "自定义下载地址",
                    summary = "粘贴 .litertlm / .gguf / .zip 直链",
                    startAction = { EtaPreferenceIcon(icon = Icons.Rounded.Add, tint = EtaPreferenceColors.Blue) },
                    onClick = { showUrlDialog = true },
                )
            }
        }

        item(key = "lm_import_title") { EtaPreferenceGroupTitle("导入本地文件") }
        item(key = "lm_import") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = "选择模型文件",
                    summary = "支持 .litertlm / .gguf / MNN .zip / 其他模型文件",
                    startAction = { EtaPreferenceIcon(icon = Icons.Rounded.FolderOpen, tint = EtaPreferenceColors.Green) },
                    onClick = { importFilePicker.launch(arrayOf("*/*")) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = "选择 MNN 模型目录",
                    summary = "从文件夹导入 MNN 模型目录",
                    startAction = { EtaPreferenceIcon(icon = Icons.Rounded.FolderOpen, tint = EtaPreferenceColors.Orange) },
                    onClick = { importMnnTreePicker.launch(null) },
                )
            }
        }

        item(key = "lm_installed_title") { EtaPreferenceGroupTitle("已安装（${models.size}）") }
        if (models.isEmpty()) {
            item(key = "lm_empty") {
                Text(
                    text = "还没有本地模型。先下载一个预设，或从本地文件导入。",
                    style = top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.body2,
                    color = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        } else {
            item(key = "lm_records") {
                EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                    models.forEachIndexed { idx, record ->
                        if (idx > 0) EtaPreferenceDivider(hasLeading = true)
                        val loaded = runtime.recordId == record.id && runtime.state != LocalModelRuntimeState.STOPPED
                        EtaArrowPreference(
                            title = record.displayName,
                            summary = buildString {
                                append(record.format.name)
                                append(" · ${LocalModelFiles.formatBytes(record.sizeBytes)}")
                                append(" · 后端 ${record.runtimeSettings.backend.name}")
                                append(" · 上下文 ${record.runtimeSettings.contextWindow}")
                                when (record.runtime) {
                                    LocalModelRuntime.BUILT_IN_LITERT_LM -> append(" · LiteRT-LM")
                                    LocalModelRuntime.BUILT_IN_LLAMA_CPP -> append(" · llama.cpp")
                                    LocalModelRuntime.BUILT_IN_MNN -> append(" · MNN")
                                    else -> Unit
                                }
                                if (loaded) append(" · 运行中")
                            },
                            startAction = { EtaPreferenceIcon(icon = Icons.Rounded.PlayArrow, tint = EtaPreferenceColors.Blue) },
                            onClick = { if (!busy) setAsPrimary(record) },
                        )
                        EtaPreferenceDivider(hasLeading = true)
                        EtaArrowPreference(
                            title = "切换推理后端：${record.runtimeSettings.backend.name}",
                            summary = "AUTO → CPU → GPU → NPU 循环；下次加载生效",
                            startAction = { EtaPreferenceIcon(icon = Icons.Rounded.Tune, tint = EtaPreferenceColors.Green) },
                            onClick = {
                                scope.launch {
                                    val next = nextBackend(record.runtimeSettings.backend)
                                    runCatching { LocalModelCatalogService.updateRuntimeSettings(record.id) { it.copy(backend = next) } }
                                }
                            },
                        )
                        EtaPreferenceDivider(hasLeading = true)
                        EtaArrowPreference(
                            title = "停止：${record.displayName}",
                            summary = "释放运行时与显存占用",
                            startAction = { EtaPreferenceIcon(icon = Icons.Rounded.Stop, tint = EtaPreferenceColors.Orange) },
                            onClick = {
                                scope.launch { runCatching { withContext(Dispatchers.IO) { service.stop(record) } } }
                            },
                        )
                        EtaPreferenceDivider(hasLeading = true)
                        EtaArrowPreference(
                            title = "删除：${record.displayName}",
                            summary = "移除本地记录；不会停止正在运行的推理",
                            startAction = { EtaPreferenceIcon(icon = Icons.Rounded.Delete, tint = EtaPreferenceColors.Orange) },
                            onClick = {
                                scope.launch {
                                    val result = runCatching { withContext(Dispatchers.IO) { service.delete(context, record) } }
                                    Toast.makeText(
                                        context,
                                        result.fold({ "已删除" }, { "删除失败：${it.message}" }),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showUrlDialog) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "自定义下载地址",
            summary = "输入模型直链（https://…），保存到本地模型目录",
            onDismissRequest = { showUrlDialog = false },
        ) {
            GlassTextField(
                state = urlState,
                lineLimits = TextFieldLineLimits.SingleLine,
                label = "模型直链",
                modifier = Modifier.fillMaxWidth(),
            )
            DialogActions(
                confirmText = "下载",
                onCancel = { showUrlDialog = false },
                onConfirm = {
                    val url = urlState.text.toString().trim()
                    if (url.isEmpty()) {
                        Toast.makeText(context, "请输入下载地址", Toast.LENGTH_SHORT).show()
                        return@DialogActions
                    }
                    showUrlDialog = false
                    scope.launch {
                        val result = runCatching {
                            LocalModelCatalogService.startDownload(
                                context,
                                url.substringAfterLast('/').substringBefore('?').ifBlank { "local-model" },
                                url,
                            )
                        }
                        Toast.makeText(
                            context,
                            result.fold({ "已开始下载" }, { "下载启动失败：${it.message}" }),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                },
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

private fun runtimeStateLabel(state: LocalModelRuntimeState): String = when (state) {
    LocalModelRuntimeState.STOPPED -> "未加载"
    LocalModelRuntimeState.STARTING -> "加载中"
    LocalModelRuntimeState.READY -> "就绪"
    LocalModelRuntimeState.GENERATING -> "生成中"
    LocalModelRuntimeState.FAILED -> "失败"
}

private fun nextBackend(current: LocalRuntimeBackendPolicy): LocalRuntimeBackendPolicy =
    when (current) {
        LocalRuntimeBackendPolicy.AUTO -> LocalRuntimeBackendPolicy.CPU
        LocalRuntimeBackendPolicy.CPU -> LocalRuntimeBackendPolicy.GPU
        LocalRuntimeBackendPolicy.GPU -> LocalRuntimeBackendPolicy.NPU
        LocalRuntimeBackendPolicy.NPU -> LocalRuntimeBackendPolicy.AUTO
    }
