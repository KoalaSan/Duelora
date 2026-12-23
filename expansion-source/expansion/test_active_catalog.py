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

        self.assertEqual(len(cards), 11_253)
        self.assertEqual(len(source_ids), len(cards))
        self.assertEqual(len(by_source["wikidata"]), 10_352)
        self.assertEqual(len(by_source["ark-wiki.gg"]), 493)
        self.assertTrue(all(card["metadata_license"] == "CC0-1.0"
                            for card in by_source["wikidata"]))
        self.assertTrue(all(card["metadata_license"] == "CC-BY-NC-SA-4.0"
                            for card in by_source["ark-wiki.gg"]))
        self.assertTrue(all(not card.get("image") and not card.get("arte") for card in cards if card["source"] in ("ark-wiki.gg","wikidata")))
        self.assertEqual(len(by_source["duelora-original"]),300)
        index=json.loads((ROOT/"assets/illustrations/index.json").read_text())
        self.assertEqual({index[c["id"]] for c in by_source["duelora-worlds"]},{f"{sheet}/{i}" for sheet in ("heroes","streets","guardians") for i in range(36)})
        editions=json.loads((ROOT/"assets/illustrations/editions.json").read_text())
        self.assertEqual(len(editions),len(set(editions.values())))
        self.assertTrue(all(0<=code<36*12*8*4 for code in editions.values()))
        self.assertFalse(index.keys() & editions.keys())
        self.assertEqual(index.keys() | editions.keys(),{c["id"] for c in cards})
        creatures={}
        for c in by_source["ark-wiki.gg"]:
            creatures.setdefault(c["nombre"],set()).add(index[c["id"]])
        self.assertEqual(len(creatures),177)
        self.assertTrue(all(len(v)==1 for v in creatures.values()))
        self.assertEqual(len(set.union(*creatures.values())),177)
        for season in range(4,11):
            group=[c for c in cards if c["pack"]==f"world-{season:02}"]
            self.assertEqual(len(group),36 if season==10 else 24 if season in (5,6) else 6)
            self.assertEqual(len({c["rareza"] for c in group}),6)
        for value in index.values():
            sheet,slot=value.split("/")
            self.assertTrue((ROOT/"assets/illustrations"/(sheet+".png")).exists())
            self.assertTrue(0<=int(slot)<(16 if sheet=="legends" else 36))
        self.assertEqual([pack["season"] for pack in packs],list(range(1,11)))
        for card in by_source["duelora-original"]:
            self.assertTrue((CATALOG.parent/(card["id"]+".svg")).is_file())
        self.assertEqual(sum(pack["active_count"] for pack in packs), len(cards))
        self.assertEqual({pack["id"] for pack in packs},
                         {"multiverso-wikidata", "ark-creatures","duelora-original-fantasy"} | {f"world-{i:02}" for i in range(4,11)})


if __name__ == "__main__":
    unittest.main()
