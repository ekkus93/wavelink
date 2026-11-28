# WaveLink Linux

Early Phase 1 scaffold; not an installable audio product. No microphone implementation. Build/test from this directory with Rust 1.88.0: `cargo test --locked --workspace`, `cargo clippy --locked --workspace --all-targets -- -D warnings`, `cargo fmt --all -- --check`.

Core holds platform-independent protocol and audio policy. The daemon will exclusively own Bluetooth, audio and state. CLI and future Tauri desktop use versioned local IPC only. Current daemon deliberately exits nonzero instead of advertising a working service. Current framing tests are local fixtures, not canonical cross-language fixtures. See docs/PHASE_1_LINUX_TODO.md.

No runtime system changes, sockets, pairing or audio capture occur in this scaffold. Hardware security remains unverified.

## Implemented development primitives

- Strict binary header, bounded incremental decoder and partial writer; pinned Agent 3 positive framing corpus.
- Typed host authorization/config/epoch state machine; internal events only, no wire JSON handshake yet.
- Preallocated SPSC PCM ring, age-bounded encoded queue, profile and route ownership primitives.
- System libopus ABI wrapper and real stereo codec tests; provisional Ubuntu library 1.4. Combined in-memory fragmented simulated receiver test.
- Native RFComm/SDP and PipeWire isolated graph feasibility probes (not production adapters); see docs/linux/RFCOMM_FEASIBILITY.md and PIPEWIRE_FEASIBILITY.md. PipeWire test proves exact 9600 synthetic stereo frames in CI.

Install libopus-dev for workspace builds. Additional probe dependencies documented separately. Daemon/CLI remain scaffolds; there is no desktop GUI, package or working radio stream yet. See Linux TODO for exact evidence and remaining requirements.
