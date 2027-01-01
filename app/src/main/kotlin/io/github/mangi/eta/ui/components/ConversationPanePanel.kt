package io.github.mangi.eta.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import kotlin.math.roundToInt
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.ProactiveDispatchUi
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import io.github.mangi.eta.ui.model.ConversationCategoryUi
import io.github.mangi.eta.ui.model.ProjectSummaryUi
import top.yukonga.miuix.kmp.glass.GlassDialog
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.ui.app.ConversationTimeLabels
import androidx.compose.runtime.mutableStateMapOf
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Backup
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.Maintenance
import top.yukonga.miuix.kmp.icon.symbol.Mic
import top.yukonga.miuix.kmp.icon.symbol.MindMap
import top.yukonga.miuix.kmp.icon.symbol.MoreConnections
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.SecurityCheck
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Widget

@Stable
private class PaneBarInsets {
    var top by mutableStateOf(0.dp)
    var bottom by mutableStateOf(0.dp)
}

@Composable
internal fun ConversationPanePanel(
    state: ConversationPaneUiState,
    width: Dp,
    listState: LazyListState,
    isRevealed: Boolean,
    activeModelLabel: String?,
    hasPermissionAttention: Boolean,
    onSearchChange: (String) -> Unit,
    onNewConversation: () -> Unit,
    onConversationSelected: (String) -> Unit,
    onConversationTogglePin: (ConversationSummaryUi) -> Unit,
    onConversationRename: (ConversationSummaryUi) -> Unit,
    onConversationExport: (ConversationSummaryUi) -> Unit,
    onConversationCopyId: (ConversationSummaryUi) -> Unit = {},
    onConversationDelete: (ConversationSummaryUi) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenModelProviders: () -> Unit,
    onOpenPromptStudio: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenScheduledTasks: () -> Unit = {},
    onOpenCharacters: () -> Unit,
    onFilterCategory: (String?) -> Unit = {},
    onCreateCategory: (String) -> Unit = {},
    onRenameCategory: (String, String) -> Unit = { _, _ -> },
    onDeleteCategory: (String) -> Unit = {},
    onMoveCategory: (String, Int) -> Unit = { _, _ -> },
    onDeleteConversations: (List<String>) -> Unit = {},
    onMoveConversationsToCategory: (List<String>, String?) -> Unit = { _, _ -> },
    onNewConversationInCategory: (String?) -> Unit = {},
    onCreateProject: () -> Unit = {},
    onProjectNewConversation: (String) -> Unit = {},
    onProjectEdit: (String) -> Unit = {},
    onProjectDelete: (String) -> Unit = {},
    onProjectMove: (String, Int) -> Unit = { _, _ -> },
    onConversationMoveToProject: (ConversationSummaryUi) -> Unit = {},
    onConversationRemoveFromProject: (ConversationSummaryUi) -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenMcpServers: () -> Unit = {},
    onOpenCategories: () -> Unit = {},
    /** 其余设置子页的通用入口：控制台把设置项全部纳入时用它跳转。 */
    onOpenSettingsRoute: (AppRoute) -> Unit = {},
    onPickCharacterForNewConversation: (() -> Unit)? = null,
    selectedCharacter: RoleplayChatUi? = null,

    onOpenPermissions: () -> Unit,
    onRequestCloseDrawer: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // state.conversations 已由 AgentAppState 按标题、预览与消息内容过滤。
    val query = state.searchQuery.trim()
    val isSearching = query.isNotBlank()
    // 分组折叠状态：默认展开，用户折叠/展开后写本地偏好，下次进侧栏保持上次样子。
    val sectionPrefs = remember { Prefs.localAgentPreferences() }
    var collapsedSections by remember(sectionPrefs) {
        mutableStateOf(
            sectionPrefs?.getStringSet(
                Prefs.Keys.AGENT_SIDEBAR_COLLAPSED_SECTIONS,
                DEFAULT_COLLAPSED_SECTIONS,
            ) ?: DEFAULT_COLLAPSED_SECTIONS,
        )
    }
    DisposableEffect(sectionPrefs) {
        val target = sectionPrefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == Prefs.Keys.AGENT_SIDEBAR_COLLAPSED_SECTIONS) {
                collapsedSections = changed.getStringSet(key, DEFAULT_COLLAPSED_SECTIONS)
                    ?: DEFAULT_COLLAPSED_SECTIONS
            }
        }
        target.registerOnSharedPreferenceChangeListener(listener)
        onDispose { target.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val onToggleSection: (String) -> Unit = { sectionKey ->
        val next = if (sectionKey in collapsedSections) {
            collapsedSections - sectionKey
        } else {
            collapsedSections + sectionKey
        }
        collapsedSections = next
        sectionPrefs?.edit()
            ?.putStringSet(Prefs.Keys.AGENT_SIDEBAR_COLLAPSED_SECTIONS, next)
            ?.apply()
    }
    var selecting by remember { mutableStateOf(false) }
    val selectedConversationIds = remember { mutableStateMapOf<String, Boolean>() }
    // 分类里没有会话就不在侧栏占位（用户口径）；空分类请到「分类」页管理。
    val groups = remember(state.conversations, state.categories) {
        // 会话分类已移除：只按「置顶 / 按时间」分组。
        // 置顶优先级最高：无论是否属于项目，置顶会话只出现在「置顶」分组；
        // 其余项目会话走项目分组，非项目会话走时间分组。
        state.conversations
            .filter { it.projectId == null || it.isPinned }
            .groupForDrawer(
                categories = emptyList(),
                includeEmptyCategories = false,
            )
    }
    val projectConversations = remember(state.conversations) {
        // 已置顶的会话统一显示在「置顶」分组，不在项目内重复出现。
        state.conversations.filter { it.projectId != null && !it.isPinned }.groupBy { it.projectId!! }
    }
    val expandedProjectIds = remember { mutableStateMapOf<String, Boolean>() }
    var projectsSectionExpanded by remember { mutableStateOf(true) }
    val containerColor = conversationPaneContainerColor()
    val miuixBackdrop = rememberGlassBackdrop(containerColor)
    val barInsets = remember { PaneBarInsets() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) keyboard?.hide()
    }
    val bodyCaptureModifier = when {
isRevealed && miuixBackdrop != null -> Modifier.captureGlassBackdrop(miuixBackdrop)
        else -> Modifier
    }
    val listScrollModifier = Modifier
    .scrollEndHaptic()
    .overScrollVertical()
    val flingBehavior = androidx.compose.foundation.gestures.ScrollableDefaults.flingBehavior()

    Box(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .background(containerColor),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 测量顶栏与底栏真实高度（含安全区与 IME），同步给滚动画布的 contentPadding，
            // 使列表自然穿梭于顶底浮层之下并分别被各自 backdrop 采样，同时避免 Subcompose 重组开销。
            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(containerColor)
                            .then(bodyCaptureModifier),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                                )
                                .then(listScrollModifier),
                            contentPadding = PaddingValues(
                                top = barInsets.top + 10.dp,
                                bottom = barInsets.bottom + 10.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(ConversationPanelMetrics.RowGap),
                            flingBehavior = flingBehavior,
                            overscrollEffect = null,
                        ) {
                            val visibleProactiveInbox = if (!isSearching) {
                                state.proactiveDispatches.take(3)
                            } else {
                                emptyList()
                            }
                            if (visibleProactiveInbox.isNotEmpty()) {
                                item(key = "section-proactive-inbox") {
                                    PaneInboxSectionHeader()
                                }
                                items(
                                    items = visibleProactiveInbox,
                                    key = { "proactive-${it.id}" },
                                ) { dispatch ->
                                    ProactiveInboxRow(
                                        item = dispatch,
                                        enabled = !selecting,
                                        selectionProgress = { 0f },
                                        onClick = {
                                            state.onOpenProactiveDispatch(dispatch)
                                            onRequestCloseDrawer()
                                        },
                                        onDismiss = {
                                            state.onDismissProactiveDispatch(dispatch.id)
                                        },
                                    )
                                }
                            }
                            if (!isSearching) {
                                item(key = "pane_workbench") {
                                    PaneWorkbenchSection(
                                        activeModelLabel = activeModelLabel,
                                        onOpenModelProviders = onOpenModelProviders,
                                        onOpenCharacters = onOpenCharacters,
                                        onOpenSettingsRoute = onOpenSettingsRoute,
                                        onOpenPromptStudio = onOpenPromptStudio,
                                        onOpenSkills = onOpenSkills,
                                        onOpenScheduledTasks = onOpenScheduledTasks,
                                        onOpenCategories = onOpenCategories,
                                        onOpenMemory = onOpenMemory,
                                        onOpenMcpServers = onOpenMcpServers,
                                    )
                                }
                            }

                            if (!isSearching) {
                                item(key = "pane_projects_header") {
                                    PaneProjectsHeaderRow(
                                        expanded = projectsSectionExpanded,
                                        onToggleExpand = { projectsSectionExpanded = !projectsSectionExpanded },
                                        onCreateProject = onCreateProject,
                                    )
                                }
                                if (projectsSectionExpanded) {
                                    if (state.projects.isEmpty()) {
                                        item(key = "pane_projects_empty") {
                                            PaneProjectsEmptyRow(onClick = onCreateProject)
                                        }
                                    } else {
                                        state.projects.forEachIndexed { projectIndex, project ->
                                            val projectChats = projectConversations[project.id].orEmpty()
                                            val projectExpanded = expandedProjectIds[project.id] ?: (project.id == state.activeProjectId)
                                            item(key = "project-row-" + project.id) {
                                                PaneProjectRow(
                                                    project = project,
                                                    expanded = projectExpanded,
                                                    active = project.id == state.activeProjectId,
                                                    onToggleExpand = { expandedProjectIds[project.id] = !projectExpanded },
                                                    onNewConversation = {
                                                        expandedProjectIds[project.id] = true
                                                        onProjectNewConversation(project.id)
                                                    },
                                                    onEdit = { onProjectEdit(project.id) },
                                                    onDelete = { onProjectDelete(project.id) },
                                                    canMoveUp = projectIndex > 0,
                                                    canMoveDown = projectIndex < state.projects.lastIndex,
                                                    onMoveUp = { onProjectMove(project.id, -1) },
                                                    onMoveDown = { onProjectMove(project.id, 1) },
                                                    showActiveDot = !projectExpanded && projectChats.any { it.isActiveRun },
                                                )
                                            }
                                            if (projectExpanded) {
                                                if (projectChats.isEmpty()) {
                                                    item(key = "project-empty-" + project.id) {
                                                        PaneProjectEmptyChatsRow(
                                                            onClick = {
                                                                expandedProjectIds[project.id] = true
                                                                onProjectNewConversation(project.id)
                                                            },
                                                        )
                                                    }
                                                }
                                                projectChats.forEach { conversation ->
                                                    item(key = "proj-chat-" + conversation.id) {
                                                        ConversationHistoryRow(
                                                            conversation = conversation,
                                                            selected = if (selecting) {
                                                                selectedConversationIds[conversation.id] == true
                                                            } else {
                                                                conversation.id == state.selectedConversationId
                                                            },
                                                            miuixBackdrop = miuixBackdrop,
                                                            onClick = {
                                                                if (selecting) {
                                                                    if (selectedConversationIds[conversation.id] == true) {
                                                                        selectedConversationIds.remove(conversation.id)
                                                                    } else {
                                                                        selectedConversationIds[conversation.id] = true
                                                                    }
                                                                } else {
                                                                    onConversationSelected(conversation.id)
                                                                }
                                                            },
                                                            onTogglePin = { onConversationTogglePin(conversation) },
                                                            onRename = { onConversationRename(conversation) },
                                                            onExport = { onConversationExport(conversation) },
                                                            onCopyId = { onConversationCopyId(conversation) },
                                                            onDelete = { onConversationDelete(conversation) },
                                                            onRemoveFromProject = { onConversationRemoveFromProject(conversation) },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (groups.isEmpty() && state.projects.isEmpty()) {
                                item(key = "pane_empty_conversations") {
                                    EmptyConversations(isSearching = isSearching)
                                }
                            } else {
                                // 顶层：置顶 / 按分类 / 按时间；后两者展开后才是具体分类与日期。
                                groups.forEachIndexed { groupIndex, group ->
                                    appendConversationRows(
                                        group = group,
                                        isFirstSection = groupIndex == 0 && visibleProactiveInbox.isEmpty(),
                                        hasWorkbenchAbove = !isSearching,
                                        containerColor = containerColor,
                                        selecting = selecting,
                                        selectedConversationIds = selectedConversationIds,
                                        selectedConversationId = state.selectedConversationId,
                                        collapsedSections = collapsedSections,
                                        onToggleSection = onToggleSection,
                                        onNewConversationInCategory = onNewConversationInCategory,
                                        miuixBackdrop = miuixBackdrop,
                                        onConversationSelected = onConversationSelected,
                                        onConversationTogglePin = onConversationTogglePin,
                                        onConversationRename = onConversationRename,
                                        onConversationExport = onConversationExport,
                                        onConversationCopyId = onConversationCopyId,
                                        onConversationDelete = onConversationDelete,
                                        onConversationMoveToProject = onConversationMoveToProject,
                                    )
                                }
                            }
                        }
                    }
                    ConversationPaneTopBar(
                        containerColor = containerColor,
                        miuixBackdrop = miuixBackdrop,
                        onNewConversation = onNewConversation,
                        isSelecting = selecting,
                        onToggleSelecting = {
                            selecting = !selecting
                            if (!selecting) selectedConversationIds.clear()
                        },
                        onPickCharacterForNewConversation = onPickCharacterForNewConversation,
                        selectedCharacter = selectedCharacter,
                    )
                    if (selecting) {
                        ConversationBulkBar(
                            selectedCount = selectedConversationIds.size,
                            onDelete = {
                                val ids = selectedConversationIds.keys.toList()
                                if (ids.isNotEmpty()) {
                                    onDeleteConversations(ids)
                                    selectedConversationIds.clear()
                                    selecting = false
                                }
                            },
                            onClear = {
                                selectedConversationIds.clear()
                                selecting = false
                            },
                        )
                    } else ConversationPaneBottomDock(
                        query = state.searchQuery,
                        isRevealed = isRevealed,
                        hasPermissionAttention = hasPermissionAttention,
                        containerColor = containerColor,
                        miuixBackdrop = miuixBackdrop,
                        onSearchChange = onSearchChange,
                        onOpenPermissions = onOpenPermissions,
                        onOpenSettings = onOpenSettings,
                    )
                },
            ) { measurables, constraints ->
                val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                val topBar = measurables[1].measure(looseConstraints)
                val bottomDock = measurables[2].measure(looseConstraints)
                val topDp = topBar.height.toDp()
                val bottomDp = bottomDock.height.toDp()
                if (barInsets.top != topDp) barInsets.top = topDp
                if (barInsets.bottom != bottomDp) barInsets.bottom = bottomDp
                val body = measurables[0].measure(constraints)
                layout(constraints.maxWidth, constraints.maxHeight) {
                    body.placeRelative(0, 0)
                    topBar.placeRelative(0, 0)
                    bottomDock.placeRelative(0, constraints.maxHeight - bottomDock.height)
                }
            }

            // 侧栏物理右侧细微收边，保证浅/深/纯黑模式下与右侧聊天舞台始终保持利落边界。
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(0.5.dp)
                    .background(conversationPaneEdgeBorderColor()),
            )
        }
    }
}

/** 多选时的底部批量条：移动分类 / 删除 / 取消。 */
@Composable
private fun ConversationBulkBar(
    selectedCount: Int,
    onDelete: () -> Unit,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 多选条贴在面板底部，必须先避让系统导航栏 / 手势条，否则下沿会被遮挡。
            // 之前这里没有任何 inset 处理，条子直接顶到屏幕最底，操作键被手势条压住。
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .padding(horizontal = 12.dp)
            .padding(top = 6.dp, bottom = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            // 多选条是浮在会话列表上的独立浮层，底色必须不透明：
            // surfaceContainerHigh 是 MD3 叠加色，深色下带 alpha，会透出下面的会话行。
            .background(opaqueThemedSurface(MiuixTheme.colorScheme.surfaceContainerHigh))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (selectedCount == 0) "点会话开始多选" else "已选 " + selectedCount + " 项",
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.weight(1f))
        BulkActionChip(text = "删除", enabled = selectedCount > 0, onClick = onDelete)
        Spacer(Modifier.width(6.dp))
        BulkActionChip(text = "取消", onClick = onClear)
    }
}

