package arrow.intellij.raise.hints

/**
 * Input for the naming algorithm, independent of PSI and analysis.
 *
 * @property baseName the name the context would get without disambiguation
 *   (callee name, label, function name, parameter name...); ignored for anonymous contexts.
 * @property simpleType simple name of the error type, like `NonEmptyList`.
 * @property fullType error type including type arguments, like `NonEmptyList<FieldError>`.
 * @property anonymous whether the context has no name in source, like `context(_: Raise<E>)`.
 * @property parent index of the nearest enclosing context, or `-1` for top-level ones.
 */
data class NamingNode(
    val baseName: String,
    val simpleType: String,
    val fullType: String,
    val anonymous: Boolean,
    val parent: Int,
)

/**
 * Computes names for Raise contexts, so that two contexts which are
 * in scope at the same time never share a name.
 *
 * Two contexts "clash" when they belong to the same family (same base name,
 * or both anonymous) and one encloses the other. Siblings never clash,
 * since they are never in scope simultaneously.
 *
 * For each context the most concise level that is unique among its clashes is chosen:
 * - `base` (only when nothing clashes; not available for anonymous contexts),
 * - `base/SimpleType` or `<SimpleType>`,
 * - `base/FullType` or `<FullType>`,
 * - and finally the last level with a subscript counting from the outermost context.
 */
object RaiseContextNaming {
    fun computeNames(nodes: List<NamingNode>): List<String> {
        val levels = nodes.map(::levelsFor)
        val ancestors = nodes.indices.map { ancestorsOf(nodes, it) }
        val descendants = nodes.indices.map { mutableListOf<Int>() }
        ancestors.forEachIndexed { node, nodeAncestors -> nodeAncestors.forEach { descendants[it].add(node) } }

        return nodes.indices.map { index ->
            val family = familyOf(nodes[index])
            val clashes = (ancestors[index] + descendants[index]).filter { familyOf(nodes[it]) == family }
            val nodeLevels = levels[index]
            val unique = nodeLevels.indices.firstOrNull { level ->
                clashes.none { other -> levels[other].getOrNull(level) == nodeLevels[level] }
            }
            when (unique) {
                null -> {
                    val last = nodeLevels.last()
                    val position = 1 + ancestors[index].count { it in clashes && levels[it].last() == last }
                    last + subscript(position)
                }
                else -> nodeLevels[unique]
            }
        }
    }

    private fun levelsFor(node: NamingNode): List<String> = when {
        node.anonymous -> listOf("<${node.simpleType}>", "<${node.fullType}>")
        else -> listOf(node.baseName, "${node.baseName}/${node.simpleType}", "${node.baseName}/${node.fullType}")
    }

    private fun familyOf(node: NamingNode): String? = if (node.anonymous) null else node.baseName

    private fun ancestorsOf(nodes: List<NamingNode>, index: Int): List<Int> = buildList {
        var current = nodes[index].parent
        while (current >= 0) {
            add(current)
            current = nodes[current].parent
        }
    }

    private val SUBSCRIPTS = "₀₁₂₃₄₅₆₇₈₉"

    fun subscript(number: Int): String = number.toString().map { SUBSCRIPTS[it - '0'] }.joinToString("")
}
