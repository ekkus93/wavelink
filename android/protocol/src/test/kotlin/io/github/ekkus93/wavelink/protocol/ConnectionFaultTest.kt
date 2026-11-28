package io.github.ekkus93.wavelink.protocol

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ProtocolException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test

class ConnectionFaultTest {
    private class Engine : SpeakerEngine {
        val flushes = AtomicInteger()
        override fun prepare(config: ControlSchemas.Select, epoch: Long) = true
        override fun offer(epoch: Long, packet: ByteArray, advance: MediaAdvance) {}
        override fun flush() { flushes.incrementAndGet() }
        override fun stats() = PlaybackStats()
    }
    private val nonce = "0123456789abcdef0123456789abcdef"
    private fun hello(): Frame {
        val b = """{"role":"host","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"0123456789abcdef0123456789abcdef","name":"PC"}""".toByteArray()
        return Frame(FrameHeader(MessageType.HELLO,b.size,0,0,0uL),b)
    }

    @Test fun lateHelloIsRejectedBeforeItCanRefreshDeadline() {
        var clock = 0L
        val wire = PhoneWireSession(Engine(), {}, {}, {}, { clock })
        wire.begin("Phone",nonce)
        clock = 3000
        assertThrows(ProtocolException::class.java) { wire.onFrame(hello()) }
    }

    @Test(timeout=5000) fun blockedWriteCancelsTransportAndRetiresEngine() {
        val cancelled = CountDownLatch(1)
        val writing = CountDownLatch(1)
        val engine = Engine()
        val transport = object : DuplexTransport {
            override val input = object : InputStream() {
                override fun read(): Int { cancelled.await(); return -1 }
            }
            override val output = object : OutputStream() {
                override fun write(b: Int) {
                    writing.countDown()
                    if (!cancelled.await(3,TimeUnit.SECONDS)) throw IOException("Watchdog did not close")
                    throw IOException("Closed")
                }
            }
            override fun close() { cancelled.countDown() }
        }
        val conn = PhoneConnection(transport,engine,{},{},{null})
        val failure = AtomicReference<Throwable?>()
        val thread = Thread { try { conn.run("Phone",nonce) } catch(e:Throwable) { failure.set(e) } }
        thread.start()
        try {
            assertTrue(writing.await(1,TimeUnit.SECONDS))
            assertTrue(cancelled.await(2,TimeUnit.SECONDS))
            thread.join(1000)
            assertFalse(thread.isAlive)
            assertTrue(failure.get() is IOException)
            assertTrue(engine.flushes.get() > 0)
            assertThrows(IllegalStateException::class.java) { conn.run("Phone",nonce) }
        } finally { conn.close(); thread.join(500) }
    }

    @Test(timeout=5000) fun externalCancellationUnblocksIdleRead() {
        val cancelled = CountDownLatch(1)
        val writing = CountDownLatch(1)
        val engine = Engine()
        val transport = object : DuplexTransport {
            override val input = object : InputStream() {
                override fun read(): Int { cancelled.await(); return -1 }
            }
            override val output = object : OutputStream() {
                override fun write(b: Int) { writing.countDown() }
            }
            override fun close() { cancelled.countDown() }
        }
        val conn = PhoneConnection(transport,engine,{},{},{null})
        val thread = Thread { try { conn.run("Phone",nonce) } catch(_:IOException) {} }
        thread.start()
        try {
            assertTrue(writing.await(1,TimeUnit.SECONDS))
            conn.close()
            thread.join(1500)
            assertFalse(thread.isAlive)
            assertTrue(engine.flushes.get() > 0)
        } finally { conn.close(); thread.join(500) }
    }
}
