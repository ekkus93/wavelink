# Linux secure RFCOMM feasibility spike

Status: source prototype, hardware NOT RUN. The production transport API is not selected yet.

Candidate A: direct Linux AF_BLUETOOTH RFCOMM socket, BlueZ ObjectManager D-Bus for powered adapter and paired/bonded identity, libbluetooth SDP service search for the normative WaveLink UUID. Request BT_SECURITY_HIGH before connecting; reject failures and recheck bond after connect. Close immediately without sending protocol data. The kernel-reported security level/key size and platform pairing evidence must be reviewed on hardware; a successful socket is not proof of authenticated onboarding. Older BlueZ without Bonded property currently fails closed, not a reason to weaken verification.

Candidate B: BlueZ ProfileManager1/RegisterProfile client with RequireAuthentication/RequireAuthorization and NewConnection Unix FD handoff. Investigate if direct sockets/SDP are blocked by permissions or BlueZ policy. Do not automatically downgrade link security. Select only after actual evidence from supported distributions.

Build on Debian/Ubuntu: install build-essential, pkg-config, libbluetooth-dev, libglib2.0-dev (administrator installation only). Run make -C linux/spikes/rfcomm check. Self-test validates inputs, not radio. Pair using OS Bluetooth settings, verify numeric comparison on both devices and enable Agent 1's Android listening session. Run as ordinary desktop user:

    linux/spikes/rfcomm/wavelink-rfcomm-probe LOCAL_ADAPTER_MAC PHONE_MAC

Use actual local BR/EDR adapter and phone identity from OS settings. No sudo for probe. Exit codes 2 usage, 3 missing powered adapter/verified bond, 4 missing/ambiguous SDP, 5 secure socket/bond failure. Hard process deadline 20s (SIGALRM). No global settings changed. No application data sent; phone may observe a short connection then EOF. Record OS/BlueZ/kernel, peer pairing confirmation, output/exit code, sanitized controller evidence and exact SHA in hardware report. Do not publish MACs or pairing keys.

Outstanding: real hardware H02, compare alternate path, adapter discovery/pairing UX, secure identity verification, app authorization, cancellation/deadline handling in production Rust, deterministic fake D-Bus/transport tests and throughput benchmark. None is claimed complete by this spike.
