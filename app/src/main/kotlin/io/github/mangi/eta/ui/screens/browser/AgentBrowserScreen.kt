package io.github.mangi.eta.ui.screens.browser

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleSurface
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.key
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import io.github.mangi.eta.agent.browser.BrowserBookmark
import io.github.mangi.eta.agent.browser.BrowserBookmarkStore
import io.github.mangi.eta.agent.browser.BrowserHistoryEntry
import io.github.mangi.eta.agent.browser.BrowserHistoryStore
import io.github.mangi.eta.agent.browser.BrowserViewportMode
import io.github.mangi.eta.ui.components.browser.BrowserPendingDialogBanner
import io.github.mangi.eta.ui.components.browser.BrowserStageActionPill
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import androidx.core.net.toUri
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.AgentBrowserSession
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 浏览器入口：维护标签栏并在活动标签的会话之间切换。 */
@Composable
internal fun AgentBrowserScreen(
    initialSessionKey: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeKey = BrowserTabStore.activeKey ?: initialSessionKey
    val session = remember(activeKey) { BrowserSessionRegistry.get(activeKey) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        BrowserTabStripBar(
            activeKey = activeKey,
            onSelect = { BrowserTabStore.select(it) },
            onClose = { BrowserTabStore.close(it) },
            onNewTab = { BrowserTabStore.newTab() },
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            key(activeKey) {
                AgentBrowserTabContent(
                    session = session,
                    onBack = onBack,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun BrowserTabStripBar(
    activeKey: String,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNewTab: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tabs = BrowserTabStore.keys()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .background(colors.surfaceContainer)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tabKey ->
                key(tabKey) {
                    BrowserTabPill(
                        tabKey = tabKey,
                        selected = tabKey == activeKey,
                        onSelect = { onSelect(tabKey) },
                        onClose = { onClose(tabKey) },
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onNewTab),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "+",
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun BrowserTabPill(
    tabKey: String,
    selected: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val session = remember(tabKey) { BrowserSessionRegistry.get(tabKey) }
    val snap by session.snapshots.collectAsStateWithLifecycle()
    val label = snap.title.ifBlank { snap.host.ifBlank { stringResource(R.string.browser_tab_new) } }
    Row(
        modifier = Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.primaryContainer else colors.surfaceContainerHigh)
            .clickable(onClick = onSelect)
            .padding(start = 8.dp, end = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 96.dp),
        )
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "×",
                style = MiuixTheme.textStyles.footnote2,
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariantSummary,
            )
        }
    }
}

/** 挂载会话原有的 WebView，页面自身持有地址栏及系统栏 Insets。 */
@Composable
private fun AgentBrowserTabContent(
    session: AgentBrowserSession,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val noExternalAppMessage = stringResource(R.string.browser_no_external_app)
    val snapshot by session.snapshots.collectAsStateWithLifecycle()
    val address = remember(session) { TextFieldState() }
    var addressFocused by remember(session) { mutableStateOf(false) }
    var actionPending by remember(session) { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var showQrCode by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showSearchEngineDialog by remember { mutableStateOf(false) }
    var searchEngine by remember { mutableStateOf(BrowserSearchEngineStore.load(context)) }
    var bookmarks by remember { mutableStateOf(emptyList<BrowserBookmark>()) }
    var historyEntries by remember { mutableStateOf(emptyList<BrowserHistoryEntry>()) }
    var findVisible by remember(session) { mutableStateOf(false) }
    var findQuery by remember(session) { mutableStateOf("") }
    var findTotal by remember(session) { mutableStateOf(0) }
    var findActive by remember(session) { mutableStateOf(0) }

    LaunchedEffect(findVisible, findQuery) {
        if (findVisible) {
            session.findInPageFromUser(findQuery) { active, total ->
                findActive = active
                findTotal = total
            }
        }
    }
    DisposableEffect(session) {
        onDispose { session.clearFindInPageFromUser() }
    }
    LaunchedEffect(session) {
        val saved = BrowserViewportPreference.load(context)
        if (saved != null && saved != snapshot.viewportMode) {
            withContext(Dispatchers.IO) {
                runCatching { session.setViewportModeFromUser(context.applicationContext, saved) }
            }
        }
    }
    LaunchedEffect(snapshot.hasCommittedPage, snapshot.url, snapshot.title) {
        if (snapshot.hasCommittedPage && (snapshot.url.startsWith("http://") || snapshot.url.startsWith("https://"))) {
            BrowserHistoryStore.record(context, snapshot.url, snapshot.title)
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
        launchBrowserAction { session.navigateFromUser(context.applicationContext, target) }
    }

    fun openUrl(url: String) {
        if (url.isBlank() || actionPending) return
        focusManager.clearFocus()
        keyboard?.hide()
        launchBrowserAction { session.navigateFromUser(context.applicationContext, url) }
    }

    val onConfirmClear: () -> Unit = {
        showClearDataDialog = false
        launchBrowserAction { BrowserSessionRegistry.clearSharedBrowsingData(context.applicationContext) }
    }

    BackHandler(enabled = true) {
        when {
            showClearDataDialog -> showClearDataDialog = false
            showQrCode -> showQrCode = false
            showBookmarks -> showBookmarks = false
            showHistory -> showHistory = false
            showSearchEngineDialog -> showSearchEngineDialog = false
            findVisible -> findVisible = false
            addressFocused -> {
                focusManager.clearFocus()
                keyboard?.hide()
            }
            snapshot.canGoBack && !actionPending -> launchBrowserAction { session.goBackFromUser() }
            else -> onBack()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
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
            onToggleViewportMode = {
                val next = if (snapshot.viewportMode == BrowserViewportMode.DESKTOP) {
                    BrowserViewportMode.MOBILE
                } else {
                    BrowserViewportMode.DESKTOP
                }
                BrowserViewportPreference.save(context.applicationContext, next)
                launchBrowserAction { session.setViewportModeFromUser(context.applicationContext, next) }
            },
            onOpenExternal = {
                if (snapshot.url.startsWith("http://") || snapshot.url.startsWith("https://")) {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, snapshot.url.toUri()))
                    } catch (_: android.content.ActivityNotFoundException) {
                        Toast.makeText(context, noExternalAppMessage, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onClosePage = {
                focusManager.clearFocus()
                keyboard?.hide()
                launchBrowserAction { session.resetFromUser() }
            },
            onClearData = { showClearDataDialog = true },
            onCopyLink = {
                val url = snapshot.url
                if (url.isNotBlank()) {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("url", url))
                    Toast.makeText(context, R.string.browser_link_copied, Toast.LENGTH_SHORT).show()
                }
            },
            onFindInPage = { findVisible = true },
            onShareLink = {
                val url = snapshot.url
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(send, context.getString(R.string.browser_menu_share_link)))
                    }
                }
            },
            onShowQrCode = { showQrCode = true },
            onBookmarkPage = {
                val url = snapshot.url
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    val added = BrowserBookmarkStore.add(context, url, snapshot.title)
                    Toast.makeText(
                        context,
                        if (added) R.string.browser_bookmark_added else R.string.browser_bookmark_exists,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onOpenBookmarks = {
                bookmarks = BrowserBookmarkStore.load(context)
                showBookmarks = true
            },
            onOpenHistory = {
                historyEntries = BrowserHistoryStore.load(context)
                showHistory = true
            },
            onOpenSearchEngine = { showSearchEngineDialog = true },
        )
        if (findVisible) {
            BrowserFindBar(
                query = findQuery,
                onQueryChange = { findQuery = it },
                total = findTotal,
                active = findActive,
                onPrev = { session.findNextInPageFromUser(false) },
                onNext = { session.findNextInPageFromUser(true) },
                onClose = {
                    findVisible = false
                    findQuery = ""
                    findTotal = 0
                    findActive = 0
                    session.clearFindInPageFromUser()
                },
            )
        }
        snapshot.pendingDialog?.let { dialog ->
            BrowserPendingDialogBanner(
                dialog = dialog,
                onConfirm = { launchBrowserAction { session.resolvePendingDialogFromUser(accept = true) } },
                onCancel = { launchBrowserAction { session.resolvePendingDialogFromUser(accept = false) } },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            BrowserWebViewHost(session = session, modifier = Modifier.fillMaxSize())
            if (snapshot.lastAgentRunId != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BrowserStageActionPill(
                        label = stringResource(R.string.browser_stage_resume_ai),
                        highlighted = true,
                        onClick = onBack,
                    )
                }
            }
        }
    }

    GlassDialog(
        show = showClearDataDialog,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.browser_clear_shared_data),
        summary = stringResource(R.string.browser_clear_shared_data_message),
        onDismissRequest = { showClearDataDialog = false },
    ) {
        DialogActions(
            confirmText = stringResource(R.string.browser_clear_shared_data),
            confirmEnabled = !actionPending,
            destructive = true,
            onCancel = { showClearDataDialog = false },
            onConfirm = onConfirmClear,
        )
    }

    GlassDialog(
        show = showQrCode,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.browser_qr_title),
        summary = snapshot.url,
        onDismissRequest = { showQrCode = false },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrowserQrCode(content = snapshot.url, modifier = Modifier.size(220.dp))
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.browser_qr_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }

    BrowserSearchEngineDialog(
        show = showSearchEngineDialog,
        current = searchEngine,
        onDismiss = { showSearchEngineDialog = false },
        onConfirm = { engine ->
            BrowserSearchEngineStore.save(context, engine)
            searchEngine = engine
            showSearchEngineDialog = false
        },
    )

    if (showBookmarks) {
        BrowserBookmarksDialog(
            bookmarks = bookmarks,
            onDismiss = { showBookmarks = false },
            onPick = { bookmark ->
                showBookmarks = false
                openUrl(bookmark.url)
            },
            onDelete = { bookmark ->
                BrowserBookmarkStore.remove(context, bookmark.id)
                bookmarks = BrowserBookmarkStore.load(context)
            },
        )
    }

    if (showHistory) {
        BrowserHistoryDialog(
            entries = historyEntries,
            onDismiss = { showHistory = false },
            onPick = { entry ->
                showHistory = false
                openUrl(entry.url)
            },
            onClear = {
                BrowserHistoryStore.clear(context)
                historyEntries = emptyList()
            },
        )
    }
}

@Composable
private fun BrowserFindBar(
    query: String,
    onQueryChange: (String) -> Unit,
    total: Int,
    active: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .squircleSurface(color = colors.surfaceContainerHigh, cornerRadius = 20.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MiuixTheme.textStyles.body2.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.browser_find_placeholder),
                                style = MiuixTheme.textStyles.body2,
                                color = colors.onSurfaceVariantSummary,
                                maxLines = 1,
                            )
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (total > 0) {
                        stringResource(R.string.browser_find_counter, active, total)
                    } else {
                        stringResource(R.string.browser_find_no_result)
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }
        IconButton(onClick = onPrev, enabled = total > 0) { Text("↑") }
        IconButton(onClick = onNext, enabled = total > 0) { Text("↓") }
        IconButton(onClick = onClose) { Text("×") }
    }
}

@Composable
private fun BrowserQrCode(content: String, modifier: Modifier = Modifier) {
    // 以 0x0 请求最小模块矩阵：用 512x512 会得到 26 万像素级矩阵，逐格 drawRect 直接卡死主线程 ANR。
    val matrix = remember(content) {
        runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
        }.getOrNull()
    }
    val path = remember(matrix) {
        matrix?.let { m ->
            Path().apply {
                for (y in 0 until m.height) {
                    for (x in 0 until m.width) {
                        if (m.get(x, y)) addRect(Rect(x.toFloat(), y.toFloat(), x + 1f, y + 1f))
                    }
                }
            }
        }
    }
    Box(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(16.dp))
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (matrix != null && path != null) {
            Canvas(Modifier.fillMaxSize()) {
                val n = matrix.width
                val cell = size.minDimension / n
                withTransform({
                    translate((size.width - cell * n) / 2f, (size.height - cell * n) / 2f)
                    scale(cell, cell, pivot = Offset.Zero)
                }) {
                    drawPath(path, color = Color.Black)
                }
            }
        }
    }
}
