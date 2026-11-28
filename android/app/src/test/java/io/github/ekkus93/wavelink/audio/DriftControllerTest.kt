package io.github.ekkus93.wavelink.audio

import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class DriftControllerTest {
    @Test fun sixVirtualHoursOfClockSkewAndJitter() {
        for(skew in listOf(-500,-250,250,500)) {
            val controller=AdaptiveDriftController()
            var buffered=60.0
            var last=0
            repeat(21600){second->
                val measured=buffered+sin(second*1.9)*8.0
                val ppm=controller.update(measured,60)
                assertTrue(ppm in -500..500)
                assertTrue(abs(ppm-last)<=40)
                buffered+=(skew-ppm)/1000.0
                assertTrue("Buffer escaped bound: "+buffered,buffered in 40.0..80.0)
                last=ppm
            }
            assertTrue("Correction did not converge",abs(last-skew)<=25)
            if(abs(skew)<500) assertEquals(60.0,buffered,1.0)
        }
    }

    @Test fun resetRemovesOldEpochHistoryAndInvalidInputRejected() {
        val c=AdaptiveDriftController()
        repeat(100){c.update(100.0,60)}
        c.reset()
        assertEquals(0,c.update(60.0,60))
        assertThrows(IllegalArgumentException::class.java){c.update(Double.NaN,60)}
        assertThrows(IllegalArgumentException::class.java){c.update(60.0,0)}
    }
}
