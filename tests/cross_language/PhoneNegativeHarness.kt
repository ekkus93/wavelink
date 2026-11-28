import io.github.ekkus93.wavelink.protocol.*
import java.io.ByteArrayInputStream
import java.net.ProtocolException

private val hello = """{"role":"host","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","name":"test host"}"""
private val config = """{"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":128000,"frame_ms":20,"buffer_ms":60}"""
private val start = """{"stream":1,"epoch":1,"seq0":0,"ts0":0}"""
private fun frame(type:MessageType,seq:Long,body:String):Frame {
    val payload=body.toByteArray()
    return Frame(FrameHeader(type,payload.size,0,seq,0uL),payload)
}
private class GuardEngine:SpeakerEngine {
    var offers=0
    var prepares=0
    override fun prepare(config:ControlSchemas.Select,epoch:Long):Boolean { prepares++;return true }
    override fun offer(epoch:Long,packet:ByteArray,advance:MediaAdvance) { offers++ }
    override fun flush() {}
    override fun stats()=PlaybackStats()
}
private fun failure(action:()->Unit) {
    try { action(); error("expected protocol rejection") }
    catch (_:ProtocolException) {}
}
private fun setup(engine:GuardEngine,approved:Boolean):PhoneWireSession {
    val phone=PhoneWireSession(engine,{}, {},clockMs={0L})
    phone.begin("phone","bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb")
    phone.onFrame(frame(MessageType.HELLO,0,hello))
    if (approved) {
        phone.localDecision(true)
        phone.onFrame(frame(MessageType.AUTH_STATUS,1,"""{"status":"approved"}"""))
    }
    return phone
}
private fun audio():Frame=Frame(FrameHeader(MessageType.AUDIO,1,1,0,0uL),byteArrayOf(0))
fun main() {
    val engine=GuardEngine()
    setup(engine,false).use { phone ->
        failure { phone.onFrame(audio()) }
    }
    setup(engine,false).use { phone ->
        failure { phone.onFrame(frame(MessageType.SELECT,1,config)) }
    }
    setup(engine,true).use { phone ->
        failure { phone.onFrame(frame(MessageType.SELECT,2,config.replace("128000","128"))) }
    }
    setup(engine,true).use { phone ->
        phone.onFrame(frame(MessageType.SELECT,2,config))
        failure { phone.onFrame(audio()) }
    }
    setup(engine,true).use { phone ->
        phone.onFrame(frame(MessageType.SELECT,2,config))
        failure { phone.onFrame(frame(MessageType.START,3,start.replace("1,","0,"))) }
    }
    setup(engine,true).use { phone ->
        failure { phone.onFrame(frame(MessageType.PING,2,"""{"token":1,"token":2}""")) }
    }
    setup(engine,true).use { phone ->
        failure { phone.onFrame(frame(MessageType.PING,3,"""{"token":1}""")) }
    }
    setup(engine,true).use { phone ->
        failure { phone.onFrame(frame(MessageType.STATS,2,"""{}""")) }
    }
    check(engine.offers==0 && engine.prepares==0)
    println("Actual Kotlin receiver: 8 malformed/unauthorized cases rejected before engine prepare or packet offer")
}
