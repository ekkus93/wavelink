#!/usr/bin/env bash
set -euo pipefail
# Run under dbus-run-session, never on the normal user graph.
[[ $# == 3 ]]
harness=$(realpath "$1")
jar=$(realpath "$2")
evidence=$(realpath "$3")
tmp=$(mktemp -d)
export XDG_RUNTIME_DIR="$tmp/runtime"
mkdir -m 700 "$XDG_RUNTIME_DIR"
export PIPEWIRE_RUNTIME_DIR="$XDG_RUNTIME_DIR"
export WAVELINK_ISOLATED_TEST=1
export PIPEWIRE_LATENCY=480/48000
unset PIPEWIRE_REMOTE
pids=()
cleanup() {
  result=$?
  for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
  for pid in "${pids[@]}"; do wait "$pid" 2>/dev/null || true; done
  if ((result)); then for log in "$tmp"/*.log; do [[ ! -f "$log" ]] || tail -80 "$log"; done; fi
  rm -rf "$tmp"
}
trap cleanup EXIT
pipewire >"$tmp/pw.log" 2>&1 & pids+=("$!")
for i in {1..50}; do [[ -S "$XDG_RUNTIME_DIR/pipewire-0" ]] && break; sleep .1; done
[[ -S "$XDG_RUNTIME_DIR/pipewire-0" ]]
wireplumber >"$tmp/wp.log" 2>&1 & pids+=("$!")
pw-metadata -n settings 0 clock.force-rate 48000
python3 - "$tmp/test.wav" <<'PY'
import sys,math,struct,wave
with wave.open(sys.argv[1],"wb") as f:
    f.setnchannels(2); f.setsampwidth(2); f.setframerate(48000)
    f.writeframes(b"".join(struct.pack("<hh",int(12000*math.sin(2*math.pi*440*i/48000)),int(9000*math.sin(2*math.pi*660*i/48000))) for i in range(48000*2)))
PY
timeout 40s "$harness" "$jar" "$tmp/test.wav" "$evidence/graph-receiver.txt" | tee "$evidence/graph-host.txt"
