package io.github.mangi.eta.ui.screens.prompts

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.prompt.PromptBlock
import io.github.mangi.eta.agent.prompt.PromptBlockPosition
import io.github.mangi.eta.agent.prompt.PromptInjectionConflictAnalyzer
import io.github.mangi.eta.agent.prompt.PromptInjectionStore
import io.github.mangi.eta.agent.prompt.PromptRunScope
import io.github.mangi.eta.agent.prompt.PromptScopeType
import io.github.mangi.eta.agent.prompt.PromptTarget
import io.github.mangi.eta.agent.prompt.PromptTemplate
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Show

/**
 * 提示词注入工作台（Nexo PromptInjection 精简整合）：
 * 多块模板编辑（位置可选）、作用域绑定（GLOBAL/provider/model/conversation 等）、
 * 冲突审计 + 当前模型生效预览、JSON 导出/导入。
 */
@Composable
internal fun PromptInjectionScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var nonce by remember { mutableIntStateOf(0) }
    val config = remember(nonce) { PromptInjectionStore.load() }
    val analysis = remember(nonce) { PromptInjectionConflictAnalyzer.analyzeConfig(config) }

    var editingId by remember { mutableStateOf<String?>(null) }
    var appendBlock by remember { mutableStateOf(false) }
    var showDialog by remember { mutableStateOf(false) }
    var nameState by remember { mutableStateOf(TextFieldState()) }
    var titleState by remember { mutableStateOf(TextFieldState()) }
    var contentState by remember { mutableStateOf(TextFieldState()) }
    var positionState by remember { mutableStateOf(TextFieldState()) }

    var bindTemplateId by remember { mutableStateOf<String?>(null) }
    var bindType by remember { mutableStateOf(TextFieldState()) }
    var bindPrimary by remember { mutableStateOf(TextFieldState()) }
    var bindSecondary by remember { mutableStateOf(TextFieldState()) }

    var showPreview by remember { mutableStateOf(false) }
    var showCodec by remember { mutableStateOf(false) }
    var codecState by remember { mutableStateOf(TextFieldState()) }

    fun openDialog(template: PromptTemplate?, append: Boolean, blockIndex: Int = 0) {
        editingId = template?.id
        appendBlock = append
        val block = template?.blocks?.getOrNull(blockIndex)
        nameState = TextFieldState(template?.name.orEmpty())
        titleState = TextFieldState(block?.title.orEmpty())
        contentState = TextFieldState(block?.content.orEmpty())
        positionState = TextFieldState((block?.position ?: PromptBlockPosition.SYSTEM_PREFIX).wireValue)
        showDialog = true
    }

    val previewText = remember(nonce, showPreview) {
        if (!showPreview) "" else runCatching {
            val model = AgentModelClient.loadConfig()
            val resolved = PromptInjectionStore.resolve(model, PromptRunScope())
            buildString {
                appendLine("模型：${model.modelDisplayName.ifBlank { model.model }} (${model.providerId})")
                appendLine("命中模板：${resolved.templateNames.joinToString("、").ifBlank { "无" }}")
                appendLine("字符数：${resolved.characterCount} | 跳过作用域：${resolved.skippedScopes.size}")
                appendLine("系统最顶：${resolved.systemTopText.length} 字 | 系统末尾：${resolved.prefixText.length} 字 | Developer：${resolved.developerText.length} 字")
                appendLine("用户前置：${resolved.userPrefixText.length} 字 | 用户后置：${resolved.userSuffixText.length} 字 | 末尾消息：${resolved.postHistoryText.length} 字")
                appendLine("分段追踪：${resolved.fragments.size} 条")
                resolved.fragments.take(12).forEach { f ->
                    appendLine("- [${f.status}] ${f.templateName}/${f.title} @${f.position.wireValue} (${f.content.length} 字)")
                }
            }
        }.getOrElse { "预览失败：${it.message}" }
    }

    MiuixScaffoldPage(title = "提示词注入", onBack = onBack) {
        item(key = "inject_title") { EtaPreferenceGroupTitle("多作用域提示词注入") }
        item(key = "inject_list") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = "新建注入模板",
                    summary = "支持 {{model}}/{{user}}/{{date}}/{{time}}/{{device}} 宏，首次保存自动绑定 GLOBAL",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Add), tint = EtaPreferenceColors.Blue) },
                    onClick = { openDialog(null, false) },
                )
                config.templates.forEach { template ->
                    EtaPreferenceDivider(hasLeading = true)
                    EtaArrowPreference(
                        title = template.name.ifBlank { "未命名模板" },
                        summary = "块 ${template.blocks.size} 个 · 点击编辑首块",
                        startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Ai), tint = EtaPreferenceColors.Green) },
                        onClick = { openDialog(template, false) },
                    )
                    EtaPreferenceDivider(hasLeading = true)
                    EtaArrowPreference(
                        title = "追加块：${template.name.ifBlank { "未命名模板" }}",
                        summary = "新增一个块（位置可选）",
                        startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Add), tint = EtaPreferenceColors.Blue) },
                        onClick = { openDialog(template, true) },
                    )
                    EtaPreferenceDivider(hasLeading = true)
                    EtaArrowPreference(
                        title = "绑定作用域：${template.name.ifBlank { "未命名模板" }}",
                        summary = PromptInjectionStore.bindingsFor(template.id).joinToString("、") { it.target.type.wireValue }.ifBlank { "未绑定" },
                        startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Link), tint = EtaPreferenceColors.Yellow) },
                        onClick = {
                            bindTemplateId = template.id
                            val existing = PromptInjectionStore.bindingsFor(template.id).firstOrNull()?.target
                            bindType = TextFieldState(existing?.type?.wireValue ?: "global")
                            bindPrimary = TextFieldState(existing?.primaryId.orEmpty())
                            bindSecondary = TextFieldState(existing?.secondaryId.orEmpty())
                        },
                    )
                    EtaPreferenceDivider(hasLeading = true)
                    EtaArrowPreference(
                        title = "删除：${template.name.ifBlank { "未命名模板" }}",
                        summary = "同时移除其作用域绑定",
                        startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Delete), tint = EtaPreferenceColors.Orange) },
                        onClick = {
                            if (PromptInjectionStore.deleteTemplate(template.id)) {
                                Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                                nonce++
                            }
                        },
                    )
                }
            }
        }
        item(key = "inject_audit_title") { EtaPreferenceGroupTitle("预览与审计") }
        item(key = "inject_audit") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = "当前模型生效预览",
                    summary = "模板 ${config.templates.size} 个 · 绑定 ${config.bindings.size} 个 · 校验错误 ${analysis.errors.size} / 警告 ${analysis.warnings.size}",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Show), tint = EtaPreferenceColors.Blue) },
                    onClick = { showPreview = true },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = "导出 / 导入配置 JSON",
                    summary = "打开可编辑 JSON，点导入应用（覆盖当前模板与绑定）",
                    startAction = { EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Link), tint = EtaPreferenceColors.Green) },
                    onClick = {
                        codecState = TextFieldState(PromptInjectionStore.exportConfig())
                        showCodec = true
                    },
                )
            }
        }
        if (analysis.issues.isNotEmpty()) {
            item(key = "inject_issues_title") { EtaPreferenceGroupTitle("审计提示（${analysis.issues.size}）") }
            item(key = "inject_issues") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    analysis.issues.take(8).forEach { issue ->
                        Text(
                            text = "[${issue.level.name}] ${issue.message}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (issue.level.name == "ERROR") MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }

    val backdrop = currentGlassOverlayBackdrop()
    if (showDialog) {
        GlassDialog(
            show = true,
            backdrop = backdrop,
            title = when {
                editingId == null -> "新建注入模板"
                appendBlock -> "追加块"
                else -> "编辑注入模板"
            },
            summary = "位置可填 system_top/system_prefix/developer/user_prefix/user_suffix/post_history/dialogue_pair/history_depth/assistant_prefill/loop_round 等",
            onDismissRequest = { showDialog = false },
        ) {
            Column {
                if (!appendBlock || editingId == null) {
                    GlassTextField(state = nameState, lineLimits = TextFieldLineLimits.SingleLine, label = "模板名称", modifier = Modifier.fillMaxWidth())
                }
                GlassTextField(
                    state = titleState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = "块标题（如 行为准则）",
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                GlassTextField(
                    state = contentState,
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 8),
                    label = "注入内容（支持 {{model}} 等宏）",
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                GlassTextField(
                    state = positionState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = "插入位置（wire 值，默认 system_prefix）",
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                DialogActions(
                    confirmText = "保存",
                    onCancel = { showDialog = false },
                    onConfirm = {
                        val name = nameState.text.toString().trim().ifBlank { "注入模板" }
                        val title = titleState.text.toString().trim().ifBlank { "注入内容" }
                        val content = contentState.text.toString().trim()
                        val position = PromptBlockPosition.fromWire(positionState.text.toString().trim().ifBlank { "system_prefix" })
                        if (content.isEmpty()) {
                            Toast.makeText(context, "注入内容不能为空", Toast.LENGTH_SHORT).show()
                            return@DialogActions
                        }
                        val existing = editingId?.let { id -> config.templates.firstOrNull { it.id == id } }
                        val template = if (existing != null) {
                            val blocks = if (appendBlock) {
                                existing.blocks + PromptBlock(title = title, content = content, position = position, order = existing.blocks.size * 10 + 10)
                            } else if (existing.blocks.isEmpty()) {
                                listOf(PromptBlock(title = title, content = content, position = position))
                            } else {
                                existing.blocks.mapIndexed { index, block ->
                                    if (index == 0) block.copy(title = title, content = content, position = position) else block
                                }
                            }
                            existing.copy(name = if (appendBlock) existing.name else name, blocks = blocks, updatedAt = System.currentTimeMillis())
                        } else {
                            PromptTemplate(name = name, blocks = listOf(PromptBlock(title = title, content = content, position = position)))
                        }
                        if (PromptInjectionStore.saveTemplate(template)) {
                            if (existing == null) PromptInjectionStore.bind(template.id, PromptTarget.GLOBAL)
                            Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                            showDialog = false
                            nonce++
                        } else {
                            Toast.makeText(context, "保存失败：内容可能命中冲突校验或超限", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }

    val bindId = bindTemplateId
    if (bindId != null) {
        GlassDialog(
            show = true,
            backdrop = backdrop,
            title = "绑定作用域",
            summary = "类型：global / provider / model / conversation / project / subagent / character / automation 等；model 需主ID=providerId、副ID=modelId",
            onDismissRequest = { bindTemplateId = null },
        ) {
            Column {
                GlassTextField(state = bindType, lineLimits = TextFieldLineLimits.SingleLine, label = "作用域类型", modifier = Modifier.fillMaxWidth())
                GlassTextField(state = bindPrimary, lineLimits = TextFieldLineLimits.SingleLine, label = "主 ID（providerId/模型前缀/会话ID）", modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                GlassTextField(state = bindSecondary, lineLimits = TextFieldLineLimits.SingleLine, label = "副 ID（modelId，模型作用域必填）", modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                DialogActions(
                    confirmText = "绑定",
                    onCancel = { bindTemplateId = null },
                    onConfirm = {
                        val type = PromptScopeType.fromWire(bindType.text.toString().trim().lowercase()) ?: PromptScopeType.GLOBAL
                        val primary = if (type == PromptScopeType.GLOBAL) "" else bindPrimary.text.toString().trim()
                        val secondary = bindSecondary.text.toString().trim()
                        val target = runCatching { PromptTarget(type, primary, secondary) }.getOrNull()
                        if (target == null) {
                            Toast.makeText(context, "作用域参数不完整：非 global 需主 ID，model 还需副 ID", Toast.LENGTH_LONG).show()
                            return@DialogActions
                        }
                        if (PromptInjectionStore.bind(bindId, target)) {
                            Toast.makeText(context, "已绑定 ${type.wireValue}", Toast.LENGTH_SHORT).show()
                            bindTemplateId = null
                            nonce++
                        } else {
                            Toast.makeText(context, "绑定失败", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }

    if (showPreview) {
        GlassDialog(
            show = true,
            backdrop = backdrop,
            title = "当前模型生效预览",
            summary = "按全局/服务商/模型作用域解析；会话/项目作用域需运行时上下文",
            onDismissRequest = { showPreview = false },
        ) {
            Column {
                Text(
                    text = previewText,
                    style = MiuixTheme.textStyles.footnote1,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
                DialogActions(
                    confirmText = "关闭",
                    onCancel = { showPreview = false },
                    onConfirm = { showPreview = false },
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }

    if (showCodec) {
        GlassDialog(
            show = true,
            backdrop = backdrop,
            title = "配置 JSON",
            summary = "可直接编辑后点「导入」；导入会覆盖当前全部模板与绑定",
            onDismissRequest = { showCodec = false },
        ) {
            Column {
                GlassTextField(
                    state = codecState,
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 10),
                    label = "PromptInjection 配置 JSON",
                    modifier = Modifier.fillMaxWidth(),
                )
                DialogActions(
                    confirmText = "导入",
                    onCancel = { showCodec = false },
                    onConfirm = {
                        val raw = codecState.text.toString().trim()
                        if (PromptInjectionStore.importConfig(raw)) {
                            Toast.makeText(context, "已导入配置", Toast.LENGTH_SHORT).show()
                            showCodec = false
                            nonce++
                        } else {
                            Toast.makeText(context, "导入失败：JSON 无效或校验未通过", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
}
