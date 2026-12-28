package io.github.mangi.eta.agent.magpie

import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.data.model.OpenAiCompatibleProviderSetting
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.ProviderSourceTypes
import io.github.mangi.eta.data.repository.ModelRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RemoteModelFetcher
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.libxposed.service.XposedService
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 本机 Magpie 网关 → Provider 的一键接入。
 *
 * 上游用 `ProviderSourceTypes.MAGPIE` 做品牌与来源标识；Fta 侧 [ProviderSourceTypes] 暂无该常量，
 * 因此这里用 [ProviderSourceTypes.CUSTOM] 落库，品牌走通用 OpenAI 兼容卡。整条链路默认不被调用，
 * 等界面接线（MagpieScreen / ProviderBranding）再启用。
 */
internal object MagpieProviderLinker {

    const val PROVIDER_ID = "local-magpie"
    const val GATEWAY_HOST = "127.0.0.1"
    const val GATEWAY_PORT = MagpieInstaller.APP_API_PORT
    const val GATEWAY_BASE_URL = "http://$GATEWAY_HOST:$GATEWAY_PORT/v1"
    private const val GATEWAY_API_KEY = "magpie"

    /** 最近一次接入失败的诊断文案；成功时清空。界面在返回 0 时直接展示它。 */
    @Volatile
    var lastFailure: String? = null

    /** Provider 接入现状：是否存在、是否启用、启用模型数。 */
    data class LinkState(val linked: Boolean, val enabled: Boolean, val modelCount: Int)

    /**
     * Provider 接入现状：是否存在、是否启用、启用模型数。
     *
     * 已接入且网关在线时，顺带比对网关 /v1/models 与本地模型目录；出现新增模型就静默增量同步，
     * 避免只在首次一键接入时识别一次、后续网关新增模型永远进不来。
     */
    suspend fun linkState(): LinkState = withContext(Dispatchers.IO) {
        val existing = ProviderRepository.providerById(PROVIDER_ID)
            ?: return@withContext LinkState(false, false, 0)
        if (existing.isEnabled) {
            runCatching { syncAddedModels(existing) }.onFailure { error ->
                AndroidAgentLogger.warn("magpie provider auto sync skipped: type=${error.javaClass.simpleName}")
            }
        }
        val current = ProviderRepository.providerById(PROVIDER_ID) ?: existing
        LinkState(true, current.isEnabled, current.models.count { it.isEnabled })
    }

    /** 网关目录出现本地尚未收录的模型时增量同步；无新增不做写操作。返回新增模型数。 */
    suspend fun syncAddedModels(existing: ProviderSetting): Int {
        val apiKey = resolveApiKey()
        if (!isGatewayReachable(apiKey)) return 0
        val catalog = RemoteModelFetcher.fetchCatalog(existing).getOrNull() ?: return 0
        val localIds = existing.models.mapTo(mutableSetOf()) { it.modelId.trim().lowercase() }
        val hasNew = catalog.models.any {
            it.modelId.isNotBlank() && it.modelId.trim().lowercase() !in localIds
        }
        if (!hasNew) return 0
        val sync = ModelRepository.syncRemoteCatalog(catalog)
        RuntimeConfigRepository.syncToRemotePreferences(null)
        AndroidAgentLogger.info("magpie provider auto sync: added=${sync.addedCount}, fetched=${sync.fetchedCount}")
        return sync.addedCount
    }

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .callTimeout(2, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    /**
     * 3445 端口探活；只认 `/v1/models` 是否 2xx。
     *
     * 注意：这是阻塞调用（OkHttp 同步 `execute()`），必须在 IO 线程调用；
     * 在 Android 主线程调用会抛 NetworkOnMainThreadException，并被内部 catch 吞成 false。
     */
    fun isGatewayReachable(apiKey: String = GATEWAY_API_KEY): Boolean = try {
        val request = Request.Builder()
            .url("$GATEWAY_BASE_URL/models")
            .header("Authorization", "Bearer $apiKey")
            .get()
            .build()
        probeClient.newCall(request).execute().use { response -> response.isSuccessful }
    } catch (_: Throwable) {
        false
    }

    /**
     * 网关在线时：新增或启用 `local-magpie` Provider，拉取模型目录并同步，最后刷新运行期配置。
     * 返回同步到的模型数量；网关不可达或拉取失败返回 0（原因写入 [lastFailure]）。
     *
     * 整个函数体跑在 [Dispatchers.IO]：探活与目录拉取都是阻塞网络调用。
     */
    suspend fun linkOrEnable(service: XposedService? = null): Int = withContext(Dispatchers.IO) {
        val apiKey = resolveApiKey()
        if (!isGatewayReachable(apiKey)) {
            lastFailure = "网关不可达（127.0.0.1:3445/v1/models 探活失败）"
            return@withContext finishLink(0)
        }
        val existing = ProviderRepository.providerById(PROVIDER_ID)
        val provider = if (existing == null) {
            ProviderRepository.addProvider(
                OpenAiCompatibleProviderSetting(
                    id = PROVIDER_ID,
                    name = "Magpie",
                    baseUrl = GATEWAY_BASE_URL,
                    sourceType = ProviderSourceTypes.CUSTOM,
                    apiKey = apiKey,
                    isEnabled = true,
                    isBuiltIn = false,
                )
            )
        } else {
            if (existing.isEnabled) existing
            else {
                val enabled = (existing as? OpenAiCompatibleProviderSetting)
                    ?.copy(isEnabled = true, baseUrl = GATEWAY_BASE_URL, apiKey = apiKey)
                    ?: existing
                if (enabled != existing) ProviderRepository.updateProvider(enabled)
                enabled
            }
        }
        val fetched = RemoteModelFetcher.fetchCatalog(provider)
        val catalog = fetched.getOrNull()
        if (catalog == null) {
            val err = fetched.exceptionOrNull()
            val detail = err?.message?.takeIf { it.isNotBlank() }
                ?: err?.javaClass?.simpleName
                ?: "未知错误"
            lastFailure = "模型目录拉取失败：$detail"
            return@withContext finishLink(0)
        }
        val sync = ModelRepository.syncRemoteCatalog(catalog)
        RuntimeConfigRepository.syncToRemotePreferences(service)
        val n = sync.fetchedCount
        if (n == 0) {
            lastFailure = "模型目录为空"
            return@withContext finishLink(0)
        }
        lastFailure = null
        finishLink(n)
    }

    private fun finishLink(n: Int): Int {
        AndroidAgentLogger.info("magpie provider link: ok=$n reason=${lastFailure ?: "-"}")
        return n
    }

    /** status.json 的 apiKey 优先，读不到就用固定占位 key。 */
    private suspend fun resolveApiKey(): String =
        runCatching { MagpieController.status().apiKey }.getOrNull().orEmpty().ifBlank { GATEWAY_API_KEY }
}
