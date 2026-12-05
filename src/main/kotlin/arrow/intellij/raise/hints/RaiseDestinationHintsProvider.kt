package arrow.intellij.raise.hints

import arrow.intellij.ArrowBundle
import com.intellij.codeInsight.hints.declarative.HintFormat
import com.intellij.codeInsight.hints.declarative.InlayActionData
import com.intellij.codeInsight.hints.declarative.InlayHintsCollector
import com.intellij.codeInsight.hints.declarative.InlayHintsProvider
import com.intellij.codeInsight.hints.declarative.InlayTreeSink
import com.intellij.codeInsight.hints.declarative.InlineInlayPosition
import com.intellij.codeInsight.hints.declarative.OwnBypassCollector
import com.intellij.codeInsight.hints.declarative.PsiPointerInlayActionNavigationHandler
import com.intellij.codeInsight.hints.declarative.PsiPointerInlayActionPayload
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiFile
import com.intellij.psi.SmartPointerManager
import org.jetbrains.kotlin.psi.KtFile

/**
 * Shows to which `Raise` context an operation sends its errors,
 * whenever more than one of those contexts is available.
 *
 * ```
 * raise(Inner.Bad)‹↑either/Inner›
 * ```
 */
class RaiseDestinationHintsProvider : InlayHintsProvider {
    override fun createCollector(file: PsiFile, editor: Editor): InlayHintsCollector? =
        if (file is KtFile) Collector else null

    private object Collector : OwnBypassCollector {
        override fun collectHintsForFile(file: PsiFile, sink: InlayTreeSink) {
            val model = RaiseContextModel.of(file as KtFile)
            val document = file.viewProvider.document
            for (site in model.callSites) {
                when {
                    site.surprising -> addHint(site, document, sink)
                    else -> sink.whenOptionEnabled(SHOW_ALL_OPTION) { addHint(site, document, sink) }
                }
            }
        }

        private fun addHint(site: RaiseCallSite, document: Document?, sink: InlayTreeSink) {
            val tooltip = site.targets.joinToString("\n") { target ->
                val key = when (target.kind) {
                    RaiseTargetKind.SHORT_CIRCUIT -> "inlay.raise.destination.tooltip"
                    RaiseTargetKind.ACCUMULATE -> "inlay.raise.destination.tooltip.accumulate"
                }
                val context = target.context
                ArrowBundle.message(key, context.name, context.contextType, lineOf(context, document))
            }
            sink.addPresentation(
                position = InlineInlayPosition(site.offset, relatedToPrevious = true),
                tooltip = tooltip,
                hintFormat = HintFormat.default,
            ) {
                site.targets.forEachIndexed { index, target ->
                    if (index > 0) text(" ")
                    text(target.kind.glyph + target.context.name, navigateTo(target.context))
                }
            }
        }
    }

    companion object {
        const val PROVIDER_ID = "arrow.raise.destination"
        const val SHOW_ALL_OPTION = "arrow.raise.destination.all"
    }
}

internal fun navigateTo(context: RaiseContext): InlayActionData = InlayActionData(
    PsiPointerInlayActionPayload(SmartPointerManager.createPointer(context.anchor)),
    PsiPointerInlayActionNavigationHandler.HANDLER_ID,
)

internal fun lineOf(context: RaiseContext, document: Document?): Int =
    (document?.getLineNumber(context.anchor.textOffset) ?: 0) + 1
