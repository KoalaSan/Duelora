#!/usr/bin/env python3
"""Build an offline text-first franchise pack from reviewed Wikidata CC0 candidates."""

import argparse
import hashlib
import json
import re
from pathlib import Path

RARITIES = (
    "comun", "poco_comun", "rara", "epica", "legendaria", "mitica"
)
POWERS = ("ninguno", "doble", "contra", "robo", "azar", "reflejo", "anular", "escudo")


def build(candidate_files, out_dir, franchise, work_filter=""):
    if isinstance(candidate_files, (str, Path)):
        candidate_files = [candidate_files]
    seen = set()
    cards = []
    for candidate_file in candidate_files:
        for line_number, line in enumerate(
                Path(candidate_file).read_text(encoding="utf-8").splitlines(), 1):
            if not line.strip():
                continue
            row = json.loads(line)
            if row.get("metadata_license") != "CC0-1.0":
                raise ValueError(f"line {line_number}: source metadata is not verified CC0")
            if row.get("source") != "wikidata":
                raise ValueError(f"line {line_number}: only Wikidata IDs can be auto-packed")
            if work_filter and str(row.get("franchise", "")).casefold() != work_filter.casefold():
                continue
            source_id = row.get("source_id", "")
            if not re.fullmatch(r"Q[1-9][0-9]*", source_id):
                raise ValueError(f"line {line_number}: invalid Wikidata item id")
            card_id = "W" + source_id
            if card_id in seen:
                continue
            seen.add(card_id)
            name = " ".join(str(row.get("name", "")).split())
            if not name or len(name) > 160:
                continue
            seed = hashlib.sha256(card_id.encode("ascii")).digest()
            cards.append({
                "id": card_id,
                "nombre": name,
                "rareza": RARITIES[seed[0] % len(RARITIES)],
                "ataque": 100 + int.from_bytes(seed[1:3], "big") % 301,
                "defensa": 50 + int.from_bytes(seed[3:5], "big") % 251,
                "poder": POWERS[seed[5] % len(POWERS)],
                "arte": "",
                "pack": re.sub(r"[^a-z0-9-]", "-", franchise.lower()).strip("-"),
                "franquicia": row.get("franchise") or franchise,
                "source": "wikidata",
                "source_id": source_id,
                "source_url": row.get("source_url", f"https://www.wikidata.org/wiki/{source_id}"),
                "metadata_license": "CC0-1.0",
                "classification_review": "Automated Wikidata class match; review item classifications before redistribution.",
                "image_license": "not-provided",
                "image": None,
                "stats_note": "Original game stats derived from source ID; not canonical character powers.",
            })
    if not cards:
        raise ValueError("No valid Wikidata candidates were found.")
    pack_id = re.sub(r"[^a-z0-9-]", "-", franchise.lower()).strip("-")
    if not pack_id:
        raise ValueError("A franchise/work label is required.")
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    (out / "cards.json").write_text(
        json.dumps(cards, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    manifest = {
        "id": pack_id,
        "name": franchise,
        "version": 1,
        "category": "fictional-character",
        "count": len(cards),
        "source": "Wikidata structured data",
        "source_url": "https://www.wikidata.org/wiki/Wikidata:Licensing",
        "metadata_license": "CC0-1.0",
        "images": "none; text-only original card frame",
        "dedupe_key": "wikidata QID; name-only deduplication is not used",
        "enabled": True,
        "offline": True,
    }
    (out / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return len(cards)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", required=True, nargs="+", help="Reviewed candidate JSONL file(s)")
    parser.add_argument("--out", required=True, help="Pack directory")
    parser.add_argument("--franchise", required=True, help="Franchise/work name")
    parser.add_argument("--work", default="", help="Exact work name from Wikidata, if filtering")
    args = parser.parse_args()
    count = build(args.input, args.out, args.franchise, args.work)
    print(f"Built {count} text-first cards in {args.out}")


if __name__ == "__main__":
    main()
