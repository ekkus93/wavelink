package io.github.ekkus93.wavelink.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PinnedTlsEngineTest {
    @Test fun engineRequiresTls13AndMutualAuthentication() {
        val alias="wavelink-tls-test-"+UUID.randomUUID()
        try {
            val entry=AndroidIdentity(alias).getOrCreate()
            val pin=PeerCertificates.fingerprint(entry.certificate.publicKey)
            val server=PinnedTlsEngine.create(entry,pin,true)
            val client=PinnedTlsEngine.create(entry,pin,false)
            assertFalse(server.useClientMode)
            assertTrue(server.needClientAuth)
            assertTrue(client.useClientMode)
            assertArrayEquals(arrayOf("TLSv1.3"),server.enabledProtocols)
            assertArrayEquals(arrayOf("TLSv1.3"),client.enabledProtocols)
            assertThrows(IllegalStateException::class.java) {
                PinnedTlsEngine.verifiedIdentity(server,"AA:BB:CC:DD:EE:FF",pin)
            }
        } finally { KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) } }
    }
}
