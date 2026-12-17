package io.github.mangi.eta.agent.approval

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 「本次任务允许」：只在当前这一轮运行内生效的默认放行开关。
 *
 * 语义与三档 [AgentPermissionMode] 的区别：
 * - 三档是持久配置，改一次影响以后所有运行；
 * - 这个开关只对「当前任务」有效，运行一结束（`AgentLocalTools.close()`）就自动关闭，
 *   下次运行回到原来的审批档位，不需要记得关回去。
 *
 * 状态用 [StateFlow] 暴露：UI 必须订阅它，不能只在首次组合时 `remember { isOn() }` 读一次快照
 * ——否则运行收尾 clear() 之后，界面还显示勾选，用户以为已放行，实际仍会弹授权。
 *
 * 边界：
 * - 只把 [PolicyVerdict.AskUser] 变成放行；[PolicyVerdict.Deny]（硬红线）照旧拒绝，
 *   完全访问档也拦红线，这里不破例。
 * - 不写 SharedPreferences：任务级状态，进程重启即失效是正确行为。
 */
internal object TaskApprovalGrant {

    private val state = MutableStateFlow(false)

    /** UI 订阅用：运行收尾 clear() 后会自动回到 false，勾选态跟着复位。 */
    val flow: StateFlow<Boolean> = state

    fun isOn(): Boolean = state.value

    fun set(on: Boolean) {
        state.value = on
    }

    /** 运行结束或取消时调用，把开关收回默认。 */
    fun clear() {
        state.value = false
    }
}
