package arrow.intellij.raise

import arrow.intellij.NonDuplicateProblemsHolder
import arrow.intellij.addImportIfMissing
import arrow.intellij.commonDiagnosticsFor
import arrow.intellij.isBindable
import arrow.intellij.isClassId
import arrow.intellij.RAISE_ID
import arrow.intellij.raiseContexts
import arrow.intellij.simpleName
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.modcommand.ModPsiUpdater
import com.intellij.modcommand.PsiUpdateModCommandQuickFix
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.diagnostics.KaDiagnosticWithPsi
import org.jetbrains.kotlin.analysis.api.fir.diagnostics.KaFirDiagnostic
import org.jetbrains.kotlin.analysis.api.resolution.KaCallableMemberCall
import org.jetbrains.kotlin.analysis.api.resolution.calls
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.symbols.receiverType
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.KaTypeParameterType
import org.jetbrains.kotlin.idea.codeinsight.api.classic.inspections.AbstractKotlinInspection
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.expressionVisitor
import org.jetbrains.kotlin.psi.psiUtil.getQualifiedExpressionForSelectorOrThis

class WithErrorInspection: AbstractKotlinInspection() {
    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor =
        expressionVisitor visitor@{ expr ->
            analyze(expr) {
                // check depending on the diagnostic type
                val ndHolder = NonDuplicateProblemsHolder(holder)
                commonDiagnosticsFor(expr).forEach {
                    checkWrongReceiver(expr, it, ndHolder)
                }
            }
        }

    private val problematicContextDiagnostic = "NO_CONTEXT_ARGUMENT"
    private val problematicDiagnostics = listOf("UNRESOLVED_REFERENCE", problematicContextDiagnostic)

    @OptIn(KaExperimentalApi::class)
    private fun KaSession.checkWrongReceiver(
        expr: KtExpression,
        diagnostic: KaDiagnosticWithPsi<*>,
        holder: NonDuplicateProblemsHolder
    ) {
        // check potential problems
        if (problematicDiagnostics.none { diagnostic.factoryName.startsWith(it) }) return
        val problematicContext = diagnostic.factoryName == problematicContextDiagnostic
        // we should be in Raise context
        val raiseContexts = raiseContexts(expr).ifEmpty { return }
        // now check the candidate calls
        val call = expr.resolveToCall() ?: return
        for (candidate in call.calls) {
            if (candidate !is KaCallableMemberCall<*, *>) continue
            val pas = candidate.partiallyAppliedSymbol
            val symbol = candidate.symbol
            checkContext(raiseContexts, expr, pas.extensionReceiver?.type, holder, contextArgument = problematicContext)
            checkContext(raiseContexts, expr, pas.dispatchReceiver?.type, holder, contextArgument = problematicContext)
            checkContext(raiseContexts, expr, symbol.receiverType, holder, contextArgument = problematicContext)
            for (contextArgument in pas.contextArguments) {
                checkContext(raiseContexts, expr, contextArgument.type, holder, contextArgument = true)
            }
            // when the context argument is missing, it is not part of 'contextArguments',
            // so we need to look at the (substituted) context parameters of the function
            if (problematicContext) {
                val missing = (diagnostic as? KaFirDiagnostic.NoContextArgument)?.symbol
                for (contextParameter in pas.signature.contextParameters) {
                    if (missing != null && contextParameter.symbol != missing) continue
                    checkContext(raiseContexts, expr, contextParameter.returnType, holder, contextArgument = true)
                }
            }
        }
    }

    private fun KaSession.checkContext(
        raiseContexts: List<KaType>,
        expression: KtExpression,
        receiverType: KaType?,
        holder: NonDuplicateProblemsHolder,
        contextArgument: Boolean = false,
    ) {
        if (receiverType == null) return
        if (!isClassId(RAISE_ID, receiverType) && !isBindable(receiverType)) return

        if (receiverType !is KaClassType) return
        val errorType = receiverType.typeArguments.first().type ?: return
        // if inference has not found the error type, we cannot say anything
        if (errorType is KaTypeParameterType) return
        val hasRequiredContext = raiseContexts.any { raise ->
            val raiseType = (raise as? KaClassType)?.typeArguments?.first()?.type
            raiseType != null && errorType.isSubtypeOf(raiseType)
        }
        if (!hasRequiredContext) {
            holder.registerProblem(
                expression,
                "Missing Raise context with error type '${errorType.simpleName ?: "??"}'",
                ProblemHighlightType.GENERIC_ERROR,
                AddWithError(contextArgument)
            )
        }
    }

    class AddWithError(val contextArgument: Boolean): PsiUpdateModCommandQuickFix() {
        override fun getName(): String = "Add call to 'withError'"
        override fun getFamilyName(): String = "Fixes related to Raise"

        override fun applyFix(project: Project, element: PsiElement, updater: ModPsiUpdater) {
            val expression = element as? KtExpression ?: return
            val elementToModify = expression.expressionToWrap() ?: return
            val missingImport = when {
                contextArgument -> "arrow.core.raise.context.withError"
                else -> "arrow.core.raise.withError"
            }
            elementToModify.containingKtFile.addImportIfMissing(missingImport)
            val newElementText = "withError({ }) { ${elementToModify.text} }"
            val newElement = elementToModify.replace(KtPsiFactory(project).createExpression(newElementText))
            // leave the caret where the transformation should be written
            updater.moveCaretTo(newElement.textRange.startOffset + "withError({ ".length)
        }

        /**
         * The problem may be reported in the name of the function,
         * but we need to wrap the entire call, including the receiver.
         */
        private fun KtExpression.expressionToWrap(): KtExpression? {
            val call = when (this) {
                is KtCallExpression, is KtQualifiedExpression -> this
                else -> parent as? KtExpression ?: return null
            }
            return (call as? KtCallExpression)?.getQualifiedExpressionForSelectorOrThis() ?: call
        }
    }
}
