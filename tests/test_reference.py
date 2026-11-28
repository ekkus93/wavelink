import ctypes
import ctypes.util
import json
from pathlib import Path
import random
import struct
import unittest

from protocol.reference import Decoder, Frame, ProtocolError, encode, seq_after
from simulator.transport import Pipe, Duplex, Disconnected

ROOT = Path(__file__).resolve().parents[1]
VECTORS = json.loads((ROOT / "protocol/fixtures/v1.json").read_text())["vectors"]
def raw(v):
    return bytes.fromhex(v["frame_hex"])

def frame(v):
    return Frame(v["type"], v["stream"], v["sequence"], v["timestamp"], bytes.fromhex(v["payload_hex"]))

class Framing(unittest.TestCase):
    def test_every_header_split(self):
        for v in VECTORS:
            for split in range(33):
                with self.subTest(v=v["name"], split=split):
                    d = Decoder()
                    wire = raw(v)
                    self.assertEqual(list(d.feed(wire[:split])) + list(d.feed(wire[split:])), [frame(v)])
                    d.finish()
                    self.assertEqual(encode(frame(v)), wire)

    def test_coalescing(self):
        d = Decoder()
        self.assertEqual(list(d.feed(b"".join(map(raw, VECTORS)))), list(map(frame, VECTORS)))
        d.finish()

    def test_bounds(self):
        for kind, stream, payload in [(7, 1, b"x"*1275), (10, 0, b'{"x":"' + b'x'*4088 + b'"}')]:
            f = Frame(kind, stream, 0, 0, payload)
            self.assertEqual(list(Decoder().feed(encode(f))), [f])
            with self.assertRaises(ProtocolError):
                encode(Frame(kind, stream, 0, 0, payload+b"x"))

    def test_invalid_headers(self):
        original = raw(VECTORS[0])
        for offset, patch in [(0,b"X"),(4,b"\x02"),(5,b"\x01"),(6,b"\x11"),
                              (7,b"\x01"),(8,b"\xff"*4),(12,b"\x00\x00\x00\x02"),
                              (20,b"\x01"),(28,b"\x01")]:
            d = Decoder()
            bad = original[:offset] + patch + original[offset+len(patch):]
            with self.subTest(offset=offset), self.assertRaises(ProtocolError):
                list(d.feed(bad))
            with self.assertRaises(ProtocolError):
                list(d.feed(original))

    def test_invalid_json(self):
        for payload in [b'{"x":1,"x":2}', b'{"x":"\xff"}', b'{"x":NaN}', b'[]',
                        b'{"x":' + b'['*8+b'0'+b']'*8+b'}']:
            wire = struct.pack(">4sBBBBIIIQI",b"WVLK",1,0,10,0,len(payload),0,0,0,0)+payload
            with self.subTest(payload=payload), self.assertRaises(ProtocolError):
                list(Decoder().feed(wire))

    def test_truncation(self):
        wire = raw(VECTORS[0])
        for i in range(1,len(wire)):
            d=Decoder()
            list(d.feed(wire[:i]))
            with self.assertRaises(ProtocolError):
                d.finish()

    def test_modular(self):
        self.assertTrue(seq_after(0, 0xffffffff))
        self.assertFalse(seq_after(0xffffffff,0))
        self.assertFalse(seq_after(0,0))
        self.assertFalse(seq_after(0x80000000,0))

    def test_seeded_mutations(self):
        rng=random.Random(2718)
        for _ in range(1000):
            data=bytearray(raw(rng.choice(VECTORS)))
            data[rng.randrange(len(data))] ^= rng.randint(1,255)
            d=Decoder()
            try:
                for i in range(0,len(data),13):
                    list(d.feed(data[i:i+13]))
                    self.assertLessEqual(len(d.pending),4096)
                d.finish()
            except ProtocolError:
                pass

class Transport(unittest.TestCase):
    def test_ordered_short_io(self):
        wire=b"".join(map(raw,VECTORS))
        for seed in range(10):
            pipe=Pipe(seed,capacity=41,max_write=13,max_read=17,bytes_per_tick=23,stall_ticks=range(2,8))
            d=Decoder()
            offset=0
            result=[]
            for _ in range(10000):
                offset+=pipe.write(wire[offset:])
                result.extend(d.feed(pipe.read()))
                pipe.advance()
                if offset==len(wire) and not pipe.queue:
                    break
            self.assertEqual(offset,len(wire))
            self.assertEqual(result,list(map(frame,VECTORS)))
            self.assertLessEqual(pipe.peak,41)
            d.finish()

    def test_disconnect_no_stale_bytes(self):
        duplex=Duplex(disconnect_tick=2)
        p=duplex.host_to_phone
        p.write(b"old")
        duplex.advance()
        duplex.advance()
        self.assertFalse(p.queue)
        with self.assertRaises(Disconnected):
            p.read()
        with self.assertRaises(Disconnected):
            p.write(b"old")
        self.assertEqual(Duplex().host_to_phone.read(),b"")

class Codec(unittest.TestCase):
    def test_real_opus_decodes(self):
        fixture=json.loads((ROOT/"protocol/fixtures/audio-v1.json").read_text())
        packet=bytes.fromhex(fixture["packet_hex"])
        lib=ctypes.CDLL(ctypes.util.find_library("opus") or "libopus.so.0")
        lib.opus_decoder_create.argtypes=[ctypes.c_int,ctypes.c_int,ctypes.POINTER(ctypes.c_int)]
        lib.opus_decoder_create.restype=ctypes.c_void_p
        lib.opus_decode.argtypes=[ctypes.c_void_p,ctypes.c_char_p,ctypes.c_int,ctypes.POINTER(ctypes.c_int16),ctypes.c_int,ctypes.c_int]
        lib.opus_decoder_destroy.argtypes=[ctypes.c_void_p]
        error=ctypes.c_int()
        decoder=lib.opus_decoder_create(48000,2,ctypes.byref(error))
        self.assertTrue(decoder)
        try:
            self.assertEqual(error.value,0)
            pcm=(ctypes.c_int16*1920)()
            self.assertEqual(lib.opus_decode(decoder,packet,len(packet),pcm,960,0),960)
            self.assertGreater(max(abs(x) for x in pcm),100)
        finally:
            lib.opus_decoder_destroy(decoder)

if __name__=="__main__":
    unittest.main()
