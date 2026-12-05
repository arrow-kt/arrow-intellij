package arrow.intellij

import com.intellij.codeInsight.daemon.impl.HighlightInfo
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.module.Module
import com.intellij.openapi.roots.ContentEntry
import com.intellij.openapi.roots.ModifiableRootModel
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * Base class for tests of inspections and their quick fixes.
 *
 * The code in each test is put in a file in package `test`, with the
 * Kotlin standard library and the stubs from `testData/stubs` available.
 *
 * Expected problems are written using the same markup as in the platform
 * (`<error descr="...">`, `<warning descr="...">`, `<weak_warning descr="...">`),
 * but only the problems reported by [inspection] are taken into account;
 * that way the errors coming from the compiler (which are the trigger for
 * some of our inspections) do not get in the way.
 */
abstract class ArrowInspectionTestCase : BasePlatformTestCase() {
    protected abstract fun createInspection(): LocalInspectionTool

    private lateinit var inspection: LocalInspectionTool

    override fun getTestDataPath(): String = "src/test/testData"

    override fun getProjectDescriptor(): LightProjectDescriptor = KotlinStdlibProjectDescriptor

    override fun setUp() {
        super.setUp()
        myFixture.copyDirectoryToProject("stubs", "stubs")
        inspection = createInspection()
        myFixture.enableInspections(inspection)
    }

    /**
     * Checks that the problems reported by the inspection match the markup in [expected].
     */
    protected fun checkHighlighting(expected: String) {
        val expectedText = HEADER + expected.trimIndent()
        val source = expectedText.replace(MARKUP_REGEX, "")
        myFixture.configureByText(FILE_NAME, source)
        val infos = myFixture.doHighlighting().filter { it.inspectionToolId == inspection.shortName }
        assertEquals(expectedText, render(source, infos))
    }

    /**
     * Applies the fix called [fixName] at the `<caret>` position in [before],
     * and checks that the result is [after].
     */
    protected fun checkFix(fixName: String, before: String, after: String) {
        myFixture.configureByText(FILE_NAME, HEADER + before.trimIndent())
        myFixture.launchAction(myFixture.findSingleIntention(fixName))
        val expected = HEADER + after.trimIndent()
        // compare the text first, to get a better error message
        assertEquals(expected.replace("<caret>", ""), myFixture.editor.document.text)
        myFixture.checkResult(expected)
    }

    /**
     * Checks that no fix called [fixName] is offered at the `<caret>` position in [code].
     */
    protected fun checkNoFix(fixName: String, code: String) {
        myFixture.configureByText(FILE_NAME, HEADER + code.trimIndent())
        assertEmpty(myFixture.filterAvailableIntentions(fixName))
    }

    private fun render(source: String, infos: List<HighlightInfo>): String {
        data class Tag(val offset: Int, val isStart: Boolean, val length: Int, val text: String)

        val tags = infos.flatMap { info ->
            val name = when {
                info.severity >= HighlightSeverity.ERROR -> "error"
                info.severity >= HighlightSeverity.WARNING -> "warning"
                info.severity >= HighlightSeverity.WEAK_WARNING -> "weak_warning"
                else -> "info"
            }
            val length = info.endOffset - info.startOffset
            listOf(
                Tag(info.startOffset, true, length, "<$name descr=\"${info.description}\">"),
                Tag(info.endOffset, false, length, "</$name>"),
            )
        }.sortedWith(
            // at the same offset, close tags before opening new ones,
            // and make sure that the tags are properly nested
            compareBy<Tag> { it.offset }
                .thenBy { it.isStart }
                .thenBy { if (it.isStart) -it.length else it.length }
        )

        return buildString {
            var current = 0
            for (tag in tags) {
                append(source, current, tag.offset)
                append(tag.text)
                current = tag.offset
            }
            append(source, current, source.length)
        }
    }

    private companion object {
        const val FILE_NAME = "test.kt"
        const val HEADER = "package test\n\n"
        val MARKUP_REGEX = Regex("""<(error|warning|weak_warning|info) descr="[^"]*">|</(error|warning|weak_warning|info)>""")
    }
}

/**
 * Light project with the Kotlin standard library which comes with the Kotlin plug-in.
 */
private object KotlinStdlibProjectDescriptor : LightProjectDescriptor() {
    override fun configureModule(module: Module, model: ModifiableRootModel, contentEntry: ContentEntry) {
        super.configureModule(module, model, contentEntry)
        val stdlib = Path.of(PathManager.getHomePath(), "plugins", "Kotlin", "kotlinc", "lib", "kotlin-stdlib.jar")
        check(Files.exists(stdlib)) { "Kotlin standard library not found at $stdlib" }
        PsiTestUtil.addLibrary(model, "kotlin-stdlib", stdlib.parent.toString(), stdlib.fileName.toString())
    }
}
