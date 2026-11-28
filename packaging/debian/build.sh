#!/usr/bin/env bash
# Development-only CLI/daemon package; GUI and hardware backends not bundled yet.
set -euo pipefail
repo=$(cd "$(dirname "$0")/../.." && pwd)
out=$(realpath -m "${1:-$repo/linux/target/deb}")
mkdir -p "$out"
cd "$repo/linux"
cargo build --locked --release --workspace
stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
install -d "$stage/DEBIAN" "$stage/usr/bin" "$stage/usr/lib/systemd/user" "$stage/usr/share/doc/wavelink-dev"
install -m 755 target/release/wavelinkd target/release/wavelinkctl "$stage/usr/bin/"
install -m 644 "$repo/packaging/debian/wavelinkd.service" "$stage/usr/lib/systemd/user/"
install -m 644 "$repo/LICENSE" "$stage/usr/share/doc/wavelink-dev/copyright"
cat > "$stage/DEBIAN/control" <<'EOF'
Package: wavelink-dev
Version: 0.1.0
Architecture: amd64
Maintainer: WaveLink development team
Depends: libc6 (>= 2.34), libopus0, libpulse0, pipewire, pipewire-pulse, wireplumber, bluez
Section: sound
Priority: optional
Description: WaveLink development control-plane package
 Early daemon and CLI only; not a complete Bluetooth audio product.
EOF
dpkg-deb --root-owner-group --build "$stage" "$out/wavelink-dev_0.1.0_amd64.deb"
sha256sum "$out/wavelink-dev_0.1.0_amd64.deb"
