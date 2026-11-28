package io.github.ekkus93.wavelink.protocol

import java.net.ProtocolException

enum class ReceiverState {
    AWAIT_HELLO, AUTHORIZING, READY, SELECTED, STARTING, START_ACK_PENDING,
    STREAMING, STOPPING, STOP_ACK_PENDING, CLOSED
}

/**
 * Platform-neutral receiver domain state, intentionally not connected to the radio.
 * Caller must serialize events, enforce wire control sequence and deadlines, verify
 * peer identity independently, and close on any ProtocolException. Async audio
 * operations must be generation-guarded by the service.
 */
class PhoneSession {
    var state: ReceiverState = ReceiverState.AWAIT_HELLO
        private set
    var config: ControlSchemas.Select? = null
        private set
    var epoch: Long = 0
        private set
    private var localApproved = false
    private var hostApproved = false
    private var timeline: MediaTimeline? = null

    private fun requireState(vararg allowed: ReceiverState) {
        if (state !in allowed) throw ProtocolException("Unexpected receiver state")
    }
    fun hostHello(hello: ControlSchemas.Hello) {
        requireState(ReceiverState.AWAIT_HELLO)
        if (hello.role != "host" || "1.0" !in hello.versions || "speaker.opus" !in hello.capabilities)
            throw ProtocolException("Incompatible host HELLO")
        state = ReceiverState.AUTHORIZING
    }

    /** False means denied. True is only for an independently verified and user-authorized peer. */
    fun verifiedLocalDecision(approved: Boolean) {
        requireState(ReceiverState.AUTHORIZING)
        if (!approved) { close(); return }
        localApproved = true
        updateAuthorization()
    }
    fun hostAuthorization(status: String) {
        requireState(ReceiverState.AUTHORIZING)
        when (status) {
            "denied" -> close()
            "pending" -> if (hostApproved) throw ProtocolException("Approval cannot revert to pending")
            "approved" -> { hostApproved = true; updateAuthorization() }
            else -> throw ProtocolException("Invalid authorization status")
        }
    }
    private fun updateAuthorization() {
        if (localApproved && hostApproved) state = ReceiverState.READY
    }
    fun select(proposed: ControlSchemas.Select) {
        requireState(ReceiverState.READY, ReceiverState.SELECTED)
        if (proposed.bitrateBps !in 32000..256000 || proposed.frameMs !in setOf(10, 20) ||
            proposed.bufferMs !in 30..150)
            throw ProtocolException("Invalid speaker configuration")
        config = proposed
        state = ReceiverState.SELECTED
    }
    fun start(newEpoch: Long, sequence0: Long, timestamp0: ULong) {
        requireState(ReceiverState.SELECTED)
        if (newEpoch !in 1..0xffffffffL || newEpoch <= epoch || sequence0 != 0L || timestamp0 != 0uL)
            throw ProtocolException("Invalid START epoch")
        epoch = newEpoch
        timeline = null
        state = ReceiverState.STARTING
    }
    /** START_ACK must not be emitted until the audio engine has successfully prepared. */
    fun enginePrepared(success: Boolean) {
        requireState(ReceiverState.STARTING)
        if (!success) { close(); return }
        timeline = MediaTimeline(checkNotNull(config).frameMs)
        state = ReceiverState.START_ACK_PENDING
    }
    fun startAckWritten() {
        requireState(ReceiverState.START_ACK_PENDING)
        state = ReceiverState.STREAMING
    }
    fun audio(header: FrameHeader): MediaAdvance {
        requireState(ReceiverState.STREAMING)
        return checkNotNull(timeline).accept(header)
    }
    fun stop(requestEpoch: Long) {
        requireState(ReceiverState.STREAMING)
        if (requestEpoch != epoch) throw ProtocolException("Stale STOP epoch")
        state = ReceiverState.STOPPING
        timeline = null
    }
    /** STOP_ACK is forbidden until the old PCM, decoder and async work are flushed. */
    fun engineFlushed() {
        requireState(ReceiverState.STOPPING)
        state = ReceiverState.STOP_ACK_PENDING
    }
    fun stopAckWritten() {
        requireState(ReceiverState.STOP_ACK_PENDING)
        state = ReceiverState.SELECTED
    }
    fun changeBitrate(requestEpoch: Long, bitrateBps: Int) {
        requireState(ReceiverState.STREAMING)
        if (requestEpoch != epoch || bitrateBps !in 32000..256000)
            throw ProtocolException("Invalid bitrate update")
        config = checkNotNull(config).copy(bitrateBps = bitrateBps)
    }
    fun close() {
        localApproved = false
        hostApproved = false
        timeline = null
        config = null
        state = ReceiverState.CLOSED
    }
}
