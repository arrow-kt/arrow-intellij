package arrow.intellij.gutter

import com.intellij.codeInsight.daemon.GutterIconNavigationHandler
import com.intellij.openapi.application.readAction
import com.intellij.platform.ide.progress.runWithModalProgressBlocking
import com.intellij.pom.Navigatable
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.resolution.successfulFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import java.awt.event.MouseEvent

/**
 * Navigates to the declaration of the function called at the marked identifier.
 *
 * The target is only resolved when the gutter icon is clicked, instead of eagerly
 * computing `symbol.psi` (which may require finding or decompiling library sources)
 * for every marker while the highlighting read action is held.
 */
object ResolveOnClickNavigationHandler : GutterIconNavigationHandler<PsiElement> {
    override fun navigate(e: MouseEvent?, elt: PsiElement?) {
        // markers are registered on the identifier leaf of the reference
        val reference = elt?.parent as? KtNameReferenceExpression ?: return
        // analysis is not allowed on EDT, so resolve in a (cancellable) background read action
        val target = runWithModalProgressBlocking(reference.project, "Finding declaration") {
            readAction {
                if (!reference.isValid) return@readAction null
                analyze(reference) {
                    val symbol = reference.resolveToCall()?.successfulFunctionCallOrNull()?.symbol
                    symbol?.psi?.navigationElement as? Navigatable
                }
            }
        }
        target?.takeIf { it.canNavigate() }?.navigate(true)
    }
}
