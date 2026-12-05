package arrow.intellij.raise

import arrow.intellij.ArrowInspectionTestCase

class BindInspectionTest : ArrowInspectionTestCase() {
    override fun createInspection() = BindInspection()

    fun testMissingBindInInitializer() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun process(): Either<String, Int> = either {
            val x: Int = <error descr="Potentially missing 'bind'">one()</error>
            x
        }
    """)

    fun testMissingBindInAssignment() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun process(): Either<String, Int> = either {
            var x: Int = 0
            x = <error descr="Potentially missing 'bind'">one()</error>
            x
        }
    """)

    fun testMissingBindAllInInitializer() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun process(): Either<String, List<Int>> = either {
            val xs = listOf(one(), one())
            val ys: List<Int> = <error descr="Potentially missing 'bindAll'">xs</error>
            ys
        }
    """)

    fun testMissingBindInArgument() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)
        fun double(x: Int): Int = x * 2

        fun process(): Either<String, Int> = either {
            double(<error descr="Potentially missing 'bind'">one()</error>)
        }
    """)

    fun testMissingBindWithOverloads() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)
        fun double(x: Int): Int = x * 2
        fun double(x: String): String = x + x

        fun process(): Either<String, Int> = either {
            double(<error descr="Potentially missing 'bind'">one()</error>)
            1
        }
    """)

    fun testMissingBindAll() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun total(xs: List<Int>): Int = xs.size

        fun process(): Either<String, Int> = either {
            val xs = listOf(one(), one())
            total(<error descr="Potentially missing 'bindAll'">xs</error>)
        }
    """)

    fun testNoHighlightingWithBind() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun double(x: Int): Int = x * 2
        fun total(xs: List<Int>): Int = xs.size

        fun process(): Either<String, Int> = either {
            double(one().bind()) + total(listOf(one()).bindAll())
        }
    """)

    fun testNoHighlightingOutsideRaise() = checkHighlighting("""
        import arrow.core.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun double(x: Int): Int = x * 2

        fun process(): Int = double(one())
    """)

    fun testFixAddBind() = checkFix(
        "Add call to 'bind'",
        """
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun double(x: Int): Int = x * 2

        fun process(): Either<String, Int> = either {
            double(<caret>one())
        }
        """,
        """
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun double(x: Int): Int = x * 2

        fun process(): Either<String, Int> = either {
            double(one().bind())
        }
        """,
    )

    fun testFixAddBindWithParentheses() = checkFix(
        "Add call to 'bind'",
        """
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)
        fun two(): Either<String, Int> = Either.Right(2)

        fun double(x: Int): Int = x * 2

        fun process(b: Boolean): Either<String, Int> = either {
            double(<caret>if (b) one() else two())
        }
        """,
        """
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)
        fun two(): Either<String, Int> = Either.Right(2)

        fun double(x: Int): Int = x * 2

        fun process(b: Boolean): Either<String, Int> = either {
            double((if (b) one() else two()).bind())
        }
        """,
    )

    fun testFixAddBindAll() = checkFix(
        "Add call to 'bindAll'",
        """
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun total(xs: List<Int>): Int = xs.size

        fun process(): Either<String, Int> = either {
            val xs = listOf(one(), one())
            total(<caret>xs)
        }
        """,
        """
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun total(xs: List<Int>): Int = xs.size

        fun process(): Either<String, Int> = either {
            val xs = listOf(one(), one())
            total(xs.bindAll())
        }
        """,
    )

    fun testFixAddBindInInitializer() = checkFix(
        "Add call to 'bind'",
        """
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun process(): Either<String, Int> = either {
            val x: Int = <caret>one()
            x
        }
        """,
        """
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun process(): Either<String, Int> = either {
            val x: Int = one().bind()
            x
        }
        """,
    )

    fun testFixAddBindInAssignment() = checkFix(
        "Add call to 'bind'",
        """
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun process(): Either<String, Int> = either {
            var x: Int = 0
            x = <caret>one()
            x
        }
        """,
        """
        import arrow.core.*
        import arrow.core.raise.*

        fun one(): Either<String, Int> = Either.Right(1)

        fun process(): Either<String, Int> = either {
            var x: Int = 0
            x = one().bind()
            x
        }
        """,
    )
}
