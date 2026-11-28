package io.github.ekkus93.wavelink.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.util.concurrent.atomic.AtomicBoolean
import io.github.ekkus93.wavelink.BuildConfig
import io.github.ekkus93.wavelink.MainActivity
import io.github.ekkus93.wavelink.transport.HostStatus
import io.github.ekkus93.wavelink.transport.RfcommHost

class WaveLinkService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var host: RfcommHost? = null
    private var generation = 0L
    private var foreground = false
    private var retiring = false
    private var ownsLease = false
    private var destroyed = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var volume = 1f
    private var muted = false
    private val prefs by lazy { getSharedPreferences("wavelink_audio", MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        volume = prefs.getFloat("volume", 1f).takeIf { it.isFinite() }?.coerceIn(0f,1f) ?: 1f
        muted = prefs.getBoolean("muted", false)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "WaveLink connection", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> {
                if (host != null || retiring) return START_NOT_STICKY
                if (!BuildConfig.DEBUG || !intent.getBooleanExtra(BENCH_CONFIRMED,false)) {
                    BridgeRuntime.update(BridgeState(HostStatus(false,"error","Production peer verification is not implemented")))
                    stopSelf(); return START_NOT_STICKY
                }
                if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                    BridgeRuntime.update(BridgeState(HostStatus(false,"error","Nearby Devices permission required")))
                    stopSelf(); return START_NOT_STICKY
                }
                if (!LISTENER_LEASE.compareAndSet(false,true)) {
                    BridgeRuntime.update(BridgeState(HostStatus(false,"error","Previous listener is still stopping. Retry when it has retired."),volume=volume,muted=muted))
                    stopSelf(); return START_NOT_STICKY
                }
                ownsLease = true
                BridgeRuntime.update(BridgeState(HostStatus(true,"connecting","Starting listener"),volume=volume,muted=muted))
                try {
                    startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
                    foreground = true
                    val token = ++generation
                    host = RfcommHost(this,
                        onStatus = { status -> main.post {
                            if (generation == token && host != null) applyStatus(status)
                        } },
                        onStats = { stats, level -> main.post {
                            if (generation == token && host != null && BridgeRuntime.state.host.stage == "streaming") {
                                BridgeRuntime.update(BridgeRuntime.state.copy(stats=stats,level=level))
                            }
                        } },
                        onConfig = { config -> main.post {
                            if (generation == token && host != null) BridgeRuntime.update(BridgeRuntime.state.copy(config=config))
                        } },
                        onFailure = { error -> main.post {
                            if (generation == token && host != null) BridgeRuntime.update(BridgeRuntime.state.copy(lastError=error))
                        } }, initialVolume=volume, initialMuted=muted).also { it.start() }
                } catch (_: Exception) {
                    stopBridge("Unable to start Bluetooth foreground service",true)
                }
            }
            STOP -> stopBridge("Disconnected")
            APPROVE, DENY -> host?.approve(intent.getLongExtra(APPROVAL_ID,0),intent.action == APPROVE)
            VOLUME -> {
                volume = intent.getFloatExtra(VALUE, volume).takeIf { it.isFinite() }?.coerceIn(0f,1f) ?: volume
                host?.setVolume(volume)
                prefs.edit().putFloat("volume",volume).apply()
                BridgeRuntime.update(BridgeRuntime.state.copy(volume=volume))
                refreshNotification()
            }
            MUTE -> {
                muted = !muted
                host?.setMuted(muted)
                prefs.edit().putBoolean("muted",muted).apply()
                BridgeRuntime.update(BridgeRuntime.state.copy(muted=muted))
                refreshNotification()
            }
            else -> if (host == null) stopSelf()
        }
        if (host == null && !retiring && intent?.action != START) stopSelf()
        return START_NOT_STICKY
    }

    private fun applyStatus(status: HostStatus) {
        BridgeRuntime.update(BridgeRuntime.state.copy(host=status,
            stats=if (status.stage == "streaming") BridgeRuntime.state.stats else null,
            level=if (status.stage == "streaming") BridgeRuntime.state.level else 0f))
        if (!status.active) { stopBridge(status.message,true); return }
        if (status.stage == "streaming") {
            try {
                startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                if (wakeLock?.isHeld != true) {
                    wakeLock = getSystemService(PowerManager::class.java)
                        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"WaveLink:Playback").apply {
                            setReferenceCounted(false)
                            acquire(10 * 60 * 60 * 1000L)
                        }
                }
            } catch (_: Exception) { stopBridge("Unable to maintain foreground playback",true); return }
        } else releaseWakeLock()
        refreshNotification()
    }

    private fun notification(): Notification {
        val s = BridgeRuntime.state
        val open = PendingIntent.getActivity(this,1,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun action(id: Int, command: String, label: String, icon: Int): Notification.Action =
            Notification.Action.Builder(Icon.createWithResource(this,icon),label,
                PendingIntent.getService(this,id,Intent(this,WaveLinkService::class.java).setAction(command),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        return Notification.Builder(this,CHANNEL)
            .setSmallIcon(io.github.ekkus93.wavelink.R.drawable.ic_wavelink_notification)
            .setContentTitle("WaveLink · local test")
            .setContentText(s.host.message)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(action(2,MUTE,if(s.muted) "Unmute" else "Mute",android.R.drawable.ic_media_pause))
            .addAction(action(3,STOP,"Stop",android.R.drawable.ic_menu_close_clear_cancel))
            .build()
    }

    private fun refreshNotification() {
        if (foreground) getSystemService(NotificationManager::class.java).notify(NOTIFICATION,notification())
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun stopBridge(message: String, error: Boolean = false) {
        if (retiring) return
        val token = ++generation
        val previous = host
        host = null
        if (previous == null) {
            releaseLease()
            finishStop(message,error)
            return
        }
        retiring = true
        BridgeRuntime.update(BridgeState(HostStatus(true,"stopping","Stopping audio and Bluetooth…"),volume=volume,muted=muted))
        refreshNotification()
        previous.retire {
            main.post {
                releaseLease()
                retiring = false
                if (!destroyed && generation == token) finishStop(message,error)
            }
        }
    }

    private fun releaseLease() {
        if (ownsLease) {
            ownsLease = false
            LISTENER_LEASE.set(false)
        }
    }

    private fun finishStop(message: String, error: Boolean) {
        releaseWakeLock()
        BridgeRuntime.update(BridgeState(HostStatus(false,if(error) "error" else "disconnected",message),volume=volume,muted=muted))
        if (foreground) { stopForeground(STOP_FOREGROUND_REMOVE); foreground=false }
        stopSelf()
    }

    override fun onDestroy() {
        destroyed = true
        generation++
        val previous = host
        host = null
        if (previous != null) {
            retiring = true
            previous.retire { main.post { releaseLease(); retiring=false } }
        } else if (!retiring) releaseLease()
        releaseWakeLock()
        if (BridgeRuntime.state.host.active) BridgeRuntime.update(BridgeState(volume=volume,muted=muted))
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val START="io.github.ekkus93.wavelink.START"
        const val STOP="io.github.ekkus93.wavelink.STOP"
        const val APPROVE="io.github.ekkus93.wavelink.APPROVE"
        const val DENY="io.github.ekkus93.wavelink.DENY"
        const val VOLUME="io.github.ekkus93.wavelink.VOLUME"
        const val MUTE="io.github.ekkus93.wavelink.MUTE"
        const val BENCH_CONFIRMED="bench_confirmed"
        const val APPROVAL_ID="approval_id"
        const val VALUE="value"
        private val LISTENER_LEASE=AtomicBoolean(false)
        private const val CHANNEL="wavelink_connection"
        private const val NOTIFICATION=5001
    }
}
