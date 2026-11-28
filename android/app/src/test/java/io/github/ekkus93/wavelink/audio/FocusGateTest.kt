package io.github.ekkus93.wavelink.audio
import org.junit.Assert.*
import org.junit.Test

class FocusGateTest {
    @Test fun transientLossCannotResumeOldEpoch() {
        val gate=FocusGate()
        assertFalse(gate.acceptsAudio())
        gate.gain()
        assertTrue(gate.acceptsAudio())
        gate.transientLoss(false)
        assertEquals("lost_transient",gate.wireState())
        assertFalse(gate.acceptsAudio())
        gate.gain()
        assertEquals(FocusGate.State.FRESH_START,gate.state())
        assertFalse(gate.acceptsAudio())
        gate.gain()
        assertFalse(gate.acceptsAudio())
        assertTrue(FocusGate().apply { gain() }.acceptsAudio())
    }
    @Test fun duckAndPermanentLossAreSafe() {
        val gate=FocusGate()
        gate.gain()
        gate.transientLoss(true)
        assertEquals("ducked",gate.wireState())
        gate.permanentLoss()
        gate.transientLoss(false)
        gate.gain()
        assertEquals("lost",gate.wireState())
        assertFalse(gate.acceptsAudio())
    }
    @Test fun lossBeforeInitialGrantCannotBeOverwritten() {
        val gate=FocusGate()
        gate.transientLoss(false)
        gate.gain()
        assertFalse(gate.acceptsAudio())
    }
}
