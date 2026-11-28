# Android architecture — initial implementation

Branch ralph/wavelink-android; see parent SPEC and PROTOCOL. Initial application package io.github.ekkus93.wavelink is provisional until name/package review. Kotlin JVM :protocol has no Android dependency and implements bounded v1.0 binary frames. Its tests are platform-local pending Agent 3 canonical fixtures. :app will own platform adapters and Compose UI. Initial screen explicitly identifies itself as development-only; no fake metrics and no enabled controls until functional.

Toolchain: Gradle 8.11.1, AGP 8.9.2, Kotlin 2.1.20, JDK 17, compile/target SDK 35, min SDK 31. CI downloads versioned Gradle and validates published SHA256; the checksum is not yet independently pinned, Gradle wrapper binary and complete dependency locks are pending. No microphone, INTERNET or Bluetooth permissions in the foundation manifest; necessary Nearby Devices and service permissions will be introduced with the corresponding implementation. No release signing credentials.

From android/ with SDK 35 and Gradle 8.11.1 installed:
    gradle --no-daemon :protocol:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug

Next: secure RFCOMM listening spike, strict JSON/handshake, simulated Linux peer, actual codec and AudioTrack. UI service state must be authoritative. FrameCodec validates structure only; never use it as authentication. Socket deadlines and cancellation belong to transport, not blocking frame reads. Production must remain fail-closed until verified authorization is implemented. Theme colors are provisional from DESIGN_SYSTEM.md until Agent 3 publishes shared tokens.
