package io.github.ekkus93.wavelink.audio
import org.junit.Assert.assertEquals
import org.junit.Test

class DriftControllerTest {
    @Test fun correctionHasDeadbandAndBoundedDirection() {
        assertEquals(0, DriftController.ppm(64, 60))
        assertEquals(200, DriftController.ppm(80, 60))
        assertEquals(-200, DriftController.ppm(40, 60))
        assertEquals(500, DriftController.ppm(250, 60))
        assertEquals(-500, DriftController.ppm(0, 150))
    }
}
