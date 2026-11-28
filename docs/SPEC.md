# WaveLink — Product and engineering specification

Status: initial design baseline, 2026-11-28. License: Apache-2.0 (repository LICENSE).
Brand: WaveLink — Your sound. Untethered.
Design system: Midnight Resonance; see [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md).

## 1. Product purpose and scope

WaveLink turns an Android phone into an audio peripheral for a Linux PC without Internet, Wi-Fi, a cloud account, Android root, or a custom OS. The motivating use case is a computer without speakers or headphones in a coworking space. An installed Linux companion is required: the phone does not advertise as an ordinary A2DP sink or HFP headset. Do not depend on hidden Android APIs, privileged Bluetooth roles, or vendor hacks.

Phase 1 is an independently installable speaker product: arbitrary desktop application audio -> virtual PipeWire sink -> compressed Bluetooth Classic stream -> phone speaker. Phase 2 adds explicit microphone permission and bidirectional audio, using the same transport and protocol. Phase 1 MUST NOT request RECORD_AUDIO, publish a microphone node, or implement microphone capture. Wi-Fi/USB, Windows/macOS, LE Audio, equalizer, multi-host mixing, Play Store publication and remote control of arbitrary PC functions are outside the initial scope. No advertising, telemetry, subscriptions or network-dependent runtime assets.

## 2. Supported environments

| Component | Baseline |
|---|---|
| Android | Android 12/API 31+, Kotlin, Jetpack Compose Material 3; target/compile SDK selected and pinned at implementation time |
| Linux | Debian 13 and Ubuntu 24.04 amd64, BlueZ, PipeWire and WirePlumber; ordinary desktop user |
| Linux core | Rust workspace, stable pinned toolchain, separate per-user daemon and CLI |
| Desktop | Tauri 2, React 19, TypeScript, MUI with explicit Material 3 token mapping |
| Codec | libopus, 48 kHz stereo downlink, default 128 kbps and 20 ms frames |
| Transport | authenticated/encrypted Bluetooth Classic BR/EDR RFCOMM; no BLE audio |
| Packages | signed Android APK, amd64 Debian package; no root at runtime |

Reference physical targets: Beelink mini PC with working Classic Bluetooth adapter and Samsung Galaxy A54; verify actual installed OS, Android version, controller and desktop at test time. Do not infer their exact capabilities. Development/CI must use a transport simulator for hardware-independent tests. Linux ARM64 is optional later.

## 3. Normative requirements

- R01: First-run guided setup from both apps; explain why Nearby Devices access is required; user explicitly authorizes each computer. OS Bluetooth pairing and app authorization are distinct.
- R02: Android advertises a private WaveLink RFCOMM UUID using a secure server socket only during an explicitly enabled listening session; discoverability is time-limited. Linux discovers bonded or nearby phones, resolves the service and initiates the connection. At most one active host per phone and one active phone per daemon.
- R03: Once authenticated and negotiated, Linux presents a normal selectable PipeWire Audio/Sink named WaveLink Speaker, with stable node identity for that installation. Apps must not need a custom audio output plugin. Existing default output is not silently overridden: onboarding offers an explicit, initially suggested but unselected auto-route option. Remember the choice. Restore prior output only if WaveLink still owns the default and that target is available; do not override subsequent user choice.
- R04: Support 48 kHz stereo signed PCM at the audio boundary (convert negotiated PipeWire input format/rate/channel layout as needed); encode Opus with bounded queues, sequence/timestamp validation, jitter buffering, adaptive playout/drift correction and clean reset on reconnect. Mono downmix only when selected or imposed by hardware; report actual format. Phase 1 uses Opus in production; PCM may be used in isolated bench mode.
- R05: Android AudioTrack playback uses USAGE_MEDIA, streaming mode, audio focus and proper lifecycle handling; speaker is preferred when available, but Android routing remains OS-controlled. Do not forcibly redirect calls or ignore wired/Bluetooth headset routes; display actual route when observable.
- R06: Background and screen-off playback require an appropriate foreground service and persistent notification. Start listening from visible user action; comply with target SDK foreground service types/permissions, notification permission UX and background launch restrictions. Do not claim unattended restart after force stop or reboot. Stop releases sockets, audio resources and notification. Do not request battery optimization exemptions by default.
- R07: Retry transient failures with bounded exponential backoff; explicit disconnect/forget/stop cancels pending retries. Suspend on Bluetooth-off, sleep, focus loss or unavailable audio device. Never replay an old session's audio after reconnect. Provide manual retry and clear error reasons.
- R08: Separate Linux daemon, UI and CLI. UI close does not stop an active connection. User can exit/disconnect explicitly. systemd --user service supports login autostart preference, unprivileged runtime and restart-on-failure. CLI supports status, scan, pair/authorize, connect, disconnect, list/forget, profile, output selection, mute, test sound and diagnostic export; interactive consent still required.
- R09: No microphone permission, microphone control, or virtual source in Phase 1. Phase 2 is gated by explicit local permission and consent; never enabled by mere speaker connection. See PHASE_2_TODO.md.
- R10: Use shared Material 3 visual identity, locally bundled fonts/icons, accessibility, theme selection, real telemetry and actionable errors; see UI_UX and DESIGN_SYSTEM.
- R11: Record no PCM or microphone data by default. Logs contain state, counters, error codes, versions; redact addresses, identities and secrets from exported diagnostics by default.
- R12: Release packages work on fresh supported systems, include uninstall/upgrade/rollback instructions, preserve user preferences safely, and do not require terminal commands for ordinary GUI use after installation.

