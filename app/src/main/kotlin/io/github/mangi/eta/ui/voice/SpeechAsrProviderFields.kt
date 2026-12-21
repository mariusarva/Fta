package io.github.mangi.eta.ui.voice

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.data.model.FishAsrModel
import io.github.mangi.eta.data.model.MimoAsrLanguage
import io.github.mangi.eta.data.model.SpeechCredentialField
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.coui.CouiDropdownPreference
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.coui.CouiCardDivider as CouiDivider
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference

@Composable
internal fun MimoAsrConnectionSection(store: SpeechSettingsStore) {
    val config = store.settings.mimoAsr
    val languages = MimoAsrLanguage.entries
    val items = languages.map { language ->
        stringResource(
            when (language) {
                MimoAsrLanguage.AUTO -> R.string.speech_language_auto
                MimoAsrLanguage.CHINESE -> R.string.speech_language_chinese
                MimoAsrLanguage.ENGLISH -> R.string.speech_language_english
            },
        )
    }
    val onLanguageChange: (Int) -> Unit = { index ->
        languages.getOrNull(index)?.let {
            store.edit(store.settings.copy(mimoAsr = config.copy(language = it)))
        }
    }
    SpeechApiKeyConnectionSection(
        baseUrl = config.baseUrl,
        apiKey = store.credentials.mimoAsr,
        onBaseUrl = { store.edit(store.settings.copy(mimoAsr = config.copy(baseUrl = it))) },
        onApiKey = { store.credential(SpeechCredentialField.MIMO_ASR, it) },
        note = stringResource(R.string.speech_mimo_asr_connection_note),
    ) {
        when (LocalUiStyle.current) {
            AppearanceUiStyle.COUI -> {
                CouiDropdownPreference(
                    title = stringResource(R.string.speech_recognition_language),
                    items = items,
                    selectedIndex = config.language.ordinal,
                    onSelectedIndexChange = onLanguageChange,
                )
                CouiDivider()
            }
            AppearanceUiStyle.MIUIX -> {
                GlassDropdownPreference(
                    title = stringResource(R.string.speech_recognition_language),
                    items = items,
                    selectedIndex = config.language.ordinal,
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = onLanguageChange,
                )
            }
        }
    }
}

@Composable
internal fun DeepSeekAsrConnectionSection(store: SpeechSettingsStore) {
    val config = store.settings.deepseekAsr
    SpeechApiKeyConnectionSection(
        baseUrl = config.baseUrl,
        apiKey = store.credentials.deepseekAsr,
        onBaseUrl = { store.edit(store.settings.copy(deepseekAsr = config.copy(baseUrl = it))) },
        onApiKey = { store.credential(SpeechCredentialField.DEEPSEEK_ASR, it) },
        note = stringResource(
            if (store.hasProviderDeepSeekKey) {
                R.string.speech_deepseek_asr_connection_note_with_provider
            } else {
                R.string.speech_deepseek_asr_connection_note
            },
        ),
    )
}

@Composable
internal fun FishAsrConnectionSection(store: SpeechSettingsStore) {
    val config = store.settings.fishAsr
    val items = FishAsrModel.entries.map { it.apiId }
    SpeechApiKeyConnectionSection(
        baseUrl = config.baseUrl,
        apiKey = store.credentials.fishAsr,
        onBaseUrl = { store.edit(store.settings.copy(fishAsr = config.copy(baseUrl = it))) },
        onApiKey = { store.credential(SpeechCredentialField.FISH_ASR, it) },
        note = "填写 Fish Audio 控制台生成的 API Key；录音整段上传到 /v1/asr，单次上限 60 分钟。",
    ) {
        when (LocalUiStyle.current) {
            AppearanceUiStyle.COUI -> {
                CouiDropdownPreference(
                    title = stringResource(R.string.speech_tts_model),
                    items = items,
                    selectedIndex = config.model.ordinal,
                    onSelectedIndexChange = { index ->
                        FishAsrModel.entries.getOrNull(index)?.let {
                            store.edit(store.settings.copy(fishAsr = config.copy(model = it)))
                        }
                    },
                )
            }
            AppearanceUiStyle.MIUIX -> {
                GlassDropdownPreference(
                    title = stringResource(R.string.speech_tts_model),
                    items = items,
                    selectedIndex = config.model.ordinal,
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = { index ->
                        FishAsrModel.entries.getOrNull(index)?.let {
                            store.edit(store.settings.copy(fishAsr = config.copy(model = it)))
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun OpenAiAsrConnectionSection(store: SpeechSettingsStore) {
    val config = store.settings.openaiAsr
    SpeechApiKeyConnectionSection(
        baseUrl = config.baseUrl,
        apiKey = store.credentials.openaiAsr,
        onBaseUrl = { store.edit(store.settings.copy(openaiAsr = config.copy(baseUrl = it))) },
        onApiKey = { store.credential(SpeechCredentialField.OPENAI_ASR, it) },
        note = stringResource(R.string.speech_openai_asr_connection_note),
    )
}
