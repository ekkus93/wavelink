# WaveLink Android — Claude Code handoff

Date: 2026-11-28. Agent 1. User direction: implement the bulk of the Android code in ChatGPT; finish device-specific validation and remaining integration in Claude Code with access to a real Android phone and Linux PC.

## Source and workflow

- Repo: https://github.com/ekkus93/wavelink
- Android branch: ralph/wavelink-android; implementation checkpoint c886ec2342608ef01b6f7a29c71b68941dc52a80. Handoff commit follows this checkpoint. Refresh exact branch head before working.
- Master specification/prompt baseline: 4e5d598a7dbf233ff8776a23506822678e6e6726. Do not merge without owner approval.
- Agents 2/3 own ralph/wavelink-linux and ralph/wavelink-integration. Read docs/PHASE_1_COORDINATION.md on the integration branch at a pinned revision. Do not overwrite their work or silently change shared contracts.
- Read docs/SPEC.md, PROTOCOL.md, UI_UX.md, DESIGN_SYSTEM.md, HARDWARE_VALIDATION.md, PHASE_1_ANDROID_TODO.md and the Android-specific notes. Phase 2 microphone is out of scope.

## What is implemented

| Area | Relevant code |
|---|---|
| Kotlin/Compose project | android/settings.gradle.kts, app/build.gradle.kts, protocol/build.gradle.kts |
| Binary protocol and strict JSON | protocol/.../FrameCodec.kt, ControlJson.kt, pinned Agent 3 fixtures |
| Wire handshake and state | PhoneSession.kt, PhoneWireSession.kt, MediaTimeline.kt |
| Real duplex transport runner | PhoneConnection.kt: bounded reader queue, control order, cancellation, heartbeat, 500ms write watchdog |
| Secure Bluetooth RFCOMM | app/.../transport/RfcommHost.kt, fixed service UUID, OS bond requirement, explicit per-session bench approval |
| Android foreground service | service/WaveLinkService.kt, BridgeState.kt: notification stop/mute, generation guards, wake lock, preferences |
| Native Opus | app/src/main/cpp/opus_jni.cpp, CMakeLists.txt, audio/OpusDecoder.kt |
| Actual audio playback | audio/PlaybackWorker.kt, AudioTrackSink.kt: per-epoch decoder and track, bounded queue, local gain, focus, PLC, provisional drift correction, route and counters |
| UI | MainActivity.kt, ui/WaveLinkScreen.kt, ui/theme/WaveLinkTheme.kt: Home/Devices/Settings/Diagnostics, dark/light/system, pairing UX, consent, real stats and sanitized clipboard report, original W icon |
| Automated verification | .github/workflows/android.yml, JVM tests, API 31 x86_64 emulator JNI tests, newer playback/UI screenshot instrumentation |
| Cross-process interoperability | protocol test-only StdioReceiver.kt, docs/android/CROSS_PLATFORM_TEST.md |

The actual radio-to-speaker path is wired, but not tested on real Bluetooth hardware. The receiver adopts the full Agent 3 candidate semantic contract (integer bit/s, flattened SELECT_ACK, enum table, counter limits, strict JSON, control and media sequence rules). This is Agent 1 agreement with the proposal, not owner-approved normative freeze. No production release until the shared contract is frozen and tested with Agent 2.

## Security gate — important

Only debug builds can run the local bench listener. It requires explicit confirmation in the UI, secure RFCOMM (not insecure socket), an OS bond and a separate user approval for every connection. The user sees the actual bonded peer name and address suffix. No trust is persisted. This does NOT establish authenticated MITM-protected first-use pairing; a bond/name/HELLO nonce alone is insufficient. Do not remove the debug gate to make a release build connect. Confirm the actual pairing security properties and choose an independently authenticated onboarding mechanism with Agent 2/3 before enabling production trust, then implement persistent authorization, unpair/revoke and replay/identity tests. Do not use the bench APK in public or with untrusted peers.

## Build and test on a local computer

Toolchain chosen: JDK 17, Gradle 8.11.1, AGP 8.9.2, Kotlin 2.1.20, Android SDK 35 / min API 31, NDK 27.2.12479018, CMake 3.22.1, libopus 1.5.2 pinned archive SHA256. Initial Android ABIs arm64-v8a and x86_64. Follow CI workflow SDK provisioning. Gradle wrapper binary and full dependency locks not yet committed; use the pinned Gradle installation.

    git switch ralph/wavelink-android
    cd android
    gradle --no-daemon :protocol:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
    adb devices
    adb install -r app/build/outputs/apk/debug/app-debug.apk

On emulator or connected Android device:

    gradle --no-daemon :app:connectedDebugAndroidTest

The APK and CI reports are available as exact-SHA GitHub Actions artifacts. Never attribute an old run to a newer commit. Test APKs are debug-signed and not release packages. No signing key in repo. No microphone permission. Runtime uses Bluetooth only; native library is downloaded and checksum-verified at build time.

## First physical smoke test (highest priority)

