import json
import tempfile
import unittest
from pathlib import Path
from build_pack import build


def candidate(qid, name):
    return {
        "source": "wikidata",
        "source_id": qid,
        "source_url": f"https://www.wikidata.org/wiki/{qid}",
        "name": name,
        "franchise": "",
        "metadata_license": "CC0-1.0",
    }


class BuildPackTest(unittest.TestCase):
    def test_merges_and_deduplicates_candidate_files_by_qid(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            direct = root / "direct.jsonl"
            subclasses = root / "subclasses.jsonl"
            direct.write_text(json.dumps(candidate("Q1", "Ada")) + "\n")
            subclasses.write_text("\n".join([
                json.dumps(candidate("Q1", "Ada duplicate")),
                json.dumps(candidate("Q2", "Kai")),
            ]) + "\n")

            count = build([direct, subclasses], root / "pack", "Multiverso")
            cards = json.loads((root / "pack" / "cards.json").read_text())

            self.assertEqual(count, 2)
            self.assertEqual([card["source_id"] for card in cards], ["Q1", "Q2"])
            self.assertEqual(cards[0]["nombre"], "Ada")
            self.assertTrue(all(card["image"] is None for card in cards))


if __name__ == "__main__":
    unittest.main()
