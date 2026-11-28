package io.github.ekkus93.wavelink.audio

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.ekkus93.wavelink.MainActivity
import io.github.ekkus93.wavelink.protocol.*
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WirePlaybackTest {
    @Test(timeout=30000)
    fun realFramingToNativeOpusToAudioTrackTwoEpochs() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val packet = instrumentation.context.assets.open("opus-1.5.2-stereo-20ms.hex")
            .bufferedReader().use { it.readText().trim() }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        ActivityScenario.launch(MainActivity::class.java).use {
            val engine = PlaybackWorker(instrumentation.targetContext).apply { muted=true }
            val phoneIn = PipedInputStream(8192)
            val hostOut = PipedOutputStream(phoneIn)
            val hostIn = PipedInputStream(8192)
            val phoneOut = PipedOutputStream(hostIn)
            val transport = object : DuplexTransport {
                override val input = phoneIn
                override val output = phoneOut
                override fun close() { phoneIn.close(); phoneOut.close() }
            }
            val decision = AtomicReference<Boolean?>(null)
            val error = AtomicReference<Throwable?>()
            val conn = PhoneConnection(transport,engine,{decision.set(true)},{},{decision.getAndSet(null)},
                engineFailure={engine.failure})
            val thread = Thread {
                try { conn.run("WaveLink emulator","0123456789abcdef0123456789abcdef") }
                catch(e:Throwable) { error.set(e) }
            }
            var seq=0L
            fun control(type:MessageType,json:String) {
                val bytes=json.toByteArray()
                FrameCodec.write(hostOut,Frame(FrameHeader(type,bytes.size,0,seq++,0uL),bytes))
                hostOut.flush()
            }
            fun receive(type:MessageType):Frame {
                while(true) {
                    val frame=checkNotNull(FrameCodec.read(hostIn))
                    when(frame.header.type) {
                        type -> return frame
                        MessageType.PING -> control(MessageType.PONG,frame.payload.toString(Charsets.UTF_8))
                        MessageType.STATS -> Unit
                        else -> fail("Unexpected receiver message: "+frame.header.type)
                    }
                }
            }
            fun epoch(id:Int) {
                control(MessageType.START,"""{"stream":1,"epoch":$id,"seq0":0,"ts0":0}""")
                val ack=ControlJson.decode(receive(MessageType.START_ACK).payload)
                assertTrue(ack.boolean("accepted"))
                assertEquals(id.toLong(),ack.integer("epoch"))
                assertEquals(0L,engine.stats().renderedSamples)
                repeat(45) { index ->
                    FrameCodec.write(hostOut,Frame(FrameHeader(MessageType.AUDIO,packet.size,1,
                        index.toLong(),index.toULong()*960uL),packet))
                    hostOut.flush()
                    SystemClock.sleep(20)
                }
                val deadline=SystemClock.elapsedRealtime()+1000
                while(engine.stats().renderedSamples==0L && SystemClock.elapsedRealtime()<deadline) SystemClock.sleep(20)
                assertNull(engine.failure)
                assertTrue("Actual AudioTrack playback head advanced",engine.stats().renderedSamples>0)
                assertTrue(engine.stats().bufferedMs in 0..250)
                control(MessageType.STOP,"""{"stream":1,"epoch":$id,"reason":"reconfigure"}""")
                receive(MessageType.STOP_ACK)
                assertEquals(0L,engine.stats().renderedSamples)
            }
            thread.start()
            try {
                receive(MessageType.HELLO)
                control(MessageType.HELLO,"""{"role":"host","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"0123456789abcdef0123456789abcdef","name":"Fixture PC"}""")
                receive(MessageType.AUTH_STATUS)
                control(MessageType.AUTH_STATUS,"""{"status":"approved"}""")
                assertEquals("approved",ControlJson.decode(receive(MessageType.AUTH_STATUS).payload).string("status"))
                control(MessageType.SELECT,"""{"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":128000,"frame_ms":20,"buffer_ms":60}""")
                receive(MessageType.SELECT_ACK)
                epoch(1); epoch(2)
                control(MessageType.CLOSE,"""{"reason":"user_disconnect"}""")
                thread.join(2000)
                assertFalse(thread.isAlive)
                assertNull(error.get())
            } finally {
                conn.close()
                hostOut.close(); hostIn.close()
                thread.join(2500)
                if(!thread.isAlive) engine.flush()
            }
        }
    }
}