/** 批量条的紧凑按钮：侧栏宽度有限，用自绘小胶囊代替带最小宽度的 TextButton。 */
@Composable
private fun BulkActionChip(
    text: String,
    enabled: Boolean = true,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(
                // 按钮压在批量条上，同样要用不透明色，否则两层叠加仍会透出会话列表。
                opaqueThemedSurface(MiuixTheme.colorScheme.surfaceContainer),
                RoundedCornerShape(9.dp),
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 7.dp else 9.dp, vertical = if (compact) 4.dp else 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.92f else 0.35f),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * 侧栏用的对话框：走真正的 Dialog 窗口。
 *
 * 侧栏宽度只有 200dp 出头，用 GlassDialog 叠在侧栏内时会被父布局裁切/压在下层，
 * 表现是「点了没反应」。
 */
@Composable
private fun PaneDialog(
    show: Boolean,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    if (!show) return
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismissRequest,
        // 满屏窗口 + 居中 + 左右对称留白：任何一侧多留一点都会看着歪。
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 自己压一层遮罩：系统 Dialog 的 scrim 很淡，弹窗后面的会话列表会显得透，
                // 加上这层后卡片与列表的对比才够。
                .background(Color.Black.copy(alpha = 0.62f))
                .clickable(
                    interactionSource = null,
                    indication = null,
                    onClick = onDismissRequest,
                ),
            contentAlignment = Alignment.Center,
        ) {
        Column(
            modifier = Modifier
                // 左右等距：贴左或居中偏移都会显得歪，直接用对称内边距铺满窗口宽度。
                .padding(horizontal = 14.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                // 必须不透明：Miuix 的 surface / surfaceContainer 系列在深色主题下都带 alpha，
                // 对话框下方的内容会透上来，文字直接糊在一起。这里用绝对色。
                .background(paneOpaqueDialogColor())
                .padding(18.dp),
        ) {
            if (!title.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MiuixTheme.textStyles.title4,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "关闭", onClick = onDismissRequest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close),
                            contentDescription = "关闭",
                            modifier = Modifier.size(18.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            if (!summary.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = summary,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
        }
    }
}

private data class WorkbenchEntry(
    /** 稳定 id：控制台自定义里按它记住哪些入口被隐藏。 */
    val id: String,
    val icon: ImageVector,
    val title: String,
    val trailingValue: String? = null,
    val onClick: () -> Unit,
)

@Composable
private fun PaneWorkbenchSection(
    activeModelLabel: String?,
    onOpenModelProviders: () -> Unit,
    onOpenCharacters: () -> Unit,
    onOpenPromptStudio: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenScheduledTasks: () -> Unit = {},
    onOpenCategories: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenMcpServers: () -> Unit = {},
    onOpenSettingsRoute: (AppRoute) -> Unit = {},
) {
    val modelSummary = activeModelLabel?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.conversation_model_unconfigured)
    // 控制台自定义：被隐藏的入口 id 存在本地偏好里，改完立刻生效。
    val consolePrefs = remember { Prefs.localAgentPreferences() }
    var hiddenConsoleIds by remember(consolePrefs) {
        mutableStateOf(
            consolePrefs?.getStringSet(Prefs.Keys.AGENT_CONSOLE_HIDDEN_ITEMS, emptySet()) ?: emptySet(),
        )
    }
    // 入口顺序：逗号分隔的 id 串；空串表示沿用代码里的默认顺序。
    var consoleOrder by remember(consolePrefs) {
        mutableStateOf(consolePrefs?.getString(Prefs.Keys.AGENT_CONSOLE_ORDER, "").orEmpty())
    }
    DisposableEffect(consolePrefs) {
        val target = consolePrefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == Prefs.Keys.AGENT_CONSOLE_HIDDEN_ITEMS) {
                hiddenConsoleIds = changed.getStringSet(key, emptySet()) ?: emptySet()
            }
            if (key == Prefs.Keys.AGENT_CONSOLE_ORDER) {
                consoleOrder = changed.getString(key, "").orEmpty()
            }
        }
        target.registerOnSharedPreferenceChangeListener(listener)
        onDispose { target.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var showConsoleEditor by remember { mutableStateOf(false) }
    val allEntries = buildList {
        add(
            WorkbenchEntry(
                id = "models",
                icon = ConversationPaneIcons.Model,
                title = stringResource(R.string.conversation_dock_models),
                trailingValue = modelSummary,
                onClick = onOpenModelProviders,
            ),
        )
        add(
            WorkbenchEntry(
                id = "characters",
                icon = ConversationPaneIcons.Character,
                title = stringResource(R.string.conversation_dock_characters),
                onClick = onOpenCharacters,
            ),
        )
        // 「角色」这行本身就进角色库；新建会话用哪个角色由顶栏胶囊显示，不在这里重复一行。
        add(
            WorkbenchEntry(
                id = "skills",
                icon = ConversationPaneIcons.Skills,
                title = stringResource(R.string.route_skills),
                onClick = onOpenSkills,
            ),
        )
        add(
            WorkbenchEntry(
                id = "memory",
                icon = rememberSymbolVector(MiuixIcons.Symbol.Book),
                title = "记忆",
                onClick = onOpenMemory,
            ),
        )
        add(
            WorkbenchEntry(
                id = "prompt",
                icon = ConversationPaneIcons.Tools,
                title = "提示词",
                onClick = onOpenPromptStudio,
            ),
        )
        add(
            WorkbenchEntry(
                id = "mcp",
                icon = rememberSymbolVector(MiuixIcons.Symbol.MindMap),
                title = "MCP 服务",
                onClick = onOpenMcpServers,
            ),
        )
        add(
            WorkbenchEntry(
                id = "schedules",
                icon = ConversationPaneIcons.Schedule,
                title = stringResource(R.string.route_scheduled_tasks),
                onClick = onOpenScheduledTasks,
            ),
        )

        // —— 设置页其余入口：控制台把设置项全部纳入 ——
        // 历史兼容：入口 id 沿用旧值，旧版保存在 AGENT_CONSOLE_HIDDEN_ITEMS / AGENT_CONSOLE_ORDER
        // 里的 id 依旧能匹配；设置页 1.8.47 分组重构后，旧入口按需指向新二级页或直达页。
        add(WorkbenchEntry(id = "appearance", icon = rememberSymbolVector(MiuixIcons.Symbol.Theme), title = stringResource(R.string.settings_sub_appearance_icons)) { onOpenSettingsRoute(AppRoute.AppearanceSettings) })
        add(WorkbenchEntry(id = "title_settings", icon = rememberSymbolVector(MiuixIcons.Symbol.File), title = "会话标题") { onOpenSettingsRoute(AppRoute.ConversationTitleSettings) })
        add(WorkbenchEntry(id = "backup", icon = rememberSymbolVector(MiuixIcons.Symbol.Backup), title = "备份与恢复") { onOpenSettingsRoute(AppRoute.DataBackup) })
        add(WorkbenchEntry(id = "patrol", icon = rememberSymbolVector(MiuixIcons.Symbol.SecurityCheck), title = stringResource(R.string.settings_row_diag_patrol)) { onOpenSettingsRoute(AppRoute.DiagnosticsPatrol) })
        add(WorkbenchEntry(id = "github", icon = rememberSymbolVector(MiuixIcons.Symbol.Profile), title = "GitHub 账号") { onOpenSettingsRoute(AppRoute.GitHubAccount) })
        add(WorkbenchEntry(id = "imagegen", icon = rememberSymbolVector(MiuixIcons.Symbol.Ai), title = "AI 生图") { onOpenSettingsRoute(AppRoute.ImageGenSettings) })
        add(WorkbenchEntry(id = "linux", icon = rememberSymbolVector(MiuixIcons.Symbol.Computer), title = "Linux 环境") { onOpenSettingsRoute(AppRoute.LinuxEnvironment) })
        add(WorkbenchEntry(id = "selfcheck", icon = rememberSymbolVector(MiuixIcons.Symbol.Ok), title = stringResource(R.string.settings_row_self_check)) { onOpenSettingsRoute(AppRoute.SelfCheck) })
        add(WorkbenchEntry(id = "magpie", icon = MagpieBirdIcon, title = "Magpie 网关") { onOpenSettingsRoute(AppRoute.Magpie) })
        add(WorkbenchEntry(id = "speech", icon = rememberSymbolVector(MiuixIcons.Symbol.Mic), title = "语音") { onOpenSettingsRoute(AppRoute.SpeechSettings) })
        add(WorkbenchEntry(id = "subagents", icon = rememberSymbolVector(MiuixIcons.Symbol.MoreConnections), title = "子智能体") { onOpenSettingsRoute(AppRoute.Subagents) })
        add(WorkbenchEntry(id = "system_enhance", icon = rememberSymbolVector(MiuixIcons.Symbol.Widget), title = "系统增强") { onOpenSettingsRoute(AppRoute.SystemEnhance) })
        add(WorkbenchEntry(id = "tools", icon = rememberSymbolVector(MiuixIcons.Symbol.Maintenance), title = "工具") { onOpenSettingsRoute(AppRoute.Tools) })
        add(WorkbenchEntry(id = "web_tools", icon = rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn), title = "网页工具") { onOpenSettingsRoute(AppRoute.WebToolsSettings) })
        add(WorkbenchEntry(id = "knowledge", icon = rememberSymbolVector(MiuixIcons.Symbol.Book), title = "知识库") { onOpenSettingsRoute(AppRoute.Knowledge) })
        add(WorkbenchEntry(id = "proactive", icon = rememberSymbolVector(MiuixIcons.Symbol.Notifications), title = "主动助手") { onOpenSettingsRoute(AppRoute.ProactiveAssistant) })
        add(WorkbenchEntry(id = "connectors", icon = rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn), title = stringResource(R.string.connector_center_title)) { onOpenSettingsRoute(AppRoute.ConnectorCenter) })
        add(WorkbenchEntry(id = "token_usage", icon = rememberSymbolVector(MiuixIcons.Symbol.DigitalStatistics), title = stringResource(R.string.token_usage_title)) { onOpenSettingsRoute(AppRoute.TokenUsage) })
        add(WorkbenchEntry(id = "storage", icon = rememberSymbolVector(MiuixIcons.Symbol.File), title = "空间管理") { onOpenSettingsRoute(AppRoute.StorageUsage) })
        // 设置页 1.8.47 十个二级页入口
        add(WorkbenchEntry(id = "ai_assist", icon = rememberSymbolVector(MiuixIcons.Symbol.Ai), title = stringResource(R.string.settings_sub_ai_assist)) { onOpenSettingsRoute(AppRoute.AiAssistSettings) })
        add(WorkbenchEntry(id = "tool_exec", icon = rememberSymbolVector(MiuixIcons.Symbol.Maintenance), title = stringResource(R.string.settings_sub_tool_exec)) { onOpenSettingsRoute(AppRoute.ToolExecSettings) })
        add(WorkbenchEntry(id = "skills_subagents", icon = rememberSymbolVector(MiuixIcons.Symbol.MoreConnections), title = stringResource(R.string.settings_sub_skills_subagents)) { onOpenSettingsRoute(AppRoute.SkillsSubagents) })
        add(WorkbenchEntry(id = "knowledge_memory", icon = rememberSymbolVector(MiuixIcons.Symbol.Book), title = stringResource(R.string.settings_sub_knowledge_memory)) { onOpenSettingsRoute(AppRoute.KnowledgeMemory) })
        add(WorkbenchEntry(id = "interaction_prefs", icon = rememberSymbolVector(MiuixIcons.Symbol.Tune), title = stringResource(R.string.settings_sub_interaction_prefs)) { onOpenSettingsRoute(AppRoute.InteractionPrefs) })
        add(WorkbenchEntry(id = "permissions_alive", icon = rememberSymbolVector(MiuixIcons.Symbol.SecurityCheck), title = stringResource(R.string.settings_sub_permissions_alive)) { onOpenSettingsRoute(AppRoute.PermissionsAlive) })
        add(WorkbenchEntry(id = "self_check_center", icon = rememberSymbolVector(MiuixIcons.Symbol.Ok), title = stringResource(R.string.settings_sub_self_check_center)) { onOpenSettingsRoute(AppRoute.SelfCheckCenter) })
        add(WorkbenchEntry(id = "usage_storage", icon = rememberSymbolVector(MiuixIcons.Symbol.DigitalStatistics), title = stringResource(R.string.settings_sub_usage_storage)) { onOpenSettingsRoute(AppRoute.UsageStorage) })
        add(WorkbenchEntry(id = "about_update", icon = rememberSymbolVector(MiuixIcons.Symbol.Update), title = stringResource(R.string.settings_sub_about_update)) { onOpenSettingsRoute(AppRoute.AboutUpdate) })
    }

    val consoleOrderIds = consoleOrder.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val orderedEntries = if (consoleOrderIds.isEmpty()) {
        allEntries
    } else {
        val rank = consoleOrderIds.withIndex().associate { it.value to it.index }
        allEntries.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
    }
    val entries = orderedEntries.filterNot { it.id in hiddenConsoleIds }
    // 「自定义控制台」永远在最后且不可隐藏，否则把入口全关掉后就没法再打开。
    val customizeEntry = WorkbenchEntry(
        id = "__customize__",
        icon = rememberSymbolVector(MiuixIcons.Symbol.Tune),
        title = "自定义控制台",
        onClick = { showConsoleEditor = true },
    )

    val cardColor = conversationPaneCardColor()
    val dividerIndent = ConversationPanelMetrics.WorkbenchRowHorizontalPadding +
        ConversationPanelMetrics.WorkbenchIconSize +
        ConversationPanelMetrics.WorkbenchIconGap

    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding),
        colors = CardDefaults.defaultColors(color = cardColor),
    ) {
        val rows = entries + customizeEntry
        rows.forEachIndexed { index, entry ->
            MiuixWorkbenchRow(entry = entry)
            if (index < rows.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(
                        start = dividerIndent,
                        end = ConversationPanelMetrics.WorkbenchRowHorizontalPadding,
                    ),
                    thickness = 0.5.dp,
                    color = colors.dividerLine.copy(alpha = 0.45f),
                )
            }
        }
    }

    ConsoleEditorDialog(
        show = showConsoleEditor,
        entries = orderedEntries,
        hiddenIds = hiddenConsoleIds,
        onToggle = { id ->
            val next = if (id in hiddenConsoleIds) hiddenConsoleIds - id else hiddenConsoleIds + id
            hiddenConsoleIds = next
            consolePrefs?.edit()
                ?.putStringSet(Prefs.Keys.AGENT_CONSOLE_HIDDEN_ITEMS, next)
                ?.apply()
        },
        onReorder = { ids ->
            val joined = ids.joinToString(",")
            consoleOrder = joined
            consolePrefs?.edit()?.putString(Prefs.Keys.AGENT_CONSOLE_ORDER, joined)?.apply()
        },
        onDismiss = { showConsoleEditor = false },
    )
}

