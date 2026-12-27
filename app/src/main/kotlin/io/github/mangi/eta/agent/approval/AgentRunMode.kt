package io.github.mangi.eta.agent.approval

import android.content.Context

/**
 * 运行模式：决定这一轮对话要不要工具、先不先列计划、要不要挂持久目标。
 *
 * 落盘在 `eta_approval` 同一个 prefs 文件里（`run_mode` 键），和审批模式一起构成
 * 输入栏那颗「运行与审批」胶囊的两组设置。
 */
internal enum class AgentRunMode(
    val wireValue: String,
    val label: String,
    val summary: String,
) {
    SIMPLE("simple", "简单模式", "纯聊天，不暴露或调用任何工具"),
    NORMAL("normal", "普通会话", "直接交流与执行"),
    PLAN("plan", "计划模式", "先列清单，再按步骤执行"),
    GOAL("goal", "持久目标", "按验收条件持续推进"),
    ;

    companion object {
        fun fromWire(value: String?): AgentRunMode =
            entries.firstOrNull { it.wireValue == value } ?: NORMAL
    }
}

internal object RunModeSettings {
    private const val FILE = "eta_approval"
    private const val KEY = "run_mode"

    fun mode(context: Context): AgentRunMode = runCatching {
        val raw = context.applicationContext
            .getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(KEY, null)
        AgentRunMode.fromWire(raw)
    }.getOrDefault(AgentRunMode.NORMAL)

    fun setMode(context: Context, mode: AgentRunMode) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .edit().putString(KEY, mode.wireValue).apply()
        }
    }

    /**
     * 注入 system prompt 的模式说明；普通会话不占 token。
     * SIMPLE 保留原有提示，其余模式统一委托 `WorkflowInstructions.forRun`（单一来源，避免双份模式说明）。
     */
    fun promptHint(mode: AgentRunMode): String = when (mode) {
        AgentRunMode.SIMPLE ->
            "**运行模式：简单模式**。本轮不要调用任何工具，直接对话；" +
                "需要读设备或联网才能回答时，直接说明拿不到，不要编造。"
        AgentRunMode.PLAN, AgentRunMode.GOAL, AgentRunMode.NORMAL ->
            io.github.mangi.eta.agent.workflow.WorkflowInstructions.forRun(
                mode = mode,
                reviewOnly = false,
                planReviewStage = false,
                approved = null,
                waiting = null,
                toolsSupported = true,
                goalObjective = null,
                goalConstraints = emptyList(),
                completionCriteria = emptyList(),
                checkpoint = null,
            )
    }
}
