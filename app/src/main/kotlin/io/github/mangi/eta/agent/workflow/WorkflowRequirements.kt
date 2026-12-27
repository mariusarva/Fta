package io.github.mangi.eta.agent.workflow

import org.json.JSONArray
import org.json.JSONObject

/**
 * 计划与目标的纯投影助手（移植 Nexo `WorkflowRequirements`）。
 *
 * 全部是纯函数（只用 org.json + 正则），不碰 Android Context，单测直接调。
 */
internal object WorkflowRequirements {
    private val listItem = Regex("""^(?:[-*+]\s+|\d+[.)、．]\s*|[一二三四五六七八九十]+、)""")
    private val placeholderChecks = setOf("核对实际结果", "核对执行结果", "检查结果", "验证结果")
    private val nonAction = Regex(
        """^(?:(?:抱歉|对不起)[，,。]?\s*)?(?:我|本次|当前|暂时|目前)?(?:无法|不能|不支持|拒绝执行|建议|可能|计划生成失败|生成计划失败)|^(?:风险|说明|错误)(?:[:：]|$)""",
    )
    private val heading = Regex("""^#{1,3}\s*.*(?:计划|方案).*""")
    private val numbered = Regex("""^(?:\d+[.)、．]\s*|[一二三四五六七八九十]+、)""")
    private val verificationLine = Regex("""^(?:[-*+]\s+)?(?:\*\*)?(?:核验|验收)(?:\*\*)?\s*[:：]\s*(.*)$""")
    private val planRequestTail = Regex("""先.{0,8}(?:计划|方案).{0,5}(?:给我看|让我看|等我确认)""")

    /** 从目标说明里抽验收条件（列表项）；抽不到或超过 100 条返回空表。 */
    fun criteria(request: String): List<String> {
        val lines = request.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val items = lines.filter { listItem.containsMatchIn(it) }.map { it.replaceFirst(listItem, "").trim() }
            .filter { it.isNotEmpty() }.distinct()
        return if (items.isNotEmpty() && items.size <= 100) items else emptyList()
    }

    /** 用户话里是否在要求改现有计划（而不是新建）。 */
    fun modifiesPlan(prompt: String): Boolean =
        Regex("""调整|改一下|修改|改成|第.{1,3}步|换成|保留|去掉|补充|完善|新增|重写""").containsMatchIn(prompt)

    /** 计划投影：有落盘步骤用落盘，否则从方案正文的列表项兜底。 */
    fun projection(body: String, saved: List<WorkflowStore.WorkflowStep>?): JSONArray {
        if (saved != null && saved.isNotEmpty()) {
            return JSONArray().also { list ->
                saved.forEach { step ->
                    list.put(
                        JSONObject()
                            .put("id", step.id)
                            .put("title", step.title)
                            .put("description", step.description)
                            .put("depends_on", JSONArray(step.dependsOn))
                            .put("required_capabilities", JSONArray(step.requiredCapabilities))
                            .put("effect", step.effectClass ?: JSONObject.NULL)
                            .put("estimated_cost", step.estimatedCost ?: JSONObject.NULL)
                            .put("verification", step.verification)
                            .put("reversible", step.reversible ?: JSONObject.NULL),
                    )
                }
            }
        }
        val items = body.lineSequence().map { it.trim() }.filter { listItem.containsMatchIn(it) }
            .map { it.replaceFirst(listItem, "").replace("**", "").trim() }
            .filter(String::isNotBlank).take(41).toList().takeIf { it.size in 1..40 }
            ?: listOf(
                body.lineSequence().map { it.trim().trimStart('#', '*', ' ') }.firstOrNull { it.isNotBlank() }
                    ?: "执行已审阅的方案",
            )
        return JSONArray().also { list ->
            items.forEachIndexed { index, item ->
                list.put(
                    JSONObject()
                        .put("id", "s${index + 1}")
                        .put("title", item.take(100))
                        .put("description", item.takeIf { it.length > 100 }.orEmpty())
                        .put("verification", "核对实际结果"),
                )
            }
        }
    }

    private fun executableStep(title: String, verification: String): Boolean {
        val action = title.trim().trim('*').trim()
        val check = verification.trim().trim('*').trim().trimEnd('。', '.')
        return action.length >= 2 && action != "执行已审阅的方案" && !nonAction.containsMatchIn(action) &&
            check.length >= 4 && check !in placeholderChecks
    }

    /** 从 Markdown 计划里抽可执行编号步骤 + 可选核验行；抽不出合法结构返回 null。 */
    fun structuredPlan(body: String): JSONArray? {
        if (body.isBlank()) return null
        val lines = body.lines().map(String::trim)
        val headingIndex = lines.indexOfFirst { heading.matches(it) }
        val candidates = if (headingIndex >= 0) lines.drop(headingIndex + 1) else lines
        val steps = JSONArray()
        var title: String? = null
        var verification: String? = null
        fun appendStep(): Boolean {
            val action = title ?: return false
            val check = verification ?: "核验${action}的实际结果"
            if (!executableStep(action, check)) return false
            steps.put(JSONObject().put("id", "s${steps.length() + 1}").put("title", action).put("verification", check))
            return true
        }
        for (line in candidates) {
            val check = verificationLine.matchEntire(line)
            when {
                line.startsWith("#") && title != null -> break
                check != null -> {
                    if (title == null || verification != null) return null
                    verification = check.groupValues[1].trim()
                }
                numbered.containsMatchIn(line) || (headingIndex >= 0 && listItem.containsMatchIn(line)) -> {
                    if (title != null && !appendStep()) return null
                    title = line.replaceFirst(listItem, "").replace("**", "").trim()
                    verification = null
                }
                line.isNotBlank() && title != null -> Unit
            }
        }
        if (title == null || !appendStep() || steps.length() !in 1..40) return null
        return steps
    }

    /** Nexo `WorkflowRequirements.isExecutableReview`：1..40 步，每步要有可执行标题与具体核验。 */
    fun isExecutableReview(steps: List<WorkflowStore.WorkflowStep>): Boolean =
        steps.size in WorkflowStore.MIN_STEPS..WorkflowStore.MAX_STEPS &&
            steps.all { executableStep(it.title, it.verification) }

    /** 已获批计划的执行目标：原始需求剥掉「先给我看计划」这类请求尾巴，退化为步骤标题拼接。 */
    fun executionObjective(steps: List<WorkflowStore.WorkflowStep>, originalRequest: String?): String {
        val titles = steps.joinToString("\n") { it.title + " " + it.description }.trim()
        return originalRequest?.takeIf { it.isNotBlank() }?.let { original ->
            val intent = original.replace(planRequestTail, "").trim().trimStart('，', ',', '。', '；', ';', ' ')
            if (intent.isBlank()) titles else "$intent\n$titles"
        } ?: titles
    }
}
