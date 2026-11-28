# WaveLink Linux — Claude Code hardware and completion handoff

Date: 2026-11-28. Agent 2 branch: ralph/wavelink-linux. Owner plans to complete the remaining work locally with Claude Code, real Linux computer and Android phone. Do not merge branches or begin Phase 2 without authorization. Preserve original Phase 1 specifications and file ownership; coordinate the final shared contract with Agent 1/3.

## Source architecture now in place

- linux/core: bounded binary framing, incremental decoder and writer, strict bounded UTF-8 JSON (duplicate keys rejected, integer-only, depth limit), candidate control schema, control sequence, internal HostSession, HostWire candidate driver, PCM ring, encoded queue and route/profile primitives; versioned local IPC request/reply codec.
- linux/opus: native system libopus RAII worker codec, actual 10/20 ms stereo tests, Agent 3 pinned real Opus fixture. Ubuntu 24.04 CI uses libopus 1.4 provisionally; no final pinned codec strategy.
- linux/engine: nonblocking transport-independent host loop, real JSON handshake/approval/SELECT/START/STOP, keepalive, bounded frame writer and encoded packet queue, real Opus; tests with a private UnixStream pair.
- linux/platform: native C PipeWire thread-loop Audio/Sink adapter wrapped by Rust Sink and lock-free PCM ring, native BlueZ existing-device snapshot, SDP lookup and high-security nonblocking RFCOMM socket candidate, LiveSession connecting native sink to engine and Opus. Native graph test uses private PipeWire/WirePlumber and simulated phone, not Android or radio.
- linux/daemon and cli: functioning owner-only Unix socket, SO_PEERCRED UID check, single instance flock, XDG preferences with restrictive atomic persistence, versioned CLI status/profile/custom/auto_route/reconnect/shutdown. Backend commands intentionally return backend_unavailable; daemon does NOT yet own the LiveSession worker. No automatic auth or fake metrics.
- linux/desktop: Tauri 2 native source and React 19/MUI TypeScript web UI, five screens, local fonts, shared pinned token snapshot, system/light/dark themes, real daemon IPC preferences/status and disabled unavailable backend actions. Web build tested; native shell compilation, lockfiles, tray, real discovery/approval UI and packaging remain.
- packaging/debian: development daemon/CLI DEB build script and systemd user unit. Not a complete release package.

## Verified and outstanding evidence

- Prior verified all-green Linux head 1f9c8d1a75efb395a088ee66a95b96cf1d009bdd, CI https://github.com/ekkus93/wavelink/actions/runs/46197125412 (initial Rust tests and separate RFComm/PipeWire spikes).
- At e84aed10cf1c797e68b16aca727c9301d637c6ea, CI https://github.com/ekkus93/wavelink/actions/runs/46199313290: 31 ordinary Rust tests passed (24 core, shared framing, engine peer, 3 codec, host pipeline, native invalid address). Clippy and compilation passed; daemon smoke passed; web build and separate feasibility jobs green. Overall CI failed rustfmt and native graph fake-peer duplicate approval. The subsequent c7a0b635d25e5bdd341a0fd058bfd22a69eeb0a2 fixes those diffs and simulator duplicate approval; inspect its exact CI and current head, not older evidence. Do not claim physical tests from any CI.
- Agent 3 proposed integer bits/sec, flattened SELECT_ACK, exact reason enums. Agent 2 agrees and candidate parser implements them. Integration notes at docs/linux/INTEGRATION_CONTRACT.md and Agent 3 docs/PHASE_1_COORDINATION.md. Confirm latest agreed contract and use exact shared fixtures before enabling physical peer exchange. Android has moved from kbps to provisional bits/sec as of integration checkpoint.

## Local bring-up

