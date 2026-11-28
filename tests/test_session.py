import unittest
import random
from protocol.reference import Frame, Decoder, ProtocolError, encode
from protocol.candidate import Kind as K, control, parse, validate, U32, SAFE
from protocol.session import Session, Retry
from simulator.transport import Pipe

CONFIG=dict(stream=1,codec="opus",rate=48000,channels=2,bitrate=128000,frame_ms=20,buffer_ms=60)
def hello(role):
    return dict(role=role,versions=["1.0"],capabilities=["speaker.opus"],
                nonce="a"*32,name=role)
def identity(epoch=1):
    return dict(stream=1,epoch=epoch)
def start(epoch=1):
    return {**identity(epoch),"seq0":0,"ts0":0}
def stats(epoch=1,focus="focused"):
    return dict(epoch=epoch,buffered_ms=60,underruns=0,dropped_frames=0,last_seq=None,
                rendered_samples=0,muted=False,focus_state=focus,route="speaker")

class Pair:
    def __init__(self,secure=True,bonded=True,onboarding=True,remembered=False):
        args=dict(secure=secure,bonded=bonded,onboarding=onboarding,remembered=remembered)
        self.host=Session("host",**args)
        self.phone=Session("phone",**args)
        self.now=0
        self.seed=0

    def transfer(self,source,target,frame):
        wire=encode(frame)
        pipe=Pipe(seed=self.seed,capacity=67,max_read=19,max_write=23,bytes_per_tick=31)
        self.seed+=1
        d=Decoder()
        offset=0
        received=[]
        for _ in range(10000):
            offset+=pipe.write(wire[offset:])
            received.extend(d.feed(pipe.read()))
            pipe.advance()
            if offset==len(wire) and not pipe.queue:
                break
        d.finish()
        assert received==[frame]
        target.receive(received[0],self.now)

    def send(self,role,kind,body):
        source,target=(self.host,self.phone) if role=="host" else (self.phone,self.host)
        frame=source.make(kind,body)
        self.transfer(source,target,frame)
        return frame

    def both_hello(self):
        self.send("host",K.HELLO,hello("host"))
        self.send("phone",K.HELLO,hello("phone"))

    def authorize(self):
        self.both_hello()
        self.host.grant_local()
        self.phone.grant_local()
        self.send("host",K.AUTH_STATUS,{"status":"pending"})
        self.send("phone",K.AUTH_STATUS,{"status":"approved"})
        self.send("host",K.AUTH_STATUS,{"status":"approved"})

    def select(self):
        self.authorize()
        self.send("host",K.SELECT,CONFIG)
        self.send("phone",K.SELECT_ACK,{"accepted":True,**CONFIG})

    def stream(self):
        self.select()
        self.send("host",K.START,start())
        self.send("phone",K.START_ACK,{**identity(),"accepted":True})

    def audio(self,seq,ts):
        self.transfer(self.host,self.phone,self.host.send_audio(seq,ts,b"abc"))

