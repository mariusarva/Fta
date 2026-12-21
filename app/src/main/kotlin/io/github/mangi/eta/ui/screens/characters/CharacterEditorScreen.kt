package io.github.mangi.eta.ui.screens.characters

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.CharacterLibraryStore
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.MiuixTopBarActionButton
import io.github.mangi.eta.ui.components.coui.CouiButton
import io.github.mangi.eta.ui.components.coui.CouiButtonRole
import io.github.mangi.eta.ui.components.coui.CouiLazyScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiPageDefaults
import io.github.mangi.eta.ui.components.coui.CouiPreference
import io.github.mangi.eta.ui.components.coui.CouiPreferenceGroup
import io.github.mangi.eta.ui.components.coui.CouiSectionTitle
import io.github.mangi.eta.ui.components.coui.CouiTextField
import io.github.mangi.eta.ui.components.coui.CouiTopAppBarIconButton
import io.github.mangi.eta.ui.components.rememberDraftTextFieldState
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.agent.voice.SystemTtsVoiceOption
import io.github.mangi.eta.agent.voice.listSystemTtsVoices
import io.github.mangi.eta.ui.components.EtaGlassSpinnerPreference
import io.github.mangi.eta.ui.components.coui.CouiDropdownPreference
import top.yukonga.miuix.kmp.basic.DropdownItem
import androidx.compose.runtime.collectAsState
import io.github.mangi.eta.data.model.TtsProvider
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.provider.SpeechModelCatalog
import io.github.mangi.eta.data.provider.SpeechVoiceCatalog
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import io.github.mangi.eta.ui.voice.label
import top.yukonga.miuix.kmp.icon.symbol.Ok
import io.github.mangi.eta.ui.components.rememberSymbolVector
import top.yukonga.miuix.kmp.icon.symbol.Close1

