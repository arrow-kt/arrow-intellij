package arrow.intellij.raise.hints

import arrow.intellij.ArrowBundle
import com.intellij.codeInsight.hints.declarative.HintFormat
import com.intellij.codeInsight.hints.declarative.InlayHintsCollector
import com.intellij.codeInsight.hints.declarative.InlayHintsProvider
import com.intellij.codeInsight.hints.declarative.InlayTreeSink
import com.intellij.codeInsight.hints.declarative.InlineInlayPosition
import com.intellij.codeInsight.hints.declarative.OwnBypassCollector
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiFile
import org.jetbrains.kotlin.psi.KtFile

/**
 * Shows the name of a `Raise` context introduced by a lambda,
 * whenever it cannot be read from the code, in the position of a label.
 *
 * ```
 * either<Inner, Int> ‹either/Inner@›{ ... }
 * ```
 *
 * Only names which are used by some [RaiseDestinationHintsProvider] hint are shown.
 */
class RaiseContextNameHintsProvider : InlayHintsProvider {
    override fun createCollector(file: PsiFile, editor: Editor): InlayHintsCollector? =
        if (file is KtFile) Collector else null

    private object Collector : OwnBypassCollector {
        override fun collectHintsForFile(file: PsiFile, sink: InlayTreeSink) {
            val model = RaiseContextModel.of(file as KtFile)
            for (context in model.contextsWithDeclarationHint) {
                sink.addPresentation(
                    position = InlineInlayPosition(context.anchor.textRange.startOffset, relatedToPrevious = false),
                    tooltip = ArrowBundle.message("inlay.raise.contextName.tooltip", context.name, context.contextType),
                    hintFormat = HintFormat.default,
                ) {
                    text("${context.name}@")
                }
            }
        }
    }

    companion object {
        const val PROVIDER_ID = "arrow.raise.contextName"
    }
}
