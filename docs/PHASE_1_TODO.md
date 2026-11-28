# WaveLink Phase 1 — speaker implementation TODO

Goal: independently releasable Android phone speaker using Bluetooth Classic RFCOMM, Opus and a Linux PipeWire sink. Read SPEC.md, PROTOCOL.md, UI_UX.md, DESIGN_SYSTEM.md and HARDWARE_VALIDATION.md first. Phase 2 is out of scope. All boxes initially open. Each task ID is stable; nested checkboxes are independently verifiable. No claim of implementation or hardware testing yet.

## Ralph Loop operating contract

Use Ralph Bridge exclusively for GitHub/CI. Work on master with exact-head compare-and-swap commits; no per-task branch/PR unless owner changes policy. Read current master and task state; implement highest-value unblocked dependency-ready item; add tests and docs; run available local/CI validation, commit atomically, inspect exact-head CI. Record evidence (SHA/run link, test command/result, artifact path) alongside checked item or in docs/validation/ with link. A checkbox is complete only when its specific acceptance criterion and relevant tests pass; never mark hardware tasks based on simulator. If a validation evidence-only commit changes SHA, validate new head before claiming green. Do not stop just because CI is pending; poll or work on independent tasks without falsely attributing older CI to newer SHA. If task blocked by hardware/permissions, record precise blocker and reproducible next action, leave unchecked, move to independent software task. Do not change requirements silently to pass tests. Stop when all achievable work is complete or no independent unblocked task exists; report remaining hardware gates and ask for user help only when needed. CI must not rely on paid/proprietary hardware; never store secrets in git. Do not implement Phase 2.

## P00 — Repository foundation and CI

- [ ] P00.1 Create Rust workspace linux/{core,daemon,cli,desktop}, Android Gradle project, protocol fixtures, simulator, tests, design, packaging/debian; README architecture/setup links. AC: fresh clone directory/build skeleton documented; existing LICENSE preserved.
- [ ] P00.2 Pin Rust/Gradle/AGP/JDK/SDK/NDK/Node/package manager/Opus/Tauri/MUI dependencies and lockfiles; record target API selection and dependency licenses. AC: reproducible build on clean runner, no floating package resolution.
- [ ] P00.3 Establish CI on push/master and PR: Rust fmt/clippy/tests, Android lint/unit, frontend lint/typecheck/tests, build APK/DEB; least privilege and pinned actions, concurrency policy not canceling exact-head evidence unexpectedly. AC: workflow runs and artifacts on exact SHA; failing tests fail job.
- [ ] P00.4 Add test reporting, artifact manifest SHA/checksums, deterministic fixtures, dependency audit and secret scanning; use unsigned/debug CI APK, no signing secrets. AC: reports downloadable and attributable to SHA.
- [ ] P00.5 Document module contracts, licensing notices and threat model; record internal name conflict review as release issue. AC: architecture and test commands in README/docs, no Phase 2 code.

## P01 — Early feasibility spike (before expensive UI work)

- [ ] P01.1 Implement minimal Android secure RFCOMM server with fixed UUID, runtime permissions, bounded discoverability, explicit listening start/stop and console-visible status. AC: unit fake tests for permission and lifecycle, APK build.
- [ ] P01.2 Implement unprivileged Linux BlueZ adapter/device query, SDP service resolution and secure RFCOMM connection spike; compare direct socket and Profile1 if needed. AC: document selected API, permissions/security evidence method, cleanup; simulator test.
- [ ] P01.3 Implement deterministic bidirectional byte-stream benchmark with seq, throughput, RTT and corruption checks, CLI output; no audio/mic. AC: simulated fragmentation/stall/short write tests, documented physical invocation.
- [ ] P01.4 Implement minimal PCM/Opus playback spike from deterministic test tone to Android AudioTrack (raw PCM debug-only, Opus normal). AC: emulator fake transport and known PCM decode fixtures, no hidden API.
- [ ] P01.H1 Physically verify secure pairing/authenticated encrypted link, unprivileged Linux path and service discovery (H02). AC: exact SHA and logs/observations. Hardware required; if blocked leave open and continue simulator.
- [ ] P01.H2 Measure radio throughput and basic audio/latency (H04, preliminary H05/H07), assess 64–192 kbps profiles; record actual numbers and design risks. Hardware required; if blocked proceed with bounded design assumptions; no release signoff.

## P02 — Protocol and simulated transport

