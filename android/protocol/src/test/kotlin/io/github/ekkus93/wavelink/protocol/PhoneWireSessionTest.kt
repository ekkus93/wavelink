package io.github.ekkus93.wavelink.protocol

import java.net.ProtocolException
import org.junit.Assert.*
import org.junit.Test

class PhoneWireSessionTest {
    private class Engine : SpeakerEngine {
        var prepared = false
        var packets = 0
        var flushed = 0
        override fun prepare(config: ControlSchemas.Select, epoch: Long): Boolean {
            prepared = true
            return true
        }
        override fun offer(epoch: Long, packet: ByteArray, advance: MediaAdvance) {
            check(prepared); packets++
        }
        override fun flush() { prepared = false; flushed++ }
        override fun stats() = PlaybackStats(focusState = "focused")
    }
    private class Fixture {
        val engine = Engine()
        val outgoing = mutableListOf<Frame>()
        var now = 0L
        var seq = 0L
        val wire = PhoneWireSession(engine, { outgoing.add(it) }, {}, {}, { now })
        init { wire.begin("WaveLink", "0123456789abcdef0123456789abcdef") }
        fun control(type: MessageType, json: String) {
            val bytes = json.toByteArray()
            wire.onFrame(Frame(FrameHeader(type, bytes.size, 0, seq++, 0uL), bytes))
        }
        fun hello() = control(MessageType.HELLO, """{"role":"host","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"0123456789abcdef0123456789abcdef","name":"Linux"}""")
        fun auth() {
            hello(); wire.localDecision(true)
            control(MessageType.AUTH_STATUS, """{"status":"approved"}""")
        }
        fun select() = control(MessageType.SELECT, """{"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":128000,"frame_ms":20,"buffer_ms":60}""")
        fun start(epoch: Int) = control(MessageType.START, """{"stream":1,"epoch":$epoch,"seq0":0,"ts0":0}""")
        fun audio() = wire.onFrame(Frame(FrameHeader(MessageType.AUDIO, 1, 1, 0, 0uL), byteArrayOf(1)))
    }

    @Test fun fullHandshakePlaybackStopAndRestart() {
        val f = Fixture()
        f.auth(); f.select(); f.start(1); f.audio()
        assertEquals(1, f.engine.packets)
        val ack = f.outgoing.first { it.header.type == MessageType.SELECT_ACK }
        assertEquals(128000L, ControlJson.decode(ack.payload).integer("bitrate"))
        f.control(MessageType.SET_BITRATE, """{"epoch":1,"bitrate":96000}""")
        f.control(MessageType.STOP, """{"stream":1,"epoch":1,"reason":"reconfigure"}""")
        assertFalse(f.engine.prepared)
        assertEquals(MessageType.STOP_ACK, f.outgoing.last().header.type)
        f.start(2); f.audio()
        assertEquals(2, f.engine.packets)
        f.now = 1000; f.wire.tick()
        assertEquals(MessageType.STATS, f.outgoing.last().header.type)
        f.now = 2000; f.wire.tick()
        val ping = f.outgoing.last { it.header.type == MessageType.PING }
        f.control(MessageType.PONG, ping.payload.toString(Charsets.UTF_8))
        f.wire.close(); assertFalse(f.engine.prepared)
        assertEquals(f.outgoing.indices.map { it.toLong() }, f.outgoing.map { it.header.sequence })
    }

    @Test fun rejectsUnauthorizedAudioAndHelloTimeout() {
        val f = Fixture(); f.hello()
        assertThrows(ProtocolException::class.java) { f.audio() }
        val g = Fixture(); g.now = 3000
        assertThrows(ProtocolException::class.java) { g.wire.tick() }
    }

    @Test fun rejectsUnknownEnumsAndWrongControlSequence() {
        val f = Fixture(); f.auth(); f.select(); f.start(1)
        assertThrows(ProtocolException::class.java) {
            f.control(MessageType.STOP, """{"stream":1,"epoch":1,"reason":"invented"}""")
        }
        val g = Fixture(); g.seq = 1
        assertThrows(ProtocolException::class.java) { g.hello() }
    }
}
