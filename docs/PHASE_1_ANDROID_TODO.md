# WaveLink — Agent 1 Android Phase 1 TODO

Branch: ralph/wavelink-android. Baseline: 4e5d598a7dbf233ff8776a23506822678e6e6726. Authority: AGENT_1_ANDROID_PROMPT.md and the seven specifications. Branch isolation overrides master-direct rules in PHASE_1_TODO.md. Agent 1 owns android/**, .github/workflows/android.yml, this file and docs/android/**. All software tasks remain open until verified on the exact commit; no microphone work.

## A00 — Foundation (P00)
- [ ] A00.1 Establish Kotlin/Compose Android project, module boundaries, API 31 minimum, pinned JDK/AGP/Kotlin/Gradle/SDK and reproducible build.
- [x] A00.2 Android-specific CI: lint, JVM tests, debug APK, coverage and artifact manifest; verified exact-head run [46196105491](https://github.com/ekkus93/wavelink/actions/runs/46196105491) at 2abf1502d691fe25260720c7305ddbba30373a9c. Foundation run [46195966717](https://github.com/ekkus93/wavelink/actions/runs/46195966717) at 477957425304de8a3df5502482b720e62c59d29c also green. Subsequent changes require their own validation.
- [ ] A00.3 Add emulator instrumentation and deterministic UI screenshots; document CI and signing.
- [ ] A00.4 Dependency locks, licenses, audit and no runtime network asset requests.

## A01 — Transport spike (P01.1–P01.4, P03.1)
- [ ] A01.1 Explicit permission/discoverability flow, secure RFCOMM server, correct fixed UUID, cancellation and single active socket.
- [ ] A01.2 Benchmark test peer and deterministic bidirectional byte echo; report RTT/throughput, corruption and stall handling. Keep bench separate from production.
- [x] A01.3 PCM/Opus test tone playout with AudioTrack; simulated peer and known audio fixture. API 31 emulator actual wire-to-JNI-to-AudioTrack two-epoch test passed [46200708255](https://github.com/ekkus93/wavelink/actions/runs/46200708255) at ece434663854acfe59d706b36c969e8e2f71b791. Muted digital playback; no acoustic claim.
- [ ] A01.H1 H02/H04 secure authenticated encrypted radio and throughput verification on Galaxy A54 + PC. Hardware only; no simulator substitution.

## A02 — Wire protocol (P02.1–P02.5)
- [x] A02.1 32-byte network-endian header, bounded frame codec, type/stream/version validation; Kotlin golden tests. Shared fixture and frame tests passed in [46198817001](https://github.com/ekkus93/wavelink/actions/runs/46198817001) at 7b4a747312938be769076101018344b08d28b92e; prior cross-language framing evidence in Agent 3 coordination notes.
- [ ] A02.2 Strict control JSON registry: UTF-8, duplicate keys, unknown keys/types, depth and integer bounds, cross-language fixtures.
- [ ] A02.3 Role-aware handshake, approval, negotiated config, START/STOP/ACK, epoch, sequence wrap and timestamps, stats, heartbeat, errors.
- [x] A02.4 Cancellable byte transport with deterministic simulated Linux peer; short reads, coalescing, stalled writes and disconnect. Framing/duplex/fault regressions passed [46200423723](https://github.com/ekkus93/wavelink/actions/runs/46200423723) at c317da2fd9431c30fb53e488a6ae09201b626b8d, revalidated on ece4346.
- [ ] A02.5 Malformed corpus/property tests and fuzz smoke; enforce bounded memory, deadlines and no stale epoch.

## A03 — Security and connection (P03.2–P03.5)
- [ ] A03.1 Verify bonded peer and secure link; explicit app authorization with verified identity, reject insecure onboarding and unauthorized/busy peers.
- [ ] A03.2 Private persistent peer preferences, rename/forget/revoke/unpair, schema and corruption handling.
- [ ] A03.3 Serialized connection lifecycle, generation guards, retry/backoff, explicit stop, Bluetooth-off and permission revocation.
- [ ] A03.4 Threat model, redacted logs and diagnostic export; test malformed/unauthorized peers and race conditions.

## A05 — Audio and service (P05)
- [x] A05.1 Pin and build libopus JNI for arm64-v8a and x86_64, golden packets, decoder bounds and lifetime. Native decode/reset/PLC and bounds instrumentation passed API 31 x86_64 in [46197025160](https://github.com/ekkus93/wavelink/actions/runs/46197025160) at 711b79b983f5263a11f3693facaf8c031ab46865; arm64 compiled, real phone execution still open.
- [ ] A05.2 AudioTrack engine 48 kHz stereo, exact frame assembly, local gain/mute, focus and actual route.
- [ ] A05.3 Adaptive jitter buffer, PLC and discontinuity handling; hard buffer bound, clock drift correction, epoch flush.
- [ ] A05.4 Foreground service/notification, explicit start, stop/mute, visible action, screen-off lifecycle and no RECORD_AUDIO.
- [ ] A05.5 OS calls, competing media, Bluetooth-off, route change, permission loss and service/process recreation.
- [ ] A05.6 Real PCM-derived telemetry and meter, underrun/drop counters, suspend visual work when hidden.

## A07 — Design system (Android share of P07)
- [ ] A07.1 Consume pinned Agent 3 design tokens, audited dark/light M3 roles, theme generation and system theme.
- [ ] A07.2 Bundle licensed Manrope, Inter, JetBrains Mono and Material Symbols Rounded locally.
- [ ] A07.3 Original W waveform/adaptive launcher assets; coordinate shared logo.
- [ ] A07.4 Reusable accessible Material 3 UI, cards, controls, meters and state indicators.
- [ ] A07.5 Deterministic screenshot matrix and visual review/diff workflow.

## A08 — Android UI (P08)
- [ ] A08.1 Onboarding/permissions, discovery, listening and denial recovery.
- [ ] A08.2 Home all connection states, authorized peer, actual playback, volume/mute, profile, stop/disconnect.
- [ ] A08.3 Devices and explicit approval/forget, multi-peer policy and busy states.
- [ ] A08.4 Theme/profile/settings persistence; optional dynamic color off by default.
- [ ] A08.5 Diagnostics/export, RTT versus estimated buffer delay, real stats only.
- [ ] A08.6 Large text, landscape, TalkBack, semantics, reduced motion and screenshot review.

## A10 — Integration (Android share of P10)
- [ ] A10.1 Actual codec simulated Linux-to-Android end-to-end, sample duration/correlation and channel ordering.
- [ ] A10.2 Regression for stop/reconnect epochs, idle, focus, local gain and exact PCM boundaries.
- [ ] A10.3 Seeded fault matrix, queue bounds, clock drift and accelerated/real-time soak.
- [ ] A10.4 Emulator CI and coverage baseline; publish APK and test/visual/audio artifacts.
- [ ] A10.5 Coordinate exact revision tuple with Agent 3; fix Android interoperability defects only.

## A11 — Delivery (Android share of P11)
- [ ] A11.1 Debug APK and release signing instructions, SDK/ABI matrix, no mic permission.
- [ ] A11.2 User setup and troubleshooting guide, screen-off and force-stop limitations, no root/cloud.
- [ ] A11.3 License notices, artifact checksums, SBOM and software acceptance audit against SPEC.
- [ ] A11.4 Request owner review; no master merge or Phase 2 without explicit approval.

## A12 — Hardware (Android share of P12)
- [ ] A12.1 H01–H06 actual phone install, pairing, authorization, transport and playback.
- [ ] A12.2 H07–H09 calibrated latency, eight-hour playback, lock and notifications.
- [ ] A12.3 H10–H14 disconnect/recovery, calls/focus/route, interference, battery and thermal.
- [ ] A12.4 H15–H17 accessibility, offline use, upgrades and reboot; owner hardware signoff.

## Evidence and dependencies
Record exact SHA, CI run URL and artifact/test result per completed item. Hardware stays open until real evidence. Agent 3 owns canonical protocol fixtures and tokens; use local provisional fixtures until pinned canonical versions are available. Read coordination document periodically. Keep independent software work moving if hardware or other agents are blocked. See docs/android/CLAUDE_CODE_HANDOFF.md for the implemented receiver path, exact-head evidence, remaining risks and practical device bring-up sequence. Keep incomplete multi-part tasks unchecked even where substantial code exists.

## Final core-code handoff
See docs/android/CLAUDE_CODE_HANDOFF.md (Final Agent 1 core-code checkpoint), IDENTITY_PROPOSAL.md, TLS_ENGINE.md, FOCUS_RECOVERY.md and TRUSTED_DEVICE_UI.md for the final pass. The remaining production authentication transport, service revocation integration, hardware validation and polish are deliberately not marked done. Owner intends Claude Code to finish on a physical phone and PC.
