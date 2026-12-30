package dev.beam.core.model

/**
 * Identifies a transfer backend. Encoded into the NFC session token so a sender knows which
 * backends the receiver is actually offering.
 *
 * Wi-Fi Direct is the one radio Beam uses: the tap derives the group credentials, so there is
 * no discovery, no pairing and no second transport to negotiate. The value is still carried in
 * the token so two installs that disagree say so plainly instead of half-understanding each
 * other mid-transfer.
 */
enum class TransportId(val wireValue: Int) {
    /**
     * Legacy wire value from installs that offered Nearby Connections. Beam has no Nearby
     * backend any more — the project forbids Google Play Services — but the id is kept so a
     * token or a history row written by an older install still decodes instead of being
     * rejected as corrupt. No transport is registered for it.
     */
    NEARBY(1),

    WIFI_DIRECT(2),

    /** In-process loopback used by the developer simulation tools and by tests. */
    FAKE(99),
    ;

    companion object {
        fun fromWire(value: Int): TransportId? = entries.firstOrNull { it.wireValue == value }
    }
}
