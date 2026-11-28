# WaveLink UI/UX and workflows

Normative behavior; appearance tokens in DESIGN_SYSTEM.md. Both applications must look like one premium audio product. Android Compose Material 3, Linux Tauri/React with M3-aligned MUI. All states have real data; mock values are restricted to explicitly labeled fixtures/previews.

## Navigation and screens

Android bottom navigation Home, Devices, Settings; top app bar WaveLink + contextual actions. Adaptive layout for landscape, large font, tablet; no clipped controls. Devices and diagnostics reachable from Home. On first launch explain phone as speaker, offline nature, required companion package, privacy and permission request. Skip/deny paths remain functional for Settings/help. No microphone affordance/permission Phase 1.

| Screen | Required contents/actions |
|---|---|
| Home disconnected | large waveform mark, Ready to connect or Listening status, Start listening / Stop listening; Authorize computer, recent authorized host, Bluetooth state and setup help |
| Home connecting | state-specific progress, peer name/address suffix, cancel, pairing instructions, retry on error |
| Home authorization | explicit approve/deny, peer fingerprint/identity evidence and OS confirmation status, timeout; approval cannot be hidden behind generic permission dialog |
| Home connected | device identity, Connected / Streaming / Idle / Suspended text+icon, actual audio route, live level/waveform, local stream volume slider, mute, codec/profile, estimated delay/RTT, Disconnect, Stop listening |
| Devices | authorized peer list, last connected, connection status, rename local label, forget with confirmation (disconnect if active), authorize new computer; separate OS bond state |
| Settings | theme System/Dark/Light, optional dynamic color default off, audio profiles, custom controls, reconnect, listening/background behavior, diagnostic export, About/licenses |
| Diagnostics | connection stage, negotiated format, RTT, queue depth/age, underruns/drops, retry count, version, permission/adapter/audio focus status; copy/export sanitized report with explicit confirmation |
| Notification | listening/connected state, mute/unmute when meaningful, disconnect/stop; action works while screen off, does not reopen UI unnecessarily |

Linux desktop sidebar Overview, Devices, Audio, Diagnostics, Settings. Responsive minimum 720x480 target; at narrow sizes use compact rail or drawer and scrolling. Native window controls; close hides window only if supported tray is active and user has been informed, otherwise normal close while daemon continues. Tray optional on desktops lacking host support; CLI and app launcher remain usable.

| Screen | Required contents/actions |
|---|---|
| Overview | device card, connection/streaming state, real waveform, sink availability/default state, PipeWire volume/mute, profile, stats, Test sound, Connect/Disconnect |
| Devices | scan/stop scan, paired and discovered lists, compatibility/service status, OS pairing flow, authorize, select/connect, forget, Bluetooth adapter selection |
| Audio | profile and advanced bitrate/frame/buffer settings, sink selection/default route opt-in, restore policy, test tone, actual format, meaningful validation errors |
| Diagnostics | daemon/IPC/Bluetooth/PipeWire status, telemetry/counters, last actionable error, retry, export report, no raw audio |
| Settings | system/light/dark, autostart (on after onboarding consent), reconnect, close-to-tray, route policy, reset prefs confirmation, About/licenses |
| Tray | status, connect/reconnect, mute, test sound, disconnect, open app, quit UI/stop daemon explicitly distinguished |

## First-run user journey

1. Install APK and .deb (document sideload confirmation and desktop launch). No runtime Internet needed. Linux first-run checks user-session PipeWire, WirePlumber, BlueZ and adapter; guide user to OS settings or show package repair instructions only if needed.
2. Open WaveLink on phone, start listening, grant only necessary Nearby Devices permissions. Explain OS discoverability prompt; request time-limited window on Authorize new computer.
3. Open WaveLink on Linux, Add device -> scan (bounded time, cancellation); show name/address suffix and compatibility unknown until service discovery. Stop scan before connect. Select intended phone.
4. OS pairing confirmation on both devices; show matching numeric comparison if available. Secure association and app approval on both sides; deny/reject if unmatched or timed out. Persist only approved bonded identity. First connection initiator is Linux.
5. Negotiate Balanced profile. Create sink and present explicit checkbox to make WaveLink default now and automatically next time; not preselected. User can instead select sink in OS audio settings.
6. Play short user-initiated test tone directed only to WaveLink, not current default; volume warning and stop. Show success only after user confirms audible sound (transport test alone is not acoustic proof).
7. Setup complete. Remember preferences and authorized peer. No further terminal commands for routine use.

## Everyday use

Linux daemon autostarts at login if enabled. On phone, opening app offers Start listening (or starts only if prior explicit auto-listen preference and platform permits). When listening, authorized host may connect/reconnect automatically if enabled; if multiple peers remembered choose preferred host or first explicitly selected, never mix. Select sink if not auto-routed. Play any application audio; phone screen may turn off. User may mute locally, change profile, inspect stats or disconnect. Phone stop listening cancels reconnect; Linux explicit disconnect suppresses automatic reconnect until explicit Connect or new user-started session policy. Document exact retry intent and expose it on both UIs. Closing phone activity doesn't stop user-started active foreground service; force stop/reboot requires user action. Unpair/forget on either side revokes local approval; stale remote approval cannot bypass bond or local authorization.

## State copy and recovery

| State | Display and action |
|---|---|
| Bluetooth disabled | Bluetooth is off — Open Bluetooth settings; no repeated permission prompt |
| Permission denied | Nearby Devices access needed — Grant / Open settings; explain denial |
| No adapter | No Classic Bluetooth adapter detected — Retry / Help |
| Discovering | Looking for phones — Cancel; timeout shows Start listening instruction |
| Pairing/authorizing | Confirm on both devices — Cancel; never auto-accept |
| Connecting/negotiating | Connecting / Preparing audio — Cancel; distinguish protocol mismatch |
| Connected idle | Connected · Ready for sound; waveform at zero |
| Streaming | Streaming audio; waveform from PCM level only; mute clearly labeled |
| Focus suspended | Playback paused by Android — wait for focus/Resume if appropriate |
| Weak/stalled link | Reconnecting, attempt and next retry; manual disconnect |
| PipeWire unavailable | Audio service unavailable — Retry / Help, no false connected-audio state |
| Unauthorized/busy | Computer not authorized / Phone in use — instructions, no silent takeover |
| Terminal failure | Disconnected + specific reason; route restoration outcome; retry |

Distinguish Bluetooth connected from audio streaming and system default. Missing telemetry is "Unavailable" or em dash, not zero. RTT labeled round trip; latency estimate explicitly not acoustic latency. Use state text, icon and color; no color-only signals. Do not surface raw Bluetooth addresses in normal UI beyond suffix.

## Interaction and accessibility acceptance

48 dp Android / 44 CSS px recommended desktop targets, keyboard tab/arrow/Enter/Escape, visible focus, semantic labels and TalkBack announcements for state changes (not each meter tick), correct heading order, WCAG 2.2 AA contrast targets, 200% text scaling without clipped primary actions, reduced motion, no flashing waveform. Test connected, idle, muted, pairing, error, permissions, retry, screen rotation, dark/light/system, narrow/wide, long/localized names, empty lists. Meter updates limited to 20–30 fps foreground; accessible text value throttled; stop animations when hidden. Confirm destructive forget/reset, not routine disconnect. Preserve UI navigation and settings across activity/window recreation. Phase 2 adds separate speaker and microphone cards, consent and persistent capture indicator; no hidden capture.
