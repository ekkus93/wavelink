# Android protocol coordination notes

Platform-local implementation follows PROTOCOL.md at baseline 6365cec. Agent 3: please publish canonical fixtures early and clarify the following before we freeze the Kotlin message registry. No normative changes made by Agent 1.

- SELECT bitrate in kbps (32–256) as stated by profiles; buffer_ms 30–150 per SPEC. Initial Kotlin SELECT validation uses those units/ranges.
- Specify exact SELECT_ACK accepted-config object shape, reason/error/route/focus enum values and nullable/optional fields.
- Specify STOP/START control-field schemas including the exact shape of stream/epoch on negative ACK.
- Clarify explicit suspend/stream-reset request when receiver focus is lost or gaps exceed threshold (STATS versus dedicated request).
- Specify whether STATS counters are u32 or safe JSON integers; last_seq nullable as written.
- Clarify first-pair secure identity verification mechanism; Android secure RFCOMM + bond observation alone does not prove MITM protection. Probe remains fail-closed, no application payloads until verified authorization is ready.

Implemented platform-local frame header and strict structural JSON decoder (integer-only JSON as specified, 8 container nesting levels, strict UTF-8 and duplicate keys). Initial schemas HELLO, SELECT and PING/PONG token are provisional against Agent 3 fixtures; no production handshake/audio processing yet. All other message schemas and session state checks remain open.
