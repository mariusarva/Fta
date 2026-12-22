package io.github.mangi.eta.ui.screens.settings

import io.github.mangi.eta.agent.runtime.AgentExecutionService
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.magpie.MagpieExitService
import io.github.mangi.eta.agent.mcp.server.McpServerForegroundService
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiPageBottomSpacer
import io.github.mangi.eta.ui.components.coui.CouiScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiSectionTitle
import io.github.mangi.eta.ui.icon.AppIconCatalog
import io.github.mangi.eta.ui.icon.AppIconManager
import io.github.mangi.eta.ui.icon.AppIconPreset
import io.github.mangi.eta.ui.icon.CustomShortcutHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Camera1
import top.yukonga.miuix.kmp.icon.symbol.Ok

/** 桌面图标与自定义快捷方式设置页（移植自 eta-flat）。 */
@Composable
internal fun AppIconSettingsScreen(
    onBack: () -> Unit,
) {
    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> AppIconSettingsScreenCoui(onBack)
        AppearanceUiStyle.MIUIX -> AppIconSettingsScreenMiuix(onBack)
    }
}

@Composable
private fun AppIconSettingsScreenMiuix(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val appearance = LocalAppearanceSettings.current
    val scope = rememberCoroutineScope()
    var activeIconId by remember(appearance.appIconId) {
        mutableStateOf(AppIconManager.currentActiveId(context, appearance.appIconId))
    }
    var customBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val shortcutNameState = remember { TextFieldState(context.getString(R.string.app_name)) }
    val listState = rememberLazyListState()
    // 键盘弹起时列表视口被压缩（MiuixScaffoldPage 内已 imePadding），
    // 这里再把列表滚到末尾，保证底部的「APP 名字」输入框一定露在键盘上方。
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible) {
        if (imeVisible) {
            val last = listState.layoutInfo.totalItemsCount - 1
            if (last >= 0) listState.animateScrollToItem(last)
        }
    }

    val handleSelectedUri: (android.net.Uri?) -> Unit = { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    CustomShortcutHelper.loadSquareShortcutBitmap(context, uri)
                }
                if (bmp != null) {
                    customBitmap = bmp
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.app_icon_custom_load_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> handleSelectedUri(uri) }

    val fallbackPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> handleSelectedUri(uri) }

    fun switchIcon(iconId: String) {
        if (iconId == activeIconId) return
        val ok = AppIconManager.applyIcon(context, iconId)
        if (ok) {
            activeIconId = iconId
            scope.launch {
                AppearanceSettingsRepository.update { it.copy(appIconId = iconId) }
            }
            MagpieExitService.onAppIconChanged()
            AgentExecutionService.onAppIconChanged()
            // MCP 常驻前台通知同样跟随预设，这里让它重发一次（服务在跑才生效）
            McpServerForegroundService.refresh()
            Toast.makeText(
                context,
                context.getString(R.string.app_icon_switched_toast),
                Toast.LENGTH_LONG,
            ).show()
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.app_icon_switch_failed_toast),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.app_icon_settings_title),
        onBack = onBack,
        listState = listState,
    ) {
        item(key = "icon_presets") {
            SmallTitle(text = stringResource(R.string.app_icon_presets_section))
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppIconCatalog.presets.chunked(4).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowPresets.forEach { preset ->
                                AppIconGridTile(
                                    preset = preset,
                                    selected = preset.id == activeIconId,
                                    onClick = { switchIcon(preset.id) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(4 - rowPresets.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.app_icon_presets_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }

        item(key = "icon_custom_shortcut") {
            SmallTitle(text = stringResource(R.string.app_icon_custom_section))
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val previewShape = RoundedCornerShape(18.dp)
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(previewShape)
                                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                .border(0.8.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f), previewShape)
                                .clickable {
                                    runCatching {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    }.onFailure {
                                        fallbackPicker.launch(arrayOf("image/*"))
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            val bmp = customBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = rememberSymbolVector(MiuixIcons.Symbol.Camera1),
                                    contentDescription = null,
                                    modifier = Modifier.size(26.dp),
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_icon_custom_pick_title),
                                style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.app_icon_custom_pick_summary),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = stringResource(R.string.app_icon_pick_from_gallery),
                            onClick = {
                                runCatching {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                }.onFailure {
                                    fallbackPicker.launch(arrayOf("image/*"))
                                }
                            },
                        )
                        TextButton(
                            text = stringResource(R.string.app_icon_pick_fallback),
                            onClick = { fallbackPicker.launch(arrayOf("image/*")) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    GlassTextField(
                        state = shortcutNameState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = stringResource(R.string.app_icon_custom_name_hint),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    TextButton(
                        text = stringResource(R.string.app_icon_custom_pin_action),
                        enabled = customBitmap != null,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            val bmp = customBitmap ?: return@TextButton
                            val ok = CustomShortcutHelper.pinCustomShortcut(
                                context = context,
                                label = shortcutNameState.text.toString(),
                                iconBitmap = bmp,
                            )
                            Toast.makeText(
                                context,
                                context.getString(
                                    if (ok) R.string.app_icon_custom_pin_sent
                                    else R.string.app_icon_custom_pin_unsupported,
                                ),
                                Toast.LENGTH_LONG,
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppIconSettingsScreenCoui(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val appearance = LocalAppearanceSettings.current
    val scope = rememberCoroutineScope()
    var activeIconId by remember(appearance.appIconId) {
        mutableStateOf(AppIconManager.currentActiveId(context, appearance.appIconId))
    }
    var customBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val shortcutNameState = remember { TextFieldState(context.getString(R.string.app_name)) }

    val handleSelectedUri: (android.net.Uri?) -> Unit = { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    CustomShortcutHelper.loadSquareShortcutBitmap(context, uri)
                }
                if (bmp != null) {
                    customBitmap = bmp
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.app_icon_custom_load_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> handleSelectedUri(uri) }

    val fallbackPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> handleSelectedUri(uri) }

    fun switchIcon(iconId: String) {
        if (iconId == activeIconId) return
        val ok = AppIconManager.applyIcon(context, iconId)
        if (ok) {
            activeIconId = iconId
            scope.launch {
                AppearanceSettingsRepository.update { it.copy(appIconId = iconId) }
            }
            MagpieExitService.onAppIconChanged()
            AgentExecutionService.onAppIconChanged()
            // MCP 常驻前台通知同样跟随预设，这里让它重发一次（服务在跑才生效）
            McpServerForegroundService.refresh()
            Toast.makeText(
                context,
                context.getString(R.string.app_icon_switched_toast),
                Toast.LENGTH_LONG,
            ).show()
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.app_icon_switch_failed_toast),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    CouiScaffoldPage(
        title = stringResource(R.string.app_icon_settings_title),
        onBack = onBack,
    ) {
        CouiSectionTitle(text = stringResource(R.string.app_icon_presets_section))
            io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppIconCatalog.presets.chunked(4).forEach { rowPresets ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowPresets.forEach { preset ->
                                    AppIconGridTile(
                                        preset = preset,
                                        selected = preset.id == activeIconId,
                                        onClick = { switchIcon(preset.id) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(4 - rowPresets.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.app_icon_presets_hint),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

        CouiSectionTitle(text = stringResource(R.string.app_icon_custom_section))
            io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val previewShape = RoundedCornerShape(18.dp)
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(previewShape)
                                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                    .border(0.8.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f), previewShape)
                                    .clickable {
                                        runCatching {
                                            photoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                            )
                                        }.onFailure {
                                            fallbackPicker.launch(arrayOf("image/*"))
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                val bmp = customBitmap
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.matchParentSize(),
                                    )
                                } else {
                                    Icon(
                                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.Camera1),
                                        contentDescription = null,
                                        modifier = Modifier.size(26.dp),
                                        tint = MiuixTheme.colorScheme.primary,
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.app_icon_custom_pick_title),
                                    style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.app_icon_custom_pick_summary),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = stringResource(R.string.app_icon_pick_from_gallery),
                                onClick = {
                                    runCatching {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    }.onFailure {
                                        fallbackPicker.launch(arrayOf("image/*"))
                                    }
                                },
                            )
                            TextButton(
                                text = stringResource(R.string.app_icon_pick_fallback),
                                onClick = { fallbackPicker.launch(arrayOf("image/*")) },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        GlassTextField(
                            state = shortcutNameState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            label = stringResource(R.string.app_icon_custom_name_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        TextButton(
                            text = stringResource(R.string.app_icon_custom_pin_action),
                            enabled = customBitmap != null,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = {
                                val bmp = customBitmap ?: return@TextButton
                                val ok = CustomShortcutHelper.pinCustomShortcut(
                                    context = context,
                                    label = shortcutNameState.text.toString(),
                                    iconBitmap = bmp,
                                )
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        if (ok) R.string.app_icon_custom_pin_sent
                                        else R.string.app_icon_custom_pin_unsupported,
                                    ),
                                    Toast.LENGTH_LONG,
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        CouiPageBottomSpacer()
    }
}

@Composable
private fun AppIconGridTile(
    preset: AppIconPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var previewBitmap by remember(preset.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(preset.id) {
        previewBitmap = withContext(Dispatchers.IO) {
            AppIconCatalog.renderPreviewBitmap(context, preset)
        }
    }
    val primary = MiuixTheme.colorScheme.primary
    val tileShape = RoundedCornerShape(16.dp)
    val iconShape = RoundedCornerShape(15.dp)

    Column(
        modifier = modifier
            .clip(tileShape)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .padding(horizontal = 4.dp)
                .clip(iconShape)
                .border(
                    width = if (selected) 2.dp else 0.7.dp,
                    color = if (selected) primary else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    shape = iconShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = previewBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(preset.labelRes),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = rememberSymbolVector(MiuixIcons.Symbol.Ok),
                        contentDescription = null,
                        modifier = Modifier.size(11.dp),
                        tint = Color.White,
                    )
                }
            }
        }
        Text(
            text = stringResource(preset.labelRes),
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
