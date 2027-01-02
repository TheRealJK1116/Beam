package dev.beam.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SpeedMeterTest {

    @Test
    fun `there is no speed until two samples exist`() {
        assertThat(SpeedMeter().sample(0, 0)).isNull()
    }

    @Test
    fun `speed is bytes moved per second between samples`() {
        val meter = SpeedMeter()
        meter.sample(0, 0)
        assertThat(meter.sample(1_000, 1_000)).isEqualTo(1_000L)
    }

    @Test
    fun `samples older than the window stop counting`() {
        val meter = SpeedMeter(windowMillis = 5_000)
        meter.sample(0, 0)
        meter.sample(1_000, 1_000)
        // Both earlier samples are now more than 5 s old, so only this one is left to compare.
        assertThat(meter.sample(2_000, 10_000)).isNull()
        assertThat(meter.sample(3_000, 11_000)).isEqualTo(1_000L)
    }

    @Test
    fun `a counter that goes backwards gives no speed`() {
        val meter = SpeedMeter()
        meter.sample(500, 0)
        assertThat(meter.sample(100, 1_000)).isNull()
    }
}
