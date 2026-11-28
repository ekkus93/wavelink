package io.github.ekkus93.wavelink.audio

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.ekkus93.wavelink.MainActivity
import io.github.ekkus93.wavelink.protocol.ControlSchemas
import io.github.ekkus93.wavelink.protocol.MediaAdvance
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackWorkerTest {
    @Test(timeout = 20000)
    fun nativeDecodeToPlatformAudioTrackAndEpochRetirement() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val hex = instrumentation.context.assets.open("opus-1.5.2-stereo-20ms.hex")
            .bufferedReader().use { it.readText().trim() }
        val packet = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        ActivityScenario.launch(MainActivity::class.java).use {
            val engine = PlaybackWorker(instrumentation.targetContext)
            engine.muted = true
            try {
                assertTrue("Platform AudioTrack preparation", engine.prepare(ControlSchemas.Select(128000,20,60),1))
                repeat(75) {
                    engine.offer(1,packet,MediaAdvance(0,0,false))
                    SystemClock.sleep(20)
                }
                val deadline = SystemClock.elapsedRealtime()+2500
                while(engine.stats().renderedSamples == 0L && SystemClock.elapsedRealtime()<deadline) SystemClock.sleep(20)
                assertNull(engine.failure)
                assertTrue("Playback head advanced",engine.stats().renderedSamples>0)
                assertTrue(engine.stats().bufferedMs in 0..250)
                engine.flush()
                assertEquals(0L,engine.stats().renderedSamples)
                assertTrue(engine.prepare(ControlSchemas.Select(128000,20,60),2))
                assertEquals(0L,engine.stats().renderedSamples)
            } finally { engine.flush() }
        }
    }
}
