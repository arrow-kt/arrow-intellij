package arrow.intellij.raise.hints

import com.intellij.codeInsight.hints.declarative.InlayHintsProviderExtensionBean
import com.intellij.codeInsight.hints.declarative.impl.DeclarativeHintsPreviewProvider
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.jetbrains.kotlin.idea.KotlinLanguage

class RaiseHintsRegistrationTest : BasePlatformTestCase() {
    private fun checkRegistered(providerId: String, vararg optionIds: String) {
        val bean = InlayHintsProviderExtensionBean.EP.extensionList.singleOrNull { it.requiredProviderId() == providerId }
        assertNotNull("provider '$providerId' is not registered", bean)
        val provider = bean!!.instance
        assertNotNull(
            "preview for '$providerId' not found",
            DeclarativeHintsPreviewProvider.getPreview(KotlinLanguage.INSTANCE, providerId, provider),
        )
        for (optionId in optionIds) {
            assertNotNull(
                "preview for option '$optionId' not found",
                DeclarativeHintsPreviewProvider.getOptionPreview(KotlinLanguage.INSTANCE, providerId, optionId, provider),
            )
        }
    }

    fun testDestinationProvider() = checkRegistered(
        RaiseDestinationHintsProvider.PROVIDER_ID,
        RaiseDestinationHintsProvider.SHOW_ALL_OPTION,
    )

    fun testContextNameProvider() = checkRegistered(RaiseContextNameHintsProvider.PROVIDER_ID)
}
