import json
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]/"protocol/fixtures"
for result,file in [("accept","candidate-v1.json"),("reject","candidate-negative-v1.json")]:
    for v in json.loads((ROOT/file).read_text())["vectors"]:
        print(result,v["name"],v["role"],v["frame_hex"],sep="\t")
