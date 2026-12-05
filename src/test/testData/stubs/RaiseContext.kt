// Minimal subset of the Raise API using context parameters from arrow-core, used in tests
package arrow.core.raise.context

import arrow.core.Either
import arrow.core.NonEmptyList
import arrow.core.raise.Raise
import arrow.core.raise.RaiseAccumulate

context(raise: Raise<Error>)
fun <Error> raise(r: Error): Nothing = raise.raise(r)

context(raise: Raise<Error>)
inline fun <Error> ensure(condition: Boolean, error: () -> Error) { }

context(raise: Raise<Error>)
inline fun <Error, B : Any> ensureNotNull(value: B?, error: () -> Error): B = null!!

context(raise: Raise<Error>)
fun <Error, A> Either<Error, A>.bind(): A = null!!

context(raise: Raise<Error>)
inline fun <Error, OtherError, A> withError(
    transform: (OtherError) -> Error,
    block: context(Raise<OtherError>) () -> A,
): A = null!!

context(raise: Raise<NonEmptyList<Error>>)
inline fun <Error, A, B> Iterable<A>.mapOrAccumulate(
    transform: context(RaiseAccumulate<Error>) (A) -> B,
): List<B> = null!!
