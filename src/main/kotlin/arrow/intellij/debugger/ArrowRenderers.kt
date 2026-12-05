package arrow.intellij.debugger

import com.intellij.debugger.DebuggerContext
import com.intellij.debugger.engine.DebugProcessImpl
import com.intellij.debugger.engine.DebuggerUtils
import com.intellij.debugger.engine.evaluation.EvaluateException
import com.intellij.debugger.engine.evaluation.EvaluateExceptionUtil
import com.intellij.debugger.engine.evaluation.EvaluationContext
import com.intellij.debugger.engine.evaluation.expression.UnBoxingEvaluator
import com.intellij.debugger.settings.NodeRendererSettings
import com.intellij.debugger.ui.impl.watch.DebuggerTreeNodeExpression
import com.intellij.debugger.ui.tree.DebuggerTreeNode
import com.intellij.debugger.ui.tree.NodeDescriptor
import com.intellij.debugger.ui.tree.ValueDescriptor
import com.intellij.debugger.ui.tree.render.ChildrenBuilder
import com.intellij.debugger.ui.tree.render.ChildrenRenderer
import com.intellij.debugger.ui.tree.render.CompoundRendererProvider
import com.intellij.debugger.ui.tree.render.DescriptorLabelListener
import com.intellij.debugger.ui.tree.render.NodeRenderer
import com.intellij.debugger.ui.tree.render.ReferenceRenderer
import com.intellij.debugger.ui.tree.render.ValueLabelRenderer
import com.intellij.openapi.util.Key
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiElement
import com.sun.jdi.ClassType
import com.sun.jdi.IntegerValue
import com.sun.jdi.ObjectReference
import com.sun.jdi.PrimitiveValue
import com.sun.jdi.StringReference
import com.sun.jdi.Type
import com.sun.jdi.Value
import java.util.concurrent.CompletableFuture
import java.util.function.Function

/**
 * The different "wrapper" types from `arrow-core`, as they are represented at runtime.
 *
 * @property jvmName the binary name of the class, as reported by JDI.
 * @property label the name we show in the debugger.
 * @property fields the (instance) fields holding the wrapped values.
 */
internal enum class ArrowWrapper(val jvmName: String, val label: String, val fields: List<String>) {
    EITHER_LEFT("arrow.core.Either\$Left", "Left", listOf("value")),
    EITHER_RIGHT("arrow.core.Either\$Right", "Right", listOf("value")),
    IOR_LEFT("arrow.core.Ior\$Left", "Left", listOf("value")),
    IOR_RIGHT("arrow.core.Ior\$Right", "Right", listOf("value")),
    IOR_BOTH("arrow.core.Ior\$Both", "Both", listOf("leftValue", "rightValue")),
    SOME("arrow.core.Some", "Some", listOf("value")),
    NONE("arrow.core.None", "None", emptyList());

    companion object {
        private val byJvmName = entries.associateBy { it.jvmName }

        /**
         * Finds the wrapper corresponding to the given type, checking also
         * that the fields have the expected names (they may differ in old versions of Arrow).
         */
        fun forType(type: Type?): ArrowWrapper? {
            if (type !is ClassType) return null
            val wrapper = byJvmName[type.name()] ?: return null
            return wrapper.takeIf { w -> w.fields.all { type.fieldByName(it) != null } }
        }
    }
}

/**
 * Common functionality for all Arrow renderers.
 */
abstract class ArrowRendererProvider(
    private val rendererName: String,
    private val baseClassName: String,
) : CompoundRendererProvider() {
    override fun getName(): String = rendererName
    override fun getClassName(): String = baseClassName
    override fun isEnabled(): Boolean = true

    abstract fun appliesTo(type: Type?): Boolean

    override fun getIsApplicableChecker(): Function<Type?, CompletableFuture<Boolean>> =
        Function { type -> CompletableFuture.completedFuture(appliesTo(type)) }
}

/**
 * Renderer for "wrapper" types: `Either`, `Ior`, and `Option`.
 *
 * - The label shows the variant with a short representation of the
 *   wrapped values, like `Left(1)`, `Some("hello")`, or `Both(1, Some(2))`;
 * - The children are the wrapped values (if any).
 */
abstract class ArrowWrapperRendererProvider internal constructor(
    rendererName: String,
    baseClassName: String,
    private val variants: Set<ArrowWrapper>,
) : ArrowRendererProvider(rendererName, baseClassName) {
    override fun appliesTo(type: Type?): Boolean = ArrowWrapper.forType(type) in variants
    override fun getValueLabelRenderer(): ValueLabelRenderer = ArrowWrapperLabelRenderer()
    override fun getChildrenRenderer(): ChildrenRenderer = ArrowWrapperChildrenRenderer()
}

class EitherRendererProvider : ArrowWrapperRendererProvider(
    "Arrow Either", "arrow.core.Either",
    setOf(ArrowWrapper.EITHER_LEFT, ArrowWrapper.EITHER_RIGHT),
)

