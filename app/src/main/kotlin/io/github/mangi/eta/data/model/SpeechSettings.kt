package io.github.mangi.eta.data.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

private const val MIMO_SPEECH_BASE_URL = "https://api.xiaomimimo.com/v1"
private const val DEEPSEEK_SPEECH_BASE_URL = "https://api.deepseek.com"
private const val FISH_SPEECH_BASE_URL = "https://api.fish.audio"
private const val OPENAI_SPEECH_BASE_URL = "https://api.openai.com/v1"

internal const val DEFAULT_GEMINI_TTS_MODEL_ID = "gemini-3.8-flash-tts"
internal const val DEFAULT_MINIMAX_TTS_MODEL_ID = "speech-2.8-turbo"
internal const val DEFAULT_MIMO_ASR_MODEL_ID = "mimo-v2.5-asr"
internal const val DEFAULT_MIMO_TTS_MODEL_ID = "mimo-v2.5-tts"
internal const val DEFAULT_OPENAI_ASR_MODEL_ID = "gpt-transcribe"
internal const val DEFAULT_OPENAI_TTS_MODEL_ID = "gpt-4o-mini-tts"

@Serializable
enum class AsrProvider { QWEN_REALTIME, QWEN_FLASH, QWEN_FILE, DOUBAO, MIMO, SHERPA_NCNN, QWEN3_LOCAL, LOCAL, DEEPSEEK, FISH, SYSTEM, OPENAI_COMPATIBLE;

    /** 保留旧枚举名与序数可读，新 UI 只提供 LOCAL。 */
    val canonical: AsrProvider get() = when (this) {
        SHERPA_NCNN, QWEN3_LOCAL -> LOCAL
        else -> this
    }
    val isLocal: Boolean get() = canonical == LOCAL
    companion object { val selectable: List<AsrProvider> = entries.filter { it == it.canonical } }
}

@Serializable
enum class TtsProvider { NONE, QWEN, DOUBAO, GEMINI, MINIMAX, MIMO, SYSTEM, DEEPSEEK, FISH, OPENAI_COMPATIBLE }

@Serializable
enum class SpeechRegion { BEIJING, SINGAPORE }

@Serializable
data class QwenSpeechConfig(
    val region: SpeechRegion = SpeechRegion.BEIJING,
    val baseUrl: String = "",
    /** 千问实时识别或千问播报的主模型 ID；留空表示跟随预设默认。 */
    val model: String = "",
    /** 千问播报的实时 WebSocket 模型 ID 覆写；留空时由所选预设配对决定。 */
    val streamModel: String = "",
    /** 千问短音频识别模型 ID，与实时识别独立保存以免切换模式时互相覆盖。 */
    val flashModel: String = "",
    /** 千问异步文件转写模型 ID，与实时和短音频识别独立保存。 */
    val fileModel: String = "",
) {
    fun endpoint(): String = baseUrl.trim().trimEnd('/').ifEmpty {
        if (region == SpeechRegion.BEIJING) "https://dashscope.aliyuncs.com"
        else "https://dashscope-intl.aliyuncs.com"
    }
}

@Serializable
enum class MimoAsrLanguage(val apiId: String) {
    AUTO("auto"),
    CHINESE("zh"),
    ENGLISH("en"),
}

@Serializable
data class MimoAsrConfig(
    val baseUrl: String = MIMO_SPEECH_BASE_URL,
    val language: MimoAsrLanguage = MimoAsrLanguage.AUTO,
    val model: String = DEFAULT_MIMO_ASR_MODEL_ID,
)

@Serializable
data class DoubaoSpeechConfig(
    val baseUrl: String = "https://openspeech.bytedance.com",
    val legacyAuth: Boolean = false,
    val appId: String = "",
    /** 请求头 X-Api-Resource-Id；留空时由所选默认预设提供。 */
    val resourceId: String = "",
    /** 可选子模型标识：TTS 对应 req_params.model，ASR 对应 request.model_name。 */
    val model: String = "",
)

/**
 * 兼容旧版以闭集枚举名落盘的模型字段（如 FLASH / TURBO），升级后按开放模型 ID 字符串持久化，
 * 避免新模型发布时必须修改客户端枚举。
 */
