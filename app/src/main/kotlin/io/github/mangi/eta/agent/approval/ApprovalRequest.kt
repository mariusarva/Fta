package io.github.mangi.eta.agent.approval

import java.util.UUID

/** 一次待确认的工具调用。 */
internal data class ApprovalRequest(
    val id: String = UUID.randomUUID().toString(),
    val toolName: String,
    val argumentsSummary: String,
    val risk: ApprovalRisk,
    val reason: String,
    /** 命中越权场景红线（HardRedLineDetector）时为 true：提示走 REDLINE 通道。 */
    val hardRedLine: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

internal sealed interface ApprovalOutcome {
    data object Approved : ApprovalOutcome
    data object Denied : ApprovalOutcome
    data object TimedOut : ApprovalOutcome
    /** 用户中断了整轮运行。 */
    data object Cancelled : ApprovalOutcome
}

/** 策略引擎的判定结果。 */
internal sealed interface PolicyVerdict {
    data object Allow : PolicyVerdict
    data class AskUser(val assessment: ApprovalAssessment) : PolicyVerdict
    data class Deny(val code: String, val message: String) : PolicyVerdict
}
