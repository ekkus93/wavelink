import io.github.ekkus93.wavelink.protocol.*
import java.io.File
import java.io.OutputStream
import java.io.FilterInputStream

// Test-only engine: records exact packets handed to the actual receiver dispatcher.
class Capture(private val out: File): SpeakerEngine {
    private var epoch: Long? = null
    private var accepted = 0
    private var gaps = 0
    private var preparations = 0
    override fun prepare(config: ControlSchemas.Select, epoch: Long): Boolean {
        check(this.epoch == null)
        check(config.frameMs == 10 || config.frameMs == 20)
        this.epoch = epoch
        preparations++
        return true
    }
    override fun offer(epoch: Long, packet: ByteArray, advance: MediaAdvance) {
        check(this.epoch == epoch)
        check(!advance.requiresReset)
        gaps += advance.concealmentFrames
        accepted++
        out.appendText("$epoch\t" + packet.joinToString("") { "%02x".format(it.toInt() and 255) } + "\n")
    }
    override fun flush() { epoch = null }
    override fun stats() = PlaybackStats()
    fun verify() {
        check(epoch == null && accepted == 22 && gaps == 2 && preparations == 2)
        System.err.println("Phone dispatcher captured 22 Opus packets, 2 intended gaps, 2 prepared epochs and completed flush barriers")
    }
}
fun main(args: Array<String>) {
    val file = File(args.single())
    file.writeText("")
    val engine = Capture(file)
    var now=0L
    val input = object : FilterInputStream(System.`in`) {
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, 5))
    }
    val output = object : OutputStream() {
        override fun write(b: Int) { System.out.write(b) }
        override fun write(b: ByteArray, off: Int, len: Int) {
            var i=off
            while (i<off+len) {
                val n=minOf(3,off+len-i)
                System.out.write(b,i,n)
                i+=n
            }
        }
    }
    var approve=false
    val phone=PhoneWireSession(engine, { frame -> FrameCodec.write(output,frame); System.out.flush() },
        { approve=true }, clockMs={now})
    try {
        phone.begin("CI phone","fedcba9876543210fedcba9876543210")
        while (phone.state != ReceiverState.CLOSED) {
            val frame=checkNotNull(FrameCodec.read(input))
            now++
            phone.onFrame(frame)
            if (approve) {
                approve=false
                phone.localDecision(true) // synthetic test authorization only
            }
        }
        engine.verify()
    } finally { phone.close() }
}
