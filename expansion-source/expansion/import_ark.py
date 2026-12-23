#!/usr/bin/env python3
"""Verify and convert the supplied ARK card list using ARK Wiki's public API."""

import argparse
import json
import time
import urllib.parse
import urllib.request
import zipfile
from datetime import date
from pathlib import Path

API = "https://ark.wiki.gg/api.php"
USER_AGENT = "DueloraARKCatalogImporter/1.0 (local offline card game)"
RARITIES = {"comun", "poco_comun", "rara", "epica", "legendaria", "mitica"}
POWERS = {"ninguno", "doble", "contra", "robo", "azar", "reflejo", "anular", "escudo"}
CATALOG_PATH = "cartas/catalogo_ark.json"
PACK_ID = "ark-creatures"
LICENSE = "CC-BY-NC-SA-4.0"


def verify_titles(titles, fetch_json=None, pause=lambda: time.sleep(0.25)):
    fetch_json = fetch_json or _fetch_json
    verified = {}
    rejected = {}
    for start in range(0, len(titles), 30):
        batch = titles[start:start + 30]
        query = urllib.parse.urlencode({
            "action": "query",
            "titles": "|".join(batch),
            "redirects": "1",
            "prop": "categories",
            "clcategories": "Category:Creatures",
            "cllimit": "max",
            "format": "json",
        })
        data = fetch_json(API + "?" + query)
        query_data = data.get("query", {})
        aliases = {}
        for item in query_data.get("normalized", []) + query_data.get("redirects", []):
            aliases[item["from"]] = item["to"]
        pages = query_data.get("pages", {})
        by_title = {page.get("title"): page for page in pages.values()}
        for title in batch:
            resolved = aliases.get(title, title)
            resolved = aliases.get(resolved, resolved)
            page = by_title.get(resolved)
            if not page or page.get("missing") is not None:
                rejected[title] = "Wiki page not found"
                continue
            categories = page.get("categories", [])
            if not any(item.get("title") == "Category:Creatures" for item in categories):
                rejected[title] = "Page is not in the ARK Wiki Creatures category"
                continue
            verified[title] = {
                "title": page["title"],
                "pageid": page["pageid"],
                "url": "https://ark.wiki.gg/wiki/"
                       + urllib.parse.quote(page["title"].replace(" ", "_"), safe="()_"),
            }
        if start + 30 < len(titles):
            pause()
    return verified, rejected


def _fetch_json(url):
    request = urllib.request.Request(
        url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    with urllib.request.urlopen(request, timeout=45) as response:
        return json.load(response)


def convert(cards, verified):
    output = []
    ids = set()
    for row in cards:
        card_id = row.get("id", "")
        if card_id in ids or not isinstance(card_id, str) or not card_id.startswith("ARK"):
            raise ValueError(f"Invalid or duplicate ARK card ID: {card_id}")
        ids.add(card_id)
        creature = row.get("criatura", "")
        page = verified.get(creature)
        if not page:
            continue
        rarity = row.get("rareza")
        power = row.get("poder")
        if rarity not in RARITIES or power not in POWERS:
            raise ValueError(f"Unsupported ARK card rarity/power: {card_id}")
        if card_id != "ARK" + card_id[3:] or not card_id[3:].isdigit():
            raise ValueError(f"Invalid stable ARK ID: {card_id}")
        output.append({
            "id": card_id,
            "nombre": page["title"],
            "rareza": rarity,
            "ataque": max(0, min(500, int(row["ataque"]))),
            "defensa": max(0, min(500, int(row["defensa"]))),
            "poder": power,
            "arte": "",
            "image": None,
            "pack": PACK_ID,
            "franquicia": "ARK",
            "categoria": str(row.get("categoria", ""))[:40],
            "criatura": page["title"],
            "edicion": str(row.get("edicion", ""))[:60],
            "puntos": max(0, min(1000, int(row.get("puntos", 0)))),
            "source": "ark-wiki.gg",
            "source_id": card_id,
            "source_url": page["url"],
            "source_pageid": page["pageid"],
            "metadata_license": LICENSE,
            "image_license": "not-included",
            "classification_verified": True,
            "verified_at": date.today().isoformat(),
            "stats_note": "Duelora game values; not official ARK stats.",
            "variant_note": "Duelora card edition; not an official ARK variant.",
        })
    return output


def import_archive(archive_path, output_dir, fetch_json=None, pause=lambda: time.sleep(0.25)):
    with zipfile.ZipFile(archive_path) as archive:
        names = set(archive.namelist())
        if CATALOG_PATH not in names:
            raise ValueError(f"Archive does not contain {CATALOG_PATH}")
        raw_cards = json.loads(archive.read(CATALOG_PATH).decode("utf-8"))
    if len(raw_cards) != 500:
        raise ValueError(f"Expected 500 ARK cards, found {len(raw_cards)}")
    titles = sorted({str(row.get("criatura", "")).strip()
                     for row in raw_cards if row.get("criatura")})
    if not titles:
        raise ValueError("No ARK creature names found.")
    verified, rejected = verify_titles(titles, fetch_json, pause)
    cards = convert(raw_cards, verified)
    if not cards:
        raise ValueError("No verified ARK creature cards remain after wiki validation.")
    output = Path(output_dir)
    output.mkdir(parents=True, exist_ok=True)
    (output / "cards.json").write_text(
        json.dumps(cards, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    manifest = {
        "id": PACK_ID,
        "name": "ARK · Criaturas",
        "version": 1,
        "category": "ARK",
        "count": len(cards),
        "source": "ARK Wiki MediaWiki API; creature page membership verified",
        "source_url": "https://ark.wiki.gg/wiki/ARK_Wiki:Copyrights",
        "metadata_license": LICENSE,
        "image_license": "not-included; no image files redistributed",
        "attribution": "ARK Wiki contributors",
        "attribution_url": "https://ark.wiki.gg/",
        "license_note": "Community wiki metadata is CC BY-NC-SA 4.0 where lawfully licensable. "
                        "ARK: Survival Evolved materials remain the property of their owners. "
                        "Non-commercial redistribution only; see THIRD_PARTY_NOTICES.",
        "enabled": True,
        "offline": True,
    }
    (output / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    attribution = (
        "ARK creature-name and category metadata adapted from ARK Wiki contributors.\n"
        "Source: https://ark.wiki.gg/ (individual source_url is stored per card).\n"
        "License: CC BY-NC-SA 4.0, where lawfully licensable: "
        "https://creativecommons.org/licenses/by-nc-sa/4.0/.\n"
        "ARK game assets and creature designs remain the property of their respective owners.\n"
        "No ARK screenshots, renders, official images, or supplied provisional emblems are included.\n"
        "Duelora statistics and editions are original game values, not official ARK attributes/variants.\n"
    )
    (output / "ATTRIBUTION.txt").write_text(attribution, encoding="utf-8")
    rejected_path = output / "rejected-pages.json"
    rejected_path.write_text(
        json.dumps(rejected, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return len(cards), len(titles), len(rejected)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", required=True, help="User-provided ARK zip file")
    parser.add_argument("--out", required=True, help="Local catalog pack output folder")
    args = parser.parse_args()
    count, title_count, rejected_count = import_archive(args.archive, args.out)
    verified_count = title_count - rejected_count
    print(f"Verified {verified_count}/{title_count} ARK Wiki creature pages and imported {count} cards.")
    if rejected_count:
        print(f"Excluded {rejected_count} unverified page titles (see rejected-pages.json).")
    print("No images were included because no per-image licence was cleared.")


if __name__ == "__main__":
    main()
