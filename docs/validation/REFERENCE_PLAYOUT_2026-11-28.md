# Reference congestion, playout and drift evidence — 2026-11-28

Integration 67fcb512a5779294420a696e7ef34db4ed312a0a: https://github.com/ekkus93/wavelink/actions/runs/46197015131 success (22 reference tests).
Integration d48f1f59c206e17aaa589bd843e57074551cfad4: https://github.com/ekkus93/wavelink/actions/runs/46197108759 success (27 reference tests and pinned actual-platform framing tests).

Virtual clock test starts at a 60 ms target. Six total simulated hours, 1,080,000 ticks per extreme, 10 ms per tick.

| Sink offset | Final correction | Min buffer | Max buffer |
|---|---:|---:|---:|
| -500 ppm | +500 ppm | 60.000 ms | 62.604 ms |
| +500 ppm | -500 ppm | 57.417 ms | 60.000 ms |

No modeled underruns or drops in these two steady-clock tests. Seeded burst and long-stall cases tested separately (long stall intentionally incurs underrun and drop). 10,000 frame burst per receiver profile; reference buffer never exceeds 200 ms. Local generation/epoch guard rejects stale work across stop/restart/reconnect. Concealment descriptors limited to 60 ms; larger gaps re-anchor. Sender tests verify controls do not split partial frames, audio older than 100 ms expires with sequence/timestamp unchanged on surviving packets, a partial stream stalls at 500 ms and closes, bounded queue count and cancel/flush.

This is an independent reference model, not a production resampler or actual PCM PLC. Virtual time is not six hours of wall-clock playback. Queue lengths are sample or frame descriptors; physical CPU/RSS, real hardware playback, OS scheduler jitter and latency still untested. The candidate-framing job in both runs used Android 477957425304de8a3df5502482b720e62c59d29c and Linux 55369814ab7901d850838667ac4399dee0dc75db.
