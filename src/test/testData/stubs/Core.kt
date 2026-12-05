// Minimal subset of the core types from arrow-core, used in tests
package arrow.core

sealed class Either<out A, out B> {
    class Left<out A>(val value: A) : Either<A, Nothing>()
    class Right<out B>(val value: B) : Either<Nothing, B>()
}

class NonEmptyList<out A>(val head: A)
