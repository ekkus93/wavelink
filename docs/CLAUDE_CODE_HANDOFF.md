# WaveLink — Master handoff for Claude Code

**Date:** 2026-11-28  
**Repository:** https://github.com/ekkus93/wavelink  
**Purpose:** Resume the three-agent implementation, integrate the existing code, and finish Phase 1 using a real Android phone and Linux computer.

## Start here

The owner asked three ChatGPT sessions to develop WaveLink in parallel, writing the substantial core implementation before handing the project to Claude Code for physical-device integration, debugging and polish. The branches are intentionally separate. This document is a directory of their handoffs and a suggested continuation plan; it does not replace their detailed notes or authorize release.

WaveLink Phase 1 sends Linux desktop audio to an Android phone over Bluetooth Classic RFCOMM using Opus. Android acts as the receiver/listener and speaker; Linux acts as the host/sender and exposes a virtual audio sink. The runtime must work without Wi-Fi, Internet, root or privileged Android APIs. Phase 2 (phone microphone) is deferred.

## 1. The three branches and handoff files

| Agent | Development branch | Detailed handoff |
|---|---|---|
| 1 — Android receiver | [ralph/wavelink-android](https://github.com/ekkus93/wavelink/tree/ralph/wavelink-android) | [docs/android/CLAUDE_CODE_HANDOFF.md](https://github.com/ekkus93/wavelink/blob/ralph/wavelink-android/docs/android/CLAUDE_CODE_HANDOFF.md) |
| 2 — Linux host | [ralph/wavelink-linux](https://github.com/ekkus93/wavelink/tree/ralph/wavelink-linux) | [docs/linux/CLAUDE_CODE_HANDOFF.md](https://github.com/ekkus93/wavelink/blob/ralph/wavelink-linux/docs/linux/CLAUDE_CODE_HANDOFF.md) |
| 3 — Shared integration and verification | [ralph/wavelink-integration](https://github.com/ekkus93/wavelink/tree/ralph/wavelink-integration) | [docs/integration/CLAUDE_CODE_HANDOFF.md](https://github.com/ekkus93/wavelink/blob/ralph/wavelink-integration/docs/integration/CLAUDE_CODE_HANDOFF.md) |

Read all three handoffs in their entirety, including their later checkpoint appendices, before modifying or merging code. Their older observations can be superseded by newer commits and later sections.

### Agent 1 — Android

Kotlin/Jetpack Compose application, Material 3 UI, strict protocol and receiver state machine, cancellable duplex connection, secure RFCOMM debug listener, foreground service, native libopus JNI decoder, AudioTrack, bounded queue, adaptive drift control, focus interruption handling, device approval, persistent registry, Android Keystore identity and candidate TLS 1.3 configuration. Tests cover framing, malformed inputs, native stereo decode, actual emulator wire-to-AudioTrack playback, lifecycle, storage and UI.

Remaining: physical phone/BR-EDR validation, production mutual-authentication transport and enrollment, live revocation integration, real focus/route and background behavior, measured audio performance, assets/accessibility and release packaging. The candidate TLS factory is not a complete TLS transport. Debug approvals never persist.

### Agent 2 — Linux

Rust host protocol/core, native libopus encoding, bounded streaming engine, BlueZ/SDP/RFCOMM candidate, PipeWire sink, user daemon and CLI, native audio routing/volume/mute/test tone, adaptive profiles and retry infrastructure, Tauri/React/MUI desktop, native desktop compilation checks and development DEB packaging. The later Linux handoff describes daemon ownership and audio controls added after earlier integration checkpoints.

Remaining: implement and validate the real security verifier in daemon backend open_verified (currently intentionally returns security_validation_required), authenticated persistent trust and reconnect, actual Bluetooth/audio graph behavior and routing on target distributions, linked desktop runtime and full packaging. Do not bypass the security gate to obtain a successful demo.

### Agent 3 — Integration

Independent protocol/schema reference, shared positive and negative fixtures, simulators, native Opus signal tests, cross-language Rust/Kotlin interoperability tests, isolated PipeWire graph tests, shared design tokens/assets, package audit tooling, CI and coordination. Read docs/PHASE_1_COORDINATION.md and docs/integration/PROTOCOL_FREEZE_PROPOSAL.md on this branch.

Remaining: refresh the cross-platform revision manifests to the current platform heads, settle and approve the normative protocol and security contract, run integrated regression and real hardware validation, finalize shared assets and package checks. Python models and simulated counters are test tools, not replacements for the real platform applications.

## 2. Exact handoff snapshot

All three handoff files were inspected at the following branch heads, and each head's own CI workflow reported success on 2026-11-28:

| Branch | Exact commit | CI |
|---|---|---|
| Android | [3a51105561a2124ba2fab2f6f00e598f87f4b126](https://github.com/ekkus93/wavelink/commit/3a51105561a2124ba2fab2f6f00e598f87f4b126) | [46202506059 — passed](https://github.com/ekkus93/wavelink/actions/runs/46202506059) |
| Linux | [bbfeeb87e17c5b5c45796fb7fdcbdac61238fdf7](https://github.com/ekkus93/wavelink/commit/bbfeeb87e17c5b5c45796fb7fdcbdac61238fdf7) | [46203070800 — passed](https://github.com/ekkus93/wavelink/actions/runs/46203070800) |
| Integration | [ad528c089e478b578b6d3896578f6edbf1dc033e](https://github.com/ekkus93/wavelink/commit/ad528c089e478b578b6d3896578f6edbf1dc033e) | [46200664169 — passed](https://github.com/ekkus93/wavelink/actions/runs/46200664169) |

Master immediately before this documentation commit: 4e5d598a7dbf233ff8776a23506822678e6e6726. No agent branch has been merged by this handoff.

**These are separate CI results, not proof that the latest three heads work together.** Agent 3's cross-platform tests use pinned platform revisions. Earlier private-graph evidence ([run 46200513840](https://github.com/ekkus93/wavelink/actions/runs/46200513840)) used actual Linux PipeWire/Opus streaming and Android PhoneConnection/StdioReceiver over a simulated link; the Android test process counted packets, while a separate native decode tap checked stereo signal quality. Android emulator playback tests independently exercise JNI and AudioTrack. Neither proves physical Bluetooth, acoustic latency, production authentication or release readiness. Refresh the exact heads and CI before starting.

## 3. Read the handoffs locally without merging

From a clean local clone, fetch the branches and inspect the documents:

```bash
git fetch origin
git branch -r
git rev-parse origin/master origin/ralph/wavelink-android origin/ralph/wavelink-linux origin/ralph/wavelink-integration

git show origin/ralph/wavelink-android:docs/android/CLAUDE_CODE_HANDOFF.md
git show origin/ralph/wavelink-linux:docs/linux/CLAUDE_CODE_HANDOFF.md
git show origin/ralph/wavelink-integration:docs/integration/CLAUDE_CODE_HANDOFF.md
```

Also read the seven project specifications on master: docs/SPEC.md, docs/PROTOCOL.md, docs/UI_UX.md, docs/DESIGN_SYSTEM.md, docs/HARDWARE_VALIDATION.md, docs/PHASE_1_TODO.md and docs/PHASE_2_TODO.md. Read the platform and integration TODO files from their respective branches. The open checkboxes are acceptance requirements, not proof that the corresponding code is absent.

## 4. Suggested order of continuation

1. **Establish a reproducible baseline.** Verify local prerequisites, branch revisions and exact-head CI. Inspect each branch's diff against master, its handoff, TODO and test commands. Preserve the existing implementations and avoid rewriting them from scratch.
2. **Integrate in a clean local worktree or owner-approved integration branch.** Inspect shared-file changes and CI workflows, reconcile conflicts deliberately, retain all three handoffs and update the pinned cross-platform manifests. Obtain owner authorization before merging to master; do not force-push or delete the original branches. The owner is handing further integration decisions to Claude Code, not requesting a merge by this document.
3. **Resolve the shared contract.** Review the candidate proposal and remaining semantic differences (bitrate units/ranges, ACKs, timeouts, focus and epoch recovery). All three agents provisionally agreed to a candidate contract, not a normative freeze. Obtain owner approval, update docs/PROTOCOL.md and shared fixtures consistently, and test both implementations against the same corpus.
4. **Establish a safe real-hardware connection.** Start with H01–H04. Use the actual available Linux computer and Android phone (reference targets: Debian 13 or Ubuntu 24.04 amd64, Galaxy A54 and Beelink). Verify actual OS/controller, secure BR/EDR socket, SDP, bond, permissions and first-use identity. Fixed WaveLink service UUID: 9f6b53ce-22bf-4cf9-9c3f-7a2fb4c845e1. Resolve the RFCOMM channel through SDP, not a hard-coded channel. The Android bench is debug-only and requires an OS bond, explicit local consent and per-session approval on a trusted controlled setup. Linux's production verifier must remain fail-closed until real security requirements are satisfied. If a safe bench path is not available on both sides, implement and review one with the owner rather than weakening the production gate.
5. **Get the complete audio path working.** Linux virtual sink → PCM → Opus → authenticated RFCOMM → Android protocol → Opus decoder → AudioTrack. Start with the Balanced profile (48 kHz stereo, 128000 bit/s, 20 ms frames, 60 ms target buffer). Check actual audio, channel ordering, STOP/ACK flush, local mute, volume, routing ownership, reconfiguration, interruption and reconnect. Re-run digital integration and platform tests after fixes.
6. **Complete secure production enrollment.** Agree on independently authenticated first-use identity and mutual proof, bind to the live OS bond, wire persistent registry and revocation into both sessions, and test key change/replay/reconnect. Android's candidate TLS 1.3 engine is one proposal; agree on a reviewed shared design before using it. No trust-on-first-use, insecure RFCOMM fallback, fake verification booleans or trusting MAC/name/HELLO alone. Do not remove debug/release gates to make tests pass.
7. **Measure and polish.** Complete H05–H17 with real evidence: acoustic latency (not RTT), soak, screen-off, power/thermal, calls/focus, reconnect, RF conditions, accessibility, offline and upgrades. Tune actual buffer and rate behavior. Finish fonts/icons/licenses, desktop and APK/DEB install/upgrade/uninstall, dependency locks, SBOM and signing. Keep secrets, personal identifiers and raw user audio out of the repo.

## 5. Definition of a successful handoff completion

- The existing three implementations have been reconciled and tested as an explicit source revision tuple.
- Actual Phase 1 Linux-to-phone Bluetooth playback works reliably on the owner's hardware, with security and consent preserved.
- CI and physical results are separately documented with exact revision and artifact provenance; hardware tasks are not checked off based on simulation.
- Remaining TODOs and known limitations are updated honestly. Obtain owner authorization for merging/release and any change in scope.
- **Do not start Phase 2 microphone development.**

The three detailed handoff documents remain the primary source for implementation-specific paths, build commands, test evidence and blockers. This master document is the starting point for Claude Code.
