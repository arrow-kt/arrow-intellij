package arrow.intellij.raise.hints

import com.intellij.codeInsight.hints.declarative.InlayHintsProvider
import com.intellij.testFramework.utils.inlays.declarative.DeclarativeInlayHintsProviderTestCase

abstract class RaiseHintsTestCase : DeclarativeInlayHintsProviderTestCase() {
    override fun getTestDataPath(): String = "src/test/testData"

    override fun setUp() {
        super.setUp()
        myFixture.copyDirectoryToProject("stubs", "stubs")
    }

    protected fun doTest(
        provider: InlayHintsProvider,
        expected: String,
        options: Map<String, Boolean> = emptyMap(),
    ) {
        val text = "package test\n\nimport arrow.core.*\nimport arrow.core.raise.*\n\n" + expected.trimIndent()
        doTestProvider("test.kt", text, provider, options, testMode = ProviderTestMode.SIMPLE)
    }
}
