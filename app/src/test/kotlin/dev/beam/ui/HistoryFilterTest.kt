package dev.beam.ui

import com.google.common.truth.Truth.assertThat
import dev.beam.core.model.TransportId
import dev.beam.data.history.TransferRecord
import org.junit.Test

class HistoryFilterTest {

    private fun record(outgoing: Boolean, failure: String? = null) = TransferRecord(
        outgoing = outgoing,
        label = "x",
        kind = "FILES",
        sizeBytes = 1,
        peerStableId = "peer",
        peerName = "Peer",
        transport = TransportId.WIFI_DIRECT,
        completedAt = 0,
        durationMillis = 0,
        failureReason = failure,
    )

    private val history = listOf(
        record(outgoing = true),
        record(outgoing = false),
        record(outgoing = true, failure = "Lost the connection"),
        record(outgoing = false, failure = "Declined"),
    )

    @Test
    fun `all shows everything`() {
        assertThat(history.filteredBy(HistoryFilter.ALL)).hasSize(4)
    }

    @Test
    fun `sent and received split by direction`() {
        assertThat(history.filteredBy(HistoryFilter.SENT).map { it.outgoing }).containsExactly(true, true).inOrder()
        assertThat(history.filteredBy(HistoryFilter.RECEIVED).map { it.outgoing }).containsExactly(false, false).inOrder()
    }

    @Test
    fun `failed shows only the beams that did not succeed`() {
        assertThat(history.filteredBy(HistoryFilter.FAILED)).hasSize(2)
        assertThat(history.filteredBy(HistoryFilter.FAILED).all { !it.succeeded }).isTrue()
    }
}
