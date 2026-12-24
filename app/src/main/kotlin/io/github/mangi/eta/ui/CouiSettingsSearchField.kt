package io.github.mangi.eta.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 设置页 ColumnScope 版页面用的搜索框（MIUIX 实现）。
 *
 * 仅做一层转发：设置页原有绑定点在这里，实际控件统一走 [MiuixSettingsSearchBar]，
 * 保证与列表版页面的搜索条外观、草稿同步与清除按钮完全一致。
 */
@Composable
internal fun SettingsSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
) {
    MiuixSettingsSearchBar(
        query = query,
        onQueryChange = onQueryChange,
        hint = hint,
        modifier = modifier,
    )
}
