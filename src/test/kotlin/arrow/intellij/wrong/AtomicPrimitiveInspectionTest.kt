package arrow.intellij.wrong

import arrow.intellij.ArrowInspectionTestCase

class AtomicPrimitiveInspectionTest : ArrowInspectionTestCase() {
    override fun createInspection() = AtomicPrimitiveInspection()

    fun testConstructor() = checkHighlighting("""
        import arrow.atomic.Atomic

        val counter = <error descr="Atomic reference used with primitive type 'Int'">Atomic(0)</error>
        val flag = <error descr="Atomic reference used with primitive type 'Boolean'">Atomic(false)</error>
    """)

    fun testUsage() = checkHighlighting("""
        import arrow.atomic.Atomic

        fun read(counter: Atomic<Int>): Int = <error descr="Atomic reference used with primitive type 'Int'">counter</error>.get()
    """)

    fun testNoHighlightingWithOtherTypes() = checkHighlighting("""
        import arrow.atomic.Atomic
        import arrow.atomic.AtomicInt

        val name = Atomic("hello")
        val counter = AtomicInt(0)
    """)

    fun testFixInt() = checkFix(
        "Replace with 'AtomicInt'",
        """
        import arrow.atomic.Atomic

        val counter = Ato<caret>mic(0)
        """,
        """
        import arrow.atomic.Atomic
        import arrow.atomic.AtomicInt

        val counter = AtomicInt(0)
        """,
    )

    fun testFixBoolean() = checkFix(
        "Replace with 'AtomicBoolean'",
        """
        import arrow.atomic.Atomic

        val flag = Ato<caret>mic(true)
        """,
        """
        import arrow.atomic.Atomic
        import arrow.atomic.AtomicBoolean

        val flag = AtomicBoolean(true)
        """,
    )

    fun testNoFixOnUsage() = checkNoFix(
        "Replace with 'AtomicInt'",
        """
        import arrow.atomic.Atomic

        fun read(counter: Atomic<Int>): Int = coun<caret>ter.get()
        """,
    )

    fun testFixWithStarImport() = checkFix(
        "Replace with 'AtomicBoolean'",
        """
        import arrow.atomic.*

        val flag = Ato<caret>mic(true)
        """,
        """
        import arrow.atomic.*

        val flag = AtomicBoolean(true)
        """,
    )
}
