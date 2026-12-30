package dev.beam.data.history

/** One device the user has completed a beam with, for the trusted devices list. */
data class KnownPeer(
    val stableId: String,
    val name: String,
    val beams: Int,
    val lastCompletedAt: Long,
)

object KnownPeers {

    /**
     * Groups successful beams by device. The name is taken from the most recent beam, since a
     * phone can be renamed. Failed beams do not count, matching what [TransferDao.isKnownPeer]
     * uses to decide that a device is known.
     */
    fun from(records: List<TransferRecord>): List<KnownPeer> =
        records.filter { it.succeeded }
            .groupBy { it.peerStableId }
            .map { (id, beams) ->
                val latest = beams.maxBy { it.completedAt }
                KnownPeer(id, latest.peerName, beams.size, latest.completedAt)
            }
            .sortedByDescending { it.lastCompletedAt }
}
