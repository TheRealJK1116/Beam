package dev.beam.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CodeCountdownTest {

    @Test
    fun `a fresh code shows the full 25 seconds`() {
        assertEquals(25L, codeSecondsLeft(mintedAt = 1_000L, now = 1_000L))
    }

    @Test
    fun `counts down in whole seconds`() {
        assertEquals(24L, codeSecondsLeft(mintedAt = 1_000L, now = 2_000L))
        assertEquals(23L, codeSecondsLeft(mintedAt = 1_000L, now = 2_500L))
    }

    @Test
    fun `reaches zero at the refresh time and stays there`() {
        assertEquals(0L, codeSecondsLeft(mintedAt = 1_000L, now = 26_000L))
        assertEquals(0L, codeSecondsLeft(mintedAt = 1_000L, now = 90_000L))
    }
}
