package mir.oslav.adrevenue.core

/** Time source for calendar boundaries and cache timestamps, expressed as UTC milliseconds. */
fun interface PublisherClock {
    fun now(): Long
}
