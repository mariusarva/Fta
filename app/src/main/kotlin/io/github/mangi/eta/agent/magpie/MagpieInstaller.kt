package io.github.mangi.eta.agent.magpie

import android.content.Context
import android.net.Uri
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.Jsoup

/**
 * Magpie 网关的「App 模式」安装器：在线下载模块 ZIP，解压到 App 沙盒后经 root 搬到
 * `/data/local/tmp/fta-magpie`（父目录可配，见 [MagpiePaths]），**不写 `/data/adb/modules`**。
 *
 * 路径改写：模块脚本里硬编码了 `/data/adb/modules/magpie` 与 `/data/adb/magpie`，
 * 安装时统一替换成 ROOT；另外 `*magpie*` 进程匹配改成 `*fta-magpie*`，
 * 这样 App 实例与已装 KSU 模块实例可以并存、各自启停互不误杀（已在真机验证）。
 */
internal object MagpieInstaller {

    /** 安装是分钟级操作：挂在自己的 scope 上，离开页面也不会被取消。 */
    private val installScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    const val ROOT = "/data/local/tmp/fta-magpie"

    /** 加速通道：同一镜像不同时段速度差几倍，按顺序逐个试。 */
    private val MIRRORS = listOf(
        "https://gh-proxy.com/",
        "https://ghfast.top/",
        "https://ghproxy.net/",
    )

    /** 依次走加速通道，全部失败再直连。 */
    private suspend fun fetchTextAny(url: String): String? {
        for (mirror in MIRRORS) {
            fetchText(mirror + url)?.let { return it }
        }
        return fetchText(url)
    }

    /**
     * 镜像前缀只对 GitHub 域名有意义：gh-proxy 之类的加速站不代理 cnb.cool，
     * 把 CNB 直链套上去只会拿到 404/403，白等几轮超时。CNB 直链直接走。
     */
    private fun mirrorUrls(url: String): List<String> {
        if (!url.contains("github", ignoreCase = true) && !url.contains("githubusercontent", ignoreCase = true)) {
            return listOf(url)
        }
        return MIRRORS.map { it + url } + url
    }
    private const val UPDATE_JSON = "https://raw.githubusercontent.com/mariusarva/magpie/main/update.json"
    /** CNB Release 页（匿名可读）内嵌 JSON，release 里带模块 ZIP；update.json 资产可选。 */
    private const val CNB_RELEASES_URL = "https://cnb.cool/fta-fork/magpie/-/releases"
    private const val CNB_REPO_URL = "https://cnb.cool/fta-fork/magpie"
    internal const val FALLBACK_ZIP = "https://github.com/mariusarva/magpie/releases/download/v2.5/magpie-v2.5.zip"

    /**
     * 模块包更新渠道：CNB 优先，GitHub 原通道兜底。
     *
     * CNB Release 只要带 .zip 资产就算有效发布；update.json 是可空资产
     * （v2.6.3 发布时只有 zip，资产后补），缺失时仍用 CNB 的 tag 与 zip 直链。
     */
    internal data class CnbRelease(val tag: String, val updateJsonUrl: String?, val zipUrl: String)

    /** 纯函数：CNB zip 直链 > update.json 的 zipUrl > 兜底包。 */
    internal fun chooseZipUrl(cnbZipUrl: String?, updateJsonZipUrl: String?, fallbackZip: String = FALLBACK_ZIP): String {
        cnbZipUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        updateJsonZipUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return fallbackZip
    }

