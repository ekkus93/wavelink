package io.github.ekkus93.wavelink.protocol

import java.net.ProtocolException

data class PlaybackStats(val bufferedMs: Int = 0, val underruns: Long = 0,
    val droppedFrames: Long = 0, val renderedSamples: Long = 0, val muted: Boolean = false,
    val focusState: String = "unavailable", val route: String = "unknown",
    val roundTripMs: Long? = null)

interface SpeakerEngine {
    fun prepare(config: ControlSchemas.Select, epoch: Long): Boolean
    fun offer(epoch: Long, packet: ByteArray, advance: MediaAdvance)
    fun flush()
    fun stats(): PlaybackStats
}

/** Candidate v1.0 wire dispatcher. One owner thread; send must finish the frame or throw. */
class PhoneWireSession(
    private val engine: SpeakerEngine,
    private val send: (Frame) -> Unit,
    private val onHost: (ControlSchemas.Hello) -> Unit,
    private val onState: (ReceiverState) -> Unit = {},
    private val clockMs: () -> Long
) : AutoCloseable {
    private val session = PhoneSession()
    private val inbound = ControlSequence()
    private var outbound = 0L
    private var launched = false
    private var lastRx = 0L
    private var helloDeadline = 0L
    private var approvalDeadline = 0L
    private var lastPing = 0L
    private var lastStats = 0L
    private var pingToken = 0L
    private var awaitingPong: Long? = null
    private var pingSentAt = 0L
    private var lastSequence: Long? = null
    private var reportedState: ReceiverState? = null
    val state: ReceiverState get() = session.state
    val config: ControlSchemas.Select? get() = session.config
    var roundTripMs: Long? = null
        private set

    fun begin(name: String, nonce: String) {
        check(!launched)
        require(name.toByteArray(Charsets.UTF_8).size <= 64 && nonce.matches(Regex("[0-9a-fA-F]{32}")))
        launched = true
        val now = clockMs()
        helloDeadline = now + 3000
        lastRx = now
        lastPing = now
        lastStats = now
        emit(MessageType.HELLO, """{"role":"phone","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":${quote(nonce)},"name":${quote(name)}}""")
        reportState()
    }

    fun onFrame(frame: Frame) {
        check(launched)
        if (state == ReceiverState.CLOSED) throw ProtocolException("Session closed")
        checkDeadlines()
        FrameCodec.validate(frame.header)
        if (frame.header.payloadLength != frame.payload.size) throw ProtocolException("Length mismatch")
        if (frame.header.type == MessageType.AUDIO) {
            val advance = session.audio(frame.header)
            engine.offer(session.epoch, frame.payload, advance)
            lastSequence = frame.header.sequence
        } else {
            inbound.accept(frame.header.sequence)
            val o = ControlJson.decode(frame.payload)
            if (state == ReceiverState.AWAIT_HELLO && frame.header.type !in setOf(MessageType.HELLO,MessageType.CLOSE,MessageType.ERROR))
                throw ProtocolException("HELLO required")
            when (frame.header.type) {
                MessageType.HELLO -> {
                    val hello = ControlSchemas.hello(o)
                    session.hostHello(hello)
                    approvalDeadline = clockMs() + 60000
                    emit(MessageType.AUTH_STATUS, """{"status":"pending"}""")
                    onHost(hello)
                }
                MessageType.AUTH_STATUS -> {
                    o.requireKeys(setOf("status"), setOf("reason"))
                    optionalEnum(o, "reason", AUTH_REASONS)
                    session.hostAuthorization(o.string("status"))
                }
                MessageType.SELECT -> {
                    val c = ControlSchemas.select(o)
                    session.select(c)
                    emit(MessageType.SELECT_ACK, """{"accepted":true,"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":${c.bitrateBps},"frame_ms":${c.frameMs},"buffer_ms":${c.bufferMs}}""")
                }
                MessageType.START -> {
                    o.requireKeys(setOf("stream", "epoch", "seq0", "ts0"))
                    speaker(o)
                    val epoch = epoch(o)
                    if (o.integer("ts0") != 0L) throw ProtocolException("Invalid initial timestamp")
                    session.start(epoch, o.integer("seq0"), 0uL)
                    val success = engine.prepare(checkNotNull(session.config), epoch)
                    session.enginePrepared(success)
                    if (!success) {
                        emit(MessageType.START_ACK, """{"stream":1,"epoch":$epoch,"accepted":false,"reason":"unavailable"}""")
                        engine.flush()
                    } else {
                        lastSequence = null
                        emit(MessageType.START_ACK, """{"stream":1,"epoch":$epoch,"accepted":true}""")
                        session.startAckWritten()
                        lastStats = clockMs()
                    }
                }
                MessageType.STOP -> {
                    o.requireKeys(setOf("stream", "epoch", "reason"))
                    speaker(o)
                    enum(o, "reason", STOP_REASONS)
                    val epoch = epoch(o)
                    session.stop(epoch)
                    engine.flush()
                    session.engineFlushed()
                    emit(MessageType.STOP_ACK, """{"stream":1,"epoch":$epoch}""")
                    session.stopAckWritten()
                    lastSequence = null
                }
                MessageType.SET_BITRATE -> {
                    o.requireKeys(setOf("epoch", "bitrate"))
                    val requested = o.integer("bitrate")
                    if (requested !in 32000L..256000L) throw ProtocolException("Invalid bitrate")
                    val epoch = epoch(o)
                    session.changeBitrate(epoch, requested.toInt())
                    emit(MessageType.BITRATE_ACK, """{"epoch":$epoch,"accepted":true,"bitrate":$requested}""")
                }
                MessageType.PING -> emit(MessageType.PONG, """{"token":${ControlSchemas.pingToken(o)}}""")
                MessageType.PONG -> {
                    if (awaitingPong != ControlSchemas.pingToken(o)) throw ProtocolException("Unexpected PONG")
                    roundTripMs = (clockMs() - pingSentAt).coerceAtLeast(0L)
                    awaitingPong = null
                }
                MessageType.ERROR -> {
                    o.requireKeys(setOf("code", "fatal"), setOf("detail"))
                    enum(o, "code", ERROR_CODES)
                    if ("detail" in o.fields && o.string("detail").toByteArray(Charsets.UTF_8).size > 256)
                        throw ProtocolException("Overlong error detail")
                    if (o.boolean("fatal")) close()
                }
                MessageType.CLOSE -> {
                    o.requireKeys(setOf("reason"))
                    enum(o, "reason", CLOSE_REASONS)
                    close()
                }
                else -> throw ProtocolException("Invalid host-to-phone message")
            }
        }
        lastRx = clockMs()
        if (state == ReceiverState.CLOSED) engine.flush()
        reportState()
    }

    /** Local decision must come from independent verified-peer policy, never from HELLO. */
    fun localDecision(approved: Boolean, denialReason: String = "user_denied") {
        checkDeadlines()
        require(denialReason in AUTH_REASONS)
        session.verifiedLocalDecision(approved)
        if (approved) emit(MessageType.AUTH_STATUS, """{"status":"approved"}""")
        else emit(MessageType.AUTH_STATUS, """{"status":"denied","reason":${quote(denialReason)}}""")
        reportState(force = true)
    }

    private fun reportState(force: Boolean = false) {
        if (force || state != reportedState) {
            reportedState = state
            onState(state)
        }
    }

    fun checkDeadlines() {
        if (!launched || state == ReceiverState.CLOSED) return
        val now = clockMs()
        if (state == ReceiverState.AWAIT_HELLO && now >= helloDeadline) throw ProtocolException("HELLO timeout")
        if (state == ReceiverState.AUTHORIZING && now >= approvalDeadline) throw ProtocolException("Authorization timeout")
        if (now - lastRx >= 6000 || (awaitingPong != null && now - pingSentAt >= 6000))
            throw ProtocolException("Peer heartbeat timeout")
    }

    fun tick() {
        if (!launched || state == ReceiverState.CLOSED) return
        checkDeadlines()
        val now = clockMs()
        if (state != ReceiverState.AWAIT_HELLO && awaitingPong == null && now - lastPing >= 2000) {
            pingToken = (pingToken + 1) and 0xffffffffL
            awaitingPong = pingToken
            lastPing = now
            pingSentAt = now
            emit(MessageType.PING, """{"token":$pingToken}""")
        }
        if (state == ReceiverState.STREAMING && now - lastStats >= 1000) {
            val s = engine.stats()
            val max = ControlJson.MAX_SAFE_INTEGER
            val focus = s.focusState.takeIf { it in FOCUS_STATES } ?: "unavailable"
            val route = s.route.takeIf { it in ROUTES } ?: "unknown"
            emit(MessageType.STATS, """{"epoch":${session.epoch},"buffered_ms":${s.bufferedMs.coerceIn(0,250)},"underruns":${s.underruns.coerceIn(0,max)},"dropped_frames":${s.droppedFrames.coerceIn(0,max)},"last_seq":${lastSequence ?: "null"},"rendered_samples":${s.renderedSamples.coerceIn(0,max)},"muted":${s.muted},"focus_state":${quote(focus)},"route":${quote(route)}}""")
            lastStats = now
        }
    }

    private fun emit(type: MessageType, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val header = FrameHeader(type, bytes.size, 0, outbound, 0uL)
        FrameCodec.validate(header)
        send(Frame(header, bytes))
        outbound = (outbound + 1) and 0xffffffffL
    }
    private fun speaker(o: JsonValue.Obj) {
        if (o.integer("stream") != 1L) throw ProtocolException("Invalid stream")
    }
    private fun epoch(o: JsonValue.Obj): Long = o.integer("epoch").also {
        if (it !in 1L..0xffffffffL) throw ProtocolException("Invalid epoch")
    }
    private fun enum(o: JsonValue.Obj, key: String, allowed: Set<String>) {
        if (o.string(key) !in allowed) throw ProtocolException("Invalid enum")
    }
    private fun optionalEnum(o: JsonValue.Obj, key: String, allowed: Set<String>) {
        if (key in o.fields) enum(o, key, allowed)
    }
    override fun close() {
        if (state != ReceiverState.CLOSED) session.close()
        engine.flush()
        reportState()
    }

    companion object {
        val AUTH_REASONS = setOf("user_denied","approval_timeout","unpaired","revoked","insecure_link","busy","onboarding_closed")
        val STOP_REASONS = setOf("user_stop","idle","reconfigure","focus_lost","resync","route_lost")
        val CLOSE_REASONS = setOf("user_disconnect","authorization_denied","protocol_error","timeout","transport_error","unavailable","revoked","busy")
        val ERROR_CODES = setOf("bad_frame","bad_json","bad_schema","bad_state","unsupported_version","unauthorized","invalid_epoch","timeout","codec_error","audio_unavailable","internal_error")
        val FOCUS_STATES = setOf("focused","ducked","lost_transient","lost","unavailable")
        val ROUTES = setOf("speaker","wired_headphones","bluetooth","earpiece","usb","other","unknown")
        fun quote(s: String): String = buildString {
            append('"')
            for (c in s) when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                in '\u0000'..'\u001f' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> append(c)
            }
            append('"')
        }
    }
}
