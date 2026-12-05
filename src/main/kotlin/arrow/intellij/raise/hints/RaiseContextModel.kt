@file:OptIn(KaExperimentalApi::class)

package arrow.intellij.raise.hints

import arrow.intellij.ACCUMULATING_CALLABLES
import arrow.intellij.RAISE_ACCUMULATE_ID
import arrow.intellij.RAISE_ID
import arrow.intellij.isClassId
import com.intellij.openapi.roots.ProjectRootModificationTracker
import com.intellij.psi.PsiElement
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.resolution.KaCallableMemberCall
import org.jetbrains.kotlin.analysis.api.resolution.KaImplicitReceiverValue
import org.jetbrains.kotlin.analysis.api.resolution.KaReceiverValue
import org.jetbrains.kotlin.analysis.api.resolution.KaSmartCastedReceiverValue
import org.jetbrains.kotlin.analysis.api.resolution.successfulCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.symbols.KaAnonymousFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaContextParameterSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaReceiverParameterSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaDefinitelyNotNullType
import org.jetbrains.kotlin.analysis.api.types.KaFlexibleType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.KaTypeParameterType
import org.jetbrains.kotlin.idea.references.mainReference
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtFunctionLiteral
import org.jetbrains.kotlin.psi.KtLabeledExpression
import org.jetbrains.kotlin.psi.KtLambdaArgument
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtThisExpression
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.KtValueArgumentList

/**
 * A `Raise` context available in some region of the code.
 *
 * Contexts are identified by the PSI element which introduces them (the [anchor]),
 * so they can be safely cached and compared across analysis sessions.
 */
class RaiseContext(
    /** Lambda (function literal), function, context parameter, or class which introduces the context. */
    val anchor: PsiElement,
    /** Nearest context which is also in scope wherever this one is. */
    val parent: RaiseContext?,
    /** Name before disambiguation. */
    val baseName: String,
    /** Whether [baseName] can be read directly from the code (callee, label, parameter name...). */
    val baseNameInCode: Boolean,
    /** Whether the lambda has an explicit label, like `either outer@{ ... }`. */
    val explicitlyLabeled: Boolean,
    /** Whether the context has no name at all, like `context(_: Raise<E>)`. */
    val anonymous: Boolean,
    /** Whether the context is a `RaiseAccumulate`. */
    val accumulating: Boolean,
    /** Rendered type of the context, like `RaiseAccumulate<FieldError>`. */
    val contextType: String,
    val simpleErrorType: String,
    val fullErrorType: String,
) {
    /** Final name, unique among the contexts which are in scope at the same time. */
    lateinit var name: String
        internal set

    val isLambda: Boolean
        get() = anchor is KtFunctionLiteral || (anchor is KtNamedFunction && anchor.name == null)

    /** Lambdas whose name cannot be read from the code show it before their opening brace. */
    val hasSynthesizedName: Boolean
        get() = isLambda && !explicitlyLabeled && (!baseNameInCode || name != baseName)
}

enum class RaiseTargetKind(val glyph: String) {
    /** The operation stops the computation and goes to the context. */
    SHORT_CIRCUIT("↑"),
    /** The operation accumulates the error into the context. */
    ACCUMULATE("+"),
}

class RaiseTarget(val context: RaiseContext, val kind: RaiseTargetKind)

/**
 * A call which consumes some [RaiseContext], made in a place where
 * more than one of those contexts is available.
 */
class RaiseCallSite(
    val call: KtCallExpression,
    /** Offset where the hint should be shown. */
    val offset: Int,
    val targets: List<RaiseTarget>,
    /**
     * Whether the target is not obvious: either it is not the innermost context,
     * some other context in scope has an error type related to the target's one,
     * or accumulating and non-accumulating contexts are mixed.
     */
    val surprising: Boolean,
)

class RaiseContextModel(
    val contexts: List<RaiseContext>,
    val callSites: List<RaiseCallSite>,
) {
    /** Lambdas whose (synthesized) name is used by some call site hint. */
    val contextsWithDeclarationHint: List<RaiseContext> by lazy {
        val referenced = callSites.flatMapTo(mutableSetOf()) { site -> site.targets.map { it.context } }
        contexts.filter { it.hasSynthesizedName && it in referenced }
    }

    companion object {
        val EMPTY = RaiseContextModel(emptyList(), emptyList())

        fun of(file: KtFile): RaiseContextModel = CachedValuesManager.getCachedValue(file) {
            CachedValueProvider.Result.create(
                compute(file),
                PsiModificationTracker.getInstance(file.project),
                ProjectRootModificationTracker.getInstance(file.project),
            )
        }

        private fun compute(file: KtFile): RaiseContextModel = analyze(file) {
            RaiseContextModelBuilder(this).build(file)
        }
    }
}

