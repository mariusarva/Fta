package io.github.mangi.eta.ui.model

import io.github.mangi.eta.agent.model.format.CitationSource
import androidx.compose.runtime.Immutable
import io.github.mangi.eta.agent.model.AgentContextReference
import io.github.mangi.eta.agent.model.AgentExplicitSkillInvocation
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.roleplay.RoleplayBinding
import io.github.mangi.eta.agent.roleplay.RoleplayMessageState
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.ui.components.RoleplayChatUi

@Immutable
internal data class AgentChatUiState(
    val messages: List<AgentChatMessageUi>,
    val history: List<AgentModelClient.ConversationMessage> = emptyList(),
    // 完整脱敏历史独立于模型投影；摘要替换 history 时不覆盖 journal。
    val journal: List<AgentModelClient.ConversationMessage> = emptyList(),
    val input: String,
    val isStreaming: Boolean,
    val isCompacting: Boolean = false,
    /** 当前会话的运行被用户暂停（本地先置位，服务端确认后才真正挂起）。 */
    val isRunPaused: Boolean = false,
    val thinkingEnabled: Boolean,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.fromLegacy(thinkingEnabled),
    val availableReasoningEfforts: List<ReasoningEffort> = emptyList(),
    val pendingImages: List<PendingImageUi> = emptyList(),
    val pendingFileReferences: List<PendingFileReferenceUi> = emptyList(),
    val queuedMessages: List<QueuedMessageUi> = emptyList(),
    val inputSyncVersion: Int = 0,
    val focusInputOnSync: Boolean = true,
    val appliedRuntimeRunIds: List<String> = emptyList(),
    val messageEdit: MessageEditUiState? = null,
    val roleplay: RoleplayBinding? = null,
    val roleplayMessages: RoleplayMessageState = RoleplayMessageState(),
    /** 窗口外但参与正文修订的同批消息原文；仅按需加载，不写入会话元数据。 */
    val roleplayOriginalContents: Map<String, String> = emptyMap(),
    /** 会话最近一次发送使用的本地 Model.id；null 表示尚未绑定，跟随默认模型。 */
    val modelId: String? = null,
    /** 未打开的会话仅保留侧栏预览，不能把占位状态写回消息和上下文。 */
    val isConversationLoaded: Boolean = true,
    /** 当前展示窗口首条消息的持久化 sort_index，保存只更新这一位置之后的后缀。 */
    val messageStartIndex: Int = 0,
    val hasEarlierMessages: Boolean = false,
    val conversationCharacterId: String? = null,
    val conversationCharacterName: String? = null,
    val conversationCharacterAvatarPath: String? = null,
    val proactiveLead: ProactiveConversationLeadUi? = null,
    val quietDeskDispatches: List<ProactiveDispatchUi> = emptyList(),
    val focusOverview: QuietDeskFocusOverviewUi = QuietDeskFocusOverviewUi(),
    val proactiveCallbacks: ProactiveHomeCallbacks = ProactiveHomeCallbacks.Empty,
    val composerState: ComposerUiState = ComposerUiState(),
    val composerCallbacks: ComposerCallbacks = ComposerCallbacks.Empty,
    /** 纯聊天会话：不向模型声明任何工具，只做文本对话。 */
    /** 本轮灰字仅随会话保存在内存中，接受前不属于草稿。 */
    val inputPrediction: String? = null,
    val chatOnly: Boolean = false,
) {
    val canCompactContext: Boolean get() = !isStreaming && messageEdit == null && history.any {
        !it.contextSummary && (it.role == "assistant" || it.role == "tool")
    }
}

@Immutable
sealed interface AgentChatMessageUi {
    val id: String

    /**
     * 消息落库时间（毫秒）。0 表示旧数据没有时间信息。
     *
     * 只有 [UserMessageUi] 真正实现它：轮次由用户消息开启，轮次列表只需要这个时间。
     */
    val createdAtMillis: Long get() = 0L
}

