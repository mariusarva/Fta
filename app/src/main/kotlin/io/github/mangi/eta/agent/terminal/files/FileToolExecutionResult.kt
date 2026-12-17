package io.github.mangi.eta.agent.terminal.files

/**
 * 文件工具的执行结果：给模型的 content，加上给用户看的结构化摘要。
 *
 * 摘要通过 `ToolResult.command` 携带，不进模型上下文、不改 Room 表结构。
 */
internal data class FileToolExecutionResult(
    val content: String,
    val activityPayload: FileActivityPayload? = null,
)
