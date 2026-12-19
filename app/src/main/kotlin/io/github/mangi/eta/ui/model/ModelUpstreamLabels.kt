package io.github.mangi.eta.ui.model

/** modelId 的运营商/上游厂商前缀（兼容 models/ 与 @账号 pin 后缀）。 */
internal fun modelUpstreamKey(modelId: String): String? {
    val raw = modelId.trim()
    val normalized = if (raw.startsWith("models/")) raw.removePrefix("models/") else raw
    val slash = normalized.indexOf('/')
    if (slash <= 0) return null
    return normalized.substring(0, slash).substringBefore('@').trim().lowercase().takeIf { it.isNotEmpty() }
}

/** 参考 Nexo 上游厂商展示名映射；未知前缀原样返回。 */
internal fun formatModelUpstreamName(raw: String?): String? {
    val original = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val id = original.lowercase()
    if (id == "magpie" || id == "system" || id == "openai-compatible") return null
    return when (id) {
        "workbuddy" -> "WorkBuddy 国内"
        "workbuddy-ai" -> "WorkBuddy 国际"
        "trae-cn" -> "TRAE CN"
        "trae" -> "TRAE"
        "qoder-cn" -> "Qoder 国内"
        "qoder" -> "Qoder"
        "qwenwork" -> "千问办公"
        "mimo-app", "mimo" -> "小米 MiMo"
        "zcode" -> "智谱 ZCode"
        "codex" -> "Codex"
        "claude" -> "Claude"
        "gemini" -> "Gemini"
        "copilot" -> "Copilot"
        "antigravity" -> "Antigravity"
        "kimi" -> "Kimi"
        "kiro" -> "Kiro"
        "qwen" -> "Qwen"
        "deepseek" -> "DeepSeek"
        "minimax" -> "MiniMax"
        "zhipu", "glm" -> "智谱"
        "moonshot" -> "Moonshot"
        "openrouter" -> "OpenRouter"
        "cursor" -> "Cursor"
        "windsurf" -> "Windsurf"
        "codebuddy" -> "CodeBuddy"
        "iflow" -> "iFlow"
        "stepfun" -> "阶跃星辰"
        else -> original
    }
}
