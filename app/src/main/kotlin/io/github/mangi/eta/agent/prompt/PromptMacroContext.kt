package io.github.mangi.eta.agent.prompt

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** 提示词注入宏上下文：支持 {{model}}/{{user}}/{{device}}/{{date}}/{{time}}/{{original}}。 */
internal data class PromptMacroContext(
    val userName: String = "用户",
    val deviceName: String = "Android 设备",
) {
    fun expand(text: String, modelName: String, systemPrompt: String = ""): String {
        if (text.isEmpty()) return text
        val now = ZonedDateTime.now()
        return text
            .replace("{{model}}", modelName, ignoreCase = true)
            .replace("{{user}}", userName, ignoreCase = true)
            .replace("{{device}}", deviceName, ignoreCase = true)
            .replace("{{date}}", now.toLocalDate().toString(), ignoreCase = true)
            .replace("{{time}}", now.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")), ignoreCase = true)
            .replace("{{original}}", systemPrompt, ignoreCase = true)
    }
}
