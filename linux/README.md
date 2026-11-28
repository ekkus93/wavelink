# WaveLink Linux

Early Phase 1 scaffold; not an installable audio product. No microphone implementation. Build/test from this directory with Rust 1.88.0: `cargo test --locked --workspace`, `cargo clippy --locked --workspace --all-targets -- -D warnings`, `cargo fmt --all -- --check`.

Core holds platform-independent protocol and audio policy. The daemon will exclusively own Bluetooth, audio and state. CLI and future Tauri desktop use versioned local IPC only. Current daemon deliberately exits nonzero instead of advertising a working service. Current framing tests are local fixtures, not canonical cross-language fixtures. See docs/PHASE_1_LINUX_TODO.md.

No runtime system changes, sockets, pairing or audio capture occur in this scaffold. Hardware security remains unverified.
