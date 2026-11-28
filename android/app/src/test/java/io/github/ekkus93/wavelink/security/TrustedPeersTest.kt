package io.github.ekkus93.wavelink.security

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class TrustedPeersTest {
    private class Memory : PeerStorage {
        var bytes: ByteArray? = null
        var fail = false
        override fun read() = bytes?.copyOf()
        override fun replace(bytes: ByteArray) {
            if (fail) throw IOException("write failed")
            this.bytes = bytes.copyOf()
        }
    }
    private val identity = VerifiedPeerIdentity("AA:BB:CC:DD:EE:FF", "a".repeat(64))
    @Test fun persistenceAndRevocation() {
        val storage = Memory()
        val registry = TrustedPeers(storage)
        assertFalse(registry.containsVerified(identity, true))
        registry.rememberVerified(identity, "Desktop", true, true)
        val restored = TrustedPeers(storage)
        assertTrue(restored.containsVerified(identity, true))
        assertFalse(restored.containsVerified(identity, false))
        assertFalse(restored.containsVerified(identity.copy(keySha256 = "b".repeat(64)), true))
        assertTrue(restored.rename(identity,"Work PC"))
        assertEquals("Work PC",TrustedPeers(storage).list().single().label)
        restored.reconcileBonds(emptySet())
        assertTrue(TrustedPeers(storage).list().isEmpty())
    }
    @Test fun requiresConsentBondAndExplicitKeyReplacement() {
        val r = TrustedPeers(Memory())
        assertThrows(IllegalArgumentException::class.java) { r.rememberVerified(identity,"PC",false,true) }
        assertThrows(IllegalArgumentException::class.java) { r.rememberVerified(identity,"PC",true,false) }
        r.rememberVerified(identity,"PC",true,true)
        val changed = identity.copy(keySha256="b".repeat(64))
        assertThrows(IllegalArgumentException::class.java) { r.rememberVerified(changed,"PC",true,true) }
        assertTrue(r.forget(identity.address.lowercase()))
        r.rememberVerified(changed,"PC",true,true)
        assertFalse(r.containsVerified(identity,true))
    }
    @Test fun corruptionAndFailedWriteFailClosed() {
        val storage = Memory()
        val r = TrustedPeers(storage)
        r.rememberVerified(identity,"PC",true,true)
        storage.fail = true
        assertThrows(IOException::class.java) { r.forget(identity.address) }
        assertFalse(r.isHealthy())
        assertFalse(r.containsVerified(identity,true)) // fail closed until explicit recovery
        storage.fail = false
        assertThrows(IOException::class.java) { r.forget(identity.address) }
        assertTrue(TrustedPeers(storage).containsVerified(identity,true)) // last durable record, explicit recovery required
        storage.bytes = byteArrayOf(1,2,3)
        assertThrows(IOException::class.java) { TrustedPeers(storage) }
    }
    @Test fun staleApprovalsCannotCrossSessions() {
        val gate = ApprovalGate()
        gate.open(1)
        assertFalse(gate.decide(2,true))
        assertTrue(gate.decide(1,false))
        assertFalse(gate.decide(1,true))
        assertEquals(false,gate.consume())
        assertNull(gate.consume())
        gate.clear()
        gate.open(2)
        assertFalse(gate.decide(1,true))
        assertTrue(gate.decide(2,true))
        assertEquals(true,gate.consume())
        gate.clear()
        assertNull(gate.pending())
    }
}
