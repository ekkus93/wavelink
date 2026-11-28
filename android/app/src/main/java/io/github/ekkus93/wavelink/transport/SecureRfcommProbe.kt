package io.github.ekkus93.wavelink.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

data class ProbeStatus(val active: Boolean, val message: String)

/**
 * Foreground-only feasibility probe, not the production service.
 * Opens only Android's secure RFCOMM listener. All accepted sockets are closed
 * without reading or writing application data: a bond alone is not app approval.
 */
class SecureRfcommProbe(context: Context, private val onStatus: (ProbeStatus) -> Unit) : AutoCloseable {
    private val app = context.applicationContext
    private val lock = Any()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0L
    private var active = false
    private var disposed = false
    private var server: BluetoothServerSocket? = null

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("9f6b53ce-22bf-4cf9-9c3f-7a2fb4c845e1")
        private const val SERVICE_NAME = "WaveLink"
    }

    private fun hasConnectPermission() =
        app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun start() {
        val token = synchronized(lock) {
            if (disposed || active) return
            active = true
            ++generation
        }
        publish(token, true, "Opening secure RFCOMM listener…")
        try {
            worker.execute { listen(token) }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            finish(token, "Listener unavailable")
        }
    }

    private fun current(token: Long) = synchronized(lock) {
        !disposed && active && token == generation
    }

    @SuppressLint("MissingPermission") // Entry check; permission revocation is handled as a failure.
    private fun listen(token: Long) {
        var local: BluetoothServerSocket? = null
        var result = "Listener stopped"
        try {
            if (!current(token)) return
            if (!hasConnectPermission()) {
                result = "Nearby Devices permission is required"
                return
            }
            val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
            if (adapter == null) {
                result = "No Bluetooth adapter"
                return
            }
            if (!adapter.isEnabled) {
                result = "Bluetooth is off — open Bluetooth settings"
                return
            }
            val opened = adapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
            local = opened
            synchronized(lock) {
                if (!active || generation != token || disposed) return
                server = opened
            }
            publish(token, true, "Listening securely · probe only")
            while (current(token)) {
                opened.accept().use { socket ->
                    if (!current(token)) return
                    val bonded = socket.remoteDevice.bondState == android.bluetooth.BluetoothDevice.BOND_BONDED
                    publish(token, true, if (bonded)
                        "Bonded peer reached listener; closed pending verified app authorization"
                    else "Unbonded peer rejected")
                    // No audio, credentials, handshake or raw address logging.
                }
            }
        } catch (_: SecurityException) {
            result = "Bluetooth permission denied or revoked"
        } catch (_: IOException) {
            result = "RFCOMM listener closed or unavailable"
        } finally {
            closeQuietly(local)
            finish(token, result)
        }
    }

    private fun publish(token: Long, running: Boolean, message: String) {
        main.post {
            val valid = synchronized(lock) { token == generation && !disposed }
            if (valid) onStatus(ProbeStatus(running, message))
        }
    }

    private fun finish(token: Long, message: String) {
        synchronized(lock) {
            if (token != generation || disposed) return
            server = null
            active = false
        }
        publish(token, false, message)
    }

    fun stop() {
        val (token, socket) = synchronized(lock) {
            if (disposed) return
            active = false
            val old = server
            server = null
            Pair(++generation, old)
        }
        closeQuietly(socket) // Unblocks accept on the worker.
        publish(token, false, "Disconnected")
    }

    override fun close() {
        val socket = synchronized(lock) {
            if (disposed) return
            disposed = true
            active = false
            generation++
            val old = server
            server = null
            old
        }
        closeQuietly(socket)
        worker.shutdownNow()
    }

    private fun closeQuietly(socket: BluetoothServerSocket?) {
        try { socket?.close() } catch (_: IOException) { /* Already closed. */ }
    }
}
