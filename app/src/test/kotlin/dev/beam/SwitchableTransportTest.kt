package dev.beam

import com.google.common.truth.Truth.assertThat
import dev.beam.core.model.BeamPayload
import dev.beam.core.model.DeviceInfo
import dev.beam.core.model.PayloadManifest
import dev.beam.core.model.TransferEvent
import dev.beam.core.model.TransportId
import dev.beam.core.session.SessionToken
import dev.beam.core.transport.PayloadSink
import dev.beam.core.transport.PayloadSource
import dev.beam.core.transport.Transport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * A radio switched off in Settings must look unavailable to everything that asks, because
 * that is the only thing the registry, the advertised token and the fallback consult.
 */
class SwitchableTransportTest {

    private class Stub(override val id: TransportId, var healthy: Boolean = true) : Transport {
        override suspend fun isAvailable() = healthy

        override fun receive(
            token: SessionToken,
            sink: PayloadSink,
            decide: suspend (PayloadManifest, DeviceInfo) -> Boolean,
        ): Flow<TransferEvent> = emptyFlow()

        override fun send(
            token: SessionToken,
            payload: BeamPayload,
            source: PayloadSource,
        ): Flow<TransferEvent> = emptyFlow()
    }

    @Test
    fun `switched off reports unavailable even when the radio is healthy`() = runTest {
        var on = false
        val radio = SwitchableTransport(Stub(TransportId.WIFI_DIRECT), enabled = { on })

        assertThat(radio.isAvailable()).isFalse()

        on = true
        assertThat(radio.isAvailable()).isTrue()
    }

    @Test
    fun `switched on still defers to the radio itself`() = runTest {
        val inner = Stub(TransportId.NEARBY, healthy = false)
        val radio = SwitchableTransport(inner, enabled = { true })

        assertThat(radio.isAvailable()).isFalse()
    }

    @Test
    fun `keeps the identity of the radio it wraps`() {
        val radio = SwitchableTransport(Stub(TransportId.WIFI_DIRECT), enabled = { true })

        assertThat(radio.id).isEqualTo(TransportId.WIFI_DIRECT)
    }
}