private class RaiseContextModelBuilder(private val session: KaSession) {
    private val contexts = mutableListOf<RaiseContext>()

    /** Maps anchors to contexts; aliases like `with(r) { }` map to the original context. */
    private val contextByAnchor = HashMap<PsiElement, RaiseContext>()

    /** Error types, only valid during this analysis session. */
    private val errorTypes = HashMap<RaiseContext, KaType?>()

    /** Calls with at least two contexts in scope, together with those contexts (innermost last). */
    private val candidates = mutableListOf<Pair<KtCallExpression, List<RaiseContext>>>()

    fun build(file: KtFile): RaiseContextModel {
        visit(file, emptyList())
        if (contexts.isEmpty()) return RaiseContextModel.EMPTY
        assignNames()
        val callSites = candidates.mapNotNull { [call, scope] -> resolveCallSite(call, scope) }
        return RaiseContextModel(contexts.toList(), callSites)
    }

    // phase 1: find the contexts, and calls which may need a hint

    private fun visit(element: PsiElement, scope: List<RaiseContext>) {
        // the call itself is evaluated in the outer scope,
        // only its lambda arguments may introduce new contexts
        if (element is KtCallExpression && scope.size >= 2) candidates.add(element to scope)
        val innerScope = when (element) {
            is KtClassOrObject -> classContexts(element, scope)
            is KtNamedFunction -> functionContexts(element, scope)
            is KtFunctionLiteral -> lambdaContexts(element, scope)
            else -> scope
        }
        var child = element.firstChild
        while (child != null) {
            visit(child, innerScope)
            child = child.nextSibling
        }
    }

    private fun classContexts(element: KtClassOrObject, scope: List<RaiseContext>): List<RaiseContext> = with(session) {
        val symbol = element.classSymbol ?: return scope
        if (!isClassId(RAISE_ID, symbol)) return scope
        val context = newContext(
            anchor = element,
            parent = scope.lastOrNull(),
            type = symbol.defaultType,
            baseName = element.name ?: "object",
            baseNameInCode = element.name != null,
        )
        scope + context
    }

    private fun functionContexts(element: KtNamedFunction, scope: List<RaiseContext>): List<RaiseContext> = with(session) {
        val symbol = element.symbol
        var result = scope
        // context parameters come first, then the extension receiver
        val contextParameters = when (symbol) {
            is KaNamedFunctionSymbol -> symbol.contextParameters
            is KaAnonymousFunctionSymbol -> symbol.contextParameters
            else -> emptyList()
        }
        contextParameters.forEach { parameter ->
            if (!isClassId(RAISE_ID, parameter.returnType)) return@forEach
            val psi = parameter.psi as? KtParameter ?: return@forEach
            val name = psi.name?.takeUnless { it == "_" }
            result = result + newContext(
                anchor = psi,
                parent = result.lastOrNull(),
                type = parameter.returnType,
                baseName = name ?: "",
                baseNameInCode = name != null,
                anonymous = name == null,
            )
        }
        val receiverType = symbol.receiverParameter?.returnType
        if (receiverType != null && isClassId(RAISE_ID, receiverType)) {
            val name = element.name
            val [baseName, inCode, labeled] = when (name) {
                null -> lambdaBaseName(element)
                else -> Triple(name, true, false)
            }
            result = result + newContext(
                anchor = element,
                parent = result.lastOrNull(),
                type = receiverType,
                baseName = baseName,
                baseNameInCode = inCode,
                explicitlyLabeled = labeled,
            )
        }
        result
    }

    private fun lambdaContexts(element: KtFunctionLiteral, scope: List<RaiseContext>): List<RaiseContext> = with(session) {
        val symbol = element.symbol
        val types = listOfNotNull(symbol.receiverParameter?.returnType) + symbol.contextParameters.map { it.returnType }
        val raiseType = types.firstOrNull { isClassId(RAISE_ID, it) } ?: return scope
        val lambda = element.parent as? KtLambdaExpression ?: return scope

        // 'with(r) { }' and similar do not introduce a new context, if 'r' is already one
        val aliased = receiverSupplier(lambda)?.let { resolveContextReference(it) }
        if (aliased != null && aliased in scope) {
            contextByAnchor[element] = aliased
            return scope
        }

        val [baseName, inCode, labeled] = lambdaBaseName(lambda)
        scope + newContext(
            anchor = element,
            parent = scope.lastOrNull(),
            type = raiseType,
            baseName = baseName,
            baseNameInCode = inCode,
            explicitlyLabeled = labeled,
        )
    }

