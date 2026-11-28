# WaveLink Phase 1 — Agent 3 handoff for Claude Code

Date: 2026-11-28. Owner direction: prioritize substantive software, then finish integration and physical verification on a real Android phone and Linux computer. This is a development handoff, not release approval.

## 1. Repository / ownership

Repository: https://github.com/ekkus93/wavelink
Original specification: 6365cecb6ab952a3335c5fca2a29d75e8027c138.
Verified master at last inspection: 4e5d598a7dbf233ff8776a23506822678e6e6726.
Three parallel branches are independent; do not assume master contains the implementations:

| Branch | Ownership | Observed or pinned revision |
|---|---|---|
| ralph/wavelink-android | Android application and receiver | b52c368ad64dc40d0ad6f010744fb677ac92b564 (engine candidate) |
| ralph/wavelink-linux | Linux application, daemon, desktop, packaging | ac17eec3bde34fba46f1489ba3d6d9a9759b9cdc (engine candidate) |
| ralph/wavelink-integration | Shared fixtures, simulations, CI, tests, coordination | 55a3501b9df0f4ff393289719a830f1a2ac4ce0e (engine candidate code before this handoff) |

Refresh heads and exact CI before starting; the other agents may advance independently. No master merge or release is authorized by this handoff. Use a local disposable integration worktree or owner-approved integration branch after inspecting changes and conflicts; preserve branch ownership until the owner approves a merge. Do not replace working code with the Python models. Do not implement microphone capture or permission; Phase 2 is deferred.

Read all seven normative documents under docs/ (SPEC, PHASE_1_TODO, PHASE_2_TODO, PROTOCOL, UI_UX, DESIGN_SYSTEM, HARDWARE_VALIDATION) and all three agent TODO files. The candidate proposal is not yet an approved normative amendment.

## 2. Integration assets already implemented

- protocol/reference.py: independent bounded framing/JSON oracle.
- protocol/candidate.py and protocol/session.py: executable candidate schema and two-role reference session/authorization model. No platform security claim.
- protocol/fixtures/v1.json: original 15 independent framing vectors. candidate-v1.json: 24 positive frames spanning all 16 Phase 1 message types. candidate-negative-v1.json: 14 rejection vectors. Hex representation is lossless; decode before use. Candidate vectors are not a session transcript and do not authorize physical exchange.
- simulator/transport.py, sender.py, playout.py, benchmark.py: deterministic ordered short I/O and queue models, epoch/sequence guards, control ordering, congestion, stall, virtual clock drift and synthetic throughput.
- tests/test_audio_regression.py: actual libopus stereo encode/decode in reference transport at 10/20 ms; exact sample counts and duration, trimmed correlation/RMS.
- tests/test_session.py and test_candidate_corpus.py: semantic range/type/schema rejection and paired reference lifecycle, security/consent, heartbeat/deadlines, retry cancel.
- tests/cross_language/: actual pinned Rust/Kotlin framing, semantic rejections, host session + encoder -> receiver dispatcher, and newer actual Linux Engine -> Android PhoneConnection process test. Separate revision manifests preserve reproducibility.
- design/tokens.json, generate.py and assets/: shared palette including supplemental roles, typography, motion, spacing, generated CSS/TS/Kotlin constants and original SVG marks. Font licenses, launcher/desktop raster assets and actual visual review remain open.
- tests/packaging/audit.py: offline APK/DEB inspection and SHA-256 evidence. Tests use synthetic metadata; inspect real packages when available.

## 3. Verified CI evidence, not latest-branch claims

| Integration revision | CI run | Evidence |
|---|---|---|
| 998f2e6b5a5e893754a83e000b608f812bb2dfb2 | https://github.com/ekkus93/wavelink/actions/runs/46196601329 | Initial reference and pinned framing green |
| df45943eb2a6e06e1e8553193120017d173803a7 | https://github.com/ekkus93/wavelink/actions/runs/46197238713 | Six virtual hours clock drift, sender/receiver bounds and 27 reference tests |
| 62baa172c2dbc87c51edfa491edc15bc73f7685e | https://github.com/ekkus93/wavelink/actions/runs/46198265152 | 42 reference tests, complete candidate positive/negative corpus |
| 4d00ea4f68fb3ff890982fe57a4f63b69c0c0c59 | https://github.com/ekkus93/wavelink/actions/runs/46198439965 | Actual host state/Opus to actual phone dispatcher: 22 packets, 2 intended gaps, two epochs and byte-for-byte capture |
| 7c857e45d6925a7c7af68a05b9d089ad026997a8 | https://github.com/ekkus93/wavelink/actions/runs/46198716910 | Actual Rust schema: 23 accepted control examples, 13 malformed rejections; Kotlin receiver: 8 malformed/unauthorized rejections before engine |
| 37f9814088830b7c1ce06ce1ff53e49a150e9a2d | https://github.com/ekkus93/wavelink/actions/runs/46198853755 | 49 reference tests including package audit logic |
| ac4bf52a806894e12952df925f00f2d28a94c88a | https://github.com/ekkus93/wavelink/actions/runs/46199041933 | 51 reference tests including supplemental contrast and typography generation |
| 55a3501b9df0f4ff393289719a830f1a2ac4ce0e | https://github.com/ekkus93/wavelink/actions/runs/46199276946 | Actual Engine/PhoneConnection job passed: 24 native Opus packets, two profiles, acknowledged STOP and expected EOF cleanup; three jobs green |

