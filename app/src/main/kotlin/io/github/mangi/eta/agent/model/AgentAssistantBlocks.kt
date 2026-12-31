package io.github.mangi.eta.agent.model

import org.json.JSONObject

internal enum class AgentUserTurnOrigin {
    PROMPT,
    STEERING,
    OBSERVATION,
    COMPACTION_PROMPT,
}

internal sealed interface AgentUserContentPart {
    data class Text(val text: String) : AgentUserContentPart
    data class Image(
        val reference: String,
        val mimeType: String = "",
    ) : AgentUserContentPart
}

internal sealed interface AgentAssistantBlock {
    data class Text(
        val text: String,
        val textSignature: String? = null,
    ) : AgentAssistantBlock

    data class Thinking(
        val thinking: String,
        val signature: String? = null,
        val redacted: Boolean = false,
    ) : AgentAssistantBlock

    data class ToolCall(
        val id: String,
        val name: String,
        val argumentsJson: String,
        val thoughtSignature: String? = null,
    ) : AgentAssistantBlock
}

internal data class AgentCompactionSummaryMeta(
    val archiveId: String = "",
    val compactedUserTurns: Int = 0,
    val summaryThroughUserTurn: Int = 0,
)

/**
 * 协议原生回放载荷的来源标识（协议端点 + 服务商类型 + 模型标识）。
 *
 * 仅当目标与来源的端点一致，且已记录的服务商与模型标识均一致时才原样回放签名与不透明输出项；
 * 同协议跨厂商（如 Claude 切到 MiniMax Anthropic 端点）或跨模型切换时自动剥离异构签名。
 */
