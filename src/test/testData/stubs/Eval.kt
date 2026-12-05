// Minimal subset of arrow-eval, used in tests
package arrow.eval

sealed class Eval<out A> {
    class Now<out A>(val value: A) : Eval<A>()
    class Later<out A>(val f: () -> A) : Eval<A>()

    fun value(): A = null!!

    companion object {
        fun <A> now(a: A): Eval<A> = Now(a)
        fun <A> later(f: () -> A): Eval<A> = Later(f)
    }
}
