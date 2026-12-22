package mir.oslav.adrevenue.core

import kotlinx.coroutines.delay

/** Time source for calendar boundaries and cache timestamps, expressed as UTC milliseconds. */
fun interface PublisherClock {
    fun now(): Long

    suspend fun awaitBoundary(now: Long, boundary: Long) {
        delay((boundary - now).coerceAtLeast(1L))
    }
}
