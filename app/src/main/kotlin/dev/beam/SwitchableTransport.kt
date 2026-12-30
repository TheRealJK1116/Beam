package dev.beam

import dev.beam.core.transport.Transport

/**
 * A radio the user can switch off in Settings.
 *
 * Switching off only makes it report itself unavailable. The registry, the token a receiver
 * advertises and the sender's fallback all ask `isAvailable()` first, so a switched-off radio is
 * never offered to another phone and never attempted. Everything else is delegated unchanged.
 */
internal class SwitchableTransport(
    private val inner: Transport,
    private val enabled: () -> Boolean,
) : Transport by inner {

    override suspend fun isAvailable(): Boolean = enabled() && inner.isAvailable()
}
