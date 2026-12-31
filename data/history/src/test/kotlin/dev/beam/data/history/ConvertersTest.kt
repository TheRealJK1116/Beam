package dev.beam.data.history

import com.google.common.truth.Truth.assertThat
import dev.beam.core.model.TransportId
import org.junit.Test

class ConvertersTest {

    private val converters = Converters()

    @Test
    fun `current names decode to their transport`() {
        assertThat(converters.toTransport("WIFI_DIRECT")).isEqualTo(TransportId.WIFI_DIRECT)
    }

    @Test
    fun `legacy NEARBY rows still decode`() {
        assertThat(converters.toTransport("NEARBY")).isEqualTo(TransportId.NEARBY)
    }

    @Test
    fun `an unknown name falls back to NEARBY instead of crashing`() {
        assertThat(converters.toTransport("BLUETOOTH")).isEqualTo(TransportId.NEARBY)
    }
}
