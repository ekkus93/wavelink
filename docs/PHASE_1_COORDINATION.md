# WaveLink Phase 1 integration coordination

Initial verified snapshot: 2026-11-28, via Ralph Bridge.

| Ref | Verified SHA | Ownership |
|---|---|---|
| master | 4e5d598a7dbf233ff8776a23506822678e6e6726 | owner; prompt archive |
| ralph/wavelink-android | 4e5d598a7dbf233ff8776a23506822678e6e6726 | Agent 1, Android and platform CI |
| ralph/wavelink-linux | 4e5d598a7dbf233ff8776a23506822678e6e6726 | Agent 2, Linux and platform CI |
| ralph/wavelink-integration | 4e5d598a7dbf233ff8776a23506822678e6e6726 | Agent 3, created from verified master |

Original specification baseline: 6365cecb6ab952a3335c5fca2a29d75e8027c138. All seven specifications reviewed. The integration branch changes no normative documents or platform files. Subsequent commits supersede this initial branch snapshot; pin the exact commit containing fixtures rather than a moving branch name.

## Early shared contract

- protocol/fixtures/v1.json: independent positive framing examples; not session transcript. JSON field order is not required on wire. Fixture nonces are not credentials.
- protocol/fixtures/audio-v1.json: actual libopus 1.5.2 packet generated from stereo deterministic PCM, 960 samples/channel.
- design/tokens.json: baseline palette/typography/spacing/motion transcribed from DESIGN_SYSTEM; not yet complete contrast audit.
- Platform agents should read these at the exact integration commit and implement separate production parsers with common corpus tests. Production simulator transport must use the platform codec/state machine.

## Contract questions requiring coordination

1. SELECT_ACK accepted config: nested config object or flattened SELECT fields? Proposed flattened fields alongside accepted, but do not freeze before agent agreement.
2. bitrate unit: propose integer bits/sec (128000 default, 32000–256000); PROTOCOL names bitrate without explicit wire unit. Candidate fixtures labeled accordingly.
3. AUTH_STATUS/START_ACK/STOP/ERROR/CLOSE reason/code enums, STATS focus_state and route enum membership, and STATS counter ranges are not exhaustively specified. Agents must coordinate exact allowed values, not invent incompatible enum sets.
4. SELECT buffer range: propose 30–150 ms from SPEC custom profile, confirm for all modes. Unknown minor rejected for v1.0; future negotiation changes need approval.
5. Need public test-only transport entry points, exact platform commands and fixture export paths from both agents; no production TCP listener.
6. Confirm Linux/Android toolchain and Opus versions before package matrix; fixture packet is decoder interoperability input, not deterministic encoder byte requirement.

## Integration gates

No platform implementation or CI observed at initial snapshot. Hardware H02/H04 are early feasibility gates, H01–H17 remain unexecuted. No Phase 2. No merge or release without owner approval. Proposed merge order: shared integration contracts first, then Android/Linux in whichever order dependency/CI evidence supports, then combined exact-merge validation. Temporary CI workspaces must record all three exact revisions; do not write to other agents' branches.


## First integration checkpoint — 2026-11-28

- Fixture/token initial publication: 3fe2443e73816132c9c7eef1f52005a8bafaf1a0.
- Reference implementation: 54d54eda31c7b6723f824add68745ead7548ab23.
- Reference CI exact head 619b435b18fbec6d64e1f537d3857e053e2f4635, run https://github.com/ekkus93/wavelink/actions/runs/46196085488: success, including framing/short IO, actual libopus decode, token generation and baseline role contrast. This is not evidence for a later SHA.
- Read-only platform inspection: Android 477957425304de8a3df5502482b720e62c59d29c has FrameCodec.kt; Linux 55369814ab7901d850838667ac4399dee0dc75db has framing.rs and decoder.rs. Both match v1.0 framing layout on inspection; neither has full JSON/session schema at these revisions.
- Candidate framing harness uses actual platform source files with pinned three-revision checkout, no changes to either platform branch. It intentionally verifies only framing, not full build, security, codec, transport integration or radio. Kotlin compiler from runner is recorded, not yet pinned to platform Gradle Kotlin version. Candidate results pending.

## Candidate framing result and contract conflict

Run https://github.com/ekkus93/wavelink/actions/runs/46196261840 succeeded for integration 3dab5a116bb6cd8a22185ce0fd20229e5ea10ac9, Android 477957425304de8a3df5502482b720e62c59d29c, Linux 55369814ab7901d850838667ac4399dee0dc75db. Rust 1.88.0 passed 15 frames at all byte split points; Kotlin compiler 2.4.21/JRE 17 passed 15 frames with max read sizes 1–32. Candidate evidence artifact 15284175611 and reference artifact 15284310097. This is exact-revision framing coverage, not complete semantic or audio interoperability.

Latest observed Android a7f24e071d1bea2ab58a30f54705f84d7f7ba0d6 and Linux 9f1ebe9b23638cb8dfc497b65aa19779da58e365 are newer and not covered by that run. Android currently uses wire kbps; Linux and initial integration fixture propose bits/sec. This blocks semantic freeze. See docs/integration/PROTOCOL_FREEZE_PROPOSAL.md for concrete proposed resolution and enum table; owner relay/approval needed. No normative spec changes, no changes to other branches.

## Reference audio checkpoint