    private fun KaSession.newContext(
        anchor: PsiElement,
        parent: RaiseContext?,
        type: KaType,
        baseName: String,
        baseNameInCode: Boolean,
        explicitlyLabeled: Boolean = false,
        anonymous: Boolean = false,
    ): RaiseContext {
        val errorType = errorTypeOf(type)
        val context = RaiseContext(
            anchor = anchor,
            parent = parent,
            baseName = baseName,
            baseNameInCode = baseNameInCode,
            explicitlyLabeled = explicitlyLabeled,
            anonymous = anonymous,
            accumulating = isClassId(RAISE_ACCUMULATE_ID, type),
            contextType = render(type, full = true),
            simpleErrorType = render(errorType, full = false),
            fullErrorType = render(errorType, full = true),
        )
        contexts.add(context)
        contextByAnchor[anchor] = context
        errorTypes[context] = errorType
        return context
    }

    /**
     * Name of a lambda (or anonymous function) introducing a context,
     * together with whether it can be read from the code, and whether it comes from a label.
     */
    private fun lambdaBaseName(expression: KtExpression): Triple<String, Boolean, Boolean> {
        val labeled = (expression.parent as? KtLabeledExpression)?.takeIf { it.baseExpression == expression }
        labeled?.getLabelName()?.let { return Triple(it, true, true) }
        val outer = labeled ?: expression
        val call = callOfArgument(outer)
        if (call != null) {
            (receiverSupplier(outer) as? KtNameReferenceExpression)?.let {
                return Triple(it.getReferencedName(), true, false)
            }
            (call.calleeExpression as? KtNameReferenceExpression)?.let {
                return Triple(it.getReferencedName(), true, false)
            }
        }
        (outer.parent as? KtProperty)?.takeIf { it.initializer == outer }?.name?.let {
            return Triple(it, false, false)
        }
        return Triple("lambda", false, false)
    }

    private fun callOfArgument(expression: KtExpression): KtCallExpression? = when (val parent = expression.parent) {
        is KtLambdaArgument -> parent.parent as? KtCallExpression
        is KtValueArgument -> (parent.parent as? KtValueArgumentList)?.parent as? KtCallExpression
        else -> null
    }

    /**
     * Expression which becomes the receiver (or context) of the lambda,
     * for scope functions like `with(r) { }`, `context(r) { }`, `r.run { }`, and `r.apply { }`.
     */
    private fun receiverSupplier(lambda: KtExpression): KtExpression? {
        val labeled = (lambda.parent as? KtLabeledExpression)?.takeIf { it.baseExpression == lambda }
        val outer = labeled ?: lambda
        val call = callOfArgument(outer) ?: return null
        return when ((call.calleeExpression as? KtNameReferenceExpression)?.getReferencedName()) {
            in ARGUMENT_SCOPE_FUNCTIONS ->
                call.valueArguments.firstOrNull()?.getArgumentExpression()?.takeIf { it != outer }
            in RECEIVER_SCOPE_FUNCTIONS ->
                (call.parent as? KtQualifiedExpression)?.takeIf { it.selectorExpression == call }?.receiverExpression
            else -> null
        }
    }

    private fun resolveContextReference(expression: KtExpression): RaiseContext? = with(session) {
        val symbol = when (expression) {
            is KtNameReferenceExpression -> expression.mainReference.resolveToSymbol()
            is KtThisExpression -> expression.instanceReference.mainReference.resolveToSymbol()
            else -> null
        } ?: return null
        contextOf(symbol)
    }

    private fun contextOf(symbol: KaSymbol): RaiseContext? = with(session) {
        val psi = when (symbol) {
            is KaReceiverParameterSymbol -> symbol.owningCallableSymbol.psi
            // context parameters of lambdas, like 'context(RaiseAccumulate<E>) (A) -> B',
            // are not written in the code, so we look for the lambda which declares them
            is KaContextParameterSymbol -> symbol.psi ?: symbol.containingSymbol?.psi
            else -> symbol.psi
        }
        val anchor = when (psi) {
            is KtLambdaExpression -> psi.functionLiteral
            else -> psi
        } ?: return null
        contextByAnchor[anchor]
    }

