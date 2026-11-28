import json
from pathlib import Path
import unittest
from protocol.reference import Decoder, ProtocolError, encode
from protocol.candidate import parse, Kind
ROOT=Path(__file__).resolve().parents[1]/"protocol/fixtures"

class CandidateCorpus(unittest.TestCase):
    def test_complete_positive_registry(self):
        data=json.loads((ROOT/"candidate-v1.json").read_text())
        self.assertEqual({v["type"] for v in data["vectors"]},set(range(1,17)))
        for v in data["vectors"]:
            with self.subTest(name=v["name"]):
                wire=bytes.fromhex(v["frame_hex"])
                d=Decoder()
                frames=list(d.feed(wire))
                d.finish()
                self.assertEqual(len(frames),1)
                self.assertEqual(encode(frames[0]),wire)
                parse(frames[0],v["role"])

    def test_negative_corpus(self):
        data=json.loads((ROOT/"candidate-negative-v1.json").read_text())
        for v in data["vectors"]:
            with self.subTest(name=v["name"]),self.assertRaises(ProtocolError):
                d=Decoder()
                for f in d.feed(bytes.fromhex(v["frame_hex"])):
                    parse(f,v["role"])
                d.finish()