@Immutable
data class UserMessageUi(
    override val id: String,
    val content: String,
    val images: List<String> = emptyList(),
    val isEdited: Boolean = false,
    override val createdAtMillis: Long = 0L,
) : AgentChatMessageUi

@Immutable
data class AgentMessageUi(
    override val id: String,
    val content: String,
    val isStreaming: Boolean = false,
    /** 本轮被中断（停止/报错）且保留了已生成内容：操作栏按钮改称「重试」。 */
    val isInterrupted: Boolean = false,
    val renderMarkdown: Boolean = true,
    val usage: TokenUsageUi? = null,
    val characterEditable: Boolean = false,
    val candidateCount: Int = 1,
    val selectedCandidate: Int = 0,
    /** 参考来源：正文保持干净，来源在气泡下方单独展示。 */
    val sources: List<MessageSourceUi> = emptyList(),
    override val createdAtMillis: Long = 0L,
) : AgentChatMessageUi

/** 一条参考来源的展示投影。 */
@Immutable
data class MessageSourceUi(
    val url: String,
    val title: String = "",
) {
    /** 只取主机名，列表里显示比整条 URL 干净。 */
    val host: String
        get() = runCatching {
            java.net.URI(url).host?.removePrefix("www.").orEmpty()
        }.getOrDefault("")
}

internal fun MessageSourceUi.toCitationSource(): CitationSource =
    CitationSource(url = url, title = title)

internal fun CitationSource.toMessageSourceUi(): MessageSourceUi =
    MessageSourceUi(url = url, title = title)

enum class SystemNoticeCode(val wireValue: String) {
    Stopped("stopped"),
    EmptyResult("empty_result"),
    RuntimeFailed("runtime_failed"),
    ModelRetry("model_retry"),
    ContextCompaction("context_compaction"),
    Interrupted("interrupted"),
    OutputLimitTruncated("output_limit_truncated");

    companion object {
        fun fromWireValue(value: String): SystemNoticeCode? = entries.firstOrNull {
            it.wireValue == value
        }
    }
}

/** 上下文压缩的持久化终态；与运行期 [SystemNoticeMessageUi.running] 正交。 */
enum class CompactionOutcome(val wireValue: String) {
    Succeeded("succeeded"),
    Failed("failed");

    companion object {
        fun fromWireValue(value: String?): CompactionOutcome? = entries.firstOrNull {
            it.wireValue == value
        }
    }
}

/** Fta 自己生成的消息只保存稳定状态码，展示时再按当前语言解析。 */
@Immutable
data class SystemNoticeMessageUi(
    override val id: String,
    val code: SystemNoticeCode,
    val detail: String? = null,
    val contextTokens: Int? = null,
    /** 仅运行期存在的进行中标记，不随消息持久化；恢复的历史通知始终视为已结束。 */
    val running: Boolean = false,
    val usage: TokenUsageUi? = null,
    val archiveId: String = "",
    val tokensBefore: Int? = null,
    /** 压缩摘要正文（来自历史 contextSummary 消息，按 archiveId 关联）。 */
    val summaryText: String? = null,
    /** 被该次压缩覆盖的用户轮数。 */
    val coveredUserTurns: Int? = null,
    val compactionOutcome: CompactionOutcome? = null,
) : AgentChatMessageUi

