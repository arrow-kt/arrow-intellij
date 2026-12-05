// Minimal subset of the core types from arrow-core, used in tests
package arrow.core

sealed class Either<out A, out B> {
    class Left<out A>(val value: A) : Either<A, Nothing>()
    class Right<out B>(val value: B) : Either<Nothing, B>()
}

sealed class Option<out A>
class Some<out A>(val value: A) : Option<A>()
object None : Option<Nothing>()

fun <A> A.some(): Option<A> = Some(this)

interface NonEmptyCollection<out E> : Collection<E> {
    val head: E
    override fun isEmpty(): Boolean = false
}

class NonEmptyList<out A>(override val head: A) : List<A>, NonEmptyCollection<A> {
    override val size: Int get() = null!!
    override fun contains(element: @UnsafeVariance A): Boolean = null!!
    override fun containsAll(elements: Collection<@UnsafeVariance A>): Boolean = null!!
    override fun get(index: Int): A = null!!
    override fun indexOf(element: @UnsafeVariance A): Int = null!!
    override fun lastIndexOf(element: @UnsafeVariance A): Int = null!!
    override fun iterator(): Iterator<A> = null!!
    override fun listIterator(): ListIterator<A> = null!!
    override fun listIterator(index: Int): ListIterator<A> = null!!
    override fun subList(fromIndex: Int, toIndex: Int): List<A> = null!!
    override fun isEmpty(): Boolean = false
}

fun <A> Iterable<A>.firstOrNone(): Option<A> = null!!
fun <A> Iterable<A>.lastOrNone(): Option<A> = null!!