1. Verify Galaxy A54 model/Android API, Android Bluetooth permissions, Beelink/Linux BlueZ/PipeWire versions and adapter BR/EDR capability. Read HARDWARE_VALIDATION H01–H04.
2. Use the debug APK on a trusted isolated PC/phone. In WaveLink, grant Nearby Devices, enable notification controls, make discoverable for 2 minutes, pair from Linux with explicit matching OS confirmation, start local test listener and accept warning. Pairing security evidence still needed.
3. On Linux use the Agent 2 client from its exact verified revision. WaveLink service UUID: 9f6b53ce-22bf-4cf9-9c3f-7a2fb4c845e1. Resolve actual RFCOMM channel through SDP, never hard-code it. Both sides must agree on the candidate schema and approval flow.
4. Confirm the phone's actual paired peer, tap Approve this test session, verify Linux peer approval, HELLO/AUTH/SELECT/START exchange, 128000 bit/s, 48 kHz stereo, 20 ms, 60 ms target. Host must not send audio before START_ACK.
5. Direct known tone or media into WaveLink Speaker on Linux; confirm actual phone output, channel ordering, local mute/volume, receiver buffer, counters and RTT. RTT is not acoustic latency. Check debug state and sanitized diagnostics. Stop, verify STOP_ACK and no stale audio, reconnect (new approval), test screen off.
6. Capture evidence against exact SHA. Use adb logcat/dumpsys audio and service diagnostics as needed, sanitize all identifiers; collect Bluetooth pairing/radio evidence on Linux with appropriate trusted-device tools. No real radio test has run here.
7. If protocol exchange fails, compare both platforms' exact logs, message sequence, JSON fields and proposal before changing code. Use StdioReceiver harness and cross-branch integration test to isolate wire mismatch without Bluetooth.

## Remaining work prioritized for Claude Code

P0: Make the controlled hardware pipeline work reliably. Verify actual secure socket/bond behavior, service discoverability, RFCOMM channel, host pairing/approval, exact wire schema, native arm64 library, foreground service permission types on current Android, real AudioTrack buffer capacity and playback route. Diagnose actual issues rather than removing checks.

P0: Finish production first-use identity verification and persistent trusted-peer registry with revocation; release remains blocked. Resolve shared schema freeze with Agents 2/3 and owner, then test the actual two implementations together. UI displays host-selected profile; no phone-side wire profile request exists in v1.0.

P1: Playback correctness under real device constraints. Current worker uses bounded compressed queue, conservative flush on backlog, bounded +/-500 ppm AudioTrack playback-rate adjustment, and terminates/requires a fresh session on focus loss rather than implementing complete suspend/resume. Validate combined actual buffer, measured drift, playback-head reset/underrun accounting, STOP/flush and reconnect races; refine rate control or implement resampler if needed. Check audio focus/call, route change, user stop and no stale epoch. Verify screen-off and wake lock behavior, notification actions and permission revocation. Check Bluetooth socket close latency on UI thread; move blocking teardown off main if necessary while preventing overlapping sessions. Add explicit retry/backoff and preferred host policy after verified persistent trust.

P1: Complete UI polish. Present code uses shared palette and type scale, original launcher W and temporary navigation glyphs, but actual Manrope/Inter/JetBrains Mono and Material Symbols assets/licenses are not yet bundled. Add local assets, generate/audit complete Material 3 roles, improve compact/landscape/large text layouts, test TalkBack, focus, reduced motion and system theme. Existing Compose fixture screenshots are CI-only, not a visual sign-off.

P2: Full automated regression and packaging. Complete all unchecked TODO acceptance criteria, including actual platform interoperability, negative/stalled transport cases, fuzz/property tests, dependency locks/checksums, SBOM/licensing, visual baseline review, release signing, user quickstart and hardware validation H01–H17. Do not start mic Phase 2. Distinguish emulator/native execution from radio/acoustic hardware evidence.

## Verified CI before handoff

- 711b79b983f5263a11f3693facaf8c031ab46865: https://github.com/ekkus93/wavelink/actions/runs/46197025160 — success including API 31 emulator native Opus decode tests.
- b35e180b2444f1fa9d244d27873746e9294ff599: https://github.com/ekkus93/wavelink/actions/runs/46198252462 — success wire dispatcher.
- ce480941911fccd129b9ff6bd1b2e57a39befffc: https://github.com/ekkus93/wavelink/actions/runs/46198350995 — success playback worker build/JVM/native tests.
- e4d86cb3d952aed5b3311e02d8259cdf73092ab1: https://github.com/ekkus93/wavelink/actions/runs/46198489654 — success duplex transport and fake-engine full handshake test.
- 98b508c5d433776d90450a0377d305dfa297df46: https://github.com/ekkus93/wavelink/actions/runs/46198625470 — success service/radio source build and existing instrumentation.
- 7b4a747312938be769076101018344b08d28b92e: https://github.com/ekkus93/wavelink/actions/runs/46198817001 — success complete initial Compose receiver UI build and existing instrumentation.
- b52c368ad64dc40d0ad6f010744fb677ac92b564: https://github.com/ekkus93/wavelink/actions/runs/46199057372 — build/JVM/lint succeeded; newly added real AudioTrack instrumentation and screenshots running at documentation time; verify final conclusion.
- c886ec2342608ef01b6f7a29c71b68941dc52a80: https://github.com/ekkus93/wavelink/actions/runs/46199291250 — current implementation checkpoint, CI running at documentation time. Recheck before installing.

No actual phone/PC hardware tests, complete two-platform wire compatibility or release readiness claimed. Keep Agent 1 ownership and branch isolation. Continue from the latest exact head and update evidence in the Android TODO; hardware tasks stay open.
