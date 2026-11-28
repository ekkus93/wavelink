package io.github.ekkus93.wavelink.protocol

import java.net.ProtocolException

private const val MASK = 0xffffffffL
private const val HALF_RANGE = 0x80000000L

/** Ordered control sequence: no omissions, modulo uint32. */
class ControlSequence(initial: Long = 0) {
    private var expected = initial
    init { require(initial in 0..MASK) }
    fun accept(sequence: Long) {
        if (sequence != expected) throw ProtocolException("Unexpected control sequence")
        expected = (expected + 1) and MASK
    }
}

data class MediaAdvance(val skippedFrames: Long, val concealmentFrames: Int, val requiresReset: Boolean)

/**
 * Per-epoch speaker timeline. Forward gaps may be intentional sender drops;
 * duplicates, backwards sequence and inconsistent sample clocks are fatal.
 * No peer wall-clock comparison. Reset is an action, not automatic playout.
 */
class MediaTimeline(frameMs: Int, initialSequence: Long = 0, initialTimestamp: ULong = 0uL) {
    private val samples: ULong
    private val maxConcealment: Long
    private var nextSequence = initialSequence
    private var nextTimestamp = initialTimestamp
    init {
        require(frameMs == 10 || frameMs == 20)
        require(initialSequence in 0..MASK)
        samples = (48 * frameMs).toULong()
        maxConcealment = (60 / frameMs).toLong()
    }
    fun accept(header: FrameHeader): MediaAdvance {
        FrameCodec.validate(header)
        if (header.type != MessageType.AUDIO) throw ProtocolException("Expected speaker AUDIO")
        val delta = (header.sequence - nextSequence) and MASK
        if (delta >= HALF_RANGE) throw ProtocolException("Stale or ambiguous audio sequence")
        val offset = delta.toULong() * samples
        if (ULong.MAX_VALUE - nextTimestamp < offset ||
            header.timestamp != nextTimestamp + offset ||
            ULong.MAX_VALUE - header.timestamp < samples)
            throw ProtocolException("Inconsistent audio timestamp")
        nextSequence = (header.sequence + 1) and MASK
        nextTimestamp = header.timestamp + samples
        return MediaAdvance(delta, if (delta <= maxConcealment) delta.toInt() else 0, delta > maxConcealment)
    }
}
