package io.github.ekkus93.wavelink.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import io.github.ekkus93.wavelink.audio.PlaybackWorker
import io.github.ekkus93.wavelink.protocol.ControlSchemas
import io.github.ekkus93.wavelink.protocol.DuplexTransport
import io.github.ekkus93.wavelink.protocol.PhoneConnection
import io.github.ekkus93.wavelink.protocol.PlaybackStats
import io.github.ekkus93.wavelink.protocol.ReceiverState
import java.io.Closeable
import java.io.IOException
import java.security.SecureRandom
import java.net.ProtocolException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import io.github.ekkus93.wavelink.security.ApprovalGate

data class HostStatus(
    val active: Boolean,
    val stage: String,
    val message: String,
    val peerName: String = "",
    val peerSuffix: String = "",
    val approvalId: Long? = null
)

/**
 * Local engineering bench listener. Debug only, explicitly enabled by service.
 * Secure socket + OS bond + local approval for EVERY session; never persist
 * bench approval as production trust. MITM-protected first-use proof remains open.
 */
internal class RfcommHost(
    context: Context,
    private val onStatus: (HostStatus) -> Unit,
    private val onStats: (PlaybackStats?, Float) -> Unit,
    private val onConfig: (ControlSchemas.Select?) -> Unit,
    private val onFailure: (String) -> Unit,
    initialVolume: Float,
    initialMuted: Boolean
) {
    private val app = context.applicationContext
    private val lock = Any()
    private val stopped = AtomicBoolean(false)
    private val random = SecureRandom()
    private val approval = ApprovalGate()
    private val stopSignal = CountDownLatch(1)
    private val admission = PeerAdmission()
    private val engine = PlaybackWorker(app).apply { volume = initialVolume; muted = initialMuted }
    private var listener: BluetoothServerSocket? = null
    private var socket: BluetoothSocket? = null
    private var connection: PhoneConnection? = null
    private val worker = Thread({ listen() }, "WaveLink-rfcomm")

    fun start() = worker.start()
    fun setVolume(value: Float) { engine.volume = value }
    fun setMuted(value: Boolean) { engine.muted = value }
    fun approve(id: Long, approved: Boolean) {
        if (id > 0 && !stopped.get()) approval.decide(id, approved)
    }

    private fun hasPermission() = app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun listen() {
        var terminal = "Listener stopped"
        val retry = RetrySchedule()
        try {
            while (!stopped.get()) {
                if (!hasPermission()) throw SecurityException("Nearby Devices permission missing")
                val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
                if (adapter == null) {
                    terminal = "No Bluetooth adapter"
                    break
                }
                if (!adapter.isEnabled) {
                    onStatus(HostStatus(true,"waiting_radio","Bluetooth is off · waiting for you to enable it"))
                    retry.reset()
                    stopSignal.await(1000, TimeUnit.MILLISECONDS)
                    continue
                }
                var local: BluetoothServerSocket? = null
                try {
                    val server = adapter.listenUsingRfcommWithServiceRecord("WaveLink", SecureRfcommProbe.SERVICE_UUID)
                    local = server
                    synchronized(lock) {
                        if (stopped.get()) return
                        listener = server
                    }
                    onStatus(HostStatus(true,"listening","Waiting for a paired computer"))
                    while (!stopped.get()) {
                        val incoming = server.accept()
                        retry.reset()
                        synchronized(lock) {
                            if (stopped.get()) {
                                closeQuietly(incoming)
                                return
                            }
                            socket = incoming
                        }
                        var admittedAddress: String? = null
                        val connectedAt = SystemClock.elapsedRealtime()
                        try {
                            if (!hasPermission() || incoming.remoteDevice.bondState != BluetoothDevice.BOND_BONDED) {
                                onFailure("Unpaired computer rejected")
                                continue
                            }
                            val address = incoming.remoteDevice.address
                            if (!admission.allow(address, connectedAt)) {
                                onFailure("Peer reconnect declined or cooling down")
                                continue
                            }
                            admittedAddress = address
                            runPeer(incoming)
                        } catch (_: SecurityException) {
                            if (!stopped.get()) onFailure("Peer permission revoked")
                        } catch (e: ProtocolException) {
                            if (!stopped.get()) onFailure("Protocol rejected: " + (e.message ?: "invalid message").take(100))
                        } catch (e: Exception) {
                            if (!stopped.get()) onFailure(when(e.message) {
                                "Audio focus lost", "Audio focus restored; fresh START required", "Playback unavailable", "Native decoder unavailable" -> e.message!!
                                else -> "Transport closed or playback failed"
                            })
                        } finally {
                            approval.clear()
                            synchronized(lock) { connection = null; socket = null }
                            closeQuietly(incoming)
                            onStats(null, 0f)
                            onConfig(null)
                            admittedAddress?.let { address ->
                                val now = SystemClock.elapsedRealtime()
                                admission.closed(address, now, now-connectedAt >= 30000L)
                            }
                            // Bound rapid rejected-connection loops without blocking UI.
                            if (!stopped.get()) {
                                onStatus(HostStatus(true,"listening","Waiting for a paired computer"))
                                stopSignal.await(150,TimeUnit.MILLISECONDS)
                            }
                        }
                    }
                } catch (_: IOException) {
                    if (stopped.get()) return
                    if (!hasPermission()) throw SecurityException("Nearby Devices permission missing")
                    closeQuietly(local)
                    local = null
                    synchronized(lock) { listener = null }
                    val delay = retry.nextDelayMs()
                    onStatus(HostStatus(true,"reconnecting","Bluetooth listener unavailable · retrying"))
                    stopSignal.await(delay, TimeUnit.MILLISECONDS)
                } finally {
                    closeQuietly(local)
                    synchronized(lock) { listener = null }
                }
            }
        } catch (_: SecurityException) {
            terminal = "Nearby Devices permission missing or revoked"
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            terminal = "Listener interrupted"
        } catch (_: RuntimeException) {
            terminal = "Bluetooth listener unavailable"
        } finally {
            if (!stopped.get()) onStatus(HostStatus(false,"error",terminal))
        }
    }

    @SuppressLint("MissingPermission")
    private fun runPeer(peer: BluetoothSocket) {
        val device = peer.remoteDevice
        val name = device.name?.filter { !it.isISOControl() }?.take(64)?.ifBlank { "Paired computer" } ?: "Paired computer"
        val suffix = device.address.takeLast(5)
        val id = (random.nextLong() and Long.MAX_VALUE).coerceAtLeast(1L)
        var announced = false
        var lastBondCheck = 0L
        var bonded = true
        val transport = object : DuplexTransport {
            override val input get() = peer.inputStream
            override val output get() = peer.outputStream
            override fun close() = peer.close()
        }
        val conn = PhoneConnection(transport, engine,
            onHost = {
                announced = true
                approval.open(id)
                onStatus(HostStatus(true,"approval","Confirm this computer for this test session",name,suffix,id))
            },
            onState = { state ->
                val stage = when (state) {
                    ReceiverState.AWAIT_HELLO -> "connecting"
                    ReceiverState.AUTHORIZING -> "approval"
                    ReceiverState.READY, ReceiverState.SELECTED -> "connected"
                    ReceiverState.STARTING, ReceiverState.START_ACK_PENDING -> "preparing"
                    ReceiverState.STREAMING -> "streaming"
                    ReceiverState.STOPPING, ReceiverState.STOP_ACK_PENDING -> "stopping"
                    ReceiverState.CLOSED -> "listening"
                }
                if (state != ReceiverState.AUTHORIZING || !announced || approval.pending() == null) {
                    val msg = when (stage) {
                        "connecting" -> "Negotiating WaveLink"
                        "approval" -> "Waiting for computer approval"
                        "connected" -> "Connected · Ready for sound"
                        "preparing" -> "Preparing audio"
                        "streaming" -> "Streaming audio"
                        "stopping" -> "Flushing audio"
                        else -> "Connection closed"
                    }
                    onStatus(HostStatus(true,stage,msg,name,suffix))
                }
            },
            localDecision = { approval.consume()?.also { if (!it) admission.deny(device.address) } },
            stillAllowed = {
                val now = SystemClock.elapsedRealtime()
                if (now - lastBondCheck >= 1000 || lastBondCheck == 0L) {
                    bonded = hasPermission() && device.bondState == BluetoothDevice.BOND_BONDED
                    lastBondCheck = now
                }
                !stopped.get() && bonded
            },
            engineFailure = { engine.failure },
            onStats = { onStats(it, engine.level) },
            onConfig = onConfig
        )
        synchronized(lock) {
            if (stopped.get()) { conn.close(); return }
            connection = conn
        }
        val nonce = ByteArray(16).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        conn.run("WaveLink", nonce)
    }

    /** Never block the Android main thread on a platform socket or audio release. */
    fun retire(onRetired: () -> Unit) {
        if (!stopped.compareAndSet(false,true)) return
        approval.clear()
        stopSignal.countDown()
        engine.cancelNow()
        Thread({
            val resources = synchronized(lock) { Triple(connection, socket, listener) }
            closeQuietly(resources.first)
            closeQuietly(resources.second)
            closeQuietly(resources.third)
            // No new listener may acquire the process lease until BOTH owners retire.
            worker.join()
            while (true) {
                try { engine.flush(); break }
                catch (_: IOException) { Thread.sleep(100) }
            }
            onRetired()
        }, "WaveLink-retire").start()
    }
    private fun closeQuietly(c: Closeable?) {
        try { c?.close() } catch (_: IOException) { /* already closed */ }
    }
}