class SchemaTests(unittest.TestCase):
    def test_all_control_messages(self):
        fixtures=[
            (K.HELLO,hello("host"),"host"),(K.AUTH_STATUS,{"status":"approved"},"phone"),
            (K.SELECT,CONFIG,"host"),(K.SELECT_ACK,{"accepted":True,**CONFIG},"phone"),
            (K.SELECT_ACK,{"accepted":False,"reason":"invalid_config"},"phone"),
            (K.START,start(),"host"),(K.START_ACK,{**identity(),"accepted":True},"phone"),
            (K.STOP,{**identity(),"reason":"idle"},"host"),(K.STOP_ACK,identity(),"phone"),
            (K.PING,{"token":U32},"phone"),(K.PONG,{"token":U32},"host"),
            (K.STATS,stats(),"phone"),(K.SET_BITRATE,{"epoch":1,"bitrate":96000},"host"),
            (K.BITRATE_ACK,{"epoch":1,"accepted":True,"bitrate":96000},"phone"),
            (K.ERROR,{"code":"bad_state","fatal":True},"host"),
            (K.CLOSE,{"reason":"user_disconnect"},"phone")]
        for k,b,r in fixtures:
            with self.subTest(k=k):
                self.assertEqual(parse(control(k,0,b,r),r),b)
                with self.assertRaises(ProtocolError):
                    validate(k,{**b,"unexpected":True},r)
                for key in b:
                    if key not in ("reason","detail"):
                        with self.assertRaises(ProtocolError):
                            validate(k,{x:v for x,v in b.items() if x!=key},r)

    def test_strict_ranges_and_unicode(self):
        for key,value in [("bitrate",128),("bitrate",256001),("bitrate",True),("frame_ms",30),
                          ("channels",1),("buffer_ms",151),("stream",True)]:
            with self.subTest(key=key,value=value),self.assertRaises(ProtocolError):
                validate(K.SELECT,{**CONFIG,key:value},"host")
        for name in ["é"*33,chr(0xd800)]:
            with self.assertRaises(ProtocolError):
                validate(K.HELLO,{**hello("host"),"name":name},"host")
        for n in (-1,SAFE+1,True):
            with self.assertRaises(ProtocolError):
                validate(K.STATS,{**stats(),"rendered_samples":n},"phone")

    def test_direction_and_ack(self):
        for k,b,r in [(K.SELECT,CONFIG,"phone"),(K.STATS,stats(),"host"),
                      (K.SELECT_ACK,{"accepted":False,**CONFIG},"phone"),
                      (K.START_ACK,{**identity(),"accepted":True,"reason":"unavailable"},"phone")]:
            with self.assertRaises(ProtocolError):
                validate(k,b,r)
        with self.assertRaises(ProtocolError):
            parse(Frame(7,1,0,0,b"x"),"phone")

    def test_seeded_schema_mutations(self):
        rng=random.Random(12345)
        keys=list(CONFIG)
        for _ in range(5000):
            key=rng.choice(keys)
            bad=rng.choice([None,True,False,[],{},-1,2**64,"invalid"])
            with self.assertRaises(ProtocolError):
                validate(K.SELECT,{**CONFIG,key:bad},"host")

