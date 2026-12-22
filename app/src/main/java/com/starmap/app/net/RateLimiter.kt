package com.starmap.app.net

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps calls under [max] in any [windowMillis] by making the next caller wait, for
 * services that refuse requests above a published rate. Shared by concurrent callers.
 */
class RateLimiter(
    private val max: Int,
    private val windowMillis: Long,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val mutex = Mutex()
    private val recent = ArrayDeque<Long>()

    /** Waits for a free slot and takes it. */
    suspend fun acquire() {
        while (true) {
            val wait = mutex.withLock { tryTake() }
            if (wait <= 0L) return
            delay(wait)
        }
    }

    /** Takes a slot and returns 0, or returns how long until one frees up. */
    internal fun tryTake(): Long {
        val now = clock()
        while (recent.isNotEmpty() && now - recent.first() >= windowMillis) recent.removeFirst()
        if (recent.size < max) {
            recent.addLast(now)
            return 0L
        }
        return recent.first() + windowMillis - now
    }
}
