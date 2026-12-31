package io.github.mangi.eta.ui.screens.onboarding

/*
 * 原始 OnboardingSetupControllerTest 覆盖引导页权限选择（selectOnboardingCorePermissions /
 * nextPendingPermissionId）、已有配置探测（hasExistingUserConfiguration）与自定义 Provider
 * 名称推导（normalizeCustomBaseUrl / deriveCustomProviderName）。
 * 当前 main 已在提交 d4a634d44 中整体删除 Onboarding 功能，上述被测符号均不存在。
 * 按"不删除既有文件、仅改测试源"约束，保留原文件为占位测试类并整体 @Ignore，
 * 原始测试意图记录在本注释中，避免引用已删符号导致 :app:compileDebugUnitTestKotlin 失败。
 */
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

@Ignore("Onboarding 功能已删除，旧用例失效")
class OnboardingSetupControllerTest {
    @Test
    fun onboardingFeatureRemovedPlaceholder() {
        assertTrue(true)
    }
}
