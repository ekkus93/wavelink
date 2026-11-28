package io.github.ekkus93.wavelink.protocol

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ProtocolException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Closing the transport must unblock both read and write, including when called by the watchdog. */
interface DuplexTransport : Closeable {
    val input: InputStream
    val output: OutputStream
}

/**
 * Owns the full receiver wire session on the calling worker. The reader is separate
 * so deadlines and local commands continue while an RFCOMM read blocks. No socket
 * dependency in this class; integration tests use the identical path.
 */
class PhoneConnection(
    private val transport: DuplexTransport,
    private val engine: SpeakerEngine,
    private val onHost: (ControlSchemas.Hello) -> Unit,
    private val onState: (ReceiverState) -> Unit,
    private val localDecision: () -> Boolean?,
    private val stillAllowed: () -> Boolean = { true },
    private val engineFailure: () -> String? = { null },
    private val onStats: (PlaybackStats) -> Unit = {},
    private val onConfig: (ControlSchemas.Select?) -> Unit = {},
    private val now: () -> Long = { System.nanoTime() / 1000000L }
) : Closeable {
    private data class Received(val frame: Frame, val arrived: Long)
    private val incoming = ArrayBlockingQueue<Received>(8)
    private val closed = AtomicBoolean(false)
    private val readFailure = AtomicReference<Exception?>()
    private val writerWatchdog = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "WaveLink-write-watchdog").apply { isDaemon = true }
    }

    fun run(name: String, nonce: String) {
        val reader = Thread({ readLoop() }, "WaveLink-wire-reader").apply { isDaemon = true }
        val session = PhoneWireSession(engine, ::write, onHost, onState, now)
        var approved = false
        var lastReport = now()
        var lastConfig: ControlSchemas.Select? = null
        try {
            reader.start()
            session.begin(name, nonce)
            while (!closed.get() && session.state != ReceiverState.CLOSED) {
                if (!stillAllowed()) throw IOException("Local connection permission revoked")
                engineFailure()?.let { throw IOException(it) }
                if (!approved && session.state == ReceiverState.AUTHORIZING) {
                    localDecision()?.let { decision ->
                        approved = true
                        session.localDecision(decision)
                    }
                }
                if (session.state == ReceiverState.CLOSED) break
                val received = incoming.poll(30, TimeUnit.MILLISECONDS)
                if (received != null) {
                    if (received.frame.header.type == MessageType.AUDIO && now() - received.arrived >= 150)
                        throw ProtocolException("Receiver transport backlog")
                    session.onFrame(received.frame)
                } else {
                    readFailure.get()?.let { throw it }
                }
                session.tick()
                if (session.config != lastConfig) {
                    lastConfig = session.config
                    onConfig(lastConfig)
                }
                if (now() - lastReport >= 200) {
                    onStats(engine.stats().copy(roundTripMs = session.roundTripMs))
                    lastReport = now()
                }
            }
            readFailure.get()?.let { if (!closed.get() && session.state != ReceiverState.CLOSED) throw it }
        } finally {
            close()
            reader.interrupt()
            // Cleanup must happen even after malformed input, denied authorization, or IO failure.
            // Never acknowledge a STOP when engine.flush() itself fails.
            session.close()
            reader.join(300)
        }
    }

    private fun readLoop() {
        try {
            while (!closed.get()) {
                val frame = FrameCodec.read(transport.input) ?: throw IOException("Peer disconnected")
                if (!incoming.offer(Received(frame, now()), 100, TimeUnit.MILLISECONDS))
                    throw IOException("Receiver transport queue exhausted")
            }
        } catch (e: Exception) {
            if (!closed.get()) readFailure.compareAndSet(null, e)
            // Closing immediately on queue overflow prevents old reliable bytes being replayed.
            if (e.message == "Receiver transport queue exhausted") close()
        }
    }

    private fun write(frame: Frame) {
        if (closed.get()) throw IOException("Transport closed")
        val timeout = writerWatchdog.schedule({ close() }, 500, TimeUnit.MILLISECONDS)
        try {
            FrameCodec.write(transport.output, frame)
            transport.output.flush()
            if (closed.get()) throw IOException("Write cancelled")
        } finally {
            timeout.cancel(false)
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try { transport.close() } catch (_: IOException) { /* already closed */ }
        writerWatchdog.shutdownNow()
        incoming.clear()
    }
}
