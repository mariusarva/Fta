package io.github.mangi.eta.ui.screens.prompts

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.prompt.PromptBlock
import io.github.mangi.eta.agent.prompt.PromptInjectionStore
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
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField

/**
 * 提示词注入模板（Nexo PromptInjection 精简工作台）：
 * - 新建/编辑模板（单块，位置默认系统末尾 SYSTEM_PREFIX）
 * - 首次保存自动绑定 GLOBAL 作用域；支持删除
 * - 服务商/模型作用域与多块高级编辑可直接改 PromptInjectionStore 的 JSON（后续再接 UI）
 */
@Composable
internal fun PromptInjectionScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var nonce by remember { mutableIntStateOf(0) }
    val config = remember(nonce) { PromptInjectionStore.load() }
    var editingId by remember { mutableStateOf<String?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var nameState by remember { mutableStateOf(TextFieldState()) }
    var titleState by remember { mutableStateOf(TextFieldState()) }
    var contentState by remember { mutableStateOf(TextFieldState()) }

    fun openDialog(template: PromptTemplate?) {
        editingId = template?.id
        val block = template?.blocks?.firstOrNull()
        nameState = TextFieldState(template?.name.orEmpty())
        titleState = TextFieldState(block?.title.orEmpty())
        contentState = TextFieldState(contentText(block?.content.orEmpty()))
        showDialog = true
    }

    fun contentText(raw: String): String = raw

    MiuixScaffoldPage(
        title = "提示词注入",
        onBack = onBack,
    ) {
        item(key = "inject_title") {
            EtaPreferenceGroupTitle("多作用域提示词注入")
        }
        item(key = "inject_list") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = "新建注入模板",
                    summary = "支持 {{model}}/{{user}}/{{date}}/{{time}}/{{device}} 宏，保存后自动绑定全局作用域",
                    startAction = { EtaPreferenceIcon(icon = Icons.Rounded.Add, tint = EtaPreferenceColors.Blue) },
                    onClick = { openDialog(null) },
                )
                config.templates.forEach { template ->
                    EtaPreferenceDivider(hasLeading = true)
                    EtaArrowPreference(
                        title = template.name.ifBlank { "未命名模板" },
                        summary = "块 ${template.blocks.size} 个 · 启用 ${if (template.enabled) "是" else "否"} · 点击编辑",
                        startAction = { EtaPreferenceIcon(icon = Icons.Rounded.AutoAwesome, tint = EtaPreferenceColors.Green) },
                        onClick = { openDialog(template) },
                    )
                    EtaPreferenceDivider(hasLeading = true)
                    EtaArrowPreference(
                        title = "删除：${template.name.ifBlank { "未命名模板" }}",
                        summary = "同时移除其作用域绑定",
                        startAction = { EtaPreferenceIcon(icon = Icons.Rounded.Delete, tint = EtaPreferenceColors.Orange) },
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
        item(key = "inject_tip") {
            EtaPreferenceGroupTitle("生效方式")
        }
        item(key = "inject_tip_body") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = "模板文本如何进入请求",
                    summary = "系统最顶/系统末尾/Developer 注入系统消息；用户前置/后置包裹当前用户消息；末尾独立消息插在历史之后；对话轮次/历史深度等高级字段保留配置结构，后续版本开放 UI。",
                    onClick = {},
                )
            }
        }
    }

    val backdrop = currentGlassOverlayBackdrop()
    if (showDialog) {
        GlassDialog(
            show = true,
            backdrop = backdrop,
            title = if (editingId == null) "新建注入模板" else "编辑注入模板",
            summary = "默认新建单个系统末尾块；首次保存自动绑定 GLOBAL",
            onDismissRequest = { showDialog = false },
        ) {
            Column {
                GlassTextField(
                    state = nameState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = "模板名称",
                    modifier = Modifier.fillMaxWidth(),
                )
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
                DialogActions(
                    confirmText = "保存",
                    onCancel = { showDialog = false },
                    onConfirm = {
                        val name = nameState.text.toString().trim().ifBlank { "注入模板" }
                        val title = titleState.text.toString().trim().ifBlank { "注入内容" }
                        val content = contentState.text.toString().trim()
                        if (content.isEmpty()) {
                            Toast.makeText(context, "注入内容不能为空", Toast.LENGTH_SHORT).show()
                            return@DialogActions
                        }
                        val existing = editingId?.let { id -> config.templates.firstOrNull { it.id == id } }
                        val template = if (existing != null) {
                            val blocks = if (existing.blocks.isEmpty()) {
                                listOf(PromptBlock(title = title, content = content))
                            } else {
                                existing.blocks.mapIndexed { index, block ->
                                    if (index == 0) block.copy(title = title, content = content) else block
                                }
                            }
                            existing.copy(name = name, blocks = blocks, updatedAt = System.currentTimeMillis())
                        } else {
                            PromptTemplate(name = name, blocks = listOf(PromptBlock(title = title, content = content)))
                        }
                        val ok = PromptInjectionStore.saveTemplate(template)
                        if (ok) {
                            if (existing == null) PromptInjectionStore.bind(template.id, PromptTarget.GLOBAL)
                            Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                            showDialog = false
                            nonce++
                        } else {
                            Toast.makeText(context, "保存失败：内容可能命中冲突检查或超限", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
}