/** 控制台入口显隐编辑：勾选=显示，取消勾选=隐藏。 */
/** 控制台入口：勾选=显示；长按拖动上下排序，松手立刻保存。 */
@Composable
private fun ConsoleEditorDialog(
    show: Boolean,
    entries: List<WorkbenchEntry>,
    hiddenIds: Set<String>,
    onToggle: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var local by remember(show) { mutableStateOf(entries) }
    var draggingId by remember(show) { mutableStateOf<String?>(null) }
    var dragOffset by remember(show) { mutableStateOf(0f) }
    val rowHeight = 46.dp
    val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }
    PaneDialog(
        show = show,
        title = "自定义控制台",
        summary = "勾选=显示，取消=隐藏；长按拖动可上下排序，松手即保存。",
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(items = local, key = { it.id }) { entry ->
                    val visible = entry.id !in hiddenIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .zIndex(if (draggingId == entry.id) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (draggingId == entry.id) dragOffset else 0f
                            }
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) { onToggle(entry.id) }
                            .pointerInput(entry.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingId = entry.id
                                        dragOffset = 0f
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragOffset += amount.y
                                        val from = local.indexOfFirst { it.id == entry.id }
                                        if (from >= 0 && local.size > 1) {
                                            val shift = (dragOffset / rowHeightPx).roundToInt()
                                            val to = (from + shift).coerceIn(0, local.lastIndex)
                                            if (to != from) {
                                                val reordered = local.toMutableList()
                                                val moved = reordered.removeAt(from)
                                                reordered.add(to, moved)
                                                local = reordered
                                                dragOffset -= (to - from) * rowHeightPx
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        draggingId = null
                                        dragOffset = 0f
                                        onReorder(local.map { it.id })
                                    },
                                    onDragCancel = {
                                        draggingId = null
                                        dragOffset = 0f
                                    },
                                )
                            }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = entry.icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.onSurface.copy(alpha = 0.85f),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = entry.title,
                            style = MiuixTheme.textStyles.body1.copy(fontSize = 15.sp),
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = if (visible) {
                                rememberSymbolVector(MiuixIcons.Symbol.Ok)
                            } else {
                                rememberSymbolVector(MiuixIcons.Symbol.Clear)
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (visible) {
                                colors.primary
                            } else {
                                colors.onSurfaceVariantSummary.copy(alpha = 0.5f)
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            MiuixDialogActions(
                confirmText = "完成",
                onCancel = onDismiss,
                onConfirm = onDismiss,
            )
        }
    }
}

