package io.github.mangi.eta.ui.screens.market

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.skill.market.GitHubSkillSearch
import io.github.mangi.eta.agent.skill.market.SkillMarketCatalog
import io.github.mangi.eta.agent.skill.market.SkillMarketEntry
import io.github.mangi.eta.ui.app.SkillMarketNotice
import io.github.mangi.eta.ui.components.ChoiceChip
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.rememberDraftTextFieldState
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val ALL_TAG = "all"

private fun List<SkillMarketEntry>.matching(query: String, tag: String): List<SkillMarketEntry> {
    val trimmed = query.trim()
    return filter { entry ->
        val tagOk = tag == ALL_TAG || tag in entry.tags
        if (!tagOk) return@filter false
        if (trimmed.isEmpty()) return@filter true
        entry.title.contains(trimmed, ignoreCase = true) ||
            entry.summary.contains(trimmed, ignoreCase = true) ||
            entry.id.contains(trimmed, ignoreCase = true) ||
            entry.tags.any { it.contains(trimmed, ignoreCase = true) }
    }
}

/**
 * 技能市场：浏览内置目录并从公开仓库安装技能。
 *
 * 安装走 SkillPackageInstaller.installRepositoryZip，只按条目路径取技能，
 * 不执行仓库里的任何脚本。
 *
 * 版式用 OS4 玻璃骨架（[MiuixScaffoldPage]）与 GlassDialog，与技能管理页一致。
 */
@Composable
internal fun SkillMarketScreen(
    catalog: SkillMarketCatalog,
    loading: Boolean,
    installingId: String?,
    notice: SkillMarketNotice?,
    onBack: () -> Unit,
    onInstall: (SkillMarketEntry) -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
    searchResults: List<SkillMarketEntry> = emptyList(),
    searching: Boolean = false,
    searchMode: GitHubSkillSearch.Mode? = null,
    searchNeedsAuth: Boolean = false,
    onSearch: (String) -> Unit = {},
    onClearSearch: () -> Unit = {},
    expanding: Boolean = false,
    expandedRepo: String? = null,
    onExpand: (SkillMarketEntry) -> Unit = {},
) {
    var tag by rememberSaveable { mutableStateOf(ALL_TAG) }
    var query by rememberSaveable { mutableStateOf("") }
    var retainedNotice by remember { mutableStateOf(notice) }
    if (notice != null) retainedNotice = notice
    val searchState = rememberDraftTextFieldState(query) { query = it }
    val filtered = remember(catalog.entries, query, tag) { catalog.entries.matching(query, tag) }
    val tabs = remember(catalog.tags) {
        buildList {
            add(ALL_TAG to "全部")
            catalog.tags.forEach { add(it to it) }
        }
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.route_skill_market),
        onBack = onBack,
        modifier = modifier,
        overlay = {
            val activeNotice = notice ?: retainedNotice
            GlassDialog(
                show = notice != null,
                backdrop = currentGlassOverlayBackdrop(),
                title = activeNotice?.title,
                summary = activeNotice?.message,
                onDismissRequest = onDismissNotice,
                onDismissFinished = { if (notice == null) retainedNotice = notice },
            ) {
                GlassDialogButton(
                    onClick = onDismissNotice,
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.ui_knew_cb63c6),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        },
    ) {
        item(key = "search-field") {
            TextField(
                state = searchState,
                label = "搜索技能名或说明",
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 8.dp),
            )
        }

        // GitHub 搜索入口：内置目录搜不到时，直接去 GitHub 上找。
        item(key = "github-search-actions") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    text = if (searching) "搜索中…" else "在 GitHub 搜索",
                    onClick = { onSearch(query) },
                    enabled = query.trim().length >= 2 && !searching,
                    minWidth = 0.dp,
                    minHeight = 34.dp,
                    insideMargin = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 14.dp, vertical = 6.dp,
                    ),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                if (searchResults.isNotEmpty() || searchNeedsAuth) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        text = "清除",
                        onClick = onClearSearch,
                        minWidth = 0.dp,
                        minHeight = 34.dp,
                        insideMargin = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 14.dp, vertical = 6.dp,
                        ),
                        colors = ButtonDefaults.textButtonColors(),
                    )
                }
            }
        }

        if (searchNeedsAuth) {
            item(key = "github-search-auth-hint") {
                Text(
                    text = "代码搜索需要登录 GitHub；未登录时按仓库搜索，只能找到仓库，安装时自动在仓库里找 SKILL.md。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                )
            }
        }

        if (searching) {
            item(key = "github-search-progress") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    InfiniteProgressIndicator(size = 22.dp)
                }
            }
        }

        if (searchResults.isNotEmpty()) {
            item(key = "github-search-title") {
                SmallTitle(
                    when (searchMode) {
                        GitHubSkillSearch.Mode.CODE -> "GitHub 找到 ${searchResults.size} 个技能"
                        GitHubSkillSearch.Mode.REPOSITORY,
                        GitHubSkillSearch.Mode.TOPIC,
                        -> "GitHub 找到 ${searchResults.size} 个仓库"
                        null -> "GitHub 结果"
                    },
                )
            }
            item(key = "github-search-group") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    searchResults.forEach { entry ->
                        SkillMarketRow(
                            entry = entry,
                            installingId = installingId,
                            onInstall = onInstall,
                            expanding = expanding,
                            expandedRepo = expandedRepo,
                            onExpand = onExpand,
                        )
                    }
                }
            }
        }

        item(key = "tag-tabs") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { (key, label) ->
                    ChoiceChip(
                        text = label,
                        selected = key == tag,
                        onClick = { tag = key },
                    )
                }
            }
        }

        item(key = "count") {
            Text(
                text = if (query.isBlank()) "共 ${filtered.size} 个技能" else "搜索到 ${filtered.size} 个技能",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
        }

        if (filtered.isNotEmpty()) {
            item(key = "catalog-title") { SmallTitle("可用技能") }
            item(key = "catalog-group") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    filtered.forEach { entry ->
                        SkillMarketRow(
                            entry = entry,
                            installingId = installingId,
                            onInstall = onInstall,
                        )
                    }
                }
            }
        }

        if (loading && catalog.entries.isEmpty()) {
            item(key = "loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    InfiniteProgressIndicator(size = 24.dp)
                }
            }
        } else if (catalog.entries.isEmpty()) {
            item(key = "empty-catalog") {
                ListEmptyState(
                    title = "技能目录为空",
                    summary = "内置目录未加载，请重装应用或稍后重试",
                )
            }
        } else if (filtered.isEmpty()) {
            item(key = "empty-filtered") {
                ListEmptyState(
                    title = if (query.isBlank()) "该分类下暂无技能" else "没有匹配「$query」的技能",
                    summary = "换个关键词或分类再试",
                )
            }
        }
    }
}

