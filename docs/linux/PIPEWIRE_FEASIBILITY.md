# PipeWire virtual sink feasibility

A test-only native probe publishes a WaveLink Speaker Audio/Sink on a private PipeWire/WirePlumber graph. Negotiates signed 16-bit interleaved 48 kHz stereo, copies a finite synthetic signal into preallocated memory from the RT callback without locking/allocating, and exports test PCM only after stream teardown. Explicit test flag and isolated test environment required; not a production capture tool. The shell harness creates a private runtime directory, starts session services, verifies node identity/class, plays known stereo PCM directly to the node and checks exact count, values and order. All temporary PCM is synthetic and deleted.

Run: install libpipewire-0.3-dev, pipewire, pipewire-bin, wireplumber, dbus and build-essential, then make -C linux/spikes/pipewire and dbus-run-session -- bash linux/spikes/pipewire/check.sh. No runtime root or system config changes. CI result pending; do not claim real sink success before exact-head evidence. Production Rust adapter, continuous ring/worker, actual sink selection, format conversion, volume/mute, route ownership, and Debian 13 remain open. Test-only shell tools are not production dependencies.

## Verified isolated graph result

Exact Linux commit `d79fc74b8f8e0ad30cdb3f8623f6f7405f49db69` — [CI 46196796420](https://github.com/ekkus93/wavelink/actions/runs/46196796420) passed the PipeWire job, including exact 9600 synthetic stereo frames with the prescribed L/R sample pattern. This is Ubuntu 24.04 isolated graph evidence, not normal desktop selection or Bluetooth hardware evidence. No production capture/route worker yet.