On Debian 13 or Ubuntu 24.04 amd64 install build-essential pkg-config libopus-dev libpipewire-0.3-dev libbluetooth-dev libglib2.0-dev pipewire pipewire-bin wireplumber bluez dbus and appropriate Rust/Tauri/Node dependencies. Rust workspace pinned 1.88.0; Tauri separately resolves its own toolchain/dependencies. Run as ordinary user except installing packages.

    cd linux
    cargo fmt --all -- --check
    cargo clippy --locked --workspace --all-targets -- -D warnings
    cargo test --locked --workspace
    cargo build --locked --workspace
    bash tests/daemon-smoke.sh
    dbus-run-session -- bash tests/native-graph.sh

The graph tests require an isolated runtime directory; do not inject synthetic audio into a normal user session. The separate exact PCM graph test: make -C spikes/pipewire && dbus-run-session -- bash spikes/pipewire/check.sh. The RFComm spike: make -C spikes/rfcomm check, then see docs/linux/RFCOMM_FEASIBILITY.md for physical invocation.

Desktop web: cd linux/desktop; npm install; npm run build. Generate and commit package lock and native Cargo lock after checking dependencies/MSRV. Start daemon, then npm run tauri dev. Native shell currently unverified; ensure WebKitGTK dependencies, local Tauri icons and CSP/ACL. Do not add shell or arbitrary filesystem capability to webview. For package smoke run packaging/debian/build.sh from repo; install only development package if appropriate.

## Highest-value next implementation: one real connection

1. Confirm actual BlueZ/PipeWire/WirePlumber versions, BR/EDR adapter and Android listening service UUID. Pair through visible OS UI with matching numeric confirmation. Use RFComm spike as unprivileged user; confirm Bonded property (may be absent on older BlueZ), BT_SECURITY_HIGH, authenticated/encrypted link and identity. Capture sanitized evidence; no insecure fallback. Probe is not app authorization. If direct SDP/connect fails, investigate BlueZ Profile1 client FD handoff with RequireAuthentication/Authorization. Do not hardcode channel or depend on bluetoothctl in production.
2. Add daemon backend worker thread owning native platform adapters and LiveSession<File>, with bounded commands/events and generation IDs. Use platform::devices() as existing-device snapshot; implement timed Adapter1 StartDiscovery/StopDiscovery, explicit pairing and adapter selection. rfcomm_candidate() returns a nonblocking socket only after bond/high-security checks, but caller MUST additionally obtain/verify authenticated first-use identity and explicit local consent. Do not pass true to Engine::new based on display name, simple click-through or simulator. Generate per-socket nonce from OS RNG. SDP currently blocks; add bounded cancellation/timeout or worker isolation.
3. On verified transport create Engine, wrap LiveSession, poll on worker frequently (1–5 ms) using local monotonic clock. On Hello present actual peer identity and explicit approval, then authorize only after local decision; wait for phone approval, send select, wait for accepted SELECT_ACK, start, wait for START_ACK. LiveSession creates WaveLink Speaker sink only after START_ACK. Publish real backend state and sink state to IPC; do not fabricate telemetry. On disconnect/error remove sink and close transport; explicit disconnect cancels retry. On stop/ACK flush previous epoch before new start. Verify Android receiver with same agreed fixtures. No mic, no Wi-Fi/Internet.
4. Test actual system sound settings selecting WaveLink Speaker, browser/VLC output, known stereo audio on phone. Implement actual default routing and restore with ownership-aware RouteClaim; explicit opt-in only. Wire volume/mute/test sound to PipeWire, no double gain, test tone only to WaveLink. Handle session restart and missing services; report actual formats and delay components. Real latency/soak/reconnect in HARDWARE_VALIDATION.md.
5. Wire device list, pairing/authorize/connect/forget, state and stats to daemon/GUI; finish persisted bond-bound peer identities, revocation, retry/backoff, service enable/disable with explicit consent, tray and diagnostic export. Keep socket trust boundaries and GUI no direct radio ownership. Finish .deb desktop build and fresh OS smoke.

## Known implementation gaps to review rather than assume safe

