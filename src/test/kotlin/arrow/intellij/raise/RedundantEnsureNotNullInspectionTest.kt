package arrow.intellij.raise

import arrow.intellij.ArrowInspectionTestCase

class RedundantEnsureNotNullInspectionTest : ArrowInspectionTestCase() {
    override fun createInspection() = RedundantEnsureNotNullInspection()

    fun testRedundant() = checkHighlighting("""
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int): Int {
            <warning descr="Redundant 'ensureNotNull' call">ensureNotNull(x) { "null" }</warning>
            return <warning descr="Redundant 'ensureNotNull' call">ensureNotNull(x) { "null" }</warning>
        }
    """)

    fun testRedundantWithContextParameters() = checkHighlighting("""
        import arrow.core.raise.Raise
        import arrow.core.raise.context.ensureNotNull

        context(_: Raise<String>)
        fun check(x: Int): Int = <warning descr="Redundant 'ensureNotNull' call">ensureNotNull(x) { "null" }</warning>
    """)

    fun testNoHighlightingWithNullable() = checkHighlighting("""
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int?): Int = ensureNotNull(x) { "null" }
    """)

    fun testNoHighlightingForOtherFunctions() = checkHighlighting("""
        fun <A : Any> ensureNotNull(value: A?, error: () -> String): A = value!!

        fun check(x: Int): Int = ensureNotNull(x) { "null" }
    """)

    fun testFixAsExpression() = checkFix(
        "Remove redundant 'ensureNotNull' call",
        """
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int): Int {
            val y = ensure<caret>NotNull(x) { "null" }
            return y
        }
        """,
        """
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int): Int {
            val y = x
            return y
        }
        """,
    )

    fun testFixAsStatement() = checkFix(
        "Remove redundant 'ensureNotNull' call",
        """
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int): Int {
            ensure<caret>NotNull(x) { "null" }
            return x
        }
        """,
        """
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int): Int {
            return x
        }
        """,
    )

    fun testFixWithContextParameters() = checkFix(
        "Remove redundant 'ensureNotNull' call",
        """
        import arrow.core.raise.Raise
        import arrow.core.raise.context.ensureNotNull

        context(_: Raise<String>)
        fun check(x: Int): Int = ensure<caret>NotNull(x) { "null" }
        """,
        """
        import arrow.core.raise.Raise
        import arrow.core.raise.context.ensureNotNull

        context(_: Raise<String>)
        fun check(x: Int): Int = x
        """,
    )
}
