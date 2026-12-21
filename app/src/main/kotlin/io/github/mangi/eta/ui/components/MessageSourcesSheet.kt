package io.github.mangi.eta.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.coui.CouiBottomSheet
import io.github.mangi.eta.ui.components.coui.CouiPageDefaults
import io.github.mangi.eta.ui.components.coui.CouiText
import io.github.mangi.eta.ui.components.coui.CouiTextKind
import io.github.mangi.eta.ui.components.chat.shell.resolveChatPopoverControlAlpha
import io.github.mangi.eta.ui.model.MessageSourceUi
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn

/**
 * 回答底部的来源胶囊：正文保持干净不插角标，点这里呼出抽屉看完整来源。
 *
 * 旧实现是把 `[[1]](url)` 直接插进正文，复制正文会带出一串链接；
 * 现在来源只作为结构化数据挂在消息上，由这个胶囊单独入口展示。
 */
@Composable
internal fun MessageSourcesPill(
    messageId: String,
    sources: List<MessageSourceUi>,
    modifier: Modifier = Modifier,
) {
    if (sources.isEmpty()) return
    var showSheet by rememberSaveable(messageId) { mutableStateOf(false) }
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val shape = RoundedCornerShape(percent = 50)
    // 胶囊底色接入聊天背景透明度：无背景／SOLID_CARD 保持原实色，
    // TRANSLUCENT_CARD 时按 cardAlpha 透出壁纸；MIUIX 与 COUI 两套配色同一处理。
    val controlAlpha = resolveChatPopoverControlAlpha(LocalAppearanceSettings.current.chatBackground)
    val containerBase = if (isCoui) {
        CouiPageDefaults.themeColors().card
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    val container = if (controlAlpha >= 0.999f) {
        containerBase
    } else {
        containerBase.copy(alpha = containerBase.alpha * controlAlpha)
    }
    val contentTint = if (isCoui) {
        CouiPageDefaults.themeColors().summary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }

    Row(
        modifier = modifier
            .height(28.dp)
            .clip(shape)
            .background(container, shape)
            .clickable { showSheet = true }
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = rememberSymbolVector(MiuixIcons.Symbol.GlobalVpn),
            contentDescription = null,
            modifier = Modifier.size(13.dp),
            tint = contentTint.copy(alpha = 0.78f),
        )
        Text(
            text = stringResource(R.string.chat_sources_pill, sources.size),
            style = MiuixTheme.textStyles.footnote1.copy(
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = contentTint,
            maxLines = 1,
        )
        Icon(
            imageVector = rememberSymbolVector(MiuixIcons.Symbol.ChevronForward),
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = contentTint.copy(alpha = 0.52f),
        )
    }

    val title = stringResource(R.string.chat_sources_sheet_title, sources.size)
    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> CouiBottomSheet(
            show = showSheet,
            title = title,
            onDismissRequest = { showSheet = false },
        ) {
            MessageSourcesSheetContent(sources = sources)
        }
        AppearanceUiStyle.MIUIX -> GlassBottomSheet(
            show = showSheet,
            backdrop = currentGlassOverlayBackdrop(),
            progressiveBlur = LocalAppearanceSettings.current.progressiveBlurEnabled,
            title = title,
            onDismissRequest = { showSheet = false },
        ) { innerPadding ->
            MessageSourcesSheetContent(sources = sources, contentPadding = innerPadding)
        }
    }
}

@Composable
private fun MessageSourcesSheetContent(
    sources: List<MessageSourceUi>,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val primary = if (isCoui) CouiPageDefaults.themeColors().title else MiuixTheme.colorScheme.onSurface
    val secondary = if (isCoui) {
        CouiPageDefaults.themeColors().summary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val divider = if (isCoui) {
        CouiPageDefaults.themeColors().divider
    } else {
        MiuixTheme.colorScheme.dividerLine
    }
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(contentPadding)
            .padding(bottom = 12.dp),
    ) {
        sources.forEachIndexed { index, source ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { openSource(context, source.url) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(secondary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = secondary,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = source.title.ifBlank { source.host.ifBlank { source.url } },
                        style = MiuixTheme.textStyles.body1.copy(fontSize = 15.sp),
                        color = primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val host = source.host
                    if (host.isNotBlank() && source.title.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = host,
                            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                            color = secondary.copy(alpha = 0.82f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Forward),
                    contentDescription = stringResource(R.string.chat_sources_open_desc),
                    modifier = Modifier.size(15.dp),
                    tint = secondary.copy(alpha = 0.6f),
                )
            }
            if (index < sources.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 50.dp, end = 16.dp),
                    thickness = 0.5.dp,
                    color = divider.copy(alpha = 0.4f),
                )
            }
        }
    }
}

private fun openSource(context: android.content.Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(
            context,
            context.getString(R.string.chat_sources_open_failed),
            Toast.LENGTH_SHORT,
        ).show()
    }
}