internal open class LegacyMappedModelIdSerializer(
    serialName: String,
    private val legacyMapping: Map<String, String>,
) : KSerializer<String> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(serialName, PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        val raw = decoder.decodeString().trim()
        return legacyMapping[raw] ?: raw
    }

    override fun serialize(encoder: Encoder, value: String) {
        val trimmed = value.trim()
        encoder.encodeString(legacyMapping[trimmed] ?: trimmed)
    }
}

internal object GeminiTtsModelIdSerializer : LegacyMappedModelIdSerializer(
    serialName = "GeminiTtsModelId",
    legacyMapping = mapOf(
        "FLASH" to "gemini-3.8-flash-tts",
        "FLASH_LITE" to "gemini-3.8-flash-lite-tts",
    ),
)

internal object MiniMaxTtsModelIdSerializer : LegacyMappedModelIdSerializer(
    serialName = "MiniMaxTtsModelId",
    legacyMapping = mapOf(
        "TURBO" to "speech-2.8-turbo",
        "HD" to "speech-2.8-hd",
    ),
)

@Serializable
data class GeminiTtsConfig(
    val baseUrl: String = "https://generativelanguage.googleapis.com",
    @Serializable(with = GeminiTtsModelIdSerializer::class)
    val model: String = DEFAULT_GEMINI_TTS_MODEL_ID,
    val voice: String = "Kore",
    val style: String = "",
)

@Serializable
data class MiniMaxTtsConfig(
    val baseUrl: String = "https://api.minimax.cn",
    @Serializable(with = MiniMaxTtsModelIdSerializer::class)
    val model: String = DEFAULT_MINIMAX_TTS_MODEL_ID,
    val voice: String = "female-chengshu",
    val speed: Float = 1f,
)

@Serializable
data class MimoTtsConfig(
    val baseUrl: String = MIMO_SPEECH_BASE_URL,
    val voice: String = "mimo_default",
    val style: String = "",
    val model: String = DEFAULT_MIMO_TTS_MODEL_ID,
)

@Serializable
data class DeepSeekAsrConfig(
    val baseUrl: String = DEEPSEEK_SPEECH_BASE_URL,
)

/** Fish Audio 识别模型走请求头 model；transcribe-1 为旧模型，2026-12-31 停用。 */
@Serializable
enum class FishAsrModel(val apiId: String) {
    TRANSCRIBE_2_PRO("transcribe-2-pro"),
    TRANSCRIBE_1_PRO("transcribe-1-pro"),
    TRANSCRIBE_1("transcribe-1"),
}

@Serializable
data class FishAsrConfig(
    val baseUrl: String = FISH_SPEECH_BASE_URL,
    val model: FishAsrModel = FishAsrModel.TRANSCRIBE_2_PRO,
)

@Serializable
data class DeepSeekTtsConfig(
    val baseUrl: String = DEEPSEEK_SPEECH_BASE_URL,
    val voice: String = "stella",
    val filterMarkdown: Boolean = true,
)

@Serializable
data class OpenAiCompatibleAsrConfig(
    val baseUrl: String = OPENAI_SPEECH_BASE_URL,
    val model: String = DEFAULT_OPENAI_ASR_MODEL_ID,
    /** 可选 ISO-639-1 语言代码（如 zh、en）；留空由服务端自动检测。 */
    val language: String = "",
)

@Serializable
data class OpenAiCompatibleTtsConfig(
    val baseUrl: String = OPENAI_SPEECH_BASE_URL,
    val model: String = DEFAULT_OPENAI_TTS_MODEL_ID,
    val voice: String = "alloy",
    val speed: Float = 1f,
    val instructions: String = "",
)

/** Fish Audio 模型走请求头 model；s3-pro-free / s2.1-pro-free 为免费开发者档。 */
@Serializable
enum class FishTtsModel(val apiId: String) {
    S3_PRO_FREE("s3-pro-free"),
    S3_PRO("s3-pro"),
    S2_1_PRO("s2.1-pro"),
    S2_1_PRO_FREE("s2.1-pro-free"),
    DRAMA_3("drama-3"),
    S2_PRO("s2-pro"),
    S1("s1"),
}

@Serializable
data class FishTtsConfig(
    val baseUrl: String = FISH_SPEECH_BASE_URL,
    val model: FishTtsModel = FishTtsModel.S3_PRO_FREE,
    /** Fish 控制台音色模型的 reference_id。 */
    val voice: String = "",
)