## 4. Architecture and ownership

Linux:
- BlueZ D-Bus adapter/device discovery and pairing via OS agent or a dedicated Agent1 implementation with visible confirmation. Resolve RFCOMM channel via SDP and connect using a secure socket; spike direct RFCOMM versus BlueZ client Profile1 as implementation alternatives. Select a supported unprivileged approach and record evidence before building UI on it. Do not shell out to bluetoothctl in production.
- Daemon owns connection state, authenticated peer store, codec, PipeWire, routing, counters and recovery. One serialized control state machine; separate audio/transport workers. No blocking I/O, allocation or mutex contention in real-time PipeWire process callback; bounded preallocated ring buffers and worker handoff.
- PipeWire sink receives application PCM. Format conversion/resampling occurs off callback as appropriate. No physical sink or loopback dependency. Sink availability and routing state are explicit. On transient reconnect, drain/drop current audio and temporarily suspend or retain silent sink; on terminal disconnect remove/unpublish or mark unavailable and restore opted-in route. Prove behavior on both distributions.
- Versioned per-user Unix domain IPC under XDG_RUNTIME_DIR with owner-only permissions and peer UID checks; no TCP listener. JSON request/reply/event schema with request IDs, size limits, version handshake and initial state snapshot. UI/CLI never directly own Bluetooth or audio resources.
- Store configuration in XDG_CONFIG_HOME/wavelink, persistent state in XDG_STATE_HOME/wavelink. Atomic write/rename, restrictive permissions and schema migration. Secrets never sent to UI/logs.

Android:
- Compose UI, state holder/ViewModel, repository, foreground service, transport, protocol, codec and audio engine modules. Service owns sockets/playout; configuration changes cannot duplicate sessions. Persist authorized bonded identities and preferences in private storage. Activity binds/observes and sends commands; service publishes immutable state.
- Secure listenUsingRfcommWithServiceRecord with fixed service UUID; request BLUETOOTH_CONNECT, BLUETOOTH_ADVERTISE and BLUETOOTH_SCAN only if needed for chosen workflow. Use OS permission/discoverability prompts. Use AudioTrack and native libopus via JNI (pin source/version and ABI artifacts). Do not assume Android MediaCodec accepts arbitrary Opus frames without container-specific details.
- Foreground service lifecycle and notification: explicit start, connected device/media playback types as applicable and verified against SDK; visible Stop/Disconnect and Mute actions. Respect Android audio focus and route changes, pause on transient focus loss as appropriate, reacquire only when allowed.
- Phone-side receiver only for Phase 1. Local volume means stream gain, independent of system media volume; provide mute and show system route. Linux sink volume uses PipeWire; do not apply the same gain twice. Local mute does not change Linux volume.

Shared:
- [PROTOCOL.md](PROTOCOL.md) governs framing, capabilities, flow control and version compatibility.
- Transport interface is asynchronous full-duplex ordered byte stream with cancellation, deadlines and close. Fake transport preserves ordered delivery and models fragmentation, short writes, stalls, disconnects and bandwidth; never pretend arbitrary packet loss/reordering on a healthy RFCOMM byte stream.
- Golden binary fixtures and cross-language compatibility tests are authoritative; version changes documented. All audio memory bounded. Session epochs invalidate stale work. Protocol parser treats peer input as untrusted.

## 5. Audio policies and targets

