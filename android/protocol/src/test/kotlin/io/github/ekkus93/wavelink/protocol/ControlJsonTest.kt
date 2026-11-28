package io.github.ekkus93.wavelink.protocol

import java.net.ProtocolException
import org.junit.Assert.*
import org.junit.Test

class ControlJsonTest {
    private fun parse(s: String) = ControlJson.decode(s.toByteArray(Charsets.UTF_8))
    private fun invalid(s: String) {
        assertThrows(ProtocolException::class.java) { parse(s) }
    }

    @Test fun strictValidTypes() {
        val o = parse("""{"a":42,"b":true,"c":null,"d":["x","y"],"e":{"s":"\uD83D\uDE00"}}""")
        assertEquals(42L, o.integer("a"))
        assertTrue(o.boolean("b"))
        assertEquals(JsonValue.Null, o.fields["c"])
        assertEquals(listOf("x", "y"), o.stringList("d"))
        assertEquals("😀", (o.fields["e"] as JsonValue.Obj).string("s"))
    }

    @Test fun rejectsDuplicateKeysIncludingEscapes() {
        invalid("""{"a":1,"a":2}""")
        invalid("""{"a":1,"\u0061":2}""")
        invalid("""{"nested":{"a":1,"a":2}}""")
    }

    @Test fun rejectsNonCanonicalOrUnsafeNumbers() {
        for (n in listOf("01", "1.5", "1e1", "NaN", "Infinity", "+1", "-", "9007199254740992", "-9007199254740992", "999999999999999999999999")) {
            invalid("""{"n":""" + n + "}")
        }
        assertEquals(ControlJson.MAX_SAFE_INTEGER, parse("""{"n":9007199254740991}""").integer("n"))
    }

    @Test fun rejectsMalformedUnicodeAndStructure() {
        for (s in listOf("", "[]", "null", "{}{}", """{"x":1,}""", """{"x":[1,]}""", """{"x":"\uD800"}""", """{"x":"\uDC00"}""", """{"x":"\u12x4"}""", """{"x":"\q"}""")) invalid(s)
        assertThrows(ProtocolException::class.java) {
            ControlJson.decode(byteArrayOf(0x7b, 0x22, 0xc0.toByte(), 0xaf.toByte(), 0x22, 0x7d))
        }
        invalid("{\"x\":\"\n\"}")
        assertThrows(ProtocolException::class.java) { ControlJson.decode(ByteArray(4097)) }
    }

    @Test fun depthIsBounded() {
        parse("{\"x\":" + "[".repeat(7) + "0" + "]".repeat(7) + "}")
        invalid("{\"x\":" + "[".repeat(8) + "0" + "]".repeat(8) + "}")
    }

    @Test fun validatesHelloHeartbeatAndSelect() {
        val hello = parse("""{"role":"host","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"0123456789abcdef0123456789abcdef","name":"Test host"}""")
        assertEquals("host", ControlSchemas.hello(hello).role)
        assertThrows(ProtocolException::class.java) {
            ControlSchemas.hello(JsonValue.Obj(hello.fields + ("extra" to JsonValue.Null)))
        }
        assertEquals(0xffffffffL, ControlSchemas.pingToken(parse("""{"token":4294967295}""")))
        assertThrows(ProtocolException::class.java) { ControlSchemas.pingToken(parse("""{"token":4294967296}""")) }
        val select = parse("""{"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":128000,"frame_ms":20,"buffer_ms":60}""")
        assertEquals(ControlSchemas.Select(128000,20,60), ControlSchemas.select(select))
        assertThrows(ProtocolException::class.java) {
            ControlSchemas.select(JsonValue.Obj(select.fields + ("channels" to JsonValue.Num(1))))
        }
    }
}