@Serializable
data class SpeechOssConfig(
    val region: String = "cn-beijing",
    val endpoint: String = "https://oss-cn-beijing.aliyuncs.com",
    val bucket: String = "",
    val prefix: String = "eta-speech/",
)

/** 纯离线 Android TTS：引擎留空表示系统默认，不做任何云端回退。 */
@Serializable
data class SystemTtsConfig(
    val engine: String = "",
    val language: String = "zh-CN",
    val rate: Float = 1f,
    val pitch: Float = 1f,
    /** 显式开启；false 时保留旧设置的严格离线元数据校验。 */
    val useSystemDefault: Boolean = false,
    /**
     * 指定音色名（TextToSpeech Voice.name）；留空表示按语言自动挑第一个已安装的离线音色。
     * 角色卡音色覆盖系统 TTS 时写这里——系统音色的唯一稳定标识就是 name。
     */
    val voiceName: String = "",
)

@Serializable
data class SpeechSettings(
    val asr: AsrProvider = AsrProvider.QWEN_REALTIME,
    val tts: TtsProvider = TtsProvider.NONE,
    val autoSpeak: Boolean = false,
    /** 聊天页回答完成后自动朗读最终回答；与助手浮窗的自动播报分开保存。 */
    val chatAutoSpeak: Boolean = false,
    val language: String = "",
    val qwenAsr: QwenSpeechConfig = QwenSpeechConfig(),
    val qwenTts: QwenSpeechConfig = QwenSpeechConfig(),
    val doubaoAsr: DoubaoSpeechConfig = DoubaoSpeechConfig(),
    val doubaoTts: DoubaoSpeechConfig = DoubaoSpeechConfig(),
    val qwenVoice: String = "Cherry",
    val doubaoVoice: String = "zh_female_vv_uranus_bigtts",
    val geminiTts: GeminiTtsConfig = GeminiTtsConfig(),
    val minimaxTts: MiniMaxTtsConfig = MiniMaxTtsConfig(),
    val oss: SpeechOssConfig = SpeechOssConfig(),
    /** 助手浮窗停顿多久后自动发送；0 表示只在用户点击完成或松手时发送。 */
    val autoSendSilenceMs: Int = DEFAULT_AUTO_SEND_SILENCE_MS,
    /** 识别结果交付前使用当前对话模型保守纠错。 */
    val refineTranscript: Boolean = false,
    /** 只控制 Fta 自身的语音输入，关闭时保留服务配置以便再次开启。 */
    val recognitionEnabled: Boolean = true,
    val mimoAsr: MimoAsrConfig = MimoAsrConfig(),
    val mimoTts: MimoTtsConfig = MimoTtsConfig(),
    val deepseekAsr: DeepSeekAsrConfig = DeepSeekAsrConfig(),
    val fishAsr: FishAsrConfig = FishAsrConfig(),
    val deepseekTts: DeepSeekTtsConfig = DeepSeekTtsConfig(),
    val fishTts: FishTtsConfig = FishTtsConfig(),
    val systemTts: SystemTtsConfig = SystemTtsConfig(),
    val openaiAsr: OpenAiCompatibleAsrConfig = OpenAiCompatibleAsrConfig(),
    val openaiTts: OpenAiCompatibleTtsConfig = OpenAiCompatibleTtsConfig(),
) {
    companion object {
        const val DEFAULT_AUTO_SEND_SILENCE_MS = 2_000
        val AUTO_SEND_SILENCE_OPTIONS = listOf(1_000, 1_500, 2_000, 3_000, 0)
    }

    /**
     * 用角色卡指定的服务商与音色覆盖朗读配置；两者都为空时原样返回。
     *
     * 服务商与音色必须成对覆盖：音色 id 是各家自己的标识（`Cherry` 是千问、
     * `zh_female_vv_uranus_bigtts` 是豆包），只覆盖音色会在全局切换服务商后失效。
     * providerName 无法解析成枚举时退回只覆盖音色，避免旧卡里的未知值让朗读整体失效。
     */
    fun withVoiceOverride(voiceId: String?, providerName: String? = null): SpeechSettings {
        val id = voiceId?.trim().orEmpty()
        val provider = providerName?.trim()
            ?.let { name -> TtsProvider.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } }
        val base = if (provider != null && provider != TtsProvider.NONE) copy(tts = provider) else this
        if (id.isEmpty()) return base
        return base.withVoiceId(id)
    }

    private fun withVoiceId(id: String): SpeechSettings = when (tts) {
        TtsProvider.QWEN -> copy(qwenVoice = id)
        TtsProvider.DOUBAO -> copy(doubaoVoice = id)
        TtsProvider.GEMINI -> copy(geminiTts = geminiTts.copy(voice = id))
        TtsProvider.MINIMAX -> copy(minimaxTts = minimaxTts.copy(voice = id))
        TtsProvider.MIMO -> copy(mimoTts = mimoTts.copy(voice = id))
        TtsProvider.DEEPSEEK -> copy(deepseekTts = deepseekTts.copy(voice = id))
        TtsProvider.FISH -> copy(fishTts = fishTts.copy(voice = id))
        // 系统 TTS 的音色就是引擎声明的 Voice.name，可直接用角色卡的音色 id 覆盖。
        TtsProvider.SYSTEM -> copy(systemTts = systemTts.copy(voiceName = id))
        TtsProvider.OPENAI_COMPATIBLE -> copy(openaiTts = openaiTts.copy(voice = id))
        TtsProvider.NONE -> this
    }
}

