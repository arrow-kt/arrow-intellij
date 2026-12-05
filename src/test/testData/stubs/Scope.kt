// Scope functions with the same shape as the ones in the standard library
package test

inline fun <T, R> with(receiver: T, block: T.() -> R): R = receiver.block()
