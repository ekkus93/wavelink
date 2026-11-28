# WaveLink hardware validation

Status: no physical tests executed. Hardware checks cannot be marked complete based on simulator, compilation or CI. Record PASS/FAIL/BLOCKED/NOT RUN for each case, actual measurements and exact build SHA, not just subjective success. Do not block independent software tasks while awaiting hardware. Phase 1 public release requires required hardware results or explicit user-approved exception.

## Test environment and evidence

Reference Beelink mini PC + Galaxy A54, plus Debian 13 and Ubuntu 24.04 amd64 on available hardware, Android API 31+ minimum and current target device. Record OS/desktop/session, kernel, BlueZ/PipeWire/WirePlumber versions, Bluetooth controller/firmware and BR/EDR capability, Android model/version/build/API, APK and DEB hashes, power settings, distance/interference, profile, exact Git SHA. Use test audio not private conversations. Redact MACs, peer names, personal data from shared logs. Save timestamps, sanitized daemon/Android logs, screenshots, counters, measurement method and evidence location. No root or global config changes for normal tests. Separate optional diagnostic commands from normal setup.

## Phase 1 tests

| ID | Test procedure | Required evidence / pass |
|---|---|---|
| H01 | Fresh install APK and .deb, launch both on each Linux target | Dependencies resolved, service starts per-user, no root runtime or network access; uninstall/upgrade tested |
| H02 | Enable phone listening, discover from Linux, pair via OS, approve both | Secure authenticated/encrypted BR/EDR RFCOMM verified with platform evidence; peer approval bound to bond; no hidden APIs; reject insecure pairing/unauthorized peer |
| H03 | Deny permission/pair/app authorization, try a second unauthorized host, forget/unpair | No audio before approval; clear recovery; revoked host cannot reconnect; only one active host |
| H04 | Baseline transport send deterministic payloads 15 min, profile rate and burst tests | Measured sustained throughput, stalls, RTT p50/p95, no corruption; support 192 kbps payload plus overhead with margin or document profile constraint |
| H05 | Connect, choose virtual sink in OS audio settings, play browser, VLC, system sound | Actual phone output, stereo L/R known test file (account for mono hardware), audio level/volume/mute; test sound only routed to WaveLink |
| H06 | Test default route opt-in/out, manual change while connected, disconnect and fallback | Prior route restored only if still owned and available; no override of manual route; sensible behavior when no other sink |
| H07 | Measure latency by calibrated electrical/acoustic capture using synchronized measurement or dual-channel recorder with reference and phone output; repeat >=30 pulses/profile | Report p50/p95/p99, method and uncertainty; Balanced p50 <=150 ms; low latency p50 <=75 ms stretch, not silently claimed; separate RTT estimate |
| H08 | 8-hour Balanced playback, changing volume and foreground/background | No crash/deadlock, no accumulating latency, bounded queues, counters/CPU/RSS, audio drop/underrun report; no unplanned disconnect in controlled conditions |
| H09 | Screen off/lock for >=30 min, rotate, background UI, notification mute/stop | Service remains active while permitted, controls work, no duplicate engine; force-stop clearly stops, user can restart |
| H10 | Move out of range, return, toggle Bluetooth off/on on each side; repeat >=10 | No old audio, recovery with approved peer, median <=5 s from both ready in range (exclude OS/user time), p95 reported; deliberate disconnect does not reconnect |
| H11 | Suspend/resume Linux, kill daemon, kill Android process, reopen UI, restart PipeWire session | Recovery or clear manual instructions; no stale node/socket/notification, no unauthorized reconnect; Android OS limitations recorded |
| H12 | Incoming call / competing media / focus loss; plug/unplug headphones; change route | Safe suspend/duck according to Android focus policy, actual output route shown where observable, no unintended speaker reroute; resume fresh audio |
| H13 | Coworking-like RF load / competing Bluetooth traffic; profiles Economy/Balanced/High/Low/Auto | Capture underruns, stalls, bitrate/queue adaptation and recovery; no unbounded latency, no repeated reconnect loop or bogus metrics |
| H14 | Battery and thermal baseline, 60 min screen-off streaming vs idle with same settings | Record battery delta, CPU, temperature, Android energy estimate; no thermal throttling or runaway wakelock; establish budget using measured baseline |
| H15 | UI walkthrough on both systems, dark/light/system, long device names, large text, keyboard/TalkBack | Screenshots + accessibility findings; no blocked essential action; actual stats and state labels; no Phase 1 mic permission |
| H16 | Disable Wi-Fi and Internet; run normal setup/reconnect/stream | Bluetooth only, no cloud or runtime font/icon downloads |
| H17 | Package upgrade/reinstall, uninstall, reboot, restore preferences | Document signing continuity, state migration, no orphan sink/process; reboot behavior honest; user consent preserved/revocable |

H04 is an early spike, before extensive product development; H02 secure channel feasibility likewise. If hardware unavailable, collect reproducible commands/fixtures and exact blocker, proceed with unrelated work. Do not label a software simulation as radio coverage. H07 without calibrated equipment may produce only an estimate and remains pending.

## Phase 2 tests (deferred)

M01 deny/revoke mic permission and verify no audio capture; M02 explicit consent, real Android mic indicator, local mute/stop action and Linux source lifecycle; M03 full-duplex video call/browser/recorder compatibility, no route conflict; M04 speaker-to-mic acoustic echo path, compare cancellation/noise suppression on/off, measure residual echo and speech distortion; M05 full-duplex latency and sustained throughput under interference, bounded queues; M06 app background, call/focus loss, screen lock, mic privacy switch, disconnect and crash release resources; M07 old Phase 1 peers stay speaker-only. Define numerical targets from Phase 1 hardware results and Phase 2 proof of concept before release. Never record real conversations for test evidence without consent.

## Report template

- Test ID, date, tester, exact SHA, package hash:
- Device/environment/profile and prerequisites:
- Steps, expected/actual result:
- Measurements (units, sample count, p50/p95/p99 when applicable, uncertainty):
- Evidence path / sanitized logs / screenshots:
- Result PASS / FAIL / BLOCKED / NOT RUN:
- Reproduction notes, issue/task, retest SHA:
- Explicit exception approval if applicable:

Maintain separate hardware results in docs/hardware-results/ (no personal data). A task may be software-complete while hardware remains unverified; release signoff must list all exceptions and owner approval.
