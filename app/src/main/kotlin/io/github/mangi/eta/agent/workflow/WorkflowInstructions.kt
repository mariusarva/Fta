package io.github.mangi.eta.agent.workflow

import io.github.mangi.eta.agent.approval.AgentRunMode

/**
 * 按运行模式生成注入 system prompt 的模式说明（移植 Nexo `WorkflowInstructions.forRun`）。
 *
 * 工具名与参数按 Fta 实际动作集改写：
 * - `plan_manage`：status / get / set / propose / update_step / step / replace / progress / adopt / revision
 * - `goal_manage`：get / set / pause / resume / complete / clear（无 finish / transition / criteria_evidence）
 * - 澄清只走 `ask_user`；Nexo 的 `request_user_input` / `deliver_file` 在 Fta 不存在
 */
internal object WorkflowInstructions {
    private const val DECISION =
        "只有缺少影响后续方向的关键决策时才单独调用 ask_user，给出简洁选项或填写框；普通回答不能代替权限审批。"

    fun forRun(
        mode: AgentRunMode,
        reviewOnly: Boolean,
        planReviewStage: Boolean,
        approved: WorkflowStore.Snapshot?,
        waiting: String?,
        toolsSupported: Boolean,
        goalObjective: String?,
        goalConstraints: List<String>,
        completionCriteria: List<String>,
        checkpoint: WorkflowStore.Snapshot?,
    ): String = buildString {
        if (waiting != null) {
            append("本轮只读。").append(waiting).append(" 请清晰说明当前状态，不启动新的修改。")
            return@buildString
        }
        when (mode) {
            AgentRunMode.PLAN -> when {
                planReviewStage -> {
                    append("当前处于【计划模式 · 只读规划期】。")
                    if (toolsSupported) {
                        append("可使用只读工具调研，禁止执行任何写入或副作用操作。")
                        append(DECISION)
                    }
                    append(
                        "只读调研后，调用 plan_manage(action=\"propose\", title=..., summary=..., " +
                            "steps=[{title, verification}]) 提交待审阅计划。每个步骤给出具体核验方式。" +
                            "需要澄清、解释或拒绝时正常回复。",
                    )
                    append("提交方案后即可自然结束，等待用户确认后再动手执行。")
                    return@buildString
                }
                approved != null -> {
                    appendLine(
                        "当前处于【计划模式 · 已获批执行期】。用户已批准以下计划，请直接按步骤落地并实时用 " +
                            "plan_manage(action=\"update_step\", ...) 更新每步状态（running/done/blocked）：",
                    )
                    val objective = WorkflowRequirements.executionObjective(approved.steps, approved.originalRequest)
                    if (objective.isNotBlank()) appendLine("原始需求：$objective")
                    approved.proposal?.takeIf(String::isNotBlank)?.let { appendLine("已批方案：\n$it") }
                    appendCheckpoint(this, approved)
                }
                else -> {
                    append(
                        "当前处于【计划模式 · 直接执行】。请先用 plan_manage(action=\"set\", steps=[...]) " +
                            "列出清晰步骤，再逐步执行并更新进度。",
                    )
                }
            }
            AgentRunMode.GOAL -> {
                if (reviewOnly) {
                    append("本轮只读审阅，不修改或推进当前持久目标。")
                    return@buildString
                }
                appendLine(
                    "当前处于【持久目标模式】——目标已启动运行，请自主想尽办法推进直到达成，" +
                        "不要中途频繁停下来询问是否继续。",
                )
                appendLine(
                    "遇到普通报错、命令失败或方案受阻时，主动排查原因并换路尝试；" +
                        "仅在撞上必须人工授权/输入或客观物理限制时才暂停。",
                )
                goalObjective?.takeIf(String::isNotBlank)?.let { appendLine("目标：$it") }
                if (goalConstraints.isNotEmpty()) appendLine("约束：\n${goalConstraints.joinToString("\n")}")
                if (goalObjective != null && completionCriteria.isNotEmpty() &&
                    completionCriteria != listOf(goalObjective)
                ) {
                    appendLine("验收条件：\n${completionCriteria.joinToString("\n") { "- $it" }}")
                }
                checkpoint?.let { appendCheckpoint(this, it) }
                if (toolsSupported) {
                    appendLine(
                        "用 plan_manage(action=\"set\"/\"update_step\") 维护步骤进度；" +
                            "所有条件核验完成后调用 goal_manage(action=\"complete\", detail=\"...\") 结案；" +
                            "确遇客观不可解阻塞时调用 goal_manage(action=\"pause\") 并清晰说明已尝试的路径与卡点。",
                    )
                }
            }
            AgentRunMode.NORMAL -> {
                append("当前是普通会话。简单问答或 1–2 步操作直接完成；遇到 3 步以上的复杂多步任务时，")
                if (toolsSupported) {
                    append(
                        "主动调用 plan_manage(action=\"set\", steps=[...]) 列出步骤并用 update_step 实时打勾，" +
                            "让用户看着进度一步一步完成，无需中途停下等待确认。",
                    )
                } else {
                    append("清晰分步回答即可。")
                }
            }
            AgentRunMode.SIMPLE -> return ""
        }
        if (toolsSupported) {
            append(DECISION)
        }
    }

    private fun appendCheckpoint(target: StringBuilder, snapshot: WorkflowStore.Snapshot) {
        if (snapshot.steps.isEmpty()) return
        target.appendLine("当前步骤检查点：")
        snapshot.steps.forEach { step ->
            target.append("- [").append(stateName(step.status)).append("] ")
            target.append(step.id).append(" ").append(step.title)
            if (step.description.isNotBlank()) target.append("：").append(step.description)
            if (step.note.isNotBlank()) target.append("（").append(step.note).append("）")
            if (step.recoveryVerification == "true") target.append(" [仅只读核对，不重发操作]")
            target.appendLine()
        }
    }

    /** 内部状态 → Nexo 大写状态名（PENDING / RUNNING / DONE / BLOCKED）。 */
    fun stateName(status: String?): String = WorkflowStore.externalStatus(status).uppercase()
}
