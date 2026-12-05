package arrow.intellij.wrong

import arrow.intellij.ArrowInspectionTestCase

class WhenOnEvalInspectionTest : ArrowInspectionTestCase() {
    override fun createInspection() = WhenOnEvalInspection()

    fun testWhenOnEval() = checkHighlighting("""
        import arrow.eval.Eval

        fun check(e: Eval<Int>): Int = when (<warning descr="Matching on Eval value is discouraged">e</warning>) {
            is Eval.Now -> e.value
            else -> 0
        }
    """)

    fun testWhenOnEvalCall() = checkHighlighting("""
        import arrow.eval.Eval

        fun check(): Boolean = when (<warning descr="Matching on Eval value is discouraged">Eval.later { 1 }</warning>) {
            is Eval.Later -> true
            else -> false
        }
    """)

    fun testNoHighlightingOnValue() = checkHighlighting("""
        import arrow.eval.Eval

        fun check(e: Eval<Int>): Int = when (e.value()) {
            0 -> 1
            else -> 0
        }
    """)

    fun testNoHighlightingWithoutSubject() = checkHighlighting("""
        import arrow.eval.Eval

        fun check(e: Eval<Int>): Int = when {
            e is Eval.Now -> e.value
            else -> 0
        }
    """)
}
