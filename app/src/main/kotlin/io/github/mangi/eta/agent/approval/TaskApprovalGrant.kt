package io.github.mangi.eta.agent.approval

import java.util.concurrent.atomic.AtomicBoolean

/**
 * 「本次任务允许」：只在当前这一轮运行内生效的默认放行开关。
 *
 * 语义与三档 [AgentPermissionMode] 的区别：
 * - 三档是持久配置，改一次影响以后所有运行；
 * - 这个开关只对「当前任务」有效，运行一结束（`AgentLocalTools.close()`）就自动关闭，
 *   下次运行回到原来的审批档位，不需要记得关回去。
 *
 * 边界：
 * - 只把 [PolicyVerdict.AskUser] 变成放行；[PolicyVerdict.Deny]（硬红线）照旧拒绝，
 *   完全访问档也拦红线，这里不破例。
 * - 不写 SharedPreferences：任务级状态，进程重启即失效是正确行为。
 */
internal object TaskApprovalGrant {

    private val granted = AtomicBoolean(false)

    fun isOn(): Boolean = granted.get()

    fun set(on: Boolean) {
        granted.set(on)
    }

    /** 运行结束或取消时调用，把开关收回默认。 */
    fun clear() {
        granted.set(false)
    }
}
