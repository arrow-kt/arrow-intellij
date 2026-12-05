package arrow.intellij.raise

import arrow.intellij.ArrowInspectionTestCase

class WithErrorInspectionTest : ArrowInspectionTestCase() {
    override fun createInspection() = WithErrorInspection()

    fun testBindWithDifferentError() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        object DbError
        object ApiError

        fun find(): Either<DbError, Int> = Either.Right(1)

        fun process(): Either<ApiError, Int> = either {
            find().<error descr="Missing Raise context with error type 'DbError'">bind</error>()
        }
    """)

    fun testExtensionWithDifferentError() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        object DbError
        object ApiError

        fun Raise<DbError>.find(): Int = 1

        fun process(): Either<ApiError, Int> = either {
            <error descr="Missing Raise context with error type 'DbError'">find</error>()
        }
    """)

    fun testContextBindWithDifferentError() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.context.bind
        import arrow.core.raise.either

        object DbError
        object ApiError

        fun find(): Either<DbError, Int> = Either.Right(1)

        fun process(): Either<ApiError, Int> = either {
            <error descr="Missing Raise context with error type 'DbError'">find().bind()</error>
        }
    """)

    fun testContextParameterWithDifferentError() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        object DbError
        object ApiError

        context(_: Raise<DbError>)
        fun find(): Int = 1

        fun process(): Either<ApiError, Int> = either {
            <error descr="Missing Raise context with error type 'DbError'">find()</error>
        }
    """)

    fun testGenericContextParameterWithDifferentError() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        object DbError
        object ApiError

        context(_: Raise<E>)
        fun <E> fail(error: E): Nothing = null!!

        fun process(): Either<ApiError, Int> = either {
            <error descr="Missing Raise context with error type 'DbError'">fail(DbError)</error>
        }
    """)

    fun testNoHighlightingWithCompatibleError() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        sealed interface ApiError
        object NotFound : ApiError

        fun find(): Either<NotFound, Int> = Either.Right(1)
        fun Raise<NotFound>.findAgain(): Int = 1

        fun process(): Either<ApiError, Int> = either {
            find().bind() + findAgain()
        }
    """)

    fun testNoHighlightingWithWithError() = checkHighlighting("""
        import arrow.core.*
        import arrow.core.raise.*

        object DbError
        object ApiError

        fun find(): Either<DbError, Int> = Either.Right(1)

        fun process(): Either<ApiError, Int> = either {
            withError({ _: DbError -> ApiError }) { find().bind() }
        }
    """)

    fun testFixExtension() = checkFix(
        "Add call to 'withError'",
        """
        import arrow.core.*
        import arrow.core.raise.*

        object DbError
        object ApiError

        fun Raise<DbError>.find(): Int = 1

        fun process(): Either<ApiError, Int> = either {
            fi<caret>nd()
        }
        """,
        """
        import arrow.core.*
        import arrow.core.raise.*

        object DbError
        object ApiError

        fun Raise<DbError>.find(): Int = 1

        fun process(): Either<ApiError, Int> = either {
            withError({ <caret>}) { find() }
        }
        """,
    )

    fun testFixExtensionAddsImport() = checkFix(
        "Add call to 'withError'",
        """
        import arrow.core.*
        import arrow.core.raise.Raise
        import arrow.core.raise.either

        object DbError
        object ApiError

        fun Raise<DbError>.find(): Int = 1

        fun process(): Either<ApiError, Int> = either {
            fi<caret>nd()
        }
        """,
        """
        import arrow.core.*
        import arrow.core.raise.Raise
        import arrow.core.raise.either
        import arrow.core.raise.withError

        object DbError
        object ApiError

        fun Raise<DbError>.find(): Int = 1

        fun process(): Either<ApiError, Int> = either {
            withError({ <caret>}) { find() }
        }
        """,
    )

    fun testFixContextBindAddsImport() = checkFix(
        "Add call to 'withError'",
        """
        import arrow.core.*
        import arrow.core.raise.context.bind
        import arrow.core.raise.either

        object DbError
        object ApiError

        fun find(): Either<DbError, Int> = Either.Right(1)

        fun process(): Either<ApiError, Int> = either {
            find().bi<caret>nd()
        }
        """,
        """
        import arrow.core.*
        import arrow.core.raise.context.bind
        import arrow.core.raise.context.withError
        import arrow.core.raise.either

        object DbError
        object ApiError

        fun find(): Either<DbError, Int> = Either.Right(1)

        fun process(): Either<ApiError, Int> = either {
            withError({ <caret>}) { find().bind() }
        }
        """,
    )

    fun testFixBind() = checkFix(
        "Add call to 'withError'",
        """
        import arrow.core.*
        import arrow.core.raise.*

        object DbError
        object ApiError

        fun find(): Either<DbError, Int> = Either.Right(1)

        fun process(): Either<ApiError, Int> = either {
            find().<caret>bind()
        }
        """,
        """
        import arrow.core.*
        import arrow.core.raise.*

        object DbError
        object ApiError

        fun find(): Either<DbError, Int> = Either.Right(1)

        fun process(): Either<ApiError, Int> = either {
            withError({ <caret>}) { find().bind() }
        }
        """,
    )

    fun testFixContextParameterAddsImport() = checkFix(
        "Add call to 'withError'",
        """
        import arrow.core.*
        import arrow.core.raise.Raise
        import arrow.core.raise.either

        object DbError
        object ApiError

        context(_: Raise<DbError>)
        fun find(): Int = 1

        fun process(): Either<ApiError, Int> = either {
            fi<caret>nd()
        }
        """,
        """
        import arrow.core.*
        import arrow.core.raise.Raise
        import arrow.core.raise.context.withError
        import arrow.core.raise.either

        object DbError
        object ApiError

        context(_: Raise<DbError>)
        fun find(): Int = 1

        fun process(): Either<ApiError, Int> = either {
            withError({ <caret>}) { find() }
        }
        """,
    )
}
