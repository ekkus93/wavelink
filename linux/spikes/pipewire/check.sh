#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
tmp=$(mktemp -d)
chmod 700 "$tmp"
export XDG_RUNTIME_DIR="$tmp/runtime"
mkdir -m 700 "$XDG_RUNTIME_DIR"
export PIPEWIRE_RUNTIME_DIR="$XDG_RUNTIME_DIR"
export WAVELINK_ISOLATED_TEST=1
export PIPEWIRE_LATENCY=1024/48000
pids=()
cleanup() {
    result=$?
    if ((result)); then
        for log in "$tmp"/*.log; do
            [[ -f "$log" ]] && { echo "== $log =="; tail -100 "$log"; }
        done
    fi
    for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
    for pid in "${pids[@]}"; do wait "$pid" 2>/dev/null || true; done
    rm -rf "$tmp"
}
trap cleanup EXIT
pipewire >"$tmp/pipewire.log" 2>&1 & pids+=("$!")
for i in {1..50}; do [[ -S "$XDG_RUNTIME_DIR/pipewire-0" ]] && break; sleep .1; done
[[ -S "$XDG_RUNTIME_DIR/pipewire-0" ]]
wireplumber >"$tmp/wireplumber.log" 2>&1 & pids+=("$!")
"$here/wavelink-sink-probe" --isolated-test-capture "$tmp/captured.raw" >"$tmp/sink.log" 2>&1 &
sink=$!
pids+=("$sink")
found=0
for i in {1..100}; do
    if pw-dump >"$tmp/graph.json" && python3 - "$tmp/graph.json" <<'PY'
import json,sys
items=json.load(open(sys.argv[1]))
assert any(n.get("info",{}).get("props",{}).get("node.name")=="wavelink.speaker.spike"
           and n.get("info",{}).get("props",{}).get("media.class")=="Audio/Sink" for n in items)
PY
    then found=1; break; fi
    sleep .1
done
[[ "$found" == 1 ]]
python3 - "$tmp/input.wav" <<'PY'
import sys, struct, wave
# Nonzero distinct L/R samples, repeating every 97 frames.
with wave.open(sys.argv[1],"wb") as w:
    w.setnchannels(2); w.setsampwidth(2); w.setframerate(48000)
    w.writeframes(b"".join(struct.pack("<hh", 1000+i%97, -3000-i%97) for i in range(48000)))
PY
# Force nominal graph rate, within isolated graph only.
pw-metadata -n settings 0 clock.force-rate 48000
timeout 10s pw-play --target wavelink.speaker.spike "$tmp/input.wav" >"$tmp/play.log" 2>&1 || {
    # Sink deliberately exits after its finite test capture; playback may be interrupted.
    [[ -f "$tmp/captured.raw" ]] || exit 1
}
wait "$sink"
cat "$tmp/sink.log"
python3 - "$tmp/captured.raw" <<'PY'
import sys, struct
data=open(sys.argv[1],"rb").read()
assert len(data)==9600*4, len(data)
frames=list(struct.iter_unpack("<hh",data))
phase=frames[0][0]-1000
assert 0<=phase<97, frames[:10]
expected=[(1000+(i+phase)%97, -3000-(i+phase)%97) for i in range(len(frames))]
assert frames==expected, next((i,a,b) for i,(a,b) in enumerate(zip(frames,expected)) if a!=b)
print("PASS exact 9600 stereo PCM frames in isolated graph")
PY
