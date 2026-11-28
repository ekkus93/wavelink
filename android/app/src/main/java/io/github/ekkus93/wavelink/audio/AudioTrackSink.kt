package io.github.ekkus93.wavelink.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import java.io.IOException

/**
 * Android PCM sink, exclusively owned by a playback worker. The service must
 * acquire audio focus before start, stop on focus loss, and enforce epoch
 * cancellation. This adapter never changes system media volume or routing.
 */
class AudioTrackSink(private val frameSamples: Int, targetBufferMs: Int) : AutoCloseable {
    private val track: AudioTrack
    private var closed = false
    private var started = false
    private var gain = 1f
    private var muted = false
    private var submitted = 0L
    private var headBase = 0L
    private var lastHead = 0L
    private var headWrap = 0L
    val capacityMs: Int get() = (track.bufferSizeInFrames + 47) / 48

    init {
        require(frameSamples == 480 || frameSamples == 960)
        require(targetBufferMs in 30..150)
        val channelMask = AudioFormat.CHANNEL_OUT_STEREO
        val min = AudioTrack.getMinBufferSize(48000, channelMask, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) throw IOException("Stereo PCM format unavailable")
        val wanted = maxOf(min, targetBufferMs * 48 * 2 * 2)
        if (wanted > 250 * 48 * 2 * 2) throw IOException("Platform audio buffer exceeds latency bound")
        val created = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(48000).setChannelMask(channelMask).build())
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(wanted)
            .build()
        if (created.state != AudioTrack.STATE_INITIALIZED || created.bufferSizeInFrames > 250 * 48) {
            created.release()
            throw IOException("AudioTrack initialization or buffer bound failed")
        }
        track = created
    }

    fun start() {
        check(!closed)
        if (!started) {
            track.play()
            started = true
        }
    }

    /** A partial frame is never retried after cancellation; the owner must flush. */
    fun writeFrame(pcm: ShortArray, cancelled: () -> Boolean): Boolean {
        check(!closed && started)
        require(pcm.size == frameSamples * 2)
        var offset = 0
        var lastProgress = SystemClock.elapsedRealtime()
        while (offset < pcm.size) {
            if (cancelled() || Thread.currentThread().isInterrupted) return false
            val count = track.write(pcm, offset, pcm.size - offset, AudioTrack.WRITE_NON_BLOCKING)
            if (count < 0) throw IOException("AudioTrack write failed: " + count)
            if (count > 0) {
                if (count % 2 != 0 || count > pcm.size - offset) throw IOException("Invalid stereo write count")
                offset += count
                submitted += count / 2
                lastProgress = SystemClock.elapsedRealtime()
            } else {
                if (SystemClock.elapsedRealtime() - lastProgress >= 500)
                    throw IOException("AudioTrack stalled")
                try { Thread.sleep(2) } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
        }
        return true
    }

    fun setLocalGain(value: Float, mute: Boolean) {
        check(!closed)
        require(value.isFinite() && value in 0f..1f)
        gain = value
        muted = mute
        if (track.setVolume(if (muted) 0f else gain) != AudioTrack.SUCCESS)
            throw IOException("AudioTrack volume update failed")
    }

    fun underruns(): Int {
        check(!closed)
        return track.underrunCount
    }

    fun routeType(): Int? {
        check(!closed)
        return track.routedDevice?.type
    }

    fun renderedSamples(): Long {
        val head = track.playbackHeadPosition.toLong() and 0xffffffffL
        if (head < lastHead && lastHead - head > 0x80000000L) headWrap += 0x100000000L
        lastHead = head
        return (headWrap + head - headBase).coerceIn(0L, submitted)
    }

    fun queuedMs(): Int = ((submitted - renderedSamples()).coerceAtLeast(0L) / 48).toInt()

    fun setRatePpm(ppm: Int): Boolean {
        require(ppm in -500..500)
        return track.setPlaybackRate(48000 + (48000L * ppm / 1000000).toInt()) == AudioTrack.SUCCESS
    }

    fun stopAndFlush() {
        check(!closed)
        if (started) {
            track.pause()
            started = false
        }
        track.flush()
        submitted = 0
        lastHead = track.playbackHeadPosition.toLong() and 0xffffffffL
        headBase = lastHead
        headWrap = 0
    }

    override fun close() {
        if (closed) return
        try { stopAndFlush() } finally {
            closed = true
            track.release()
        }
    }
}
