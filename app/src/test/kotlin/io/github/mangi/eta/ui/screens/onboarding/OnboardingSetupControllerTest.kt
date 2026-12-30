package io.github.mangi.eta.ui.screens.onboarding

import io.github.mangi.eta.data.model.OpenAiCompatibleProviderSetting
import io.github.mangi.eta.data.model.ProviderAuthModes
import io.github.mangi.eta.ui.model.PermissionHealthItemUi
import io.github.mangi.eta.ui.model.PermissionStatusUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingSetupControllerTest {

    @Test
    fun `selectOnboardingCorePermissions and extraPermissions preserve order and autostart state`() {
        val items = listOf(
            permissionItem("location", PermissionStatusUi.Missing),
            permissionItem("accessibility", PermissionStatusUi.Missing),
            permissionItem("notifications", PermissionStatusUi.Available),
            permissionItem("overlay", PermissionStatusUi.Missing),
            permissionItem("background", PermissionStatusUi.Available),
            permissionItem("exact_alarm", PermissionStatusUi.Missing),
            permissionItem("all_files", PermissionStatusUi.Missing),
            permissionItem("microphone", PermissionStatusUi.Available),
            permissionItem("calendar", PermissionStatusUi.Missing),
            permissionItem("notification_policy", PermissionStatusUi.Missing),
            permissionItem("root", PermissionStatusUi.Missing),
        )

        val coreBeforeVisit = selectOnboardingCorePermissions(
            items = items,
            autostartVisited = false,
            autostartTitle = "允许自启动",
            autostartSummary = "请在系统应用设置中自行开启自启动",
        )
        assertEquals(
            listOf("notifications", "background", "autostart", "overlay", "accessibility", "exact_alarm"),
            coreBeforeVisit.map(PermissionHealthItemUi::id),
        )
        assertEquals("autostart", nextPendingPermissionId(coreBeforeVisit))

        val coreAfterVisit = selectOnboardingCorePermissions(
            items = items,
            autostartVisited = true,
            autostartTitle = "允许自启动",
            autostartSummary = "请在系统应用设置中自行开启自启动",
        )
        assertEquals("overlay", nextPendingPermissionId(coreAfterVisit))

        val extra = selectOnboardingExtraPermissions(items)
        assertEquals(
            listOf("root", "all_files", "microphone", "calendar", "location", "notification_policy"),
            extra.map(PermissionHealthItemUi::id),
        )
    }

    @Test
    fun `nextPendingPermissionId picks first non-available permission in order`() {
        val items = listOf(
            permissionItem("notifications", PermissionStatusUi.Available),
            permissionItem("background", PermissionStatusUi.Missing),
            permissionItem("overlay", PermissionStatusUi.Missing),
            permissionItem("accessibility", PermissionStatusUi.Available),
        )

        assertEquals("background", nextPendingPermissionId(items))
        assertNull(
            nextPendingPermissionId(
                items.map { it.copy(status = PermissionStatusUi.Available) },
            ),
        )
    }

    @Test
    fun `hasExistingUserConfiguration detects api key and oauth accounts`() {
        val emptyProvider = OpenAiCompatibleProviderSetting(
            id = "p1",
            name = "DeepSeek",
            baseUrl = "https://api.deepseek.com",
            apiKey = "   ",
        )
        val keyedProvider = emptyProvider.copy(id = "p2", apiKey = "configured-token")
        val oauthProvider = emptyProvider.copy(
            id = "p3",
            authMode = ProviderAuthModes.OPENAI_CHATGPT,
        )

        assertFalse(hasExistingUserConfiguration(listOf(emptyProvider)) { false })
        assertTrue(hasExistingUserConfiguration(listOf(emptyProvider, keyedProvider)) { false })
        assertTrue(hasExistingUserConfiguration(listOf(oauthProvider)) { true })
        assertFalse(hasExistingUserConfiguration(listOf(oauthProvider)) { false })
    }

    @Test
    fun `normalizeCustomBaseUrl and deriveCustomProviderName handle common inputs`() {
        assertEquals(
            "https://api.example.com/v1",
            normalizeCustomBaseUrl("  api.example.com/v1/  "),
        )
        assertEquals(
            "http://127.0.0.1:8080/v1",
            normalizeCustomBaseUrl("http://127.0.0.1:8080/v1/"),
        )
        assertNull(normalizeCustomBaseUrl("   "))
        assertEquals(
            "Example",
            deriveCustomProviderName("https://api.example.com/v1", "自定义"),
        )
    }

    private fun permissionItem(
        id: String,
        status: PermissionStatusUi,
    ): PermissionHealthItemUi = PermissionHealthItemUi(
        id = id,
        title = id,
        summary = "",
        status = status,
        primaryActionLabel = null,
    )
}
