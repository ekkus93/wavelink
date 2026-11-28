package io.github.ekkus93.wavelink.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PeerStorageTest {
    @Test fun privateAtomicFilePersistsAcrossInstancesAndRejectsCorruption() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val dir=File(context.noBackupFilesDir,"test-peer-"+UUID.randomUUID()).apply { check(mkdir()) }
        val file=File(dir,"peers.bin")
        val identity=VerifiedPeerIdentity("AA:BB:CC:DD:EE:FF","a".repeat(64))
        try {
            assertNull(AndroidPeerStorage(file).read())
            val first=TrustedPeers(AndroidPeerStorage(file))
            first.rememberVerified(identity,"Desktop",true,true)
            val second=TrustedPeers(AndroidPeerStorage(file))
            assertTrue(second.containsVerified(identity,true))
            assertTrue(second.rename(identity,"Updated"))
            assertEquals("Updated",TrustedPeers(AndroidPeerStorage(file)).list().single().label)
            assertTrue(second.forget(identity.address))
            assertTrue(TrustedPeers(AndroidPeerStorage(file)).list().isEmpty())
            file.writeBytes(byteArrayOf(0,1,2,3))
            assertThrows(IOException::class.java){TrustedPeers(AndroidPeerStorage(file))}
            file.writeBytes(ByteArray(TrustedPeers.MAX_BYTES+1))
            assertThrows(IOException::class.java){AndroidPeerStorage(file).read()}
        } finally { dir.deleteRecursively() }
    }
}
