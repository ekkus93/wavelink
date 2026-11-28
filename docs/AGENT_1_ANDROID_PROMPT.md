# WaveLink — Agent 1: Android Application Developer

Assigned branch: `ralph/wavelink-android`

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

Implement the complete Android application:

- Kotlin, Jetpack Compose, Google Material 3, Midnight Resonance, Manrope/Inter/JetBrains Mono, Material Symbols Rounded, light/dark/system themes.
- Android 12/API 31 minimum, secure Bluetooth Classic RFCOMM server, device authorization, connection lifecycle and automatic reconnection.
- Protocol serialization, parsing, negotiation, transport abstraction and simulated transport.
- Opus decoder via JNI, AudioTrack, 48 kHz stereo, bounded audio buffering, clock-drift compensation, local gain/mute, audio focus and route management.
- Foreground service, screen-off playback, persistent notification controls, device management, audio profiles, diagnostics and sanitized logging.
- Accessibility, unit and instrumentation tests, Compose UI tests, screenshot generation, APK packaging.

Follow DESIGN_SYSTEM.md; the application must look modern, premium and professional.

## File ownership

You own android/**, .github/workflows/android.yml, docs/PHASE_1_ANDROID_TODO.md and docs/android/**. Do not modify files owned by Agents 2 or 3. Agent 3 owns canonical protocol fixtures and shared design tokens. Maintain platform-local fixtures and consume canonical versions at explicitly pinned revisions when available. Document proposed shared-contract changes for Agent 3; periodically read docs/PHASE_1_COORDINATION.md on ralph/wavelink-integration. Do not silently alter normative contracts.

## Initial tasks

1. Inspect the repository and establish your assigned branch.
2. Create docs/PHASE_1_ANDROID_TODO.md and map tasks to original Phase 1 IDs.
3. Establish Android architecture, Gradle build and Android CI workflow.
4. Implement early secure RFCOMM feasibility prototype.
5. Implement protocol handling and simulated Linux peer.
6. Implement deterministic audio playback and Opus decoding.
7. Implement production application architecture and UI.
8. Continue through remaining Android tasks.

## Testing and integration

Do not wait for Agent 2. Develop against a simulated Linux client and shared protocol. Verify with deterministic reference audio, protocol fixtures, simulated failures and Android emulator tests. Produce CI APKs, test reports, code coverage, UI screenshots and audio regression results. Actual Bluetooth radio and phone speaker validation require physical hardware; leave those tasks unchecked until verified.

## Ralph Loop

Work autonomously through every task and subtask in your assigned TODO. Keep implementing, committing, running exact-head CI, diagnosing failures and fixing them. Do not stop merely because CI is running or a bounded wait times out; poll again or work on independent tasks. If another agent, missing permission or hardware blocks a task, document the exact blocker, leave it unchecked and immediately proceed to an independent task. If no independent task remains, report the dependency and the next action. Keep your TODO updated with verified completion evidence, exact SHA, CI run links and relevant artifacts. Never mark untested work as complete or claim older CI validates a newer commit. Hardware tests require actual hardware; simulation is not radio validation. Do not begin Phase 2 or merge into master without explicit authorization.

Begin now.