class IorRendererProvider : ArrowWrapperRendererProvider(
    "Arrow Ior", "arrow.core.Ior",
    setOf(ArrowWrapper.IOR_LEFT, ArrowWrapper.IOR_RIGHT, ArrowWrapper.IOR_BOTH),
)

class OptionRendererProvider : ArrowWrapperRendererProvider(
    "Arrow Option", "arrow.core.Option",
    setOf(ArrowWrapper.SOME, ArrowWrapper.NONE),
)

/**
 * Renderer for non-empty collections: `NonEmptyList` and `NonEmptySet`.
 *
 * Those types wrap a regular collection in a field, so we render them
 * exactly as the underlying collection (using whatever renderer is
 * active for it), so the elements are shown directly as children.
 *
 * Note that since Arrow 2.0 those are value classes, so this renderer is
 * only used when they are boxed (for example, in a generic position);
 * otherwise the debugger directly sees the underlying collection.
 */
abstract class ArrowNonEmptyCollectionRendererProvider(
    rendererName: String,
    private val jvmName: String,
    private val underlyingField: String,
) : ArrowRendererProvider(rendererName, jvmName) {
    override fun appliesTo(type: Type?): Boolean =
        type is ClassType && type.name() == jvmName && type.fieldByName(underlyingField) != null

    override fun getValueLabelRenderer(): ValueLabelRenderer = ArrowNonEmptyCollectionLabelRenderer(underlyingField)
    override fun getChildrenRenderer(): ChildrenRenderer = ArrowNonEmptyCollectionChildrenRenderer(underlyingField)
}

class NonEmptyListRendererProvider :
    ArrowNonEmptyCollectionRendererProvider("Arrow NonEmptyList", "arrow.core.NonEmptyList", "all")

class NonEmptySetRendererProvider :
    ArrowNonEmptyCollectionRendererProvider("Arrow NonEmptySet", "arrow.core.NonEmptySet", "elements")

// Label and children renderers

private class ArrowWrapperLabelRenderer : ReferenceRenderer(), ValueLabelRenderer {
    override fun getUniqueId(): String = "ArrowWrapperLabelRenderer"

    override fun calcLabel(
        descriptor: ValueDescriptor,
        evaluationContext: EvaluationContext,
        listener: DescriptorLabelListener
    ): String = ArrowPresentation.render(evaluationContext, descriptor.value)
}

private class ArrowWrapperChildrenRenderer : ReferenceRenderer(), ChildrenRenderer {
    override fun getUniqueId(): String = "ArrowWrapperChildrenRenderer"

    override fun buildChildren(value: Value?, builder: ChildrenBuilder, evaluationContext: EvaluationContext) {
        val obj = value as? ObjectReference
        val wrapper = ArrowWrapper.forType(obj?.referenceType())
        if (obj == null || wrapper == null) {
            builder.setChildren(emptyList())
            return
        }
        val type = obj.referenceType()
        val children = wrapper.fields.mapNotNull { fieldName ->
            val field = type.fieldByName(fieldName) ?: return@mapNotNull null
            val descriptor = builder.descriptorManager.getFieldDescriptor(builder.parentDescriptor, obj, field)
            builder.nodeManager.createNode(descriptor, evaluationContext)
        }
        builder.setChildren(children)
    }

    // children are regular field descriptors, so we can use the default logic
    override fun getChildValueExpression(node: DebuggerTreeNode, context: DebuggerContext): PsiElement? =
        NodeRendererSettings.getInstance().classRenderer.getChildValueExpression(node, context)

    override fun isExpandableAsync(
        value: Value?,
        evaluationContext: EvaluationContext,
        parentDescriptor: NodeDescriptor
    ): CompletableFuture<Boolean> {
        val wrapper = ArrowWrapper.forType((value as? ObjectReference)?.referenceType())
        return CompletableFuture.completedFuture(wrapper != null && wrapper.fields.isNotEmpty())
    }
}

private class ArrowNonEmptyCollectionLabelRenderer(private val underlyingField: String) :
    ReferenceRenderer(), ValueLabelRenderer {
    override fun getUniqueId(): String = "ArrowNonEmptyCollectionLabelRenderer"

    override fun calcLabel(
        descriptor: ValueDescriptor,
        evaluationContext: EvaluationContext,
        listener: DescriptorLabelListener
    ): String {
        val underlying = ArrowPresentation.readField(descriptor.value, underlyingField) as? ObjectReference
            ?: return ""
        val size = ArrowPresentation.size(evaluationContext, underlying) ?: return ""
        return "size = $size"
    }
}

private val DELEGATE_RENDERER_KEY: Key<NodeRenderer> = Key.create("arrow.debugger.non.empty.delegate.renderer")
private val DELEGATE_VALUE_KEY: Key<Value> = Key.create("arrow.debugger.non.empty.delegate.value")

