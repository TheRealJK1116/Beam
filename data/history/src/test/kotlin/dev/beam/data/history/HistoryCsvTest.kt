package dev.beam.data.history

import com.google.common.truth.Truth.assertThat
import dev.beam.core.model.TransportId
import org.junit.Test

class HistoryCsvTest {

    private fun record(label: String = "notes.txt", failure: String? = null) = TransferRecord(
        outgoing = false,
        label = label,
        kind = "FILE",
        sizeBytes = 2048,
        peerStableId = "p",
        peerName = "Pixel, 8",
        transport = TransportId.WIFI_DIRECT,
        completedAt = 0L,
        durationMillis = 1500,
        failureReason = failure,
    )

    @Test
    fun `writes a header and one row per record`() {
        val csv = HistoryCsv.render(listOf(record()))
        val lines = csv.split("\r\n").filter { it.isNotEmpty() }
        assertThat(lines[0]).isEqualTo(HistoryCsv.HEADER.joinToString(","))
        assertThat(lines[1]).isEqualTo(
            "1970-01-01T00:00:00Z,received,notes.txt,FILE,2048,\"Pixel, 8\",WIFI_DIRECT,1500,ok"
        )
    }

    @Test
    fun `a failed beam records its reason`() {
        val csv = HistoryCsv.render(listOf(record(failure = "Cancelled")))
        assertThat(csv).endsWith("Cancelled\r\n")
    }

    @Test
    fun `quotes and doubles embedded quotes`() {
        assertThat(HistoryCsv.escape("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"")
    }

    @Test
    fun `neutralises spreadsheet formulas from the other phone`() {
        assertThat(HistoryCsv.escape("=HYPERLINK(\"x\")")).startsWith("\"'=")
        assertThat(HistoryCsv.escape("+1")).isEqualTo("'+1")
        assertThat(HistoryCsv.escape("plain")).isEqualTo("plain")
    }
}
