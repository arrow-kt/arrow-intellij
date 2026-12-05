package arrow.intellij.raise.hints

class RaiseContextNameHintsTest : RaiseHintsTestCase() {
    private fun doTest(expected: String) = doTest(RaiseContextNameHintsProvider(), expected)

    fun testNestedWithDifferentErrorTypes() = doTest("""
        object Outer
        object Inner

        fun process() = either<Outer, Int> /*<# either/Outer@ #>*/{
            val x = either<Inner, Int> /*<# either/Inner@ #>*/{
                raise(Inner)
                raise(Outer)
            }
            1
        }
    """)

    fun testOnlyReferencedContexts() = doTest("""
        object Outer

        fun process() = either<Outer, Int> {
            val x = either<Outer, Int> /*<# either/Outer₂@ #>*/{
                raise(Outer)
            }
            1
        }
    """)

    fun testNoHintWhenNameIsInCode() = doTest("""
        sealed interface ApiError { class Db(val e: DbError) : ApiError }
        object DbError

        fun process(): Either<ApiError, Int> = either {
            withError({ e: DbError -> ApiError.Db(e) }) {
                raise(DbError)
            }
        }
    """)

    fun testNoHintWithExplicitLabel() = doTest("""
        object Outer
        object Inner

        fun process() = either<Outer, Int> outer@{
            val x = either<Inner, Int> inner@{
                raise(Inner)
                raise(Outer)
            }
            1
        }
    """)

    fun testLambdaInVariable() = doTest("""
        object Outer
        object Inner

        context(outer: Raise<Outer>)
        fun process() {
            val step: Raise<Inner>.() -> Int = /*<# step@ #>*/{
                raise(Inner)
            }
        }
    """)
}
