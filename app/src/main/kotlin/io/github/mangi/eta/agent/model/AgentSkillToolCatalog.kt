package io.github.mangi.eta.agent.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * 技能工具的「两个入口」版本。
 *
 * 原来 6 个同名异构工具（list / read / read_resource / list_curated / inspect_github / install_from_github）
 * 都作用在同一个对象——技能——上，模型每次要先在 6 个名字里挑一个。收成 2 个：
 *
 * - `skills_search`：只是「找」，action=list（已安装）/ curated（公共精选目录）/ github（看仓库里有哪些 SKILL.md）
 * - `skills_inspect`：拿到 id 之后「读或装」，action=read / resource / install
 *
 * 旧名字仍由 [io.github.mangi.eta.agent.tool.AgentLocalTools] 的分发兼容（历史 function_call 回放），
 * 但不再进工具清单，模型侧可见工具数 -4。
 */
internal object AgentSkillToolCatalog {
    fun appendTo(
        tools: JSONArray,
        githubDiscovery: Boolean = false,
        githubInstall: Boolean = false,
    ) {
        tools
            .put(searchTool(includeGitHub = githubDiscovery))
            .put(inspectTool(allowInstall = githubInstall))
    }

    private fun searchTool(includeGitHub: Boolean): JSONObject {
        val actions = if (includeGitHub) "list|curated|github" else "list"
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("description", "list = installed skills; curated = public openai/skills catalog (read-only, returns commitSha); github = inspect a public repository for directories containing SKILL.md (never installs). Defaults to list.")
                    .put("enum", JSONArray().apply {
                        put("list")
                        if (includeGitHub) {
                            put("curated")
                            put("github")
                        }
                    }),
            )
            .put(
                "query",
                JSONObject()
                    .put("type", "string")
                    .put("description", "list/curated: optional keyword filter by id, name, or description."),
            )
            .put(
                "limit",
                JSONObject()
                    .put("type", "integer")
                    .put("description", "list: max results, 1-200, default 50."),
            )
        if (includeGitHub) {
            properties
                .put("repository", stringProperty(500, "github: public owner/repository or https://github.com/... URL. Required for github."))
                .put("ref", stringProperty(200, "github: optional branch, tag, or commit; omit for the default branch."))
                .put("path", stringProperty(1_000, "github: optional repository-relative directory to narrow discovery."))
        }
        return AgentToolSchema.function(
            name = "skills_search",
            description = "Find skills before using them (actions: $actions). list shows installed skills with id/name/description; curated lists installable Skills from the public openai/skills catalog and returns the commitSha to pin; github lists every directory containing SKILL.md in a public repo. Use the returned commitSha as ref for later installation so inspected content cannot change.",
            parameters = JSONObject()
                .put("type", "object")
                .put("properties", properties),
        )
    }

    private fun inspectTool(allowInstall: Boolean): JSONObject {
        val actions = if (allowInstall) "read|resource|install" else "read|resource"
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("description", "read = SKILL.md body; resource = a bounded UTF-8 text resource inside the skill (never executes scripts); install = install selected Skill directories from a public repository. Defaults to read.")
                    .put("enum", JSONArray().apply {
                        put("read")
                        put("resource")
                        if (allowInstall) put("install")
                    }),
            )
            .put("skillId", stringProperty(500, "read/resource: installed Skill id, name, or SKILL.md path. Use skills_search first if unsure."))
            .put("relativePath", stringProperty(1_000, "resource: safe path relative to the Skill root, for example references/guide.md."))
            .put(
                "maxChars",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 512)
                    .put("maximum", 64_000)
                    .put("description", "read/resource: maximum characters returned, default 16000."),
            )
        if (allowInstall) {
            properties
                .put("repository", stringProperty(500, "install: public owner/repository or https://github.com/... URL. Paths must come from skills_search action=github."))
                .put("ref", stringProperty(200, "install: optional branch, tag, or commit; copy the inspected commitSha to pin."))
                .put(
                    "paths",
                    JSONObject()
                        .put("type", "array")
                        .put("description", "install: one or more exact repository-relative Skill root paths returned by inspection.")
                        .put(
                            "items",
                            JSONObject().put("type", "string").put("maxLength", 1_000),
                        )
                        .put("minItems", 1)
                        .put("maxItems", 20)
                        .put("uniqueItems", true),
                )
                .put(
                    "replaceExisting",
                    JSONObject()
                        .put("type", "boolean")
                        .put("description", "install: true only when precisely replaying one replaceable SKILL_CONFLICT; paths must contain one item and ref must use the conflict's commitSha."),
                )
                .put("expectedReplacementId", stringProperty(500, "install: required when replaceExisting is true; copy the exact id from the prior SKILL_CONFLICT, never infer it."))
        }
        return AgentToolSchema.function(
            name = "skills_inspect",
            description = "Read or install a skill once you know it (actions: $actions). read returns the full SKILL.md body; resource reads a bounded text file inside the skill; install installs selected Skill directories from a public repository (never runs bundled scripts, installed Skills appear next turn, built-in Skills can never be overwritten).",
            parameters = JSONObject()
                .put("type", "object")
                .put("properties", properties),
        )
    }

    private fun stringProperty(maxLength: Int, description: String): JSONObject =
        JSONObject()
            .put("type", "string")
            .put("maxLength", maxLength)
            .put("description", description)
}