@Composable
private fun MiuixWorkbenchRow(entry: WorkbenchEntry) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ConversationPanelMetrics.WorkbenchRowMinHeight)
            .clickable(role = Role.Button, onClick = entry.onClick)
            .padding(
                horizontal = ConversationPanelMetrics.WorkbenchRowHorizontalPadding,
                vertical = 11.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = null,
            modifier = Modifier.size(ConversationPanelMetrics.WorkbenchIconSize),
            tint = colors.onSurface.copy(alpha = 0.85f),
        )
        Spacer(Modifier.width(ConversationPanelMetrics.WorkbenchIconGap))
        Text(
            text = entry.title,
            style = MiuixTheme.textStyles.body1.copy(fontSize = 15.sp),
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!entry.trailingValue.isNullOrEmpty()) {
            Text(
                text = entry.trailingValue,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier
                    .widthIn(max = 136.dp)
                    .padding(start = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = ConversationPaneIcons.ChevronRight,
            contentDescription = null,
            modifier = Modifier
                .padding(start = 4.dp)
                .size(14.dp),
            tint = colors.onSurfaceVariantActions,
        )
    }
}


/**
 * 分类筛选条：左侧「全部 + 各分类」横向滚动，右侧固定「＋新建」「⋯管理」。
 *
 * 之前 ＋ / ⋯ 也放在滚动容器里，侧栏宽度只有 200dp 出头，分类一多它们就被挤出可视区，
 * 只能看到被裁掉的边缘，点上去落在滚动容器上，表现为「按钮无效」。
 */
@Composable
private fun ConversationCategoryFilterRow(
    categories: List<ConversationCategoryUi>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onCreate: () -> Unit,
    onManage: () -> Unit,
) {
    val horizontalInset = ConversationPanelMetrics.PaneHorizontalPadding +
        ConversationPanelMetrics.RowHorizontalPadding
    val entries: List<Pair<String?, String>> = buildList {
        add(null to "全部")
        categories.forEach { add(it.id to it.name) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = horizontalInset, end = horizontalInset, top = 2.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            entries.forEach { (id, label) ->
                CategoryChip(
                    label = label,
                    active = id == selectedId,
                    onClick = { onSelect(id) },
                )
            }
        }
        CategoryChip(label = "＋", active = false, onClick = onCreate)
        Spacer(Modifier.width(4.dp))
        CategoryChip(label = "⋯", active = false, onClick = onManage)
    }
}

