# WaveLink protocol v1

Normative initial wire design. Phase 1 speaker only; reserve uplink capability for Phase 2 without implementing it. See SPEC.md. Freeze with cross-language fixtures before integration; changes before first release must update fixtures and version notes.

## Transport and trust

Bluetooth Classic RFCOMM, ordered reliable byte stream, Android secure server, Linux client. Private service UUID proposed: 9f6b53ce-22bf-4cf9-9c3f-7a2fb4c845e1. Do not register standard audio profiles or fixed RFCOMM channel; discover via SDP. Link authentication/encryption and OS bond are required, followed by app peer authorization. Socket security and onboarding verification are release gates. No plaintext TCP server in production. Simulator only binds private local endpoints. Bluetooth pairing keys remain OS-owned; no homegrown cryptography. Before authorization accept only bounded handshake/control; audio is forbidden. On first pair, user confirms the same peer on both screens, and verify OS pairing security or an independently authenticated onboarding mechanism before persisting trust. If secure peer binding cannot be proven, block release and document threat model rather than weaken it.

## Framing

All integers unsigned big-endian except explicitly signed fields. Header is exactly 32 bytes; no native struct layout, padding or alignment. Stream begins with frame header (no delimiter). Read exact header then bounded payload; fragmentation and coalescing are normal.

| Offset | Size | Field |
|---:|---:|---|
| 0 | 4 | ASCII WVLK |
| 4 | 1 | major = 1 |
| 5 | 1 | minor = 0 |
| 6 | 1 | message type |
| 7 | 1 | flags (zero v1.0) |
| 8 | 4 | payload length bytes |
| 12 | 4 | stream ID (0 control, 1 speaker, 2 reserved mic) |
| 16 | 4 | sequence |
| 20 | 8 | media timestamp or 0 for control |
| 28 | 4 | reserved zero |

Max payload 4096 bytes for control and 1275 bytes for single Opus packet; max frame 4128 bytes. Validate before allocation; zero-length only where defined. Reject unknown major, nonzero reserved/flags, bad magic, invalid length or state; close, no resynchronization scanning. Minor negotiation selects highest common explicitly supported minor (v1.0 only initially); header minor stays negotiated after HELLO. Unknown types fatal in v1.0. Control payload UTF-8 JSON object (binary audio and fixed header); strict schema, reject duplicate keys, invalid UTF-8, non-finite values, excessive nesting >8, unexpected fields in v1.0, integer out of range. Never evaluate strings. Control sequence starts at 0 per direction per socket, increments modulo 2^32; audio per stream starts at 0 per START, increments modulo 2^32 including deliberate skips. Implement half-range modular comparisons; reconnect resets all. Audio timestamp = first PCM sample index per channel since stream epoch, at 48 kHz, monotonic; increments 480/960 for 10/20 ms. Skipped frames advance timestamp and seq. Do not compare peer monotonic clocks directly.

## Message registry

| Hex | Type | Direction / payload |
|---|---|---|
| 01 | HELLO | both: role ("host"/"phone"), versions array ["1.0"], capabilities array ["speaker.opus"], nonce (32 hex chars, random per session), name (<=64 UTF-8 bytes, display only) |
| 02 | AUTH_STATUS | both: status ("pending"/"approved"/"denied"), reason (optional bounded enum) |
| 03 | SELECT | host: stream=1, codec="opus", rate=48000, channels=2, bitrate integer, frame_ms=10 or 20, buffer_ms integer |
| 04 | SELECT_ACK | phone: accepted boolean, reason optional, accepted config identical to SELECT if accepted |
| 05 | START | host: stream=1, epoch positive u32, seq0=0, ts0=0 |
| 06 | START_ACK | phone: stream, epoch, accepted boolean, optional reason |
| 07 | AUDIO | host->phone: single raw Opus packet; stream=1, seq and sample timestamp in header |
| 08 | STOP | host: stream, epoch, reason enum |
| 09 | STOP_ACK | phone: stream, epoch |
| 0A | PING | either: token u32 |
| 0B | PONG | echo token |
| 0C | STATS | phone: epoch, buffered_ms, underruns, dropped_frames, last_seq (nullable until received), rendered_samples, muted, focus_state, route (bounded enum) |
| 0D | SET_BITRATE | host: epoch, bitrate |
| 0E | BITRATE_ACK | phone: epoch, accepted, bitrate |
| 0F | ERROR | either: code enum, fatal boolean, detail optional <=256 UTF-8 bytes; no secrets |
| 10 | CLOSE | either: reason enum; then close |
| 11 | RESERVED | no v1.0 use |

