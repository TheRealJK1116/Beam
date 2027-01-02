package dev.beam

import dev.beam.core.model.BeamPayload
import dev.beam.core.model.DeviceInfo
import dev.beam.core.model.PayloadManifest
import dev.beam.core.model.TransferError
import dev.beam.core.model.TransferEvent
import dev.beam.core.model.TransportId
import dev.beam.core.session.HandshakeEvent
import dev.beam.core.session.HandshakeReducer
import dev.beam.core.session.HandshakeState
import dev.beam.core.session.HandshakeTimeouts
import dev.beam.core.session.Role
import dev.beam.core.session.belongsTo
import dev.beam.core.session.SessionToken
import dev.beam.core.transport.PayloadSink
import dev.beam.core.transport.PayloadSource
import dev.beam.core.transport.TransportRegistry
import dev.beam.data.history.TransferDao
import dev.beam.data.history.TransferRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import dev.beam.core.transport.Transport
import android.util.Log
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The one place a beam lives while it is happening.
 *
 * Activities come and go mid-transfer — the receiver's confirmation screen can be dismissed,
 * the sender can rotate the phone — so the transfer is owned here, at application scope, and
 * the UI only observes [state]. The foreground service keeps the process alive; it does not own
 * the transfer either.
 *
 * Transport events are funnelled through [HandshakeReducer] rather than interpreted directly,
 * so the sequencing rules (progress cannot go backwards, late events after completion are
 * ignored, each stage has a deadline) are the ones covered by the pure-Kotlin tests.
 */
