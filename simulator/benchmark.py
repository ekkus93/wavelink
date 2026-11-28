"""Deterministic duplex throughput/RTT bench. Virtual time, not physical radio data."""
import argparse
import json
import random
import struct
from simulator.transport import Duplex, Disconnected
from protocol.reference import Frame, Decoder, encode

def run(seed=719, ticks=20000, bytes_per_tick=64, frame_ms=20, stall_from=None, stall_ms=0):
    if not 1<=ticks<=3600000 or frame_ms not in (10,20):
        raise ValueError("invalid benchmark duration or profile")
    if not 1<=bytes_per_tick<=65536 or stall_ms<0 or stall_ms>ticks:
        raise ValueError("invalid transport limit")
    stalls=range(stall_from,stall_from+stall_ms) if stall_from is not None else ()
    d=Duplex(seed=seed,capacity=4128,max_read=97,max_write=83,
             bytes_per_tick=bytes_per_tick,stall_ticks=stalls)
    rng=random.Random(seed)
    forward=Decoder()
    reverse=Decoder()
    # Only one in-flight frame and a single latest unsent frame; no unbounded queue.
    current=None
    pending=None
    offset=0
    reply=None
    reply_offset=0
    sent_tick=None
    sent_payload=0
    received_payload=0
    dropped=0
    seq=0
    rtts=[]
    sent_frames=0
    received_frames=0
    last_seq=-1
    # Payload is synthetic deterministic bench data, not Opus. Keep it within AUDIO bounds.
    def body(n):
        return struct.pack(">I",n)+bytes((n+i)&255 for i in range(316))
    def start_frame(n):
        return encode(Frame(7,1,n,n*frame_ms*48,body(n)))
    for tick in range(ticks):
        if tick%frame_ms==0:
            if pending is not None:
                dropped+=1
            pending=(seq,tick)
            seq+=1
        if current is None and pending is not None:
            n,born=pending
            pending=None
            if tick-born>100:
                dropped+=1
            else:
                current=start_frame(n)
                offset=0
        if current is not None:
            offset+=d.host_to_phone.write(current[offset:])
            if offset==len(current):
                sent_frames+=1
                sent_payload+=320
                current=None
        for f in forward.feed(d.host_to_phone.read()):
            assert f.kind==7 and f.sequence>last_seq and f.timestamp==f.sequence*frame_ms*48
            assert f.payload==body(f.sequence)
            last_seq=f.sequence
            received_frames+=1
            received_payload+=len(f.payload)
        # Independent reverse direction carries one heartbeat at a time.
        if reply is None and sent_tick is None and tick%200==0:
            token=rng.randrange(2**32)
            reply=encode(Frame(10,0,len(rtts),0,('{"token":%d}'%token).encode()))
            reply_offset=0
            sent_tick=tick
        if reply is not None:
            reply_offset+=d.phone_to_host.write(reply[reply_offset:])
            if reply_offset==len(reply):
                reply=None
        for f in reverse.feed(d.phone_to_host.read()):
            assert f.kind==10 and f.sequence==len(rtts)
            # This is reverse delivery time, not round trip. No synthetic RTT claim.
            rtts.append(tick-sent_tick)
            sent_tick=None
        d.advance()
    return dict(seed=seed,virtual_ms=ticks,frame_ms=frame_ms,bytes_per_tick=bytes_per_tick,
                generated_frames=seq,completed_writes=sent_frames,received_frames=received_frames,
                sent_payload_bytes=sent_payload,received_payload_bytes=received_payload,
                dropped_unsent_frames=dropped,peak_forward_bytes=d.host_to_phone.peak,
                peak_reverse_bytes=d.phone_to_host.peak,reverse_delivery_max_ms=max(rtts,default=None),
                reverse_delivery_count=len(rtts),
                incomplete_at_end=int(current is not None)+int(pending is not None),
                scope="deterministic virtual transport; payload is not Opus; no RF or measured RTT")

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--seed",type=int,default=719)
    ap.add_argument("--ticks",type=int,default=20000)
    ap.add_argument("--bytes-per-tick",type=int,default=64)
    ap.add_argument("--frame-ms",type=int,choices=(10,20),default=20)
    ap.add_argument("--stall-from",type=int)
    ap.add_argument("--stall-ms",type=int,default=0)
    args=ap.parse_args()
    print(json.dumps(run(args.seed,args.ticks,args.bytes_per_tick,args.frame_ms,args.stall_from,args.stall_ms),sort_keys=True,indent=2))

if __name__=="__main__":
    main()
