package io.github.ekkus93.wavelink.audio

import org.junit.Assert.*
import org.junit.Test

class BoundedPcmQueueTest {
    private fun pcm(marker: Int) = ShortArray(1920) { marker.toShort() }

    @Test fun capacityAndAgeAreBounded() {
        val q = BoundedPcmQueue(20, 60)
        q.reset(1)
        repeat(5) { q.offer(1, pcm(it), 0) }
        assertEquals(QueueSnapshot(3, 60, 2), q.snapshot(0))
        assertEquals(2.toShort(), q.poll(1, 0)!!.samples.first())
        assertEquals(QueueSnapshot(0, 0, 4), q.snapshot(60_000_000))
    }

    @Test fun epochsAndCopiesPreventStaleAudio() {
        val q = BoundedPcmQueue(20)
        assertFalse(q.offer(1, pcm(1), 0))
        q.reset(1)
        val source = pcm(4)
        assertTrue(q.offer(1, source, 0))
        source.fill(99)
        assertEquals(4.toShort(), q.poll(1, 0)!!.samples.first())
        q.offer(1, pcm(5), 0)
        q.reset(2)
        assertFalse(q.offer(1, pcm(6), 0))
        assertNull(q.poll(1, 0))
        assertNull(q.poll(2, 0))
        assertTrue(q.offer(2, pcm(7), 0))
        q.clear(1)
        assertEquals(7.toShort(), q.poll(2, 0)!!.samples.first())
    }

    @Test fun invalidFrameAndEpochAreRejected() {
        val q = BoundedPcmQueue(10)
        q.reset(1)
        assertThrows(IllegalArgumentException::class.java) { q.offer(1, ShortArray(1920), 0) }
        assertThrows(IllegalArgumentException::class.java) { q.reset(1) }
        assertThrows(IllegalArgumentException::class.java) { BoundedPcmQueue(20, 251) }
    }

    @Test fun longSignedClockWrapPreservesAge() {
        val q = BoundedPcmQueue(20, 40)
        q.reset(1)
        q.offer(1, pcm(1), Long.MAX_VALUE - 10_000_000)
        assertEquals(1, q.snapshot(Long.MIN_VALUE + 5_000_000).frames)
        assertEquals(0, q.snapshot(Long.MIN_VALUE + 40_000_000).frames)
    }
}
