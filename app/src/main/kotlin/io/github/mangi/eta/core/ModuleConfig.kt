package io.github.mangi.eta.core

import io.github.mangi.eta.BuildConfig

internal object ModuleConfig {
    const val TAG = "Eta"
    const val HOT_PATH_LOG_WINDOW_MS = 60_000L

    val ETA_PACKAGE: String = BuildConfig.APPLICATION_ID
    const val SECURE_ASSISTANT = "assistant"
    const val SECURE_VOICE_INTERACTION_SERVICE = "voice_interaction_service"

    const val TIMINGS_TRACE_AND_SLOG_CLASS = "com.android.server.utils.TimingsTraceAndSlog"
    const val VOICE_INTERACTION_SERVICE = "voiceinteraction"
    const val SYSTEM_SERVER_CLASS = "com.android.server.SystemServer"

}
