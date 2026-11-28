"""Export the same byte vectors for dependency-free Kotlin and Rust harnesses."""
import json
from pathlib import Path
import sys
ROOT=Path(__file__).resolve().parents[2]
for v in json.loads((ROOT/"protocol/fixtures/v1.json").read_text())["vectors"]:
    print(*(v[k] for k in ("name","type","stream","sequence","timestamp","payload_hex","frame_hex")),sep="\t")
