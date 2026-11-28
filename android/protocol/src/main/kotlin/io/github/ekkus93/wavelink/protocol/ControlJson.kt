package io.github.ekkus93.wavelink.protocol

import java.net.ProtocolException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

sealed interface JsonValue {
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue {
        fun requireKeys(required: Set<String>, optional: Set<String> = emptySet()) {
            if (!fields.keys.containsAll(required) || fields.keys.any { it !in required && it !in optional })
                throw ProtocolException("Missing or unexpected control field")
        }
        fun string(key: String): String = (fields[key] as? Str)?.value
            ?: throw ProtocolException("Expected string field")
        fun integer(key: String): Long = (fields[key] as? Num)?.value
            ?: throw ProtocolException("Expected integer field")
        fun boolean(key: String): Boolean = (fields[key] as? Bool)?.value
            ?: throw ProtocolException("Expected boolean field")
        fun stringList(key: String): List<String> =
            (fields[key] as? Arr)?.values?.map {
                (it as? Str)?.value ?: throw ProtocolException("Expected string array")
            } ?: throw ProtocolException("Expected array field")
    }
    data class Arr(val values: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Num(val value: Long) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}

/** Strict bounded JSON subset: control messages contain exact integers, not floats. */
object ControlJson {
    const val MAX_DEPTH = 8
    const val MAX_SAFE_INTEGER = 9007199254740991L

    fun decode(payload: ByteArray): JsonValue.Obj {
        if (payload.size !in 1..FrameCodec.MAX_CONTROL_BYTES)
            throw ProtocolException("Invalid JSON payload size")
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(payload)).toString()
        } catch (_: CharacterCodingException) {
            throw ProtocolException("Invalid UTF-8")
        }
        return Parser(text).parse()
    }

    private class Parser(private val source: String) {
        private var pos = 0
        private fun fail(): Nothing = throw ProtocolException("Invalid control JSON")
        private fun peek(): Char? = source.getOrNull(pos)
        private fun consume(): Char = source.getOrNull(pos++) ?: fail()
        private fun whitespace() {
            while (peek() == ' ' || peek() == '\t' || peek() == '\r' || peek() == '\n') pos++
        }
        private fun take(c: Char): Boolean {
            whitespace()
            if (peek() != c) return false
            pos++
            return true
        }
        private fun expect(c: Char) { if (!take(c)) fail() }
        fun parse(): JsonValue.Obj {
            val result = value(1) as? JsonValue.Obj ?: fail()
            whitespace()
            if (pos != source.length) fail()
            return result
        }
        private fun value(depth: Int): JsonValue {
            whitespace()
            return when (peek()) {
                '{' -> {
                    if (depth > MAX_DEPTH) fail()
                    obj(depth)
                }
                '[' -> {
                    if (depth > MAX_DEPTH) fail()
                    arr(depth)
                }
                '"' -> JsonValue.Str(string())
                't' -> { literal("true"); JsonValue.Bool(true) }
                'f' -> { literal("false"); JsonValue.Bool(false) }
                'n' -> { literal("null"); JsonValue.Null }
                '-', in '0'..'9' -> number()
                else -> fail()
            }
        }
        private fun literal(expected: String) {
            if (!source.startsWith(expected, pos)) fail()
            pos += expected.length
        }
        private fun obj(depth: Int): JsonValue.Obj {
            expect('{')
            val fields = linkedMapOf<String, JsonValue>()
            if (take('}')) return JsonValue.Obj(fields)
            do {
                whitespace()
                val key = string()
                if (fields.containsKey(key)) throw ProtocolException("Duplicate control field")
                expect(':')
                fields[key] = value(depth + 1)
            } while (take(','))
            expect('}')
            return JsonValue.Obj(fields)
        }
        private fun arr(depth: Int): JsonValue.Arr {
            expect('[')
            val values = mutableListOf<JsonValue>()
            if (take(']')) return JsonValue.Arr(values)
            do { values += value(depth + 1) } while (take(','))
            expect(']')
            return JsonValue.Arr(values)
        }
        private fun string(): String {
            if (consume() != '"') fail()
            val result = StringBuilder()
            while (true) {
                val c = consume()
                when {
                    c == '"' -> {
                        val s = result.toString()
                        var i = 0
                        while (i < s.length) {
                            if (s[i].isHighSurrogate()) {
                                if (i + 1 >= s.length || !s[i + 1].isLowSurrogate()) fail()
                                i += 2
                            } else {
                                if (s[i].isLowSurrogate()) fail()
                                i++
                            }
                        }
                        return s
                    }
                    c == '\\' -> {
                        when (val escaped = consume()) {
                            '"', '\\', '/' -> result.append(escaped)
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000c')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> {
                                var code = 0
                                repeat(4) {
                                    val h = consume()
                                    val nibble = when (h) {
                                        in '0'..'9' -> h - '0'
                                        in 'a'..'f' -> h - 'a' + 10
                                        in 'A'..'F' -> h - 'A' + 10
                                        else -> fail()
                                    }
                                    code = code * 16 + nibble
                                }
                                result.append(code.toChar())
                            }
                            else -> fail()
                        }
                    }
                    c.code < 0x20 -> fail()
                    else -> result.append(c)
                }
            }
        }
        private fun number(): JsonValue.Num {
            val start = pos
            if (peek() == '-') pos++
            when (peek()) {
                '0' -> {
                    pos++
                    if (peek() in '0'..'9') fail()
                }
                in '1'..'9' -> while (peek() in '0'..'9') pos++
                else -> fail()
            }
            if (peek() == '.' || peek() == 'e' || peek() == 'E') fail()
            val n = source.substring(start, pos).toLongOrNull() ?: fail()
            if (n !in -MAX_SAFE_INTEGER..MAX_SAFE_INTEGER) fail()
            return JsonValue.Num(n)
        }
    }
}