/** 技能条目行：内置目录与 GitHub 搜索结果共用。 */
@Composable
private fun SkillMarketRow(
    entry: SkillMarketEntry,
    installingId: String?,
    onInstall: (SkillMarketEntry) -> Unit,
    expanding: Boolean = false,
    expandedRepo: String? = null,
    onExpand: ((SkillMarketEntry) -> Unit)? = null,
) {
    // 仓库模式的条目只知道仓库名（path = "."），先展开成具体技能再装更可靠。
    val canExpand = onExpand != null && entry.path == "." && entry.repo.isNotBlank()
    val isExpanding = expanding && expandedRepo == entry.repo
    val busy = installingId == entry.id || isExpanding
    EtaPreference(
        title = entry.title,
        summary = if (entry.tags.isEmpty()) {
            entry.summary
        } else {
            entry.summary + "  ·  " + entry.tags.joinToString(" / ")
        },
        enabled = installingId == null && !expanding,
        onClick = { onInstall(entry) },
        endActions = {
            when {
                busy -> InfiniteProgressIndicator(size = 20.dp)
                installingId != null -> Unit
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canExpand) {
                        TextButton(
                            text = "展开",
                            onClick = { onExpand?.invoke(entry) },
                            minWidth = 0.dp,
                            minHeight = 30.dp,
                            insideMargin = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = 10.dp, vertical = 4.dp,
                            ),
                            colors = ButtonDefaults.textButtonColors(),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    TextButton(
                        text = "安装",
                        onClick = { onInstall(entry) },
                        minWidth = 0.dp,
                        minHeight = 30.dp,
                        insideMargin = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 10.dp, vertical = 4.dp,
                        ),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        },
    )
}
