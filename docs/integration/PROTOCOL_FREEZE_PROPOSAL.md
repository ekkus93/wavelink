# Proposed v1.0 semantic contract freeze — approval required

Status: PROPOSAL, not a normative amendment to PROTOCOL.md. Derived from the initial protocol plus agent feedback. Do not enable production peer exchange based on this alone. Owner/agents should confirm one contract and then freeze the fixtures and independently test both implementations.

## Decisions requested

| Field | Proposal |
|---|---|
| bitrate (SELECT/SET_BITRATE/BITRATE_ACK) | integer bits/sec, 32000–256000 inclusive; default 128000. UI may show kbps; use explicit conversion. |
| buffer_ms | integer 30–150 inclusive |
| SELECT_ACK | accepted: boolean; if true, flatten the exact seven SELECT fields alongside accepted; if false, omit config fields and allow reason |
| START_ACK | stream:1, epoch (same request), accepted:boolean, optional reason only when denied |
| STATS | counters underruns, dropped_frames, rendered_samples nonnegative safe JSON integers (max 9007199254740991); buffered_ms integer 0–250; last_seq null or u32; muted boolean; epoch current positive u32 |
| BITRATE_ACK | epoch, accepted, bitrate; on acceptance echo requested bitrate; on denial echo still-active bitrate; host must not change encoder on rejection |
| JSON | strict UTF-8 object, max 4096 bytes, integer tokens only, max container nesting 8, reject unknown fields/duplicate keys/invalid UTF-8/nonfinite; no required canonical key ordering |
| Control sequence | per direction starts 0, exact next mod 2^32 on reliable socket; deliberate skips only on AUDIO |
| Audio sequence and timestamp | start at 0, permit forward gaps with timestamp delta matching skipped frame count and frame sample size; reject duplicate/backward/ambiguous half-range; bounded PLC as specified |

Proposed exact case-sensitive enum strings (not approved):

- AUTH_STATUS optional reason: user_denied, approval_timeout, unpaired, revoked, insecure_link, busy, onboarding_closed.
- SELECT_ACK optional denial reason: unsupported_codec, unsupported_format, invalid_config, unavailable.
- START_ACK optional denial reason: invalid_epoch, not_ready, unavailable, focus_lost.
- STOP required reason: user_stop, idle, reconfigure, focus_lost, resync, route_lost.
- CLOSE required reason: user_disconnect, authorization_denied, protocol_error, timeout, transport_error, unavailable, revoked, busy.
- ERROR required code: bad_frame, bad_json, bad_schema, bad_state, unsupported_version, unauthorized, invalid_epoch, timeout, codec_error, audio_unavailable, internal_error.
- STATS focus_state: focused, ducked, lost_transient, lost, unavailable.
- STATS route: speaker, wired_headphones, bluetooth, earpiece, usb, other, unknown.

All enum values are proposals; do not infer peer security from enum alone. ERROR detail optional max 256 UTF-8 bytes, sanitized. Keep the other fixed fields exactly as PROTOCOL.md defines.

## Suspend/resync

No additional message type proposed for v1.0. On focus/route loss, phone locally flushes and suspends; reports state using STATS when streaming, and host initiates STOP -> STOP_ACK -> fresh START when permitted. On a gap >60 ms, receiver may re-anchor (existing protocol). A fatal inability to safely re-anchor triggers ERROR(fatal=true) and reconnect. Nonfatal explicit reset request semantics would need agreement and a separate proposal; do not repurpose an unspecified ERROR code. Actual recovery deadlines and focus state transitions require state-machine tests.

## Security

No agreed platform proof of MITM-protected initial pairing yet. Secure socket APIs, a bond, matching display names, or unauthenticated HELLO nonce alone are not proof. First-use verification must be demonstrably bound to actual peer identity and cryptographic channel, or release remains blocked. Existing H02 evidence required; no insecure fallback. Simulator approval is synthetic and does not establish real radio security.

## Agent evidence

Android a7f24e071d1bea2ab58a30f54705f84d7f7ba0d6: docs/android/PROTOCOL_COORDINATION.md currently uses kbps. Linux 9f1ebe9b23638cb8dfc497b65aa19779da58e365: docs/linux/INTEGRATION_CONTRACT.md proposes bit/s and flattened SELECT_ACK. Agent 3's published candidate fixtures use bit/s. Request owner relay and confirmation from both agents; neither platform file modified here.