internal enum class SpeechCredentialField {
    QWEN_ASR, QWEN_TTS, DOUBAO_ASR, DOUBAO_TTS, GEMINI_TTS, MINIMAX_TTS, OSS_KEY_ID, OSS_KEY_SECRET,
    MIMO_ASR, MIMO_TTS, DEEPSEEK_ASR, DEEPSEEK_TTS, FISH_TTS, FISH_ASR, OPENAI_ASR, OPENAI_TTS,
}

/** 凭据不属于 Settings，避免被普通配置导出或调试输出带出。 */
@Serializable
class SpeechCredentials(
    val qwenAsr: String = "",
    val qwenTts: String = "",
    val doubaoAsr: String = "",
    val doubaoTts: String = "",
    val ossAccessKeyId: String = "",
    val ossAccessKeySecret: String = "",
    val geminiTts: String = "",
    val minimaxTts: String = "",
    val mimoAsr: String = "",
    val mimoTts: String = "",
    val deepseekAsr: String = "",
    val fishAsr: String = "",
    val deepseekTts: String = "",
    val fishTts: String = "",
    val openaiAsr: String = "",
    val openaiTts: String = "",
) {
    internal fun withValue(field: SpeechCredentialField, value: String): SpeechCredentials = SpeechCredentials(
        qwenAsr = if (field == SpeechCredentialField.QWEN_ASR) value else qwenAsr,
        qwenTts = if (field == SpeechCredentialField.QWEN_TTS) value else qwenTts,
        doubaoAsr = if (field == SpeechCredentialField.DOUBAO_ASR) value else doubaoAsr,
        doubaoTts = if (field == SpeechCredentialField.DOUBAO_TTS) value else doubaoTts,
        ossAccessKeyId = if (field == SpeechCredentialField.OSS_KEY_ID) value else ossAccessKeyId,
        ossAccessKeySecret = if (field == SpeechCredentialField.OSS_KEY_SECRET) value else ossAccessKeySecret,
        geminiTts = if (field == SpeechCredentialField.GEMINI_TTS) value else geminiTts,
        minimaxTts = if (field == SpeechCredentialField.MINIMAX_TTS) value else minimaxTts,
        mimoAsr = if (field == SpeechCredentialField.MIMO_ASR) value else mimoAsr,
        mimoTts = if (field == SpeechCredentialField.MIMO_TTS) value else mimoTts,
        deepseekAsr = if (field == SpeechCredentialField.DEEPSEEK_ASR) value else deepseekAsr,
        deepseekTts = if (field == SpeechCredentialField.DEEPSEEK_TTS) value else deepseekTts,
        fishTts = if (field == SpeechCredentialField.FISH_TTS) value else fishTts,
        fishAsr = if (field == SpeechCredentialField.FISH_ASR) value else fishAsr,
        openaiAsr = if (field == SpeechCredentialField.OPENAI_ASR) value else openaiAsr,
        openaiTts = if (field == SpeechCredentialField.OPENAI_TTS) value else openaiTts,
    )

    override fun toString(): String = "SpeechCredentials(redacted)"
}