/** 分类胶囊：筛选与操作共用同一外形，保证一行内视觉齐整。 */
@Composable
private fun CategoryChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val container = when {
        active -> MiuixTheme.colorScheme.onSurface
        // 未选中态也要不透明：叠加色会透出下面的会话行。
        else -> opaqueThemedSurface(MiuixTheme.colorScheme.surfaceContainerHigh)
    }
    val content = when {
        active -> MiuixTheme.colorScheme.surface
        else -> MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.sp),
            color = content,
            maxLines = 1,
        )
    }
}

@Composable
private fun PaneInboxSectionHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ConversationPanelMetrics.PaneHorizontalPadding + ConversationPanelMetrics.RowHorizontalPadding,
                end = ConversationPanelMetrics.PaneHorizontalPadding + ConversationPanelMetrics.RowHorizontalPadding,
                top = ConversationPanelMetrics.SectionTopPadding,
                bottom = ConversationPanelMetrics.SectionBottomPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.mind_inbox_section_title),
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun ProactiveInboxRow(
    item: ProactiveDispatchUi,
    enabled: Boolean,
    selectionProgress: () -> Float,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val dismissLabel = stringResource(R.string.mind_inbox_dismiss_desc)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding)
            .graphicsLayer { alpha = 1f - 0.52f * selectionProgress() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ConversationPanelMetrics.RowMinHeight)
                .squircleSurface(
                    color = Color.Transparent,
                    cornerRadius = ConversationPanelMetrics.RowCornerRadius,
                )
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(
                    start = ConversationPanelMetrics.RowHorizontalPadding,
                    end = 6.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(ConversationPanelMetrics.ActiveDotSize)
                    .clip(CircleShape)
                    .background(colors.primary),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = ConversationPanelMetrics.RowVerticalPadding),
            ) {
                Text(
                    text = item.title,
                    style = MiuixTheme.textStyles.body1.copy(fontSize = 15.sp),
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.preview.isNotBlank()) {
                    Text(
                        text = item.preview,
                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClickLabel = dismissLabel,
                        onClick = onDismiss,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close),
                    contentDescription = dismissLabel,
                    modifier = Modifier.size(14.dp),
                    tint = colors.onSurfaceVariantActions,
                )
            }
        }
    }
}