- [ ] P02.1 Implement versioned 32-byte header, message schema/registry, strict parser/serializer in Rust and Kotlin; canonical fixtures. AC: golden bytes for every message, round trip and cross-language compatibility.
- [ ] P02.2 Implement incremental decoder and bounded writer; short reads/writes, coalescing, cancellation, malformed input. AC: all header split points, max payload, duplicate JSON keys, invalid UTF-8, bad magic/type/version, allocation bounds.
- [ ] P02.3 Implement role-aware handshake, app approval, config negotiation, START/STOP/ACK, epoch and modular sequences, stats, ping/pong, error/close. AC: state transition matrix tests including illegal audio before authorization, stale work and timeout.
- [ ] P02.4 Implement transport abstraction and deterministic simulator (memory or private local sockets) shared by production protocol/codec; bandwidth, stalls, fragment/coalesce, disconnect and fake monotonic clock. AC: seed-replayable fault suite; no production network listener.
- [ ] P02.5 Fuzz parser and state machine (Rust fuzz + Kotlin malformed corpus), resource limit tests; CI smoke and documented longer invocation. AC: no panic/OOM/hang under bounded fuzz run, regressions stored.
- [ ] P02.6 Define versioned daemon IPC with owner-only Unix socket, peer UID, requests/events, initial snapshot, size limits; test old/unknown version. AC: unauthorized UID rejected and no duplicate state ownership.

## P03 — Security, connection and recovery

- [ ] P03.1 BlueZ discovery/adapter selection, pairing agent workflow and SDP reconnect; stop discovery before connect, handle multiple adapters and missing permissions. AC: fake D-Bus tests and no production shell commands.
- [ ] P03.2 Android OS bond and secure socket verification path; explicit dual authorization UI/state with peer identity, timeout, secure first-use verification; persist only approved bonded peers. AC: unauthorized, denied, revoked, unpaired and wrong identity all rejected; fail closed if security cannot be verified.
- [ ] P03.3 Peer stores on both ends, local rename/forget, schema migration and atomic writes, one active host/phone policy. AC: restart, corrupt store, duplicate connection, forget active device tests.
- [ ] P03.4 Implement connection state machine, bounded backoff, manual cancel, generation guards, keepalive/stall timeouts. AC: deterministic virtual-clock tests for sleep, Bluetooth off, cancel/retry race, reconnect, no stale playback or auto-reconnect after explicit stop.
- [ ] P03.5 Threat-model review and diagnostic redaction, verify IPC rights and malformed peer control handling. AC: security test matrix and documented limitations; no insecure fallback.

## P04 — Linux audio and Opus pipeline

- [ ] P04.1 Bind libopus with pinned dependency, encode 48k stereo 10/20 ms, decoder fixture tests and error handling; build on Debian/Ubuntu. AC: actual Opus cross-platform fixture, supported bitrate/profile config validated.
- [ ] P04.2 Implement PipeWire Audio/Sink with stable node identity, supported sample format/rate conversion, bounded real-time handoff; no blocking allocations in process callback. AC: isolated PipeWire/WirePlumber CI creates selectable sink, captures injected stereo test PCM and checks channel order/rate.
- [ ] P04.3 Implement sender ring, frame assembly, Opus worker, timestamp/sequence, age-based drop and partial-write stall reset. AC: bounded queue tests under slower transport, no stale/partial-frame corruption, deterministic samples and counters.
- [ ] P04.4 Default output policy and ownership-aware restore, user manual override, no previous sink, reconnect; route API implementation verified against pinned WirePlumber. AC: isolated graph tests of all cases; no global config mutation.
- [ ] P04.5 Profiles Economy/Balanced/High/Low/Auto/Custom, bitrate negotiation/hysteresis, frame restart and idle handling. AC: defaults match SPEC, rejected inputs leave old config, simulated congestion converges without oscillation.
- [ ] P04.6 Sink volume/mute and directed test tone with stop/timeout; respect separate phone local gain. AC: test signal only reaches WaveLink sink; no double attenuation; UI/CLI report actual state.
- [ ] P04.7 Real-time performance counters, format renegotiation, PipeWire restart/failure recovery. AC: stress tests with xrun and service restart; resources released and no stale nodes.

## P05 — Android audio and lifecycle

