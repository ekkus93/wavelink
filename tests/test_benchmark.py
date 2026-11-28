import unittest
from simulator.benchmark import run

class BenchmarkTests(unittest.TestCase):
    def test_deterministic_nominal(self):
        a=run(ticks=5000)
        b=run(ticks=5000)
        self.assertEqual(a,b)
        self.assertEqual(a["dropped_unsent_frames"],0)
        self.assertGreater(a["received_frames"],240)
        self.assertLessEqual(a["peak_forward_bytes"],4128)
        self.assertGreater(a["reverse_delivery_count"],0)

    def test_congestion_stall_bounded(self):
        a=run(ticks=5000,bytes_per_tick=8,stall_from=1000,stall_ms=500)
        self.assertGreater(a["dropped_unsent_frames"],0)
        self.assertLessEqual(a["peak_forward_bytes"],4128)
        self.assertLessEqual(a["peak_reverse_bytes"],4128)
        self.assertLessEqual(a["received_frames"],a["completed_writes"])
        self.assertLessEqual(a["incomplete_at_end"],2)
