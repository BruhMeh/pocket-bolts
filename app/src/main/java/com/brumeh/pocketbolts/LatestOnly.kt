package com.brumeh.pocketbolts

import java.util.concurrent.atomic.AtomicInteger

/** Reads that may overlap: only the result of the one started last is applied, so an earlier slow read never overwrites a newer one. */
class LatestOnly {
    private val started = AtomicInteger()

    suspend fun <T> run(read: suspend () -> T, apply: (T) -> Unit) {
        val me = started.incrementAndGet()
        val result = read()
        if (me == started.get()) apply(result)
    }
}