The first expanded session CI failed due to an incorrectly escaped surrogate fixture, corrected in 62baa172c2dbc87c51edfa491edc15bc73f7685e. Do not infer all historical runs were green. Candidate-framing revision manifest: Android b35e180b2444f1fa9d244d27873746e9294ff599, Linux 1c6433b219dd6ecdac1dded6bcf99044795d7265. Candidate-engine revision manifest is separate (table above). CI artifacts identify all revisions and checksums.

## 4. What to finish first

1. Inspect the latest agent commits, platform TODO/evidence and actual CI failures. Resolve integration conflicts using an explicit candidate tuple. Run the independent reference suite and both cross-language CI jobs. Preserve exact-revision provenance; re-run when platform heads change.
2. Freeze the semantic contract with owner approval. Review docs/integration/PROTOCOL_FREEZE_PROPOSAL.md. Both agents use bits/sec provisionally; Android's actual dispatcher implements flattened accepted SELECT_ACK and candidate enums, Linux has agreed to the proposal. Remaining differences to settle include rejected START_ACK behavior (Android closes on engine-prepare failure at tested older revision; host may return ready), exact supported HELLO list semantics, integer bitrate granularity (Linux internal kbps conversion may reject nonmultiples of 1000), heartbeat/bitrate deadlines, focus suspend/reset and negative ACKs. Check newer source before changing. Update normative protocol and fixtures only after explicit agreement, then test both sides on identical corpus.
3. Promote actual worker path to full product: Linux HostWire/Engine + native RFCOMM and PipeWire adapter + daemon/IPC/routing; Android PhoneConnection/PhoneWireSession + secure service + JNI decoder/PlaybackWorker/AudioTrack. Use existing production code rather than reinvention. Verify queue age, exact PCM framing, STOP flush barrier and old-generation invalidation, writer stall teardown and real codec handoff. The inspected Linux Engine has no explicit graceful CLOSE method. The actual worker test passed expected EOF cleanup after both acknowledged STOPs; this is not graceful protocol CLOSE. Check newer changes.
4. Test actual Linux virtual sink -> Linux encoder -> Android decoder/AudioTrack with isolated graph and emulator/real phone. On the test process connection, the Android sink counts packets/synthetic samples only; the byte-perfect earlier test captures raw Opus, not decoded PCM. Native Android instrumentation is a separate platform CI gate. Add two-channel reference signal comparison, duration, gain, focus, mute and no stale PCM on reconnect; lossy codec comparison is not bit equality. Run real-time soak in addition to accelerated models.
5. Complete desktop/Android UI wiring and accessibility; no fabricated production stats. Consume shared tokens from an exact revision, bundle licensed local font/icon assets, generate reviewed screenshots and launcher/desktop icon sizes. User expects code first, hardware/polish last, but do not remove acceptance requirements.
6. Build actual APK/DEB, verify install/upgrade/uninstall, dependency locks, signing continuity, checksums and SBOM/licenses. Run package audit utility. Use Debian 13 and Ubuntu 24.04 user sessions; no root at runtime. Name conflict review before public release. No Phase 2.

## 5. Reproduction commands

From integration root:

    python3 -m unittest discover -s tests -v
    python3 -m simulator.benchmark --ticks 20000
    python3 -m simulator.benchmark --ticks 20000 --bytes-per-tick 8 --stall-from 3000 --stall-ms 500
    python3 design/generate.py --output /tmp/wavelink-tokens
    python3 design/generate.py --output /tmp/wavelink-tokens --check

System libopus runtime is required for reference tests. Cross-language jobs in .github/workflows/integration.yml contain exact Rust/Kotlin/Java and temporary checkout commands; use the pinned revision manifests. For Linux workspace follow platform README and CI (Rust 1.88.0, libopus-dev, cargo fmt/clippy/test/build --locked). For Android use its CI-selected SDK/JDK/Gradle and run JVM, lint, APK, native/emulator instrumentation. Do not treat a previously generated APK as a newer revision artifact.