@Immutable
data class TokenUsageUi(
    val contextTokens: Int? = null,
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
    val reasoningTokens: Int? = null,
    val cachedTokens: Int? = null,
    val cacheWriteTokens: Int? = null,
    val requestKind: String? = null,
    val stepCount: Int? = null,
    val llmMs: Long? = null,
    val toolMs: Long? = null,
    val ttftMs: Long? = null,
    val ttftSteps: Int? = null,
    val decodeMs: Long? = null,
    val decodeTokens: Int? = null,
) {
    val isEmpty: Boolean
        get() = contextTokens == null &&
            inputTokens == null &&
            outputTokens == null &&
            reasoningTokens == null &&
            cachedTokens == null &&
            cacheWriteTokens == null &&
            stepCount == null &&
            llmMs == null &&
            toolMs == null &&
            ttftMs == null &&
            ttftSteps == null &&
            decodeMs == null &&
            decodeTokens == null

    val hasPerformanceStats: Boolean
        get() = (llmMs != null && llmMs > 0L) ||
            (toolMs != null && toolMs > 0L) ||
            (ttftMs != null && (ttftSteps ?: 1) > 0) ||
            (decodeMs != null && decodeMs > 0L && (decodeTokens ?: outputTokens ?: 0) > 0)
}

@Immutable
data class ThinkingMessageUi(
    override val id: String,
    val content: String,
    val isStreaming: Boolean,
    val elapsedSeconds: Int? = null,
    val collapsed: Boolean = false,
) : AgentChatMessageUi {
    /** 仅在流式进行中或存在非空白内容时视为可见思考，统一过滤空壳历史记录。 */
    val isVisible: Boolean
        get() = isStreaming || content.isNotBlank()
}

/**
 * 首页的 Run trace 入口卡片：展示 Agent 当前可调用的能力分组。
 */
@Immutable
data class RunTraceMessageUi(
    override val id: String,
    val capabilities: List<CapabilityUi>,
) : AgentChatMessageUi

@Immutable
data class CapabilityUi(
    val title: String,
    val items: List<String>,
)

/**
 * 工具调用摘要：出现在消息流中，显示当前/最近一步调用了哪些工具。
 */
@Immutable
data class ToolSummaryMessageUi(
    override val id: String,
    val tools: List<String>,
) : AgentChatMessageUi

@Immutable
data class ToolActivityMessageUi(
    override val id: String,
    val toolName: String,
    val status: ToolActivityStatusUi,
    val argumentsSummary: String,
    val command: String? = null,
    val resultSummary: String? = null,
    val imageCount: Int = 0,
) : AgentChatMessageUi

enum class ToolActivityStatusUi {
    Running,
    Success,
    Failed,
    Unknown,
}

/**
 * 建议语 chip 行。
 */
@Immutable
data class SuggestionChipsMessageUi(
    override val id: String,
    val prompts: List<String>,
) : AgentChatMessageUi

@Immutable
data class PendingImageUi(
    val id: String,
    val uri: String,
    val dataUrl: String,
    val mimeType: String,
)

@Immutable
data class PendingFileReferenceUi(
    val id: String,
    val reference: AgentFileReference,
)

@Immutable
internal data class QueuedMessageUi(
    val id: String,
    val content: String,
    val pendingImages: List<PendingImageUi> = emptyList(),
    val pendingFileReferences: List<PendingFileReferenceUi> = emptyList(),
    val immediateInterrupt: Boolean = false,
    val explicitSkills: List<AgentExplicitSkillInvocation> = emptyList(),
    val contextReferences: List<AgentContextReference> = emptyList(),
)

@Immutable
data class MessageEditUiState(
    val targetMessageId: String,
    val previousInput: String,
    val previousImages: List<PendingImageUi>,
    val previousFileReferences: List<PendingFileReferenceUi>,
    val hasLaterTurns: Boolean,
    val preserveFollowingMessages: Boolean = false,
    val previousInlineTokens: List<ComposerInlineToken> = emptyList(),
)

/** 角色对话在界面上的身份投影；普通对话返回 null。 */
internal fun AgentChatHomeUiState.roleplayChatUi(): RoleplayChatUi? = roleplay?.let {
    RoleplayChatUi(
        characterName = it.characterName,
        avatarPath = it.avatarPath,
        userName = it.userName,
        voiceId = it.voiceId,
        voiceProvider = it.voiceProvider,
    )
}
