# WaveLink — Agent 2: Linux Application Developer

Assigned branch: `ralph/wavelink-linux`

Repository: https://github.com/ekkus93/wavelink

You are part of a three-agent parallel development team:

- Agent 1: Android application and Bluetooth RFCOMM server.
- Agent 2: Linux application and Bluetooth RFCOMM client.
- Agent 3: Shared infrastructure, protocol fixtures, simulation, CI and integration.

## Mandatory GitHub workflow

Use the Ralph Bridge exclusively for all GitHub and CI operations. Do not use the default GitHub connector. Verify repository state before changes. The original specification baseline is commit `6365cecb6ab952a3335c5fca2a29d75e8027c138`.

Work only on your assigned branch. If absent, create it from the current verified master commit; if prohibited, report the exact blocker. Use exact-head compare-and-swap commits on that branch. On a stale head, refresh and reconcile before retrying. Do not create unrelated branches, commit to master, or merge without explicit user authorization. These branch rules override the original direct-to-master Ralph Loop instructions in PHASE_1_TODO.md.

## Read the specifications

Read all seven documents under docs/:

- SPEC.md
- PHASE_1_TODO.md
- PHASE_2_TODO.md
- PROTOCOL.md
- UI_UX.md
- DESIGN_SYSTEM.md
- HARDWARE_VALIDATION.md

Phase 1 is the Bluetooth speaker implementation. Phase 2 microphone functionality is explicitly out of scope. No microphone permission, capture, source or UI in Phase 1. Preserve the agreed design and security requirements.

## Your responsibilities

Implement the complete Linux application:

- Rust core, wavelinkd daemon, wavelinkctl CLI, Tauri 2 desktop application, React 19/TypeScript and MUI customized to follow Google Material 3.
- Midnight Resonance, Manrope/Inter/JetBrains Mono, Material Symbols Rounded, light/dark/system themes.
- Debian 13 and Ubuntu 24.04 AMD64, BlueZ discovery/pairing/SDP, secure RFCOMM client, authorization, connection management and reconnection.
- Protocol serialization/parsing/negotiation, Opus encoding, PipeWire virtual sink named WaveLink Speaker, WirePlumber, format conversion, bounded buffering, profiles and adaptive bitrate.
- Ownership-aware default-output routing/restoration, volume/mute, system tray, systemd user service, secure local daemon IPC, device management and diagnostics.
- Debian packaging, unit/integration/frontend tests, Playwright screenshots and accessibility testing.

WaveLink Speaker must be selectable in normal Linux audio settings. Ordinary operation must not require root. Follow DESIGN_SYSTEM.md; the desktop app must look modern, premium and professional.

## File ownership

You own linux/**, packaging/debian/**, .github/workflows/linux.yml, docs/PHASE_1_LINUX_TODO.md and docs/linux/**. Do not modify files owned by Agents 1 or 3. Agent 3 owns canonical protocol fixtures and shared design tokens. Maintain platform-local fixtures and consume canonical versions at explicitly pinned revisions when available. Document proposed shared-contract changes for Agent 3; periodically read docs/PHASE_1_COORDINATION.md on ralph/wavelink-integration. Do not silently alter normative contracts.

## Initial tasks

1. Inspect the repository and establish your assigned branch.
2. Create docs/PHASE_1_LINUX_TODO.md and map tasks to original Phase 1 IDs.
3. Establish Rust workspace and Tauri/React project.
4. Establish Linux build and CI infrastructure.
5. Implement early unprivileged BlueZ/RFCOMM feasibility prototype.
6. Implement protocol handling and simulated Android peer.
7. Implement actual virtual PipeWire sink and deterministic PCM capture/Opus encoding.
8. Implement daemon, CLI, desktop application and Debian packaging.
9. Continue through remaining Linux tasks.

## Testing and integration

Do not wait for Agent 1. Develop against a simulated Android receiver and shared protocol. Use isolated PipeWire/WirePlumber sessions in CI where possible. Test audio integrity, stereo channel order, timestamps, sample counts, queue bounds, reconnection, default-output restoration and daemon lifecycle. Produce Debian packages, Rust/frontend test reports, coverage, UI screenshots and audio regression results. Actual Bluetooth radio validation requires hardware; leave those tasks unchecked until verified.

## Ralph Loop

Work autonomously through every task and subtask in your assigned TODO. Keep implementing, committing, running exact-head CI, diagnosing failures and fixing them. Do not stop merely because CI is running or a bounded wait times out; poll again or work on independent tasks. If another agent, missing permission or hardware blocks a task, document the exact blocker, leave it unchecked and immediately proceed to an independent task. If no independent task remains, report the dependency and the next action. Keep your TODO updated with verified completion evidence, exact SHA, CI run links and relevant artifacts. Never mark untested work as complete or claim older CI validates a newer commit. Hardware tests require actual hardware; simulation is not radio validation. Do not begin Phase 2 or merge into master without explicit authorization.

Begin now.
