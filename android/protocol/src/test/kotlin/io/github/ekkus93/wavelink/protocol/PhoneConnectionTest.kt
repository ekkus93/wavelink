package io.github.ekkus93.wavelink.protocol

import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test

class PhoneConnectionTest {
    private class Engine : SpeakerEngine {
        val played = CountDownLatch(1)
        val flushed = AtomicInteger()
        override fun prepare(config: ControlSchemas.Select, epoch: Long) = true
        override fun offer(epoch: Long, packet: ByteArray, advance: MediaAdvance) { played.countDown() }
        override fun flush() { flushed.incrementAndGet() }
        override fun stats() = PlaybackStats()
    }

    @Test(timeout = 10000)
    fun actualDuplexFrameTransportHandshakeAndStop() {
        val phoneIn = PipedInputStream(8192)
        val hostOut = PipedOutputStream(phoneIn)
        val hostIn = PipedInputStream(8192)
        val phoneOut = PipedOutputStream(hostIn)
        val transport = object : DuplexTransport {
            override val input = phoneIn
            override val output = phoneOut
            override fun close() { phoneIn.close(); phoneOut.close() }
        }
        val engine = Engine()
        val error = AtomicReference<Throwable?>()
        val decision = AtomicReference<Boolean?>(null)
        val connection = PhoneConnection(transport, engine, { decision.set(true) }, {}, { decision.get() })
        val thread = Thread {
            try { connection.run("WaveLink", "0123456789abcdef0123456789abcdef") }
            catch (e: Throwable) { error.set(e) }
        }
        var seq = 0L
        fun send(type: MessageType, json: String) {
            val b = json.toByteArray()
            FrameCodec.write(hostOut, Frame(FrameHeader(type, b.size, 0, seq++, 0uL), b))
            hostOut.flush()
        }
        fun receive(type: MessageType): Frame {
            val f = FrameCodec.read(hostIn)!!
            assertEquals(type, f.header.type)
            return f
        }
        thread.start()
        try {
            receive(MessageType.HELLO)
            send(MessageType.HELLO, """{"role":"host","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"0123456789abcdef0123456789abcdef","name":"Test PC"}""")
            receive(MessageType.AUTH_STATUS)
            send(MessageType.AUTH_STATUS, """{"status":"approved"}""")
            assertEquals("approved", ControlJson.decode(receive(MessageType.AUTH_STATUS).payload).string("status"))
            send(MessageType.SELECT, """{"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":128000,"frame_ms":20,"buffer_ms":60}""")
            receive(MessageType.SELECT_ACK)
            send(MessageType.START, """{"stream":1,"epoch":1,"seq0":0,"ts0":0}""")
            receive(MessageType.START_ACK)
            FrameCodec.write(hostOut, Frame(FrameHeader(MessageType.AUDIO,1,1,0,0uL),byteArrayOf(7)))
            hostOut.flush()
            assertTrue(engine.played.await(1, TimeUnit.SECONDS))
            send(MessageType.STOP, """{"stream":1,"epoch":1,"reason":"user_stop"}""")
            receive(MessageType.STOP_ACK)
            assertTrue(engine.flushed.get() > 0)
            send(MessageType.CLOSE, """{"reason":"user_disconnect"}""")
            thread.join(2000)
            assertFalse(thread.isAlive)
            assertNull(error.get())
        } finally {
            connection.close()
            hostOut.close(); hostIn.close()
            thread.interrupt(); thread.join(500)
        }
    }
}