private class ArrowNonEmptyCollectionChildrenRenderer(private val underlyingField: String) :
    ReferenceRenderer(), ChildrenRenderer {
    override fun getUniqueId(): String = "ArrowNonEmptyCollectionChildrenRenderer"

    override fun buildChildren(value: Value?, builder: ChildrenBuilder, evaluationContext: EvaluationContext) {
        val underlying = ArrowPresentation.readField(value, underlyingField) as? ObjectReference
        val debugProcess = evaluationContext.debugProcess as? DebugProcessImpl
        if (underlying == null || debugProcess == null) {
            builder.setChildren(emptyList())
            return
        }
        // delegate to the renderer of the underlying collection
        debugProcess.getAutoRendererAsync(underlying.type()).whenComplete { renderer, error ->
            if (renderer == null || error != null) {
                builder.setErrorMessage(error?.message ?: "Cannot find renderer for $underlyingField")
                return@whenComplete
            }
            val parent = builder.parentDescriptor
            parent.putUserData(DELEGATE_RENDERER_KEY, renderer)
            parent.putUserData(DELEGATE_VALUE_KEY, underlying)
            renderer.buildChildren(underlying, builder, evaluationContext)
        }
    }

    override fun getChildValueExpression(node: DebuggerTreeNode, context: DebuggerContext): PsiElement? {
        val parent = node.parent?.descriptor as? ValueDescriptor
            ?: throw EvaluateExceptionUtil.createEvaluateException("Cannot find parent node")
        val renderer = parent.getUserData(DELEGATE_RENDERER_KEY)
        val underlying = parent.getUserData(DELEGATE_VALUE_KEY)
        if (renderer == null || underlying == null) {
            throw EvaluateExceptionUtil.createEvaluateException("Children have not been computed yet")
        }
        // the expression is given in terms of the underlying collection,
        // so we need to replace 'this' with 'this.underlyingField'
        val childExpression = renderer.getChildValueExpression(node, context) ?: return null
        val underlyingExpression = JavaPsiFacade.getElementFactory(node.project)
            .createExpressionFromText("this.$underlyingField", null)
        return DebuggerTreeNodeExpression.substituteThis(childExpression, underlyingExpression, underlying)
    }

    override fun isExpandableAsync(
        value: Value?,
        evaluationContext: EvaluationContext,
        parentDescriptor: NodeDescriptor
    ): CompletableFuture<Boolean> =
        // non-empty collections always have at least one element
        CompletableFuture.completedFuture(ArrowPresentation.readField(value, underlyingField) != null)
}

// Rendering of values

internal object ArrowPresentation {
    private const val MAX_DEPTH = 3
    private const val MAX_STRING_LENGTH = 100

    fun readField(value: Value?, fieldName: String): Value? {
        val obj = value as? ObjectReference ?: return null
        val field = obj.referenceType().fieldByName(fieldName) ?: return null
        return obj.getValue(field)
    }

    /**
     * Computes the size of a collection by calling `size()`.
     */
    fun size(context: EvaluationContext, collection: ObjectReference): Int? = try {
        val method = (collection.referenceType() as? ClassType)?.concreteMethodByName("size", "()I")
        method?.let { (context.debugProcess.invokeMethod(context, collection, it, emptyList()) as? IntegerValue)?.value() }
    } catch (_: EvaluateException) {
        null
    }

    /**
     * Renders a value in a short form, suitable for a label.
     * Arrow wrapper types are rendered structurally (without calling any method),
     * other objects use their `toString` if that is enabled in the settings.
     */
    fun render(context: EvaluationContext, value: Value?, depth: Int = 0): String = when (value) {
        null -> "null"
        is StringReference -> "\"${value.value().truncate()}\""
        is PrimitiveValue -> DebuggerUtils.getValueAsString(context, value)
        is ObjectReference -> renderObject(context, value, depth)
        else -> value.toString()
    }

    private fun renderObject(context: EvaluationContext, value: ObjectReference, depth: Int): String {
        val type = value.referenceType()
        // boxed primitives
        if (UnBoxingEvaluator.isTypeUnboxable(type.name())) {
            type.fieldByName("value")?.let { return render(context, value.getValue(it), depth) }
        }
        // Arrow wrappers
        ArrowWrapper.forType(type)?.let { wrapper ->
            if (wrapper.fields.isEmpty()) return wrapper.label
            if (depth >= MAX_DEPTH) return "${wrapper.label}(…)"
            val inner = wrapper.fields.joinToString(", ") { fieldName ->
                render(context, value.getValue(type.fieldByName(fieldName)), depth + 1)
            }
            return "${wrapper.label}($inner)"
        }
        // other objects, use 'toString' if enabled
        val default = "{${type.name().substringAfterLast('.')}@${value.uniqueID()}}"
        if (!NodeRendererSettings.getInstance().toStringRenderer.isEnabled || !overridesToString(type)) return default
        return try {
            DebuggerUtils.getValueAsString(context, value).truncate()
        } catch (_: EvaluateException) {
            default
        }
    }

    private fun overridesToString(type: Type): Boolean {
        val method = (type as? ClassType)?.concreteMethodByName("toString", "()Ljava/lang/String;") ?: return false
        return method.declaringType().name() != "java.lang.Object"
    }

    private fun String.truncate(): String =
        if (length <= MAX_STRING_LENGTH) this else take(MAX_STRING_LENGTH) + "…"
}
