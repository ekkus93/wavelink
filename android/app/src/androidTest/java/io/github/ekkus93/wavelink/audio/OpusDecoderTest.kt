package io.github.ekkus93.wavelink.audio

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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

    @Test fun continuousStereoFixturePreservesFrequencyAndChannelOrder() {
        val packets = InstrumentationRegistry.getInstrumentation().context.assets
            .open("opus-stereo-tones-8.hex").bufferedReader().use { it.readLines() }
        assertEquals(8, packets.size)
        val pcm = ShortArray(8 * 1920)
        OpusDecoder().use { decoder ->
            packets.forEachIndexed { index, hex ->
                val packet = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                assertEquals(240, packet.size)
                val decoded = decoder.decode(packet,960)
                assertEquals(1920, decoded.size)
                decoded.copyInto(pcm,index*1920)
            }
        }
        // Discard three packets to avoid initial codec delay. The next 100 ms
        // contains integer cycles of both tones; use phase-independent power.
        fun power(channel:Int,frequency:Int):Double {
            var real=0.0
            var imag=0.0
            for (i in 0 until 4800) {
                val value=pcm[(2880+i)*2+channel].toDouble()
                val phase=2*PI*frequency*i/48000
                real+=value*cos(phase)
                imag+=value*sin(phase)
            }
            return (real*real+imag*imag)/(4800.0*4800.0)
        }
        val left=power(0,440)
        val right=power(1,660)
        assertTrue("Left tone absent",left>1000000)
        assertTrue("Right tone absent",right>1000000)
        assertTrue("Left channel separation",left>20*power(0,660))
        assertTrue("Right channel separation",right>20*power(1,440))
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
