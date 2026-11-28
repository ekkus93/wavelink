package io.github.ekkus93.wavelink.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.ekkus93.wavelink.protocol.ControlSchemas
import io.github.ekkus93.wavelink.protocol.MediaAdvance
import io.github.ekkus93.wavelink.protocol.PlaybackStats
import io.github.ekkus93.wavelink.protocol.SpeakerEngine
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Session-owner API; one fresh playback worker per epoch owns JNI, AudioTrack and
 * focus request. Nothing blocks the UI. Worker failure is observed by session owner.
 */
class PlaybackWorker(context: Context) : SpeakerEngine {
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    @Volatile private var current: Run? = null
    @Volatile var volume: Float = 1f
        set(value) { if (value.isFinite()) field = value.coerceIn(0f, 1f) }
    @Volatile var muted: Boolean = false
    val level: Float get() = current?.level ?: 0f
    val failure: String? get() = current?.failure

    override fun prepare(config: ControlSchemas.Select, epoch: Long): Boolean {
        flush()
        val run = Run(config, epoch)
        current = run
        run.thread.start()
        val ready = run.ready.await(2200, TimeUnit.MILLISECONDS) && run.prepared && run.failure == null
        if (!ready) flush()
        return ready
    }
    override fun offer(epoch: Long, packet: ByteArray, advance: MediaAdvance) {
        val run = current ?: throw IOException("Audio engine unavailable")
        if (run.epoch != epoch || run.failure != null) throw IOException("Audio epoch unavailable")
        if (run.stopping.get()) throw IOException("Audio engine stopping")
        if (run.focusGate.acceptsAudio()) run.queue.offer(packet, advance)
        else run.queue.discardIncoming()
    }
    override fun stats(): PlaybackStats {
        val r = current ?: return PlaybackStats(muted = muted)
        return r.snapshot.copy(muted = muted, focusState = r.focusGate.wireState())
    }
    fun cancelNow() {
        current?.let { it.stopping.set(true); it.queue.clear(); it.thread.interrupt() }
    }
    override fun flush() {
        val r = current ?: return
        r.stopping.set(true)
        r.queue.clear()
        r.thread.interrupt()
        r.thread.join(1600)
        if (r.thread.isAlive) throw IOException("Audio worker did not retire epoch")
        current = null
    }

