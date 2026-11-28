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

