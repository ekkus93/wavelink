# Android CI checkpoint

CI is restricted to the Android-owned workflow and the assigned branch. Initial exact-head passes:
- 477957425304de8a3df5502482b720e62c59d29c: https://github.com/ekkus93/wavelink/actions/runs/46195966717, APK/reports artifact 15284225342.
- 2abf1502d691fe25260720c7305ddbba30373a9c: https://github.com/ekkus93/wavelink/actions/runs/46196105491, foreground secure RFCOMM feasibility probe compiled/linted; radio not tested.
- a7f24e071d1bea2ab58a30f54705f84d7f7ba0d6: https://github.com/ekkus93/wavelink/actions/runs/46196273116, strict JSON and provisional schema tests passed.

Observed failures:
- 846c49e6719cb22c45c66bb2f449be81308a1b8c: missing sdkmanager; provisioning corrected.
- c3b916ca5050c95be1233ca618e55b13aed2ef73: Maven Central HTTP 429 resolving Kotlin dependencies (run 46196450349); no inference of source failure. Workflow adds dependency cache and bounded retries only on explicit HTTP 429. Do not suppress compilation/test failures.
- 3ef0d40b0187c5ddeba116c5d5ec98e63fc0c285 and 52b8e54964f2528def7faeb7fe3bc5fc987b95b8: PhoneSessionTest Kotlin receiver scope chose nullable session config; corrected at a663d9835256c7248cac681dcc6d2bb2a9aa6848. Revalidate the newer head.

CI now attempts Android instrumentation on API 31 x86_64 emulator, including actual native Opus packet decoding. If KVM unavailable, fail with explicit BLOCKED rather than a silent test skip. Artifact manifest is produced after build; emulator status, logs and test results included. No physical radio, phone speaker, screen-off or acoustics coverage claimed. Exact-head CI for current changes must still be confirmed. Separate future tasks: UI instrumentation and screenshots, complete dependency lock/checksum audit, release signing.
