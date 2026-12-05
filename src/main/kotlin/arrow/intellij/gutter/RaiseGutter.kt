package arrow.intellij.gutter

import arrow.intellij.RAISE_ACCUMULATE_ID
import arrow.intellij.RAISE_ID
import arrow.intellij.hasContextWithClassId
import com.intellij.codeInsight.daemon.GutterName
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProviderDescriptor
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.util.IconLoader
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.resolution.successfulFunctionCallOrNull
import org.jetbrains.kotlin.psi.KtNameReferenceExpression

class RaiseGutter: LineMarkerProviderDescriptor() {
    val ICON = IconLoader.getIcon("/icons/predictedException.svg", this::class.java)
    val ACCUMULATE_ICON = IconLoader.getIcon("/icons/predictedAccumulatedExceptions.svg", this::class.java)
    override fun getName(): @GutterName String = "Gutter icons for Raise"

    // everything is collected as a slow marker
    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? = null

    override fun collectSlowLineMarkers(elements: List<PsiElement?>, result: MutableCollection<in LineMarkerInfo<*>>) {
        result.addAll(elements.filterNotNull().mapNotNull { collectSingleMarker(it) })
    }

    private fun collectSingleMarker(element: PsiElement): LineMarkerInfo<*>? {
        if (element !is KtNameReferenceExpression) return null
        analyze(element) {
            val call = element.resolveToCall()?.successfulFunctionCallOrNull() ?: return null
            // RaiseAccumulate is a subtype of Raise, so it must be checked first
            val [icon, title] = when {
                hasContextWithClassId(RAISE_ACCUMULATE_ID, call) ->
                    ACCUMULATE_ICON to "Accumulating Raise function call '${element.text}'"
                hasContextWithClassId(RAISE_ID, call) ->
                    ICON to "Raise function call '${element.text}'"
                else -> return null
            }
            val identifier = element.getIdentifier() ?: return null
            return LineMarkerInfo(
                identifier, identifier.textRange,
                icon,
                { title },
                ResolveOnClickNavigationHandler,
                GutterIconRenderer.Alignment.LEFT,
                { title }
            )
        }
    }
}