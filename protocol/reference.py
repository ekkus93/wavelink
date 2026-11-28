"""Independent v1.0 framing oracle; not a production parser or full schema validator."""
import json
import struct
from dataclasses import dataclass

HEADER = struct.Struct(">4sBBBBIIIQI")
MAX_CONTROL = 4096
MAX_AUDIO = 1275
MAX_FRAME = HEADER.size + MAX_CONTROL

class ProtocolError(ValueError):
    pass

def unique_pairs(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ProtocolError("duplicate key")
        result[key] = value
    return result

def reject_constant(value):
    raise ProtocolError("nonfinite JSON")

def check_depth(value, depth=1):
    if isinstance(value, (dict, list)):
        if depth > 8:
            raise ProtocolError("nesting")
        for child in (value.values() if isinstance(value, dict) else value):
            check_depth(child, depth + 1)
    elif isinstance(value, float):
        # v1 messages use integer numbers only.
        raise ProtocolError("noninteger number")

def decode_control(payload):
    try:
        value = json.loads(payload.decode("utf-8", errors="strict"),
                           object_pairs_hook=unique_pairs,
                           parse_constant=reject_constant)
        if not isinstance(value, dict):
            raise ProtocolError("not object")
        check_depth(value)
        return value
    except (ValueError, RecursionError) as error:
        raise ProtocolError("invalid control JSON") from error

@dataclass(frozen=True)
class Frame:
    kind: int
    stream: int
    sequence: int
    timestamp: int
    payload: bytes

def parse_header(data):
    magic, major, minor, kind, flags, size, stream, seq, ts, reserved = HEADER.unpack(data)
    if magic != b"WVLK" or (major, minor) != (1, 0) or flags or reserved or not 1 <= kind <= 16:
        raise ProtocolError("invalid header")
    if kind == 7:
        if stream != 1 or not 1 <= size <= MAX_AUDIO:
            raise ProtocolError("invalid audio header")
    elif stream or ts or not 1 <= size <= MAX_CONTROL:
        raise ProtocolError("invalid control header")
    return kind, stream, seq, ts, size

def encode(frame):
    data = HEADER.pack(b"WVLK", 1, 0, frame.kind, 0, len(frame.payload),
                       frame.stream, frame.sequence, frame.timestamp, 0)
    parse_header(data)
    if frame.kind != 7:
        decode_control(frame.payload)
    return data + frame.payload

class Decoder:
    """One frame of internal buffering. Fatal errors latch until new socket."""
    def __init__(self):
        self.pending = bytearray()
        self.fields = None
        self.failed = False

    def feed(self, data):
        if self.failed:
            raise ProtocolError("decoder closed")
        view = memoryview(data)
        pos = 0
        try:
            while pos < len(view):
                target = HEADER.size if self.fields is None else self.fields[-1]
                take = min(target - len(self.pending), len(view) - pos)
                self.pending.extend(view[pos:pos + take])
                pos += take
                if len(self.pending) < target:
                    continue
                if self.fields is None:
                    self.fields = parse_header(self.pending)
                    self.pending.clear()
                else:
                    kind, stream, seq, ts, _ = self.fields
                    payload = bytes(self.pending)
                    self.pending.clear()
                    self.fields = None
                    if kind != 7:
                        decode_control(payload)
                    yield Frame(kind, stream, seq, ts, payload)
        except ProtocolError:
            self.failed = True
            self.pending.clear()
            self.fields = None
            raise

    def finish(self):
        if self.failed or self.pending or self.fields is not None:
            self.failed = True
            raise ProtocolError("truncated or failed stream")

def seq_after(candidate, previous):
    return 0 < ((candidate - previous) & 0xffffffff) < 0x80000000
