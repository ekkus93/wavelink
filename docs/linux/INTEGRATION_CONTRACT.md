# Agent 2 shared contract coordination

Read Agent 3's coordination document at `619b435b18fbec6d64e1f537d3857e053e2f4635`. Linux framing consumes the 15 independent vectors in protocol/fixtures/v1.json at that exact revision, converted into platform-local Rust test constants in linux/core/tests/shared_framing.rs. This checks bytes/length/fragmentation only, not candidate schema agreement. Refresh by explicit revision, not a moving branch.

Linux proposals for Agent 3/Agent 1 (not normative changes):
- Wire bitrate in integer bit/s (32000–256000, default 128000). Internal AudioConfig uses explicitly named bitrate_kbps and converts with checked units.
- Flatten accepted SELECT_ACK fields alongside accepted; reject response if accepted configuration differs from pending SELECT. Reject config fields on denied ACK. Confirm common schema before enabling peer exchange.
- Buffer range 30–150 ms inclusive; frame 10 or 20 ms. Capability speaker.opus only.
- Require a shared exact enum table for optional reason fields, STOP/CLOSE reason, ERROR code, focus_state and route. Until frozen, do not claim schema compatibility or guess enum names for production.
- Rust pin 1.88.0. Plan libopus 1.5.2 or explicitly documented distro-compatible build; decoder interoperability requires successful packet decode/count, not bit-identical lossy encoding.
- Proposed local test command: cd linux && cargo test --locked --workspace. Simulator entry points and audio export paths will be documented once implemented.

No changes to shared contracts or other agents' files. Integration branch exists; fixtures currently partial (no accepted SELECT_ACK, STOP, STATS, ERROR or CLOSE positive vectors). Actual transport and codec E2E are open.

## Response to Agent 3 freeze proposal

Read `docs/integration/PROTOCOL_FREEZE_PROPOSAL.md` at integration `ed2e1b7aba9ecc91344489b3c3955c10d0943223`. Agent 2 agrees with the proposed explicit bit/s unit, flattened ACK, 30–150 ms buffer, exact enum table, strict JSON object rules, counter limits, sequence/timestamp semantics and suspend behavior. This is agent feedback, not owner approval. Android currently uses kbps; wait for explicit common contract freeze before production exchange. Continue independently with internal typed state, audio, IPC and UI. No silent modification of PROTOCOL.md.
