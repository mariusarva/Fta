package io.github.mangi.eta.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.app.EnhancementSettingsHistory
import io.github.mangi.eta.ui.components.LanguagePreference
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.StatusWarning
import io.github.mangi.eta.ui.components.rememberSymbolVector
import io.github.mangi.eta.ui.navigation.AppRoute
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Mic
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.Schedule
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.SecurityCheck
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal object SettingsIconColors {
    val Blue = Color(0xFF4285F4)
    val Green = StatusSuccess
    val Orange = Color(0xFFFA7B17)
    val Yellow = StatusWarning
    val Purple = Color(0xFF9C27B0)
}

@Composable
internal fun SettingsGroupCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        content()
    }
}

/** MIUIX 风格的可折叠分组标题：整行可点，右侧箭头表示展开状态。 */
@Composable
internal fun SettingsGroupHeaderMiuix(
    title: String,
    collapsed: Boolean,
    onToggle: () -> Unit,
) {
    // 分组标题自己排版而不用 SmallTitle：默认字号 13sp 太细太小，
    // 在设置页这种一级导航上不够显眼，改成 17sp / SemiBold 并统一左右留白。
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 20.dp, top = 18.dp, bottom = 8.dp)
            .clickable(role = Role.Button, onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
            style = MiuixTheme.textStyles.body1,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Icon(
            imageVector = if (collapsed) rememberSymbolVector(MiuixIcons.Symbol.ChevronForward) else rememberSymbolVector(MiuixIcons.Symbol.ExpandList),
            contentDescription = if (collapsed) "展开" else "收起",
            modifier = Modifier.size(20.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
internal fun SettingsIcon(
    icon: ImageVector,
    enabled: Boolean = true,
) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier
            .padding(end = 8.dp)
            .size(24.dp),
        tint = if (enabled) {
            MiuixTheme.colorScheme.onBackground
        } else {
            MiuixTheme.colorScheme.disabledOnSecondaryVariant
        },
    )
}

internal data class SettingsSystemStatus(
    val overlayGranted: Boolean = false,
    val accessibilityGranted: Boolean = false,
    val accessibilityProtectionEnabled: Boolean = false,
    val activeFocusCount: Int = 0,
)

@Volatile
internal var cachedSettingsSystemStatus: SettingsSystemStatus? = null

/**
 * 模块配置界面。
 *
 * 主屏只保留搜索栏与 5 组入口；具体设置项拆到 [SettingsSubScreens.kt] 里的二级页。
 * 开关默认值由 [Prefs.Keys.BOOLEAN_DEFAULTS] 统一定义。Fta Runtime 自己消费的开关写入
 * App 本地配置；仅 Hook 消费的开关通过 RemotePreferences 提交到 LSPosed。
 */
@Composable
internal fun SettingsScreen(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
    onRunOnboarding: (() -> Unit)? = null,
) {
    SettingsPageContent(
        context = context,
        onNavigate = onNavigate,
        onBack = onBack,
        onRunOnboarding = onRunOnboarding,
    )
}

@Composable
private fun SettingsPageContent(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
    onRunOnboarding: (() -> Unit)? = null,
) {
    val enhancementHistory = remember(context.applicationContext) { EnhancementSettingsHistory(context) }
    val agentPrefs = remember { Prefs.localAgentPreferences() }
    // 设置搜索：两种 UI 样式共用同一个查询串。
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    val updateController = rememberSettingsUpdateController(context)
    val openUrl: (String) -> Unit = { url ->
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    // Provider / Model 选中状态展示
    val initialProviders = remember { ProviderRepository.cachedProviders() }
    val initialProviderId = remember { RuntimeConfigRepository.cachedSelectedProviderId() }
    val initialModelId = remember { RuntimeConfigRepository.cachedSelectedModelId() }
    val providers by ProviderRepository.providersFlow().collectAsState(initial = initialProviders)
    val selectedProviderId by RuntimeConfigRepository.selectedProviderIdFlow()
        .collectAsState(initial = initialProviderId)
    val selectedModelId by RuntimeConfigRepository.selectedModelIdFlow()
        .collectAsState(initial = initialModelId)
    val selectedProvider = remember(providers, selectedProviderId) {
        providers.find { it.id == selectedProviderId }
    }
    val selectedModel = remember(selectedProvider, selectedModelId) {
        selectedProvider?.models?.find { it.id == selectedModelId }
    }
    val providerSummary = selectedProvider?.let { provider ->
        val providerDisplayName = BuiltinProviders.defaultNameRes(provider.id, provider.name)?.let { stringResource(it) } ?: provider.name
        "$providerDisplayName / ${selectedModel?.displayName ?: stringResource(R.string.settings_model_not_selected)}"
    } ?: stringResource(R.string.settings_not_configured)

    // 分组折叠状态：分组 id 集合存在本地偏好里，杀进程/重启后保持。
    var collapsedSettingsGroups by remember(agentPrefs) {
        mutableStateOf(
            agentPrefs?.getStringSet(Prefs.Keys.AGENT_SETTINGS_COLLAPSED_GROUPS, emptySet())
                ?: emptySet(),
        )
    }
    val onToggleSettingsGroup: (String) -> Unit = { groupId ->
        val next = if (groupId in collapsedSettingsGroups) {
            collapsedSettingsGroups - groupId
        } else {
            collapsedSettingsGroups + groupId
        }
        collapsedSettingsGroups = next
        agentPrefs?.edit()?.putStringSet(Prefs.Keys.AGENT_SETTINGS_COLLAPSED_GROUPS, next)?.apply()
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.ui_set_up_7debf9),
        onBack = onBack,
        overlay = { SettingsUpdateDialogHost(updateController) },
    ) {
        item(key = "settings_search") {
            MiuixSettingsSearchBar(
                query = settingsQuery,
                onQueryChange = { settingsQuery = it },
                hint = stringResource(R.string.settings_search_hint),
            )
        }
        if (settingsQuery.isNotBlank()) {
            // 搜索态只渲染命中项，点一下跳到对应页面。
            val resolved = { id: Int -> context.getString(id) }
            val matched = SettingsSearchIndex.search(settingsQuery, resolved)
            if (matched.isEmpty()) {
                item(key = "settings_search_empty") {
                    ListEmptyState(
                        title = context.getString(R.string.settings_search_empty),
                        summary = settingsQuery.trim(),
                    )
                }
            } else {
                item(key = "settings_search_title") {
                    SmallTitle(context.getString(R.string.settings_search_hint))
                }
                item(key = "settings_search_results") {
                    SettingsGroupCard {
                        matched.forEach { entry ->
                            ArrowPreference(
                                title = context.getString(entry.titleRes),
                                summary = context.getString(entry.groupRes),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Search)) },
                                onClick = {
                                    settingsQuery = ""
                                    when (val target = entry.route) {
                                        is SettingsSearchRoute.Navigate -> onNavigate(target.route)
                                        SettingsSearchRoute.CheckForUpdate -> updateController.checkForUpdate()
                                        SettingsSearchRoute.StarOnGitHub ->
                                            openUrl("https://github.com/mariusarva/Fta")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        } else {
            item(key = "section_model_chat_title") {
                SettingsGroupHeaderMiuix(
                    title = stringResource(R.string.settings_group_model_chat),
                    collapsed = collapsedSettingsGroups.contains("model_chat"),
                    onToggle = { onToggleSettingsGroup("model_chat") },
                )
            }
            if (!collapsedSettingsGroups.contains("model_chat")) {
                item(key = "section_model_chat") {
                    SettingsGroupCard {
                        ArrowPreference(
                            title = stringResource(R.string.ui_model_provider_e8c7f5),
                            summary = providerSummary,
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.CloudFill)) },
                            onClick = { onNavigate(AppRoute.ModelProviders) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_sub_ai_assist),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Ai)) },
                            onClick = { onNavigate(AppRoute.AiAssistSettings) },
                        )
                        SwitchPref(
                            context = context,
                            prefs = agentPrefs,
                            title = stringResource(R.string.settings_auto_compaction),
                            key = Prefs.Keys.AGENT_AUTO_COMPACTION_ENABLED,
                            icon = rememberSymbolVector(MiuixIcons.Symbol.Layers),
                            history = enhancementHistory,
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_row_prompt_boundary),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Edit)) },
                            onClick = { onNavigate(AppRoute.PromptStudio) },
                        )
                    }
                }
            }

            item(key = "section_capabilities_tools_title") {
                SettingsGroupHeaderMiuix(
                    title = stringResource(R.string.settings_group_capabilities_tools),
                    collapsed = collapsedSettingsGroups.contains("capabilities_tools"),
                    onToggle = { onToggleSettingsGroup("capabilities_tools") },
                )
            }
            if (!collapsedSettingsGroups.contains("capabilities_tools")) {
                item(key = "section_capabilities_tools") {
                    SettingsGroupCard {
                        ArrowPreference(
                            title = stringResource(R.string.settings_sub_tool_exec),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.DigitalStatistics)) },
                            onClick = { onNavigate(AppRoute.ToolExecSettings) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_sub_skills_subagents),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Contacts)) },
                            onClick = { onNavigate(AppRoute.SkillsSubagents) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_sub_knowledge_memory),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Book)) },
                            onClick = { onNavigate(AppRoute.KnowledgeMemory) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_row_proactive_assistant),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Notifications)) },
                            onClick = { onNavigate(AppRoute.ProactiveAssistant) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.route_scheduled_tasks),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Schedule)) },
                            onClick = { onNavigate(AppRoute.ScheduledTasks) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.conversation_dock_characters),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Contacts)) },
                            onClick = { onNavigate(AppRoute.Characters) },
                        )
                    }
                }
            }

            item(key = "section_interface_interaction_title") {
                SettingsGroupHeaderMiuix(
                    title = stringResource(R.string.settings_group_interface_interaction),
                    collapsed = collapsedSettingsGroups.contains("interface_interaction"),
                    onToggle = { onToggleSettingsGroup("interface_interaction") },
                )
            }
            if (!collapsedSettingsGroups.contains("interface_interaction")) {
                item(key = "section_interface_interaction") {
                    SettingsGroupCard {
                        ArrowPreference(
                            title = stringResource(R.string.settings_sub_appearance_icons),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Theme)) },
                            onClick = { onNavigate(AppRoute.AppearanceSettings) },
                        )
                        LanguagePreference(
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn)) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.speech_settings_title),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Mic)) },
                            onClick = { onNavigate(AppRoute.SpeechSettings) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_sub_interaction_prefs),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Tune)) },
                            onClick = { onNavigate(AppRoute.InteractionPrefs) },
                        )
                    }
                }
            }

            item(key = "section_permissions_diagnostics_title") {
                SettingsGroupHeaderMiuix(
                    title = stringResource(R.string.settings_group_permissions_diagnostics),
                    collapsed = collapsedSettingsGroups.contains("permissions_diagnostics"),
                    onToggle = { onToggleSettingsGroup("permissions_diagnostics") },
                )
            }
            if (!collapsedSettingsGroups.contains("permissions_diagnostics")) {
                item(key = "section_permissions_diagnostics") {
                    SettingsGroupCard {
                        ArrowPreference(
                            title = stringResource(R.string.settings_sub_permissions_alive),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.SecurityCheck)) },
                            onClick = { onNavigate(AppRoute.PermissionsAlive) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_sub_self_check_center),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Ok)) },
                            onClick = { onNavigate(AppRoute.SelfCheckCenter) },
                        )
                    }
                }
            }

            item(key = "section_account_about_title") {
                SettingsGroupHeaderMiuix(
                    title = stringResource(R.string.settings_group_account_about),
                    collapsed = collapsedSettingsGroups.contains("account_about"),
                    onToggle = { onToggleSettingsGroup("account_about") },
                )
            }
            if (!collapsedSettingsGroups.contains("account_about")) {
                item(key = "section_account_about") {
                    SettingsGroupCard {
                        ArrowPreference(
                            title = stringResource(R.string.settings_github_account),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Profile)) },
                            onClick = { onNavigate(AppRoute.GitHubAccount) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.data_backup_title),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.File)) },
                            onClick = { onNavigate(AppRoute.DataBackup) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_sub_usage_storage),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.DigitalStatistics)) },
                            onClick = { onNavigate(AppRoute.UsageStorage) },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_sub_about_update),
                            startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Update)) },
                            onClick = { onNavigate(AppRoute.AboutUpdate) },
                        )
                        if (onRunOnboarding != null) {
                            ArrowPreference(
                                title = stringResource(R.string.settings_run_onboarding_title),
                                startAction = { SettingsIcon(rememberSymbolVector(MiuixIcons.Symbol.Play)) },
                                onClick = onRunOnboarding,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SwitchPref(
    context: Context,
    prefs: SharedPreferences?,
    title: String,
    summary: String? = null,
    key: String,
    icon: ImageVector,
    iconTint: Color = Color.Unspecified,
    history: EnhancementSettingsHistory = remember(context.applicationContext) {
        EnhancementSettingsHistory(context)
    },
) {
    val enabled = prefs != null
    val default = Prefs.Keys.BOOLEAN_DEFAULTS[key] ?: true
    var checked by remember(prefs, key) {
        mutableStateOf(prefs?.getBoolean(key, default) ?: history.checked(key, default))
    }
    DisposableEffect(prefs, key) {
        val targetPrefs = prefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, changedKey ->
            if (changedKey == key) {
                checked = changedPrefs.getBoolean(key, default)
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val onToggle: (Boolean) -> Unit = { value ->
        val targetPrefs = prefs
        if (targetPrefs != null) {
            if (putBooleanSync(targetPrefs, key, value)) {
                checked = value
                history.recordCommittedBoolean(key, value)
                if (key in Prefs.Keys.LOCAL_AGENT_KEYS) {
                    Prefs.reconcileAgentPreferences(EtaApp.serviceInstance)
                }
            } else {
                Toast.makeText(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    SwitchPreference(
        title = title,
        summary = summary,
        checked = checked,
        onCheckedChange = onToggle,
        startAction = {
            SettingsIcon(icon = icon, enabled = enabled)
        },
        enabled = enabled,
    )
}

internal fun putBooleanSync(
    prefs: SharedPreferences,
    key: String,
    value: Boolean,
): Boolean =
    runCatching { prefs.edit().putBoolean(key, value).commit() }.getOrDefault(false)

internal fun putStringSync(
    prefs: SharedPreferences,
    key: String,
    value: String,
): Boolean =
    runCatching { prefs.edit().putString(key, value).commit() }.getOrDefault(false)

internal fun isAgentAccessibilityEnabled(context: Context): Boolean {
    val expected = ComponentName(
        context,
        AgentAccessibilityService::class.java,
    ).flattenToString()
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ).orEmpty()
    return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
}
