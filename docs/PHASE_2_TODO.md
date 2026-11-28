# WaveLink Phase 2 — microphone and full-duplex TODO

Status: deferred. Do not implement until owner explicitly approves Phase 1 completion and Phase 2 start. This file is a planning backlog, not a Ralph Loop target for Phase 1. Retain speaker compatibility and Midnight Resonance design. No mic permission, source, capture or microphone UI in Phase 1.

## M00 — Requirements and feasibility

- [ ] M00.1 Review Phase 1 exact-head CI, hardware evidence and unresolved risks; obtain owner authorization. AC: explicit gate recorded.
- [ ] M00.2 Define use cases (calls, browser recording, conferencing), consent threat model, actual route constraints, capture quality and latency targets based on measurements. AC: update SPEC/PROTOCOL/UI_UX/HARDWARE_VALIDATION with measurable criteria and backward compatibility.
- [ ] M00.3 Spike simultaneous 48k stereo downlink and mono uplink over same secure RFCOMM, initial 128 + 32 kbps Opus payload, 10/20 ms frames. AC: simulated full duplex, bounded queues and actual radio benchmark (hardware separate).
- [ ] M00.4 Spike Android AudioRecord with appropriate source (VOICE_COMMUNICATION for voice if supported), effects, foreground service microphone type, runtime RECORD_AUDIO and while-in-use restrictions; verify platform policy. AC: no hidden APIs, capture only after visible explicit action; document effects/routing limitations.

## M01 — Protocol and authorization

- [ ] M01.1 Extend protocol with negotiated microphone capability, stream 2, independent timestamps/seq/epochs, consent state, START/STOP/ACK, stats, mute and revocation; choose compatible minor/major version with fixtures. AC: Phase 1 peer stays speaker-only; unknown/incompatible capabilities fail safely.
- [ ] M01.2 Separate per-host mic authorization and per-session user start, default off; visible phone consent, permission denial/revoke and OS privacy switch. AC: host command cannot start capture without local authorization; no audio before consent or after stop.
- [ ] M01.3 Implement fair bidirectional flow control, bounded per-direction buffers, control priority between frames, reconnect and stale-epoch handling. AC: congestion in one direction does not cause unbounded latency or stale capture in other.
- [ ] M01.4 Security review/negative tests: malicious host, revoked bond, stale consent, reconnect, UI crash, permissions change. AC: fail closed; mic remains off after reconnect unless user explicitly starts new session.

## M02 — Android microphone engine

- [ ] M02.1 AudioRecord mono 48k capture (resample supported hardware format), bounded frame assembly and Opus VOIP encoding 32 kbps default. AC: deterministic synthetic mic source fixture, no real capture in CI.
- [ ] M02.2 AEC/NS/AGC capability detection, optional controls and measured defaults; avoid promising hardware AEC works with arbitrary playback route/session. AC: fallback with honest status, no double processing; evaluate software AEC only if needed.
- [ ] M02.3 Full-duplex engine, focus/audio mode coordination, route observation, privacy switch, call interruption, screen off and foreground service compliance. AC: deterministic lifecycle tests and physical validation.
- [ ] M02.4 Immediate local mute/stop: drop pending PCM, stop/release capture when disabled, send explicit state; no buffered private speech after revocation. AC: regression proves no mic payload beyond stop boundary; document in-flight limitation and remote discard.
- [ ] M02.5 Counters and meter only from actual captured PCM, redacted diagnostics, no recordings. AC: idle/denied states show unavailable, privacy tests.

## M03 — Linux virtual microphone

- [ ] M03.1 Create PipeWire Audio/Source WaveLink Microphone, only when capability and consent active; stable identity, format conversion, clock drift and bounded receive/jitter buffer. AC: isolated graph source read with known synthetic PCM.
- [ ] M03.2 Uplink Opus decoder, gap handling, reset/flush, silence when muted, source removal or unavailable state when stopped. AC: no stale speech after reconnect/stop, no unbounded queue.
- [ ] M03.3 Optional default input selection explicitly opt-in, restore only when owned; no unexpected capture by apps. AC: route ownership and privacy tests.
- [ ] M03.4 CLI/IPC version extensions: mic status, request (phone approval required), mute, stop, diagnostics; Phase 1 compatibility. AC: CLI integration and permission tests.

## M04 — UI/UX and privacy

- [ ] M04.1 Android separate Speaker/Microphone cards, explicit Enable microphone consent, permission rationale, persistent capture indicator/notification stop and mute; clear host identity and audio route. AC: Compose tests for all capture states, no misleading green indicator.
- [ ] M04.2 Linux source card and status, request mic, local stop/mute, input level/gain, default input opt-in, test recording only with user action (discard by default). AC: Playwright flow, source unavailable/denied states.
- [ ] M04.3 Shared design tokens, light/dark, accessibility, screenshots and diagnostics for duplex states. AC: visual regression and keyboard/TalkBack checks; no change to Phase 1 behavior when mic off.
- [ ] M04.4 Update privacy documentation, permission disclosure and troubleshooting. AC: users can tell when capture starts/stops and revoke it immediately.

## M05 — Regression, packaging and hardware

- [ ] M05.1 Full-duplex simulated end-to-end actual codec tests, independent stream clocks, jitter/stall, simultaneous speaker/mic, old peer compatibility. AC: exact-head CI and bounded resource proof.
- [ ] M05.2 Echo/noise test fixtures and physical acoustic echo assessment, speech quality and latency. AC: measured results vs baseline, no unsupported AEC claims.
- [ ] M05.3 Privacy regression matrix: deny, revoke, mute, stop, crash, reconnect, OS call/focus, screen lock. AC: no capture without consent, no stale data, clear state.
- [ ] M05.4 Package upgrade from Phase 1, permission migration, backwards compatibility and updated user guide, release artifacts/signing. AC: both targets and exact SHA validation.
- [ ] M05.H1 Hardware M01–M07 in HARDWARE_VALIDATION.md, record measurements and results separately. AC: owner-approved exceptions only; no hardware claims from emulator.
- [ ] M05.5 Phase 2 release audit, owner approval; future transports/platforms remain separate.

Ralph Loop rules once authorized: use Phase 1 operating contract, exact-head CAS and CI, leave blocked hardware checkboxes open, complete independent software first. Do not silently expand to Wi-Fi/USB or platform ports.
