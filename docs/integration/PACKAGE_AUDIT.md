# Offline package audit

When real packages exist, from repository root:

    python3 tests/packaging/audit.py --apk path/to/app.apk --android-sha FULL_ANDROID_SHA --deb path/to/wavelink.deb --linux-sha FULL_LINUX_SHA --output evidence/package-audit.json

Requires Android SDK aapt2 and apksigner (set AAPT2/APKSIGNER or explicit CLI paths), dpkg-deb, Python standard library. The script does not install packages or execute package code. It rejects Phase 1 microphone/capture permissions, missing declared native ABIs, bad APK signature, wrong DEB architecture, missing CLI/daemon/user service/launcher/icon and setuid/setgid files. Artifact SHA-256 is calculated locally. The source revisions are caller-supplied; corroborate with exact CI artifact manifests. The current expected Linux binary names match Cargo packages wavelinkd and wavelinkctl.

This is an early package gate, not a complete security audit: verify APK manifest components/foreground service flags, signing identity, package contents/SBOM/licenses, DEB maintainer scripts, dependency resolution, clean user-session install/upgrade/remove and actual runtime behavior independently. Current tests use synthetic metadata; no real packages or installation were audited by this test. No hardware validation implied.
