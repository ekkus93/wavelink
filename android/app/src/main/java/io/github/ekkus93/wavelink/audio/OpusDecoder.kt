package io.github.ekkus93.wavelink.audio

/**
 * A single 48 kHz stereo decoder. Call close() at every stream teardown.
 * Synchronization prevents use-after-free; the audio worker owns this object.
 * Null input requests exactly one frame of Opus packet loss concealment.
 */
class OpusDecoder : AutoCloseable {
    companion object {
        init { System.loadLibrary("wavelink_opus") }
    }
    private var handle: Long = nativeCreate().also { check(it != 0L) }

    @Synchronized
    fun decode(packet: ByteArray?, frameSamples: Int): ShortArray {
        check(handle != 0L) { "Decoder closed" }
        require(frameSamples == 480 || frameSamples == 960) { "Unsupported frame duration" }
        require(packet == null || packet.size in 1..1275) { "Invalid packet size" }
        return nativeDecode(handle, packet, frameSamples)
    }
    @Synchronized
    fun reset() {
        check(handle != 0L) { "Decoder closed" }
        nativeReset(handle)
    }
    @Synchronized
    override fun close() {
        val old = handle
        handle = 0L
        if (old != 0L) nativeDestroy(old)
    }
    private external fun nativeCreate(): Long
    private external fun nativeDecode(handle: Long, packet: ByteArray?, samples: Int): ShortArray
    private external fun nativeReset(handle: Long)
    private external fun nativeDestroy(handle: Long)
}
