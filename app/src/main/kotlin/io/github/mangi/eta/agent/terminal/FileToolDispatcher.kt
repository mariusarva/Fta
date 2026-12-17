package io.github.mangi.eta.agent.terminal

import io.github.mangi.eta.agent.terminal.files.FileActivityPayload
import io.github.mangi.eta.agent.terminal.files.FileToolExecutionResult
import io.github.mangi.eta.agent.tool.requiredText
import org.json.JSONObject

internal object FileToolDispatcher {
    fun execute(backend: FileToolBackend, name: String, args: JSONObject): String =
        executeDetailed(backend, name, args).content

    /**
     * 同 [execute]，另外把用户可见的结构化摘要（路径 / 行数 / diff）作为 activityPayload 返回，
     * 由调用方编码进 `ToolResult.command` 供聊天时间线渲染；不进模型上下文、不改表结构。
     */
    fun executeDetailed(backend: FileToolBackend, name: String, args: JSONObject): FileToolExecutionResult {
        val operations = AgentFileOperations(backend)
        val path = if (args.has("path")) args.requiredText("path") else ""
        if ("://" in path) throw FileToolException("UNSUPPORTED_FILE_REFERENCE", "请使用已授权的文件系统路径；文档 URI 需先导入，导入路径对应副本")
        val revision = args.optString("expected_revision").takeIf(String::isNotBlank)
        return when (name) {
            "stat_file" -> wrap(operations.statFile(args.requiredText("path")), name, args)
            "read_file" -> wrap(
                operations.readFile(
                    path = args.requiredText("path"),
                    offsetBytes = args.optLong("offset_bytes", 0),
                    maxBytes = args.optInt("max_bytes", 16_000),
                    startLine = if (args.has("start_line")) args.getInt("start_line") else null,
                    maxLines = args.optInt("max_lines", 200),
                    expectedRevision = revision,
                ),
                name,
                args,
            )
            "write_file" -> wrap(
                operations.writeFile(args.requiredText("path"), args.requiredText("content"), args.optBoolean("append", false), revision),
                name,
                args,
            )
            "edit_file" -> operations.editFileDetailed(
                path = args.requiredText("path"),
                oldText = args.requiredText("old_text"),
                newText = args.requiredText("new_text"),
                replaceAll = args.optBoolean("replace_all", false),
                expectedRevision = revision,
            )
            "list_directory" -> wrap(
                operations.listDirectory(path, args.optBoolean("show_hidden", false), args.optInt("limit", 80), args.optInt("offset", 0), revision),
                name,
                args,
            )
            "glob_files" -> wrap(
                operations.globFiles(path, args.requiredText("pattern"), args.optInt("limit", 80), args.optString("cursor").takeIf(String::isNotEmpty), args.optBoolean("include_hidden", false)),
                name,
                args,
            )
            "grep_files" -> wrap(
                operations.grepFiles(path, args.requiredText("query"), args.optString("glob", "**/*"), args.optInt("limit", 50), args.optString("cursor").takeIf(String::isNotEmpty), args.optBoolean("include_hidden", false), args.optBoolean("case_sensitive", true)),
                name,
                args,
            )
            else -> throw FileToolException("UNKNOWN_TOOL", "未知文件工具")
        }
    }

    /** 跑完再从结果 JSON 解析结构化摘要；解析失败不影响工具本身的结果。 */
    private fun wrap(content: String, name: String, args: JSONObject): FileToolExecutionResult {
        val payload = runCatching {
            val json = JSONObject(content)
            if (!json.optBoolean("ok", false)) null
            else when (name) {
                "read_file" -> FileActivityPayload.fromReadResult(json)
                "write_file" -> FileActivityPayload.fromWriteResult(json, args.optString("content"))
                "list_directory" -> FileActivityPayload.fromListDirectoryResult(json)
                "stat_file" -> FileActivityPayload.fromStatResult(json)
                "glob_files" -> FileActivityPayload.fromGlobResult(json, args.optString("pattern"))
                "grep_files" -> FileActivityPayload.fromGrepResult(json, args.optString("query"), args.optString("glob", "**/*"))
                else -> null
            }
        }.getOrNull()
        return FileToolExecutionResult(content = content, activityPayload = payload)
    }
}
