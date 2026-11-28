package io.github.ekkus93.wavelink.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import java.security.Signature
import java.security.cert.X509Certificate
import java.security.cert.CertificateException
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AndroidIdentityTest {
    @Test fun persistentNonExportableIdentityAndPinVerification() {
        val alias="wavelink-test-"+UUID.randomUUID()
        try {
            val first=AndroidIdentity(alias).getOrCreate()
            val second=AndroidIdentity(alias).getOrCreate()
            assertNull(first.privateKey.encoded)
            val cert=first.certificate as X509Certificate
            val pin=PeerCertificates.fingerprint(cert.publicKey)
            assertEquals(pin,PeerCertificates.fingerprint(second.certificate.publicKey))
            PinnedPeerTrustManager(pin).checkClientTrusted(arrayOf(cert),"EC")
            val wrong=if(pin=="a".repeat(64)) "b".repeat(64) else "a".repeat(64)
            assertThrows(CertificateException::class.java){PinnedPeerTrustManager(wrong).checkServerTrusted(arrayOf(cert),"EC")}
            val challenge=ByteArray(32){it.toByte()}
            val signed=Signature.getInstance("SHA256withECDSA").apply{initSign(first.privateKey);update(challenge)}.sign()
            assertTrue(Signature.getInstance("SHA256withECDSA").apply{initVerify(cert.publicKey);update(challenge)}.verify(signed))
        } finally { KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) } }
    }
}