@Composable
private fun ConversationSectionHeader(
    group: ConversationDrawerGroup,
    isFirstSection: Boolean,
    hasWorkbenchAbove: Boolean,
    collapsed: Boolean,
    collapsible: Boolean,
    onToggleCollapse: () -> Unit,
    onNewConversationInSection: (() -> Unit)?,
    /** 二级分组（分类 / 日期）：标题缩进一级、字号略小，与顶层容器区分开。 */
    nested: Boolean = false,
    /** 渲染在分组卡片内部：外层的水平留白与顶部间距由卡片统一负责。 */
    insideCard: Boolean = false,
    /** 折叠时给一个运行提示点：该分组里有会话正在跑。 */
    showActiveDot: Boolean = false,
) {
    val label = group.localizedLabel()
    // 卡片内渲染时上下留白必须相等，否则标题会贴在卡片上沿（截图里就是偏上）。
    val cardInnerPadding = ConversationPanelMetrics.GroupCardInnerTopPadding
    val topPadding = when {
        insideCard -> cardInnerPadding
        nested -> ConversationPanelMetrics.SectionBottomPadding
        isFirstSection && hasWorkbenchAbove -> ConversationPanelMetrics.FirstSectionTopPadding
        isFirstSection -> 8.dp
        else -> ConversationPanelMetrics.SectionTopPadding
    }
    val bottomPadding = if (insideCard) cardInnerPadding else ConversationPanelMetrics.SectionBottomPadding
    val horizontalInset = if (insideCard) {
        ConversationPanelMetrics.RowHorizontalPadding + (if (nested) 6.dp else 0.dp)
    } else {
        ConversationPanelMetrics.PaneHorizontalPadding +
            ConversationPanelMetrics.RowHorizontalPadding +
            (if (nested) 14.dp else 0.dp)
    }
    val titleColor = MiuixTheme.colorScheme.onBackgroundVariant
    val countText = if (group.totalCount > 0) "  " + group.totalCount else ""
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = horizontalInset,
                top = topPadding,
                end = horizontalInset,
                bottom = bottomPadding,
            )
            .then(
                if (collapsible) {
                    Modifier.clickable(role = Role.Button, onClick = onToggleCollapse)
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (collapsible) {
            Icon(
                imageVector = if (collapsed) rememberSymbolVector(MiuixIcons.Symbol.ChevronForward) else rememberSymbolVector(MiuixIcons.Symbol.ExpandList),
                contentDescription = if (collapsed) "展开" else "收起",
                modifier = Modifier.size(14.dp),
                tint = titleColor,
            )
        }
        Text(
            text = label + countText,
            // 与控制台入口 MiuixWorkbenchRow 标题完全同款。
            style = MiuixTheme.textStyles.body1.copy(fontSize = 15.sp),
            color = titleColor,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (collapsible) 2.dp else 0.dp)
                .semantics { heading() },
        )
        if (showActiveDot) {
            Box(
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(ConversationPanelMetrics.ActiveDotSize)
                    .clip(CircleShape)
                    .background(MiuixTheme.colorScheme.primary),
            )
        }
        if (onNewConversationInSection != null) {
            // 分类行右侧「+」：点一下在这个分类下开新会话并自动归属。
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onNewConversationInSection),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Add),
                    contentDescription = "在此分类下新建会话",
                    modifier = Modifier.size(18.dp),
                    tint = titleColor,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationHistoryRow(
    conversation: ConversationSummaryUi,
    selected: Boolean,
    miuixBackdrop: Backdrop?,
    /** 行自身左右留白；放在分组卡片里时由卡片负责，传 0.dp。 */
    horizontalPadding: Dp = ConversationPanelMetrics.PaneHorizontalPadding,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
    onCopyId: () -> Unit,
    onDelete: () -> Unit,
    onMoveToCategory: () -> Unit = {},
    onMoveToProject: (() -> Unit)? = null,
    onRemoveFromProject: (() -> Unit)? = null,
) {
    var showActionMenu by remember { mutableStateOf(false) }
    var rowBounds by remember { mutableStateOf(Rect.Zero) }
    var moreButtonBounds by remember { mutableStateOf(Rect.Zero) }
    var popupAnchorBounds by remember { mutableStateOf(Rect.Zero) }
    val hapticFeedback = LocalHapticFeedback.current
    val miuixColors = MiuixTheme.colorScheme
    val miuixDark = miuixColors.surface.luminance() < 0.5f
    val rowBackground = when {
        !selected -> Color.Transparent
        else -> Color.Transparent
    }
    val rowModifier = if (selected) {

        // 当前会话 / 多选选中的行：与底部「搜索对话」框同款高级玻璃材质。
        val glassRowShape = remember { GlassShape(ConversationPanelMetrics.RowCornerRadius) }
        val fallbackBg = GlassTopAppBarDefaults.buttonFill()
        Modifier.glassPanel(
            // 不能用侧栏自身的 miuixBackdrop：该 backdrop 正由侧栏容器捕获，
            // 列表行再采样它会形成自引用，RenderThread 递归爆栈（SIGSEGV）。
            // 传 null 走 fallback 静态玻璃外观（描边 + 半透明填充 + 阴影），稳定且仍有玻璃质感。
            backdrop = null,
            shape = glassRowShape,
            style = GlassDefaults.style(miuixDark),
            material = GlassTopAppBarDefaults.buttonMaterial(),
            stroke = GlassTopAppBarDefaults.buttonStroke(),
            shadow = GlassShadows.Regular,
            shading = false,
            fallback = Modifier
                .clip(RoundedCornerShape(ConversationPanelMetrics.RowCornerRadius))
                .background(fallbackBg),
        )
    
} else {

        Modifier.squircleSurface(
            color = Color.Transparent,
            cornerRadius = ConversationPanelMetrics.RowCornerRadius,
        )
    
}

    val titleColor = miuixColors.onSurface
    val summaryColor = miuixColors.onSurfaceVariantSummary
    val accentColor = miuixColors.primary
    val avatarBorderColor = if (miuixDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ConversationPanelMetrics.RowMinHeight)
                .onGloballyPositioned { rowBounds = it.boundsInWindow() }
                .then(rowModifier)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        popupAnchorBounds = rowBounds
                        showActionMenu = true
                    },
                )
                .padding(
                    start = ConversationPanelMetrics.RowHorizontalPadding,
                    end = if (selected) 8.dp else ConversationPanelMetrics.RowHorizontalPadding,
                    top = ConversationPanelMetrics.RowVerticalPadding,
                    bottom = ConversationPanelMetrics.RowVerticalPadding,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (conversation.characterName != null) {
                CharacterAvatar(
                    name = conversation.characterName,
                    avatarPath = conversation.characterAvatarPath,
                    size = ConversationPanelMetrics.CharacterAvatarSize,
                    shape = CircleShape,
                    borderWidth = 0.5.dp,
                    borderColor = avatarBorderColor,
                )
                Spacer(Modifier.width(ConversationPanelMetrics.CharacterAvatarGap))
            }

            Column(modifier = Modifier.weight(1f)) {
                val title = conversation.title.ifBlank { conversation.preview }
                Text(
                    text = title,
                    color = titleColor,
                    style = MiuixTheme.textStyles.body1.copy(fontSize = 15.sp),
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // 第二行信息簇：「角色名 · 日期 时间」与标题左端对齐。
                // 角色名与标题同名（尚未发起首轮对话的角色会话）时只显示时间。
                val metaName = conversation.characterName?.takeIf { it != title }
                val metaTime = if (conversation.updatedAtMillis > 0L) {
                    val locale = LocalConfiguration.current.locales[0]
                    val use24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
                    remember(conversation.updatedAtMillis, locale, use24Hour) {
                        "${ConversationTimeLabels.dayLabel(
                            timestampMillis = conversation.updatedAtMillis,
                            locale = locale,
                        )} ${ConversationTimeLabels.clockLabel(
                            timestampMillis = conversation.updatedAtMillis,
                            locale = locale,
                            use24HourClock = use24Hour,
                        )}"
                    }
                } else {
                    null
                }
                if (metaName != null || metaTime != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        if (metaName != null) {
                            Text(
                                text = metaName,
                                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                                color = summaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        if (metaTime != null) {
                            Text(
                                text = metaTime,
                                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.sp),
                                color = summaryColor.copy(alpha = 0.72f),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                conversation.runStatus?.let { status ->
                    Text(
                        text = status,
                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            if (conversation.isActiveRun) {
                Box(
                    modifier = Modifier
                        .padding(start = ConversationPanelMetrics.ActiveDotGap)
                        .size(ConversationPanelMetrics.ActiveDotSize)
                        .clip(CircleShape)
                        .background(accentColor),
                )
            } else if (conversation.isPinned) {
                Icon(
                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Pin),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .size(16.dp),
                    tint = summaryColor.copy(alpha = 0.72f),
                )
            }

            if (selected) {
                val moreLabel = stringResource(R.string.action_more)
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(28.dp)
                        .onGloballyPositioned { moreButtonBounds = it.boundsInWindow() }
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = moreLabel,
                        ) {
                            popupAnchorBounds = moreButtonBounds
                            showActionMenu = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.More),
                        contentDescription = moreLabel,
                        modifier = Modifier.size(20.dp),
                        tint = summaryColor,
                    )
                }
            }
        }

        // 将选中指示条放在左内边距留白区，普通与角色会话共用同一套选中反馈语言与左对齐节奏。
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 5.5.dp)
                    .width(2.5.dp)
                    .height(16.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
        }

        val pinText = stringResource(
            if (conversation.isPinned) {
                R.string.action_unpin_conversation
            } else {
                R.string.action_pin_conversation
            },
        )
        val renameText = stringResource(R.string.action_rename)
        val exportText = stringResource(R.string.action_export)
        val copyIdText = stringResource(R.string.action_copy_conversation_id)
        val deleteText = stringResource(R.string.action_delete)
        val overlayBackdrop = currentGlassOverlayBackdrop() ?: miuixBackdrop
        // called-side state bridge: keep latest show even if caller composition is recreated
        val currentShow by rememberUpdatedState(showActionMenu)
        EtaTopLayer {
            GlassDropdownPopup(
                show = currentShow,
                onDismissRequest = { showActionMenu = false },
                anchorBounds = popupAnchorBounds,
                backdrop = overlayBackdrop,
            ) {
                GlassPopupItem(
                    text = pinText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Pin),
                    onClick = {
                        showActionMenu = false
                        onTogglePin()
                    },
                )
                GlassPopupItem(
                    text = renameText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Edit),
                    onClick = {
                        showActionMenu = false
                        onRename()
                    },
                )
                if (onMoveToProject != null) {
                    GlassPopupItem(
                        text = "移到项目",
                        icon = rememberSymbolVector(MiuixIcons.Symbol.Import),
                        onClick = {
                            showActionMenu = false
                            onMoveToProject()
                        },
                    )
                }
                if (onRemoveFromProject != null) {
                    GlassPopupItem(
                        text = "从项目移除",
                        icon = rememberSymbolVector(MiuixIcons.Symbol.Import),
                        onClick = {
                            showActionMenu = false
                            onRemoveFromProject()
                        },
                    )
                }
                GlassPopupItem(
                    text = copyIdText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Copy),
                    onClick = {
                        showActionMenu = false
                        onCopyId()
                    },
                )
                GlassPopupItem(
                    text = exportText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Download),
                    onClick = {
                        showActionMenu = false
                        onExport()
                    },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(
                        horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
                        vertical = GlassPopupDefaults.DividerPaddingVertical,
                    ),
                    thickness = GlassPopupDefaults.DividerThickness,
                )
                GlassPopupItem(
                    text = deleteText,
                    icon = rememberSymbolVector(MiuixIcons.Symbol.Delete),
                    contentColor = MiuixTheme.colorScheme.error,
                    onClick = {
                        showActionMenu = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun EmptyConversations(isSearching: Boolean) {
    val dark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val primaryTextColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val badgeBg = conversationPaneCardColor()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = ConversationPanelMetrics.PaneHorizontalPadding + 12.dp,
                vertical = ConversationPanelMetrics.EmptyVerticalPadding,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .squircleSurface(color = badgeBg, cornerRadius = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            val secondaryTextColor = primaryTextColor.copy(alpha = primaryTextColor.alpha * 0.78f)
            if (isSearching) {
                Icon(
                    imageVector = ConversationPaneIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = secondaryTextColor,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0F172A)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_fg_feiniu),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(
                if (isSearching) R.string.conversation_no_results else R.string.conversation_empty,
            ),
            color = primaryTextColor,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        if (!isSearching) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.conversation_empty_hint),
                color = primaryTextColor.copy(alpha = primaryTextColor.alpha * 0.78f),
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 首次进入时默认收起的顶层容器：把分类与时间两棵树各收成一行。 */
private val DEFAULT_COLLAPSED_SECTIONS: Set<String> = setOf("category-bucket", "time-bucket")

private data class ConversationDrawerGroup(
    val section: ConversationDrawerSection,
    val items: List<ConversationSummaryUi>,
    /** 二级分组：目前只有「按时间分组」用它装 今天 / 昨天 / 周六 … */
    val children: List<ConversationDrawerGroup> = emptyList(),
) {
    /** 本级 + 所有子级的会话总数，用于标题右侧计数。 */
    val totalCount: Int
        get() = items.size + children.sumOf { it.totalCount }

    /** 本级或子级里有会话正在跑：折叠时标题上要显示一个运行提示点。 */
    val hasActiveRun: Boolean
        get() = items.any { it.isActiveRun } || children.any { it.hasActiveRun }
}

private sealed interface ConversationDrawerSection {
    data class Category(val id: String, val name: String) : ConversationDrawerSection
    data object Pinned : ConversationDrawerSection
    data object Today : ConversationDrawerSection
    data class Dated(val label: String) : ConversationDrawerSection
    /** 时间分段的父级容器：把 今天 / 昨天 / 周六 … 收成一行，避免侧栏被日期标题占满。 */
    data object TimeBucket : ConversationDrawerSection
    /** 分类的父级容器：把用户建的所有分类收成一行。 */
    data object CategoryBucket : ConversationDrawerSection
}

/** 对话框实色底：主题容器色合成到背景，不透明且跟随 Monet。 */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
private fun paneOpaqueDialogColor(): Color = opaqueThemedSurface()

private fun ConversationDrawerSection.key(): String = when (this) {
    is ConversationDrawerSection.Category -> "category-" + id
    ConversationDrawerSection.Pinned -> "pinned"
    ConversationDrawerSection.Today -> "today"
    is ConversationDrawerSection.Dated -> "dated-" + label
    ConversationDrawerSection.TimeBucket -> "time-bucket"
    ConversationDrawerSection.CategoryBucket -> "category-bucket"
}

@Composable
private fun ConversationDrawerGroup.localizedLabel(): String = when (val value = section) {
    is ConversationDrawerSection.Category -> value.name
    ConversationDrawerSection.Pinned -> stringResource(R.string.conversation_section_pinned)
    ConversationDrawerSection.Today -> stringResource(R.string.conversation_section_today)
    is ConversationDrawerSection.Dated -> value.label
    ConversationDrawerSection.TimeBucket -> stringResource(R.string.conversation_section_time_bucket)
    ConversationDrawerSection.CategoryBucket -> stringResource(R.string.conversation_section_category_bucket)
}

/**
 * 侧栏分组：
 * 1. 置顶永远最前，不归入任何分类；
 * 2. 之后按分类顺序（sortOrder）逐个列出，**分类里没有会话就不占位**；
 * 3. 最后是未分类（或被删分类遗留）的会话，按「今天 → 更早」分段。
 *
 * [includeEmptyCategories] 只作为调试开关，正式界面传 false。
 */
private fun List<ConversationSummaryUi>.groupForDrawer(
    categories: List<ConversationCategoryUi> = emptyList(),
    includeEmptyCategories: Boolean = false,
): List<ConversationDrawerGroup> {
    val knownIds = categories.mapTo(mutableSetOf()) { it.id }
    val pinned = filter { it.isPinned }
    val groups = mutableListOf<ConversationDrawerGroup>()

    // 顶层只保留两块：置顶 + 「按分类」+「按时间」。
    // 侧栏原本把每个日期（今天 / 昨天 / 周六 / 11月22日 …）都摊成一级标题，
    // 分类也各自占一行，条目一多就把列表撑满。收成两个可折叠容器后，
    // 默认收起，点开才看到里面的分类 / 日期。
    if (isEmpty()) return emptyList()
    if (pinned.isNotEmpty()) {
        groups += ConversationDrawerGroup(ConversationDrawerSection.Pinned, pinned)
    }

    val rest = filterNot { it.isPinned }
    val categorized = rest.filter { conversation -> conversation.categoryId?.let { it in knownIds } == true }
    val uncategorized = rest.filter { conversation -> conversation.categoryId?.let { it in knownIds } != true }

    if (categories.isNotEmpty()) {
        val byCategory = categorized.groupBy { it.categoryId }
        // 分类里挂着会话、但这些会话全被置顶时，分类本身仍要占位：
        // 否则「置顶」一多，整个「按名称分组」容器会凭空消失。
        val occupiedCategoryIds = filter { conversation ->
            conversation.categoryId?.let { it in knownIds } == true
        }.mapNotNullTo(mutableSetOf()) { it.categoryId }
        val categoryChildren = categories
            .sortedWith(compareBy({ it.sortOrder }, { it.name }))
            .mapNotNull { category ->
                val items = byCategory[category.id].orEmpty()
                if (items.isEmpty() && category.id !in occupiedCategoryIds && !includeEmptyCategories) {
                    null
                } else {
                    ConversationDrawerGroup(
                        section = ConversationDrawerSection.Category(category.id, category.name),
                        items = items,
                    )
                }
            }
        if (categoryChildren.isNotEmpty()) {
            groups += ConversationDrawerGroup(
                section = ConversationDrawerSection.CategoryBucket,
                items = emptyList(),
                children = categoryChildren,
            )
        }
    }

    if (uncategorized.isNotEmpty()) {
        val timeChildren = mutableListOf<ConversationDrawerGroup>()
        appendTimeSections(uncategorized, timeChildren)
        if (timeChildren.isNotEmpty()) {
            groups += ConversationDrawerGroup(
                section = ConversationDrawerSection.TimeBucket,
                items = emptyList(),
                children = timeChildren,
            )
        }
    }

    return groups
}

/**
 * 把一个分组（含其子分组）的会话行追加到 LazyColumn。
 *
 * 子分组的折叠状态与父级共用同一份 [collapsedSections] 语义：
 * 父级收起时调用方已提前 return，这里只处理父级展开后的内容。
 */
/**
 * 会话区：每个分组的标题行各自一块背景（顶层容器与其下每个分类 / 日期），
 * 展开后的会话行保持原样——不额外套背景，选中态仍是原来的玻璃框。
 */
private fun LazyListScope.appendConversationRows(
    group: ConversationDrawerGroup,
    isFirstSection: Boolean,
    hasWorkbenchAbove: Boolean,
    containerColor: Color,
    selecting: Boolean,
    selectedConversationIds: MutableMap<String, Boolean>,
    selectedConversationId: String?,
    collapsedSections: Set<String>,
    onToggleSection: (String) -> Unit,
    onNewConversationInCategory: (String) -> Unit,
    miuixBackdrop: Backdrop?,
    onConversationSelected: (String) -> Unit,
    onConversationTogglePin: (ConversationSummaryUi) -> Unit,
    onConversationRename: (ConversationSummaryUi) -> Unit,
    onConversationExport: (ConversationSummaryUi) -> Unit,
    onConversationCopyId: (ConversationSummaryUi) -> Unit = {},
    onConversationDelete: (ConversationSummaryUi) -> Unit,
    onConversationMoveToProject: (ConversationSummaryUi) -> Unit = {},
) {
    appendGroupRows(
        group = group,
        nested = false,
        isFirstSection = isFirstSection,
        hasWorkbenchAbove = hasWorkbenchAbove,
        containerColor = containerColor,
        selecting = selecting,
        selectedConversationIds = selectedConversationIds,
        selectedConversationId = selectedConversationId,
        collapsedSections = collapsedSections,
        onToggleSection = onToggleSection,
        onNewConversationInCategory = onNewConversationInCategory,
        miuixBackdrop = miuixBackdrop,
        onConversationSelected = onConversationSelected,
        onConversationTogglePin = onConversationTogglePin,
        onConversationRename = onConversationRename,
        onConversationExport = onConversationExport,
        onConversationCopyId = onConversationCopyId,
        onConversationDelete = onConversationDelete,
        onConversationMoveToProject = onConversationMoveToProject,
    )
}

private fun LazyListScope.appendGroupRows(
    group: ConversationDrawerGroup,
    nested: Boolean,
    containerColor: Color,
    selecting: Boolean,
    selectedConversationIds: MutableMap<String, Boolean>,
    selectedConversationId: String?,
    collapsedSections: Set<String>,
    onToggleSection: (String) -> Unit,
    onNewConversationInCategory: (String) -> Unit,
    miuixBackdrop: Backdrop?,
    onConversationSelected: (String) -> Unit,
    onConversationTogglePin: (ConversationSummaryUi) -> Unit,
    onConversationRename: (ConversationSummaryUi) -> Unit,
    onConversationExport: (ConversationSummaryUi) -> Unit,
    onConversationCopyId: (ConversationSummaryUi) -> Unit = {},
    onConversationDelete: (ConversationSummaryUi) -> Unit,
    onConversationMoveToProject: (ConversationSummaryUi) -> Unit = {},
    isFirstSection: Boolean = false,
    hasWorkbenchAbove: Boolean = false,
) {
    val sectionKey = group.section.key()
    val collapsed = sectionKey in collapsedSections
    val categoryId = (group.section as? ConversationDrawerSection.Category)?.id

    item(key = "header-" + sectionKey) {
        ConversationSectionCard(
            group = group,
            nested = nested,
            isFirstSection = isFirstSection,
            hasWorkbenchAbove = hasWorkbenchAbove,
            containerColor = containerColor,
            collapsed = collapsed,
            onToggleCollapse = { onToggleSection(sectionKey) },
            onNewConversationInSection = if (categoryId != null) {
                { onNewConversationInCategory(categoryId) }
            } else {
                null
            },
        )
    }
    if (collapsed) return

    items(
        items = group.items,
        key = { it.id },
    ) { conversation ->
        ConversationHistoryRow(
            conversation = conversation,
            selected = if (selecting) {
                selectedConversationIds[conversation.id] == true
            } else {
                conversation.id == selectedConversationId
            },
            miuixBackdrop = miuixBackdrop,
            onClick = {
                if (selecting) {
                    if (selectedConversationIds[conversation.id] == true) {
                        selectedConversationIds.remove(conversation.id)
                    } else {
                        selectedConversationIds[conversation.id] = true
                    }
                } else {
                    onConversationSelected(conversation.id)
                }
            },
            onTogglePin = { onConversationTogglePin(conversation) },
            onRename = { onConversationRename(conversation) },
            onExport = { onConversationExport(conversation) },
            onCopyId = { onConversationCopyId(conversation) },
            onDelete = { onConversationDelete(conversation) },
            onMoveToProject = { onConversationMoveToProject(conversation) },
        )
    }

    group.children.forEach { child ->
        appendGroupRows(
            group = child,
            nested = true,
            containerColor = containerColor,
            selecting = selecting,
            selectedConversationIds = selectedConversationIds,
            selectedConversationId = selectedConversationId,
            collapsedSections = collapsedSections,
            onToggleSection = onToggleSection,
            onNewConversationInCategory = onNewConversationInCategory,
            miuixBackdrop = miuixBackdrop,
            onConversationSelected = onConversationSelected,
            onConversationTogglePin = onConversationTogglePin,
            onConversationRename = onConversationRename,
            onConversationExport = onConversationExport,
            onConversationCopyId = onConversationCopyId,
            onConversationDelete = onConversationDelete,
            onConversationMoveToProject = onConversationMoveToProject,
        )
    }
}

/** 分组标题行：自带一块圆角背景，二级分组叠在顶层下方并缩进、用混合色分层。 */
@Composable
private fun ConversationSectionCard(
    group: ConversationDrawerGroup,
    nested: Boolean,
    containerColor: Color,
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
    onNewConversationInSection: (() -> Unit)?,
    isFirstSection: Boolean = false,
    hasWorkbenchAbove: Boolean = false,
) {
    val shape = remember { RoundedCornerShape(ConversationPanelMetrics.GroupCardCornerRadius) }
    val baseCardColor = conversationPaneCardColor()
    val cardColor = if (nested) lerp(baseCardColor, containerColor, 0.55f) else baseCardColor

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ConversationPanelMetrics.PaneHorizontalPadding +
                    (if (nested) ConversationPanelMetrics.GroupCardNestedIndent else 0.dp),
                end = ConversationPanelMetrics.PaneHorizontalPadding,
                top = when {
                    nested -> 6.dp
                    isFirstSection && hasWorkbenchAbove -> ConversationPanelMetrics.FirstSectionTopPadding
                    isFirstSection -> 8.dp
                    else -> ConversationPanelMetrics.GroupCardGap
                },
                // 展开后标题卡片与会话行之间留出呼吸感，收起时不占位。
                bottom = if (collapsed) 0.dp else ConversationPanelMetrics.GroupCardToRowGap,
            )
            .clip(shape)
            .background(cardColor, shape),
    ) {
        ConversationSectionHeader(
            group = group,
            isFirstSection = isFirstSection,
            hasWorkbenchAbove = hasWorkbenchAbove,
            collapsed = collapsed,
            collapsible = true,
            nested = nested,
            insideCard = true,
            onToggleCollapse = onToggleCollapse,
            onNewConversationInSection = onNewConversationInSection,
            showActiveDot = collapsed && group.hasActiveRun,
        )
    }
}

/** 未分类会话按「今天 → 更早」追加，相邻同段合并。 */
private fun appendTimeSections(
    conversations: List<ConversationSummaryUi>,
    groups: MutableList<ConversationDrawerGroup>,
) {
    for (conversation in conversations) {
        val section = conversation.drawerSection()
        val last = groups.lastOrNull()
        if (last?.section == section) {
            groups[groups.lastIndex] = last.copy(items = last.items + conversation)
        } else {
            groups += ConversationDrawerGroup(section = section, items = listOf(conversation))
        }
    }
}

private fun ConversationSummaryUi.drawerSection(): ConversationDrawerSection = when {
    isPinned -> ConversationDrawerSection.Pinned
    isUpdatedToday(updatedAtMillis) -> ConversationDrawerSection.Today
    else -> ConversationDrawerSection.Dated(timeLabel)
}

private fun isUpdatedToday(timestampMillis: Long): Boolean {
    if (timestampMillis <= 0L) return true
    val now = java.util.Calendar.getInstance()
    val target = java.util.Calendar.getInstance().apply { timeInMillis = timestampMillis }
    return now.get(java.util.Calendar.ERA) == target.get(java.util.Calendar.ERA) &&
        now.get(java.util.Calendar.YEAR) == target.get(java.util.Calendar.YEAR) &&
        now.get(java.util.Calendar.DAY_OF_YEAR) == target.get(java.util.Calendar.DAY_OF_YEAR)
}

/** 控制台编辑器的翻页键：轻量文字键，禁用时压暗。 */
@Composable
private fun ConsolePagerStep(text: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = if (enabled) colors.primary else colors.onSurfaceVariantSummary.copy(alpha = 0.4f),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** 侧栏「项目」分组标题行：折叠 + 计数 + 新建项目。 */
@Composable
private fun PaneProjectsHeaderRow(
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onCreateProject: () -> Unit,
) {
    val titleColor = MiuixTheme.colorScheme.onBackgroundVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ConversationPanelMetrics.PaneHorizontalPadding + ConversationPanelMetrics.RowHorizontalPadding,
                end = ConversationPanelMetrics.PaneHorizontalPadding + ConversationPanelMetrics.RowHorizontalPadding,
                top = ConversationPanelMetrics.SectionTopPadding,
                bottom = ConversationPanelMetrics.SectionBottomPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = onToggleExpand),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (expanded) rememberSymbolVector(MiuixIcons.Symbol.ExpandList) else rememberSymbolVector(MiuixIcons.Symbol.ChevronForward),
                contentDescription = if (expanded) "收起" else "展开",
                modifier = Modifier.size(14.dp),
                tint = titleColor,
            )
            Text(
                text = stringResource(R.string.project_section_title),
                style = MiuixTheme.textStyles.body1.copy(fontSize = 15.sp),
                color = titleColor,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onCreateProject),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = rememberSymbolVector(MiuixIcons.Symbol.Add),
                contentDescription = stringResource(R.string.project_create),
                modifier = Modifier.size(18.dp),
                tint = titleColor,
            )
        }
    }
}

