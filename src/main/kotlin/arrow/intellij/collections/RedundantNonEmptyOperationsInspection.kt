package arrow.intellij.collections

import arrow.intellij.addImportIfMissing
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.modcommand.ModPsiUpdater
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.resolution.KaCallableMemberCall
import org.jetbrains.kotlin.analysis.api.resolution.successfulCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.idea.codeinsight.api.applicable.inspections.KotlinApplicableInspectionBase
import org.jetbrains.kotlin.idea.codeinsight.api.applicable.inspections.KotlinModCommandQuickFix
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtSafeQualifiedExpression
import org.jetbrains.kotlin.psi.KtThisExpression
import org.jetbrains.kotlin.psi.KtVisitor
import org.jetbrains.kotlin.psi.callExpressionVisitor
import org.jetbrains.kotlin.psi.createExpressionByPattern
import org.jetbrains.kotlin.psi.psiUtil.getQualifiedExpressionForSelector

/**
 * Highlights operations whose result is trivially known
 * when applied to a non-empty collection, like `isEmpty` or `firstOrNull`.
 */
class RedundantNonEmptyOperationsInspection :
    KotlinApplicableInspectionBase<KtCallExpression, RedundantNonEmptyOperationsInspection.Context>() {

    enum class Kind { ALWAYS_FALSE, ALWAYS_TRUE, NEVER_NULL, ALWAYS_SOME }

    enum class Operation(val functionName: String, val kind: Kind, val replacement: String) {
        IS_EMPTY("isEmpty", Kind.ALWAYS_FALSE, "false"),
        NONE("none", Kind.ALWAYS_FALSE, "false"),
        IS_NOT_EMPTY("isNotEmpty", Kind.ALWAYS_TRUE, "true"),
        ANY("any", Kind.ALWAYS_TRUE, "true"),
        FIRST_OR_NULL("firstOrNull", Kind.NEVER_NULL, "first"),
        LAST_OR_NULL("lastOrNull", Kind.NEVER_NULL, "last"),
        FIRST_OR_NONE("firstOrNone", Kind.ALWAYS_SOME, "first"),
        LAST_OR_NONE("lastOrNone", Kind.ALWAYS_SOME, "last");

        companion object {
            val byName: Map<String, Operation> = entries.associateBy { it.functionName }
        }
    }

    data class Context(val operation: Operation, val receiverIsPure: Boolean)

    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): KtVisitor<*, *> = callExpressionVisitor {
        visitTargetElement(it, holder, isOnTheFly)
    }

    override fun isApplicableByPsi(element: KtCallExpression): Boolean {
        val functionName = element.calleeExpression?.text ?: return false
        val operation = Operation.byName[functionName] ?: return false
        // versions with a predicate are not trivial
        if (element.valueArguments.isNotEmpty() || element.lambdaArguments.isNotEmpty()) return false
        // 'xs?.isEmpty()' is either 'false' or 'null', so it is not trivial;
        // whereas 'xs?.firstOrNull()' is the same as 'xs?.first()'
        val isSafeCall = element.getQualifiedExpressionForSelector() is KtSafeQualifiedExpression
        return !isSafeCall || operation.kind == Kind.NEVER_NULL
    }

    override fun getApplicableRanges(element: KtCallExpression): List<TextRange> =
        listOfNotNull(element.calleeExpression?.textRangeInParent)

    override fun KaSession.prepareContext(element: KtCallExpression): Context? {
        val operation = Operation.byName[element.calleeExpression?.text] ?: return null
        val call = element.resolveToCall()?.successfulCallOrNull<KaCallableMemberCall<*, *>>() ?: return null
        val packageName = call.symbol.callableId?.packageName ?: return null
        if (packageName !in REDUNDANT_NON_EMPTY_ALLOWED_PACKAGES) return null
        val receiver = call.partiallyAppliedSymbol.extensionReceiver ?: call.partiallyAppliedSymbol.dispatchReceiver
        val receiverType = receiver?.type ?: return null
        if (!isNonEmptyCollection(receiverType)) return null
        return Context(operation, receiverIsPure(element))
    }

    private fun KaSession.isNonEmptyCollection(type: KaType): Boolean {
        val nonNullType = type.withNullability(false)
        return NON_EMPTY_COLLECTION_IDS.any { nonNullType.isSubtypeOf(it) }
    }

    private fun receiverIsPure(element: KtCallExpression): Boolean =
        when (val qualified = element.getQualifiedExpressionForSelector()) {
            null -> true // implicit receiver
            else -> qualified.receiverExpression.let { it is KtNameReferenceExpression || it is KtThisExpression }
        }

    override fun InspectionManager.createProblemDescriptor(
        element: KtCallExpression,
        context: Context,
        rangeInElement: TextRange?,
        onTheFly: Boolean
    ): ProblemDescriptor {
        val name = context.operation.functionName
        val description = when (context.operation.kind) {
            Kind.ALWAYS_FALSE -> "'$name' on a non-empty collection is always 'false'"
            Kind.ALWAYS_TRUE -> "'$name' on a non-empty collection is always 'true'"
            Kind.NEVER_NULL -> "'$name' on a non-empty collection always returns an element"
            Kind.ALWAYS_SOME -> "'$name' on a non-empty collection always returns 'Some'"
        }
        val fix = when (context.operation.kind) {
            Kind.ALWAYS_FALSE, Kind.ALWAYS_TRUE ->
                // replacing the call would drop the side effects of the receiver
                if (context.receiverIsPure) ReplaceWithConstantFix(context.operation.replacement) else null
            Kind.NEVER_NULL -> ReplaceWithNonNullableFix(name, context.operation.replacement)
            Kind.ALWAYS_SOME -> ReplaceWithSomeFix(name, context.operation.replacement)
        }
        return createProblemDescriptor(
            element,
            rangeInElement,
            description,
            ProblemHighlightType.WEAK_WARNING,
            onTheFly,
            *listOfNotNull(fix).toTypedArray()
        )
    }

    private class ReplaceWithConstantFix(private val constant: String) : KotlinModCommandQuickFix<KtCallExpression>() {
        override fun getFamilyName(): String = FAMILY_NAME
        override fun getName(): String = "Replace with '$constant'"

        override fun applyFix(project: Project, element: KtCallExpression, updater: ModPsiUpdater) {
            val target = element.getQualifiedExpressionForSelector() ?: element
            target.replace(KtPsiFactory(project).createExpression(constant))
        }
    }

    private class ReplaceWithNonNullableFix(
        private val original: String,
        private val replacement: String,
    ) : KotlinModCommandQuickFix<KtCallExpression>() {
        override fun getFamilyName(): String = FAMILY_NAME
        override fun getName(): String = "Replace '$original' with '$replacement'"

        override fun applyFix(project: Project, element: KtCallExpression, updater: ModPsiUpdater) {
            val callee = element.calleeExpression ?: return
            callee.replace(KtPsiFactory(project).createExpression(replacement))
        }
    }

    private class ReplaceWithSomeFix(
        private val original: String,
        private val replacement: String,
    ) : KotlinModCommandQuickFix<KtCallExpression>() {
        override fun getFamilyName(): String = FAMILY_NAME
        override fun getName(): String = "Replace '$original' with '$replacement().some()'"

        override fun applyFix(project: Project, element: KtCallExpression, updater: ModPsiUpdater) {
            val factory = KtPsiFactory(project)
            val file = element.containingKtFile
            when (val qualified = element.getQualifiedExpressionForSelector()) {
                null -> element.replace(factory.createExpression("$replacement().some()"))
                is KtQualifiedExpression -> qualified.replace(
                    factory.createExpressionByPattern("$0.$replacement().some()", qualified.receiverExpression)
                )
            }
            file.addImportIfMissing("arrow.core.some")
        }
    }

    private companion object {
        const val FAMILY_NAME = "Fixes related to non-empty collections"
    }
}

private val REDUNDANT_NON_EMPTY_ALLOWED_PACKAGES = setOf(FqName("kotlin.collections"), FqName("arrow.core"))
private val NON_EMPTY_COLLECTION_IDS = setOf(
    ClassId.fromString("arrow/core/NonEmptyCollection"),
    // older versions of Arrow do not have 'NonEmptyCollection'
    ClassId.fromString("arrow/core/NonEmptyList"),
    ClassId.fromString("arrow/core/NonEmptySet"),
)
