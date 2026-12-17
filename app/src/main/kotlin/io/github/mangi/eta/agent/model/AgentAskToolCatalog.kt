package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * `ask_user`：让模型主动向用户提问，并把选项渲染成可点选的卡片。
 *
 * 调用后本轮暂停，用户在卡片上点选后答案以消息形式回灌，
 * 模型不必自己编答案，也不必等用户手打「A」。
 */
internal object AgentAskToolCatalog {
    const val ASK_USER = "ask_user"

    fun schema(): JSONObject = AgentToolSchema.function(
        name = ASK_USER,
        description = "向用户提出一个带若干选项的问题，本轮会暂停直到用户点选。" +
            "用于：需要用户拍板、偏好无法从上下文推断、或有多条合理路线需要他选。" +
            "不要用它问已经知道答案的事，也不要用它代替确认危险动作（危险动作由系统自动拦截）。",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put(
                        "question",
                        JSONObject().put("type", "string")
                            .put("description", "一句话问题，作为卡片标题。"),
                    )
                    .put(
                        "body",
                        JSONObject().put("type", "string")
                            .put("description", "补充说明：为什么问他、这个选择会影响什么。"),
                    )
                    .put(
                        "options",
                        JSONObject().put("type", "array")
                            .put("description", "选项列表，第一个作为推荐项；不要为了凑数塞无用项。")
                            .put(
                                "items",
                                JSONObject()
                                    .put(
                                        "properties",
                                        JSONObject()
                                            .put(
                                                "label",
                                                JSONObject().put("type", "string")
                                                    .put("description", "选项文案，尽量短。"),
                                            )
                                            .put(
                                                "description",
                                                JSONObject().put("type", "string")
                                                    .put("description", "选了这个会发生什么。"),
                                            ),
                                    )
                                    .put("required", JSONArray().put("label")),
                            ),
                    )
                    .put(
                        "allow_multiple",
                        JSONObject().put("type", "boolean")
                            .put("description", "是否允许多选。默认 false。"),
                    ),
            )
            .put("required", JSONArray().put("question").put("options")),
    )


    const val ASK_USER_QUESTIONS = "ask_user_question"

    /**
     * `ask_user_question`：一次问 1~4 道带选项的题（支持多选），
     * 比 [ASK_USER] 多题模式更适合需要一次性拍板多个偏好的场景。
     */
    fun questionsSchema(): JSONObject = AgentToolSchema.function(
        name = ASK_USER_QUESTIONS,
        description = "当遇到多个可选方案、风格或配置偏好需要用户拍板时调用，向用户弹出带选项与「其他」输入的原生决策卡片，可一次问 1~4 题。调用后本轮暂停等待用户提交。",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put(
                        "title",
                        JSONObject().put("type", "string").put("description", "卡片标题（可选）。"),
                    )
                    .put(
                        "questions",
                        JSONObject()
                            .put("type", "array")
                            .put("description", "1 到 4 道题。")
                            .put(
                                "items",
                                JSONObject()
                                    .put("type", "object")
                                    .put(
                                        "properties",
                                        JSONObject()
                                            .put(
                                                "id",
                                                JSONObject().put("type", "string")
                                                    .put("description", "题目标识，如 q_1。"),
                                            )
                                            .put(
                                                "question",
                                                JSONObject().put("type", "string")
                                                    .put("description", "需要用户拍板的问题。"),
                                            )
                                            .put(
                                                "multi_select",
                                                JSONObject().put("type", "boolean")
                                                    .put("description", "是否允许多选，默认 false。"),
                                            )
                                            .put(
                                                "options",
                                                JSONObject()
                                                    .put("type", "array")
                                                    .put("description", "2 到 6 个明确预设选项；客户端会自动追加「其他」输入，不要自己写「其他」项。")
                                                    .put(
                                                        "items",
                                                        JSONObject()
                                                            .put("type", "object")
                                                            .put(
                                                                "properties",
                                                                JSONObject()
                                                                    .put(
                                                                        "label",
                                                                        JSONObject().put("type", "string")
                                                                            .put("description", "选项短标题（不要手写 A/B/C 前缀）。"),
                                                                    )
                                                                    .put(
                                                                        "description",
                                                                        JSONObject().put("type", "string")
                                                                            .put("description", "选项说明或适用场景。"),
                                                                    )
                                                                    .put(
                                                                        "recommended",
                                                                        JSONObject().put("type", "boolean")
                                                                            .put("description", "是否首推。"),
                                                                    ),
                                                            )
                                                            .put("required", JSONArray().put("label")),
                                                    ),
                                            ),
                                    )
                                    .put("required", JSONArray().put("question").put("options")),
                            ),
                    ),
            )
            .put("required", JSONArray().put("questions")),
    )
}
