package arrow.intellij.raise.hints

import junit.framework.TestCase

class RaiseContextNamingTest : TestCase() {
    private fun node(base: String, type: String, parent: Int = -1, full: String = type, anonymous: Boolean = false) =
        NamingNode(base, type, full, anonymous, parent)

    private fun names(vararg nodes: NamingNode) = RaiseContextNaming.computeNames(nodes.toList())

    fun testDistinctNames() = assertEquals(
        listOf("either", "withError"),
        names(node("either", "Outer"), node("withError", "Inner", parent = 0)),
    )

    fun testClashUsesSimpleType() = assertEquals(
        listOf("either/Outer", "either/Inner"),
        names(node("either", "Outer"), node("either", "Inner", parent = 0)),
    )

    fun testClashUsesFullType() = assertEquals(
        listOf("either/NonEmptyList<A>", "either/NonEmptyList<B>"),
        names(
            node("either", "NonEmptyList", full = "NonEmptyList<A>"),
            node("either", "NonEmptyList", full = "NonEmptyList<B>", parent = 0),
        ),
    )

    fun testClashWithSameTypeUsesNumbers() = assertEquals(
        listOf("either/Outer₁", "either/Outer₂", "either/Outer₃"),
        names(
            node("either", "Outer"),
            node("either", "Outer", parent = 0),
            node("either", "Outer", parent = 1),
        ),
    )

    fun testSiblingsDoNotClash() = assertEquals(
        listOf("either/Outer₁", "either/Inner", "either/Outer₂"),
        names(
            node("either", "Outer"),
            node("either", "Inner", parent = 0),
            node("either", "Outer", parent = 0),
        ),
    )

    fun testSiblingsAloneKeepBaseName() = assertEquals(
        listOf("either", "withError", "withError"),
        names(
            node("either", "Outer"),
            node("withError", "Inner", parent = 0),
            node("withError", "Inner", parent = 0),
        ),
    )

    fun testAnonymous() = assertEquals(
        listOf("<UserError>", "<DbError>"),
        names(
            node("", "UserError", anonymous = true),
            node("", "DbError", anonymous = true, parent = 0),
        ),
    )

    fun testAnonymousWithSameType() = assertEquals(
        listOf("<DbError>₁", "<DbError>₂"),
        names(
            node("", "DbError", anonymous = true),
            node("", "DbError", anonymous = true, parent = 0),
        ),
    )

    fun testSubscriptWithSeveralDigits() = assertEquals("₁₂", RaiseContextNaming.subscript(12))
}
