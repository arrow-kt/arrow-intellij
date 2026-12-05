// Minimal subset of the Raise API from arrow-core, used in tests
package arrow.core.raise

import arrow.core.Either
import arrow.core.NonEmptyList

interface Raise<in Error> {
    fun raise(r: Error): Nothing
    fun <A> Either<Error, A>.bind(): A = when (this) {
        is Either.Left -> raise(value)
        is Either.Right -> value
    }
    fun <A> Iterable<Either<Error, A>>.bindAll(): List<A> = null!!
}

open class RaiseAccumulate<Error>(val raise: Raise<NonEmptyList<Error>>) : Raise<Error> {
    override fun raise(r: Error): Nothing = raise.raise(NonEmptyList(r))
    fun ensureOrAccumulate(condition: Boolean, raise: () -> Error) { }
    fun <B : Any> ensureNotNullOrAccumulate(value: B?, raise: () -> Error): B = null!!
}

inline fun <Error, A> either(block: Raise<Error>.() -> A): Either<Error, A> = null!!

inline fun <Error, OtherError, A> Raise<Error>.withError(
    transform: (OtherError) -> Error,
    block: Raise<OtherError>.() -> A,
): A = null!!

inline fun <Error, A> Raise<NonEmptyList<Error>>.accumulate(block: RaiseAccumulate<Error>.() -> A): A = null!!

inline fun <Error> Raise<Error>.ensure(condition: Boolean, raise: () -> Error) { }

inline fun <Error, B : Any> Raise<Error>.ensureNotNull(value: B?, raise: () -> Error): B = null!!