class SessionTests(unittest.TestCase):
    def test_end_to_end_fragmented_full_lifecycle(self):
        p=Pair()
        p.stream()
        p.audio(0,0)
        p.audio(1,960)
        p.audio(4,3840)
        p.send("phone",K.STATS,stats())
        p.send("host",K.SET_BITRATE,{"epoch":1,"bitrate":96000})
        self.assertEqual(p.host.selected["bitrate"],128000)
        p.send("phone",K.BITRATE_ACK,{"epoch":1,"accepted":False,"bitrate":128000})
        p.send("host",K.SET_BITRATE,{"epoch":1,"bitrate":96000})
        p.send("phone",K.BITRATE_ACK,{"epoch":1,"accepted":True,"bitrate":96000})
        self.assertEqual(p.phone.selected["bitrate"],96000)
        old=p.phone.generation
        p.send("host",K.STOP,{**identity(),"reason":"reconfigure"})
        self.assertGreater(p.phone.generation,old)
        p.send("phone",K.STOP_ACK,identity())
        p.send("host",K.START,start(2))
        p.send("phone",K.START_ACK,{**identity(2),"accepted":True})
        p.audio(0,0)
        self.assertEqual(p.phone.next_ts,960)
        p.send("host",K.CLOSE,{"reason":"user_disconnect"})
        self.assertEqual(p.host.state,"closed")
        self.assertEqual(p.phone.state,"closed")

    def test_fail_closed_on_security_or_consent(self):
        for opts in [dict(secure=False),dict(bonded=False),dict(onboarding=False)]:
            p=Pair(**opts)
            p.both_hello()
            with self.assertRaises(ProtocolError):
                p.host.grant_local()
            self.assertEqual(p.host.state,"closed")
        p=Pair()
        p.both_hello()
        with self.assertRaises(ProtocolError):
            p.send("host",K.AUTH_STATUS,{"status":"approved"})
        self.assertEqual(p.host.state,"closed")

    def test_unauthorized_audio_select_and_denial(self):
        p=Pair()
        p.both_hello()
        with self.assertRaises(ProtocolError):
            p.phone.receive(Frame(7,1,0,0,b"x"),0)
        self.assertEqual(p.phone.state,"closed")
        p=Pair()
        p.both_hello()
        with self.assertRaises(ProtocolError):
            p.send("host",K.SELECT,CONFIG)
        p=Pair()
        p.both_hello()
        p.send("phone",K.AUTH_STATUS,{"status":"denied","reason":"user_denied"})
        self.assertEqual(p.host.state,"closed")

    def test_audio_before_ack_and_after_stop(self):
        p=Pair()
        p.select()
        p.send("host",K.START,start())
        with self.assertRaises(ProtocolError):
            p.audio(0,0)
        p=Pair()
        p.stream()
        p.send("host",K.STOP,{**identity(),"reason":"idle"})
        with self.assertRaises(ProtocolError):
            p.phone.receive(Frame(7,1,0,0,b"x"),0)

    def test_mismatched_ack_and_old_epoch(self):
        p=Pair()
        p.authorize()
        p.send("host",K.SELECT,CONFIG)
        with self.assertRaises(ProtocolError):
            p.send("phone",K.SELECT_ACK,{"accepted":True,**CONFIG,"bitrate":96000})
        p=Pair()
        p.stream()
        p.send("host",K.STOP,{**identity(),"reason":"idle"})
        p.send("phone",K.STOP_ACK,identity())
        with self.assertRaises(ProtocolError):
            p.send("host",K.START,start())

    def test_keepalive_deadlines_and_rtt(self):
        p=Pair()
        p.authorize()
        p.host.advance(2000)
        p.phone.advance(2000)
        p.now=2000
        self.assertTrue(p.host.keepalive_due())
        p.send("host",K.PING,{"token":1})
        p.now=2050
        p.phone.advance(2050)
        p.host.advance(2050)
        p.send("phone",K.PONG,{"token":1})
        self.assertEqual(p.host.rtt,50)
        with self.assertRaises(ProtocolError):
            p.host.advance(8050)
        s=Session("phone")
        s.advance(2999)
        with self.assertRaises(ProtocolError):
            s.advance(3000)

    def test_control_sequence_and_audio_timeline(self):
        p=Pair()
        p.stream()
        p.audio(0,0)
        with self.assertRaises(ProtocolError):
            p.phone.receive(Frame(7,1,0,0,b"x"),0)
        p=Pair()
        p.both_hello()
        with self.assertRaises(ProtocolError):
            p.phone.receive(control(K.PING,99,{"token":1},"host"),0)

    def test_retry_cancel_stable_and_cap(self):
        r=Retry(719)
        r.enable()
        generation,due=r.schedule(0)
        self.assertFalse(r.fire(generation,due-1))
        self.assertTrue(r.fire(generation,due))
        for _ in range(20):
            token,t=r.schedule(0)
            self.assertLessEqual(t,15000)
        r.cancel()
        self.assertFalse(r.fire(token,t))
        r.enable()
        self.assertIsNone(r.schedule(0,listening=False))
        r.schedule(0)
        r.stable(30000)
        self.assertEqual(r.attempt,0)

    def test_focus_loss_blocks_host_audio(self):
        p=Pair()
        p.stream()
        p.send("phone",K.STATS,stats(focus="lost"))
        with self.assertRaises(ProtocolError):
            p.audio(0,0)

    def test_ack_deadlines_and_missing_pong_with_other_traffic(self):
        p=Pair()
        p.authorize()
        p.send("host",K.SELECT,CONFIG)
        with self.assertRaises(ProtocolError):
            p.host.advance(3000)
        p=Pair()
        p.stream()
        p.send("host",K.SET_BITRATE,{"epoch":1,"bitrate":96000})
        with self.assertRaises(ProtocolError):
            p.host.advance(3000)
        p=Pair()
        p.authorize()
        p.send("host",K.PING,{"token":1})
        # Receiving valid other traffic cannot hide a missing PONG.
        p.now=5000
        p.phone.advance(5000)
        p.send("phone",K.PING,{"token":2})
        with self.assertRaises(ProtocolError):
            p.host.advance(6000)

    def test_random_illegal_preapproval_messages_fail_closed(self):
        rng=random.Random(222)
        for _ in range(500):
            p=Pair()
            p.both_hello()
            k,body=rng.choice([(K.SELECT,CONFIG),(K.START,start()),(K.STOP,{**identity(),"reason":"idle"}),
                              (K.SET_BITRATE,{"epoch":1,"bitrate":96000})])
            frame=control(k,1,body,"host")
            with self.assertRaises(ProtocolError):
                p.phone.receive(frame,0)
            self.assertEqual(p.phone.state,"closed")

if __name__=="__main__":
    unittest.main()
