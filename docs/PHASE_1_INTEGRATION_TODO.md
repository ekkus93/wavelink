# WaveLink Agent 3 — Phase 1 integration TODO

Use Ralph Bridge exclusively, exact-head CAS on ralph/wavelink-integration only. Original IDs map to integration deliverables below; platform owners retain their tasks. All checkboxes require evidence, no physical claims.

- [x] I00.1 Verify repository/branches and create assigned branch at 4e5d598a7dbf233ff8776a23506822678e6e6726 (P00.1); Ralph Bridge creation receipt 07a14dc450854ccd890ccc0889ff607c.
- [x] I00.2 Establish owned infrastructure, coordination and hardware TODO; verify committed paths (P00.1/P00.5). Verified atomic commit 3fe2443e73816132c9c7eef1f52005a8bafaf1a0, all seven blob receipts matched.
- [ ] I01.1 Freeze protocol schema, enum values and all-message golden frames with agents (P02.1).
- [ ] I01.2 Negative corpus, incremental bounded parser, malformed UTF-8/JSON, modular sequence, resource and fuzz checks (P02.2/P02.5).
- [ ] I01.3 Reference session/authorization, epoch, control deadlines, keepalive, retry/cancel tests (P02.3/P03.4/P03.5).
- [ ] I02.1 Deterministic duplex simulator: short reads/writes, fragmentation, coalescing, throttling, stalls/disconnect, fake clock, benchmark (P01.3/P02.4).
- [ ] I02.2 Real Opus corpus, stereo PCM boundaries, correlation/duration/RMS, jitter/PLC/drift/queue limits, epoch isolation (P01.4/P04.1/P04.3/P05.1/P05.3/P10.1–4).
- [ ] I03.1 Canonical tokens, complete M3 roles and generators, contrast audit (P07.1).
- [ ] I03.2 Original logo and font/icon license/asset integration (P07.2/P07.3).
- [ ] I03.3 Screenshot regression and accessibility harness, reviewed baselines (P07.4/P07.5/P08.6/P09.6).
- [ ] I04.1 Pinned least-privilege CI, exact-head tests and artifact manifests (P00.2–4/P10.5).
- [ ] I04.2 Multi-revision candidate CI, platform adapters, isolated PipeWire and emulator actual implementations (P04.2/P10.1–5).
- [ ] I04.3 Package smoke, dependency/license auditing, SBOM, signing/permission/naming gates (P10.6/P11.1–5).
- [ ] I05.1 R01–R12 software acceptance and readiness report; owner-approved merge plan (P11.5).
- [ ] I05.2 Track physical validation separately (P01.H1/H2/P12.1–9); see PHASE_1_HARDWARE_TODO.md.

Initial assets: positive framing corpus (partial registry; unresolved enums and SELECT_ACK), one real Opus packet, design token baseline. No CI evidence yet; partial tasks remain open. See PHASE_1_COORDINATION.md for contract questions.

## Evidence

Reference CI 619b435b18fbec6d64e1f537d3857e053e2f4635: https://github.com/ekkus93/wavelink/actions/runs/46196085488 succeeded. Partial I01.1/I01.2/I02.1/I02.2/I03.1/I04.1 evidence: 15 independent vectors, header split tests, malformed JSON/headers, bounded seeded stream transport and mutation smoke, actual Opus decode, baseline contrast pairs, generated token artifact. Full schema, fuzz, session state, longer audio, complete M3 mapping and reproducibility remain open. Exact revision candidate framing harness added; results not yet observed.

Candidate framing partial I01.1/I04.2: exact integration 3dab5a116bb6cd8a22185ce0fd20229e5ea10ac9, Android 477957425304de8a3df5502482b720e62c59d29c, Linux 55369814ab7901d850838667ac4399dee0dc75db, https://github.com/ekkus93/wavelink/actions/runs/46196261840 success. Both actual platform framing sources passed 15 vectors. No full semantic or audio interop claim. Wire bitrate disagreement and enum shapes block full freeze; proposal in docs/integration/PROTOCOL_FREEZE_PROPOSAL.md. Continue independent tests; wait for agent contract agreement before final schema freeze.

Reference audio partial I02.2: b30fa6c604db70d8c5d1b66cb4ee07214560439b, run https://github.com/ekkus93/wavelink/actions/runs/46196487025 success (14 reference tests plus pinned actual platform framing). Two-second Balanced/Low-latency synthetic stereo reference runs passed duration, correlation, RMS and ordered fragmentation; see docs/validation/REFERENCE_AUDIO_2026-11-28.md. Actual platform codec/PCM, drift, epoch isolation and E2E remain open.

Reference playout/congestion partial I01.3/I02.1/I02.2: 67fcb512a5779294420a696e7ef34db4ed312a0a (22 reference tests, https://github.com/ekkus93/wavelink/actions/runs/46197015131) and d48f1f59c206e17aaa589bd843e57074551cfad4 (27 reference tests, https://github.com/ekkus93/wavelink/actions/runs/46197108759) passed. See docs/validation/REFERENCE_PLAYOUT_2026-11-28.md for six virtual hours of clock extremes, bounded queues, local stale epoch rejection and stall/order/cancel tests. Real resampling, PCM PLC, CPU/RSS, full handshake/timeouts, platform adapters and hardware remain open. Updated candidate pins, not yet verified at this commit.