@Composable
internal fun CharacterEditorScreen(
    id: String?,
    store: CharacterLibraryStore,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    var worldbookExpanded by rememberSaveable { mutableStateOf(false) }
    var worldbookEntry by rememberSaveable { mutableStateOf<Int?>(null) }
    val card = store.draft
    val pageTitle = stringResource(if (id == null) R.string.character_action_create else R.string.character_action_edit)
    val saveActionDesc = stringResource(R.string.character_action_save)
    val canSave = !store.busy && store.draftName.isNotBlank()
    val uiStyle = LocalUiStyle.current

    val listContent: LazyListScope.() -> Unit = {
        if (card == null) {
            item {
                CharacterPageMessage(
                    stringResource(if (store.busy) R.string.character_editor_loading else R.string.character_editor_load_failed),
                )
            }
        } else {
            item(key = "name") { CharacterTextField(stringResource(R.string.character_field_name), store.draftName, store::updateName, !store.busy, singleLine = true) }
            item(key = "description-title") { CharacterSectionHeader(stringResource(R.string.character_section_description)) }
            item(key = "description") { CharacterTextField(stringResource(R.string.character_field_description_label), card.description, { value -> store.updateDraft { it.withEdits(description = value) } }, !store.busy, minLines = 5) }
            item(key = "greeting-title") { CharacterSectionHeader(stringResource(R.string.character_section_greetings)) }
            item(key = "greeting") { CharacterTextField(stringResource(R.string.character_greeting_default), card.firstMessage, { value -> store.updateDraft { it.withEdits(firstMessage = value) } }, !store.busy) }
            itemsIndexed(card.alternateGreetings, key = { index, _ -> "alternate-$index" }) { index, value ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        CharacterTextField(
                            label = stringResource(R.string.character_greeting_numbered, index + 2),
                            value = value,
                            onChange = { updated ->
                                store.updateDraft { it.withEdits(alternateGreetings = it.alternateGreetings.toMutableList().apply { this[index] = updated }) }
                            },
                            enabled = !store.busy,
                            minLines = 2,
                        )
                    }
                    IconButton(
                        onClick = {
                            store.updateDraft { it.withEdits(alternateGreetings = it.alternateGreetings.filterIndexed { i, _ -> i != index }) }
                        },
                        enabled = !store.busy,
                        minWidth = 36.dp,
                        minHeight = 36.dp,
                    ) {
                        Icon(
                            imageVector = rememberSymbolVector(MiuixIcons.Symbol.Close1),
                            contentDescription = stringResource(R.string.character_greeting_remove),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            item(key = "add-greeting") {
                val addGreetingText = stringResource(R.string.character_greeting_add_alternate)
                val onAddGreeting: () -> Unit = {
                    store.updateDraft { it.withEdits(alternateGreetings = it.alternateGreetings + "") }
                }
                if (uiStyle == AppearanceUiStyle.COUI) {
                    CouiButton(
                        text = addGreetingText,
                        onClick = onAddGreeting,
                        enabled = !store.busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 6.dp),
                    )
                } else {
                    TextButton(
                        text = addGreetingText,
                        onClick = onAddGreeting,
                        enabled = !store.busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            item(key = "advanced") {
                val advancedTitle = stringResource(R.string.character_editor_advanced_title)
                val advancedSummary = stringResource(R.string.character_editor_advanced_summary)
                if (uiStyle == AppearanceUiStyle.COUI) {
                    CouiPreferenceGroup {
                        item {
                            CouiPreference(
                                title = advancedTitle,
                                summary = advancedSummary,
                                onClick = { advanced = !advanced },
                            )
                        }
                    }
                } else {
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        ArrowPreference(
                            title = advancedTitle,
                            summary = advancedSummary,
                            onClick = { advanced = !advanced },
                        )
                    }
                }
            }
            if (advanced) {
                item(key = "personality") { CharacterTextField(stringResource(R.string.character_field_personality), card.personality, { value -> store.updateDraft { it.withEdits(personality = value) } }, !store.busy) }
                item(key = "scenario") { CharacterTextField(stringResource(R.string.character_field_scenario), card.scenario, { value -> store.updateDraft { it.withEdits(scenario = value) } }, !store.busy) }
                item(key = "examples") { CharacterTextField(stringResource(R.string.character_field_example_messages), card.exampleMessages, { value -> store.updateDraft { it.withEdits(exampleMessages = value) } }, !store.busy, minLines = 4) }
                item(key = "prompts-title") { CharacterSectionHeader(stringResource(R.string.character_section_prompts)) }
                item(key = "system") { CharacterTextField(stringResource(R.string.character_field_system_prompt), card.systemPrompt, { value -> store.updateDraft { it.withEdits(systemPrompt = value) } }, !store.busy) }
                item(key = "post-history") { CharacterTextField(stringResource(R.string.character_field_post_history_instructions), card.postHistoryInstructions, { value -> store.updateDraft { it.withEdits(postHistoryInstructions = value) } }, !store.busy) }
                item(key = "credits-title") { CharacterSectionHeader(stringResource(R.string.character_section_credits)) }
                item(key = "creator-notes") { CharacterTextField(stringResource(R.string.character_field_creator_notes), card.creatorNotes, { value -> store.updateDraft { it.withEdits(creatorNotes = value) } }, !store.busy) }
                item(key = "tags") { CharacterTextField(stringResource(R.string.character_field_tags), card.tags.joinToString("\n"), { value -> store.updateDraft { it.withEdits(tags = value.lines()) } }, !store.busy) }
                item(key = "creator") { CharacterTextField(stringResource(R.string.character_field_creator), card.creator, { value -> store.updateDraft { it.withEdits(creator = value) } }, !store.busy, singleLine = true) }
                item(key = "version") { CharacterTextField(stringResource(R.string.character_field_version), card.version, { value -> store.updateDraft { it.withEdits(version = value) } }, !store.busy, singleLine = true) }
                characterWorldbookEditor(
                    store = store,
                    expanded = worldbookExpanded,
                    expandedEntry = worldbookEntry,
                    onToggleExpanded = { worldbookExpanded = !worldbookExpanded },
                    onExpandEntry = { worldbookEntry = it },
                )
                item(key = "compatibility") { CharacterPageMessage(stringResource(R.string.character_editor_compatibility_note)) }
            }
            item(key = "voice") { CharacterVoiceField(store) }
            item(key = "save") {
                val saveText = stringResource(if (store.busy) R.string.character_editor_processing else R.string.character_action_save)
                if (uiStyle == AppearanceUiStyle.COUI) {
                    CouiButton(
                        text = saveText,
                        onClick = { store.saveEditor(onSaved) },
                        enabled = canSave,
                        role = CouiButtonRole.Primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 12.dp),
                    )
                } else {
                    TextButton(
                        text = saveText,
                        onClick = { store.saveEditor(onSaved) },
                        enabled = canSave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }

    when (uiStyle) {
        AppearanceUiStyle.COUI -> {
            CouiLazyScaffoldPage(
                title = pageTitle,
                onBack = onBack,
                actions = {
                    CouiTopAppBarIconButton(
                        icon = rememberSymbolVector(MiuixIcons.Symbol.Ok),
                        contentDescription = saveActionDesc,
                        enabled = canSave,
                        onClick = { store.saveEditor(onSaved) },
                    )
                },
                content = { listContent() },
            )
        }
        AppearanceUiStyle.MIUIX -> {
            MiuixScaffoldPage(
                title = pageTitle,
                onBack = onBack,
                modifier = Modifier.imePadding(),
                actions = {
                    MiuixTopBarActionButton(
                        icon = rememberSymbolVector(MiuixIcons.Symbol.Ok),
                        contentDescription = saveActionDesc,
                        enabled = canSave,
                        onClick = { store.saveEditor(onSaved) },
                    )
                },
                content = listContent,
            )
        }
    }
}

@Composable
internal fun CharacterTextField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    singleLine: Boolean = false,
    minLines: Int = 2,
    inGroup: Boolean = false,
) {
    val fieldState = rememberDraftTextFieldState(value, onChange)
    when (LocalUiStyle.current) {
        AppearanceUiStyle.COUI -> {
            val fieldContent: @Composable () -> Unit = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CouiPageDefaults.rowPadding, vertical = 8.dp),
                ) {
                    CouiTextField(
                        state = fieldState,
                        label = label,
                        enabled = enabled,
                        singleLine = singleLine,
                        minLines = if (singleLine) 1 else minLines,
                        maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                    )
                }
            }
            if (inGroup) {
                fieldContent()
            } else {
                CouiPreferenceGroup {
                    item {
                        fieldContent()
                    }
                }
            }
        }
        AppearanceUiStyle.MIUIX -> {
            TextField(
                state = fieldState,
                lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minHeightInLines = minLines),
                label = label,
                useLabelAsPlaceholder = !singleLine,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
internal fun CharacterVoiceField(store: CharacterLibraryStore) {
    val card = store.draft ?: return
    val context = LocalContext.current
    val voice = card.voiceId.orEmpty()
    // 未设服务商时按全局当前服务商显示，符合「跟随全局」的直觉。
    val globalSettings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsState(initial = null)
    val providerName = card.voiceProvider ?: globalSettings?.tts?.name.orEmpty()
    val provider = TtsProvider.entries.firstOrNull { it.name == providerName }
    val uiStyle = LocalUiStyle.current

    CharacterSectionHeader(stringResource(R.string.character_section_voice))
    // 服务商下拉：与设置页「语音播报」同一套枚举，选完再选该家的音色。
    val providerLabels = listOf(stringResource(R.string.character_voice_follow_global)) +
        TtsProvider.entries.filter { it != TtsProvider.NONE }.map { it.label() }
    val providerIndex = if (card.voiceProvider == null) 0 else {
        TtsProvider.entries.filter { it != TtsProvider.NONE }.indexOf(provider).let { if (it >= 0) it + 1 else 0 }
    }
    val onProviderSelected: (Int) -> Unit = { index ->
        if (index == 0) {
            store.updateDraft { it.withVoice(null, null) }
        } else {
            val picked = TtsProvider.entries.filter { it != TtsProvider.NONE }.getOrNull(index - 1)
            // 换服务商时旧音色 id 一定不匹配，清空让用户重新选。
            if (picked != null) store.updateDraft { it.withVoice(null, picked.name) }
        }
    }
    if (uiStyle == AppearanceUiStyle.COUI) {
        CouiDropdownPreference(
            title = stringResource(R.string.character_field_voice_provider),
            items = providerLabels,
            selectedIndex = providerIndex,
            onSelectedIndexChange = onProviderSelected,
        )
    } else {
        EtaGlassSpinnerPreference(
            title = stringResource(R.string.character_field_voice_provider),
            items = providerLabels.map { DropdownItem(text = it) },
            selectedIndex = providerIndex,
            onSelectedIndexChange = onProviderSelected,
        )
    }

    // 该服务商下的音色候选：系统 TTS 枚举引擎音色，其余用设置页同一套预设列表。
    var systemVoices by remember { mutableStateOf<List<SystemTtsVoiceOption>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(provider) {
        if (provider != TtsProvider.SYSTEM) {
            systemVoices = emptyList()
            loading = false
            failed = false
            return@LaunchedEffect
        }
        loading = true
        failed = false
        systemVoices = runCatching { listSystemTtsVoices(context) }
            .onFailure { failed = true }
            .getOrDefault(emptyList())
        loading = false
    }
    val presetIds: List<Pair<String, String>> = when (provider) {
        null, TtsProvider.NONE -> emptyList()
        TtsProvider.SYSTEM -> systemVoices.map { it.name to it.label }
        else -> SpeechVoiceCatalog.presetsForGroup(
            SpeechModelCatalog.resolveTts(SpeechSettings(tts = provider)).voiceGroup,
        ).map { it.id to stringResource(it.name) }
    }
    when {
        provider == null || provider == TtsProvider.NONE -> CharacterPageMessage(
            stringResource(R.string.character_voice_follow_global_hint),
        )
        provider == TtsProvider.SYSTEM && loading -> CharacterPageMessage(
            stringResource(R.string.character_voice_loading),
        )
        provider == TtsProvider.SYSTEM && failed -> CharacterPageMessage(
            stringResource(R.string.character_voice_load_failed),
        )
        provider == TtsProvider.SYSTEM && systemVoices.isEmpty() -> CharacterPageMessage(
            stringResource(R.string.character_voice_empty),
        )
        else -> {
            val customLabel = stringResource(R.string.character_voice_custom)
            val labels = presetIds.map { it.second } + customLabel
            val selectedIndex = presetIds.indexOfFirst { it.first == voice }.takeIf { it >= 0 } ?: presetIds.size
            val onSelect: (Int) -> Unit = { index ->
                val picked = presetIds.getOrNull(index)
                // 选「自定义」时保留当前值不动，让下面的输入框接管。
                if (picked != null) {
                    store.updateDraft { it.withVoice(picked.first, provider.name) }
                }
            }
            if (uiStyle == AppearanceUiStyle.COUI) {
                CouiDropdownPreference(
                    title = stringResource(R.string.character_field_voice),
                    items = labels,
                    selectedIndex = selectedIndex,
                    onSelectedIndexChange = onSelect,
                )
            } else {
                EtaGlassSpinnerPreference(
                    title = stringResource(R.string.character_field_voice),
                    items = labels.map { DropdownItem(text = it) },
                    selectedIndex = selectedIndex,
                    onSelectedIndexChange = onSelect,
                )
            }
        }
    }
    CharacterTextField(
        label = stringResource(R.string.character_field_voice),
        value = voice,
        onChange = { value -> store.updateDraft { it.withVoice(value, card.voiceProvider) } },
        enabled = !store.busy,
        singleLine = true,
        minLines = 1,
    )
    CharacterPageMessage(stringResource(R.string.character_voice_hint))
}

@Composable
internal fun CharacterSectionHeader(text: String) {
    if (LocalUiStyle.current == AppearanceUiStyle.COUI) {
        CouiSectionTitle(text = text)
    } else {
        SmallTitle(text)
    }
}

@Composable
internal fun CharacterFieldGroupLabel(text: String) {
    if (LocalUiStyle.current == AppearanceUiStyle.COUI) {
        CouiSectionTitle(text = text)
    } else {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp),
        )
    }
}
