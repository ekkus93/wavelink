import unittest
from simulator.playout import Playout, DriftModel, MASK

class PlayoutTests(unittest.TestCase):
    def test_prebuffer_and_order(self):
        p=Playout()
        g=p.connect()
        self.assertTrue(p.start(g,1))
        for seq in range(3):
            self.assertTrue(p.receive(g,1,seq,seq*960))
            if seq<2:
                self.assertIsNone(p.render())
        self.assertEqual([p.render().seq for _ in range(3)],[0,1,2])
        self.assertIsNone(p.render())
        self.assertEqual(p.underruns,1)

    def test_plc_boundary_and_reanchor(self):
        for frame_ms in (10,20):
            with self.subTest(frame_ms=frame_ms):
                p=Playout(frame_ms,30)
                g=p.connect()
                p.start(g,1)
                n=60//frame_ms
                self.assertTrue(p.receive(g,1,0,0))
                self.assertTrue(p.receive(g,1,n+1,(n+1)*p.samples))
                self.assertEqual(p.plc_frames,n)
                self.assertEqual([x.concealed for x in p.queue],[False]+[True]*n+[False])
                next_seq=2*n+3
                self.assertTrue(p.receive(g,1,next_seq,next_seq*p.samples))
                self.assertEqual(p.resyncs,1)
                self.assertEqual([x.seq for x in p.queue],[next_seq])

    def test_duplicate_backward_and_bad_timestamps(self):
        p=Playout()
        g=p.connect()
        p.start(g,1)
        self.assertTrue(p.receive(g,1,0,0))
        for seq,ts in [(0,0),(1,0),(1,961),(MASK,0),(0x80000001,0)]:
            self.assertFalse(p.receive(g,1,seq,ts))
        self.assertEqual(len(p.queue),1)
        self.assertTrue(p.receive(g,1,1,960))

    def test_sequence_wrap_and_huge_gap_without_allocation(self):
        p=Playout()
        g=p.connect()
        p.start(g,1)
        # Advance via legal forward gaps, avoiding half-range ambiguity.
        for absolute in (0x7fffffff,0xfffffffe,0xffffffff,0x100000000):
            self.assertTrue(p.receive(g,1,absolute&MASK,absolute*960))
        self.assertEqual(p.queue[-1].seq,0)
        self.assertEqual(p.next_seq,1)
        self.assertLessEqual(p.peak_frames,p.normal_frames)

    def test_burst_queue_bound(self):
        for frame_ms in (10,20):
            p=Playout(frame_ms,60)
            g=p.connect()
            p.start(g,1)
            for seq in range(10000):
                self.assertTrue(p.receive(g,1,seq,seq*p.samples))
                self.assertLessEqual(len(p.queue)*frame_ms,200)
            self.assertGreater(p.resyncs,0)

    def test_stop_reconnect_reject_stale_completions(self):
        p=Playout()
        g=p.connect()
        self.assertFalse(p.receive(g,1,0,0))
        self.assertTrue(p.start(g,1))
        for seq in range(3):
            p.receive(g,1,seq,seq*960)
        old=p.render()
        self.assertTrue(p.valid_completion(old))
        self.assertFalse(p.start(g,2))
        self.assertTrue(p.stop(g,1))
        self.assertFalse(p.valid_completion(old))
        self.assertFalse(p.start(g,1))
        self.assertTrue(p.start(g,2))
        self.assertFalse(p.receive(g,1,1,960))
        self.assertFalse(p.valid_completion(old))
        for seq in range(3):
            p.receive(g,2,seq,seq*960)
        second=p.render()
        self.assertEqual((second.epoch,second.seq),(2,0))
        new=p.connect()
        self.assertFalse(p.valid_completion(second))
        self.assertFalse(p.start(g,3))
        self.assertTrue(p.start(new,1))
        self.assertFalse(p.receive(g,1,0,0))
        self.assertFalse(p.valid_completion(old))

class DriftTests(unittest.TestCase):
    def test_accelerated_three_hours_at_each_extreme(self):
        ticks=3*60*60*100
        for ppm in (-500,500):
            m=DriftModel(ppm)
            for _ in range(ticks):
                m.tick()
            self.assertEqual(m.underrun,0)
            self.assertEqual(m.dropped,0)
            self.assertLessEqual(abs(m.correction),500)
            self.assertLess(abs(m.buffer-m.target),150*m.UNIT)
            self.assertLess(m.max_buffer-m.min_buffer,150*m.UNIT)
            print(f"virtual drift sink_ppm={ppm} ticks={ticks} correction_ppm={m.correction} min_ms={m.min_buffer/m.UNIT/48:.3f} max_ms={m.max_buffer/m.UNIT/48:.3f}")

    def test_seeded_delivery_bursts_and_stall_bound(self):
        import random
        for ppm in (-500,0,500):
            m=DriftModel(ppm)
            rng=random.Random(719)
            for i in range(60000):
                # Every third tick arrives, randomized extra early deliveries, never reorder bytes.
                m.tick(deliver=(i%3==2 or rng.randrange(5)==0))
            self.assertEqual(m.underrun,0)
            self.assertEqual(m.dropped,0)
            self.assertLessEqual(m.max_buffer,m.capacity)
            for _ in range(200):
                m.tick(deliver=False)
            self.assertGreater(m.underrun,0)
            self.assertGreater(m.dropped,0)
            self.assertLessEqual(m.pending,100*48*m.UNIT)
            for _ in range(1000):
                m.tick()
            self.assertLessEqual(m.buffer,m.capacity)
            self.assertLessEqual(abs(m.correction),500)