b30fa6c604db70d8c5d1b66cb4ee07214560439b, run https://github.com/ekkus93/wavelink/actions/runs/46196487025: success. 14 reference tests and the same pinned platform framing checks passed. Actual reference Opus encode/decode across both profiles preserved stereo duration and channel integrity; evidence in docs/validation/REFERENCE_AUDIO_2026-11-28.md. Latest read-only observations: Android c3b916ca5050c95be1233ca618e55b13aed2ef73 consumed fixtures/design tokens; Linux 932fb5a7aeccf147e0ee206c8fb9f52c59963eec added native Opus wrapper. These newer platform revisions not yet validated in candidate job. Contract proposal still requires agent confirmation and hardware feasibility remains open.

## Independent regression checkpoint

Verified d48f1f59c206e17aaa589bd843e57074551cfad4, https://github.com/ekkus93/wavelink/actions/runs/46197108759 success; 27 reference tests, same previously pinned platform framing. Six virtual hours of clock drift, min/max 57.417–62.604 ms across +/-500 ppm around 60 ms target, bounded congestion and local stale epoch tests; see docs/validation/REFERENCE_PLAYOUT_2026-11-28.md. No production or physical validation implied.

Android 711b79b983f5263a11f3693facaf8c031ab46865 coordination notes confirm provisional bits/sec (128000 default), replacing earlier kbps implementation; Linux ee0fb3ce6df479c774cdf38f1c00fada88a1b4ae coordination notes explicitly agree with full freeze proposal. Remaining enum/ACK decisions await Android confirmation and owner approval, then normative contract freeze. Refreshed candidate framing pins Android 711b79b983f5263a11f3693facaf8c031ab46865, Linux 1f9c8d1a75efb395a088ee66a95b96cf1d009bdd; pending CI for these newer revisions. No other agent branch modified.

## Core-code integration checkpoint and Claude handoff

Owner direction: prioritize substantive code, with Claude Code to finish physical/platform work. See docs/integration/CLAUDE_CODE_HANDOFF.md for exact evidence, known discrepancies, production wiring steps and hardware gates.

Actual host state+Opus / phone dispatcher passed at 4d00ea4f68fb3ff890982fe57a4f63b69c0c0c59 (run https://github.com/ekkus93/wavelink/actions/runs/46198439965), 22 exact packets, two intended gaps and epochs. Actual Rust schema and Kotlin receiver negative tests passed at 7c857e45d6925a7c7af68a05b9d089ad026997a8 (https://github.com/ekkus93/wavelink/actions/runs/46198716910). Reference suite 51 tests at ac4bf52a806894e12952df925f00f2d28a94c88a (https://github.com/ekkus93/wavelink/actions/runs/46199041933).
New actual worker candidate at 55a3501b9df0f4ff393289719a830f1a2ac4ce0e uses Android b52c368ad64dc40d0ad6f010744fb677ac92b564 and Linux ac17eec3bde34fba46f1489ba3d6d9a9759b9cdc; run https://github.com/ekkus93/wavelink/actions/runs/46199276946 success (all three jobs; engine artifact 15285236701). Actual Linux Engine delivered 24 native Opus packets to Android PhoneConnection/StdioReceiver via private Unix stream; receiver observed two 12-packet epochs (synthetic 11520/5760 samples), acknowledged STOP and expected EOF cleanup. Synthetic approval and packet-counting receiver; no production radio or decoded Android PCM proof. Do not conflate with older candidate-framing pins. Both agents continue independently.
Candidate semantic freeze remains subject to owner approval; actual components agree on tested positive subset. Secure pairing and all physical gates remain open. No merge to master or write to platform branches.

## Latest cross-platform private-graph checkpoint

Integration 8d714cc8f6064b3d44236dd2fc5976a285d256d6, CI https://github.com/ekkus93/wavelink/actions/runs/46200513840: all three jobs passed. Engine/graph pins: Android bf00a27a9798dd3b6892ea441548060feb1bf964, Linux 477229234d98c43f0460126f014945f916a751d2. Older framing pins remain separate. Actual Linux PipeWire LiveSession, PCM ring, native Opus encoder, Engine and actual Android PhoneConnection/StdioReceiver ran over private UnixStream pair in a private PipeWire/WirePlumber graph. Injected 440 Hz left / 660 Hz right synthetic stereo. Captured 16 wire packets, 16 signal-bearing frames. Independent native Opus tap decode found left correct/wrong tone power ratio 207.63 and right correct/wrong ratio 207.59. Android receiver accounted for all packets; STOP acknowledged, sink retired, expected EOF cleanup. These are test signal power ratios, not acoustic measurements, and receiver does not decode PCM in this test. No physical Bluetooth or Android AudioTrack proof. All H01–H17 remain open.

New sources: tests/cross_language/graph_host.rs and private_graph.sh; workflow candidate-engine runs both actual worker and private graph tests. Reproduce in a private dbus-run-session per CI. Do not run the synthetic graph against a normal desktop session.

Latest observed Linux platform CI 46199588902 at 477229234d98c43f0460126f014945f916a751d2 passed, including development DEB build (not full desktop release package). Linux daemon still does not own LiveSession; see docs/linux/CLAUDE_CODE_HANDOFF.md on Linux branch. Android branch handoff docs/android/CLAUDE_CODE_HANDOFF.md documents the debug bench listener and Agent 1 agreement with provisional full contract. Android application CI 46200345438 at bf00a27a9798dd3b6892ea441548060feb1bf964 failed min API 31 lint due to InputStream.readNBytes (API 33); inspected newer Android e904da7d951ee6acc699a59bd9aa74ce7a9618ff and verified code replaces it with bounded reads. Newer exact CI not yet established here. This is separate from the green pure protocol/worker integration. Refresh both platform heads and evidence before deployment. All three agents now provisionally agree on proposed contract; owner-approved normative freeze and security policy remain required. No merge or cross-branch modification by Agent 3.
