import unittest
from protocol.reference import Frame, Decoder
from simulator.sender import Sender, Stall

def audio(seq):
    return Frame(7,1,seq,seq*960,b"a"*100)
def ping(seq=0):
    return Frame(10,0,seq,0,b'{"token":1}')

class SenderTests(unittest.TestCase):
    def test_partial_frame_cannot_be_preempted_by_control(self):
        sender=Sender()
        out=bytearray()
        def short(data):
            n=min(7,len(data))
            out.extend(data[:n])
            return n
        sender.enqueue(audio(0),0)
        sender.step(0,short)
        sender.enqueue(audio(1),1)
        sender.enqueue(ping(),1)
        for t in range(1,100):
            sender.step(t,short)
            if not sender.pending_bytes:
                break
        decoder=Decoder()
        frames=list(decoder.feed(out))
        decoder.finish()
        self.assertEqual(frames,[audio(0),ping(),audio(1)])

    def test_aged_audio_drops_keep_sequence_and_timestamp(self):
        sender=Sender()
        sender.enqueue(audio(0),0)
        sender.enqueue(audio(1),20)
        sender.enqueue(audio(2),40)
        sender.enqueue(audio(3),120)
        sender.enqueue(ping(),120)
        out=bytearray()
        def write(data):
            out.extend(data)
            return len(data)
        while sender.pending_bytes:
            sender.step(121,write)
        decoder=Decoder()
        self.assertEqual(list(decoder.feed(out)),[ping(),audio(2),audio(3)])
        decoder.finish()
        self.assertEqual(sender.dropped,2)

    def test_exact_stall_deadline_closes_partial_stream(self):
        s=Sender()
        s.enqueue(audio(0),0)
        self.assertEqual(s.step(0,lambda data:5),5)
        s.enqueue(ping(),1)
        self.assertEqual(s.step(499,lambda data:0),0)
        with self.assertRaises(Stall):
            s.step(500,lambda data:0)
        self.assertTrue(s.closed)
        self.assertEqual(s.pending_bytes,0)
        with self.assertRaises(Stall):
            s.enqueue(audio(1),501)

    def test_queue_caps_and_control_refusal(self):
        s=Sender()
        for seq in range(10000):
            s.enqueue(audio(seq),0)
            self.assertLessEqual(len(s.audio),s.MAX_AUDIO)
        for seq in range(s.MAX_CONTROL):
            s.enqueue(ping(seq),0)
        with self.assertRaises(BufferError):
            s.enqueue(ping(),0)
        self.assertEqual(len(s.control),s.MAX_CONTROL)
        self.assertLessEqual(s.peak_bytes,s.MAX_AUDIO*132+s.MAX_CONTROL*4128)

    def test_cancel_abandons_partial_and_queued_frames(self):
        s=Sender()
        s.enqueue(audio(0),0)
        s.step(0,lambda data:1)
        s.enqueue(audio(1),1)
        s.close()
        self.assertEqual(s.pending_bytes,0)
        self.assertEqual(Sender().pending_bytes,0)

    def test_stop_barrier_preserves_partial_but_drops_unsent_audio(self):
        s=Sender()
        out=bytearray()
        def write(data):
            n=min(11,len(data))
            out.extend(data[:n])
            return n
        s.enqueue(audio(0),0)
        s.step(0,write)
        s.enqueue(audio(1),1)
        stop=Frame(8,0,0,0,b'{"stream":1,"epoch":1,"reason":"idle"}')
        s.enqueue(stop,2)
        self.assertEqual(s.dropped,1)
        with self.assertRaises(BufferError):
            s.enqueue(audio(2),3)
        with self.assertRaises(BufferError):
            s.resume_audio()
        for t in range(3,100):
            s.step(t,write)
            if not s.pending_bytes:
                break
        d=Decoder()
        self.assertEqual(list(d.feed(out)),[audio(0),stop])
        d.finish()
        s.resume_audio() # test-only equivalent of STOP_ACK and next START_ACK
        s.enqueue(audio(0),101)