- LiveSession ring timestamp currently conservative approximate (now minus 60 ms); add real per-buffer timestamps and prove combined queue age. Ring overflow or worker poll gap aborts; verify graph recovery on real hardware. Format fixed S16LE 48k FL/FR and rejects renegotiation mismatch; add documented conversion/format handling.
- HostWire and Engine require serialized owner; local approval currently can be called twice if caller misbehaves; guard local/remote approval idempotence and denial frame flush before close. Verify control priority, coalesced events, focus-loss STOP/ACK/restart, adaptive bitrate, reconnect generation and bounded write stalls. Engine currently counts drops per epoch and lacks full telemetry.
- Daemon IPC currently one request/connection, no events and per-read timeout rather than total deadline. Add client SO_PEERCRED/endpoint ownership verification, bounded concurrency, total deadlines, stable error IDs, malformed-input fuzz. Preferences default safe but peer store, XDG_STATE_HOME, migration, autostart controls and cross-UID tests incomplete.
- Native C ABI build is AMD64 Linux focused, native SDP candidate and PipeWire adapter compiled but actual hardware not verified. Review C cleanup/FFI lifetime, monotonic clock, device name sanitization, socket key size/verification, security provenance and backend lifecycle. No unsafe fallback to low security.
- Tauri native build, actual rendered UI/accessibility/tray, local Material Symbols icons, font notices and lockfiles not verified. UI is currently status/settings capable with hardware controls disabled because daemon has no backend. Do not describe it as fully functional.

Use docs/PHASE_1_LINUX_TODO.md as task tracker; preserve unchecked gates until verified. H01–H17 physical results remain NOT RUN.

## Follow-up: daemon connection ownership and discovery

Agent 2 implemented additional hardware-independent code on 2026-11-28 after the initial handoff:

- Native BlueZ adapter enumeration, bounded BR/EDR discovery lease, explicit OS-agent pairing, and matching adapter + peer address identity. The daemon owns these operations on a bounded worker queue; desktop discovery/selection and CLI invoke the same IPC.
- Daemon worker now owns the actual LiveSession/Engine lifecycle (HELLO, explicit matching local approval, remote approval, SELECT, START, focus-loss STOP, disconnect); the injected private-socket worker test proves HELLO and SELECT gating. The production connector open_verified intentionally returns security_validation_required until the physical authenticated link and bond evidence and shared contract are confirmed. No physical connection or stored authorization is simulated as successful.
- Generation-aware retry policy with deterministic fake-clock tests, exponential backoff/jitter, cancellation, fallback deadline and stale generation rejection. Not yet connected to the physical reconnect worker.
- Versioned authorized-peer store with strict limits, normalized adapter/phone identity, opaque bond-incarnation identifier, revocation and atomic 0600 storage; forget wired. Creation and automatic approval remain unavailable until a platform verifier can provide an actual stable bond-incarnation proof. Do not substitute a MAC or display name for proof.
- Diagnostics excludes device identities. IPC uses total per-request deadlines, not a per-byte timeout. The new daemon worker test exercises explicit matching peer approval before SELECT.
- Exact checkpoint dd54147c1aeec606fc4aa9474ab97d29412a6313 passed all four Linux jobs: https://github.com/ekkus93/wavelink/actions/runs/46201042704. At 17b17e6f843b6376ad6a51a2ad5e5c7e8091f332 the Rust job reported 40 ordinary tests passed, native graph, daemon smoke and package build; formatting was the remaining Rust check failure, corrected subsequently. Check exact current head for final status.

Still open: native connector security/bond proof, real radio, verified persistent approval creation/reconciliation, retry worker integration, PipeWire default routing/volume/mute/test tone, adaptive profile changes, robust event delivery, systemd autostart consent, native Tauri build and packaging/target OS validation. No task is marked complete merely because some implementation exists. Preserve release gates and finish those with real evidence; no Phase 2 or merge without owner approval.
