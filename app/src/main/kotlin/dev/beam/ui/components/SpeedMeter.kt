package dev.beam.ui.components

/**
 * Works out a transfer's speed from its progress samples.
 *
 * Measured over the last [windowMillis] rather than from the start, so a slow first second does
 * not drag the figure down for the rest of the transfer. Kept free of Android types so the
 * arithmetic can be tested directly.
 */
class SpeedMeter(private val windowMillis: Long = 5_000L) {

    // (time, bytes) pairs, oldest first.
    private val samples = ArrayDeque<Pair<Long, Long>>()

    /** Bytes per second over the window, or null until there are two samples to compare. */
    fun sample(bytes: Long, nowMillis: Long): Long? {
        samples.addLast(nowMillis to bytes)
        while (samples.size > 1 && nowMillis - samples.first().first > windowMillis) {
            samples.removeFirst()
        }
        if (samples.size < 2) return null

        val (startedAt, startBytes) = samples.first()
        val elapsed = nowMillis - startedAt
        val moved = bytes - startBytes
        if (elapsed <= 0 || moved < 0) return null
        return moved * 1_000 / elapsed
    }
}
