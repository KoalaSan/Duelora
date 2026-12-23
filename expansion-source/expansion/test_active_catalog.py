import json
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
CATALOG = ROOT / "assets/cards/catalog"


class ActiveCatalogTest(unittest.TestCase):
    def test_active_catalog_merges_wikidata_and_verified_ark_text_packs(self):
        cards = json.loads((CATALOG / "cards.json").read_text(encoding="utf-8"))
        packs = json.loads((CATALOG / "packs.json").read_text(encoding="utf-8"))
        source_ids = {(card["source"], card["source_id"]) for card in cards}
        by_source = {}
        for card in cards:
            by_source.setdefault(card["source"], []).append(card)

        self.assertEqual(len(cards), 10_845)
        self.assertEqual(len(source_ids), len(cards))
        self.assertEqual(len(by_source["wikidata"]), 10_352)
        self.assertEqual(len(by_source["ark-wiki.gg"]), 493)
        self.assertTrue(all(card["metadata_license"] == "CC0-1.0"
                            for card in by_source["wikidata"]))
        self.assertTrue(all(card["metadata_license"] == "CC-BY-NC-SA-4.0"
                            for card in by_source["ark-wiki.gg"]))
        self.assertTrue(all(not card.get("image") and not card.get("arte") for card in cards))
        self.assertEqual(sum(pack["active_count"] for pack in packs), len(cards))
        self.assertEqual({pack["id"] for pack in packs},
                         {"multiverso-wikidata", "ark-creatures"})


if __name__ == "__main__":
    unittest.main()