class TransferCoordinator(
    private val registry: TransportRegistry,
    private val source: PayloadSource,
    private val sink: PayloadSink,
    private val dao: () -> TransferDao,
    private val scope: CoroutineScope,
) {

    private val _state = MutableStateFlow<HandshakeState>(HandshakeState.Idle)
    val state: StateFlow<HandshakeState> get() = _state

    /** Set while the receiver is waiting for the user to accept or decline. */
    private val _pendingDecision = MutableStateFlow<PendingDecision?>(null)
    val pendingDecision: StateFlow<PendingDecision?> get() = _pendingDecision

    data class PendingDecision(
        val manifest: PayloadManifest,
        val peer: DeviceInfo,
        private val answer: CompletableDeferred<Boolean>,
    ) {
        fun accept() = answer.complete(true)
        fun decline() = answer.complete(false)
    }

    private var job: Job? = null

    /** Sender: the transport attempt in progress, so a stage that runs out of time can stop it. */
    private var attemptJob: Job? = null

    private companion object {
        const val TAG = "BeamFlow"
    }

    val isBusy: Boolean get() = job?.isActive == true && !_state.value.isTerminal

    /** Sender: the tap produced [token]; push [payload] across whichever backend both share. */
    fun beginSend(token: SessionToken, payload: BeamPayload) {
        // The sender knows what it is sending up front; the receiver learns it from the manifest.
        lastLabel = payload.label
        lastKind = PayloadManifest.of(payload).kind.name
        lastTotalBytes = payload.sizeBytes
        lastPrimaryUri = null

        startSending(token) { transport -> transport.send(token, payload, source) }
    }

    /**
     * Receiver: our HCE service was just read, so start publishing and wait for the sender.
     * [autoAccept] decides without prompting when the peer is already known.
     */
    fun beginReceive(token: SessionToken, autoAccept: suspend (DeviceInfo) -> Boolean) {
        startReceiving(token) { transport ->
            transport.receive(token, sink) { manifest, peer ->
                if (autoAccept(peer)) {
                    true
                } else {
                    val answer = CompletableDeferred<Boolean>()
                    _pendingDecision.value = PendingDecision(manifest, peer, answer)
                    try {
                        withTimeoutOrNull(HandshakeTimeouts.acceptance) { answer.await() } ?: false
                    } finally {
                        _pendingDecision.value = null
                    }
                }
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _pendingDecision.value = null
        _state.value = HandshakeReducer.reduce(_state.value, HandshakeEvent.Cancelled)
    }

    /**
     * Clears a finished beam so the next one does not inherit its outcome.
     *
     * The state is a single flow at application scope, which is what lets a transfer outlive
     * the screen that started it - but it also means a completed beam sits in `Complete`
     * forever. A send screen opened afterwards read that as its own result, showed "Sent" and
     * closed itself immediately; worse, the foreground service that guards a send saw the same
     * stale terminal state and stopped itself on the spot, so backgrounding killed the
     * transfer.
     */
    fun reset() {
        if (_state.value.isTerminal) _state.value = HandshakeState.Idle
    }

    /** True once a beam has begun and before it has finished. */
    val hasActiveTransfer: Boolean
        get() = _state.value.let { it !is HandshakeState.Idle && !it.isTerminal }

    /**
     * Sender: try each shared transport in turn.
     *
     * A transport that reports itself available can still fail when it actually runs — a
     * Wi-Fi Direct group that will not form, a Nearby call Play Services refuses. Falling back
     * only makes sense before the peer has committed to anything, so a failure after the
     * manifest has been offered is final: by then the user has seen a prompt and bytes may
     * have moved, and silently starting over on another radio would be worse than failing.
     */
    private fun startSending(
        token: SessionToken,
        events: (Transport) -> Flow<TransferEvent>,
    ) {
        job?.cancel()
        _state.value = HandshakeReducer.reduce(HandshakeState.Idle, HandshakeEvent.Begin(Role.SENDER))

        forgetPreviousTransfer()

        job = scope.launch {
            val candidates = candidatesFor(token)
            Log.i(TAG, "begin SENDER; token offers ${token.transports}; candidates ${candidates.map { it.id }}")
            if (candidates.isEmpty()) {
                dispatch(HandshakeEvent.Failed(noSharedTransport(token)))
                return@launch
            }

            val startedAt = System.currentTimeMillis()
            var used = candidates.first().id
            val watchdog = launch { watchSenderStages() }

            for ((index, transport) in candidates.withIndex()) {
                used = transport.id
                _state.value = HandshakeReducer.reduce(HandshakeState.Idle, HandshakeEvent.Begin(Role.SENDER))
                dispatch(HandshakeEvent.TapCompleted(token, transport.id))

                var committed = false
                // A separate job, so the watchdog can stop this attempt when a stage times out.
                val attempt = launch {
                    events(transport).collect { event ->
                        if (event is TransferEvent.ManifestOffered || event is TransferEvent.Started) {
                            committed = true
                        }
                        dispatch(event.toHandshakeEvent())
                    }
                }
                attemptJob = attempt
                attempt.join()
                attemptJob = null

                val failed = _state.value as? HandshakeState.Failed
                val isLast = index == candidates.lastIndex
                if (failed == null || committed || isLast) break

                Log.w(TAG, "${transport.id} failed before committing (${failed.error.message}); trying next")
            }

            watchdog.cancel()
            if (!_state.value.isTerminal) {
                dispatch(HandshakeEvent.Failed(TransferError.Io("The transfer ended unexpectedly")))
            }
            record(Role.SENDER, token, used, startedAt)
        }
    }

    /**
     * Sender: feeds [HandshakeEvent.Timeout] in when a stage runs out of time.
     *
     * [HandshakeTimeouts] has always defined the deadlines, but nothing ever fed the event in,
     * so a sender whose tap or discovery stalled waited for ever and held the foreground
     * service. The timer restarts whenever the stage changes. Once it fires, the attempt is
     * stopped, and an attempt that has not committed falls back to the next radio as usual.
     *
     * Acceptance is left to the receiver. Its own deadline answers "no", and a sender
     * timing out at the same moment would race that answer.
     */
    private suspend fun watchSenderStages() {
        _state.collectLatest { state ->
            if (!state.belongsTo(Role.SENDER)) return@collectLatest
            if (state is HandshakeState.AwaitingAcceptance) return@collectLatest
            val limit = HandshakeTimeouts.forState(state) ?: return@collectLatest
            delay(limit)
            Log.w(TAG, "${state.javaClass.simpleName} ran out of time after $limit")
            dispatch(HandshakeEvent.Timeout)
            attemptJob?.cancel()
        }
    }

    /**
     * Receiver: listen on every shared transport at once.
     *
     * Trying them one at a time would need both phones to agree on which one they are on, and
     * nothing coordinates that — the sender could be dialling Wi-Fi Direct while the receiver
     * has already given up and moved to Nearby. Listening on all of them removes the question:
     * whichever the sender reaches first wins, and the rest are cancelled.
     */
    private fun startReceiving(
        token: SessionToken,
        events: (Transport) -> Flow<TransferEvent>,
    ) {
        job?.cancel()
        _state.value = HandshakeReducer.reduce(HandshakeState.Idle, HandshakeEvent.Begin(Role.RECEIVER))

        forgetPreviousTransfer()

        job = scope.launch {
            val candidates = candidatesFor(token)
            Log.i(TAG, "begin RECEIVER; token offers ${token.transports}; listening on ${candidates.map { it.id }}")
            if (candidates.isEmpty()) {
                dispatch(HandshakeEvent.Failed(noSharedTransport(token)))
                return@launch
            }

            dispatch(HandshakeEvent.TapCompleted(token, candidates.first().id))
            val startedAt = System.currentTimeMillis()
            val winner = AtomicReference<TransportId?>(null)

            coroutineScope {
                /*
                 * Keyed by transport rather than indexed in parallel with `candidates`.
                 *
                 * The listeners used to live in a plain ArrayList that the launching
                 * coroutine appended to while the children iterated it: an unsynchronised
                 * list shared across a multi-threaded dispatcher, and an index
                 * correspondence that only held once every launch had happened. A transport
                 * that won the race early saw a short list and cancelled nobody, leaving the
                 * losing radio advertising with its own socket bound for the whole transfer.
                 */
                val listeners = java.util.concurrent.ConcurrentHashMap<TransportId, Job>()

                /*
                 * The advertising window. Without this the receiver listened for ever when
                 * nobody came: an unanswered tap held the foreground service, the notification
                 * and the radio locks until the wake lock's cap ran out. The window only
                 * applies until a sender claims the beam; a transfer in progress is never cut
                 * off by it, since large legitimate transfers take as long as they take.
                 */
                val window = launch {
                    delay(HandshakeTimeouts.advertisingWindow)
                    if (winner.get() == null) {
                        Log.i(TAG, "no sender within ${HandshakeTimeouts.advertisingWindow}; stopping")
                        dispatch(HandshakeEvent.Timeout)
                        listeners.values.forEach { it.cancel() }
                    }
                }

                candidates.forEach { transport ->
                    listeners[transport.id] = launch {
                        events(transport).collect { event ->
                            // The first transport to produce a real peer owns the beam.
                            val claims = event is TransferEvent.ManifestOffered ||
                                event is TransferEvent.Started
                            if (claims && winner.compareAndSet(null, transport.id)) {
                                Log.i(TAG, "${transport.id} won the beam")
                                // Cancel by id. A listener not yet registered will see the
                                // winner already set and stop itself on its first event.
                                listeners.forEach { (id, job) -> if (id != transport.id) job.cancel() }
                            }

                            when (winner.get()) {
                                null ->
                                    // Nobody has claimed it yet: a failure from one radio must
                                    // not kill a beam another is still working on.
                                    if (event !is TransferEvent.Failed || candidates.size == 1) {
                                        dispatch(event.toHandshakeEvent())
                                    }

                                transport.id -> dispatch(event.toHandshakeEvent())

                                // Another transport owns this beam; fall silent and stop.
                                else -> {
                                    listeners[transport.id]?.cancel()
                                    return@collect
                                }
                            }
                        }
                    }
                }

                listeners.values.joinAll()
                window.cancel()
            }

            if (!_state.value.isTerminal) {
                dispatch(HandshakeEvent.Failed(TransferError.Io("No sender arrived")))
            }
            record(Role.RECEIVER, token, winner.get() ?: candidates.first().id, startedAt)
        }
    }

    /** The transports both devices have, in this device's preference order. */
    private suspend fun candidatesFor(token: SessionToken): List<Transport> =
        registry.available().filter { it.id in token.transports }

    private fun noSharedTransport(token: SessionToken) = TransferError.TransportUnavailable(
        token.transports.firstOrNull() ?: TransportId.NEARBY,
        "No shared way to transfer with that device",
    )

    /**
     * Clears what the previous beam left behind.
     *
     * These fields describe the transfer being recorded in history; carrying any of them into
     * the next beam would file it under the wrong peer, name or size.
     */
    private fun forgetPreviousTransfer() {
        lastPeer = null
        lastPrimaryUri = null
    }

    private fun dispatch(event: HandshakeEvent) {
        val before = _state.value
        val after = HandshakeReducer.reduce(before, event)
        if (after != before) {
            Log.i(TAG, "${before.javaClass.simpleName} --${event.javaClass.simpleName}--> $after")
        }
        _state.value = after
    }

    private suspend fun record(role: Role, token: SessionToken, transport: TransportId, startedAt: Long) {
        val finalState = _state.value

        /*
         * Who the other phone was.
         *
         * `token.device` is only the peer when *sending* — the receiver minted that token and
         * it describes itself, so a failed receive used to be filed against this very phone.
         * Prefer whoever we actually learned about during the beam, fall back to the token
         * only in the direction where it means the right thing, and otherwise admit we never
         * found out rather than naming ourselves.
         */
        val peer = when {
            finalState is HandshakeState.Complete -> finalState.peer
            lastPeer != null -> lastPeer!!
            role == Role.SENDER -> token.device
            else -> DeviceInfo.Unknown
        }
        val failure = (finalState as? HandshakeState.Failed)?.error?.message

        runCatching {
            val id = dao().insert(
                TransferRecord(
                    outgoing = role == Role.SENDER,
                    label = lastLabel ?: peer.displayName,
                    kind = lastKind ?: "FILES",
                    sizeBytes = lastTotalBytes,
                    peerStableId = peer.stableId,
                    peerName = peer.displayName,
                    transport = transport,
                    completedAt = System.currentTimeMillis(),
                    durationMillis = System.currentTimeMillis() - startedAt,
                    failureReason = failure,
                    primaryUri = lastPrimaryUri,
                )
            )
            if (role == Role.SENDER) lastRecordedSend.value = id
        }
    }

    /** Row id of the last beam this phone sent, once it is in history. Deleting that row ends Send again. */
    val lastRecordedSend = MutableStateFlow<Long?>(null)

    // Captured as events stream past, so the history row can describe what actually moved.
    private var lastLabel: String? = null
    private var lastKind: String? = null
    private var lastTotalBytes: Long = 0
    private var lastPrimaryUri: String? = null

    /** The peer as learned from the transfer itself, which is the only reliable source. */
    private var lastPeer: DeviceInfo? = null

    private fun TransferEvent.toHandshakeEvent(): HandshakeEvent = when (this) {
        TransferEvent.Discovering -> HandshakeEvent.DiscoveryStarted
        TransferEvent.Connecting -> HandshakeEvent.EndpointFound

        is TransferEvent.ManifestOffered -> {
            lastPeer = peer
            lastLabel = manifest.describe()
            lastKind = manifest.kind.name
            lastTotalBytes = manifest.totalBytes
            HandshakeEvent.ManifestReceived(manifest, peer)
        }

        is TransferEvent.Started -> {
            lastPeer = peer
            lastTotalBytes = totalBytes
            HandshakeEvent.TransferStarted(peer, totalBytes)
        }

        is TransferEvent.FileStarted -> HandshakeEvent.FileStarted(index, name, count)

        is TransferEvent.Progress -> HandshakeEvent.Progressed(transferredBytes)

        is TransferEvent.Completed -> {
            lastPrimaryUri = receivedUris.firstOrNull()
            HandshakeEvent.Finished(durationMillis)
        }

        is TransferEvent.Failed -> HandshakeEvent.Failed(error)
    }
}

internal fun PayloadManifest.describe(): String = when (kind) {
    PayloadManifest.Kind.TEXT, PayloadManifest.Kind.URL -> text.orEmpty().take(60)
    PayloadManifest.Kind.FILES ->
        if (files.size == 1) files.single().name else "${files.size} files"
}
