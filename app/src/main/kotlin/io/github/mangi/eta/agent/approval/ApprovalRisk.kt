package io.github.mangi.eta.agent.approval

/** 工具调用的风险等级；决定在三档模式下是否需要用户点头。 */
internal enum class ApprovalRisk(val label: String) {
    /** 纯读取、无副作用：屏幕观察、设备状态、应用列表、目录列举。 */
    SAFE("只读"),

    /** 读取个人数据：短信、通讯录、剪贴板、通知、相册、日志。 */
    SENSITIVE_READ("读取个人数据"),

    /** 写入或改变外部状态：输入、点击、写文件、下载、改设置。 */
    SENSITIVE_WRITE("写入或改状态"),

    /** 破坏性：删文件、强停应用、清数据、杀进程。 */
    DESTRUCTIVE("破坏性操作"),

    /** 凭据：Wi-Fi 密码、验证码、MCP 密钥、系统设置读取。 */
    CREDENTIAL("凭据"),

    /** 系统级：root shell、终端、系统开关。 */
    SYSTEM("系统级操作"),
    ;

    /** 智能审批模式下是否默认放行。 */
    val allowedInSmartMode: Boolean
        get() = this == SAFE || this == SENSITIVE_READ
}

/** 单次工具调用的风险评估结果。 */
internal data class ApprovalAssessment(
    val risk: ApprovalRisk,
    /** 给用户看的一句话理由，例如「会修改系统设置」。 */
    val reason: String,
    /** 命中硬红线时为非空，此时直接拒绝，不给批准机会。 */
    val redLine: String? = null,
)