| Profile | Bitrate | Frame | Initial target buffer |
|---|---:|---:|---:|
| Economy | 64 kbps | 20 ms | 80 ms |
| Balanced (default) | 128 kbps | 20 ms | 60 ms |
| High quality | 192 kbps | 20 ms | 80 ms |
| Low latency | 96 kbps | 10 ms | 30 ms |
| Automatic | 64–192 kbps | 20 ms initially | adaptive 40–150 ms |
| Custom | 32–256 kbps | 10 or 20 ms | 30–150 ms |

Values are proposed engineering defaults, not measurements. Changing frame duration or channels requires stream restart and fresh negotiation; bitrate-only change may occur at frame boundary with acknowledged config. Default Opus application AUDIO; decoder handles loss concealment for intentionally skipped frames. A2DP quality or HFP-like performance is not guaranteed. Raw 48 kHz stereo 16-bit PCM is 1.536 Mbps; compressed payload default is 128 kbps plus framing and radio overhead. Do not equate Bluetooth PHY rate with usable throughput.

Queue age, not just length, bounds latency. Target sender pending audio <= 100 ms, receiver buffered audio <= 200 ms (hard limit 250 ms); if a reliable stream is irrecoverably backlogged, close/reset rather than assume already written bytes can be removed. Adaptive profile responds to queue age/underruns with hysteresis, not RSSI alone. Receiver clock drift handled via bounded adaptive resampling; no periodic unbounded buffer growth.

Latency: measure acoustic end-to-end on physical hardware; Balanced median <=150 ms, low latency median <=75 ms stretch goal, record p95/p99. UI reports estimated buffer/transport delay or RTT with clear labels, never a fabricated one-way acoustic measurement. Continuous playback 8 hours; reconnect within 5 s median after both endpoints available and already authorized, excluding OS pairing and user interaction. Hardware results may revise profile thresholds with documented evidence and approval; not silently downgrade gates.

## 6. Security and reliability

Use secure RFCOMM, require OS bonded peer, verify link authentication/encryption with platform evidence as available; prefer authenticated numeric comparison/MITM-protected pairing and refuse insecure socket fallback. Explicit app authorization tied to bonded identity, not display name. Show peer name and address suffix for confirmation; never authorize silently. Reject unauthorized peers, revoked devices and stale authorization after OS unpair. First pairing approval times out; no unauthenticated audio. A public-space attacker may exploit Just Works pairing if OS cannot provide MITM protection; identify pairing mode, require explicit matching user-visible verification or block unsupported insecure onboarding. The initial spike must demonstrate the chosen security level rather than claim secure pairing by API name alone. Local same-user processes are inside the Linux trust boundary; IPC must not expose other users' audio or controls. No application-layer remote shell, file access or arbitrary command execution.

Do not force global Bluetooth discoverability indefinitely, restart system Bluetooth services or modify global PipeWire configuration. Handle adapter off/missing, permission denial/revocation, OS pairing rejection, duplicate host, codec mismatch, corrupt frames, transport stalls, device sleep, audio focus loss, service crashes and daemon/UI version mismatch. Explicit error categories and recovery actions. Retries never override consent or deliberate stop.

## 7. Delivery and testing

See [PHASE_1_TODO.md](PHASE_1_TODO.md), [PHASE_2_TODO.md](PHASE_2_TODO.md), [HARDWARE_VALIDATION.md](HARDWARE_VALIDATION.md).
GitHub Actions: lint, Rust format/clippy/unit/integration, protocol fixtures and fuzz smoke, Android lint/unit/Compose/emulator simulated end-to-end, TypeScript lint/typecheck/unit/Playwright, isolated PipeWire integration, package build/test, dependency/license audit, screenshot artifacts. Pin toolchains/dependencies and action revisions; CI must be reproducible and use no proprietary hardware or secrets for ordinary validation. Release signing separate from PR CI; never commit signing keys. Test reports identify exact SHA, toolchain, OS, command, pass/fail and limitations.

Acceptance: Phase 1 software complete only when all non-hardware checklist items pass exact-head CI, packages install in target environments and manual hardware checklist is explicitly tracked. Phase 1 release ready only after required hardware checks or written, user-approved exceptions; no automated claim of physical Bluetooth coverage. Phase 2 cannot start without Phase 1 approval. WaveLink is an internal development name; existing audio products use similar names (including Elgato Wave Link). Review naming/trademark and package namespace before public release; do not imply affiliation.
