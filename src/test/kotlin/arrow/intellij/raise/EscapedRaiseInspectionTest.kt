package arrow.intellij.raise

import arrow.intellij.ArrowInspectionTestCase

class EscapedRaiseInspectionTest : ArrowInspectionTestCase() {
    override fun createInspection() = EscapedRaiseInspection()

    fun testEscapingLambda() = checkHighlighting("""
        import arrow.core.raise.*

        fun <A> runLater(block: () -> A): A = block()

        fun process() = either<String, Int> {
            <warning descr="Raise context may escape through this lambda">runLater</warning> { raise("boom") }
        }
    """)

    fun testEscapingFunctionValue() = checkHighlighting("""
        import arrow.core.raise.*

        fun <F> store(value: F) { }

        fun process() = either<String, Int> {
            val step: Raise<String>.() -> Int = { raise("boom") }
            <warning descr="Raise context may escape through this lambda">store</warning>(step)
            1
        }
    """)

    fun testNoHighlightingForInlineFunctions() = checkHighlighting("""
        import arrow.core.raise.*

        inline fun <A> runNow(block: () -> A): A = block()

        fun process() = either<String, Int> {
            runNow { raise("boom") }
        }
    """)

    fun testNoHighlightingWithCallsInPlace() = checkHighlighting("""
        import arrow.core.raise.*
        import kotlin.contracts.*

        @OptIn(ExperimentalContracts::class)
        fun <A> runOnce(block: () -> A): A {
            contract { callsInPlace(block, InvocationKind.EXACTLY_ONCE) }
            return block()
        }

        fun process() = either<String, Int> {
            runOnce { raise("boom") }
        }
    """)

    fun testNoHighlightingWhenParameterHasRaise() = checkHighlighting("""
        import arrow.core.raise.*

        fun <A> runLater(block: Raise<String>.() -> A): A = null!!

        fun process() = either<String, Int> {
            runLater { raise("boom") }
        }
    """)

    fun testNoHighlightingWithoutRaiseInLambda() = checkHighlighting("""
        import arrow.core.raise.*

        fun <A> runLater(block: () -> A): A = block()

        fun process() = either<String, Int> {
            runLater { 1 }
        }
    """)

    fun testNoHighlightingOutsideRaise() = checkHighlighting("""
        import arrow.core.raise.*

        fun <A> runLater(block: () -> A): A = block()

        fun process(r: Raise<String>) {
            runLater { r.raise("boom") }
        }
    """)
}