Audit after actual builds (replace placeholders with exact revision strings and package paths):

    python3 tests/packaging/audit.py --apk app.apk --android-sha FULL_ANDROID_SHA --deb wavelink.deb --linux-sha FULL_LINUX_SHA --output evidence/package-audit.json

## 6. Real-device work for Claude Code

Verify device/host identity, actual OS/controller/SDK, available tools and consent; don't assume a specific hardware configuration. Reference targets in SPEC: Galaxy A54 and Beelink mini PC, Debian 13 / Ubuntu 24.04 amd64. Start with H02/H04 feasibility before polishing.

- Record exact APK/DEB hashes, source tuple, Android version/API, Linux distribution/kernel, BlueZ/PipeWire/WirePlumber and controller details. Use adb devices, adb install -r with the intended APK and standard user-session inspection such as bluetoothctl show, wpctl status and pw-cli ls Node as appropriate. Do not globally restart services, alter Bluetooth policy or grant insecure permissions just to pass.
- Verify authenticated/encrypted BR/EDR link, OS bond and actual first-use peer identity binding (H02). Secure socket + bond + unauthenticated HELLO are not enough to establish MITM protection. If platform evidence cannot demonstrate secure first-use, fail closed, document exact blocker and work with owner on approved secure onboarding; do not bypass gates.
- Run deterministic radio throughput/RTT test H04 on the actual adapter/phone, then H05 stereo playback, H06 route ownership, H07 calibrated acoustic latency with >=30 pulses/profile. RTT is not acoustic latency.
- Run H08–H17 real soak, screen-off/notification, reconnect/suspend/kill, call/focus/route, RF load, power/thermal, accessibility, offline and upgrades. Use synthetic audio, redact addresses and names in shared logs. Physical H01–H17 are all NOT RUN by Agent 3. Record exact results using docs/PHASE_1_HARDWARE_TODO.md and docs/HARDWARE_VALIDATION.md; no fabricated pass or measurements.
- Keep signing keys, personal data and raw PCM out of git. Require owner consent to merge, release or start Phase 2.

## 7. Known scope limits

No claim of final software-ready or release-ready product. Reference playout uses descriptors/fluid clock model, not real resampling or PCM PLC. Benchmark reverse delivery ticks are virtual and not RTT. Package audit is not full dependency/license security analysis. No production Bluetooth authentication, real phone/computer access, actual package install or physical results in this session. Full production end-to-end and exact latest platform CI remain to be verified. No changes to other agents' branches or master by Agent 3.

## Latest cross-platform private-graph checkpoint

Integration 8d714cc8f6064b3d44236dd2fc5976a285d256d6, CI https://github.com/ekkus93/wavelink/actions/runs/46200513840: all three jobs passed. Engine/graph pins: Android bf00a27a9798dd3b6892ea441548060feb1bf964, Linux 477229234d98c43f0460126f014945f916a751d2. Older framing pins remain separate. Actual Linux PipeWire LiveSession, PCM ring, native Opus encoder, Engine and actual Android PhoneConnection/StdioReceiver ran over private UnixStream pair in a private PipeWire/WirePlumber graph. Injected 440 Hz left / 660 Hz right synthetic stereo. Captured 16 wire packets, 16 signal-bearing frames. Independent native Opus tap decode found left correct/wrong tone power ratio 207.63 and right correct/wrong ratio 207.59. Android receiver accounted for all packets; STOP acknowledged, sink retired, expected EOF cleanup. These are test signal power ratios, not acoustic measurements, and receiver does not decode PCM in this test. No physical Bluetooth or Android AudioTrack proof. All H01–H17 remain open.

New sources: tests/cross_language/graph_host.rs and private_graph.sh; workflow candidate-engine runs both actual worker and private graph tests. Reproduce in a private dbus-run-session per CI. Do not run the synthetic graph against a normal desktop session.

Latest observed Linux platform CI 46199588902 at 477229234d98c43f0460126f014945f916a751d2 passed, including development DEB build (not full desktop release package). Linux daemon still does not own LiveSession; see docs/linux/CLAUDE_CODE_HANDOFF.md on Linux branch. Android branch handoff docs/android/CLAUDE_CODE_HANDOFF.md documents the debug bench listener and Agent 1 agreement with provisional full contract. Android application CI 46200345438 at bf00a27a9798dd3b6892ea441548060feb1bf964 failed min API 31 lint due to InputStream.readNBytes (API 33); inspected newer Android e904da7d951ee6acc699a59bd9aa74ce7a9618ff and verified code replaces it with bounded reads. Newer exact CI not yet established here. This is separate from the green pure protocol/worker integration. Refresh both platform heads and evidence before deployment. All three agents now provisionally agree on proposed contract; owner-approved normative freeze and security policy remain required. No merge or cross-branch modification by Agent 3.
