package dev.beam.ui

import dev.beam.data.history.TransferRecord

/** The filters on the history list. */
enum class HistoryFilter { ALL, SENT, RECEIVED, FAILED }

/**
 * The records a filter shows, newest order kept. Kept free of Compose so it can be tested
 * directly.
 */
fun List<TransferRecord>.filteredBy(filter: HistoryFilter): List<TransferRecord> = when (filter) {
    HistoryFilter.ALL -> this
    HistoryFilter.SENT -> filter { it.outgoing }
    HistoryFilter.RECEIVED -> filter { !it.outgoing }
    HistoryFilter.FAILED -> filter { !it.succeeded }
}
