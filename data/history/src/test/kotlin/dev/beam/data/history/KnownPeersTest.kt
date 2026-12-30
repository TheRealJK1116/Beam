package dev.beam.data.history

import com.google.common.truth.Truth.assertThat
import dev.beam.core.model.TransportId
import org.junit.Test

class KnownPeersTest {

    private fun beam(peer: String, name: String, at: Long, failure: String? = null) = TransferRecord(
        outgoing = false,
        label = "x",
        kind = "FILE",
        sizeBytes = 1,
        peerStableId = peer,
        peerName = name,
        transport = TransportId.WIFI_DIRECT,
        completedAt = at,
        durationMillis = 1,
        failureReason = failure,
    )

    @Test
    fun `counts successful beams per device and uses the latest name`() {
        val peers = KnownPeers.from(
            listOf(
                beam("a", "Old name", 1),
                beam("a", "New name", 3),
                beam("b", "Other", 2),
            )
        )
        assertThat(peers.map { it.stableId }).containsExactly("a", "b").inOrder()
        assertThat(peers[0].name).isEqualTo("New name")
        assertThat(peers[0].beams).isEqualTo(2)
    }

    @Test
    fun `a device with only failed beams is not listed`() {
        val peers = KnownPeers.from(listOf(beam("c", "Flaky", 1, failure = "Cancelled")))
        assertThat(peers).isEmpty()
    }
}
