package io.github.ekkus93.wavelink.protocol

import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

/** Test-only peer. Binary stdin/stdout, diagnostics stderr. Synthetic authorization and audio. */
fun main() {
    val decision = AtomicReference<Boolean?>(null)
    var activeEpoch = 0L
    var packets = 0L
    var samples = 0L
    var frameMs = 20
    val engine = object : SpeakerEngine {
        override fun prepare(config: ControlSchemas.Select, epoch: Long): Boolean {
            frameMs=config.frameMs
            activeEpoch=epoch;packets=0;samples=0
            return true
        }
        override fun offer(epoch: Long, packet: ByteArray, advance: MediaAdvance) {
            check(epoch==activeEpoch && epoch!=0L)
            packets++
            samples+=frameMs*48
        }
        override fun flush() {
            if(activeEpoch!=0L) System.err.println("epoch=$activeEpoch packets=$packets synthetic_samples=$samples")
            activeEpoch=0;packets=0;samples=0
        }
        override fun stats()=PlaybackStats(renderedSamples=samples,focusState="focused",route="unknown")
    }
    val transport=object:DuplexTransport {
        override val input=System.`in`
        override val output=System.out
        override fun close() { try { input.close() } finally { output.flush() } }
    }
    val conn=PhoneConnection(transport,engine,{decision.set(true)},{},{decision.getAndSet(null)})
    try {
        conn.run("WaveLink test receiver","0123456789abcdef0123456789abcdef")
    } catch(e:IOException) {
        System.err.println("receiver closed: "+e.javaClass.simpleName)
        throw e
    }
}