- [ ] P05.1 Pin/build libopus JNI for arm64-v8a and x86_64 emulator (other ABIs only documented if supported); safe bounds/handle lifetime. AC: golden Opus packets decoded with expected PCM/channel correlation and native error tests.
- [ ] P05.2 AudioTrack streaming engine, receiver queue, local gain/mute, route observation, focus policy. AC: emulator/instrumented fake stream, correct 48k stereo format, play/stop/release, no duplicate playback.
- [ ] P05.3 Jitter buffer, bounded PLC, discontinuity handling, clock drift adaptive resampler, epoch flush. AC: simulated drift +/-500 ppm, stalls/gaps, no growth past hard cap; audio after START contains no old epoch.
- [ ] P05.4 Foreground service and notification actions with correct permission/types for pinned SDK; start from visible activity; screen-off, configuration changes, binder recovery. AC: instrumentation verifies lifecycle/notification actions and no RECORD_AUDIO permission.
- [ ] P05.5 Focus/call/route loss and Android Bluetooth off, permission revocation, process recreation; avoid unsupported background restart. AC: testable service policy and fake lifecycle tests; real OS cases tracked in hardware.
- [ ] P05.6 Real telemetry and low overhead PCM meter; no raw audio logs, suspend visual updates when hidden. AC: zero activity when idle/muted as labeled, stats null when unavailable, counter integrity.

## P06 — Linux daemon and CLI

- [ ] P06.1 Compose state machine, transport, audio and IPC workers with cancellation/shutdown; single instance lock, safe cleanup. AC: concurrent commands, daemon crash/restart, connection loss and stale generation tests.
- [ ] P06.2 Implement CLI status (human and JSON), scan/list, pair/authorize/connect/disconnect/forget, profile, route, mute, test sound, diagnostics; consent not bypassed. AC: integration CLI contract tests and stable exit codes/help.
- [ ] P06.3 Implement systemd user unit, autostart preference, graceful shutdown and dependency availability recovery. AC: package test in user session; UI/CLI can reconnect IPC without starting multiple daemons.
- [ ] P06.4 XDG state/config migration, bounded logs and export sanitization. AC: corrupt/missing configs recover safely; tests ensure secrets/MAC/PCM not exported by default.

## P07 — Shared design system

- [ ] P07.1 Define design/tokens.json and generators for Kotlin/TS; include complete light/dark Material 3 role mapping, typography/shape/spacing/motion; contrast audit. AC: CI generated files up-to-date, WCAG role pair tests pass.
- [ ] P07.2 Bundle Manrope, Inter, JetBrains Mono and Material Symbols Rounded with licenses; no runtime network fetch. AC: packaged font/assets and offline fixture screenshot uses actual fonts.
- [ ] P07.3 Produce original waveform W logo, adaptive Android icon and Linux assets, dark/light variants; no third-party brand marks. AC: screenshots at small sizes and launcher validation.
- [ ] P07.4 Build reusable Material 3 device cards, buttons, state indicators, waveform/meter, metric cards, settings rows, dialogs, empty/error states. AC: accessible semantics, reduced motion, no fake production values.
- [ ] P07.5 Design review screenshots and documented baseline workflow. AC: reviewed reference screenshots and CI diff artifacts; no placeholder visuals in release.

## P08 — Android UI and UX

- [ ] P08.1 Onboarding and permission flows, listening/discoverability controls, denial and settings recovery. AC: Compose tests for grant/deny/timeout/cancel and no mic prompt.
- [ ] P08.2 Home states disconnected/connecting/authorizing/ready/streaming/idle/muted/suspended/retry/error; real status, meter, local gain/mute, disconnect/stop. AC: deterministic screenshot and interaction tests; controls wired to service.
- [ ] P08.3 Devices list, pairing approval, remember/rename/forget, multiple known peer and busy state. AC: explicit consent, state restoration, no unwanted takeover.
- [ ] P08.4 Settings themes/system/dynamic opt-in, profiles/custom, reconnect, background policy, About/licenses; persistence. AC: dark/light/system, invalid input, configuration change tests.
- [ ] P08.5 Diagnostics/export, route/focus and stats labels, privacy. AC: redacted artifact, RTT vs estimate correctly labeled, no fake data.
- [ ] P08.6 Adaptive layouts, accessibility semantics, TalkBack/manual checklist, large text/landscape, reduced motion. AC: emulator UI tests and screenshots for required states; manual hardware cases left open.

## P09 — Linux desktop UI and UX

