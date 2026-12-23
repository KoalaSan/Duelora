import json
import tempfile
import unittest
import zipfile
from pathlib import Path

from build_pack import build
from pack_manager import install, rebuild


class PackManagerTests(unittest.TestCase):
    def test_build_pack_requires_cc0_and_deduplicates_by_qid(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root / "candidates.jsonl"
            rows = [
                {"source": "wikidata", "source_id": "Q17", "name": "Character",
                 "metadata_license": "CC0-1.0", "source_url": "https://www.wikidata.org/wiki/Q17"},
                {"source": "wikidata", "source_id": "Q17", "name": "Duplicate",
                 "metadata_license": "CC0-1.0"},
            ]
            source.write_text("\n".join(json.dumps(row) for row in rows), encoding="utf-8")
            output = root / "one-franchise"
            self.assertEqual(build(source, output, "Example franchise"), 1)
            manifest = json.loads((output / "manifest.json").read_text())
            cards = json.loads((output / "cards.json").read_text())
            self.assertEqual(manifest["count"], 1)
            self.assertEqual(cards[0]["id"], "WQ17")
            self.assertEqual(cards[0]["image"], None)
            self.assertEqual(cards[0]["metadata_license"], "CC0-1.0")

    def test_build_pack_rejects_pending_sources(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root / "pending.jsonl"
            source.write_text(json.dumps({
                "source": "anime", "source_id": "1", "name": "Example",
                "metadata_license": "pending",
            }), encoding="utf-8")
            with self.assertRaises(ValueError):
                build(source, root / "pack", "Anime")

    def test_install_rejects_path_traversal(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            archive = root / "bad.zip"
            with zipfile.ZipFile(archive, "w") as bundle:
                bundle.writestr("../outside", "no")
            with self.assertRaises(ValueError):
                install(archive, root / "installed")

    def test_install_and_rebuild_deduplicate_across_packs(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            pack_dir = root / "pack"
            pack_dir.mkdir()
            (pack_dir / "manifest.json").write_text(json.dumps({
                "id": "test-pack", "name": "Test", "count": 1,
                "metadata_license": "CC0-1.0",
                "enabled": True,
            }), encoding="utf-8")
            (pack_dir / "cards.json").write_text(json.dumps([{
                "id": "WQ9", "name": "Name", "source": "wikidata",
                "source_id": "Q9", "metadata_license": "CC0-1.0",
            }]), encoding="utf-8")
            bundle = root / "pack.zip"
            with zipfile.ZipFile(bundle, "w") as archive:
                archive.write(pack_dir / "manifest.json", "manifest.json")
                archive.write(pack_dir / "cards.json", "cards.json")
            packs = root / "installed"
            install(bundle, packs)
            count, pack_count, disabled = rebuild(packs, root / "assets")
            self.assertEqual((count, pack_count, disabled), (1, 1, []))
            self.assertEqual(json.loads((root / "assets/cards.json").read_text())[0]["source_id"], "Q9")

    def test_unverified_disabled_pack_is_not_in_active_catalog(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            packs = root / "packs"
            for pack_id, enabled, qid in (
                    ("unverified", False, "Q1"), ("verified", True, "Q2")):
                pack = packs / pack_id
                pack.mkdir(parents=True)
                (pack / "manifest.json").write_text(json.dumps({
                    "id": pack_id, "name": pack_id, "count": 1,
                    "metadata_license": "CC0-1.0" if enabled else "license-unverified",
                    "enabled": enabled,
                }), encoding="utf-8")
                (pack / "cards.json").write_text(json.dumps([{
                    "id": "W" + qid, "name": qid, "source": "wikidata",
                    "source_id": qid,
                }]), encoding="utf-8")

            count, pack_count, disabled = rebuild(packs, root / "assets")
            active = json.loads((root / "assets/cards.json").read_text())

            self.assertEqual((count, pack_count, disabled), (1, 1, ["unverified"]))
            self.assertEqual([card["source_id"] for card in active], ["Q2"])


if __name__ == "__main__":
    unittest.main()
