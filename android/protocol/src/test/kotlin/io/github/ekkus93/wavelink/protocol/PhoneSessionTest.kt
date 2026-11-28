package io.github.ekkus93.wavelink.protocol

import java.net.ProtocolException
import org.junit.Assert.*
import org.junit.Test

class PhoneSessionTest {
    private val config = ControlSchemas.Select(128000, 20, 60)
    private val hello = ControlSchemas.Hello("host", listOf("1.0"), listOf("speaker.opus"), "0123456789abcdef0123456789abcdef", "fixture")
    private fun frame(seq: Long, ts: ULong) = FrameHeader(MessageType.AUDIO, 1, 1, seq, ts)
    private fun authorized() = PhoneSession().apply {
        hostHello(hello)
        hostAuthorization("approved")
        verifiedLocalDecision(true)
        select(this@PhoneSessionTest.config)
    }
    private fun streaming() = authorized().apply {
        start(1, 0, 0uL); enginePrepared(true); startAckWritten()
    }
    private fun rejects(block: () -> Unit) {
        assertThrows(ProtocolException::class.java) { block() }
    }

    @Test fun requiresBothApprovalsAndCorrectHost() {
        val s = PhoneSession()
        rejects { s.select(config) }
        rejects { s.hostHello(hello.copy(role = "phone")) }
        s.hostHello(hello)
        s.hostAuthorization("approved")
        rejects { s.select(config) }
        rejects { s.audio(frame(0, 0uL)) }
        s.verifiedLocalDecision(true)
        assertEquals(ReceiverState.READY, s.state)
        s.select(config)
        assertEquals(ReceiverState.SELECTED, s.state)
    }

    @Test fun denyAndCloseFailClosed() {
        val s = PhoneSession().apply { hostHello(hello); verifiedLocalDecision(false) }
        assertEquals(ReceiverState.CLOSED, s.state)
        rejects { s.hostAuthorization("approved") }
        rejects { s.select(config) }
        val other = PhoneSession().apply { hostHello(hello); hostAuthorization("denied") }
        assertEquals(ReceiverState.CLOSED, other.state)
    }

    @Test fun audioRequiresEnginePreparationAndWrittenAck() {
        val s = authorized()
        s.start(1, 0, 0uL)
        rejects { s.audio(frame(0, 0uL)) }
        rejects { s.startAckWritten() }
        s.enginePrepared(true)
        rejects { s.audio(frame(0, 0uL)) }
        s.startAckWritten()
        assertEquals(MediaAdvance(0, 0, false), s.audio(frame(0, 0uL)))
        assertEquals(MediaAdvance(1, 1, false), s.audio(frame(2, 1920uL)))
        rejects { s.audio(frame(2, 1920uL)) }
    }

    @Test fun stopFlushAndEpochRestart() {
        val s = streaming()
        s.audio(frame(0, 0uL))
        rejects { s.stop(2) }
        s.stop(1)
        rejects { s.audio(frame(1, 960uL)) }
        rejects { s.start(2, 0, 0uL) }
        rejects { s.stopAckWritten() }
        s.engineFlushed()
        rejects { s.start(2, 0, 0uL) }
        s.stopAckWritten()
        rejects { s.start(1, 0, 0uL) }
        s.start(2, 0, 0uL)
        s.enginePrepared(true); s.startAckWritten()
        rejects { s.audio(frame(1, 0uL)) }
        assertEquals(MediaAdvance(0, 0, false), s.audio(frame(0, 0uL)))
    }

    @Test fun preparationFailureAndBitrateLimits() {
        val failed = authorized().apply { start(1, 0, 0uL); enginePrepared(false) }
        assertEquals(ReceiverState.CLOSED, failed.state)
        assertNull(failed.config)
        val s = streaming()
        rejects { s.changeBitrate(2, 96000) }
        rejects { s.changeBitrate(1, 128) }
        s.changeBitrate(1, 96000)
        assertEquals(96000, s.config!!.bitrateBps)
    }

    @Test fun forwardGapRequiresResetAndDoesNotConcealExcess() {
        val s = streaming()
        assertEquals(MediaAdvance(4, 0, true), s.audio(frame(4, 3840uL)))
        rejects { s.audio(frame(5, 0uL)) }
        assertEquals(MediaAdvance(0, 0, false), s.audio(frame(5, 4800uL)))
    }

    @Test fun wrapAndAmbiguousSequence() {
        val seq = ControlSequence(0xffffffffL)
        seq.accept(0xffffffffL); seq.accept(0)
        rejects { seq.accept(2) }; seq.accept(1)
        val timeline = MediaTimeline(10, 0xffffffffL, 100uL)
        assertEquals(MediaAdvance(0, 0, false), timeline.accept(frame(0xffffffffL, 100uL)))
        assertEquals(MediaAdvance(0, 0, false), timeline.accept(frame(0, 580uL)))
        rejects { timeline.accept(frame(0x80000001L, 1060uL)) }
        timeline.accept(frame(1, 1060uL))
    }
}