@Composable
private fun PaneProjectsEmptyRow(onClick: () -> Unit) {
    val titleColor = MiuixTheme.colorScheme.onBackgroundVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding)
            .clip(RoundedCornerShape(ConversationPanelMetrics.GroupCardCornerRadius))
            .background(conversationPaneCardColor())
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = rememberSymbolVector(MiuixIcons.Symbol.Add),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = titleColor,
        )
        Text(
            text = stringResource(R.string.project_create),
            style = MiuixTheme.textStyles.body2,
            color = titleColor,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** 单个项目行：展开箭头、名称、工作目录摘要；右侧 ＋ 与菜单（编辑/删除）。 */
@Composable
private fun PaneProjectRow(
    project: ProjectSummaryUi,
    expanded: Boolean,
    active: Boolean,
    onToggleExpand: () -> Unit,
    onNewConversation: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
    /** 折叠时该显示运行提示点：项目里有会话在跑。 */
    showActiveDot: Boolean = false,
) {
    val titleColor = MiuixTheme.colorScheme.onBackground
    val subColor = MiuixTheme.colorScheme.onBackgroundVariant
    var showMenu by remember { mutableStateOf(false) }
    var moreButtonBounds by remember { mutableStateOf(Rect.Zero) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ConversationPanelMetrics.PaneHorizontalPadding)
                .clip(RoundedCornerShape(ConversationPanelMetrics.GroupCardCornerRadius))
                .background(conversationPaneCardColor())
                .padding(start = 6.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (expanded) rememberSymbolVector(MiuixIcons.Symbol.ExpandList) else rememberSymbolVector(MiuixIcons.Symbol.ChevronForward),
                contentDescription = if (expanded) "收起" else "展开",
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onToggleExpand)
                    .padding(4.dp),
                tint = subColor,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button, onClick = onToggleExpand)
                    .padding(start = 4.dp),
            ) {
                Text(
                    text = project.name,
                    style = MiuixTheme.textStyles.body1.copy(fontSize = 14.sp),
                    color = if (active) MiuixTheme.colorScheme.primary else titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (project.conversationCount > 0) add("${project.conversationCount} 个会话")
                    project.workingDirLabel?.takeIf { it.isNotBlank() }?.let(::add)
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 11.sp),
                        color = subColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (showActiveDot) {
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(ConversationPanelMetrics.ActiveDotSize)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.primary),
                )
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onNewConversation),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Add),
                    contentDescription = stringResource(R.string.project_new_chat_desc, project.name),
                    modifier = Modifier.size(17.dp),
                    tint = subColor,
                )
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .onGloballyPositioned { moreButtonBounds = it.boundsInWindow() }
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = { showMenu = true }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.More),
                    contentDescription = stringResource(R.string.project_edit),
                    modifier = Modifier.size(17.dp),
                    tint = subColor,
                )
            }
        }
        if (showMenu) {
            // called-side state bridge: keep latest show even if caller composition is recreated
            val currentShow by rememberUpdatedState(showMenu)
            EtaTopLayer {
                GlassDropdownPopup(
                    show = currentShow,
                    onDismissRequest = { showMenu = false },
                    // 锚定到「…」按钮本身；Rect.Zero 会让弹窗贴在屏幕左上角。
                    anchorBounds = moreButtonBounds,
                    backdrop = currentGlassOverlayBackdrop(),
                ) {
                    if (canMoveUp) {
                        GlassPopupItem(
                            text = stringResource(R.string.project_move_up),
                            icon = rememberSymbolVector(MiuixIcons.Symbol.Edit),
                            onClick = {
                                showMenu = false
                                onMoveUp()
                            },
                        )
                    }
                    if (canMoveDown) {
                        GlassPopupItem(
                            text = stringResource(R.string.project_move_down),
                            icon = rememberSymbolVector(MiuixIcons.Symbol.Edit),
                            onClick = {
                                showMenu = false
                                onMoveDown()
                            },
                        )
                    }
                    GlassPopupItem(
                        text = stringResource(R.string.project_edit),
                        icon = rememberSymbolVector(MiuixIcons.Symbol.Edit),
                        onClick = {
                            showMenu = false
                            onEdit()
                        },
                    )
                    GlassPopupItem(
                        text = stringResource(R.string.project_delete),
                        icon = rememberSymbolVector(MiuixIcons.Symbol.Delete),
                        contentColor = MiuixTheme.colorScheme.error,
                        onClick = {
                            showMenu = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PaneProjectEmptyChatsRow(onClick: () -> Unit) {
    val emptySummaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Text(
        text = stringResource(R.string.project_empty_chats),
        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
        color = emptySummaryColor.copy(alpha = emptySummaryColor.alpha * 0.75f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ConversationPanelMetrics.PaneHorizontalPadding + ConversationPanelMetrics.RowHorizontalPadding + 26.dp,
                end = ConversationPanelMetrics.PaneHorizontalPadding + ConversationPanelMetrics.RowHorizontalPadding,
            )
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
    )
}
