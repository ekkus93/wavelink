package io.github.ekkus93.wavelink.audio

import io.github.ekkus93.wavelink.protocol.MediaAdvance
import org.junit.Assert.*
import org.junit.Test

class CompressedPacketQueueTest {
    private val normal = MediaAdvance(0,0,false)
    @Test fun overflowDropsWholeBacklogAndResetsExactlyOnce() {
        val queue = CompressedPacketQueue(3,200){0L}
        queue.setLimit(2)
        queue.offer(byteArrayOf(1),normal)
        queue.offer(byteArrayOf(2),normal)
        queue.offer(byteArrayOf(3),normal)
        assertEquals(2L,queue.dropped)
        val item = queue.poll(0)!!
        assertArrayEquals(byteArrayOf(3),item.bytes)
        assertTrue(item.advance.requiresReset)
        queue.offer(byteArrayOf(4),normal)
        assertFalse(queue.poll(0)!!.advance.requiresReset)
    }
    @Test fun expiryResetsFirstSurvivorAndPreservesCopy() {
        var clock = 0L
        val queue = CompressedPacketQueue(4,200){clock}
        queue.setLimit(4)
        queue.offer(byteArrayOf(1),normal)
        clock=150
        val source=byteArrayOf(2)
        queue.offer(source,normal)
        source[0]=9
        clock=200
        assertEquals(1,queue.size)
        assertEquals(1L,queue.dropped)
        val item=queue.poll(0)!!
        assertArrayEquals(byteArrayOf(2),item.bytes)
        assertTrue(item.advance.requiresReset)
        assertNull(queue.poll(0))
    }
    @Test fun virtualHourOfStallsNeverExceedsCapacity() {
        var clock=0L
        val queue=CompressedPacketQueue(7,200){clock}
        queue.setLimit(5)
        repeat(180000) { i ->
            clock+=20
            queue.offer(byteArrayOf(1),normal)
            if(i%100 < 80) queue.poll(0)
            assertTrue(queue.size<=5)
        }
        assertTrue(queue.dropped>0)
        queue.clear()
        assertNull(queue.poll(0))
        queue.offer(byteArrayOf(1),normal)
        assertFalse(queue.poll(0)!!.advance.requiresReset)
    }
}
