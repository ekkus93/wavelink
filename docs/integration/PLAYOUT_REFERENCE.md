# Independent playout reference and accelerated clock model

Run from root: python3 -m unittest discover -s tests -v.

The reference playout queue checks sequence/sample timeline, modular wrap, intentional gaps, bounded concealment descriptors (up to 60 ms), re-anchor on larger gaps or backlog, prebuffer, underrun, stop/start and stale asynchronous completion rejection. Generation and epoch tags are local work metadata, not new wire fields. The selected reference policy resets above 200 ms, more conservative than the normative hard 250 ms. No normative change, no requirement that production use this exact controller.

The separate fluid model uses integer millionths of a sample, 10 ms ticks, independent output clock offset +/-500 ppm and proportional correction clamped to +/-500 ppm. Tests run three virtual hours per extreme, plus seeded delivery bursts and extended stall. It models consumption and bounded queues; it does not implement real PCM interpolation, Opus PLC, jitter in OS scheduling, wall-clock latency, CPU/RSS profiling, or recovery across real AudioTrack/PipeWire. A long stall deliberately records underrun/drop; fresh session recovery is covered separately by the local generation test.

Reference evidence is independent of agent implementation; no actual platform or physical validation checkbox closes on this basis.
