package io.github.ekkus93.wavelink.security

import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.security.cert.CertificateException

class PeerTrustPolicyTest {
    private class Memory:PeerStorage {
        var data:ByteArray?=null
        override fun read()=data?.copyOf()
        override fun replace(bytes:ByteArray){data=bytes.copyOf()}
    }
    @Test fun enrollmentAndReconnectRequireIndependentProof() {
        val registry=TrustedPeers(Memory())
        val policy=PeerTrustPolicy(registry)
        val id=VerifiedPeerIdentity("AA:BB:CC:DD:EE:FF","a".repeat(64))
        assertEquals(TrustDecision.DENIED,policy.evaluate(id,true,false))
        assertEquals(TrustDecision.ENROLLMENT_REQUIRED,policy.evaluate(id,true,true))
        assertThrows(IllegalArgumentException::class.java){policy.enroll(id,"PC",true,true,false,true)}
        assertThrows(IllegalArgumentException::class.java){policy.enroll(id,"PC",true,true,true,false)}
        policy.enroll(id,"PC",true,true,true,true)
        assertEquals(TrustDecision.APPROVED,policy.evaluate(id,true,true))
        assertEquals(TrustDecision.DENIED,policy.evaluate(id,false,true))
        assertEquals(TrustDecision.DENIED,policy.evaluate(id,true,false))
        assertEquals(TrustDecision.KEY_CHANGED,policy.evaluate(id.copy(keySha256="b".repeat(64)),true,true))
        registry.forget(id.address)
        assertEquals(TrustDecision.ENROLLMENT_REQUIRED,policy.evaluate(id,true,true))
    }
    @Test fun fingerprintsAreStableAndCurveIsRestricted() {
        val generator=KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec("secp256r1"))
        val a=generator.generateKeyPair().public
        val b=generator.generateKeyPair().public
        PeerCertificates.validateIdentityKey(a)
        assertEquals(64,PeerCertificates.fingerprint(a).length)
        assertEquals(PeerCertificates.fingerprint(a),PeerCertificates.fingerprint(a))
        assertNotEquals(PeerCertificates.fingerprint(a),PeerCertificates.fingerprint(b))
        generator.initialize(ECGenParameterSpec("secp384r1"))
        assertThrows(CertificateException::class.java){PeerCertificates.validateIdentityKey(generator.generateKeyPair().public)}
        assertThrows(CertificateException::class.java){PinnedPeerTrustManager("a".repeat(64)).checkServerTrusted(emptyArray(),"EC")}
    }
}
