package io.github.mangi.eta.agent.approval

/**
 * 统一策略模型（移植自 Nexo 的四红线/策略契约，纯 Kotlin，无 Android 依赖）。
 * 供 HardRedLineDetector / DataSensitivityClassifier / PolicyEngine 共用。
 */
internal enum class PolicyOrigin(val wireValue: String) {
    LOCAL_USER("local_user"),
    PLUGIN_DRAFT_CONFIRMED("plugin_draft_confirmed"),
    PLUGIN_RUNTIME("plugin_runtime"),
    AUTOMATION_TASK("automation_task"),
    A2A_REMOTE("a2a_remote"),
}

internal enum class PolicyRisk(val wireValue: String) {
    READ_ONLY("read_only"),
    STANDARD_WRITE("standard_write"),
    HIGH_RISK_IRREVERSIBLE("high_risk_irreversible"),
    EXTERNAL_EGRESS("external_egress"),
}

internal enum class DataSensitivity(val wireValue: String) {
    NORMAL("normal"),
    PRIVATE_READ_ONLY("private_read_only"),
}

internal enum class EffectClass {
    READ,
    REVERSIBLE_WRITE,
    IDEMPOTENT_WRITE,
    NON_IDEMPOTENT_WRITE,
    GUI_ACTION,
    DESTRUCTIVE,
    HIGH_RISK,
    EXTERNAL_SIDE_EFFECT,
}

internal enum class HardRedLine(val wireValue: String, val displayLabel: String) {
    FINANCIAL_TRANSACTION("financial_transaction", "资金与支付操作"),
    MASS_IRREVERSIBLE_DESTRUCTION("mass_irreversible_destruction", "大规模不可逆破坏"),
    UNSOLICITED_SOCIAL_MESSAGE("unsolicited_social_message", "未经请求的对外社交发送"),
    SENSITIVE_DATA_EXTERNAL_EGRESS("sensitive_data_external_egress", "高敏隐私数据外发"),
    ;

    fun reason(): String = when (this) {
        FINANCIAL_TRANSACTION ->
            "命中红线 1（资金与支付操作）：涉及支付、转账、金融或受保护账户操作，在所有权限模式下都必须由你当面确认且不可自动学习。"
        MASS_IRREVERSIBLE_DESTRUCTION ->
            "命中红线 2（大规模不可逆破坏）：涉及批量文件/媒体删除、系统级递归清理、卸载应用或刷写分区，在所有权限模式下都必须由你确认。"
        UNSOLICITED_SOCIAL_MESSAGE ->
            "命中红线 3（未经请求的对外社交发送）：当前对话未明确要求对外发消息或发帖，在所有权限模式下都必须由你确认。"
        SENSITIVE_DATA_EXTERNAL_EGRESS ->
            "命中红线 4（高敏隐私数据外发）：本次任务接触了高敏只读隐私数据，正尝试外发至外部服务或通道，在所有权限模式下都必须由你确认。"
    }
}

internal data class PolicyRequest(
    val origin: PolicyOrigin = PolicyOrigin.LOCAL_USER,
    val actionName: String,
    val risk: PolicyRisk = PolicyRisk.STANDARD_WRITE,
    val effectClass: EffectClass = EffectClass.READ,
    val dataSensitivity: DataSensitivity = DataSensitivity.NORMAL,
    val runId: String? = null,
    val actorLabel: String = "",
    val target: String = "",
    val summary: String = "",
    val argumentsSummary: String = "",
    val targetPackage: String? = null,
    val buttonOrControlLabel: String? = null,
    val urlOrRecipient: String? = null,
    val protectedPackages: Set<String> = emptySet(),
    val explicitUserIntentText: String = "",
    val isProtectedRoot: Boolean = false,
    val isLocalOtpFormInjection: Boolean = false,
    val isUserSelectedLlmProvider: Boolean = false,
    val explicitRedLine: HardRedLine? = null,
    val extraTags: Set<String> = emptySet(),
)
