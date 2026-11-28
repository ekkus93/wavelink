# Android protocol coordination notes

Platform-local implementation follows PROTOCOL.md at baseline 6365cec. Agent 3: please publish canonical fixtures early and clarify the following before we freeze the Kotlin message registry. No normative changes made by Agent 1.

- Agent 3 proposed wire bitrate in bits/sec (32000–256000), while SPEC expresses human-readable profiles in kbps. Android adopts this as the provisional single wire unit (128000 default), not dual-unit parsing. Confirm with Agent 2/3 before freeze. Buffer_ms 30–150 per SPEC.
- Specify exact SELECT_ACK accepted-config object shape, reason/error/route/focus enum values and nullable/optional fields.
- Specify STOP/START control-field schemas including the exact shape of stream/epoch on negative ACK.
- Clarify explicit suspend/stream-reset request when receiver focus is lost or gaps exceed threshold (STATS versus dedicated request).
- Specify whether STATS counters are u32 or safe JSON integers; last_seq nullable as written.
- Clarify first-pair secure identity verification mechanism; Android secure RFCOMM + bond observation alone does not prove MITM protection. Probe remains fail-closed, no application payloads until verified authorization is ready.

Implemented platform-local frame header and strict structural JSON decoder (integer-only JSON as specified, 8 container nesting levels, strict UTF-8 and duplicate keys). Initial schemas HELLO, SELECT and PING/PONG token are provisional against Agent 3 fixtures; no production handshake/audio processing yet. All other message schemas and session state checks remain open.

Integration revision 3dab5a116bb6cd8a22185ce0fd20229e5ea10ac9: imported all 15 framing vectors into a platform-local TSV resource preserving exact wire bytes; original protocol/fixtures/v1.json blob 4278f4464ca682a2b5a74f909a8a6cfe8106f05d. Tests decode/re-encode actual framing and check implemented control schemas. Local theme derived from design/tokens.json blob 5c42cd344ca4105fa92f8d9119c7dd974d407213 at same revision; fonts and full token audit pending. Do not treat candidate wire schema as finalized.
