import io.github.ekkus93.wavelink.protocol.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

fun hex(s: String): ByteArray {
    require(s.length % 2 == 0)
    return s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

fun main(args: Array<String>) {
    var count = 0
    for (line in File(args.single()).readLines()) {
        val f = line.split('\t')
        val wire = hex(f[6])
        val payload = hex(f[5])
        val h = FrameHeader(MessageType.fromWire(f[1].toInt()), payload.size,
            f[2].toLong(), f[3].toLong(), f[4].toULong())
        val encoded = ByteArrayOutputStream()
        FrameCodec.write(encoded, Frame(h, payload))
        check(encoded.toByteArray().contentEquals(wire)) { f[0] }
        for (limit in 1..32) {
            val stream = object : ByteArrayInputStream(wire) {
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, minOf(len, limit))
            }
            val decoded = checkNotNull(FrameCodec.read(stream))
            check(decoded.header == h && decoded.payload.contentEquals(payload)) { f[0] }
            check(FrameCodec.read(stream) == null)
        }
        count++
    }
    check(count > 0)
    println("Kotlin actual candidate: $count golden frames, short reads 1..32 passed")
}