/** Initial unambiguous v1.0 message schemas. Stateful validation is separate. */
object ControlSchemas {
    data class Hello(val role: String, val versions: List<String>, val capabilities: List<String>, val nonce: String, val name: String)
    data class Select(val bitrateBps: Int, val frameMs: Int, val bufferMs: Int)

    fun hello(obj: JsonValue.Obj): Hello {
        obj.requireKeys(setOf("role", "versions", "capabilities", "nonce", "name"))
        val role = obj.string("role")
        val versions = obj.stringList("versions")
        val capabilities = obj.stringList("capabilities")
        val nonce = obj.string("nonce")
        val name = obj.string("name")
        if (role !in setOf("host", "phone") || versions.isEmpty() ||
            versions.any { !it.matches(Regex("[0-9]{1,3}\\.[0-9]{1,3}")) } ||
            versions.size != versions.distinct().size || capabilities.size != capabilities.distinct().size ||
            !nonce.matches(Regex("[0-9a-fA-F]{32}")) || name.toByteArray(Charsets.UTF_8).size > 64)
            throw ProtocolException("Invalid HELLO")
        return Hello(role, versions, capabilities, nonce, name)
    }

    fun select(obj: JsonValue.Obj): Select {
        obj.requireKeys(setOf("stream", "codec", "rate", "channels", "bitrate", "frame_ms", "buffer_ms"))
        val bitrate = obj.integer("bitrate")
        val frameMs = obj.integer("frame_ms")
        val bufferMs = obj.integer("buffer_ms")
        if (obj.integer("stream") != 1L || obj.string("codec") != "opus" ||
            obj.integer("rate") != 48000L || obj.integer("channels") != 2L ||
            bitrate !in 32000L..256000L || frameMs !in setOf(10L, 20L) || bufferMs !in 30L..150L)
            throw ProtocolException("Unsupported SELECT configuration")
        return Select(bitrate.toInt(), frameMs.toInt(), bufferMs.toInt())
    }

    fun pingToken(obj: JsonValue.Obj): Long {
        obj.requireKeys(setOf("token"))
        val token = obj.integer("token")
        if (token !in 0L..0xffffffffL) throw ProtocolException("Invalid heartbeat token")
        return token
    }
}
