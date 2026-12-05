package arrow.intellij.raise

import arrow.intellij.ArrowInspectionTestCase

class EnsureInspectionTest : ArrowInspectionTestCase() {
    override fun createInspection() = EnsureInspection()

    fun testEnsure() = checkHighlighting("""
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int) {
            <weak_warning descr="Conditional expression may be replaced with 'ensure'">if (x < 0) raise("negative")</weak_warning>
        }
    """)

    fun testEnsureInElse() = checkHighlighting("""
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int): Int {
            return <weak_warning descr="Conditional expression may be replaced with 'ensure'">if (x > 0) x else raise("negative")</weak_warning>
        }
    """)

    fun testEnsureNotNull() = checkHighlighting("""
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int?) {
            <weak_warning descr="Conditional expression may be replaced with 'ensureNotNull'">if (x == null) raise("null")</weak_warning>
        }
    """)

    fun testEnsureWithContextParameters() = checkHighlighting("""
        import arrow.core.raise.Raise
        import arrow.core.raise.context.raise

        context(_: Raise<String>)
        fun check(x: Int) {
            <weak_warning descr="Conditional expression may be replaced with 'ensure'">if (x < 0) raise("negative")</weak_warning>
        }
    """)

    fun testNoHighlightingWhenErrorUsesConditionVariables() = checkHighlighting("""
        import arrow.core.raise.*

        fun Raise<String>.check(error: String?) {
            if (error != null) raise(error)
        }
    """)

    fun testNoHighlightingWithoutRaise() = checkHighlighting("""
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int) {
            if (x < 0) println("negative")
            if (x < 0) {
                println("negative")
                raise("negative")
            }
        }
    """)

    fun testFixEnsure() = checkFix(
        "Replace with call to 'ensure'",
        """
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int) {
            i<caret>f (x < 0) raise("negative")
        }
        """,
        """
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int) {
            ensure(x >= 0) { "negative" }
        }
        """,
    )

    fun testFixEnsureInElse() = checkFix(
        "Replace with call to 'ensure'",
        """
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int) {
            i<caret>f (x > 0) {
                println("positive")
                println(x)
            } else {
                raise("negative")
            }
        }
        """,
        """
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int) {
            ensure(x > 0) { "negative" }
            println("positive")
            println(x)
        }
        """,
    )

    fun testFixEnsureNotNull() = checkFix(
        "Replace with call to 'ensureNotNull'",
        """
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int?) {
            i<caret>f (x == null) raise("null")
        }
        """,
        """
        import arrow.core.raise.*

        fun Raise<String>.check(x: Int?) {
            ensureNotNull(x) { "null" }
        }
        """,
    )

    fun testFixEnsureAddsImport() = checkFix(
        "Replace with call to 'ensure'",
        """
        import arrow.core.raise.Raise

        fun Raise<String>.check(x: Int) {
            i<caret>f (x < 0) raise("negative")
        }
        """,
        """
        import arrow.core.raise.Raise
        import arrow.core.raise.ensure

        fun Raise<String>.check(x: Int) {
            ensure(x >= 0) { "negative" }
        }
        """,
    )

    fun testFixEnsureWithContextParameters() = checkFix(
        "Replace with call to 'ensure'",
        """
        import arrow.core.raise.Raise
        import arrow.core.raise.context.raise

        context(_: Raise<String>)
        fun check(x: Int) {
            i<caret>f (x < 0) raise("negative")
        }
        """,
        """
        import arrow.core.raise.Raise
        import arrow.core.raise.context.ensure
        import arrow.core.raise.context.raise

        context(_: Raise<String>)
        fun check(x: Int) {
            ensure(x >= 0) { "negative" }
        }
        """,
    )

    fun testFixEnsureNotNullWithContextParameters() = checkFix(
        "Replace with call to 'ensureNotNull'",
        """
        import arrow.core.raise.Raise
        import arrow.core.raise.context.raise

        context(_: Raise<String>)
        fun check(x: Int?) {
            i<caret>f (x == null) raise("null")
        }
        """,
        """
        import arrow.core.raise.Raise
        import arrow.core.raise.context.ensureNotNull
        import arrow.core.raise.context.raise

        context(_: Raise<String>)
        fun check(x: Int?) {
            ensureNotNull(x) { "null" }
        }
        """,
    )
}
