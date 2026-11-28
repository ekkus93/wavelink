# Reference audio integrity evidence — 2026-11-28

Exact integration commit: b30fa6c604db70d8c5d1b66cb4ee07214560439b
CI: https://github.com/ekkus93/wavelink/actions/runs/46196487025 — success, both jobs.
Command: python3 -m unittest discover -s tests -v — 14 tests passed.
Artifact IDs: 15284066565 (candidate-framing-b30fa6c604db70d8c5d1b66cb4ee07214560439b); 15283767062 (reference-b30fa6c604db70d8c5d1b66cb4ee07214560439b).

Each profile encodes two seconds (96,000 samples/channel) of synthetic distinct stereo tones via actual libopus, passes raw Opus frames through the deterministic byte stream and decodes them. Alignment uses reported encoder lookahead 312 samples; compare trimmed steady state, not lossy sample equality.

| Profile | Frames | L/R correlation (rounded) | Cross correlation L/R | RMS gain L/R | Peak simulated pipe bytes |
|---|---:|---|---|---|---:|
| Balanced 20 ms 128000 bit/s | 100 | 1.0000 / 1.0000 | 0.0001 / 0.0002 | 1.0004 / 0.9978 | 333 |
| Low latency 10 ms 96000 bit/s | 200 | 0.9999 / 0.9999 | 0.0009 / 0.0004 | 1.0000 / 0.9996 | 144 |

Exact PCM duration/channel count, Opus packet bounds and wire bytes verified in reference harness. Not actual Android AudioTrack, PipeWire, hardware latency, independent production codecs, adaptive jitter/drift or throughput proof. These remain open.

Candidate framing job again used Android 477957425304de8a3df5502482b720e62c59d29c and Linux 55369814ab7901d850838667ac4399dee0dc75db, not their later branch heads.
