"""Reference endpoint reducer for candidate v1.0, isolated from platform APIs.

Synthetic security proof is injected by tests; never a real pairing verifier.
Both endpoints independently observe sent/received events. One owner serializes calls.
"""
from protocol.reference import ProtocolError, Frame
from protocol.candidate import Kind, parse, control, config, U32

class Session:
    def __init__(self, role, now=0, *, secure=False, bonded=False, onboarding=False, remembered=False):
        if role not in ("host","phone"):
            raise ValueError("invalid role")
        self.role=role
        self.peer="phone" if role=="host" else "host"
        self.link_ok=secure and bonded and (onboarding or remembered)
        self.local_consent=False
        self.state="hello"
        self.now=now
        self.connected_at=now
        self.last_rx=now
        self.last_ping=now
        self.deadline=now+3000
        self.hello=set()
        self.approved=set()
        self.control_seq={"host":0,"phone":0}
        self.selected=None
        self.pending=None
        self.epoch=0
        self.pending_epoch=None
        self.next_audio=0
        self.next_ts=0
        self.bitrate_pending=None
        self.ping={"host":None,"phone":None}
        self.rtt=None
        self.generation=1
        self.focus_lost=False
        self.flushes=0
        self.stopped=False

    def close(self):
        self.state="closed"
        self.generation+=1
        self.pending=None
        self.selected=None
        self.bitrate_pending=None
        self.ping={"host":None,"phone":None}
        self.deadline=None

    def fail(self,msg):
        self.close()
        raise ProtocolError(msg)

    def advance(self,now):
        if now<self.now:
            raise ValueError("nonmonotonic time")
        self.now=now
        if self.state=="closed":
            return
        outstanding=self.ping[self.role]
        if ((self.deadline is not None and now>=self.deadline) or now-self.last_rx>=6000
                or (outstanding is not None and now-outstanding[1]>=6000)):
            self.fail("session deadline")

    def grant_local(self):
        if not self.link_ok or self.state!="auth":
            self.fail("unverified local authorization")
        self.local_consent=True

    def make(self,kind,body):
        f=control(kind,self.control_seq[self.role],body,self.role)
        self.observe(f,self.role)
        return f

    def receive(self,frame,now):
        self.advance(now)
        self.observe(frame,self.peer)
        self.last_rx=now

    def observe(self,frame,role):
        if self.state=="closed":
            raise ProtocolError("closed")
        try:
            body=parse(frame,role)
            kind=Kind(frame.kind)
            if kind!=Kind.AUDIO:
                if frame.sequence!=self.control_seq[role]:
                    self.fail("control sequence")
                self.control_seq[role]=(frame.sequence+1)&U32
            self.apply(kind,body,role,frame)
        except ProtocolError:
            if self.state!="closed":
                self.close()
            raise

    def require(self,condition,msg):
        if not condition:
            self.fail(msg)

    def apply(self,k,b,role,f):
        if k==Kind.CLOSE or (k==Kind.ERROR and b["fatal"]):
            self.close()
            return
        if k==Kind.HELLO:
            self.require(self.state=="hello" and role not in self.hello,"duplicate or late HELLO")
            self.hello.add(role)
            if len(self.hello)==2:
                self.state="auth"
                self.deadline=self.now+60000
            return
        self.require(self.state!="hello","HELLO required")
        if k==Kind.PING:
            self.require(self.ping[role] is None,"duplicate outstanding ping")
            self.ping[role]=(b["token"],self.now)
            if role==self.role:
                self.last_ping=self.now
            return
        if k==Kind.PONG:
            other="phone" if role=="host" else "host"
            outstanding=self.ping[other]
            self.require(outstanding is not None and outstanding[0]==b["token"],"unexpected PONG")
            if other==self.role:
                self.rtt=self.now-outstanding[1]
            self.ping[other]=None
            return
        if k==Kind.AUTH_STATUS:
            self.require(self.state=="auth","late authorization")
            if b["status"]=="denied":
                self.close()
                return
            self.require(role not in self.approved,"authorization cannot regress")
            if b["status"]=="approved":
                if role==self.role:
                    self.require(self.link_ok and self.local_consent,"local security/consent missing")
                self.approved.add(role)
            if len(self.approved)==2:
                self.require(self.link_ok and self.local_consent,"unverified local link")
                self.state="authorized"
                self.deadline=None
            return
        self.require(len(self.approved)==2,"not authorized")
        if k==Kind.ERROR:
            return
        if k==Kind.SELECT:
            self.require(self.state in ("authorized","ready"),"SELECT state")
            self.pending=dict(b)
            self.state="select_ack"
            self.deadline=self.now+3000
        elif k==Kind.SELECT_ACK:
            self.require(self.state=="select_ack","unexpected SELECT_ACK")
            if b["accepted"]:
                self.require({key:b[key] for key in config}==self.pending,"config mismatch")
                self.selected=self.pending
            self.pending=None
            self.state="ready" if self.selected is not None else "authorized"
            self.deadline=None
        elif k==Kind.START:
            self.require(self.state=="ready" and b["epoch"]>self.epoch,"invalid START")
            self.pending_epoch=b["epoch"]
            self.state="start_ack"
            self.deadline=self.now+3000
        elif k==Kind.START_ACK:
            self.require(self.state=="start_ack" and b["epoch"]==self.pending_epoch,"unexpected START_ACK")
            # Epoch is consumed even if rejected (conservative retry policy).
            self.epoch=self.pending_epoch
            self.pending_epoch=None
            self.next_audio=0
            self.next_ts=0
            self.focus_lost=False
            self.state="streaming" if b["accepted"] else "ready"
            self.deadline=None
        elif k==Kind.AUDIO:
            self.require(self.state=="streaming","audio before START_ACK or after STOP")
            delta=(f.sequence-self.next_audio)&U32
            self.require(delta<0x80000000 and f.timestamp==self.next_ts+delta*self.selected["frame_ms"]*48,"audio timeline")
            self.next_audio=(f.sequence+1)&U32
            self.next_ts=f.timestamp+self.selected["frame_ms"]*48
        elif k==Kind.STOP:
            self.require(self.state=="streaming" and b["epoch"]==self.epoch and self.bitrate_pending is None,"STOP epoch/state or pending bitrate")
            self.bitrate_pending=None
            self.state="stop_ack"
            self.deadline=self.now+3000
            # Reference model invalidates work synchronously; actual engine must await flush barrier.
            self.generation+=1
            self.flushes+=1
        elif k==Kind.STOP_ACK:
            self.require(self.state=="stop_ack" and b["epoch"]==self.epoch,"STOP_ACK epoch/state")
            self.state="ready"
            self.deadline=None
        elif k==Kind.STATS:
            self.require(self.state=="streaming" and b["epoch"]==self.epoch,"stale STATS")
            self.focus_lost=b["focus_state"] in ("lost","lost_transient","unavailable")
        elif k==Kind.SET_BITRATE:
            self.require(self.state=="streaming" and b["epoch"]==self.epoch and self.bitrate_pending is None,"invalid bitrate transaction")
            self.bitrate_pending=b["bitrate"]
            self.deadline=self.now+3000
        elif k==Kind.BITRATE_ACK:
            self.require(self.state=="streaming" and b["epoch"]==self.epoch and self.bitrate_pending is not None,"unexpected bitrate ACK")
            expected=self.bitrate_pending if b["accepted"] else self.selected["bitrate"]
            self.require(b["bitrate"]==expected,"bitrate ACK mismatch")
            if b["accepted"]:
                self.selected={**self.selected,"bitrate":expected}
            self.bitrate_pending=None
            self.deadline=None
        else:
            self.fail("unhandled state")

    def send_audio(self,seq,ts,payload):
        if self.role!="host" or self.focus_lost:
            self.fail("local audio prohibited")
        frame=Frame(7,1,seq,ts,payload)
        self.observe(frame,self.role)
        return frame

    def keepalive_due(self):
        return self.state not in ("hello","closed") and self.now-self.last_ping>=2000 and self.ping[self.role] is None

class Retry:
    """Policy-only backoff, seeded jitter and explicit cancel generation."""
    def __init__(self,seed=0):
        import random
        self.rng=random.Random(seed)
        self.attempt=0
        self.generation=0
        self.enabled=False
        self.due=None

    def enable(self):
        self.generation+=1
        self.enabled=True
        self.attempt=0
        self.due=None

    def schedule(self,now,listening=True):
        if not self.enabled or not listening:
            return None
        base=min(15000,500*(2**min(self.attempt,5)))
        delay=min(15000,max(1,base+self.rng.randint(-base//10,base//10)))
        self.attempt+=1
        self.due=now+delay
        return self.generation,self.due

    def cancel(self):
        self.generation+=1
        self.enabled=False
        self.due=None

    def fire(self,generation,now,listening=True):
        if not (self.enabled and listening and generation==self.generation and self.due is not None and now>=self.due):
            return False
        self.due=None
        return True

    def stable(self,duration_ms):
        if duration_ms>=30000:
            self.attempt=0
