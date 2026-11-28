"""Reference sample timeline and queue policy, not a production audio engine.

Generation/epoch are local async-work tags, never additional wire fields.
The queue holds frame descriptors, not decoded PCM. Timing is virtual.
"""
from collections import deque
from dataclasses import dataclass

RATE = 48000
HARD_MS = 250
NORMAL_MS = 200
MAX_PLC_MS = 60
MASK = 0xffffffff

@dataclass(frozen=True)
class Slot:
    generation: int
    epoch: int
    seq: int
    timestamp: int
    concealed: bool

class Playout:
    def __init__(self, frame_ms=20, target_ms=60):
        if frame_ms not in (10,20) or not 30 <= target_ms <= 150:
            raise ValueError("unsupported profile")
        self.frame_ms=frame_ms
        self.samples=RATE*frame_ms//1000
        self.target_frames=(target_ms+frame_ms-1)//frame_ms
        self.normal_frames=NORMAL_MS//frame_ms
        self.hard_frames=HARD_MS//frame_ms
        self.generation=0
        self.epoch=0
        self.active=False
        self.queue=deque()
        self.peak_frames=0
        self.plc_frames=0
        self.resyncs=0
        self.underruns=0
        self.started=False
        self.next_seq=0
        self.next_ts=0

    def _flush(self):
        self.queue.clear()
        self.started=False

    def connect(self):
        self.generation+=1
        self.epoch=0
        self.active=False
        self._flush()
        return self.generation

    def start(self, generation, epoch):
        if generation != self.generation or self.active or not self.epoch < epoch <= MASK:
            return False
        self._flush()
        self.epoch=epoch
        self.active=True
        self.next_seq=0
        self.next_ts=0
        self.peak_frames=0
        self.plc_frames=0
        self.resyncs=0
        self.underruns=0
        return True

    def stop(self, generation, epoch):
        if not self.active or (generation,epoch)!=(self.generation,self.epoch):
            return False
        self.active=False
        self._flush()
        return True

    def receive(self, generation, epoch, seq, timestamp):
        if not self.active or (generation,epoch)!=(self.generation,self.epoch):
            return False
        if not 0 <= seq <= MASK or not 0 <= timestamp <= 0xffffffffffffffff:
            return False
        delta=(seq-self.next_seq)&MASK
        if delta >= 0x80000000 or timestamp != self.next_ts+delta*self.samples:
            return False
        if delta*self.frame_ms > MAX_PLC_MS or len(self.queue)+delta+1 > self.normal_frames:
            # Local policy: discard buffered backlog and re-anchor. Never allocate per huge gap.
            self._flush()
            self.resyncs+=1
        else:
            for i in range(delta):
                self.queue.append(Slot(generation,epoch,(self.next_seq+i)&MASK,
                                       self.next_ts+i*self.samples,True))
                self.plc_frames+=1
        self.queue.append(Slot(generation,epoch,seq,timestamp,False))
        self.next_seq=(seq+1)&MASK
        self.next_ts=timestamp+self.samples
        self.peak_frames=max(self.peak_frames,len(self.queue))
        assert len(self.queue)<=self.hard_frames
        return True

    def render(self):
        if not self.active:
            return None
        if not self.started:
            if len(self.queue)<self.target_frames:
                return None
            self.started=True
        if not self.queue:
            self.underruns+=1
            self.started=False
            return None
        return self.queue.popleft()

    def valid_completion(self, slot):
        """Check again at sink handoff, after potentially asynchronous decoding."""
        return self.active and (slot.generation,slot.epoch)==(self.generation,self.epoch)


class DriftModel:
    """Fixed-point 10 ms fluid-queue model, not a resampler or timing measurement.

    Source produces at nominal rate, output device consumes at sink_ppm.
    Correction changes modeled input sample consumption by at most 500 ppm.
    All quantities use millionths of a sample, avoiding float integration error.
    """
    UNIT=1000000
    BASE=480
    LIMIT=500

    def __init__(self, sink_ppm, target_ms=60):
        if not -500 <= sink_ppm <= 500 or not 30 <= target_ms <= 150:
            raise ValueError("outside modeled range")
        self.sink_ppm=sink_ppm
        self.target=target_ms*48*self.UNIT
        self.capacity=HARD_MS*48*self.UNIT
        self.buffer=self.target
        self.pending=0
        self.correction=0
        self.min_buffer=self.buffer
        self.max_buffer=self.buffer
        self.underrun=0
        self.dropped=0

    def tick(self, deliver=True):
        self.pending+=self.BASE*self.UNIT
        if deliver:
            self.buffer+=self.pending
            self.pending=0
            if self.buffer>self.capacity:
                self.dropped+=self.buffer-self.capacity
                self.buffer=self.capacity
        # Bound sender backlog as well; no unbounded accumulation in a stall.
        sender_cap=100*48*self.UNIT
        if self.pending>sender_cap:
            self.dropped+=self.pending-sender_cap
            self.pending=sender_cap
        # Account for this tick's incoming nominal samples before proportional control.
        error=(self.buffer-self.target-self.BASE*self.UNIT)//self.UNIT
        self.correction=max(-self.LIMIT,min(self.LIMIT,error*4))
        consumption=self.BASE*(self.UNIT+self.sink_ppm+self.correction)
        if consumption>self.buffer:
            self.underrun+=1
            self.buffer=0
        else:
            self.buffer-=consumption
        self.min_buffer=min(self.min_buffer,self.buffer)
        self.max_buffer=max(self.max_buffer,self.buffer)
        return self.buffer
