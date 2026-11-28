package io.github.ekkus93.wavelink.protocol

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.ProtocolException
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class MessageType(val wire: Int) {
    HELLO(1), AUTH_STATUS(2), SELECT(3), SELECT_ACK(4), START(5), START_ACK(6),
    AUDIO(7), STOP(8), STOP_ACK(9), PING(10), PONG(11), STATS(12),
    SET_BITRATE(13), BITRATE_ACK(14), ERROR(15), CLOSE(16);
    companion object {
        fun fromWire(value: Int) = entries.firstOrNull { it.wire == value }
            ?: throw ProtocolException("Unknown message type")
    }
}

data class FrameHeader(
    val type: MessageType,
    val payloadLength: Int,
    val streamId: Long,
    val sequence: Long,
    val timestamp: ULong
)

data class Frame(val header: FrameHeader, val payload: ByteArray)

/** Stateless v1.0 binary framing only. Authorization/JSON/stream-state checks are separate. */
object FrameCodec {
    const val HEADER_BYTES = 32
    const val MAX_CONTROL_BYTES = 4096
    const val MAX_AUDIO_BYTES = 1275
    private const val MAGIC = 0x57564c4b
    private const val UINT32_MAX = 0xffffffffL

    fun validate(h: FrameHeader) {
        if (h.sequence !in 0..UINT32_MAX) throw ProtocolException("Sequence out of range")
        if (h.type == MessageType.AUDIO) {
            if (h.streamId != 1L || h.payloadLength !in 1..MAX_AUDIO_BYTES)
                throw ProtocolException("Invalid speaker frame")
        } else {
            if (h.streamId != 0L || h.timestamp != 0uL || h.payloadLength !in 1..MAX_CONTROL_BYTES)
                throw ProtocolException("Invalid control frame")
        }
    }

    fun encodeHeader(h: FrameHeader): ByteArray {
        validate(h)
        return ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
            .putInt(MAGIC).put(1.toByte()).put(0.toByte()).put(h.type.wire.toByte()).put(0.toByte())
            .putInt(h.payloadLength).putInt(h.streamId.toInt()).putInt(h.sequence.toInt())
            .putLong(h.timestamp.toLong()).putInt(0).array()
    }

    fun decodeHeader(bytes: ByteArray): FrameHeader {
        if (bytes.size != HEADER_BYTES) throw ProtocolException("Invalid header size")
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        if (b.int != MAGIC) throw ProtocolException("Invalid magic")
        if (b.get().toInt() != 1 || b.get().toInt() != 0) throw ProtocolException("Unsupported version")
        val type = MessageType.fromWire(b.get().toInt() and 255)
        if (b.get().toInt() != 0) throw ProtocolException("Unsupported flags")
        val h = FrameHeader(type, b.int, b.int.toLong() and UINT32_MAX,
            b.int.toLong() and UINT32_MAX, b.long.toULong())
        if (b.int != 0) throw ProtocolException("Nonzero reserved field")
        validate(h)
        return h
    }

    /** Null means clean EOF before a header. Partial frame EOF is fatal. */
    fun read(input: InputStream): Frame? {
        val first = input.read()
        if (first == -1) return null
        val bytes = ByteArray(HEADER_BYTES)
        bytes[0] = first.toByte()
        readFully(input, bytes, 1)
        val h = decodeHeader(bytes) // Validate before allocating peer-controlled length.
        val payload = ByteArray(h.payloadLength)
        readFully(input, payload, 0)
        return Frame(h, payload)
    }

    /** The caller must serialize writes and close the transport on any partial-write failure. */
    fun write(output: OutputStream, frame: Frame) {
        if (frame.payload.size != frame.header.payloadLength) throw ProtocolException("Payload length mismatch")
        output.write(encodeHeader(frame.header))
        output.write(frame.payload)
    }

    private fun readFully(input: InputStream, bytes: ByteArray, start: Int) {
        var offset = start
        while (offset < bytes.size) {
            val n = input.read(bytes, offset, bytes.size - offset)
            if (n < 0) throw EOFException("Truncated frame")
            if (n == 0) {
                val single = input.read()
                if (single < 0) throw EOFException("Truncated frame")
                bytes[offset++] = single.toByte()
            } else offset += n
        }
    }
}