    private fun contextOf(receiver: KaReceiverValue): RaiseContext? {
        val value = (receiver as? KaSmartCastedReceiverValue)?.original ?: receiver
        if (value !is KaImplicitReceiverValue) return null
        return contextOf(value.symbol)
    }

    // phase 2: naming

    private fun assignNames() {
        val index = contexts.withIndex().associate { [i, context] -> context to i }
        val nodes = contexts.map { context ->
            NamingNode(
                baseName = context.baseName,
                simpleType = context.simpleErrorType,
                fullType = context.fullErrorType,
                anonymous = context.anonymous,
                parent = context.parent?.let { index[it] } ?: -1,
            )
        }
        RaiseContextNaming.computeNames(nodes).forEachIndexed { i, name -> contexts[i].name = name }
    }

    // phase 3: resolve the calls

    private fun resolveCallSite(call: KtCallExpression, scope: List<RaiseContext>): RaiseCallSite? = with(session) {
        val memberCall = call.resolveToCall()?.successfulCallOrNull<KaCallableMemberCall<*, *>>() ?: return null
        val applied = memberCall.partiallyAppliedSymbol
        val receivers = listOfNotNull(applied.extensionReceiver, applied.dispatchReceiver) + applied.contextArguments
        val targetContexts = receivers.mapNotNull { contextOf(it) }.distinct().filter { it in scope }
        if (targetContexts.isEmpty()) return null

        val callableId = memberCall.symbol.callableId
        val accumulatingCall = callableId != null &&
            callableId.packageName.asString().startsWith("arrow.core.raise") &&
            callableId.callableName.asString() in ACCUMULATING_CALLABLES
        val targets = targetContexts.map { context ->
            val kind = if (accumulatingCall && context.accumulating) RaiseTargetKind.ACCUMULATE else RaiseTargetKind.SHORT_CIRCUIT
            RaiseTarget(context, kind)
        }

        val surprising = targetContexts.any { it != scope.last() } ||
            targetContexts.any { target -> scope.any { other -> other != target && overlap(other, target) } } ||
            targetContexts.any { target -> scope.any { other -> other.accumulating != target.accumulating } }

        RaiseCallSite(call, hintOffset(call) ?: return null, targets, surprising)
    }

    private fun KaSession.overlap(a: RaiseContext, b: RaiseContext): Boolean {
        val aType = errorTypes[a] ?: return true
        val bType = errorTypes[b] ?: return true
        return aType.isSubtypeOf(bType) || bType.isSubtypeOf(aType)
    }

    /** Right after the arguments if they fit in one line, otherwise right after the callee. */
    private fun hintOffset(call: KtCallExpression): Int? {
        val callee = call.calleeExpression ?: return null
        val arguments = call.valueArgumentList
        return when {
            arguments != null && !arguments.text.contains('\n') -> arguments.textRange.endOffset
            else -> callee.textRange.endOffset
        }
    }

    // types

    private fun KaSession.errorTypeOf(type: KaType): KaType? {
        val raiseType = (sequenceOf(type) + type.allSupertypes)
            .firstOrNull { it is KaClassType && it.classId == RAISE_ID } as? KaClassType
        return raiseType?.typeArguments?.firstOrNull()?.type
    }

    private fun KaSession.render(type: KaType?, full: Boolean): String = when (type) {
        null -> "*"
        is KaFlexibleType -> render(type.lowerBound, full)
        is KaDefinitelyNotNullType -> render(type.original, full)
        is KaClassType -> buildString {
            append(type.classId.shortClassName.asString())
            if (full && type.typeArguments.isNotEmpty()) {
                type.typeArguments.joinTo(this, separator = ", ", prefix = "<", postfix = ">") { render(it.type, full = true) }
            }
            if (type.isMarkedNullable) append("?")
        }
        is KaTypeParameterType -> type.name.asString() + if (type.isMarkedNullable) "?" else ""
        else -> "?"
    }

    companion object {
        /** Scope functions whose first argument becomes the receiver or context of the lambda. */
        val ARGUMENT_SCOPE_FUNCTIONS = setOf("with", "context")

        /** Scope functions whose explicit receiver becomes the receiver of the lambda. */
        val RECEIVER_SCOPE_FUNCTIONS = setOf("run", "apply")
    }
}
