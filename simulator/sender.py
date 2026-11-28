"""Independent sender queue reference. Virtual milliseconds, not production I/O."""
from collections import deque
from dataclasses import dataclass
from protocol.reference import encode

class Stall(ConnectionError):
    pass

@dataclass
class Pending:
    wire: bytes
    born_ms: int
    audio: bool
    offset: int=0

class Sender:
    MAX_AGE=100
    STALL_MS=500
    MAX_AUDIO=16
    MAX_CONTROL=16

    def __init__(self):
        self.audio=deque()
        self.control=deque()
        self.active=None
        self.last_ms=0
        self.last_progress=None
        self.closed=False
        self.audio_enabled=True
        self.dropped=0
        self.peak_bytes=0

    def _clock(self,now):
        if now<self.last_ms:
            raise ValueError("nonmonotonic time")
        self.last_ms=now
        if self.closed:
            raise Stall("closed")

    @property
    def pending_bytes(self):
        return (sum(len(p.wire) for p in self.audio)+
                sum(len(p.wire) for p in self.control)+
                (len(self.active.wire)-self.active.offset if self.active else 0))

    def _expire(self,now):
        while self.audio and now-self.audio[0].born_ms>self.MAX_AGE:
            self.audio.popleft()
            self.dropped+=1

    def enqueue(self,frame,now):
        self._clock(now)
        self._expire(now)
        wire=encode(frame)
        if frame.kind==7:
            if not self.audio_enabled:
                raise BufferError("audio blocked until fresh acknowledged START")
            if len(self.audio)>=self.MAX_AUDIO:
                self.audio.popleft()
                self.dropped+=1
            self.audio.append(Pending(wire,now,True))
        else:
            if len(self.control)>=self.MAX_CONTROL:
                raise BufferError("control queue full")
            if frame.kind==8:
                # STOP is a barrier: abandon unsent audio, preserve only bytes already started.
                self.audio_enabled=False
                self.dropped+=len(self.audio)
                self.audio.clear()
                if self.active and self.active.audio and self.active.offset==0:
                    self.active=None
                    self.dropped+=1
            self.control.append(Pending(wire,now,False))
        self.peak_bytes=max(self.peak_bytes,self.pending_bytes)

    def step(self,now,write):
        self._clock(now)
        self._expire(now)
        # Drop an active audio frame only if not a single byte was emitted.
        if (self.active and self.active.audio and self.active.offset==0
                and now-self.active.born_ms>self.MAX_AGE):
            self.active=None
            self.dropped+=1
        if self.active is None:
            queue=self.control if self.control else self.audio
            if not queue:
                self.last_progress=None
                return 0
            self.active=queue.popleft()
        if self.last_progress is None:
            self.last_progress=now
        # No progress for 500 ms: abandon socket; never retry partial bytes elsewhere.
        if now-self.last_progress>=self.STALL_MS:
            self.close()
            raise Stall("write progress timeout")
        p=self.active
        remaining=p.wire[p.offset:]
        n=write(remaining)
        if not isinstance(n,int) or not 0<=n<=len(remaining):
            self.close()
            raise ValueError("invalid write count")
        if n:
            self.last_progress=now
            p.offset+=n
            if p.offset==len(p.wire):
                self.active=None
                if not self.audio and not self.control:
                    self.last_progress=None
        return n

    def resume_audio(self):
        """Caller must observe STOP_ACK and fresh START_ACK before invoking."""
        if self.closed or self.active or self.control or self.audio:
            raise BufferError("previous epoch not drained")
        self.audio_enabled=True

    def close(self):
        self.closed=True
        self.audio.clear()
        self.control.clear()
        self.active=None
        self.last_progress=None
