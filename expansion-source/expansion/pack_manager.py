#!/usr/bin/env python3
"""Offline package operations for locally reviewed Duelora catalog ZIP files."""

import argparse
import hashlib
import json
import re
import shutil
import stat
import zipfile
from pathlib import Path


def read_pack(pack_dir):
    path = Path(pack_dir)
    manifest = json.loads((path / "manifest.json").read_text(encoding="utf-8"))
    cards = json.loads((path / "cards.json").read_text(encoding="utf-8"))
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]{0,62}", manifest.get("id", "")):
        raise ValueError("Invalid pack ID")
    if manifest.get("count") != len(cards) or not cards:
        raise ValueError("Pack card count does not match manifest")
    if "CC-BY" in manifest.get("metadata_license", ""):
        attribution = path / "ATTRIBUTION.txt"
        if not attribution.is_file() or not attribution.read_text(encoding="utf-8").strip():
            raise ValueError("A CC-BY pack must include ATTRIBUTION.txt")
    seen = set()
    for card in cards:
        source = card.get("source", "original")
        source_id = card.get("source_id", card.get("id"))
        key = (source, str(source_id))
        if not card.get("name", card.get("nombre")) or key in seen:
            raise ValueError(f"Missing name or duplicate source identity: {key}")
        seen.add(key)
    return manifest, cards


def install(source, packs_dir):
    source = Path(source)
    temp = Path(packs_dir) / ".incoming"
    if temp.exists():
        shutil.rmtree(temp)
    temp.mkdir(parents=True)
    try:
        extracted = 0
        with zipfile.ZipFile(source) as archive:
            for entry in archive.infolist():
                member = Path(entry.filename)
                if member.is_absolute() or ".." in member.parts or len(member.parts) > 3:
                    raise ValueError("Unsafe pack archive path")
                if stat.S_ISLNK(entry.external_attr >> 16):
                    raise ValueError("Symbolic links are not allowed in packs")
                if not entry.is_dir():
                    if member.as_posix() not in (
                            "manifest.json", "cards.json", "ATTRIBUTION.txt",
                            "rejected-pages.json"):
                        raise ValueError("Unexpected file in pack archive")
                    extracted += entry.file_size
                    if extracted > 32 * 1024 * 1024:
                        raise ValueError("Pack exceeds 32 MiB")
                    target = temp.joinpath(*member.parts)
                    target.parent.mkdir(parents=True, exist_ok=True)
                    target.write_bytes(archive.read(entry))
        manifest, _ = read_pack(temp)
        destination = Path(packs_dir) / manifest["id"]
        if destination.exists():
            shutil.rmtree(destination)
        temp.rename(destination)
        return manifest["id"]
    except Exception:
        shutil.rmtree(temp, ignore_errors=True)
        raise


def rebuild(packs_dir, catalog_dir):
    root = Path(packs_dir)
    if not root.is_dir():
        raise ValueError(f"Pack directory does not exist: {root}")
    output = Path(catalog_dir)
    output.mkdir(parents=True, exist_ok=True)
    manifests = []
    cards = []
    seen_sources = set()
    seen_ids = set()
    retained_by_pack = {}
    disabled_packs = []
    for path in sorted(root.iterdir()):
        if not path.is_dir() or path.name.startswith("."):
            continue
        manifest, pack_cards = read_pack(path)
        if manifest["id"] != path.name:
            raise ValueError(f"Pack directory name does not match manifest: {path}")
        if manifest.get("enabled") is not True:
            disabled_packs.append(manifest["id"])
            continue
        retained = 0
        for card in pack_cards:
            source = card.get("source", manifest["id"])
            source_id = str(card.get("source_id", card.get("id", "")))
            identity = (source, source_id)
            if identity in seen_sources or card["id"] in seen_ids:
                continue
            seen_sources.add(identity)
            seen_ids.add(card["id"])
            cards.append(card)
            retained += 1
            retained_by_pack.setdefault(manifest["id"], []).append(card)
        manifest["active_count"] = retained
        manifests.append(manifest)
    if not cards:
        raise ValueError("Cannot build a catalog with no installed cards")
    (output / "cards.json").write_text(
        json.dumps(cards, ensure_ascii=False, separators=(",", ":")) + "\n",
        encoding="utf-8")
    for manifest in manifests:
        pack_id = manifest["id"]
        data = json.dumps(retained_by_pack.get(pack_id, []), ensure_ascii=False,
                          separators=(",", ":")).encode("utf-8")
        package_bytes = data + b"\n"
        manifest["cards_sha256"] = hashlib.sha256(package_bytes).hexdigest()
    (output / "packs.json").write_text(
        json.dumps(manifests, ensure_ascii=False, separators=(",", ":")) + "\n",
        encoding="utf-8")
    return len(cards), len(manifests), disabled_packs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    list_parser = sub.add_parser("list")
    list_parser.add_argument("--packs", default="catalog-packs")
    install_parser = sub.add_parser("install")
    install_parser.add_argument("zip")
    install_parser.add_argument("--packs", default="catalog-packs")
    remove_parser = sub.add_parser("remove")
    remove_parser.add_argument("pack_id")
    remove_parser.add_argument("--packs", default="catalog-packs")
    export_parser = sub.add_parser("export")
    export_parser.add_argument("pack_dir")
    export_parser.add_argument("zip")
    build_parser = sub.add_parser("rebuild")
    build_parser.add_argument("--packs", default="catalog-packs")
    build_parser.add_argument("--assets", default="assets/cards/catalog")

    args = parser.parse_args()
    if args.command == "list":
        root = Path(args.packs)
        for path in sorted(root.iterdir()) if root.exists() else []:
            if path.is_dir() and not path.name.startswith("."):
                manifest, _ = read_pack(path)
                state = "enabled" if manifest.get("enabled") is True else "disabled"
                print(f"{manifest['id']}  {manifest['name']}  {manifest['count']} cards  {state}  {manifest.get('metadata_license', 'unknown')}")
    elif args.command == "install":
        pack_id = install(args.zip, args.packs)
        print(f"Installed pack {pack_id} offline.")
    elif args.command == "remove":
        if not re.fullmatch(r"[a-z0-9][a-z0-9-]{0,62}", args.pack_id):
            parser.error("Invalid pack ID")
        target = Path(args.packs) / args.pack_id
        if not target.is_dir():
            parser.error(f"Pack not found: {args.pack_id}")
        installed = [path for path in Path(args.packs).iterdir()
                     if path.is_dir() and not path.name.startswith(".")]
        if len(installed) <= 1:
            parser.error("The final installed pack cannot be removed.")
        shutil.rmtree(target)
        print(f"Removed pack {args.pack_id}.")
    elif args.command == "export":
        manifest, _ = read_pack(args.pack_dir)
        with zipfile.ZipFile(args.zip, "w", zipfile.ZIP_DEFLATED) as archive:
            root = Path(args.pack_dir)
            for path in root.rglob("*"):
                if path.is_file():
                    archive.write(path, path.relative_to(root).as_posix())
        print(f"Exported {manifest['id']} to {args.zip}.")
    else:
        count, packs, disabled = rebuild(args.packs, args.assets)
        print(f"Built offline catalog with {count} unique cards from {packs} enabled packs.")
        if disabled:
            print("Excluded disabled packs: " + ", ".join(disabled))


if __name__ == "__main__":
    main()
