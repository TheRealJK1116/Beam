package dev.beam.core.transport

import dev.beam.core.model.TransportId

/**
 * The set of backends this install can use, in preference order.
 *
 * Callers only ever ask for "the transports for this token", so the set can change here
 * without touching a call site. Beam ships one radio backend (Wi-Fi Direct); the fake backend
 * exists for the debug simulator and tests.
 */
class TransportRegistry(private val transports: List<Transport>) {

    init {
        require(transports.isNotEmpty()) { "at least one transport must be registered" }
        require(transports.map { it.id }.toSet().size == transports.size) {
            "duplicate transport ids: ${transports.map { it.id }}"
        }
    }

    operator fun get(id: TransportId): Transport? = transports.firstOrNull { it.id == id }

    /** Preference order, used when minting a token so we advertise what we can honour. */
    val ids: List<TransportId> get() = transports.map { it.id }

    /** The backends that are usable on this device right now. */
    suspend fun available(): List<Transport> = transports.filter { it.isAvailable() }
}