JSON integers must be representable exactly in both Kotlin/Rust; rendered_samples capped at 2^53-1 per epoch. Control frames use stream 0, timestamp 0. All control messages are ordered. Each side sends HELLO within 3 s of connection; verify link security and local authorization before sending approved. Both sides approved before SELECT; nonce is for session correlation, not authentication. Pending approval expires at 60 s; reject attempts outside explicit onboarding window unless already authorized. SELECT/ACK, START/ACK and STOP/ACK deadlines 3 s each. START allowed only after accepted SELECT; no audio before START_ACK. Epoch strictly increases within connection; on overflow reopen socket. Audio belongs to most recent acknowledged START; STOP flushes both codec and playout, then ACK. Writer must serialize STOP after prior bytes; receiver drops buffered audio, invalidates async work and ACKs only when previous epoch cannot play. New START only after STOP_ACK; if timeout reconnect. Frame-duration/profile changes requiring renegotiation use STOP -> SELECT -> START. SET_BITRATE acknowledged before change; reject invalid range (32–256 kbps), no sample format change. Phone never emits AUDIO v1.0; microphone capability and stream 2 reserved.

## Session lifecycle

Disconnected -> Listening/Scanning -> OS Pairing -> Connecting -> HELLO -> Authorizing -> Negotiating -> Ready -> Streaming. Idle Ready is permitted without media. Any fatal failure -> Closing -> Disconnected or RetryWait. Focus/route loss -> Suspended (phone reports focus state; host stops sends or drops until fresh START). User stop cancels retries; forget revokes trust; unauthorized peer denied then close. Radio recovery uses new socket/new epoch. Ignore old asynchronous events via local generation ID. Single owner per state machine; no blocking UI thread.

Keepalive PING every 2 s while connected (can suppress if control traffic recent); peer missing valid traffic/PONG for 6 s or no write progress for 500 ms triggers bounded teardown/retry. Initial retry 0.5, 1, 2, 4, 8 s then cap 15 s with jitter; reset after 30 s stable. Retry only while both user policy and listening session permit; default terminal route fallback after 10 s without usable stream, reconnect may reclaim only with existing user policy and no conflicting manual route choice. Explicit disconnect ends immediately, no retry.

## Audio buffering and congestion

Host captures PCM into bounded ring, converts to 48k stereo, encodes exact frame sample count, then queues encoded packets. Drop oldest not-yet-written audio when age >100 ms, advance sequence and timestamp. Never drop bytes from partially written frames; if stalled, disconnect/restart. Control messages may take priority only between frames. Phone prebuffers negotiated target, then decodes/playout in order, measures queue age relative to local anchor/sample timeline. For forward gaps use Opus PLC/silence for bounded gap (max 60 ms); for larger gaps discard old buffered audio and re-anchor or request stream reset. Reject duplicates/backwards timestamps; discontinuity thresholds tested. Hard receiver buffer 250 ms, normal <=200 ms. Never play stale audio after epoch switch. Use bounded drift correction (initial ±500 ppm, tune with measured data) to maintain target; report resyncs. On focus loss, flush and suspend, not accumulate. On idle, use explicit STOP/START or send low-cost silence according to negotiated policy; keepalive remains independent.

Stats every 1 s while streaming; counters per epoch, aggregate locally. RTT = local PING/PONG elapsed, not one-way latency; estimated delay label identifies components and uncertainty. No timestamps interpreted as synchronized wall time. Distinguish sender dropped frames, receiver late drops, decoder errors, PipeWire xruns, AudioTrack underruns and resyncs. Stats must not include raw audio.

## Validation and evolution

Generate golden bytes for all messages including a real Opus fixture, exact offsets and network endian; Rust and Kotlin independently decode/encode. Test split at each header byte, arbitrary chunks, multiple frames, maximum size, overlong length, JSON duplicate keys, invalid UTF-8, unknown versions/types, malicious state transitions, seq wrap, clock drift, stale epoch, stop/restart, denied auth and retry races. Fuzz parser and state machine; enforce memory/time budgets. End-to-end simulator uses same parser and codec as production. Phase 2 adds a negotiated capability and mic message/state definitions in a new minor or major as compatibility demands; do not advertise until implemented and approved. A Phase 1 peer remains speaker-only even when connected to Phase 2 software.
