# Linux local control plane

Development implementation, protocol version 1. One bounded UTF-8 JSON request per connection, newline delimiter, matching id/version reply, 4096-byte request and 16384-byte response limits. The daemon verifies Linux SO_PEERCRED UID and owns its socket under XDG_RUNTIME_DIR/wavelink (0700 directory, 0600 socket). A flock prevents concurrent daemon instances and permits stale socket cleanup. Runtime root is refused. The existing control-plane snapshot honestly shows backend_ready=false, absent metrics null. No network listener.

Run from linux/: cargo build --locked --workspace; target/debug/wavelinkd; target/debug/wavelinkctl status. CLI help lists implemented preference commands and reserved commands; unavailable backends return nonzero rather than report fake success. Preferences use XDG_CONFIG_HOME/wavelink/preferences.json, 0600 atomic rename. Explicit route/reconnect defaults false. Autostart control not wired; no auto-enabling during packaging. Shutdown exits daemon; closing UI must not stop it.

Run bash tests/daemon-smoke.sh after build as non-root for isolated lifecycle, persistent preference, malformed request, permissions and single-instance checks. Development DEB: packaging/debian/build.sh; this deliberately excludes desktop/runtime hardware backends and is not a release package. Install service manually with systemctl --user start wavelinkd; enable only after explicit consent. Stop via CLI or systemctl --user stop wavelinkd.

Remaining: event subscription, total read deadlines/concurrency, authenticated client-side endpoint checks, peer store, service enable/disable integration, real device/route/volume commands, diagnostic redaction coverage, graphical integration, Debian 13 and cross-UID tests.
