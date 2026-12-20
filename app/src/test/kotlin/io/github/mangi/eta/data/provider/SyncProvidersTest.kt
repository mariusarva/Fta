package io.github.mangi.eta.data.provider

import io.github.mangi.eta.data.model.OpenAiCompatibleProviderSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncProvidersTest {
    private fun provider(id: String): OpenAiCompatibleProviderSetting =
        BuiltinProviders.PROVIDERS.first { it.id == id } as OpenAiCompatibleProviderSetting

    @Test
    fun newBuiltinProvidersHaveExpectedBaseUrls() {
        val volc = provider(BuiltinProviders.VOLCENGINE_ID)
        assertEquals("火山方舟", volc.name)
        assertEquals("https://ark.cn-beijing.volces.com/api/v3", volc.baseUrl)
        val zhipu = provider(BuiltinProviders.ZHIPU_ID)
        assertEquals("智谱 AI", zhipu.name)
        assertEquals("https://open.bigmodel.cn/api/v1", zhipu.baseUrl)
        val hunyuan = provider(BuiltinProviders.HUNYUAN_ID)
        assertEquals("腾讯混元", hunyuan.name)
        assertEquals("https://tokenhub.tencentmaas.com/v1", hunyuan.baseUrl)
    }

    @Test
    fun officialModelPresetsIncludeSyncedModels() {
        val zhipuIds = OfficialModelCatalog.modelsForProvider(provider(BuiltinProviders.ZHIPU_ID)).map { it.modelId }
        assertTrue(zhipuIds.containsAll(listOf("glm-5.4", "glm-5.3", "glm-5.3-flash", "glm-5.3-flashx")))
        val hunyuanIds = OfficialModelCatalog.modelsForProvider(provider(BuiltinProviders.HUNYUAN_ID)).map { it.modelId }
        assertTrue(hunyuanIds.containsAll(listOf("hy4", "hy4-flash")))
        val volcIds = OfficialModelCatalog.modelsForProvider(provider(BuiltinProviders.VOLCENGINE_ID)).map { it.modelId }
        assertTrue(volcIds.containsAll(listOf(
            "doubao-seed-1-6", "doubao-seed-1-6-flash", "doubao-1-5-pro-32k", "doubao-1-5-vision-pro-32k",
        )))
    }
}