    /**
     * 纯函数：从 CNB Release 页 HTML 的 `script#__NEXT_DATA__` 抽 releases 列表。
     *
     * 不要求 update.json 资产：有 .zip 就收，updateJsonUrl 可为空。草稿/预发布跳过。
     */
    internal fun parseCnbReleases(html: String): List<CnbRelease> {
        val raw = runCatching {
            Jsoup.parse(html).selectFirst("script#__NEXT_DATA__")?.data()
        }.getOrNull() ?: return emptyList()
        val list = runCatching {
            JSONObject(raw).optJSONObject("props")?.optJSONObject("pageProps")
                ?.optJSONObject("initialState")?.optJSONObject("slug")?.optJSONObject("repo")
                ?.optJSONObject("releases")?.optJSONObject("list")?.optJSONObject("data")
                ?.optJSONArray("releases")
        }.getOrNull() ?: return emptyList()
        val out = ArrayList<CnbRelease>()
        for (index in 0 until list.length()) {
            val obj = list.optJSONObject(index) ?: continue
            if (obj.optBoolean("is_draft") || obj.optBoolean("is_prerelease")) continue
            val tag = obj.optString("tag_ref").trim().removePrefix("refs/tags/")
            if (tag.isBlank()) continue
            var updateName: String? = null
            var zipName: String? = null
            val assets = obj.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    if (name == "update.json") updateName = name
                    else if (name.endsWith(".zip")) zipName = name
                }
            }
            if (zipName == null) continue
            out += CnbRelease(
                tag = tag,
                updateJsonUrl = updateName?.let { "$CNB_REPO_URL/-/releases/download/$tag/$it" },
                zipUrl = "$CNB_REPO_URL/-/releases/download/$tag/$zipName",
            )
        }
        return out
    }

    private fun cnbRelease(): CnbRelease? {
        val html = fetchText(CNB_RELEASES_URL)
        if (html.isNullOrBlank()) {
            AndroidAgentLogger.info("magpie cnb release: 页面拉取失败，走 GitHub 兜底")
            return null
        }
        val releases = parseCnbReleases(html)
        if (releases.isEmpty()) {
            AndroidAgentLogger.info("magpie cnb release: 页面无可用 release（__NEXT_DATA__ 结构变化或只有草稿）")
            return null
        }
        return releases.first()
    }

    /**
     * 依次读 CNB release 的 update.json（仅当资产存在）、GitHub raw（含镜像）；返回文本与来源。
     *
     * [release] 由调用方传进来：CNB Release 页的 HTML 解析很贵，同一次调用里只解析一次。
     */
    private suspend fun fetchUpdateJsonWithSource(release: CnbRelease?): Pair<String, String>? {
        release?.updateJsonUrl?.let { url ->
            fetchText(url)?.let { return it to "cnb:${release.tag}" }
        }
        fetchTextAny(UPDATE_JSON)?.let { return it to "github" }
        return null
    }

    private suspend fun fetchUpdateJsonAny(): String? = fetchUpdateJsonWithSource(cnbRelease())?.first

    private const val MODULE_DIR = "/data/adb/modules/magpie"

    /** Bun 选型补丁的幂等标记：脚本里出现这行就说明已经打过「试跑验证」补丁。 */
    private const val BUN_VERIFY_MARK = "Fta Bun 选型"

    /** Bun 实体落位/自愈补丁的幂等标记：缓存必须是实体文件，且启动前/运行中能自愈。 */
    private const val BUN_HEAL_MARK = "Fta Bun 实体落位"

    /** service.sh 看门狗自愈补丁的幂等标记。 */
    private const val BUN_WATCHDOG_MARK = "Fta Bun 看门狗自愈"

    /** magpie.service 里 /proc/<pid>/cmdline 读取加超时的幂等标记。 */
    private const val TR_TIMEOUT_MARK = "Fta tr 超时"

    /** App 模式固定用独立端口，避免和 KSU 模块的 3425/3430 抢端口（真机验证可并存）。 */
    const val APP_API_PORT = 3445
    const val APP_WEB_PORT = 3440

    private val REQUIRED_ENTRIES = listOf(
        "bin/magpie",
        "bun/magpie-bun",
        "webroot/index.html",
        "scripts/magpie.service",
        "scripts/magpie.config",
        "service.sh",
    )

    /** 只改写文本文件，二进制不动。 */
    private val REWRITE_SUFFIXES = listOf(".sh", ".service", ".config", ".json")

    private val ELF_MAGIC = byteArrayOf(0x7F.toByte(), 0x45.toByte(), 0x4C.toByte(), 0x46.toByte())

    enum class Phase { Checking, Downloading, Verifying, Extracting, Rewriting, Installing, Done }

    data class Progress(
        val phase: Phase,
        val percent: Int = 0,
        val bytes: Long = 0,
        val total: Long = 0,
        val message: String = "",
    )

    data class InstallResult(val ok: Boolean, val message: String, val version: String = "")

    /** App 模式是否已安装（只看我们自己的目录，不看 KSU 模块）。 */
    suspend fun isAppModeInstalled(): Boolean {
        val root = MagpiePaths.root()
        val result = run("test -f $root/module.prop && echo 1 || echo 0", 10_000L)
        return result.ok && result.stdout.trim() == "1"
    }

    /** KSU/Magisk 模块模式是否存在（决定要不要提示并存冲突）。 */
    suspend fun isModuleInstalled(): Boolean {
        val result = run("test -f $MODULE_DIR/module.prop && echo 1 || echo 0", 10_000L)
        return result.ok && result.stdout.trim() == "1"
    }

    /** 已装版本的 module.prop `version=` 行（App 模式）。 */
    suspend fun installedVersion(): String {
        val root = MagpiePaths.root()
        val result = run("grep -m1 '^version=' $root/module.prop 2>/dev/null", 10_000L)
        return result.stdout.substringAfter("=", "").trim()
    }

    /**
     * 已装 BUN 版本：从 magpie 自管运行时目录取目录名。
     * App 模式下 bun 落在 `data/.config/magpie/runtimes/bun/<ver>/magpie-bun`；
     * 没装过则返回空串（界面显示「BUN 未安装」）。
     */
    suspend fun installedBunVersion(): String {
        val root = MagpiePaths.root()
        // 目录里混着 install-cache（字母序还排在 1.4.5 后面），必须按「纯版本号」过滤，
        // 不能取 ls 的最后一行。
        val result = run(
            "ls -1 $root/data/.config/magpie/runtimes/bun 2>/dev/null; " +
                "ls -1 $root/data/.cache/magpie/bun 2>/dev/null",
            8_000L,
        )
        val versionRegex = Regex("^\\d+(\\.\\d+)*$")
        return result.stdout.lines()
            .map { it.trim() }
            .filter { versionRegex.matches(it) }
            .maxByOrNull { v -> v.split('.').map { it.toIntOrNull() ?: 0 }.fold(0) { acc, n -> acc * 10000 + n } }
            .orEmpty()
    }

    /** 读远端版本：CNB Release tag 优先，拿不到再读 update.json（直连失败再走镜像）。 */
    suspend fun latestVersion(): String? = withContext(Dispatchers.IO) {
        val release = cnbRelease()
        if (release != null) return@withContext release.tag.ifBlank { null }
        val text = fetchUpdateJsonWithSource(null)?.first ?: return@withContext null
        runCatching { JSONObject(text).optString("version", "") }.getOrNull()?.ifBlank { null }
    }

    /**
     * 上游声明的 BUN 版本：update.json 的 `bun` 字段（例如 "1.4.5"）。
     * BUN 打在模块包里，所以它没有单独发版，只能跟着模块包一起更新；
     * 没写该字段时返回 null，界面显示「上游未声明」而不是误报可更新。
     */
    suspend fun latestBunVersion(): String? = withContext(Dispatchers.IO) {
        val text = fetchUpdateJsonAny() ?: return@withContext null
        runCatching { JSONObject(text).optString("bun", "") }.getOrNull()?.trim()?.ifBlank { null }
    }

    /**
     * 模块包实际字节数：优先读 update.json 的 zipSize；没写就对 zipUrl 发一次 HEAD 取
     * Content-Length。界面上的「约 XX MB」必须用这个真实值，不能拍脑袋写死。
     */
    suspend fun latestZipSize(): Long = withContext(Dispatchers.IO) {
        val release = cnbRelease()
        val text = fetchUpdateJsonWithSource(release)?.first
        val declared = text?.let {
            runCatching { JSONObject(it).optLong("zipSize", 0L) }.getOrNull() ?: 0L
        } ?: 0L
        if (declared > 0L) return@withContext declared
        if (release != null) {
            val len = headContentLength(release.zipUrl)
            if (len > 0L) return@withContext len
        }
        val updateZip = text?.let { runCatching { JSONObject(it).optString("zipUrl", "") }.getOrNull() }
        val url = chooseZipUrl(release?.zipUrl, updateZip, FALLBACK_ZIP)
        for (candidate in mirrorUrls(url)) {
            val len = headContentLength(candidate)
            if (len > 0L) return@withContext len
        }
        0L
    }

    private fun headContentLength(url: String): Long = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Fta-MagpieInstaller")
        }
        val length = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: 0L
        connection.disconnect()
        length
    }.getOrDefault(0L)

    private suspend fun latestZipUrl(): String? = withContext(Dispatchers.IO) {
        // CNB 优先：Release 页只解析一次，拿到直接走 CNB 直链（mirrorUrls 对非 GitHub URL 只返回自身）
        val release = cnbRelease()
        if (release != null) {
            val url = chooseZipUrl(release.zipUrl, null, FALLBACK_ZIP)
            AndroidAgentLogger.info("magpie module update source=cnb:${release.tag} zipHost=cnb.cool")
            return@withContext url
        }
        val (text, source) = fetchUpdateJsonWithSource(null) ?: return@withContext FALLBACK_ZIP
        val updateZip = runCatching { JSONObject(text).optString("zipUrl", "") }.getOrNull()
        val url = chooseZipUrl(null, updateZip, FALLBACK_ZIP)
        AndroidAgentLogger.info("magpie module update source=$source zipHost=${url.substringAfter("://").substringBefore("/").take(40)}")
        url
    }

    /**
     * 完整安装：下载 → 校验 → 解压 → 改写 → 搬到 ROOT。
     * 直连失败会换镜像再试一次。
     */
    fun install(
        context: Context,
        onProgress: (Progress) -> Unit,
        onDone: (InstallResult) -> Unit,
    ) {
        installScope.launch { onDone(doInstall(context, onProgress, null)) }
    }

    /** 从用户选择的本地 ZIP 安装 App 模式：先复制到沙盒缓存，再复用在线安装的完整校验与改写流水线。 */
    fun installLocalZip(
        context: Context,
        source: Uri,
        onProgress: (Progress) -> Unit,
        onDone: (InstallResult) -> Unit,
    ) {
        installScope.launch {
            val copied = runCatching {
                val workDir = File(context.cacheDir, "magpie-install").apply { mkdirs() }
                val target = File(workDir, "magpie-local.zip")
                context.contentResolver.openInputStream(source)?.use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output) }
                } ?: error("无法读取所选文件")
                target
            }
            onDone(copied.fold(
                onSuccess = { doInstall(context, onProgress, it) },
                onFailure = { InstallResult(false, "读取本地模块包失败：${it.message ?: it.javaClass.simpleName}") },
            ))
        }
    }

    private suspend fun doInstall(
        context: Context,
        onProgress: (Progress) -> Unit,
        localZip: File?,
    ): InstallResult = withContext(Dispatchers.IO) {
        MagpiePaths.attach(context)
        val root = MagpiePaths.root()
        onProgress(Progress(Phase.Checking, message = if (localZip != null) "读取本地模块包" else "读取最新版本信息"))
        val workDir = File(context.cacheDir, "magpie-install").apply { mkdirs() }
        val zipFile = if (localZip != null) localZip else File(workDir, "magpie.zip").also { it.delete() }
        val stageDir = File(workDir, "stage")
        if (localZip == null) {
            val zipUrl = latestZipUrl() ?: FALLBACK_ZIP
            val candidates = mirrorUrls(zipUrl)
            var downloaded = DownloadOutcome(false, "")
            for (candidate in candidates) {
                downloaded = download(candidate, zipFile, onProgress)
                if (downloaded.ok) {
                    AndroidAgentLogger.info("magpie install download ok via ${candidate.take(80)}")
                    break
                }
                AndroidAgentLogger.info("magpie install download failed via ${candidate.take(80)}: ${downloaded.message.take(80)}")
                zipFile.delete()
            }
            if (!downloaded.ok) {
                return@withContext InstallResult(false, "下载失败：${downloaded.message.ifBlank { "直连与镜像都不通" }}")
            }
        }

        onProgress(Progress(Phase.Verifying, message = "校验压缩包"))
        val missing = runCatching {
            ZipFile(zipFile).use { zip -> REQUIRED_ENTRIES.filter { zip.getEntry(it) == null } }
        }.getOrElse { return@withContext InstallResult(false, "压缩包损坏：${it.message}") }
        if (missing.isNotEmpty()) {
            zipFile.delete()
            return@withContext InstallResult(false, "压缩包缺少文件：${missing.joinToString("、")}")
        }
        val elfOk = runCatching {
            ZipFile(zipFile).use { zip ->
                val bytes = ByteArray(4)
                zip.getInputStream(zip.getEntry("bin/magpie")).use { it.read(bytes) }
                bytes.contentEquals(ELF_MAGIC)
            }
        }.getOrDefault(false)
        if (!elfOk) {
            zipFile.delete()
            return@withContext InstallResult(false, "bin/magpie 不是 ELF，包可能被替换")
        }

        onProgress(Progress(Phase.Extracting, message = "解压到沙盒"))
        runCatching {
            stageDir.deleteRecursively()
            stageDir.mkdirs()
            ZipFile(zipFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val target = File(stageDir, entry.name)
                    target.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(target).use { output -> input.copyTo(output) }
                    }
                }
            }
        }.getOrElse { return@withContext InstallResult(false, "解压失败：${it.message}") }

        onProgress(Progress(Phase.Rewriting, message = "改写脚本里的路径"))
        val rewritten = rewritePaths(stageDir, root)
        if (rewritten <= 0) {
            return@withContext InstallResult(false, "没找到可改写的脚本，包结构可能变了")
        }
        adjustConfig(stageDir)
        disableSchedule(stageDir)
        patchScripts(stageDir)

        onProgress(Progress(Phase.Installing, message = "安装到 $root"))
        // root 单次调用上限 30 秒（根执行器 MAX_TIMEOUT_MS），
        // 168 MB 的 cp -a 装到一半会被掐断 —— 实测 1.0.20 装完 bin/bun 就停摆，
        // webroot 没落地、status 读不出来、页面 ②③ 组整个消失。
        // 所以复制放后台跑，用完成标记轮询，落地后再校验。
        val marker = "$root/.install-done"
        val stagePath = stageDir.absolutePath
        val allowLegacyMigration = RootAccess.isGranted
        val kickoff = buildString {
            append("mkdir -p ").append(root).append(" ").append(root).append("/run; ")
            append(": > ").append(root).append("/run/migrate.log 2>/dev/null; ")
            append("df -k ").append(root).append(" 2>/dev/null | awk 'NR==2{print \"free_kb \"\$4}' >> ")
            append(root).append("/run/migrate.log; ")
            if (allowLegacyMigration) {
                val legacy = MagpiePaths.legacyRoot()
                append("if [ ! -f ").append(root).append("/data/.config/magpie/logins.json ]; then ")
                append("for _l in ").append(legacy).append(" ").append(MagpiePaths.CLASSIC_LEGACY_ROOT).append("; do ")
                append("if [ -d \"\$_l\" ] && [ \"\$_l\" != ").append(root).append(" ]; then ")
                // 旧实例还在写的时候复制会拿到半截 json，先停一次（best effort）
                append("if [ -x \"\$_l/scripts/magpie.service\" ]; then ")
                append("sh \"\$_l/scripts/magpie.service\" stop >/dev/null 2>&1; sleep 1; fi; ")
                append("if cp -a \"\$_l\"/. ").append(root).append("/ 2>>").append(root).append("/run/migrate.log; then ")
                append("echo \"migrated from \$_l\" >> ").append(root).append("/run/migrate.log; ")
                append("else echo \"copy failed from \$_l\" >> ").append(root).append("/run/migrate.log; fi; ")
                append("fi; done; ")
                // 旧目录里的 *.lock 搬过来会让新实例以为有别人持锁，迁移后清掉（运行中的实例已停）
                append("find ").append(root).append("/data/.config/magpie -maxdepth 1 -name '*.lock' -delete 2>/dev/null; ")
                append("fi; ")
            }
            append("rm -rf ").append(root).append("/bin ").append(root).append("/bun ")
            append(root).append("/scripts ").append(root).append("/webroot ")
            append(root).append("/META-INF ").append(root).append("/*.sh ").append(root).append("/module.prop; ")
            append("mkdir -p ").append(root).append("/data ").append(root).append("/run; ")
            // 重装不该继承「手动停止」，否则 watchdog/复活器都不拉
            append("rm -f ").append(root).append("/run/.user_stopped; ")
            append("rm -f ").append(marker).append("; ")
            append("setsid sh -c 'cp -a ").append(stagePath).append("/. ").append(root).append("/; ")
            append("chmod 755 ").append(root).append("/bin/magpie ").append(root).append("/bun/magpie-bun; ")
            append("chmod 755 ").append(root).append("/*.sh ").append(root).append("/scripts/*.sh 2>/dev/null; ")
            append("chmod 700 ").append(root).append("; echo OK > ").append(marker)
            append("' >/dev/null 2>&1 & echo STARTED")
        }
        val started = run(kickoff, 15_000L)
        if (!started.ok || !started.stdout.contains("STARTED")) {
            return@withContext InstallResult(false, "启动复制失败：${started.errorCode.ifBlank { started.stderr.trim().take(200) }}")
        }
        var copied = false
        var waited = 0L
        while (waited < 300_000L) {
            delay(2_000L)
            waited += 2_000L
            val probe = run("test -f $marker && echo 1 || echo 0", 8_000L)
            if (probe.ok && probe.stdout.trim() == "1") {
                copied = true
                break
            }
        }
        run("rm -f $marker", 8_000L)
        if (!copied) {
            return@withContext InstallResult(false, "复制超时（300 秒未完成），请重试")
        }
        val verify = run("test -f $root/module.prop -a -x $root/bin/magpie && echo 1 || echo 0", 10_000L)
        if (verify.stdout.trim() != "1") {
            return@withContext InstallResult(false, "落地校验失败：module.prop 或 bin/magpie 缺失")
        }
        // 迁移结果要能在界面上看见：失败不能当成"全新安装"糊过去
        val migrateLog = run("cat $root/run/migrate.log 2>/dev/null | tail -n 20", 8_000L).stdout
        val hasLogins = run("test -f $root/data/.config/magpie/logins.json && echo 1 || echo 0", 8_000L)
            .stdout.trim() == "1"

        stageDir.deleteRecursively()
        zipFile.delete()

        onProgress(Progress(Phase.Done, percent = 100, message = "安装完成"))
        // 版本从装好的 module.prop 读，不再为拿版本号多发一次网络请求
        val note = when {
            migrateLog.contains("copy failed") -> "；旧数据迁移失败，详见 $root/run/migrate.log"
            migrateLog.contains("migrated from") -> "；已继承旧目录数据"
            !hasLogins -> "；未发现旧登录态，插件需要重新登录"
            else -> ""
        }
        InstallResult(true, "已安装到 $root$note", installedVersion())
    }

    /** 卸载 App 模式：先停服务再删目录。KSU 模块不受影响。 */
    suspend fun uninstall(): InstallResult = withContext(Dispatchers.IO) {
        val root = MagpiePaths.root()
        val command = "sh $root/scripts/magpie.service stop >/dev/null 2>&1; sleep 1; rm -rf $root; echo REMOVED"
        val result = run(command, 60_000L, maxBytes = 8 * 1024)
        if (result.ok && result.stdout.contains("REMOVED")) {
            InstallResult(true, "已删除 $root")
        } else {
            InstallResult(false, "卸载失败：${result.errorCode.ifBlank { result.stderr.trim().take(200) }}")
        }
    }

    /** 文本文件里的路径改写，返回改过的文件数。 */
    private fun rewritePaths(root: File, installRoot: String): Int {
        var changed = 0
        root.walkTopDown().filter { it.isFile }.forEach { file ->
            if (REWRITE_SUFFIXES.none { file.name.endsWith(it) }) return@forEach
            val original = runCatching { file.readText() }.getOrNull() ?: return@forEach
            if ("/data/adb" !in original && "*magpie*" !in original) return@forEach
            val rewritten = original
                .replace("/data/adb/modules_update/magpie", installRoot)
                .replace("/data/adb/modules/magpie", installRoot)
                .replace("/data/adb/magpie", installRoot)
                .replace("*magpie*", "*-magpie*")
            if (rewritten != original) {
                runCatching { file.writeText(rewritten) }
                changed += 1
            }
        }
        return changed
    }

    /**
     * 把 config 里的监听端口改成 App 模式专用端口。
     * 不改的话默认仍是 0.0.0.0:3425，会和已装 KSU 模块抢端口：模块先占住时，
     * 新实例只会打印「another magpie serves the gateway there」然后空转。
     */
    private fun adjustConfig(root: File) {
        val config = File(root, "scripts/magpie.config")
        if (!config.isFile) return
        val original = runCatching { config.readText() }.getOrNull() ?: return
        var text = original.replace(
            Regex("(?m)^MAGPIE_ADDR=.*$"),
            "MAGPIE_ADDR=\"0.0.0.0:$APP_API_PORT\"",
        )
        val webLine = Regex("(?m)^#?\\s*MAGPIE_WEB_ADDR=.*$")
        text = if (webLine.containsMatchIn(text)) {
            webLine.replace(text, "MAGPIE_WEB_ADDR=\"0.0.0.0:$APP_WEB_PORT\"")
        } else {
            text + "\nMAGPIE_WEB_ADDR=\"0.0.0.0:$APP_WEB_PORT\"\n"
        }
        if (text != original) runCatching { config.writeText(text) }
    }

    /**
     * 彻底去掉模块自带的定时启停：把 service.sh 里 `magpie-schedule.sh ensure` 那行注释掉，
     * 并移除调度脚本本体。否则每次启动 service.sh 都会把调度器拉起来，跟「已移除」自相矛盾。
     */
    private fun disableSchedule(root: File) {
        val serviceSh = File(root, "service.sh")
        if (serviceSh.isFile) {
            val text = runCatching { serviceSh.readText() }.getOrNull()
            if (text != null) {
                val patched = text.lines().joinToString("\n") { line ->
                    if (line.contains("magpie-schedule.sh") && !line.trimStart().startsWith("#")) {
                        "# 定时启停已由 Fta 移除：$line"
                    } else {
                        line
                    }
                }
                if (patched != text) runCatching { serviceSh.writeText(patched) }
            }
        }
        File(root, "scripts/magpie-schedule.sh").delete()
    }

    /**
     * App 模式脚本补丁：在 stage 里打，重装自动重打，不改上游 zip。
     *
     * 1) magpie-selfcheck.sh 的 bun 探测只认 `data/.cache/magpie/bun/<ver>/magpie-bun`，
     *    而 App 模式的 bun 由 magpie 自己落在 `data/.config/magpie/runtimes/bun/<ver>/`，
     *    不补就一路 `× 找不到 Android 版 Bun` + `结论: bun 缺失, 插件装不上`（实测误报）。
     * 2) magpie-bin-update.sh 收尾不写 `webroot/update.json`，面板更新区块永远显示
     *    安装包自带的老版本号（实测 0.1.6147，真实 0.1.6275）。补一个 write_state，
     *    每次更新流程成功后回写真实版本。
     */
    private fun patchScripts(root: File) {
        patchSelfcheckBun(root)
        patchServiceBun(root)
        patchServiceTrTimeout(root)
        patchServiceWatchdogBun(root)
        patchBinUpdateState(root)
    }

    private fun patchSelfcheckBun(root: File) {
        val file = File(root, "scripts/magpie-selfcheck.sh")
        val text = runCatching { file.readText() }.getOrNull() ?: return
        if (BUN_HEAL_MARK in text) return
        val oldCache = "export BUN_INSTALL_CACHE_DIR=\"\$MP/data/.cache/magpie/bun/install-cache\""
        val newCache = "case \"\$_bun\" in */.config/magpie/runtimes/bun/*) BUNROOT=\$(dirname \"\$(dirname \"\$_bun\")\") ;; " +
            "*) BUNROOT=\"\$MP/data/.cache/magpie/bun\" ;; esac; " +
            "export BUN_INSTALL_CACHE_DIR=\"\$BUNROOT/install-cache\""
        var out = replaceBunLookup(text, "\$MP")
        if (out == text && BUN_VERIFY_MARK in text) out = replaceOldBunBlock(out, "\$MP")
        if (oldCache in out) out = out.replace(oldCache, newCache)
        if (out != text) runCatching { file.writeText(out) }
    }

    /**
     * magpie.service 里 Bun 的查找同样只认 `data/.cache/magpie/bun/<ver>/magpie-bun`，
     * 命中不到就不 export MAGPIE_BUN —— magpie 转而去下官方 glibc 版 Bun，Android 上
     * execve 找不到 /lib/ld-linux-aarch64.so.1，报「this system can't start the Bun
     * magpie downloaded … no such file or directory」，插件装不上。
     *
     * v1.1.6 起这里只补了「runtimes 目录也在候选里」，但仍是 `ls | head -1`：
     * 文件在就算可用。App 模式下 magpie 自己下的 glibc 版正好落在
     * `data/.config/magpie/runtimes/bun/<ver>/magpie-bun`，被排在最前 → 选中 →
     * 写进 MAGPIE_BUN → 插件全装不上（社区反馈的那条报错）。
     *
     * v1.1.10 起改成「试跑验证」：每份候选都跑 `--version`，只认真出版本号的那份；
     * 选定后落位到 magpie 自查找用的 `.cache/magpie/bun/<ver>/`，并把缓存里的
     * 坏副本顶掉；一份都跑不起来就 unset，让 magpie 自己报明确的错。
     */
    private fun patchServiceBun(root: File) {
        val file = File(root, "scripts/magpie.service")
        val text = runCatching { file.readText() }.getOrNull() ?: return
        if (BUN_HEAL_MARK in text) return
        var out = replaceBunLookup(text, "\$magpie_path")
        if (out == text && BUN_VERIFY_MARK in text) {
            out = replaceOldBunBlock(out, "\$magpie_path")
        }
        if (out == text && "ln -sfn \"\$_bun\" \"\$_cache/magpie-bun\"" in out) {
            out = replaceVerGtBunBlock(out, "\$magpie_path")
        }
        if (out != text) runCatching { file.writeText(out) }
    }

    /**
     * 把脚本里的 Bun 选型整段换成「试跑验证 + 实体落位 + 启动前自愈」。
     * [pathVar] 是脚本里的模块根变量名（`$magpie_path` / `$MP`）。
     * 命中不了就原样返回 —— 上游脚本结构变了也不要写坏文件。
     */
    private fun replaceBunLookup(text: String, pathVar: String): String {
        val oldA = "  _bun=\$(ls \"$pathVar/data/.cache/magpie/bun\"/*/magpie-bun 2>/dev/null | head -1)"
        val oldB = "  _bun=\$(ls \"$pathVar/data/.cache/magpie/bun\"/*/magpie-bun " +
            "\"$pathVar/data/.config/magpie/runtimes/bun\"/*/magpie-bun 2>/dev/null | head -1)"
        val oldSelfcheck = "_bun=\$(ls \"$pathVar/data/.cache/magpie/bun\"/*/magpie-bun 2>/dev/null | head -1)"
        val hit = when {
            oldA in text -> oldA
            oldB in text -> oldB
            oldSelfcheck in text -> oldSelfcheck
            else -> return text
        }
        val indent = if (hit.startsWith("  ")) "  " else ""
        var out = text.replace(hit, buildBunLookupBlock(indent, pathVar))
        // 原来那行 export 已被整段替换掉，残留的旧行要清掉，否则会覆盖验证结果
        out = Regex("""\n[ \t]*\[ -n "${'$'}_bun" \] && export MAGPIE_BUN="${'$'}_bun"""").replace(out, "")
        return out
    }

    private fun buildBunLookupBlock(indent: String, pathVar: String): String {
        return "$indent# $BUN_VERIFY_MARK: 只认「--version 真出版本号」的 Bun。" +
            "glibc 版文件同样存在, execve 却回 ENOENT（/lib/ld-linux-aarch64.so.1 不在这台机上），" +
            "光看文件在不在会选错、插件装不上。\n" +
            "${indent}_bun=\"\"\n" +
            "${indent}for _fb in \"\${MAGPIE_BUN:-}\" \"$pathVar/data/.config/magpie/runtimes/bun\"/*/magpie-bun \\\n" +
            "${indent}           \"$pathVar/bun/magpie-bun\" \"$pathVar/data/.cache/magpie/bun\"/*/magpie-bun; do\n" +
            "${indent}  [ -n \"\$_fb\" ] || continue\n" +
            "${indent}  [ -f \"\$_fb\" ] && [ -x \"\$_fb\" ] || continue\n" +
            "${indent}  _fv=\$(\"\$_fb\" --version 2>/dev/null | head -1 | tr -d ' \\r')\n" +
            "${indent}  case \"\$_fv\" in [0-9]*.[0-9]*.[0-9]*) _bun=\"\$_fb\"; _fver=\${_fv%%+*}; break ;; esac\n" +
            "${indent}done\n" +
            "${indent}if [ -n \"\$_bun\" ]; then\n" +
            "${indent}  _fcache=\"$pathVar/data/.cache/magpie/bun/\$_fver\"\n" +
            "${indent}  mkdir -p \"\$_fcache\" 2>/dev/null\n" +
            "${indent}  if [ \"\$_bun\" != \"\$_fcache/magpie-bun\" ]; then\n" +
            "${indent}    _fcv=\$(\"\$_fcache/magpie-bun\" --version 2>/dev/null | head -1 | tr -d ' \\r')\n" +
            "${indent}    case \"\$_fcv\" in\n" +
            "${indent}      [0-9]*.[0-9]*.[0-9]*) _bun=\"\$_fcache/magpie-bun\" ;;\n" +
            "${indent}      *)\n" +
            "${indent}        # $BUN_HEAL_MARK: 缓存必须是可执行实体文件, 不能是指向 bun/ 的软链; 先删旧文件再写 .tmp 原子替换\n" +
            "${indent}        rm -f \"\$_fcache/magpie-bun\" 2>/dev/null\n" +
            "${indent}        busybox cp -f \"\$_bun\" \"\$_fcache/.magpie-bun.tmp\" 2>/dev/null || cp -f \"\$_bun\" \"\$_fcache/.magpie-bun.tmp\" 2>/dev/null\n" +
            "${indent}        chmod 755 \"\$_fcache/.magpie-bun.tmp\" 2>/dev/null\n" +
            "${indent}        busybox mv -f \"\$_fcache/.magpie-bun.tmp\" \"\$_fcache/magpie-bun\" 2>/dev/null || mv -f \"\$_fcache/.magpie-bun.tmp\" \"\$_fcache/magpie-bun\" 2>/dev/null\n" +
            "${indent}        _fcv=\$(\"\$_fcache/magpie-bun\" --version 2>/dev/null | head -1 | tr -d ' \\r')\n" +
            "${indent}        case \"\$_fcv\" in [0-9]*.[0-9]*.[0-9]*) _bun=\"\$_fcache/magpie-bun\" ;; esac ;;\n" +
            "${indent}    esac\n" +
            "${indent}  fi\n" +
            "${indent}  export MAGPIE_BUN=\"\$_bun\"\n" +
            bunHealBlock(indent + "  ", pathVar) +
            "${indent}else\n" +
            "${indent}  unset MAGPIE_BUN\n" +
            "${indent}fi"
    }

    /** 启动前自愈：MAGPIE_BUN 指向的文件没了/空了，就从模块自带 bun 重建实体缓存。 */
    private fun bunHealBlock(indent: String, pathVar: String): String {
        return "$indent# $BUN_HEAL_MARK: 启动前自愈 —— MAGPIE_BUN 指向的文件没了/空了就重建\n" +
            "${indent}if [ -n \"\${MAGPIE_BUN:-}\" ] && { [ ! -x \"\$MAGPIE_BUN\" ] || [ ! -s \"\$MAGPIE_BUN\" ]; }; then\n" +
            "${indent}  _hb=\"$pathVar/bun/magpie-bun\"\n" +
            "${indent}  if [ -x \"\$_hb\" ] && [ -s \"\$_hb\" ]; then\n" +
            "${indent}    _hv=\$(\"\$_hb\" --version 2>/dev/null | head -1 | tr -d ' \\r'); _hv=\${_hv%%+*}\n" +
            "${indent}    case \"\$_hv\" in\n" +
            "${indent}      [0-9]*.[0-9]*.[0-9]*)\n" +
            "${indent}        _hc=\"$pathVar/data/.cache/magpie/bun/\$_hv\"\n" +
            "${indent}        mkdir -p \"\$_hc\" 2>/dev/null\n" +
            "${indent}        rm -f \"\$_hc/magpie-bun\" 2>/dev/null\n" +
            "${indent}        busybox cp -f \"\$_hb\" \"\$_hc/.magpie-bun.tmp\" 2>/dev/null || cp -f \"\$_hb\" \"\$_hc/.magpie-bun.tmp\" 2>/dev/null\n" +
            "${indent}        chmod 755 \"\$_hc/.magpie-bun.tmp\" 2>/dev/null\n" +
            "${indent}        busybox mv -f \"\$_hc/.magpie-bun.tmp\" \"\$_hc/magpie-bun\" 2>/dev/null || mv -f \"\$_hc/.magpie-bun.tmp\" \"\$_hc/magpie-bun\" 2>/dev/null\n" +
            "${indent}        [ -x \"\$_hc/magpie-bun\" ] && [ -s \"\$_hc/magpie-bun\" ] && export MAGPIE_BUN=\"\$_hc/magpie-bun\"\n" +
            "${indent}        ;;\n" +
            "${indent}    esac\n" +
            "${indent}  fi\n" +
            "${indent}fi\n"
    }

    /** 旧补丁版（带 `# Fta Bun 选型`）整段升级成实体落位 + 启动前自愈版。 */
    private fun replaceOldBunBlock(text: String, pathVar: String): String {
        val markIdx = text.indexOf(BUN_VERIFY_MARK)
        if (markIdx < 0) return text
        val prevNl = text.lastIndexOf('\n', markIdx)
        val start = if (prevNl < 0) 0 else prevNl + 1
        val indent = text.substring(start, markIdx).takeWhile { it == ' ' || it == '\t' }
        var pos = text.indexOf('\n', markIdx)
        var end = -1
        while (pos in 0 until text.length) {
            val lineStart = pos + 1
            val nl = text.indexOf('\n', lineStart)
            val lineEnd = if (nl < 0) text.length else nl
            if (text.substring(lineStart, lineEnd) == indent + "fi") {
                end = lineEnd
                break
            }
            pos = nl
        }
        if (end < 0) return text
        return text.substring(0, start) + buildBunLookupBlock(indent, pathVar) + text.substring(end)
    }

    /** 上游 v2.6.2 版（`_ver_gt` 取最大版本，`_cache` + `ln -sfn` 落位）的落位与自愈补丁。 */
    private fun replaceVerGtBunBlock(text: String, pathVar: String): String {
        val oldPlace = "      ln -sfn \"\$_bun\" \"\$_cache/magpie-bun\" 2>/dev/null ||\n" +
            "        cp -f \"\$_bun\" \"\$_cache/magpie-bun\" 2>/dev/null\n"
        if (oldPlace !in text) return text
        val newPlace = "      # $BUN_HEAL_MARK: 缓存必须是可执行实体文件, 不能是指向 bun/ 的软链; 先删旧文件再写 .tmp 原子替换\n" +
            "      rm -f \"\$_cache/magpie-bun\" 2>/dev/null\n" +
            "      busybox cp -f \"\$_bun\" \"\$_cache/.magpie-bun.tmp\" 2>/dev/null || cp -f \"\$_bun\" \"\$_cache/.magpie-bun.tmp\" 2>/dev/null\n" +
            "      chmod 755 \"\$_cache/.magpie-bun.tmp\" 2>/dev/null\n" +
            "      busybox mv -f \"\$_cache/.magpie-bun.tmp\" \"\$_cache/magpie-bun\" 2>/dev/null || mv -f \"\$_cache/.magpie-bun.tmp\" \"\$_cache/magpie-bun\" 2>/dev/null\n"
        var out = text.replace(oldPlace, newPlace)
        val oldExport = "    export MAGPIE_BUN=\"\$_bun\"\n"
        if (oldExport in out) out = out.replace(oldExport, oldExport + bunHealBlock("    ", pathVar))
        return out
    }

    /**
     * magpie.service 里 `/proc/<pid>/cmdline` 的 tr 没超时：被查 PID 恰好消失时
     * toybox tr 读 /proc 会死循环空转、吃满一个核。v2.6.4 有两种写法：
     *   - `tr '\0' '\n' < "/proc/<pid>/cmdline" 2>/dev/null | head -n 1` → `_cmdline "<pid>"`
     *   - `tr '\0' ' ' < "/proc/<pid>/cmdline" 2>/dev/null` → `_cmdline_all "<pid>"`
     * 两轮替换都换成带 `timeout 2` 的 helper，幂等标记 [TR_TIMEOUT_MARK]。
     */
    private fun patchServiceTrTimeout(root: File) {
        val file = File(root, "scripts/magpie.service")
        val text = runCatching { file.readText() }.getOrNull() ?: return
        if (TR_TIMEOUT_MARK in text) return
        val out = patchServiceScriptTrTimeout(text)
        if (out != text) runCatching { file.writeText(out) }
    }

    /** 纯函数：替换 magpie.service 两种无超时 cmdline tr，并注入 `_cmdline()`/`_cmdline_all()` helper。 */
    internal fun patchServiceScriptTrTimeout(text: String): String {
        if (TR_TIMEOUT_MARK in text) return text
        val reNewline = Regex(
            """tr '\\0' '\\n' < "/proc/(${'$'}\{?[A-Za-z0-9_]+\}?)/cmdline" 2>/dev/null\s*\|\s*head\s+-n\s*1""",
        )
        val reSpace = Regex("""tr '\\0' ' ' < "/proc/(${'$'}\{?[A-Za-z0-9_]+\}?)/cmdline" 2>/dev/null""")
        var hits = 0
        var out = reNewline.replace(text) { m ->
            hits++
            "_cmdline \"${m.groupValues[1]}\""
        }
        out = reSpace.replace(out) { m ->
            hits++
            "_cmdline_all \"${m.groupValues[1]}\""
        }
        if (hits == 0) return text
        val helper = listOf(
            "# $TR_TIMEOUT_MARK: /proc/<pid>/cmdline 读取加 2 秒超时，避免 toybox tr 在 PID 消失后空转",
            "_cmdline() {",
            "  timeout 2 /system/bin/toybox tr '\\0' '\\n' < \"/proc/\$1/cmdline\" 2>/dev/null | head -n 1",
            "}",
            "_cmdline_all() {",
            "  timeout 2 /system/bin/toybox tr '\\0' ' ' < \"/proc/\$1/cmdline\" 2>/dev/null",
            "}",
            "",
        )
        val lines = out.split("\n").toMutableList()
        val fnIdx = lines.indexOfFirst { it.trimStart().startsWith("magpie_pid()") }
        val insertAt = when {
            fnIdx >= 0 -> fnIdx
            lines.firstOrNull()?.startsWith("#!") == true -> 1
            else -> 0
        }
        lines.addAll(insertAt, helper)
        return lines.joinToString("\n")
    }

    /**
     * service.sh 看门狗注入块里读 `/proc/<pid>/environ` 的 tr 也加超时；
     * 旧版 service.sh 已含 [BUN_WATCHDOG_MARK] 时只就地升级这一行。
     */
    internal fun patchServiceWatchdogTrTimeout(text: String): String {
        val oldCmd = "\$(tr '\\0' '\\n' < \"/proc/\$_mpid/environ\" 2>/dev/null"
        val newCmd = "\$(timeout 2 /system/bin/toybox tr '\\0' '\\n' < \"/proc/\$_mpid/environ\" 2>/dev/null"
        if (oldCmd !in text) return text
        return text.replace(oldCmd, newCmd)
    }

    /** service.sh 看门狗循环每 20 秒巡检：运行实例的 MAGPIE_BUN 没了/空了就按实例环境重建。 */
    private fun patchServiceWatchdogBun(root: File) {
        val file = File(root, "service.sh")
        val text = runCatching { file.readText() }.getOrNull() ?: return
        if (BUN_WATCHDOG_MARK in text) {
            val out = patchServiceWatchdogTrTimeout(text)
            if (out != text) runCatching { file.writeText(out) }
            return
        }
        val anchor = "    sleep 20\n"
        if (anchor !in text) return
        val block = """    # Fta Bun 看门狗自愈: 运行中实例的 MAGPIE_BUN 指向的文件没了/空了就按实例环境重建
    if [ -f "${'$'}MP/run/magpie.pid" ]; then
      _mpid=${'$'}(cat "${'$'}MP/run/magpie.pid" 2>/dev/null)
      [ -n "${'$'}_mpid" ] && [ -d "/proc/${'$'}_mpid" ] && {
        _mb=${'$'}(timeout 2 /system/bin/toybox tr '\0' '\n' < "/proc/${'$'}_mpid/environ" 2>/dev/null | sed -n 's/^MAGPIE_BUN=//p' | head -1)
        if [ -n "${'$'}_mb" ] && { [ ! -x "${'$'}_mb" ] || [ ! -s "${'$'}_mb" ]; }; then
          _sb=""
          for _c in "${'$'}MP/bun/magpie-bun" "${'$'}MP/bun/magpie-bun.pristine" "${'$'}MP/data/.config/magpie/runtimes/bun"/*/magpie-bun "${'$'}MP/data/.cache/magpie/bun"/*/magpie-bun; do
            if [ -x "${'$'}_c" ] && [ -s "${'$'}_c" ]; then _sb="${'$'}_c"; break; fi
          done
          if [ -n "${'$'}_sb" ]; then
            _sv=${'$'}("${'$'}_sb" --version 2>/dev/null | head -1 | tr -d ' \r'); _sv=${'$'}{_sv%%+*}
            _sd=${'$'}(dirname "${'$'}_mb"); mkdir -p "${'$'}_sd" 2>/dev/null
            rm -f "${'$'}_mb" 2>/dev/null
            busybox cp -f "${'$'}_sb" "${'$'}_sd/.magpie-bun.tmp" 2>/dev/null || cp -f "${'$'}_sb" "${'$'}_sd/.magpie-bun.tmp" 2>/dev/null
            chmod 755 "${'$'}_sd/.magpie-bun.tmp" 2>/dev/null
            busybox mv -f "${'$'}_sd/.magpie-bun.tmp" "${'$'}_mb" 2>/dev/null || mv -f "${'$'}_sd/.magpie-bun.tmp" "${'$'}_mb" 2>/dev/null
            [ -s "${'$'}_mb" ] && wlog "Bun 缓存丢失/损坏, 已按实例环境自愈重建: ${'$'}_mb (版本 ${'$'}{_sv:-?})"
          fi
        fi
      }
    fi
"""
        val out = patchServiceWatchdogTrTimeout(text.replaceFirst(anchor, anchor + block))
        if (out != text) runCatching { file.writeText(out) }
    }

    private fun patchBinUpdateState(root: File) {
        val file = File(root, "scripts/magpie-bin-update.sh")
        val text = runCatching { file.readText() }.getOrNull() ?: return
        if ("write_state()" in text) return
        val anchor = "  printf '%s\\n' \"\$_v\" > \"\$VERFILE\" 2>/dev/null\n}"
        if (anchor !in text) return
        val stateFn = anchor + """

# 面板更新区块读 webroot/update.json 显示「已是最新 X」；本脚本原先完全不碰它，
# 于是 CLI/App 触发更新后面板仍显示安装包自带的老版本号。
write_state() { # ${'$'}1=版本(空则读二进制) ${'$'}2=stage(默认 done)
  _st="${'$'}MODDIR/webroot/update.json"
  [ -d "${'$'}MODDIR/webroot" ] || return 0
  _sv=${'$'}{1:-${'$'}(ver_of "${'$'}BIN")}
  [ -n "${'$'}_sv" ] || return 0
  _now=${'$'}(date +%s)
  printf '{"running":false,"stage":"%s","msg":"已是最新 %s","current":"%s","latest":"%s","ts":%s,"hb":%s}\n' \
    "${'$'}{2:-done}" "${'$'}_sv" "${'$'}_sv" "${'$'}_sv" "${'$'}_now" "${'$'}_now" > "${'$'}_st" 2>/dev/null
  chmod 644 "${'$'}_st" 2>/dev/null
  return 0
}"""
        var out = text.replace(anchor, stateFn)
        val oldRun = """  _do_update "${'$'}@"
  _rc=${'$'}?
  release
  return ${'$'}_rc
}"""
        val newRun = """  _do_update "${'$'}@"
  _rc=${'$'}?
  release
  [ "${'$'}_rc" = "0" ] && write_state "" done
  return ${'$'}_rc
}"""
        if (oldRun in out) out = out.replace(oldRun, newRun)

        // 3) 锁只认「活着」，不认「活着但卡死」：实测有 shell 收不到 SIGCHLD 挂在 sigsuspend，
        //    锁一直占着，之后所有更新都立即 EXIT=3 退出。加锁龄接管，并在每次下载尝试时刷新锁龄。
        val oldGuard = """    if lock_holder_alive "${'$'}_p" "magpie-bin-update.sh"; then
      return 1
    fi
    _mt=${'$'}(stat -c %Y "${'$'}LOCKDIR" 2>/dev/null)
    _age=0
    [ -n "${'$'}_mt" ] && _age=${'$'}(( ${'$'}(date +%s) - _mt ))
    log "清理失效锁（pid=${'$'}{_p:-空} 不属于更新进程，锁龄 ${'$'}_age}s）"
    rm -rf "${'$'}LOCKDIR" 2>/dev/null"""
        val newGuard = """    _mt=${'$'}(stat -c %Y "${'$'}LOCKDIR" 2>/dev/null)
    _age=0
    [ -n "${'$'}_mt" ] && _age=${'$'}(( ${'$'}(date +%s) - _mt ))
    if lock_holder_alive "${'$'}_p" "magpie-bin-update.sh"; then
      if [ "${'$'}_age" -lt "${'$'}{MAGPIE_LOCK_MAX_AGE:-900}" ]; then
        return 1
      fi
      log "接管卡死的更新锁（pid=${'$'}{_p:-空}，锁龄 ${'$'}_age}s）"
    else
      log "清理失效锁（pid=${'$'}{_p:-空} 不属于更新进程，锁龄 ${'$'}_age}s）"
    fi
    rm -rf "${'$'}LOCKDIR" 2>/dev/null"""
        if (oldGuard in out) out = out.replace(oldGuard, newGuard)

        val oldTry = """    while [ "${'$'}_try" -lt 3 ]; do
      _try=${'$'}((_try + 1))"""
        val newTry = """    while [ "${'$'}_try" -lt 3 ]; do
      _try=${'$'}((_try + 1))
      touch "${'$'}LOCKDIR" 2>/dev/null"""
        if (oldTry in out) out = out.replace(oldTry, newTry)

        if (out != text) runCatching { file.writeText(out) }
    }

    private fun download(url: String, target: File, onProgress: (Progress) -> Unit): DownloadOutcome {
        val temp = File(target.parentFile, target.name + ".part")
        var lastError = ""
        for (attempt in 0 until 3) {
            try {
                temp.delete()
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Fta-MagpieInstaller")
                }
                val response = connection.responseCode
                if (response !in 200..299) {
                    lastError = "HTTP $response"
                    connection.disconnect()
                    Thread.sleep(1_500L * (attempt + 1))
                    continue
                }
                val total = connection.contentLengthLong
                var written = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            written += read
                            val percent = if (total > 0) ((written * 100) / total).toInt() else 0
                            onProgress(Progress(Phase.Downloading, percent, written, total, "下载中"))
                        }
                    }
                }
                connection.disconnect()
                if (total > 0 && temp.length() != total) {
                    lastError = "长度不符（${temp.length()}/$total）"
                    continue
                }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                return DownloadOutcome(true, "")
            } catch (e: Exception) {
                lastError = e.message ?: e::class.java.simpleName
                Thread.sleep(1_500L * (attempt + 1))
            }
        }
        return DownloadOutcome(false, lastError)
    }

    private fun fetchText(url: String): String? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Fta-MagpieInstaller")
        }
        val code = connection.responseCode
        if (code !in 200..299) {
            connection.disconnect()
            return@runCatching null
        }
        val text = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        text
    }.getOrNull()

    private data class DownloadOutcome(val ok: Boolean, val message: String)

    private suspend fun run(command: String, timeoutMs: Long, maxBytes: Int = 8192) =
        MagpieShell.execute(command, timeoutMs, maxBytes)
}
