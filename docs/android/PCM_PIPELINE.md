# Android PCM pipeline primitives

Initial BoundedPcmQueue stores stereo 48 kHz PCM16 frames with a local monotonic arrival time and stream epoch. It defaults to <=200 ms capacity (hard maximum 250 ms), copies PCM at handoff, evicts old/unconsumed frames, rejects old epochs and clears on explicit reset. JVM tests cover capacity, age, copies, old epochs, wrap and frame size. It is a bounded handoff, not the final adaptive jitter buffer; clock drift/resampling and combined platform buffering still need verification.

AudioTrackSink uses USAGE_MEDIA, stereo PCM16 at 48 kHz, bounded platform buffer and nonblocking writes with a 500 ms no-progress deadline. All calls must be on a single owning playback worker; caller owns audio focus, cancellation/flush and stream epochs. No system volume or route manipulation. Route and underrun counters query platform state. It is not wired to user or radio yet; no playback can occur until the future service acquires focus and invokes it. Physical acoustic and focus behavior are unverified.

Next: connect the native decoder and these primitives in the worker, prebuffer/PLC and drift control, bounded cancellation and foreground service, then actual simulated transport and end-to-end PCM regression. Ensure total pending PCM (queue + AudioTrack) meets the latency budget rather than simply counting each component independently.
