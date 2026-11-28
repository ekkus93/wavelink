# Phase 1 hardware validation tracker

All tests NOT RUN; no physical access in Agent 3 session. Follow HARDWARE_VALIDATION.md verbatim for procedures and acceptance. Record exact Android/Linux/integration SHA, package hashes, device/controller/OS/versions, sanitized evidence and outcome. No simulator result substitutes.

- [ ] H01 Fresh install, upgrade and uninstall — NOT RUN
- [ ] H02 Authenticated/encrypted RFCOMM, bond-bound approval (early release gate) — NOT RUN
- [ ] H03 Deny/revoke/unauthorized/busy — NOT RUN
- [ ] H04 15-minute radio throughput, RTT and profile spike (early gate) — NOT RUN
- [ ] H05 Real playback and stereo/channel/volume — NOT RUN
- [ ] H06 Default route ownership/restoration — NOT RUN
- [ ] H07 Calibrated latency, >=30 pulses/profile — NOT RUN
- [ ] H08 8-hour physical soak — NOT RUN
- [ ] H09 Screen-off and notification — NOT RUN
- [ ] H10 >=10 reconnect trials — NOT RUN
- [ ] H11 Sleep, crashes and service restarts — NOT RUN
- [ ] H12 Call/focus and routing — NOT RUN
- [ ] H13 RF load/adaptive profiles — NOT RUN
- [ ] H14 Energy/thermal baseline — NOT RUN
- [ ] H15 Accessibility and UI — NOT RUN
- [ ] H16 Bluetooth-only offline — NOT RUN
- [ ] H17 Upgrade/reboot/state migration — NOT RUN

- [ ] Owner review and explicit release approval; list exceptions in writing. Phase 2 separately authorized.

Next action: when debug APK and Linux package/benchmark exist, provide exact revisions and checksums to owner and perform H02/H04 first on actual Beelink/Galaxy A54 or verified equivalent. Use synthetic test audio and redact addresses/names.
