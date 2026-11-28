package io.github.ekkus93.wavelink.audio

import io.github.ekkus93.wavelink.protocol.MediaAdvance
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Bounded encoded handoff. Every local gap resets decoder state at the next packet. */
internal class CompressedPacketQueue(
    val capacity: Int,
    private val maxAgeMs: Long,
    private val now: () -> Long
) {
    data class Packet(val bytes: ByteArray, val advance: MediaAdvance, val arrivedMs: Long)
    private val lock = ReentrantLock()
    private val available = lock.newCondition()
    private val packets = ArrayDeque<Packet>()
    private var limit = 1
    private var lost = 0L
    private var resetNext = false
    init { require(capacity > 0 && maxAgeMs > 0) }
    val size: Int get() = lock.withLock { evictExpired(); packets.size }
    val dropped: Long get() = lock.withLock { lost }

    fun setLimit(value: Int) = lock.withLock {
        require(value in 1..capacity)
        limit = value
        if (packets.size > limit) discardBacklog()
    }

    fun offer(bytes: ByteArray, advance: MediaAdvance) = lock.withLock {
        require(bytes.size in 1..1275)
        evictExpired()
        if (packets.size >= limit) discardBacklog()
        packets.addLast(Packet(bytes.copyOf(), advance, now()))
        available.signal()
    }

    /** Timeout is real elapsed wait; age uses the separately injectable monotonic clock. */
    fun poll(timeoutMs: Long): Packet? = lock.withLock {
        require(timeoutMs >= 0)
        var remaining = TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        evictExpired()
        while (packets.isEmpty() && remaining > 0) {
            remaining = available.awaitNanos(remaining)
            evictExpired()
        }
        val item = packets.pollFirst() ?: return@withLock null
        if (resetNext) {
            resetNext = false
            item.copy(advance = MediaAdvance(0,0,true))
        } else item
    }

    fun discardIncoming() = lock.withLock { lost++ }
    fun discardPending() = lock.withLock { discardBacklog() }

    fun clear() = lock.withLock {
        packets.clear()
        resetNext = false
        available.signalAll()
    }

    private fun discardBacklog() {
        lost += packets.size.toLong()
        packets.clear()
        resetNext = true
    }
    private fun evictExpired() {
        val time = now()
        while (packets.isNotEmpty() && time - packets.first.arrivedMs >= maxAgeMs) {
            packets.removeFirst()
            lost++
            resetNext = true
        }
    }
}
