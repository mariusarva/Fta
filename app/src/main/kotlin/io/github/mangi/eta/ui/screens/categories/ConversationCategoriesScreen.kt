package io.github.mangi.eta.ui.screens.categories

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mangi.eta.ui.components.SettingsTextField
import io.github.mangi.eta.ui.components.coui.CouiPageBottomSpacer
import io.github.mangi.eta.ui.components.coui.CouiPageDefaults
import io.github.mangi.eta.ui.components.coui.CouiPreference
import io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup
import io.github.mangi.eta.ui.components.coui.CouiScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiSettingsIcon
import io.github.mangi.eta.ui.model.ConversationCategoryUi
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.basic.BasicComponent
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.CollapseList
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.Folder

private val CategoryIconColor = Color(0xFF4285F4)

/**
 * 会话分类管理：独立整页，不再用弹窗。
 *
 * 侧栏只有 200dp 出头，弹窗里排「名称 + 上移 + 下移 + 改名 + 删除」这一行本来就挤，
 * 再加上遮罩，操作起来比整页更别扭。
 */
@Composable
internal fun ConversationCategoriesScreen(
    categories: List<ConversationCategoryUi>,
    /** 全量会话，用于展开分类时列出其下会话。 */
    conversations: List<ConversationSummaryUi> = emptyList(),
    /** 点会话跳转；空实现时展开只做只读展示。 */
    onOpenConversation: (String) -> Unit = {},
    onBack: () -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onMove: (String, Int) -> Unit,
) {
    val scrollState = rememberScrollState()
    var creating by remember { mutableStateOf(false) }
    var renamingId by remember { mutableStateOf<String?>(null) }
    var renamingName by remember { mutableStateOf("") }
    // 展开的分类：展开后列出该分类下的会话。
    var expandedIds by remember { mutableStateOf(emptySet<String>()) }

    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> CouiScaffoldPage(title = "会话分类", onBack = onBack, scrollState = scrollState) {
        CouiPreferenceGroup(title = "新建") {
            item {
                CouiPreference(
                    title = "新建分类",
                    summary = "分类只决定侧栏里的归属，不改变会话内容。",
                    icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Add), CategoryIconColor) },
                    onClick = { creating = true },
                )
            }
        }

        if (categories.isEmpty()) {
            CouiPreferenceGroup {
                item {
                    CouiPreference(
                        title = "还没有分类",
                        summary = "点上面的「新建分类」开始。",
                        showChevron = false,
                    )
                }
            }
        }

        categories.forEachIndexed { index, category ->
            CouiPreferenceGroup(title = if (index == 0) "全部分类" else null) {
                item {
                    CouiPreference(
                        title = category.name,
                        summary = "${category.conversationCount} 个会话",
                        icon = { CouiSettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Folder), CategoryIconColor) },
                        showChevron = false,
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                val expanded = category.id in expandedIds
                                IconAction(
                                    enabled = true,
                                    description = if (expanded) "收起" else "展开",
                                    onClick = {
                                        expandedIds = if (expanded) {
                                            expandedIds - category.id
                                        } else {
                                            expandedIds + category.id
                                        }
                                    },
                                ) { tint ->
                                    Icon(
                                        imageVector = if (expanded) {
                                            rememberSymbolVector(MiuixIcons.Symbol.CollapseList)
                                        } else {
                                            rememberSymbolVector(MiuixIcons.Symbol.ExpandList)
                                        },
                                        contentDescription = if (expanded) "收起" else "展开",
                                        modifier = Modifier.size(18.dp),
                                        tint = tint,
                                    )
                                }
                                IconAction(
                                    enabled = index > 0,
                                    description = "上移",
                                    onClick = { onMove(category.id, -1) },
                                ) { tint ->
                                    Icon(
                                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.CollapseList),
                                        contentDescription = "上移",
                                        modifier = Modifier.size(18.dp),
                                        tint = tint,
                                    )
                                }
                                IconAction(
                                    enabled = index < categories.lastIndex,
                                    description = "下移",
                                    onClick = { onMove(category.id, 1) },
                                ) { tint ->
                                    Icon(
                                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.ExpandList),
                                        contentDescription = "下移",
                                        modifier = Modifier.size(18.dp),
                                        tint = tint,
                                    )
                                }
                                IconAction(
                                    enabled = true,
                                    description = "改名",
                                    onClick = {
                                        renamingId = category.id
                                        renamingName = category.name
                                    },
                                ) { tint ->
                                    Text(
                                        text = "改名",
                                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                                        color = tint,
                                    )
                                }
                                IconAction(
                                    enabled = true,
                                    description = "删除",
                                    onClick = { onDelete(category.id) },
                                ) { tint ->
                                    Icon(
                                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.Delete),
                                        contentDescription = "删除",
                                        modifier = Modifier.size(17.dp),
                                        tint = tint,
                                    )
                                }
                            }
                        },
                    )
                }
                if (category.id in expandedIds) {
                    val inside = conversations
                        .filter { it.categoryId == category.id }
                        .sortedByDescending { it.updatedAtMillis }
                    if (inside.isEmpty()) {
                        item(key = "empty-" + category.id) {
                            CouiPreference(
                                title = "这个分类还没有会话",
                                summary = "点右侧新建，新建的对话会自动归到这里。",
                                showChevron = false,
                            )
                        }
                    } else {
                        inside.forEach { conversation ->
                            item(key = conversation.id) {
                                CouiPreference(
                                    title = conversation.title,
                                    summary = conversation.preview,
                                    showChevron = true,
                                    onClick = { onOpenConversation(conversation.id) },
                                )
                            }
                        }
                    }
                }
            }
        }

        CouiPageBottomSpacer()
        }

        AppearanceUiStyle.MIUIX -> MiuixScaffoldPage(title = "会话分类", onBack = onBack) {
            item(key = "create") {
                Card(modifier = Modifier.padding(horizontal = 12.dp).padding(top = 8.dp, bottom = 12.dp)) {
                    ArrowPreference(
                        title = "新建分类",
                        summary = "分类只决定侧栏里的归属，不改变会话内容。",
                        onClick = { creating = true },
                    )
                }
            }
            if (categories.isEmpty()) {
                item(key = "empty") {
                    Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                        BasicComponent(
                            title = "还没有分类",
                            summary = "点上面的「新建分类」开始。",
                        )
                    }
                }
            }
            categories.forEachIndexed { index, category ->
                item(key = "category-" + category.id) {
                    if (index == 0) SmallTitle("全部分类")
                    Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = category.name,
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = category.conversationCount.toString() + " 个会话",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            val expandedMiuix = category.id in expandedIds
                            MiuixIconAction(enabled = true, description = if (expandedMiuix) "收起" else "展开", onClick = {
                                expandedIds = if (expandedMiuix) expandedIds - category.id else expandedIds + category.id
                            }) { tint ->
                                Icon(
                                    imageVector = if (expandedMiuix) rememberSymbolVector(MiuixIcons.Symbol.CollapseList) else rememberSymbolVector(MiuixIcons.Symbol.ExpandList),
                                    contentDescription = if (expandedMiuix) "收起" else "展开",
                                    modifier = Modifier.size(18.dp),
                                    tint = tint,
                                )
                            }
                            MiuixIconAction(enabled = index > 0, description = "上移", onClick = { onMove(category.id, -1) }) { tint ->
                                Icon(rememberSymbolVector(MiuixIcons.Symbol.CollapseList), "上移", Modifier.size(18.dp), tint = tint)
                            }
                            MiuixIconAction(enabled = index < categories.lastIndex, description = "下移", onClick = { onMove(category.id, 1) }) { tint ->
                                Icon(rememberSymbolVector(MiuixIcons.Symbol.ExpandList), "下移", Modifier.size(18.dp), tint = tint)
                            }
                            MiuixIconAction(enabled = true, description = "改名", onClick = {
                                renamingId = category.id
                                renamingName = category.name
                            }) { tint ->
                                Text("改名", style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp), color = tint)
                            }
                            MiuixIconAction(enabled = true, description = "删除", onClick = { onDelete(category.id) }) { tint ->
                                Icon(rememberSymbolVector(MiuixIcons.Symbol.Delete), "删除", Modifier.size(17.dp), tint = tint)
                            }
                        }
                    }
                    if (category.id in expandedIds) {
                        val inside = conversations
                            .filter { it.categoryId == category.id }
                            .sortedByDescending { it.updatedAtMillis }
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            if (inside.isEmpty()) {
                                Text(
                                    text = "这个分类还没有会话",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(vertical = 6.dp),
                                )
                            } else {
                                inside.forEach { conversation ->
                                    ArrowPreference(
                                        title = conversation.title,
                                        summary = conversation.preview,
                                        onClick = { onOpenConversation(conversation.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (creating) {
        CategoryNameDialog(
            title = "新建分类",
            initial = "",
            onDismiss = { creating = false },
            onConfirm = { name ->
                onCreate(name)
                creating = false
            },
        )
    }
    renamingId?.let { id ->
        CategoryNameDialog(
            title = "改名",
            initial = renamingName,
            onDismiss = { renamingId = null },
            onConfirm = { name ->
                onRename(id, name)
                renamingId = null
            },
        )
    }
}

/** 分类行右侧的小动作位：统一 30dp 命中，禁用时淡化。 */
@Composable
private fun IconAction(
    enabled: Boolean,
    description: String,
    onClick: () -> Unit,
    content: @Composable (Color) -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val tint = if (enabled) colors.accent else colors.disabled
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content(tint)
    }
}

@Composable
private fun CategoryNameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    var value by remember { mutableStateOf(initial) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(),
    ) {
        // 底色必须不透明：CouiPageDefaults 的 card 在深色主题下带 alpha，
        // 弹窗会直接透出后面的分类列表，文字糊成一片。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(opaqueDialogColor())
                .border(
                    width = 0.5.dp,
                    color = colors.divider,
                    shape = RoundedCornerShape(20.dp),
                )
                .padding(18.dp),
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.title4,
                color = colors.title,
            )
            Column(modifier = Modifier.padding(top = 12.dp)) {
                SettingsTextField(
                    label = "分类名称",
                    value = value,
                    onChange = { value = it },
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DialogTextButton(text = "取消", enabled = true, onClick = onDismiss)
                DialogTextButton(
                    text = "保存",
                    enabled = value.isNotBlank(),
                    onClick = { onConfirm(value.trim()) },
                )
            }
        }
    }
}

/** 对话框实色底：主题容器色合成到背景，不透明且跟随 Monet。 */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
private fun opaqueDialogColor(): Color = io.github.mangi.eta.ui.components.opaqueThemedSurface()

@Composable
private fun DialogTextButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = CouiPageDefaults.themeColors()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.button,
            color = if (enabled) colors.accent else colors.disabled,
        )
    }
}

/** MIUIX 版分类行右侧的动作位：与 COUI 版 IconAction 对齐尺寸，颜色走主题。 */
@Composable
private fun MiuixIconAction(
    enabled: Boolean,
    description: String,
    onClick: () -> Unit,
    content: @Composable (Color) -> Unit,
) {
    val tint = if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content(tint)
    }
}
