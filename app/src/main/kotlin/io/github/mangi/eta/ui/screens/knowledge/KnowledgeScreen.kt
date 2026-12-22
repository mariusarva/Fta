package io.github.mangi.eta.ui.screens.knowledge

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.knowledge.KnowledgeBase
import io.github.mangi.eta.agent.knowledge.KnowledgeImporter
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.markdown.MarkdownTone
import io.github.mangi.eta.ui.markdown.StaticMarkdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn

/** 知识库管理与阅读器（Nexo KB v2 精简版：文档列表、导入、章节/微表阅读）。 */
@Composable
internal fun KnowledgeScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var nonce by remember { mutableIntStateOf(0) }
    val docs = remember(nonce) { KnowledgeBase.list(context) }
    var selectedDocId by remember { mutableStateOf<String?>(null) }
    var selectedDocTitle by remember { mutableStateOf("") }
    var sections by remember { mutableStateOf<List<Triple<Int, String, Int>>>(emptyList()) }
    var tables by remember { mutableStateOf<List<Triple<Int, String, Int>>>(emptyList()) }
    var detailTitle by remember { mutableStateOf("") }
    var detailText by remember { mutableStateOf("") }
    var showTextDialog by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Pair<String, String>?>(null) }
    val titleState = remember(showTextDialog) { TextFieldState() }
    val contentState = remember(showTextDialog) { TextFieldState() }
    val urlState = remember(showUrlDialog) { TextFieldState() }

    fun openDoc(id: String, title: String) {
        selectedDocId = id
        selectedDocTitle = title
        detailTitle = ""
        detailText = ""
        val toc = KnowledgeBase.readSection(context, id, "")
        val arr = toc.optJSONArray("sections") ?: org.json.JSONArray()
        sections = (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { Triple(i, it.optString("heading"), it.optInt("chars")) }
        }
        val tableArr = KnowledgeBase.listTables(context, id)
        tables = (0 until tableArr.length()).mapNotNull { i ->
            tableArr.optJSONObject(i)?.let { Triple(i, it.optString("title").ifBlank { it.optString("id") }, it.optInt("rows")) }
        }
        // 打开文档时先展示第一章，避免阅读区一片空白还要再点一次。
        sections.firstOrNull()?.let { (index, heading, _) ->
            val sec = KnowledgeBase.readSection(context, id, index.toString())
            detailTitle = sec.optString("heading").ifBlank { heading.ifBlank { "章节 $index" } }
            detailText = sec.optString("content")
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { KnowledgeImporter.importUri(context, uri) }
                val msg = if (result.ok) {
                    if (result.chars > 0) "已导入：${result.title}（${result.chars} 字）" else "已导入：${result.title}"
                } else "导入失败：${result.error}"
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                if (result.ok) nonce++
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val outcome = withContext(Dispatchers.IO) {
                    runCatching {
                        val bundle = KnowledgeBase.exportBundle(context)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(bundle.toString(2).toByteArray(Charsets.UTF_8))
                        } ?: error("无法写入文件")
                        bundle.optInt("count")
                    }
                }
                outcome.onSuccess { n -> Toast.makeText(context, "已导出 $n 篇文档", Toast.LENGTH_LONG).show() }
                    .onFailure { Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    MiuixScaffoldPage(title = "知识库", onBack = onBack) {
        if (selectedDocId != null) {
            item(key = "kb_reader_head") {
                EtaPreferenceGroupTitle("阅读：$selectedDocTitle")
            }
            item(key = "kb_reader_nav") {
                EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                    EtaArrowPreference(
                        title = "返回文档列表",
                        summary = "共 ${sections.size} 个章节 · ${tables.size} 张表",
                        startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Book), tint = EtaPreferenceColors.Blue) },
                        onClick = { selectedDocId = null },
                    )
                }
            }
            if (detailTitle.isNotBlank() || detailText.isNotBlank()) {
                item(key = "kb_detail") {
                    EtaPreferenceGroupTitle(detailTitle.ifBlank { "内容" })
                }
                item(key = "kb_detail_body") {
                    EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                            StaticMarkdown(
                                content = detailText,
                                tone = MarkdownTone.Answer,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            if (sections.isNotEmpty()) {
                item(key = "kb_sections_title") { EtaPreferenceGroupTitle("章节目录") }
                item(key = "kb_sections") {
                    EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                        sections.forEachIndexed { idx, (index, heading, chars) ->
                            if (idx > 0) EtaPreferenceDivider(hasLeading = true)
                            EtaArrowPreference(
                                title = heading.ifBlank { "章节 $index" },
                                summary = "$chars 字",
                                startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.File), tint = EtaPreferenceColors.Green) },
                                onClick = {
                                    val sec = KnowledgeBase.readSection(context, selectedDocId!!, index.toString())
                                    detailTitle = sec.optString("heading").ifBlank { "章节 $index" }
                                    detailText = sec.optString("content")
                                },
                            )
                        }
                    }
                }
            }
            if (tables.isNotEmpty()) {
                item(key = "kb_tables_title") { EtaPreferenceGroupTitle("微表") }
                item(key = "kb_tables") {
                    EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                        tables.forEachIndexed { idx, (index, title, rows) ->
                            if (idx > 0) EtaPreferenceDivider(hasLeading = true)
                            EtaArrowPreference(
                                title = title,
                                summary = "$rows 行 · 点击查看",
                                startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Book), tint = EtaPreferenceColors.Orange) },
                                onClick = {
                                    val res = KnowledgeBase.tableQuery(context, selectedDocId!!, index.toString(), "", 100)
                                    val headers = res.optJSONArray("headers") ?: org.json.JSONArray()
                                    val body = res.optJSONArray("rows") ?: org.json.JSONArray()
                                    val sb = StringBuilder()
                                    if (headers.length() > 0) {
                                        sb.append("| ")
                                            .append((0 until headers.length()).joinToString(" | ") { headers.optString(it) })
                                            .append(" |\n")
                                        sb.append("| ")
                                            .append((0 until headers.length()).joinToString(" | ") { "---" })
                                            .append(" |\n")
                                    }
                                    for (i in 0 until body.length()) {
                                        val row = body.optJSONArray(i) ?: continue
                                        sb.append("| ")
                                            .append((0 until row.length()).joinToString(" | ") { row.optString(it) })
                                            .append(" |\n")
                                    }
                                    detailTitle = title
                                    detailText = sb.toString()
                                },
                            )
                        }
                    }
                }
            }
            return@MiuixScaffoldPage
        }

        item(key = "kb_action_title") { EtaPreferenceGroupTitle("导入资料") }
        item(key = "kb_actions") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = "粘贴文本 / Markdown",
                    summary = "把一段资料收进本地知识库，支持 # 标题与 Markdown 表格",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Add), tint = EtaPreferenceColors.Blue) },
                    onClick = { showTextDialog = true },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = "导入文件",
                    summary = "支持 TXT / Markdown / HTML / DOCX；PDF 需文本提取运行时不支持",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.File), tint = EtaPreferenceColors.Green) },
                    onClick = { filePicker.launch(arrayOf("*/*")) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = "导入网页",
                    summary = "抓取 http(s) 页面并抽取标题/正文/表格",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn), tint = EtaPreferenceColors.Yellow) },
                    onClick = { showUrlDialog = true },
                )
            }
        }
        item(key = "kb_export_title") { EtaPreferenceGroupTitle("导出资料") }
        item(key = "kb_export") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = "导出知识库",
                    summary = if (docs.isEmpty()) "还没有文档可导出" else "把 ${docs.size} 篇文档打包为 JSON，可再导入恢复",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.File), tint = EtaPreferenceColors.Blue) },
                    enabled = docs.isNotEmpty(),
                    onClick = { if (docs.isNotEmpty()) exportLauncher.launch(knowledgeBundleFileName()) },
                )
            }
        }
        item(key = "kb_docs_title") { EtaPreferenceGroupTitle("已有文档（${docs.size}）") }
        if (docs.isEmpty()) {
            item(key = "kb_empty") {
                Text(
                    text = "还没有文档，先导入一份资料。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        } else {
            item(key = "kb_docs") {
                EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                    docs.forEachIndexed { idx, (id, title) ->
                        if (idx > 0) EtaPreferenceDivider(hasLeading = true)
                        EtaArrowPreference(
                            title = title.ifBlank { id },
                            summary = "点击阅读 · 右侧删除",
                            startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Book), tint = EtaPreferenceColors.Blue) },
                            endActions = {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(50))
                                        .clickable(role = Role.Button, onClickLabel = "删除") {
                                            pendingDelete = id to title.ifBlank { id }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Delete), tint = EtaPreferenceColors.Orange)
                                }
                            },
                            onClick = { openDoc(id, title) },
                        )
                    }
                }
            }
        }
    }

    val backdrop = currentGlassOverlayBackdrop()
    if (showTextDialog) {
        GlassDialog(
            show = true,
            backdrop = backdrop,
            title = "粘贴文本 / Markdown",
            summary = "同名会覆盖；# 标题和 | 表格会解析成章节与微表",
            onDismissRequest = { showTextDialog = false },
        ) {
            GlassTextField(state = titleState, lineLimits = TextFieldLineLimits.SingleLine, label = "标题", modifier = Modifier.fillMaxWidth())
            GlassTextField(
                state = contentState,
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 8),
                label = "正文（纯文本或 Markdown）",
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            DialogActions(
                confirmText = "收录",
                onCancel = { showTextDialog = false },
                onConfirm = {
                    val title = titleState.text.toString().trim()
                    val content = contentState.text.toString().trim()
                    if (title.isEmpty() || content.isEmpty()) {
                        Toast.makeText(context, "标题和正文不能为空", Toast.LENGTH_SHORT).show()
                        return@DialogActions
                    }
                    val result = KnowledgeImporter.importText(context, title, content)
                    Toast.makeText(context, if (result.ok) "已收录 ${result.chars} 字" else result.error, Toast.LENGTH_SHORT).show()
                    if (result.ok) { showTextDialog = false; nonce++ }
                },
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
    if (showUrlDialog) {
        GlassDialog(
            show = true,
            backdrop = backdrop,
            title = "导入网页",
            summary = "抓取页面正文与表格，保存为知识库文档",
            onDismissRequest = { showUrlDialog = false },
        ) {
            GlassTextField(
                state = urlState,
                lineLimits = TextFieldLineLimits.SingleLine,
                label = "网页地址（https://…）",
                keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            DialogActions(
                confirmText = "导入",
                onCancel = { showUrlDialog = false },
                onConfirm = {
                    val url = urlState.text.toString().trim()
                    if (url.isEmpty()) {
                        Toast.makeText(context, "请输入 URL", Toast.LENGTH_SHORT).show()
                        return@DialogActions
                    }
                    showUrlDialog = false
                    Toast.makeText(context, "正在导入网页…", Toast.LENGTH_SHORT).show()
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { KnowledgeImporter.importUrl(context, url) }
                        Toast.makeText(context, if (result.ok) "已导入：${result.title}（${result.chars} 字）" else "导入失败：${result.error}", Toast.LENGTH_LONG).show()
                        if (result.ok) nonce++
                    }
                },
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
    pendingDelete?.let { (id, title) ->
        GlassDialog(
            show = true,
            backdrop = backdrop,
            title = "删除文档？",
            summary = "将移除《$title》，删除后无法恢复。",
            onDismissRequest = { pendingDelete = null },
        ) {
            DialogActions(
                confirmText = "删除",
                onCancel = { pendingDelete = null },
                onConfirm = {
                    if (KnowledgeBase.delete(context, id)) {
                        Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                        nonce++
                    }
                    pendingDelete = null
                },
                destructive = true,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

private fun knowledgeBundleFileName(): String =
    "Fta-knowledge-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"
