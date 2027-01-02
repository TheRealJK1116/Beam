package dev.beam.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeLeftTest {

    @Test
    fun `no estimate without a speed or with bytes left at zero`() {
        assertNull(estimateSecondsLeft(remainingBytes = 1_000L, bytesPerSecond = null))
        assertNull(estimateSecondsLeft(remainingBytes = 1_000L, bytesPerSecond = 0L))
        assertNull(estimateSecondsLeft(remainingBytes = 0L, bytesPerSecond = 100L))
    }

    @Test
    fun `divides what is left by the speed`() {
        assertEquals(10L, estimateSecondsLeft(remainingBytes = 1_000L, bytesPerSecond = 100L))
    }

    @Test
    fun `shows plain seconds under a minute`() {
        assertEquals(TimeLeft.Seconds(59L), timeLeftParts(59L))
    }

    @Test
    fun `switches to minutes and seconds at 60`() {
        assertEquals(TimeLeft.MinutesSeconds(1L, 0L), timeLeftParts(60L))
        assertEquals(TimeLeft.MinutesSeconds(2L, 5L), timeLeftParts(125L))
    }
}
