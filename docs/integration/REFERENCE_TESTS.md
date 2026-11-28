# Reference test harness

Run from repository root: `python3 -m unittest discover -s tests -v` (Python 3.10+, system libopus runtime required). Generate platform-independent token outputs with `python3 design/generate.py --output /tmp/wavelink-tokens`.

The Python oracle checks framing and JSON structure, not full per-message schema or production state machine. The deterministic ordered pipe tests fragmentation, short writes, throttling, stalls and disconnect, not real Bluetooth or real time. Codec smoke proves actual fixture decoding only, not multi-frame acoustic fidelity. Design tests cover listed baseline text-role pairs, not full WCAG or supplemental Material 3 roles. Remaining tasks are open in integration TODO. Platform implementations must consume the fixtures independently and expose test-only adapters for exact-revision interoperability.
