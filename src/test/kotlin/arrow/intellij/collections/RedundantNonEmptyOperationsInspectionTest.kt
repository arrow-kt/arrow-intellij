package arrow.intellij.collections

import arrow.intellij.ArrowInspectionTestCase

class RedundantNonEmptyOperationsInspectionTest : ArrowInspectionTestCase() {
    override fun createInspection() = RedundantNonEmptyOperationsInspection()

    fun testHighlighting() = checkHighlighting("""
        import arrow.core.NonEmptyList
        import arrow.core.firstOrNone
        import arrow.core.lastOrNone

        fun check(xs: NonEmptyList<Int>) {
            xs.<weak_warning descr="'isEmpty' on a non-empty collection is always 'false'">isEmpty</weak_warning>()
            xs.<weak_warning descr="'none' on a non-empty collection is always 'false'">none</weak_warning>()
            xs.<weak_warning descr="'isNotEmpty' on a non-empty collection is always 'true'">isNotEmpty</weak_warning>()
            xs.<weak_warning descr="'any' on a non-empty collection is always 'true'">any</weak_warning>()
            xs.<weak_warning descr="'firstOrNull' on a non-empty collection always returns an element">firstOrNull</weak_warning>()
            xs.<weak_warning descr="'lastOrNull' on a non-empty collection always returns an element">lastOrNull</weak_warning>()
            xs.<weak_warning descr="'firstOrNone' on a non-empty collection always returns 'Some'">firstOrNone</weak_warning>()
            xs.<weak_warning descr="'lastOrNone' on a non-empty collection always returns 'Some'">lastOrNone</weak_warning>()
        }
    """)

    fun testImplicitReceiver() = checkHighlighting("""
        import arrow.core.NonEmptyList

        fun NonEmptyList<Int>.check() = <weak_warning descr="'isEmpty' on a non-empty collection is always 'false'">isEmpty</weak_warning>()
    """)

    fun testSafeCalls() = checkHighlighting("""
        import arrow.core.NonEmptyList

        fun check(xs: NonEmptyList<Int>?) {
            // 'xs?.isEmpty()' may be 'null', so it is not trivial
            xs?.isEmpty()
            xs?.isNotEmpty()
            xs?.<weak_warning descr="'firstOrNull' on a non-empty collection always returns an element">firstOrNull</weak_warning>()
        }
    """)

    fun testNoHighlightingWithPredicate() = checkHighlighting("""
        import arrow.core.NonEmptyList

        fun check(xs: NonEmptyList<Int>) {
            xs.any { it > 0 }
            xs.none { it > 0 }
            xs.firstOrNull { it > 0 }
        }
    """)

    fun testNoHighlightingOnRegularCollections() = checkHighlighting("""
        fun check(xs: List<Int>) {
            xs.isEmpty()
            xs.isNotEmpty()
            xs.firstOrNull()
        }
    """)

    fun testNoHighlightingOnFunctionsFromOtherPackages() = checkHighlighting("""
        import arrow.core.NonEmptyList

        fun <A> NonEmptyList<A>.lastOrNone(): A? = null

        fun check(xs: NonEmptyList<Int>) {
            xs.lastOrNone()
        }
    """)

    fun testFixReplaceWithFalse() = checkFix(
        "Replace with 'false'",
        """
        import arrow.core.NonEmptyList

        fun check(xs: NonEmptyList<Int>) = xs.isEmp<caret>ty()
        """,
        """
        import arrow.core.NonEmptyList

        fun check(xs: NonEmptyList<Int>) = false
        """,
    )

    fun testFixReplaceWithTrue() = checkFix(
        "Replace with 'true'",
        """
        import arrow.core.NonEmptyList

        fun NonEmptyList<Int>.check() = an<caret>y()
        """,
        """
        import arrow.core.NonEmptyList

        fun NonEmptyList<Int>.check() = true
        """,
    )

    fun testNoFixWithImpureReceiver() = checkNoFix(
        "Replace with 'false'",
        """
        import arrow.core.NonEmptyList

        fun build(): NonEmptyList<Int> = NonEmptyList(1)

        fun check() = build().isEmp<caret>ty()
        """,
    )

    fun testFixReplaceWithNonNullable() = checkFix(
        "Replace 'firstOrNull' with 'first'",
        """
        import arrow.core.NonEmptyList

        fun check(xs: NonEmptyList<Int>) = xs.firstOr<caret>Null()
        """,
        """
        import arrow.core.NonEmptyList

        fun check(xs: NonEmptyList<Int>) = xs.first()
        """,
    )

    fun testFixReplaceWithNonNullableOnSafeCall() = checkFix(
        "Replace 'lastOrNull' with 'last'",
        """
        import arrow.core.NonEmptyList

        fun check(xs: NonEmptyList<Int>?) = xs?.lastOr<caret>Null()
        """,
        """
        import arrow.core.NonEmptyList

        fun check(xs: NonEmptyList<Int>?) = xs?.last()
        """,
    )

    fun testFixReplaceWithSome() = checkFix(
        "Replace 'firstOrNone' with 'first().some()'",
        """
        import arrow.core.NonEmptyList
        import arrow.core.firstOrNone

        fun check(xs: NonEmptyList<Int>) = xs.firstOr<caret>None()
        """,
        """
        import arrow.core.NonEmptyList
        import arrow.core.firstOrNone
        import arrow.core.some

        fun check(xs: NonEmptyList<Int>) = xs.first().some()
        """,
    )

    fun testFixReplaceWithSomeImplicitReceiver() = checkFix(
        "Replace 'lastOrNone' with 'last().some()'",
        """
        import arrow.core.*

        fun NonEmptyList<Int>.check() = lastOr<caret>None()
        """,
        """
        import arrow.core.*

        fun NonEmptyList<Int>.check() = last().some()
        """,
    )
}
