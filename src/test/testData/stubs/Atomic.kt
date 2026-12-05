// Minimal subset of arrow-atomic, used in tests
package arrow.atomic

class Atomic<V>(initialValue: V) {
    fun get(): V = null!!
}

class AtomicInt(initialValue: Int) {
    fun get(): Int = null!!
}

class AtomicBoolean(initialValue: Boolean) {
    fun get(): Boolean = null!!
}
