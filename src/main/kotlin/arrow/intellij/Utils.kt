package arrow.intellij

import com.intellij.icons.AllIcons
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.components.KaDiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.api.components.KaScopeContext
import org.jetbrains.kotlin.analysis.api.diagnostics.KaDiagnosticWithPsi
import org.jetbrains.kotlin.analysis.api.resolution.KaCall
import org.jetbrains.kotlin.analysis.api.resolution.KaCallableMemberCall
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassifierSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaVariableSymbol
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaFunctionType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.idea.base.psi.imports.addImport
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import javax.swing.Icon

@OptIn(KaExperimentalApi::class)
fun KaSession.commonDiagnosticsFor(
    element: KtElement
): Collection<KaDiagnosticWithPsi<*>> = element.directDiagnostics(KaDiagnosticCheckerFilter.ONLY_COMMON_CHECKERS)

fun KtFile.addImportIfMissing(fqName: String) {
    val starImport = fqName.take(fqName.lastIndexOf('.'))
    if (importDirectives.any {
        val importedFqName = it.importedFqName?.asString()
        importedFqName == fqName || (importedFqName == starImport && it.isAllUnder)
    }) return
    addImport(FqName(fqName))
}

val KaType.simpleName: String?
    get() = (this as? KaClassType)?.classId?.shortClassName?.asString()

fun KaSession.isClassTypeFrom(
    type: KaType,
    classes: Collection<ClassId>
): Boolean = classes.any { type.isClassType(it) }

@OptIn(KaExperimentalApi::class)
fun KaSession.getReceivers(
    expression: KtExpression,
    scopeContext: KaScopeContext = expression.containingKtFile.scopeContext(expression),
): List<KaType> = scopeContext.implicitValues.map { it.type }

val RAISE_ID = ClassId.fromString("arrow/core/raise/Raise")
val RAISE_ACCUMULATE_ID = ClassId.fromString("arrow/core/raise/RaiseAccumulate")
/**
 * Operations which accumulate errors into a [RAISE_ACCUMULATE_ID] context,
 * instead of short-circuiting the computation.
 */
val ACCUMULATING_CALLABLES = setOf(
    "ensureOrAccumulate",
    "ensureNotNullOrAccumulate",
    "bindOrAccumulate",
    "bindAllOrAccumulate",
    "bindNelOrAccumulate",
    "getOrAccumulate",
    "accumulating",
)

val COROUTINE_SCOPE_ID =ClassId.fromString("kotlinx/coroutines/CoroutineScope")

fun KaSession.inRaiseContext(
    expression: KtExpression,
    scopeContext: KaScopeContext = expression.containingKtFile.scopeContext(expression),
): Boolean = raiseContexts(expression, scopeContext).any()

fun KaSession.raiseContexts(
    expression: KtExpression,
    scopeContext: KaScopeContext = expression.containingKtFile.scopeContext(expression),
): List<KaType> = getReceivers(expression, scopeContext).filter { isClassId(RAISE_ID, it) }

fun KaSession.inRaiseAccumulateContext(
    expression: KtExpression,
    scopeContext: KaScopeContext = expression.containingKtFile.scopeContext(expression),
): Boolean = raiseAccumulateContexts(expression, scopeContext).any()

fun KaSession.raiseAccumulateContexts(
    expression: KtExpression,
    scopeContext: KaScopeContext = expression.containingKtFile.scopeContext(expression),
): List<KaType> = getReceivers(expression, scopeContext).filter { isClassId(RAISE_ACCUMULATE_ID, it) }

fun KaSession.isClassId(
    classId: ClassId,
    type: KaType?
): Boolean = type != null && type.isSubtypeOf(classId)

fun KaSession.isClassId(
    classId: ClassId,
    symbol: KaClassifierSymbol?
): Boolean =
    symbol is KaClassSymbol && (symbol.classId == classId || symbol.superTypes.any { isClassId(classId, it) })

fun KaSession.hasContextWithClassId(
    classId: ClassId,
    type: KaType
): Boolean = type is KaFunctionType && isClassId(classId, type.receiverType)

fun KaSession.hasContextWithClassId(
    classId: ClassId,
    symbol: KaVariableSymbol
): Boolean = hasContextWithClassId(classId, symbol.returnType)

@OptIn(KaExperimentalApi::class)
fun KaSession.hasContextWithClassId(
    classId: ClassId,
    call: KaCall
): Boolean = when (call) {
    is KaCallableMemberCall<*, *> -> {
        val pas = call.partiallyAppliedSymbol
        val implicitValues = listOfNotNull(pas.dispatchReceiver, pas.extensionReceiver) + pas.contextArguments
        implicitValues.any { isClassId(classId, it.type) }
    }
    else -> false
}

val BINDABLE_TYPES = setOf(
    ClassId.fromString("arrow/core/Either"),
    ClassId.fromString("arrow/core/Validated"),
    ClassId.fromString("arrow/core/Ior"),
    ClassId.fromString("arrow/core/Option"),
    ClassId.fromString("arrow/core/Effect"),
    ClassId.fromString("arrow/core/EagerEffect"),
    ClassId.fromString("kotlin/Result"),
    ClassId.fromString("app/cash/quiver/Outcome"),
)

fun KaSession.isBindable(type: KaType?) =
    type != null && isClassTypeFrom(type, BINDABLE_TYPES)

fun KaSession.isNotBindable(type: KaType?) =
    type != null && !isClassTypeFrom(type, BINDABLE_TYPES)

val ITERABLE_ID = ClassId.fromString("kotlin/collections/Iterable")

fun KaSession.iterableElement(type: KaType): KaType? =
    (type.allSupertypes.firstOrNull { it.isClassType(ITERABLE_ID) } as? KaClassType)
        ?.typeArguments?.firstOrNull()?.type

val EVAL_TYPES = setOf(
    ClassId.fromString("arrow/eval/SuspendEval"),
    ClassId.fromString("arrow/eval/Eval"),
    ClassId.fromString("arrow/core/Eval")
)

val EVAL_COMPANION_TYPES = setOf(
    ClassId.fromString("arrow/eval/SuspendEval.Companion"),
    ClassId.fromString("arrow/eval/Eval.Companion"),
    ClassId.fromString("arrow/core/Eval.Companion")
)

val EVAL_CALLABLES: Map<Name, Pair<String, Icon>> = mapOf(
    Name.identifier("later") to ("Value is computed later" to AllIcons.RunConfigurations.TestPaused),
    Name.identifier("atMostOnce") to ("Value is computed later, but at most once" to AllIcons.RunConfigurations.TestSkipped),
    Name.identifier("always") to ("Value is computed every time" to AllIcons.Actions.RestartFrame),
)
