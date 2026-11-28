package io.github.ekkus93.wavelink.protocol

import java.io.ByteArrayInputStream
import java.io.EOFException
import java.net.ProtocolException
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class ParserMutationTest {
    @Test(timeout=10000) fun deterministicMalformedCorpusDoesNotEscapeParserContract() {
        val rng=Random(764232)
        val payload="""{"role":"host","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"0123456789abcdef0123456789abcdef","name":"PC"}""".toByteArray()
        val header=FrameCodec.encodeHeader(FrameHeader(MessageType.HELLO,payload.size,0,0,0uL))
        val valid=header+payload
        repeat(12000) {
            val bytes=if(it%2==0) rng.nextBytes(rng.nextInt(0,512)) else valid.copyOf().apply {
                repeat(rng.nextInt(1,5)){ this[rng.nextInt(size)]=rng.nextInt(256).toByte() }
            }
            try {
                val frame=FrameCodec.read(ByteArrayInputStream(bytes))
                if(frame!=null) {
                    assertEquals(frame.header.payloadLength,frame.payload.size)
                    FrameCodec.validate(frame.header)
                    if(frame.header.type!=MessageType.AUDIO) ControlJson.decode(frame.payload)
                }
            } catch(_:ProtocolException) {
                // Expected bounded malformed frame/control rejection.
            } catch(_:EOFException) {
                // Expected incomplete frame rejection.
            }
        }
        repeat(8000) {
            val bytes=if(it%2==0) rng.nextBytes(rng.nextInt(0,512)) else payload.copyOf().apply {
                this[rng.nextInt(size)]=rng.nextInt(256).toByte()
            }
            try {
                val obj=ControlJson.decode(bytes)
                try { ControlSchemas.hello(obj) } catch(_:ProtocolException) {}
            } catch(_:ProtocolException) {}
        }
    }
}
