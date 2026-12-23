package io.github.mangi.eta.agent.voice.tts

import io.github.mangi.eta.agent.voice.audio.SpeechHttp
import io.github.mangi.eta.agent.voice.audio.SpeechSegmentAudio
import io.github.mangi.eta.agent.voice.audio.speechBaseUrl

import io.github.mangi.eta.data.model.FishTtsConfig
import okhttp3.Request
import org.json.JSONObject

/**
 * Fish Audio `/v1/tts`：直出 24 kHz 单声道 16 位裸 PCM，与 [SpeechPcmDecoder] 的采样约定一致。
 * 模型名走请求头 `model`，正文只放 text / reference_id / format / sample_rate。
 * 响应非 2xx 时 Fish 返回 JSON 错误体，由 [SpeechHttp.checkStatus] 按状态码翻译。
 */
internal suspend fun synthesizeFish(
    config: FishTtsConfig,
    key: String,
    text: String,
    onAudio: (ByteArray) -> Unit,
) {
    SpeechHttp.read(fishSpeechRequest(config, key, text)) { response ->
        val audio = SpeechSegmentAudio(onAudio)
        val source = response.body.source()
        val buffer = ByteArray(8192)
        while (true) {
            val read = source.read(buffer)
            if (read < 0) break
            if (read > 0) audio.write(buffer.copyOf(read))
        }
        audio.end(completed = true)
    }
}

internal fun fishSpeechRequest(config: FishTtsConfig, key: String, text: String): Request =
    SpeechHttp.jsonRequest(
        speechBaseUrl(config.baseUrl) + "/v1/tts",
        key,
        JSONObject()
            .put("text", text)
            .put("reference_id", config.voice.trim())
            .put("format", "pcm")
            .put("sample_rate", 24_000)
            .put("normalize", true),
    ).header("model", config.model.apiId).build()
