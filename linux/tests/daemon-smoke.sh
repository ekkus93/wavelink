#!/usr/bin/env bash
set -euo pipefail
tmp=$(mktemp -d)
export XDG_RUNTIME_DIR="$tmp/runtime" XDG_CONFIG_HOME="$tmp/config"
mkdir -m 700 "$XDG_RUNTIME_DIR" "$XDG_CONFIG_HOME"
pid=
cleanup() {
    if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true; fi
    rm -rf "$tmp"
}
trap cleanup EXIT
daemon=target/debug/wavelinkd
cli=target/debug/wavelinkctl
start() {
    "$daemon" & pid=$!
    for i in {1..50}; do
        if [[ -S "$XDG_RUNTIME_DIR/wavelink/daemon.sock" ]] && "$cli" status >/dev/null 2>&1; then return; fi
        sleep .1
    done
    return 1
}
stop() {
    "$cli" shutdown
    wait "$pid"
    pid=
    [[ ! -e "$XDG_RUNTIME_DIR/wavelink/daemon.sock" ]]
}
start
[[ $(stat -c '%a' "$XDG_RUNTIME_DIR/wavelink") == 700 ]]
[[ $(stat -c '%a' "$XDG_RUNTIME_DIR/wavelink/daemon.sock") == 600 ]]
if "$daemon"; then echo "second daemon started unexpectedly"; exit 1; fi
"$cli" status | python3 -c 'import json,sys; r=json.load(sys.stdin); assert r["ok"] and r["result"]["backend_ready"] is False and r["result"]["preferences"]["auto_route"] is False'
"$cli" profile high | python3 -c 'import json,sys; assert json.load(sys.stdin)["result"]["preferences"]["bitrate_kbps"] == 192'
"$cli" custom 96 10 45 | python3 -c 'import json,sys; assert json.load(sys.stdin)["result"]["preferences"]["frame_ms"] == 10'
"$cli" auto_route true
"$cli" reconnect true
if "$cli" custom 1 10 45; then exit 1; fi
if "$cli" connect fake; then exit 1; fi
[[ $(stat -c '%a' "$XDG_CONFIG_HOME/wavelink/preferences.json") == 600 ]]
python3 - <<'PY'
import os,socket,json
path=os.environ["XDG_RUNTIME_DIR"]+"/wavelink/daemon.sock"
for bad in [b'{"version":2,"id":1,"command":"status"}\n', b'{"version":1,"id":1,"command":"status","id":2}\n']:
    with socket.socket(socket.AF_UNIX) as s:
        s.connect(path); s.sendall(bad)
        assert json.loads(s.makefile().readline())["ok"] is False
PY
stop
start
"$cli" status | python3 -c 'import json,sys; p=json.load(sys.stdin)["result"]["preferences"]; assert p["profile"]=="custom" and p["bitrate_kbps"]==96 and p["auto_route"] and p["reconnect"]'
kill -KILL "$pid"; wait "$pid" || true; pid=
start
stop
echo "PASS user daemon/CLI persistence, singleton, permissions and stale socket recovery"
