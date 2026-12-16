package io.github.mangi.eta.ui.screens.browser

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.net.toUri
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.AgentBrowserSession
import io.github.mangi.eta.agent.browser.BrowserHistoryEntry
import io.github.mangi.eta.agent.browser.BrowserHistoryStore
import io.github.mangi.eta.agent.browser.BrowserBookmark
import io.github.mangi.eta.agent.browser.BrowserBookmarkStore
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.coui.CouiConfirmDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 挂载会话原有的 WebView，页面自身持有地址栏及系统栏 Insets。 */
@Composable
internal fun AgentBrowserScreen(
    session: AgentBrowserSession,
    onBack: () -> Unit,
    initialUrl: String? = null,
    initialDesktopMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val noExternalAppMessage = stringResource(R.string.browser_no_external_app)
    val snapshot by session.snapshots.collectAsState()
    val tabs by session.tabs.collectAsState()
    val address = remember(session) { TextFieldState() }
    var addressFocused by remember(session) { mutableStateOf(false) }
    var actionPending by remember(session) { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var initialUrlDispatched by remember(session, initialUrl) { mutableStateOf(false) }
    var shortcuts by remember { mutableStateOf(BrowserShortcutStore.load(context)) }
    var showAddShortcut by remember { mutableStateOf(false) }
    var searchEngine by remember { mutableStateOf(BrowserSearchEngineStore.defaultEngine) }
    var showSearchEngineDialog by remember { mutableStateOf(false) }
    var externalBrowsers by remember { mutableStateOf<List<ExternalBrowserEntry>>(emptyList()) }
    var showExternalChooser by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var historyEntries by remember { mutableStateOf<List<BrowserHistoryEntry>>(emptyList()) }
    var bookmarks by remember { mutableStateOf<List<BrowserBookmark>>(emptyList()) }
    var showBookmarks by remember { mutableStateOf(false) }

    LaunchedEffect(context) {
        searchEngine = BrowserSearchEngineStore.load(context)
    }

    LaunchedEffect(session, initialUrl, initialDesktopMode) {
        val target = initialUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (target != null && !initialUrlDispatched) {
            initialUrlDispatched = true
            try {
                withContext(Dispatchers.IO) {
                    session.navigateFromUser(
                        context = context.applicationContext,
                        url = target,
                        desktopMode = initialDesktopMode,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.warn("Browser initial URL navigation failed: type=${failure.safeLogType()}")
            }
        }
    }

    // 打开浏览器页时若一个标签都没有，先建一个空白标签，标签栏不至于空着
    LaunchedEffect(session) {
        if (session.tabs.value.isEmpty()) {
            runCatching { withContext(Dispatchers.IO) { session.newTabFromUser() } }
        }
    }

    // 编辑期间不覆盖用户输入；非编辑态仅显示域名，进入编辑时还原完整地址。
    LaunchedEffect(address, addressFocused) {
        if (addressFocused) {
            address.setTextAndSelectAll(snapshot.displayUrl)
        }
    }
    LaunchedEffect(address, snapshot.displayUrl, snapshot.host, addressFocused) {
        if (!addressFocused) address.setTextAndPlaceCursorAtEnd(snapshot.host.ifBlank { snapshot.displayUrl })
    }
    LaunchedEffect(addressFocused) {
        if (addressFocused) historyEntries = BrowserHistoryStore.load(context)
    }
    LaunchedEffect(snapshot.error) {
        snapshot.error?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    fun launchBrowserAction(action: () -> Unit) {
        if (actionPending) return
        actionPending = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.warn("Browser user action failed: type=${failure.safeLogType()}")
                Toast.makeText(context, R.string.browser_user_action_failed, Toast.LENGTH_SHORT).show()
            } finally {
                actionPending = false
            }
        }
    }

    fun navigate() {
        val input = address.text.toString().trim()
        val target = if (input.isNotBlank() && input == snapshot.displayUrl) {
            snapshot.url
        } else {
            resolveBrowserAddress(input, searchEngine) ?: return
        }
        if (target.isBlank() || actionPending) return
        focusManager.clearFocus()
        keyboard?.hide()
        // 地址栏里搜索（非 URL/域名）时在新标签打开，不覆盖当前页；当前没有页面则直接在当前空白标签打开
        val searchInNewTab = isSearchQuery(input) && snapshot.url.isNotBlank()
        launchBrowserAction {
            if (searchInNewTab) session.newTabFromUser()
            session.navigateFromUser(context.applicationContext, target)
        }
    }

    val pageContent: @Composable (Modifier) -> Unit = { bodyModifier ->
        Column(
            modifier = bodyModifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .imePadding()
                .navigationBarsPadding(),
        ) {
            BrowserAddressBar(
                snapshot = snapshot,
                address = address,
                focused = addressFocused,
                onFocusChange = { addressFocused = it },
                actionPending = actionPending,
                onExit = onBack,
                onGo = ::navigate,
                onBack = { launchBrowserAction { session.goBackFromUser() } },
                onForward = { launchBrowserAction { session.goForwardFromUser() } },
                onRefreshOrStop = {
                    if (snapshot.isLoading) {
                        session.stopFromUser()
                    } else {
                        launchBrowserAction { session.reloadFromUser() }
                    }
                },
                onToggleDesktopMode = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    launchBrowserAction {
                        session.setDesktopModeFromUser(context.applicationContext, !snapshot.isDesktopMode)
                    }
                },
                onOpenExternal = {
                    if (snapshot.url.startsWith("http://") || snapshot.url.startsWith("https://")) {
                        val saved = BrowserExternalBrowserStore.load(context)
                        if (saved == null || !launchExternalBrowser(context, saved, snapshot.url)) {
                            if (saved != null) BrowserExternalBrowserStore.clear(context)
                            externalBrowsers = queryExternalBrowsers(context)
                            if (externalBrowsers.isEmpty()) {
                                Toast.makeText(context, noExternalAppMessage, Toast.LENGTH_SHORT).show()
                            } else {
                                showExternalChooser = true
                            }
                        }
                    }
                },
                onClosePage = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    launchBrowserAction { session.resetFromUser() }
                },
                onClearData = { showClearDataDialog = true },
                onOpenSearchEngineSettings = { showSearchEngineDialog = true },
                onOpenHistory = {
                    historyEntries = BrowserHistoryStore.load(context)
                    showHistory = true
                },
                onAddBookmark = {
                    val url = snapshot.url
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        val added = BrowserBookmarkStore.add(context, url, snapshot.title)
                        bookmarks = BrowserBookmarkStore.load(context)
                        Toast.makeText(
                            context,
                            if (added) "已收藏" else "已经收藏过了",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onOpenBookmarks = {
                    bookmarks = BrowserBookmarkStore.load(context)
                    showBookmarks = true
                },
            )
            if (addressFocused) {
                val query = address.text.toString().trim()
                if (query.isNotEmpty()) {
                    val matches = remember(query, shortcuts, historyEntries) {
                        buildAddressSuggestions(query, shortcuts, historyEntries)
                    }
                    if (matches.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MiuixTheme.colorScheme.surface),
                        ) {
                            matches.forEach { (title, url) ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            focusManager.clearFocus()
                                            keyboard?.hide()
                                            addressFocused = false
                                            launchBrowserAction {
                                                session.navigateFromUser(context.applicationContext, url)
                                            }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = title,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = url,
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // 没有标签时也显示（只剩 + 号），否则空白首页根本找不到新建标签的入口
            BrowserTabStrip(
                tabs = tabs,
                onSelect = { index -> launchBrowserAction { session.switchTabFromUser(index) } },
                onClose = { index -> launchBrowserAction { session.closeTabFromUser(index) } },
                onNew = { launchBrowserAction { session.newTabFromUser() } },
            )
            // WebView 始终挂载（不再随主页切换卸载/重挂），否则首次导航落在离屏 WebView 上，
            // 挂回容器后画面不刷新，表现为「必须手动刷新一次才显示」。
            val showHomepage = snapshot.url.isBlank() && snapshot.displayUrl.isBlank() && !snapshot.isLoading
            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                BrowserWebViewHost(session = session, modifier = Modifier.fillMaxSize())
                if (showHomepage) {
                    BrowserHomepage(
                        shortcuts = shortcuts,
                        onOpen = { shortcut ->
                            focusManager.clearFocus()
                            keyboard?.hide()
                            launchBrowserAction { session.navigateFromUser(context.applicationContext, shortcut.url) }
                        },
                        onAdd = { showAddShortcut = true },
                        onDelete = { shortcut ->
                            shortcuts = shortcuts.filterNot { it.id == shortcut.id }
                            BrowserShortcutStore.save(context, shortcuts)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    val onConfirmClear: () -> Unit = {
        showClearDataDialog = false
        launchBrowserAction { BrowserSessionRegistry.clearSharedBrowsingData(context.applicationContext) }
    }

    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> {
            pageContent(modifier)
            CouiConfirmDialog(
                visible = showClearDataDialog,
                title = stringResource(R.string.browser_clear_shared_data),
                message = stringResource(R.string.browser_clear_shared_data_message),
                confirmText = stringResource(R.string.browser_clear_shared_data),
                confirmEnabled = !actionPending,
                destructive = true,
                onConfirm = onConfirmClear,
                onDismissRequest = { showClearDataDialog = false },
            )
        }
        AppearanceUiStyle.MIUIX -> {
            pageContent(modifier)
            GlassDialog(
                show = showClearDataDialog,
                backdrop = currentGlassOverlayBackdrop(),
                title = stringResource(R.string.browser_clear_shared_data),
                summary = stringResource(R.string.browser_clear_shared_data_message),
                onDismissRequest = { showClearDataDialog = false },
            ) {
                MiuixDialogActions(
                    confirmText = stringResource(R.string.browser_clear_shared_data),
                    confirmEnabled = !actionPending,
                    destructive = true,
                    onCancel = { showClearDataDialog = false },
                    onConfirm = onConfirmClear,
                )
            }
        }
    }

    BrowserShortcutAddDialog(
        show = showAddShortcut,
        onDismiss = { showAddShortcut = false },
        onConfirm = { title, url ->
            val item = BrowserShortcut(
                id = "sc-" + java.util.UUID.randomUUID(),
                title = title,
                url = url,
            )
            shortcuts = shortcuts + item
            BrowserShortcutStore.save(context, shortcuts)
            showAddShortcut = false
        },
    )

    BrowserSearchEngineDialog(
        show = showSearchEngineDialog,
        current = searchEngine,
        onDismiss = { showSearchEngineDialog = false },
        onConfirm = { engine ->
            searchEngine = engine
            BrowserSearchEngineStore.save(context, engine)
            showSearchEngineDialog = false
        },
    )

    if (showExternalChooser) {
        BrowserExternalDialog(
            browsers = externalBrowsers,
            defaultEntry = BrowserExternalBrowserStore.load(context),
            onDismiss = { showExternalChooser = false },
            onPick = { entry, always ->
                showExternalChooser = false
                if (always) BrowserExternalBrowserStore.save(context, entry)
                if (!launchExternalBrowser(context, entry, snapshot.url)) {
                    Toast.makeText(context, noExternalAppMessage, Toast.LENGTH_SHORT).show()
                }
            },
            onClearDefault = { BrowserExternalBrowserStore.clear(context) },
        )
    }


    if (showHistory) {
        BrowserHistoryDialog(
            entries = historyEntries,
            onDismiss = { showHistory = false },
            onPick = { entry ->
                showHistory = false
                focusManager.clearFocus()
                keyboard?.hide()
                launchBrowserAction { session.navigateFromUser(context.applicationContext, entry.url) }
            },
            onClear = {
                BrowserHistoryStore.clear(context)
                historyEntries = emptyList()
            },
        )
    }


    if (showBookmarks) {
        BrowserBookmarksDialog(
            bookmarks = bookmarks,
            onDismiss = { showBookmarks = false },
            onPick = { bookmark ->
                showBookmarks = false
                focusManager.clearFocus()
                keyboard?.hide()
                launchBrowserAction { session.navigateFromUser(context.applicationContext, bookmark.url) }
            },
            onDelete = { bookmark ->
                BrowserBookmarkStore.remove(context, bookmark.id)
                bookmarks = BrowserBookmarkStore.load(context)
            },
        )
    }

}

/** 地址栏联想：历史 + 快捷方式按标题或 URL 包含匹配，最多 6 条。 */
private fun buildAddressSuggestions(
    query: String,
    shortcuts: List<BrowserShortcut>,
    history: List<BrowserHistoryEntry>,
): List<Pair<String, String>> {
    val q = query.lowercase()
    return (history.map { it.title to it.url } + shortcuts.map { it.title to it.url })
        .distinctBy { it.second }
        .filter { it.first.lowercase().contains(q) || it.second.lowercase().contains(q) }
        .take(6)
}
