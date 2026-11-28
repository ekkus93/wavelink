package io.github.ekkus93.wavelink.transport

import org.junit.Assert.*
import org.junit.Test

class RetryPolicyTest {
    @Test fun boundedScheduleAndReset() {
        val retry=RetrySchedule()
        assertEquals(listOf(500L,1000L,2000L,4000L,8000L,15000L,15000L),List(7){retry.nextDelayMs()})
        retry.reset()
        assertEquals(500L,retry.nextDelayMs())
    }
    @Test fun cooldownIsPerPeerAndDenialCannotBeEvicted() {
        val p=PeerAdmission(2)
        assertTrue(p.allow("A",0))
        p.closed("A",100,false)
        assertFalse(p.allow("A",599))
        assertTrue(p.allow("A",600))
        assertTrue(p.allow("B",600))
        p.deny("A")
        p.closed("A",700,true)
        assertFalse(p.allow("A",100000))
        assertFalse(p.allow("C",100000))
        assertTrue(p.allow("B",100000))
        assertTrue(PeerAdmission().allow("A",100000))
    }
    @Test fun stableConnectionResetsCooldown() {
        val p=PeerAdmission()
        assertTrue(p.allow("A",0))
        p.closed("A",0,false)
        assertTrue(p.allow("A",500))
        p.closed("A",500,false)
        assertFalse(p.allow("A",1499))
        assertTrue(p.allow("A",1500))
        p.closed("A",32000,true)
        assertFalse(p.allow("A",32499))
        assertTrue(p.allow("A",32500))
    }
}
