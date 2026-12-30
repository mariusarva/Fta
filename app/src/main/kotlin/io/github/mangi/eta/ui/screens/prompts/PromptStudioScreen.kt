package io.github.mangi.eta.ui.screens.prompts

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import io.github.mangi.eta.agent.model.AgentSnapshotAnalysis
import io.github.mangi.eta.agent.prompt.AgentToolPolicyStore
import io.github.mangi.eta.agent.prompt.PromptConflictAnalyzer
import io.github.mangi.eta.agent.prompt.PromptConflictLevel
import io.github.mangi.eta.agent.prompt.PromptCustomizationStore
import io.github.mangi.eta.agent.prompt.PromptPresetRepository
import io.github.mangi.eta.agent.prompt.ToolPolicyMode
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaExpandPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.navigation.AppRoute
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Recent
import top.yukonga.miuix.kmp.icon.symbol.Security1
import top.yukonga.miuix.kmp.icon.symbol.SecurityCheck
import top.yukonga.miuix.kmp.icon.symbol.Store
import top.yukonga.miuix.kmp.icon.symbol.Tune

/**
 * 概览页：只读状态 + 入口。
 *
 * 每行都有图标与配色；冲突不再跳到编辑页，而是在这里就地展开，
 * 避免"未启用"和"冲突检测"点进去是同一页。
 */
@Composable
internal fun PromptStudioScreen(
    onBack: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    val context = LocalContext.current
    // 概览只读：每次组合都重新读一次，从编辑页返回时状态立即是新的。
    val profile = PromptCustomizationStore.load()
    val appliedPreset = remember(profile.revision, profile.enabled) {
        PromptPresetRepository.matchApplied(context, profile)
    }
    val policy = AgentToolPolicyStore.load()
    val conflicts = remember(profile.revision, profile.enabled, policy.version) {
        PromptConflictAnalyzer.analyze(profile, roleplayActive = false, toolPolicy = policy)
    }
    val blocking = conflicts.count { it.level == PromptConflictLevel.ERROR }

    var showConflicts by remember { mutableStateOf(false) }
    val effectiveSummary = rememberEffectiveSnapshotSummary()


    MiuixScaffoldPage(
        title = stringResource(R.string.prompt_studio_title),
        onBack = onBack,
    ) {
        item(key = "state_title") {
            EtaPreferenceGroupTitle(stringResource(R.string.prompt_studio_state_group))
        }
        item(key = "state") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = when {
                        appliedPreset != null -> stringResource(R.string.prompt_studio_state_preset_title, appliedPreset.name)
                        profile.hasContent -> stringResource(R.string.prompt_studio_state_custom_title)
                        else -> stringResource(R.string.prompt_studio_state_default_title)
                    },
                    summary = customizationContentText(profile),
                    startAction = {
                        EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Tune), tint = EtaPreferenceColors.Blue)
                    },
                    onClick = { onNavigate(AppRoute.PromptEditor) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = stringResource(R.string.prompt_studio_versions_title),
                    summary = stringResource(
                        R.string.prompt_studio_rev_meta,
                        profile.revision,
                        formatPromptTime(profile.updatedAt),
                        profile.history.size,
                    ),
                    startAction = {
                        EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Recent), tint = EtaPreferenceColors.Green)
                    },
                    onClick = { onNavigate(AppRoute.PromptVersions) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = if (policy.mode == ToolPolicyMode.ALLOW_ALL) {
                        stringResource(R.string.prompt_studio_tool_all)
                    } else {
                        stringResource(R.string.prompt_studio_tool_summary, policy.allowedTools.size)
                    },
                    summary = stringResource(R.string.prompt_studio_tool_group),
                    startAction = {
                        EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Computer), tint = EtaPreferenceColors.Orange)
                    },
                    onClick = { onNavigate(AppRoute.PromptTools) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = "提示词注入",
                    summary = "多作用域注入模板：系统层/用户消息前后/末尾消息，支持宏替换",
                    startAction = {
                        EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Ai), tint = EtaPreferenceColors.Green)
                    },
                    onClick = { onNavigate(AppRoute.PromptInjection) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = stringResource(R.string.prompt_preset_entry),
                    summary = stringResource(R.string.prompt_preset_entry_summary),
                    startAction = {
                        EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Store), tint = EtaPreferenceColors.Blue)
                    },
                    onClick = { onNavigate(AppRoute.PromptPresets) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = stringResource(R.string.prompt_snapshot_open),
                    summary = stringResource(R.string.prompt_snapshot_open_summary),
                    startAction = {
                        EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.File), tint = EtaPreferenceColors.Yellow)
                    },
                    onClick = { onNavigate(AppRoute.PromptSnapshots) },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = stringResource(R.string.prompt_integrity_title),
                    summary = stringResource(R.string.prompt_integrity_entry_summary),
                    startAction = {
                        EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.Security1), tint = EtaPreferenceColors.Yellow)
                    },
                    onClick = { onNavigate(AppRoute.PromptIntegrity) },
                )
            }
        }

        item(key = "conflict_title") {
            EtaPreferenceGroupTitle(stringResource(R.string.prompt_studio_conflict_group, conflicts.size))
        }
        item(key = "conflict") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EtaExpandPreference(
expanded = showConflicts,
                    title = if (conflicts.isEmpty()) {
                        stringResource(R.string.prompt_studio_conflict_none)
                    } else {
                        stringResource(R.string.prompt_studio_conflict_banner, conflicts.size, blocking)
                    },
                    summary = if (conflicts.isEmpty()) {
                        null
                    } else if (showConflicts) {
                        stringResource(R.string.prompt_studio_conflict_collapse)
                    } else {
                        stringResource(R.string.prompt_studio_conflict_expand)
                    },
                    startAction = {
                        EtaPreferenceIcon(
                            icon = rememberSymbolVector(MiuixIcons.Symbol.SecurityCheck),
                            tint = if (blocking > 0) EtaPreferenceColors.Orange else EtaPreferenceColors.Green,
                        )
                    },
                    onClick = { if (conflicts.isNotEmpty()) showConflicts = !showConflicts },
                )
                if (showConflicts) {
                    conflicts.forEach { conflict ->
                        EtaPreferenceDivider(hasLeading = false)
                        ConflictRow(conflict)
                    }
                }
            }
        }

        item(key = "preview_title") {
            EtaPreferenceGroupTitle(stringResource(R.string.prompt_studio_preview_group))
        }
        item(key = "preview_entry") {
            EtaPreferenceGroup(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                EtaArrowPreference(
                    title = stringResource(R.string.prompt_effective_entry_title),
                    summary = effectiveSummary,
                    startAction = {
                        EtaPreferenceIcon(icon = rememberSymbolVector(MiuixIcons.Symbol.ListView), tint = EtaPreferenceColors.Blue)
                    },
                    onClick = { onNavigate(AppRoute.PromptEffective) },
                )
            }
        }
    }
}
