# Deterministic transport benchmark

From repository root:
- python3 -m simulator.benchmark --ticks 20000
- python3 -m simulator.benchmark --ticks 20000 --bytes-per-tick 8 --stall-from 3000 --stall-ms 500

The benchmark injects deterministic synthetic bytes in legal speaker frames, tracks exact delivery, sequence/timestamp monotonicity, unsent drops and queue peaks, and sends reverse heartbeat-shaped traffic independently. The final incomplete frames are reported separately rather than counted as corruption. Reverse delivery ticks are not measured RTT. This is a virtual throughput smoke and not an Opus decode, production sender deadline implementation, real-time soak or physical RFCOMM benchmark. Use the real Linux/Android adapters and physical H04 procedure for release evidence.
