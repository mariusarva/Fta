package io.github.mangi.eta.agent.magpie

import io.github.mangi.eta.data.model.OpenAiCompatibleProviderSetting
import io.github.mangi.eta.data.model.ProviderSourceTypes
import io.github.mangi.eta.data.repository.ModelRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RemoteModelFetcher
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.libxposed.service.XposedService
import java.util.concurrent.TimeUnit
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

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .callTimeout(2, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    /** 3445 端口探活；只认 `/v1/models` 是否 2xx。 */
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
     * 返回同步到的模型数量；网关不可达或拉取失败返回 0。
     */
    suspend fun linkOrEnable(service: XposedService? = null): Int {
        val apiKey = resolveApiKey()
        if (!isGatewayReachable(apiKey)) return 0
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
        val catalog = RemoteModelFetcher.fetchCatalog(provider).getOrNull() ?: return 0
        val sync = ModelRepository.syncRemoteCatalog(catalog)
        RuntimeConfigRepository.syncToRemotePreferences(service)
        return sync.fetchedCount
    }

    /** status.json 的 apiKey 优先，读不到就用固定占位 key。 */
    private suspend fun resolveApiKey(): String =
        runCatching { MagpieController.status().apiKey }.getOrNull().orEmpty().ifBlank { GATEWAY_API_KEY }
}
