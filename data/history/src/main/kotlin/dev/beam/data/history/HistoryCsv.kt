package dev.beam.data.history

import java.time.Instant

/**
 * Turns history into a CSV file the user can open in a spreadsheet.
 *
 * Only what the history list already shows is written: no content URIs, no internal ids.
 * Spreadsheets run a cell that starts with `=`, `+`, `-` or `@` as a formula, and a label
 * comes from the other phone, so such cells are prefixed with an apostrophe.
 */
object HistoryCsv {

    val HEADER = listOf(
        "completed_at_utc", "direction", "label", "kind", "size_bytes",
        "peer_name", "transport", "duration_ms", "status",
    )

    fun render(records: List<TransferRecord>): String = buildString {
        append(HEADER.joinToString(",")).append("\r\n")
        for (record in records) {
            val row = listOf(
                Instant.ofEpochMilli(record.completedAt).toString(),
                if (record.outgoing) "sent" else "received",
                record.label,
                record.kind,
                record.sizeBytes.toString(),
                record.peerName,
                record.transport.name,
                record.durationMillis.toString(),
                record.failureReason ?: "ok",
            )
            append(row.joinToString(",") { escape(it) }).append("\r\n")
        }
    }

    internal fun escape(value: String): String {
        val safe = if (value.isNotEmpty() && value[0] in FORMULA_STARTS) "'$value" else value
        val needsQuotes = safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    private val FORMULA_STARTS = charArrayOf('=', '+', '-', '@', '\t', '\r')
}
