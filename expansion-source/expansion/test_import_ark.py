import json
import tempfile
import unittest
import urllib.parse
import zipfile
from pathlib import Path

from import_ark import convert, import_archive, verify_titles


class ArkImporterTests(unittest.TestCase):
    def test_api_verification_requires_real_creature_category_and_follows_redirects(self):
        def fake_fetch(url):
            query = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)
            self.assertEqual(query["clcategories"], ["Category:Creatures"])
            return {
                "query": {
                    "redirects": [{"from": "Old Dodo", "to": "Dodo"}],
                    "pages": {
                        "1": {"pageid": 1, "title": "Dodo",
                              "categories": [{"title": "Category:Creatures"}]},
                        "2": {"pageid": 2, "title": "Named page",
                              "categories": [{"title": "Category:Weapons"}]},
                        "-1": {"title": "Missing", "missing": ""},
                    },
                }
            }

        verified, rejected = verify_titles(
            ["Old Dodo", "Wrong Creature", "Missing"], fetch_json=fake_fetch, pause=lambda: None)
        self.assertEqual(verified["Old Dodo"]["title"], "Dodo")
        self.assertIn("Wrong Creature", rejected)
        self.assertIn("Missing", rejected)

    def test_ark_cards_preserve_ids_and_do_not_include_provisional_art(self):
        raw = [{
            "id": "ARK0001", "criatura": "Dodo", "nombre": "Old Dodo",
            "rareza": "rara", "ataque": 150, "defensa": 80, "poder": "escudo",
            "arte": "assets/ark/ARK0001.svg",
        }]
        verified = {"Dodo": {
            "title": "Dodo", "pageid": 123, "url": "https://ark.wiki.gg/wiki/Dodo",
        }}
        result = convert(raw, verified)
        self.assertEqual(result[0]["id"], "ARK0001")
        self.assertEqual(result[0]["nombre"], "Dodo")
        self.assertEqual(result[0]["arte"], "")
        self.assertIsNone(result[0]["image"])
        self.assertEqual(result[0]["metadata_license"], "CC-BY-NC-SA-4.0")
        self.assertEqual(result[0]["image_license"], "not-included")

    def test_import_reads_500_cards_and_writes_only_verified_text_cards(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            archive_path = root / "ark.zip"
            source_cards = [{
                "id": f"ARK{i:04d}", "criatura": f"Creature {i % 181}",
                "rareza": "rara", "ataque": 150, "defensa": 80, "poder": "escudo",
                "arte": f"assets/ark/ARK{i:04d}.svg",
            } for i in range(1, 501)]
            with zipfile.ZipFile(archive_path, "w") as archive:
                archive.writestr("cartas/catalogo_ark.json", json.dumps(source_cards))

            def fake_fetch(url):
                query = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)
                titles = query["titles"][0].split("|")
                return {"query": {"pages": {
                    str(i): {"pageid": i, "title": title,
                             "categories": [{"title": "Category:Creatures"}]}
                    for i, title in enumerate(titles, 1)
                }}}

            count, title_count, rejected = import_archive(
                archive_path, root / "pack", fetch_json=fake_fetch, pause=lambda: None)
            cards = json.loads((root / "pack" / "cards.json").read_text())
            manifest = json.loads((root / "pack" / "manifest.json").read_text())
            self.assertEqual((count, title_count, rejected), (500, 181, 0))
            self.assertEqual(manifest["count"], 500)
            self.assertEqual(len({card["id"] for card in cards}), 500)
            self.assertTrue(all(not card["arte"] and card["image"] is None for card in cards))


if __name__ == "__main__":
    unittest.main()
