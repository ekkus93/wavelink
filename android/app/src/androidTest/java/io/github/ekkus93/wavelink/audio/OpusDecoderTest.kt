package io.github.ekkus93.wavelink.audio

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OpusDecoderTest {
    private fun fixture(): ByteArray {
        val hex = InstrumentationRegistry.getInstrumentation().context.assets
            .open("opus-1.5.2-stereo-20ms.hex").bufferedReader().use { it.readText().trim() }
        return hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    @Test fun actualPinnedOpusPacketAndConcealment() {
        OpusDecoder().use { decoder ->
            val pcm = decoder.decode(fixture(), 960)
            assertEquals(1920, pcm.size)
            assertTrue(pcm.any { it.toInt() != 0 })
            val concealment = decoder.decode(null, 960)
            assertEquals(1920, concealment.size)
            decoder.reset()
            assertArrayEquals(pcm, decoder.decode(fixture(), 960))
        }
    }

    @Test fun rejectsInvalidDurationPacketAndClosedDecoder() {
        val decoder = OpusDecoder()
        try {
            assertThrows(IllegalArgumentException::class.java) { decoder.decode(fixture(), 480) }
            assertThrows(IllegalArgumentException::class.java) { decoder.decode(byteArrayOf(), 960) }
            assertThrows(IllegalArgumentException::class.java) { decoder.decode(ByteArray(1276), 960) }
            assertThrows(IllegalArgumentException::class.java) { decoder.decode(fixture(), 120) }
        } finally { decoder.close() }
        decoder.close()
        assertThrows(IllegalStateException::class.java) { decoder.decode(fixture(), 960) }
    }
}
