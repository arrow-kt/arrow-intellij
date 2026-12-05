package arrow.intellij.raise.hints

class RaiseDestinationHintsTest : RaiseHintsTestCase() {
    private val all = mapOf(RaiseDestinationHintsProvider.SHOW_ALL_OPTION to true)
    private val onlySurprising = mapOf(RaiseDestinationHintsProvider.SHOW_ALL_OPTION to false)

    private fun doTest(expected: String, options: Map<String, Boolean> = all) =
        doTest(RaiseDestinationHintsProvider(), expected, options)

    fun testSingleContext() = doTest("""
        object Problem

        fun process(): Either<Problem, Int> = either {
            ensure(true) { Problem }
            raise(Problem)
        }
    """)

    fun testWithErrorInsideEither() = doTest("""
        sealed interface ApiError { object Banned : ApiError; class Db(val e: DbError) : ApiError }
        object DbError

        fun find(): Either<DbError, Int> = null!!

        fun process(): Either<ApiError, Int> = either {
            val user = withError({ e: DbError -> ApiError.Db(e) }) {
                val row = find().bind()/*<# ↑withError #>*/
                ensureNotNull(row)/*<# ↑withError #>*/ { DbError }
                if (row > 0) raise(ApiError.Banned)/*<# ↑either #>*/
                row
            }
            ensure(user > 0) { ApiError.Banned }
            user
        }
    """)

    fun testNestedWithDifferentErrorTypes() = doTest("""
        object Outer
        object Inner

        fun process() = either<Outer, Int> {
            val x = either<Inner, Int> {
                raise(Inner)/*<# ↑either/Inner #>*/
                raise(Outer)/*<# ↑either/Outer #>*/
            }
            1
        }
    """)

    fun testNestedWithSameErrorType() = doTest("""
        object Outer

        fun process() = either<Outer, Int> {
            val x = either<Outer, Int> {
                raise(Outer)/*<# ↑either/Outer₂ #>*/
            }
            1
        }
    """)

    fun testSiblingsDoNotClash() = doTest("""
        object Outer
        object Inner

        fun process() = either<Outer, Int> {
            withError({ i: Inner -> Outer }) {
                raise(Inner)/*<# ↑withError #>*/
            }
            withError({ i: Inner -> Outer }) {
                raise(Inner)/*<# ↑withError #>*/
            }
            1
        }
    """)

    fun testContextParameters() = doTest("""
        import arrow.core.raise.context.bind
        import arrow.core.raise.context.ensure

        object UserError
        object DbError

        fun insert(): Either<DbError, Int> = null!!

        context(_: Raise<UserError>)
        fun validate(name: String) { }

        context(users: Raise<UserError>, _: Raise<DbError>)
        fun register(name: String) {
            // without the type argument, the context argument would be ambiguous
            ensure<UserError>(name.length > 0)/*<# ↑users #>*/ { UserError }
            val id = insert().bind()/*<# ↑<DbError> #>*/
            validate(name)/*<# ↑users #>*/
        }
    """)

    fun testAccumulate() = doTest("""
        object FieldError

        fun process() = either<NonEmptyList<FieldError>, Int> {
            accumulate {
                ensureOrAccumulate(false)/*<# +accumulate #>*/ { FieldError }
                val name = ensureNotNullOrAccumulate(null as String?)/*<# +accumulate #>*/ { FieldError }
                raise(FieldError)/*<# ↑accumulate #>*/
            }
        }
    """)

    fun testLambdaWithContextParameter() = doTest("""
        import arrow.core.raise.context.mapOrAccumulate
        import arrow.core.raise.context.raise

        context(ctx: Raise<NonEmptyList<Boolean>>)
        fun process(xs: List<Int>) {
            xs.mapOrAccumulate {
                raise(true)/*<# ↑mapOrAccumulate #>*/
                raise(NonEmptyList(true))/*<# ↑ctx #>*/
            }
        }
    """)

    fun testExplicitReceivers() = doTest("""
        object Outer
        object Inner

        context(outer: Raise<Outer>)
        fun process() = either<Inner, Int> {
            this@either.raise(Inner)
            outer.raise(Outer)
        }
    """)

    fun testAliasDoesNotCountAsAnotherContext() = doTest("""
        object Problem

        context(r: Raise<Problem>)
        fun process() {
            with(r) {
                raise(Problem)
            }
        }
    """)

    fun testAliasRedirectsToOriginalContext() = doTest("""
        object Outer
        object Inner

        context(outer: Raise<Outer>)
        fun process() = either<Inner, Int> {
            with(outer) {
                raise(Outer)/*<# ↑outer #>*/
            }
        }
    """)

    fun testExtensionReceiver() = doTest("""
        object Outer
        object Inner

        fun Raise<Outer>.process() = either<Inner, Int> {
            raise(Outer)/*<# ↑process #>*/
        }
    """)

    fun testLambdaInVariable() = doTest("""
        object Outer
        object Inner

        context(outer: Raise<Outer>)
        fun process() {
            val step: Raise<Inner>.() -> Int = {
                raise(Inner)/*<# ↑step #>*/
            }
        }
    """)

    fun testMultilineArguments() = doTest("""
        object Outer
        object Inner

        context(outer: Raise<Outer>)
        fun process() = either<Inner, Int> {
            ensure/*<# ↑either #>*/(
                1 > 0
            ) { Inner }
            1
        }
    """)

    fun testOnlySurprising() = doTest("""
        object Outer
        object Inner

        fun Raise<Outer>.process() = either<Inner, Int> {
            raise(Inner)
            raise(Outer)/*<# ↑process #>*/
        }
    """, onlySurprising)

    fun testOnlySurprisingWithRelatedTypes() = doTest("""
        open class Outer
        object Inner : Outer()

        context(outer: Raise<Outer>)
        fun process() = either<Inner, Int> {
            raise(Inner)/*<# ↑either #>*/
        }
    """, onlySurprising)

    fun testOnlySurprisingWithAccumulateAndRaise() = doTest("""
        import arrow.core.raise.context.mapOrAccumulate
        import arrow.core.raise.context.raise

        context(ctx: Raise<NonEmptyList<Boolean>>)
        fun process(xs: List<Int>) {
            xs.mapOrAccumulate {
                raise(true)/*<# ↑mapOrAccumulate #>*/
            }
        }
    """, onlySurprising)
}
