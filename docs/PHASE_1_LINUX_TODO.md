# WaveLink — Agent 2 Linux Phase 1 backlog

Branch: `ralph/wavelink-linux`. Baseline: `4e5d598a7dbf233ff8776a23506822678e6e6726` (original specification `6365cecb6ab952a3335c5fca2a29d75e8027c138`). Agent 2 owns linux/**, packaging/debian/**, .github/workflows/linux.yml, this file and docs/linux/**. Read all seven baseline specs. Do not merge or change shared contracts; Phase 2 excluded.

A check requires exact-head relevant CI evidence. Shared parent IDs remain open until all agents' acceptance criteria pass.

## Foundation
- [ ] L00.1 (P00.1) Rust workspace core/daemon/cli and Tauri 2 React desktop skeleton; document module boundaries.
- [ ] L00.2 (P00.2) Pin Rust/Node/Tauri/React/MUI/Opus dependencies, lockfiles and licenses.
- [ ] L00.3 (P00.3) Linux branch CI, fmt/clippy/unit/integration, desktop lint/typecheck/test/build, DEB build on target environments.
- [ ] L00.4 (P00.4) SHA-bound test reports, coverage, artifact checksums, dependency audit.
- [ ] L00.5 (P00.5/P03.5) Threat model, licensing and build documentation.

## Feasibility and protocol
- [ ] L01.2 (P01.2) Unprivileged BlueZ adapter/device discovery, SDP and secure RFCOMM feasibility; document selected API and link/bond evidence.
- [ ] L01.3 (P01.3) Deterministic bidirectional benchmark, fragmentation/stalls/RTT/corruption.
- [ ] L01.4 (P01.4) Deterministic tone and Opus bench sender.
- [x] L02.1a (P02.1) Binary header registry and bounds; local tests. Exact evidence: `55369814ab7901d850838667ac4399dee0dc75db`, [run 46196068024](https://github.com/ekkus93/wavelink/actions/runs/46196068024); fmt/clippy/test/build passed.
- [ ] L02.1b (P02.1) Strict JSON schemas and canonical cross-language fixtures, pinned from integration branch.
- [ ] L02.2 (P02.2) Incremental parsing, bounded writer, short I/O, cancellation and adversarial input.
- [ ] L02.3 (P02.3) Role/approval/selection/start/stop/bitrate/stats state machine; sequence and epoch invariants.
- [ ] L02.4 (P02.4) Deterministic simulated phone, transport abstraction, fake clock, fault injection.
- [ ] L02.5 (P02.5) Fuzz framing/schema/state, resource limits and regressions.
- [ ] L02.6 (P02.6) Versioned owner-only Unix socket IPC, peer UID, bounded JSON, request/event/snapshot.

## Connection and recovery
- [ ] L03.1 (P03.1) BlueZ D-Bus discovery, adapter selection, OS pairing and SDP reconnect; no production shell commands.
- [ ] L03.2 (P03.2) Bond and security verification, local approval, denial/timeout/revocation, fail closed.
- [ ] L03.3 (P03.3) Atomic authorized peer store, migrations, rename/forget, one phone.
- [ ] L03.4 (P03.4) Cancelable retry/backoff, generation guards, deadlines and suspend recovery.
- [ ] L03.5 (P03.5) Threat matrix, redaction and malformed peer/IPC tests.

## Audio
- [ ] L04.1 (P04.1) Pinned libopus, actual codec tests, stereo 48 kHz 10/20 ms.
- [ ] L04.2 (P04.2) Real PipeWire Audio/Sink WaveLink Speaker, isolated graph PCM injection, stable identity, RT-safe ring/conversion.
- [ ] L04.3 (P04.3) Worker/frame assembly, age bounds, timestamp/sequence and stall reset.
- [ ] L04.4 (P04.4) Explicit default route opt-in, ownership-aware restoration and manual override, graph tests.
- [ ] L04.5 (P04.5) All profiles and validated settings, adaptive bitrate hysteresis, negotiated restart.
- [ ] L04.6 (P04.6) Actual sink volume/mute, directed cancellable test tone.
- [ ] L04.7 (P04.7) Counters, format renegotiation, PipeWire restart/stress cleanup.

## Daemon / CLI / desktop
- [ ] L06.1 (P06.1) Single daemon owner, workers, cancellation, instance lock and recovery.
- [ ] L06.2 (P06.2) All CLI commands, JSON/human status, stable exits and consent.
- [ ] L06.3 (P06.3) systemd user service, consent-based autostart and user-session testing.
- [ ] L06.4 (P06.4) XDG config/state, migration, restrictive atomic writes and redacted logs.
- [ ] L07.1 (P07.1–P07.3) Consume pinned shared tokens/assets; local fonts/icons/license packaging and contrast.
- [ ] L07.4 (P07.4–P07.5) Reusable accessible M3 components and real meter; screenshots and baseline review.
- [ ] L09.1 (P09.1) Tauri 2 / React 19 / MUI shell, IPC allowlist, offline security.
- [ ] L09.2 (P09.2) Overview and real state, sink policy, profile, test sound, mute/volume.
- [ ] L09.3 (P09.3) Devices and first-run consent flows, error/reconnect, adapter selection.
- [ ] L09.4 (P09.4) Audio and settings, profile validation, theme, route/retry/tray/autostart.
- [ ] L09.5 (P09.5) Diagnostics/export/licenses/tray; UI lifetime separate from daemon.
- [ ] L09.6 (P09.6) Responsive 720×480/1280×800, light/dark, keyboard, long names, reduced motion, a11y screenshots.

## Integration and distribution
- [ ] L10.1 (P10.1) Actual Opus/virtual sink to simulated Android, PCM correlation, coordinate Agent 3.
- [ ] L10.2 (P10.2) Exact PCM boundaries, counts, stop/reconnect isolation, mute/focus.
- [ ] L10.3 (P10.3) Seeded fault matrix, bounds and recovery.
- [ ] L10.4 (P10.4) Drift/adaptive stress, soak and CPU/RSS.
- [ ] L10.5 (P10.5) Coverage baseline, exact-head graph/frontend/package evidence.
- [ ] L10.6 (P10.6) Debian 13 and Ubuntu 24.04 AMD64 installation and user-session smoke.
- [ ] L11.1 (P11.1) DEB, service, binaries, desktop/icon, upgrade/remove and no root runtime.
- [ ] L11.3 (P11.3) Linux setup/use/CLI/troubleshooting/uninstall documentation.
- [ ] L11.4 (P11.4) Manifest/checksums/SBOM/license and compatibility/release coordination.
- [ ] L11.5 (P11.5) Linux requirements audit; no Phase 2.

## Hardware gates (not run)
- [ ] LH01 (P01.H1/P12.2) H02/H03 secure authenticated/encrypted link and authorization on actual devices.
- [ ] LH02 (P01.H2/P12.3–P12.4) H04–H07 actual radio throughput, PCM playback, routing and calibrated latency.
- [ ] LH03 (P12.1/P12.5–P12.8) H01/H08–H17 install, soak, recovery, RF, accessibility and offline.
- [ ] LH04 (P12.9) Owner release approval, no Phase 2 without separate approval.

Hardware blocked: no access to actual Linux Bluetooth adapter/Android phone. Continue independent software; simulation never qualifies as radio validation. Integration coordination branch now available; see docs/linux/INTEGRATION_CONTRACT.md. No shared file modifications.

## Evidence checkpoint

- `96fe72c8dddb30b3959d90d6abad6c381e6a0b12` [CI 46196193190](https://github.com/ekkus93/wavelink/actions/runs/46196193190) passed Rust and RFCOMM spike build/input validation. No radio hardware was used; L01.2 remains open.
- `55369814ab7901d850838667ac4399dee0dc75db` also passed local decoder/profile/route-policy tests. Real graph, complete schema and cancellation are still open.
- Agent 3's three-revision framing run [46196261840](https://github.com/ekkus93/wavelink/actions/runs/46196261840) passed at Linux `55369814ab7901d850838667ac4399dee0dc75db`, Android `477957425304de8a3df5502482b720e62c59d29c`, integration `3dab5a116bb6cd8a22185ce0fd20229e5ea10ac9`; not evidence for subsequent heads.
- `9f1ebe9b23638cb8dfc497b65aa19779da58e365` [CI 46196302697](https://github.com/ekkus93/wavelink/actions/runs/46196302697) and `932fb5a7aeccf147e0ee206c8fb9f52c59963eec` [CI 46196403824](https://github.com/ekkus93/wavelink/actions/runs/46196403824) failed rustfmt before tests; fixing formatting without dropping checks. Ubuntu runner's provisional libopus is 1.4. Actual shared fixture and codec tests pending; L04.1 remains open (also requires pinned version and Debian testing).

- `e5d3e2a4ba4ec8420c54618b6671548958928850` [CI 46196548711](https://github.com/ekkus93/wavelink/actions/runs/46196548711) passed all Rust checks, shared framing corpus, short writer/stall tests, libopus 1.4 decoder fixture and stereo 10/20 ms round-trip tests, RFCOMM probe input/build tests.
- `dcdb01667e76468d2508501c819fc36f79eb6488` [CI 46196645922](https://github.com/ekkus93/wavelink/actions/runs/46196645922) passed all prior checks plus typed host session tests (dual approval, no audio before START_ACK, epoch/sequence/timestamp, deadline, exact config/bitrate ACK). Wire schema and real security evidence remain open.
- Agent 2 agrees with Agent 3's proposed bit/s semantic freeze; Android mismatch remains unresolved pending agreement. See docs/linux/INTEGRATION_CONTRACT.md. PipeWire feasibility test added; production graph adapter not yet implemented.

- `d79fc74b8f8e0ad30cdb3f8623f6f7405f49db69` [CI 46196796420](https://github.com/ekkus93/wavelink/actions/runs/46196796420) passed all checks, including a real isolated PipeWire Audio/Sink and exact synthetic stereo PCM capture of 9600 frames. L04.2 stays open for production adapter and conversion. See docs/linux/PIPEWIRE_FEASIBILITY.md.

- `ee0fb3ce6df479c774cdf38f1c00fada88a1b4ae` [CI 46197002727](https://github.com/ekkus93/wavelink/actions/runs/46197002727): 24 Rust tests passed (19 core, one shared framing corpus, three actual Opus, one combined simulated pipeline); clippy/build passed. Overall workflow failed rustfmt only; corrected exact diff. All production integration parent items remain open. Combined test uses native libopus and internal typed events, not actual Android, wire JSON handshake or PipeWire stream-to-worker linkage.

## Resume sequence

1. Confirm Agent 3 protocol freeze and pinned enum/bitrate contract; implement strict schema parser and control sequencing, keepalive, generation/retry logic and adversarial tests. Do not send candidate payloads to real peers before agreement.
2. Promote PipeWire and Bluetooth spikes into long-lived Rust daemon adapters; enforce bond/identity proof and fail closed. Wire PCM ring to encoder, queue, writer; graph format/route/restart tests and isolated real codec pipeline.
3. Implement secure IPC, daemon/CLI, XDG persistence and user service. Then Tauri/React/MUI desktop with pinned local assets, packaging, cross-distro CI and screenshots. All are still open; no runtime-ready product or physical validation claim.

## Claude Code handoff checkpoint

Owner requested prioritizing implementation and completing hardware locally. See [CLAUDE_CODE_HANDOFF.md](linux/CLAUDE_CODE_HANDOFF.md) for architecture, build commands, limitations and exact next steps. New source includes strict JSON/candidate wire driver, secure local daemon IPC, CLI and preferences, engine, native platform adapters, live capture integration, React/MUI/Tauri desktop source, service and development DEB. At `e84aed10cf1c797e68b16aca727c9301d637c6ea` [CI 46199313290](https://github.com/ekkus93/wavelink/actions/runs/46199313290), ordinary Rust tests/clippy/build and daemon smoke passed, as did web build and both spike jobs; workflow failed formatting and simulator duplicate approval in native graph test. Subsequent `c7a0b635d25e5bdd341a0fd058bfd22a69eeb0a2` addressed those. Check exact current-head CI before reporting green. Native hardware connection remains unwired from daemon; no release or physical readiness claim.

## Follow-up: daemon connection ownership and discovery

Agent 2 implemented additional hardware-independent code on 2026-11-28 after the initial handoff:

- Native BlueZ adapter enumeration, bounded BR/EDR discovery lease, explicit OS-agent pairing, and matching adapter + peer address identity. The daemon owns these operations on a bounded worker queue; desktop discovery/selection and CLI invoke the same IPC.
- Daemon worker now owns the actual LiveSession/Engine lifecycle (HELLO, explicit matching local approval, remote approval, SELECT, START, focus-loss STOP, disconnect); the injected private-socket worker test proves HELLO and SELECT gating. The production connector open_verified intentionally returns security_validation_required until the physical authenticated link and bond evidence and shared contract are confirmed. No physical connection or stored authorization is simulated as successful.
- Generation-aware retry policy with deterministic fake-clock tests, exponential backoff/jitter, cancellation, fallback deadline and stale generation rejection. Not yet connected to the physical reconnect worker.
- Versioned authorized-peer store with strict limits, normalized adapter/phone identity, opaque bond-incarnation identifier, revocation and atomic 0600 storage; forget wired. Creation and automatic approval remain unavailable until a platform verifier can provide an actual stable bond-incarnation proof. Do not substitute a MAC or display name for proof.
- Diagnostics excludes device identities. IPC uses total per-request deadlines, not a per-byte timeout. The new daemon worker test exercises explicit matching peer approval before SELECT.
- Exact checkpoint dd54147c1aeec606fc4aa9474ab97d29412a6313 passed all four Linux jobs: https://github.com/ekkus93/wavelink/actions/runs/46201042704. At 17b17e6f843b6376ad6a51a2ad5e5c7e8091f332 the Rust job reported 40 ordinary tests passed, native graph, daemon smoke and package build; formatting was the remaining Rust check failure, corrected subsequently. Check exact current head for final status.

Still open: native connector security/bond proof, real radio, verified persistent approval creation/reconciliation, retry worker integration, PipeWire default routing/volume/mute/test tone, adaptive profile changes, robust event delivery, systemd autostart consent, native Tauri build and packaging/target OS validation. No task is marked complete merely because some implementation exists. Preserve release gates and finish those with real evidence; no Phase 2 or merge without owner approval.

## Final software implementation pass — 2026-11-28

This checkpoint supersedes earlier descriptions of missing Linux audio controls, retry policy wiring, adaptive profile, native Tauri compilation and tray/autostart source.

- Linux native audio control uses the PipeWire-Pulse libpulse API, not shell commands. A dedicated non-RT worker handles volume, mute, a quiet cancellable targeted test sound, explicit routing, and opt-in default ownership. On normal teardown it restores only if the current default is still WaveLink and the previous sink exists. It does not reclaim following manual override, reconfiguration or retry. Pulse does not expose an atomic compare-and-set operation; the implementation rechecks immediately before setting, so a very narrow concurrent default-change race remains. Verify on target distributions.
- CI private graph uses two named virtual sinks, real PipeWire-Pulse and WirePlumber. The regression verifies volume/mute, signal delivery and absent-sink refusal, previous default restoration, and preservation of manual change. No radio or physical speaker is used.
- The daemon now owns the live audio control worker. Commands operate on the current session only. A separate connector thread, generation tokens and retry policy reject stale completions after cancellation. Transient transport/audio failure after a successfully streamed session can retry with bounded jittered backoff when opted in. Each new socket must reverify security and obtain fresh app approval until durable authenticated bond identity is supported. Connector cancellation discards late results, but native SDP itself is still blocking and may not return promptly; one outstanding attempt is allowed.
- Automatic profile uses sender queue age/drops and receiver underrun/buffer reports, not RSSI. Hysteresis bounds bitrate to 64–192 kbps and adaptive buffer to 40–150 ms. Bitrate updates wait for peer ACK; changed frame/buffer uses STOP/ACK → SELECT/ACK → START/ACK with fresh epoch. Focus loss stops capture and requires explicit restart; automatic focus recovery needs physical integration. Sender age is a conservative approximation, not precise capture timing. Adaptive tuning and end-to-end runtime reconfiguration should be exercised on actual peer.
- Tauri 2.13.0 / tauri-build 2.8.0 native GTK/WebKit cargo check and tray/window code passed in CI; tray closes/hides GUI independently of daemon. Native cargo check does not prove linked executable, desktop runtime or tray availability on every environment. Full desktop packaging, native lockfiles, font notices and GUI E2E remain.
- Explicit autostart uses fixed-argument systemctl --user enable/disable and checks actual unit status; no shell, sudo or auto-enable. Actual systemd user session smoke remains unverified. Backend shutdown closes command ownership and allows up to 5 seconds for graceful cleanup.
- At prior source revision f7bfe21c72be0c83df9ac88053f4d08762ddf4e8 (run https://github.com/ekkus93/wavelink/actions/runs/46202880995), Rust job logs show 43 ordinary tests passing, two separate isolated native graph tests passing and daemon smoke passing. Formatting differences were addressed in the following commit. Previous native desktop check succeeded in run https://github.com/ekkus93/wavelink/actions/runs/46202608837. Always inspect exact-head CI before declaring all jobs green.
- Agent 3 cross-language private graph evidence at pinned revisions (run https://github.com/ekkus93/wavelink/actions/runs/46200513840) demonstrated actual Linux PCM/Opus worker delivering packets to the Android PhoneConnection/StdioReceiver, with independent native Opus tone correlation. This is not evidence of Android AudioTrack playback or actual RF. All agents provisionally agree on candidate contract; normative owner approval remains open.

### Claude Code priority checklist

1. Run current tests and inspect current branch SHA. Merge/integrate agent branches only when owner authorizes. Confirm the common candidate protocol, then validate actual unprivileged Bluetooth Classic link, secure authenticated/encrypted pairing and first-use identity. Implement the explicit physical verifier in daemon backend `open_verified` using native RFCOMM candidate and real evidence; it currently intentionally fails closed with `security_validation_required`. Do not bypass it by passing a boolean or trusting a MAC/name alone.
2. Wire verified bond incarnation into persisted trust creation/reconciliation and reconnect approval; revalidate bond changes/revocation. No persistent auto-approval is enabled today. Verify discovery/adapter selection, pairing/scan cancellation, radio connection and exact stream start/stop on actual Linux/Android.
3. Test actual speaker playback, default restoration, volume/mute/tone, reconfigure, adaptive stats, failure recovery and explicit disconnect. Confirm real capture timestamps, graph format negotiation/conversion, queue age, latency, focus-loss restart, reconnect and long-run quality. Keep phase 1 speaker-only.
4. Polish production IPC/event delivery (currently bounded best-effort snapshots, polling GUI), preference update error handling, client peer credentials, discovery selection with multiple adapters and no discovered devices, actual device/phone telemetry and remaining UI accessibility. Verify autostart, tray and native linked executable in real user session. Finalize dependency lockfiles, license packaging, desktop .deb and Debian 13 / Ubuntu 24.04 install/uninstall checks.
5. Complete hardware validation document H01–H17 with actual evidence. No release claim, no Phase 2, and no master merge by this agent. Software is substantial but not all acceptance criteria are closed.

Build prerequisites now include libpulse-dev, pipewire-pulse and pulseaudio-utils for the isolated graph tests in addition to the existing native dependencies. Use `dbus-run-session -- bash tests/native-graph.sh` only with the private runtime; it creates test sinks and runs both graph regressions. Native desktop uses the additional GTK/WebKit/appindicator dependencies listed in the Linux CI workflow. The development DEB still packages CLI/daemon, not the complete desktop.
