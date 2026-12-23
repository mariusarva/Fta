package io.github.mangi.eta.ui.screens.connectors

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.connector.BuiltinConnectors
import io.github.mangi.eta.agent.connector.ConnectorRegistry
import io.github.mangi.eta.agent.connector.ConnectorTools
import io.github.mangi.eta.agent.connector.CustomWebConnectorGenerator
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.SettingsTextField
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.screens.browser.AgentBrowserActivity
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 连接器中心：一键启用内置模板（GitHub / Pixiv / B站 / 小红书）、添加自定义网站连接器，
 * 管理已安装连接器的登录态与凭据。Cookie 来自内置浏览器 WebView，不依赖插件运行时。
 */
@Composable
internal fun ConnectorCenterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var connectors by remember { mutableStateOf(emptyList<ConnectorRegistry.Connector>()) }
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ConnectorRegistry.Connector?>(null) }

    fun refresh() {
        connectors = ConnectorRegistry.list(context)
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(Unit) { refresh() }
    val enabledIds = remember(connectors) { connectors.map { it.id }.toSet() }

    MiuixScaffoldPage(
        title = stringResource(R.string.connector_center_title),
        onBack = onBack,
        overlay = {
            if (showAdd) {
                var name by remember { mutableStateOf("") }
                var loginUrl by remember { mutableStateOf("") }
                var description by remember { mutableStateOf("") }
                GlassDialog(
                    show = true,
                    backdrop = currentGlassOverlayBackdrop(),
                    title = stringResource(R.string.connector_center_add),
                    onDismissRequest = { showAdd = false },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsTextField(
                            label = stringResource(R.string.connector_center_name),
                            value = name,
                            onChange = { name = it },
                        )
                        SettingsTextField(
                            label = stringResource(R.string.connector_center_login_url),
                            value = loginUrl,
                            onChange = { loginUrl = it },
                        )
                        SettingsTextField(
                            label = stringResource(R.string.connector_center_desc),
                            value = description,
                            onChange = { description = it },
                        )
                        MiuixDialogActions(
                            confirmText = stringResource(R.string.connector_center_enable),
                            onCancel = { showAdd = false },
                            onConfirm = {
                                runCatching {
                                    CustomWebConnectorGenerator.generate(name, loginUrl, description)
                                }.onSuccess { connector ->
                                    ConnectorRegistry.upsert(context, connector)
                                    refresh()
                                    showAdd = false
                                    toast(context.getString(R.string.connector_center_enabled_toast))
                                    if (connector.loginUrl.isNotBlank()) {
                                        openInAppBrowser(context, connector.loginUrl)
                                    }
                                }.onFailure { failure ->
                                    toast(failure.message ?: "添加失败")
                                }
                            },
                        )
                    }
                }
            }

            val target = editing
            if (target != null) {
                var header by remember(target.id) { mutableStateOf(target.authHeader) }
                var value by remember(target.id) { mutableStateOf(target.authValue) }
                GlassDialog(
                    show = true,
                    backdrop = currentGlassOverlayBackdrop(),
                    title = "${target.name} · ${stringResource(R.string.connector_center_credentials)}",
                    onDismissRequest = { editing = null },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsTextField(
                            label = stringResource(R.string.connector_center_auth_header),
                            value = header,
                            onChange = { header = it },
                        )
                        SettingsTextField(
                            label = stringResource(R.string.connector_center_auth_value),
                            value = value,
                            secret = true,
                            onChange = { value = it },
                        )
                        MiuixDialogActions(
                            confirmText = stringResource(R.string.connector_center_enable),
                            onCancel = { editing = null },
                            onConfirm = {
                                ConnectorRegistry.upsert(
                                    context,
                                    target.copy(
                                        authHeader = header.trim(),
                                        authValue = value.trim(),
                                        authMode = ConnectorRegistry.AUTH_HEADER,
                                    ),
                                )
                                refresh()
                                editing = null
                                toast(context.getString(R.string.connector_center_enabled_toast))
                            },
                        )
                    }
                }
            }
        },
    ) {
        item(key = "installed_title") {
            SmallTitle(stringResource(R.string.connector_center_installed))
        }
        if (connectors.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = stringResource(R.string.connector_center_empty),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        } else {
            items(connectors, key = { "conn_" + it.id }) { connector ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                ) {
                    BasicComponent(
                        title = connector.name,
                        summary = connectorSummary(context, connector),
                        endActions = {
                            if (connector.loginUrl.isNotBlank()) {
                                TextButton(
                                    text = stringResource(R.string.connector_center_login),
                                    minWidth = 0.dp,
                                    minHeight = 32.dp,
                                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    onClick = { openInAppBrowser(context, connector.loginUrl) },
                                )
                            }
                            if (ConnectorRegistry.authModeOf(connector) == ConnectorRegistry.AUTH_HEADER) {
                                TextButton(
                                    text = stringResource(R.string.connector_center_credentials),
                                    minWidth = 0.dp,
                                    minHeight = 32.dp,
                                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    onClick = { editing = connector },
                                )
                            }
                            TextButton(
                                text = stringResource(R.string.connector_center_remove),
                                minWidth = 0.dp,
                                minHeight = 32.dp,
                                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                onClick = {
                                    if (ConnectorRegistry.remove(context, connector.id)) {
                                        refresh()
                                        toast(context.getString(R.string.connector_center_removed))
                                    }
                                },
                            )
                        },
                    )
                }
            }
        }

        item(key = "builtin_title") {
            SmallTitle(stringResource(R.string.connector_center_builtin))
        }
        items(BuiltinConnectors.all, key = { "tpl_" + it.id }) { template ->
            val enabled = template.id in enabledIds
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 10.dp),
            ) {
                BasicComponent(
                    title = template.name,
                    summary = template.description,
                    endActions = {
                        if (enabled) {
                            Text(
                                text = stringResource(R.string.connector_center_enabled),
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        } else {
                            TextButton(
                                text = stringResource(R.string.connector_center_enable),
                                minWidth = 0.dp,
                                minHeight = 32.dp,
                                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                onClick = {
                                    BuiltinConnectors.enable(context, template.id)
                                    refresh()
                                    toast(context.getString(R.string.connector_center_enabled_toast))
                                },
                            )
                        }
                    },
                )
            }
        }

        item(key = "custom_title") {
            SmallTitle(stringResource(R.string.connector_center_custom))
        }
        item(key = "custom_add") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                BasicComponent(
                    title = stringResource(R.string.connector_center_add),
                    summary = stringResource(R.string.connector_center_login_hint),
                    endActions = {
                        TextButton(
                            text = stringResource(R.string.connector_center_add),
                            minWidth = 0.dp,
                            minHeight = 32.dp,
                            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            onClick = { showAdd = true },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun connectorSummary(context: Context, connector: ConnectorRegistry.Connector): String {
    val authMode = ConnectorRegistry.authModeOf(connector)
    val auth = when (authMode) {
        ConnectorRegistry.AUTH_COOKIE -> stringResource(R.string.connector_center_auth_cookie_badge)
        ConnectorRegistry.AUTH_HEADER -> stringResource(R.string.connector_center_auth_header_badge)
        else -> stringResource(R.string.connector_center_auth_none)
    }
    return buildString {
        append(connector.baseUrl)
        append(" · ")
        append(connector.operations.size)
        append(" 个操作 · ")
        append(auth)
        if (authMode == ConnectorRegistry.AUTH_COOKIE) {
            append(" · ")
            append(
                context.getString(
                    if (ConnectorTools.cookiePresent(context, connector)) {
                        R.string.connector_center_login_state_in
                    } else {
                        R.string.connector_center_login_state_out
                    },
                ),
            )
        }
    }
}

/** 使用 Fta 自带浏览器完成网站登录，Cookie 留在本机 WebView。 */
private fun openInAppBrowser(context: Context, url: String) {
    if (url.isBlank()) return
    val appContext = context.applicationContext
    runCatching {
        val session = BrowserSessionRegistry.get(BrowserSessionRegistry.MANUAL_SESSION_KEY)
        context.startActivity(
            AgentBrowserActivity.createIntent(context, BrowserSessionRegistry.MANUAL_SESSION_KEY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        Thread {
            val deadline = System.currentTimeMillis() + 5000L
            while (!session.snapshots.value.isUserControlling && System.currentTimeMillis() < deadline) {
                Thread.sleep(50L)
            }
            runCatching { session.navigateFromUser(appContext, url) }
        }.start()
    }.onFailure {
        Toast.makeText(context, "打不开：${it.message}", Toast.LENGTH_SHORT).show()
    }
}