- [ ] P09.1 Tauri 2/React 19/TS/MUI shell, generated M3 themes, secure IPC commands allowlist, no external navigation/remote webview permissions. AC: typecheck, lint, permission tests, clean offline build.
- [ ] P09.2 Overview live state, selected phone, WaveLink sink/default policy, volume/mute, test tone, profile and diagnostics summary. AC: Playwright with daemon simulator, no fabricated stats outside fixtures.
- [ ] P09.3 Devices scan/pair/authorize/connect/forget flow, adapter selection, error recovery. AC: first-run end-to-end fake, cancel, denial, busy and reconnect tests.
- [ ] P09.4 Audio profile settings, auto-route consent, previous output handling; settings autostart/theme/tray/reconnect; persisted preferences. AC: integration with daemon commands and invalid inputs.
- [ ] P09.5 Diagnostics, export and About/licenses; tray controls, fallback if unsupported, distinguish close/quit/stop. AC: mock/desktop integration tests, UI closed while daemon still streams.
- [ ] P09.6 Responsive 720x480/1280x800, keyboard focus, accessibility contrast, long names, reduced motion, all state screenshots light/dark. AC: Playwright/a11y reports, screenshots and review.

## P10 — Integration, regression and performance

- [ ] P10.1 Linux-to-Android emulator simulated RFCOMM end-to-end with real Opus and virtual sink; compare injected reference PCM to decoded output using duration/channel correlation/RMS/frequency, not bit equality for lossy codec. AC: repeatable exact-head CI with waveform evidence.
- [ ] P10.2 Exact PCM tests at uncompressed boundaries, frame continuity, sample count, stop/reconnect epoch isolation, idle/mute/focus and volume changes. AC: no stale audio; expected drops labeled, no unexplained gaps.
- [ ] P10.3 Fault matrix: fragmentation, bandwidth, stalled writes, drop/reconnect, malformed protocol, restart, permission denial, multiple peers, route override. AC: seeded tests, bounded memory/queues, user-visible recovery.
- [ ] P10.4 Clock drift and adaptive profile stress, multi-hour simulated playback accelerated + real-time soak subset. AC: queue caps, no monotonic latency growth, CPU/RSS counters, reproducible report; not physical 8h claim.
- [ ] P10.5 CI Android emulator tests, isolated PipeWire graph, frontend screenshots, package smoke; add coverage report for core protocol/state/audio; establish baseline and prevent regression in critical branches. AC: exact-head green with downloadable artifacts; no blanket coverage claim.
- [ ] P10.6 Cross-distro Debian 13/Ubuntu 24.04 installation smoke in suitable VM/container/user session with explicit limits. AC: .deb dependencies and CLI/daemon startup, desktop runtime test where graphical session available.

## P11 — Distribution and documentation

- [ ] P11.1 Debian .deb with desktop file/icon, CLI, daemon and user service; dependencies, upgrades/uninstall, no privileged runtime. AC: install/remove/upgrade tests on both distro targets; separate distro builds if ABI requires.
- [ ] P11.2 Android debug APK for CI and release signing process (owner-provided keys out of repo), supported ABI manifest, permission audit. AC: APK installs in emulator, signature/checksum documented, no microphone permission.
- [ ] P11.3 User quickstart with screenshots, setup/pairing, everyday use, troubleshooting, system sound selection, permissions, recovery, known limitations, CLI guide and uninstall. AC: workflow documented without terminal for everyday use.
- [ ] P11.4 Release manifest, SBOM/dependency/font/icon licenses, checksums, changelog, version compatibility, public naming/trademark review and signing approval. AC: artifacts tied to SHA; no public release without owner approval.
- [ ] P11.5 Final software acceptance audit against R01–R12, unresolved defects, security and CI exact-head evidence. AC: all software tasks checked with links or explicit owner-approved exceptions, no Phase 2 implementation.

## P12 — Required physical validation (owner/hardware)

- [ ] P12.1 H01 install/upgrade/uninstall on real devices.
- [ ] P12.2 H02/H03 secure radio link, authorization/deny/revoke/busy.
- [ ] P12.3 H04/H05/H06 throughput, real audio, routing.
- [ ] P12.4 H07 calibrated latency and profiles; stretch target recorded separately.
- [ ] P12.5 H08/H09 8h soak, screen-off and notification.
- [ ] P12.6 H10/H11 recovery, repeated reconnect and sleep/crash.
- [ ] P12.7 H12/H13 focus/routing/RF load; H14 battery/thermal.
- [ ] P12.8 H15/H16 UI/accessibility and offline; H17 upgrade/reboot.
- [ ] P12.9 Owner reviews hardware report, accepts exceptions explicitly if any, approves Phase 1 release and separately authorizes Phase 2.

Each P12 item requires corresponding HARDWARE_VALIDATION.md evidence, exact SHA and result. Keep hardware blockers open; finish independent software first. Definition of done: software-ready and hardware-release-ready are separate statuses.