    private inner class Run(val config: ControlSchemas.Select, val epoch: Long) {
        // 150 ms maximum encoded queue, with additional platform buffer budget checked below.
        val queue = CompressedPacketQueue(150 / config.frameMs, 200L) { SystemClock.elapsedRealtime() }
        val ready = CountDownLatch(1)
        val stopping = AtomicBoolean(false)
        @Volatile var prepared = false
        @Volatile var failure: String? = null
        @Volatile var snapshot = PlaybackStats()
        @Volatile var level = 0f
        val focusGate = FocusGate()
        val thread = Thread({ run() }, "WaveLink-audio-$epoch")
        private val frameSamples = config.frameMs * 48

        private fun run() {
            var request: AudioFocusRequest? = null
            try {
                val manager = audio ?: throw IOException("Audio manager unavailable")
                val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setWillPauseWhenDucked(true)
                    .setOnAudioFocusChangeListener({ change ->
                        when (change) {
                            AudioManager.AUDIOFOCUS_GAIN -> focusGate.gain()
                            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> focusGate.transientLoss(true)
                            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> focusGate.transientLoss(false)
                            AudioManager.AUDIOFOCUS_LOSS -> focusGate.permanentLoss()
                        }
                    }, Handler(Looper.getMainLooper())).build()
                request = req
                if (manager.requestAudioFocus(req) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                    throw IOException("Audio focus unavailable")
                focusGate.gain()
                OpusDecoder().use { decoder ->
                    AudioTrackSink(frameSamples, config.bufferMs).use { sink ->
                        val maxQueued = ((250 - sink.capacityMs - config.frameMs) / config.frameMs).coerceAtMost(queue.capacity)
                        if (maxQueued < 1) throw IOException("Audio buffer budget unavailable")
                        queue.setLimit(maxQueued)
                        val target = ((config.bufferMs + config.frameMs - 1) / config.frameMs).coerceIn(1, maxQueued)
                        if (!focusGate.acceptsAudio()) throw IOException("Audio focus unavailable")
                        prepared = true
                        ready.countDown()
                        var started = false
                        var startWait = 0L
                        var gain = -1f
                        var lastMute = false
                        var lastRateUpdate = 0L
                        val drift = AdaptiveDriftController()
                        var lastPacketAt = SystemClock.elapsedRealtime()
                        var rateSupported = true
                        var renderedBase = 0L
                        while (!stopping.get()) {
                            when(focusGate.state()) {
                                FocusGate.State.LOST -> throw IOException("Audio focus lost")
                                FocusGate.State.FRESH_START -> throw IOException("Audio focus restored; fresh START required")
                                FocusGate.State.TRANSIENT, FocusGate.State.DUCKED -> {
                                    queue.discardPending()
                                    if (started) {
                                        renderedBase += sink.renderedSamples()
                                        sink.stopAndFlush()
                                        decoder.reset()
                                        drift.reset()
                                        started=false
                                        startWait=0L
                                    }
                                    level=0f
                                    snapshot=PlaybackStats(0,sink.underruns().toLong().coerceAtLeast(0),
                                        queue.dropped,renderedBase,muted,focusGate.wireState(),route(sink.routeType()))
                                    Thread.sleep(10)
                                    continue
                                }
                                else -> Unit
                            }
                            if (!started) {
                                if (queue.size == 0) { startWait = 0; Thread.sleep(5); continue }
                                if (startWait == 0L) startWait = SystemClock.elapsedRealtime()
                                if (queue.size < target && SystemClock.elapsedRealtime() - startWait < 120) {
                                    Thread.sleep(5); continue
                                }
                                sink.start()
                                started = true
                            }
                            if (gain != volume || lastMute != muted) {
                                gain = volume; lastMute = muted
                                sink.setLocalGain(gain, lastMute)
                            }
                            val item = queue.poll(20)
                            if (item != null) {
                                lastPacketAt = SystemClock.elapsedRealtime()
                                if (item.advance.requiresReset) {
                                    renderedBase += sink.renderedSamples()
                                    sink.stopAndFlush(); decoder.reset(); sink.start()
                                    drift.reset()
                                    if (rateSupported) rateSupported = sink.setRatePpm(0)
                                }
                                repeat(item.advance.concealmentFrames) {
                                    if (!stopping.get()) sink.writeFrame(decoder.decode(null, frameSamples)) {
                                        stopping.get() || !focusGate.acceptsAudio()
                                    }
                                }
                                val pcm = decoder.decode(item.bytes, frameSamples)
                                if (!sink.writeFrame(pcm) { stopping.get() || !focusGate.acceptsAudio() }) continue
                                level = if (muted) 0f else (sqrt(pcm.fold(0.0) { sum, v ->
                                    val sample = v / 32768.0
                                    sum + sample * sample
                                } / pcm.size).toFloat() * volume).coerceIn(0f, 1f)
                            } else {
                                level = 0f
                                if (SystemClock.elapsedRealtime() - lastPacketAt >= 250L && sink.queuedMs() == 0) {
                                    renderedBase += sink.renderedSamples()
                                    sink.stopAndFlush()
                                    decoder.reset()
                                    drift.reset()
                                    if (rateSupported) rateSupported = sink.setRatePpm(0)
                                    started = false
                                    startWait = 0L
                                }
                            }
                            val now = SystemClock.elapsedRealtime()
                            val buffer = queue.size * config.frameMs + sink.queuedMs()
                            if (buffer > 250) throw IOException("Audio buffer budget exceeded")
                            if (started && rateSupported && now - lastRateUpdate >= 1000) {
                                val ppm = drift.update(buffer.toDouble(), config.bufferMs)
                                rateSupported = try { sink.setRatePpm(ppm) } catch (_: Exception) { false }
                                lastRateUpdate = now
                            }
                            snapshot = PlaybackStats(buffer, sink.underruns().toLong().coerceAtLeast(0),
                                queue.dropped, renderedBase + sink.renderedSamples(), muted, focusGate.wireState(), route(sink.routeType()))
                        }
                    }
                }
            } catch (_: InterruptedException) {
                if (!stopping.get()) failure = "Audio worker interrupted"
                Thread.currentThread().interrupt()
            } catch (e: Exception) {
                if (!stopping.get()) failure = when(focusGate.state()) {
                    FocusGate.State.LOST -> "Audio focus lost"
                    FocusGate.State.FRESH_START -> "Audio focus restored; fresh START required"
                    else -> "Playback unavailable"
                }
            } catch (_: LinkageError) {
                failure = "Native decoder unavailable"
            } finally {
                level = 0f
                queue.clear()
                request?.let { audio?.abandonAudioFocusRequest(it) }
                ready.countDown()
            }
        }
    }

    private fun route(type: Int?): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "speaker"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired_headphones"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "bluetooth"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "usb"
        null -> "unknown"
        else -> "other"
    }
}
