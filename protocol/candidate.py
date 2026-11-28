"""Executable candidate contract, NOT normative until approved (freeze proposal)."""
from enum import IntEnum
import re
import json
from protocol.reference import Frame, ProtocolError, decode_control, encode

class Kind(IntEnum):
    HELLO=1
    AUTH_STATUS=2
    SELECT=3
    SELECT_ACK=4
    START=5
    START_ACK=6
    AUDIO=7
    STOP=8
    STOP_ACK=9
    PING=10
    PONG=11
    STATS=12
    SET_BITRATE=13
    BITRATE_ACK=14
    ERROR=15
    CLOSE=16

U32=0xffffffff
SAFE=9007199254740991
BOTH=frozenset(("host","phone"))
HOST=frozenset(("host",))
PHONE=frozenset(("phone",))

def integer(lo,hi):
    return lambda x: type(x) is int and lo<=x<=hi

def literal(expected):
    return lambda x: type(x) is type(expected) and x==expected

def enum(*values):
    return lambda x: isinstance(x,str) and x in values

def string(limit):
    def check(x):
        if not isinstance(x,str):
            return False
        try:
            return len(x.encode("utf-8",errors="strict"))<=limit
        except UnicodeError:
            return False
    return check

def flag(x):
    return type(x) is bool

def nonce(x):
    return isinstance(x,str) and re.fullmatch("[0-9a-fA-F]{32}",x) is not None

epoch=integer(1,U32)
u32=integer(0,U32)
bitrate=integer(32000,256000)
safe=integer(0,SAFE)
config={"stream":literal(1),"codec":literal("opus"),"rate":literal(48000),
        "channels":literal(2),"bitrate":bitrate,
        "frame_ms":lambda x:type(x) is int and x in (10,20),
        "buffer_ms":integer(30,150)}
identity={"stream":literal(1),"epoch":epoch}
AUTH_REASON=enum("user_denied","approval_timeout","unpaired","revoked","insecure_link","busy","onboarding_closed")
SELECT_REASON=enum("unsupported_codec","unsupported_format","invalid_config","unavailable")
START_REASON=enum("invalid_epoch","not_ready","unavailable","focus_lost")
STOP_REASON=enum("user_stop","idle","reconfigure","focus_lost","resync","route_lost")
CLOSE_REASON=enum("user_disconnect","authorization_denied","protocol_error","timeout","transport_error","unavailable","revoked","busy")
ERROR_CODE=enum("bad_frame","bad_json","bad_schema","bad_state","unsupported_version","unauthorized","invalid_epoch","timeout","codec_error","audio_unavailable","internal_error")
FOCUS=enum("focused","ducked","lost_transient","lost","unavailable")
ROUTE=enum("speaker","wired_headphones","bluetooth","earpiece","usb","other","unknown")

# Required and optional fields; conditionals handled below.
RULES={
    Kind.HELLO:(BOTH,{"role":enum("host","phone"),"versions":literal(["1.0"]),
                      "capabilities":literal(["speaker.opus"]),"nonce":nonce,"name":string(64)},{}),
    Kind.AUTH_STATUS:(BOTH,{"status":enum("pending","approved","denied")},{"reason":AUTH_REASON}),
    Kind.SELECT:(HOST,config,{}),
    Kind.START:(HOST,{**identity,"seq0":literal(0),"ts0":literal(0)},{}),
    Kind.START_ACK:(PHONE,{**identity,"accepted":flag},{"reason":START_REASON}),
    Kind.STOP:(HOST,{**identity,"reason":STOP_REASON},{}),
    Kind.STOP_ACK:(PHONE,identity,{}),
    Kind.PING:(BOTH,{"token":u32},{}),
    Kind.PONG:(BOTH,{"token":u32},{}),
    Kind.STATS:(PHONE,{"epoch":epoch,"buffered_ms":integer(0,250),"underruns":safe,
                       "dropped_frames":safe,"last_seq":lambda x:x is None or u32(x),
                       "rendered_samples":safe,"muted":flag,"focus_state":FOCUS,"route":ROUTE},{}),
    Kind.SET_BITRATE:(HOST,{"epoch":epoch,"bitrate":bitrate},{}),
    Kind.BITRATE_ACK:(PHONE,{"epoch":epoch,"accepted":flag,"bitrate":bitrate},{}),
    Kind.ERROR:(BOTH,{"code":ERROR_CODE,"fatal":flag},{"detail":string(256)}),
    Kind.CLOSE:(BOTH,{"reason":CLOSE_REASON},{})
}

def validate(kind,body,role):
    if not isinstance(body,dict):
        raise ProtocolError("not a control object")
    if kind==Kind.SELECT_ACK:
        accepted=body.get("accepted")
        roles=PHONE
        required={"accepted":flag,**(config if accepted is True else {})}
        optional={} if accepted is True else {"reason":SELECT_REASON}
    else:
        if kind not in RULES:
            raise ProtocolError("not a control kind")
        roles,required,optional=RULES[kind]
    if role not in roles or not required.keys()<=body.keys() or not body.keys()<=required.keys()|optional.keys():
        raise ProtocolError("unexpected direction or fields")
    for key,value in body.items():
        if not (required.get(key) or optional[key])(value):
            raise ProtocolError("invalid field: "+key)
    if kind==Kind.HELLO and body["role"]!=role:
        raise ProtocolError("HELLO role mismatch")
    if kind==Kind.START_ACK and body["accepted"] and "reason" in body:
        raise ProtocolError("reason on accepted start")
    return body

def control(kind,seq,body,role):
    validate(kind,body,role)
    frame=Frame(int(kind),0,seq,0,json.dumps(body,ensure_ascii=False,separators=(",",":"),allow_nan=False).encode("utf-8"))
    encode(frame)
    return frame

def parse(frame,role):
    if frame.kind==Kind.AUDIO:
        if role!="host":
            raise ProtocolError("uplink prohibited")
        encode(frame)
        return None
    encode(frame)
    return validate(frame.kind,decode_control(frame.payload),role)
