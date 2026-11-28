package io.github.ekkus93.wavelink.audio

import java.util.ArrayDeque

data class PcmFrame(val epoch: Long, val samples: ShortArray, val enqueuedNanos: Long)
data class QueueSnapshot(val frames: Int, val bufferedMs: Int, val dropped: Long)

/**
 * Bounded stereo PCM handoff. Local monotonic clock only; never mix epochs.
 * The consumer owns returned frame data. Caller must not mutate offered PCM
 * (the queue copies it). Large discontinuities require engine flush/restart.
 */
class BoundedPcmQueue(private val frameMs: Int, maxBufferedMs: Int = 200) {
    private val capacity: Int
    private val samplesPerFrame: Int
    private val maxAgeNanos: Long
    private val queue = ArrayDeque<PcmFrame>()
    private var epoch = 0L
    private var dropped = 0L

    init {
        require(frameMs == 10 || frameMs == 20)
        require(maxBufferedMs in frameMs..250)
        capacity = maxBufferedMs / frameMs
        samplesPerFrame = frameMs * 48 * 2
        maxAgeNanos = maxBufferedMs * 1_000_000L
    }

    @Synchronized
    fun reset(newEpoch: Long) {
        require(newEpoch in 1..0xffffffffL && newEpoch > epoch)
        queue.clear()
        epoch = newEpoch
        dropped = 0
    }

    @Synchronized
    fun offer(frameEpoch: Long, pcm: ShortArray, nowNanos: Long): Boolean {
        require(pcm.size == samplesPerFrame)
        if (frameEpoch != epoch || epoch == 0L) return false
        evictExpired(nowNanos)
        while (queue.size >= capacity) {
            queue.removeFirst()
            dropped++
        }
        queue.addLast(PcmFrame(frameEpoch, pcm.copyOf(), nowNanos))
        return true
    }

    @Synchronized
    fun poll(frameEpoch: Long, nowNanos: Long): PcmFrame? {
        if (frameEpoch != epoch || epoch == 0L) return null
        evictExpired(nowNanos)
        return queue.pollFirst()
    }

    @Synchronized
    fun clear(frameEpoch: Long) {
        if (frameEpoch == epoch) queue.clear()
    }

    @Synchronized
    fun snapshot(nowNanos: Long): QueueSnapshot {
        evictExpired(nowNanos)
        return QueueSnapshot(queue.size, queue.size * frameMs, dropped)
    }

    private fun evictExpired(nowNanos: Long) {
        // nanoTime subtraction remains valid across signed wrap for short intervals.
        while (queue.isNotEmpty() && nowNanos - queue.first.enqueuedNanos >= maxAgeNanos) {
            queue.removeFirst()
            dropped++
        }
    }
}
