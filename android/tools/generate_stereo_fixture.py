"""Generate Android-specific deterministic Opus regression fixture with libopus 1.5.2."""
import ctypes as c
import ctypes.util
import math
from pathlib import Path

lib = c.CDLL(ctypes.util.find_library("opus"))
lib.opus_get_version_string.restype = c.c_char_p
assert lib.opus_get_version_string() == b"libopus 1.5.2"
lib.opus_encoder_create.argtypes = [c.c_int,c.c_int,c.c_int,c.POINTER(c.c_int)]
lib.opus_encoder_create.restype = c.c_void_p
lib.opus_encoder_ctl.restype = c.c_int
lib.opus_encode.argtypes = [c.c_void_p,c.POINTER(c.c_int16),c.c_int,c.POINTER(c.c_ubyte),c.c_int]
lib.opus_encode.restype = c.c_int
lib.opus_encoder_destroy.argtypes = [c.c_void_p]
error = c.c_int()
handle = lib.opus_encoder_create(48000,2,2049,c.byref(error))
assert handle and error.value == 0
packets = []
try:
    for request,value in [(4002,96000),(4006,0),(4010,5),(4022,2)]:
        assert lib.opus_encoder_ctl(c.c_void_p(handle),c.c_int(request),c.c_int(value)) == 0
    for frame in range(8):
        pcm = (c.c_int16*1920)(*[int(12000*math.sin(2*math.pi*f*(960*frame+i)/48000))
                                  for i in range(960) for f in (440,660)])
        buf = (c.c_ubyte*1275)()
        n = lib.opus_encode(handle,pcm,960,buf,1275)
        assert n == 240
        packets.append(bytes(buf[:n]).hex())
finally:
    lib.opus_encoder_destroy(handle)
dest = Path(__file__).resolve().parents[1]/"app/src/androidTest/assets/opus-stereo-tones-8.hex"
dest.write_text("\n".join(packets)+"\n",encoding="ascii")
print(dest)
