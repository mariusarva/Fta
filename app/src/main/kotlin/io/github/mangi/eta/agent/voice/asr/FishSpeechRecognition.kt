package io.github.mangi.eta.agent.voice.asr

import io.github.mangi.eta.agent.voice.audio.SpeechErrorCode
import io.github.mangi.eta.agent.voice.audio.SpeechFailure
import io.github.mangi.eta.agent.voice.audio.SpeechHttp
import io.github.mangi.eta.agent.voice.audio.speechBaseUrl

import io.github.mangi.eta.data.model.FishAsrConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Fish Audio `/v1/asr`：整段录音以 multipart 上传，同步返回转写文本。
 * 模型名走请求头 `model`；`ignore_timestamps=true` 只要文本，不返回分段与说话人。
 * 该接口只能按文件识别，聊天听写走 [recognizeSpeechFile] 的逐段文件路径，不支持流式预览。
 */
internal suspend fun recognizeFishSpeech(
    config: FishAsrConfig,
    key: String,
    wav: ByteArray,
): String = fishAsrTranscript(SpeechHttp.json(fishAsrRequest(config, key, wav)))

internal fun fishAsrRequest(config: FishAsrConfig, key: String, wav: ByteArray): Request {
    if (wav.size > MAX_FISH_ASR_BYTES) {
        throw SpeechFailure(SpeechErrorCode.AUDIO, "录音超过 Fish Audio 识别接口的大小限制")
    }
    val body = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("audio", "speech.wav", wav.toRequestBody("audio/wav".toMediaType()))
        .addFormDataPart("ignore_timestamps", "true")
        .build()
    return Request.Builder()
        .url(speechBaseUrl(config.baseUrl) + "/v1/asr")
        .header("Authorization", "Bearer ${key.trim()}")
        .header("model", config.model.apiId)
        .post(body)
        .build()
}

internal fun fishAsrTranscript(response: JSONObject): String {
    if (!response.has("text")) {
        throw SpeechFailure(SpeechErrorCode.PROTOCOL, "Fish Audio 未返回识别结果")
    }
    // Pro 模型即使只要文本也可能带 <|speaker:N|> 标记，听写场景单人说，去掉标记只留正文。
    return response.optString("text").replace(SPEAKER_MARKER, "").trim()
}

private val SPEAKER_MARKER = Regex("<\\|speaker:\\d+\\|>")
private const val MAX_FISH_ASR_BYTES = 25 * 1024 * 1024
