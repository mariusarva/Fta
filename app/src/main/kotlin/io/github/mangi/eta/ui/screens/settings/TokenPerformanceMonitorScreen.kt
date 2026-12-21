package io.github.mangi.eta.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.TokenUsageDashboardSnapshot
import io.github.mangi.eta.data.repository.TokenUsageRepository
import io.github.mangi.eta.data.repository.TokenUsageTimeRange
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.formatStatDuration
import io.github.mangi.eta.ui.components.formatTokensPerSecond
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

/**
 * 只读的 Token 与性能监控总览页：展示 Token 用量概览与已有统计来源里的性能指标。
 * 所有数据来自 [TokenUsageRepository.loadDashboardSnapshot]，取不到的指标显示 "--"。
 */
@Composable
internal fun TokenPerformanceMonitorScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var snapshot by remember { mutableStateOf<TokenUsageDashboardSnapshot?>(null) }

    LaunchedEffect(Unit) {
        snapshot = withContext(Dispatchers.IO) {
            runCatching {
                TokenUsageRepository.loadDashboardSnapshot(context, TokenUsageTimeRange.LAST_7_DAYS)
            }.getOrNull()
        }
    }

    ScaffoldPage(
        title = stringResource(R.string.token_performance_monitor_title),
        onBack = onBack,
    ) {
        val current = snapshot
        if (current == null) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.token_perf_empty),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            return@ScaffoldPage
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            SmallTitle(text = stringResource(R.string.token_perf_section_usage))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MonitorRow(
                        label = stringResource(R.string.token_perf_row_today),
                        value = "${formatPerfTokens(current.todayTotalTokens)} tok",
                    )
                    MonitorRow(
                        label = stringResource(R.string.token_perf_row_range_total),
                        value = "${formatPerfTokens(current.totalTokens)} tok",
                    )
                    MonitorRow(
                        label = stringResource(R.string.token_perf_row_requests),
                        value = current.entryCount.toString(),
                    )
                    MonitorRow(
                        label = stringResource(R.string.token_perf_row_steps),
                        value = current.totalSteps.toString(),
                    )
                    MonitorRow(
                        label = stringResource(R.string.token_perf_row_cache),
                        value = String.format(
                            Locale.US,
                            "%.1f%% · %s tok",
                            current.cacheHitRatePercent,
                            formatPerfTokens(current.cachedTokens),
                        ),
                    )
                    MonitorRow(
                        label = stringResource(R.string.token_perf_row_cost),
                        value = current.totalCost?.let { cost ->
                            val currency = current.costCurrency.ifBlank { "USD" }
                            String.format(Locale.US, "%.4f %s", cost, currency)
                        } ?: "--",
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        item {
            SmallTitle(text = stringResource(R.string.token_perf_section_performance))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MonitorRow(
                        label = stringResource(R.string.token_perf_row_ttft),
                        value = current.avgTtftMs?.let { formatStatDuration(it) } ?: "--",
                    )
                    MonitorRow(
                        label = stringResource(R.string.token_perf_row_speed),
                        value = current.avgOutputTokensPerSec
                            ?.let { "${formatTokensPerSecond(it)} tok/s" } ?: "--",
                    )
                    MonitorRow(
                        label = stringResource(R.string.token_perf_row_llm_time),
                        value = if (current.totalLlmMs > 0L) formatStatDuration(current.totalLlmMs) else "--",
                    )
                    MonitorRow(
                        label = stringResource(R.string.token_perf_row_tool_time),
                        value = if (current.totalToolMs > 0L) formatStatDuration(current.totalToolMs) else "--",
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MonitorRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatPerfTokens(tokens: Long): String = when {
    tokens >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", tokens / 1_000_000_000.0)
    tokens >= 1_000_000L -> String.format(Locale.US, "%.2fM", tokens / 1_000_000.0)
    tokens >= 1_000L -> String.format(Locale.US, "%.1fK", tokens / 1_000.0)
    else -> tokens.toString()
}
