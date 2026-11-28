package io.github.ekkus93.wavelink.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.net.ProtocolException
import org.junit.Assert.*
import org.junit.Test

class FrameCodecTest {
    private val hello = FrameHeader(MessageType.HELLO, 2, 0, 0, 0uL)
    private val payload = byteArrayOf(123, 125)

    @Test fun goldenHeader() {
        val expected = "57564c4b01000100000000020000000000000000000000000000000000000000"
        val actual = FrameCodec.encodeHeader(hello).joinToString("") { "%02x".format(it.toInt() and 255) }
        assertEquals(expected, actual)
        assertEquals(hello, FrameCodec.decodeHeader(FrameCodec.encodeHeader(hello)))
    }

    @Test fun unsignedFieldsRoundTrip() {
        val h = FrameHeader(MessageType.AUDIO, 1275, 1, 0xffffffffL, ULong.MAX_VALUE)
        assertEquals(h, FrameCodec.decodeHeader(FrameCodec.encodeHeader(h)))
    }

    @Test fun fragmentedAndCoalescedFrames() {
        val bytes = ByteArrayOutputStream().also {
            repeat(2) { _ -> FrameCodec.write(it, Frame(hello, payload)) }
        }.toByteArray()
        for (chunk in 1..bytes.size) {
            val input = object : ByteArrayInputStream(bytes) {
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, minOf(len, chunk))
            }
            repeat(2) {
                val frame = FrameCodec.read(input)!!
                assertEquals(hello, frame.header)
                assertArrayEquals(payload, frame.payload)
            }
            assertNull(FrameCodec.read(input))
        }
    }

    @Test fun allTruncationsFail() {
        val full = FrameCodec.encodeHeader(hello) + payload
        for (n in 1 until full.size) {
            assertThrows(EOFException::class.java) { FrameCodec.read(ByteArrayInputStream(full.copyOf(n))) }
        }
    }

    @Test fun rejectsMalformedHeaderBeforeReadingPayload() {
        for (offset in listOf(0, 4, 5, 6, 7, 8, 12, 20, 28)) {
            val bytes = FrameCodec.encodeHeader(hello)
            bytes[offset] = 0x7f
            assertThrows(ProtocolException::class.java) { FrameCodec.read(ByteArrayInputStream(bytes)) }
        }
    }

    @Test fun rejectsInvalidLengthsAndStreams() {
        for (length in listOf(0, -1, 4097, Int.MAX_VALUE)) {
            assertThrows(ProtocolException::class.java) { FrameCodec.encodeHeader(hello.copy(payloadLength = length)) }
        }
        assertThrows(ProtocolException::class.java) {
            FrameCodec.encodeHeader(FrameHeader(MessageType.AUDIO, 1276, 1, 0, 0uL))
        }
        assertThrows(ProtocolException::class.java) {
            FrameCodec.encodeHeader(FrameHeader(MessageType.AUDIO, 5, 2, 0, 0uL))
        }
        assertThrows(ProtocolException::class.java) {
            FrameCodec.write(ByteArrayOutputStream(), Frame(hello, byteArrayOf(1)))
        }
    }
}
