"""Multi-frame libopus regression with deterministic stereo PCM; reference only."""
import ctypes as c
import ctypes.util
import math
import unittest
from protocol.reference import Frame, Decoder, encode
from simulator.transport import Pipe

RATE = 48000
CHANNELS = 2
OPUS_APPLICATION_AUDIO = 2049
OPUS_SET_BITRATE_REQUEST = 4002
OPUS_GET_LOOKAHEAD_REQUEST = 4027

def library():
    lib=c.CDLL(ctypes.util.find_library("opus") or "libopus.so.0")
    lib.opus_encoder_create.argtypes=[c.c_int,c.c_int,c.c_int,c.POINTER(c.c_int)]
    lib.opus_encoder_create.restype=c.c_void_p
    lib.opus_encoder_ctl.argtypes=[c.c_void_p,c.c_int]
    lib.opus_encoder_ctl.restype=c.c_int
    lib.opus_encode.argtypes=[c.c_void_p,c.POINTER(c.c_int16),c.c_int,c.POINTER(c.c_ubyte),c.c_int]
    lib.opus_encode.restype=c.c_int
    lib.opus_encoder_destroy.argtypes=[c.c_void_p]
    lib.opus_decoder_create.argtypes=[c.c_int,c.c_int,c.POINTER(c.c_int)]
    lib.opus_decoder_create.restype=c.c_void_p
    lib.opus_decode.argtypes=[c.c_void_p,c.c_char_p,c.c_int,c.POINTER(c.c_int16),c.c_int,c.c_int]
    lib.opus_decode.restype=c.c_int
    lib.opus_decoder_destroy.argtypes=[c.c_void_p]
    return lib

def signal(index, channel):
    # Exact same reference PCM before encoding, distinct channel frequency content.
    frequencies=((440,880),(660,1320))[channel]
    return int(9000*math.sin(2*math.pi*frequencies[0]*index/RATE) +
               3000*math.sin(2*math.pi*frequencies[1]*index/RATE))

def correlation(x,y):
    return sum(a*b for a,b in zip(x,y))/math.sqrt(sum(a*a for a in x)*sum(b*b for b in y))

def rms(x):
    return math.sqrt(sum(a*a for a in x)/len(x))

class AudioRegression(unittest.TestCase):
    def test_stereo_duration_channel_integrity_over_fragmented_stream(self):
        lib=library()
        for frame_ms,bitrate in ((20,128000),(10,96000)):
            with self.subTest(frame_ms=frame_ms,bitrate=bitrate):
                error=c.c_int()
                encoder=lib.opus_encoder_create(RATE,CHANNELS,OPUS_APPLICATION_AUDIO,c.byref(error))
                self.assertTrue(encoder)
                try:
                    self.assertEqual(error.value,0)
                    self.assertEqual(lib.opus_encoder_ctl(encoder,OPUS_SET_BITRATE_REQUEST,c.c_int(bitrate)),0)
                    delay=c.c_int()
                    self.assertEqual(lib.opus_encoder_ctl(encoder,OPUS_GET_LOOKAHEAD_REQUEST,c.byref(delay)),0)
                    self.assertGreaterEqual(delay.value,0)
                    decoder=lib.opus_decoder_create(RATE,CHANNELS,c.byref(error))
                    self.assertTrue(decoder)
                    try:
                        self.assertEqual(error.value,0)
                        self.run_profile(lib,encoder,decoder,delay.value,frame_ms,bitrate)
                    finally:
                        lib.opus_decoder_destroy(decoder)
                finally:
                    lib.opus_encoder_destroy(encoder)

    def run_profile(self,lib,encoder,decoder,delay,frame_ms,bitrate):
        frame_samples=RATE*frame_ms//1000
        frame_count=2000//frame_ms
        pcm_total=frame_count*frame_samples
        source=[signal(i,ch) for i in range(pcm_total) for ch in range(CHANNELS)]
        packets=[]
        output=[]
        wire_decoder=Decoder()
        pipe=Pipe(seed=117,capacity=4128,max_write=71,max_read=37,bytes_per_tick=149,stall_ticks=(2,3,4))
        for seq in range(frame_count):
            start=seq*frame_samples*CHANNELS
            pcm=(c.c_int16*(frame_samples*CHANNELS))(*source[start:start+frame_samples*CHANNELS])
            encoded=(c.c_ubyte*1275)()
            n=lib.opus_encode(encoder,pcm,frame_samples,encoded,1275)
            self.assertGreater(n,0)
            self.assertLessEqual(n,1275)
            packet=bytes(encoded[:n])
            original=Frame(7,1,seq,seq*frame_samples,packet)
            wire=encode(original)
            offset=0
            received=[]
            for _ in range(2000):
                offset+=pipe.write(wire[offset:])
                received.extend(wire_decoder.feed(pipe.read()))
                pipe.advance()
                if offset==len(wire) and not pipe.queue:
                    break
            self.assertEqual(received,[original])
            packets.append(n)
            # Exercise actual decoder on the delivered raw packet.
            payload=received[0].payload
            decoded=(c.c_int16*(frame_samples*CHANNELS))()
            self.assertEqual(lib.opus_decode(decoder,payload,len(payload),decoded,frame_samples,0),frame_samples)
            output.extend(decoded)
        wire_decoder.finish()
        self.assertEqual(len(output),len(source))
        self.assertLessEqual(pipe.peak,pipe.capacity)
        # Opus has algorithmic lookahead. Ignore warm-up and tail, align by encoder-reported delay.
        start=RATE//10
        end=pcm_total-delay-RATE//10
        self.assertGreater(end,start)
        reference=[[source[i*2+ch] for i in range(start,end)] for ch in (0,1)]
        actual=[[output[(i+delay)*2+ch] for i in range(start,end)] for ch in (0,1)]
        for ch in (0,1):
            same=correlation(reference[ch],actual[ch])
            cross=abs(correlation(reference[1-ch],actual[ch]))
            gain=rms(actual[ch])/rms(reference[ch])
            self.assertGreater(same,0.8)
            self.assertLess(cross,0.2)
            self.assertGreater(gain,0.5)
            self.assertLess(gain,1.5)
            print(f"reference opus {frame_ms}ms {bitrate}bit/s ch={ch} correlation={same:.4f} cross={cross:.4f} rms_ratio={gain:.4f} delay={delay}")
        print(f"reference opus frames={frame_count} samples/channel={pcm_total} payload_bytes={sum(packets)} peak_pipe_bytes={pipe.peak}")
