package io.github.ekkus93.wavelink.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.HexFormat
import org.junit.Assert.*
import org.junit.Test

class SharedFixtureTest {
    @Test fun pinnedIntegrationVectors() {
        val lines = javaClass.getResourceAsStream("/wavelink-v1-fixtures.tsv")!!
            .bufferedReader().use { it.readLines() }
        assertTrue(lines.first().contains("3dab5a116bb6cd8a22185ce0fd20229e5ea10ac9"))
        val vectors = lines.filterNot { it.startsWith("#") || it.isBlank() }
        assertEquals(15, vectors.size)
        for (line in vectors) {
            val (name, type, seq, stream, timestamp) = line.split('\t')
            val fields = line.split('\t')
            val payload = HexFormat.of().parseHex(fields[5])
            val wire = HexFormat.of().parseHex(fields[6])
            val input = ByteArrayInputStream(wire)
            val frame = FrameCodec.read(input)!!
            assertEquals(name, type.toInt(), frame.header.type.wire)
            assertEquals(name, seq.toLong(), frame.header.sequence)
            assertEquals(name, stream.toLong(), frame.header.streamId)
            assertEquals(name, timestamp.toULong(), frame.header.timestamp)
            assertArrayEquals(name, payload, frame.payload)
            assertNull(FrameCodec.read(input))
            val encoded = ByteArrayOutputStream()
            FrameCodec.write(encoded, frame)
            assertArrayEquals(name, wire, encoded.toByteArray())
            if (frame.header.type != MessageType.AUDIO) {
                val obj = ControlJson.decode(frame.payload)
                when (frame.header.type) {
                    MessageType.HELLO -> ControlSchemas.hello(obj)
                    MessageType.SELECT -> assertEquals(128000, ControlSchemas.select(obj).bitrateBps)
                    MessageType.PING, MessageType.PONG -> ControlSchemas.pingToken(obj)
                    else -> Unit // Full schemas remain open.
                }
            }
        }
    }
}
