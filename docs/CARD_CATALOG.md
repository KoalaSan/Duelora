# Character cards and offline packs

## What is in this checkout

- The supplied `Duelora_Multiverse.zip` contributes 300 unique fantasy cards and 300 local SVG files. Its own README calls these original fantasy cards and provisional geometric art, but the archive contains no separate LICENSE or explicit redistribution grant. The complete pack is preserved locally under the gitignored `expansion-source/unverified-supplied-pack/`, marked `license-unverified`, and excluded from the installable catalog and distributable checkout. The MIT license for Duelora's code does not relicense those files.
- The active text-only pack has 10,352 unique Wikidata QIDs: 9,383 direct fictional-character items plus 985 direct-subclass candidates, deduplicated by QID. These are automated source-classification matches, not a human-verified census. Structured metadata is CC0; no character images are imported. The pack uses authentic source labels/QIDs, optional associated work labels, and deterministic game stats explicitly marked non-canonical.
- The bundled ARK expansion has 493 card IDs covering 178 verified creature pages. Three names in the supplied archive could not be verified as creature pages and their seven associated cards are excluded. Metadata is attributed to the ARK Wiki and licensed CC BY-NC-SA 4.0 where lawfully licensable; the non-commercial condition applies. No provisional emblems or ARK images are included because per-image rights were not established. The game cards and stats are Duelora creations, not official ARK material.
- Jikan/MyAnimeList, Rick and Morty API, PokeAPI, and other listed sources are not auto-enabled for redistributable packs. API access alone is not a content or image license.

## Import metadata and build a package

Python 3 and the standard library only:

```sh
cd expansion-source/expansion
python3 importar.py --source wikidata --limit 10000 --language es \
  --out ../data/wikidata-fictional-10000.jsonl
python3 importar.py --source wikidata-subclasses --limit 2000 --language es \
  --out ../data/wikidata-fictional-subclasses.jsonl
python3 build_pack.py --input ../data/wikidata-fictional-10000.jsonl \
  ../data/wikidata-fictional-subclasses.jsonl \
  --franchise "Multiverso Wikidata" --out ../../catalog-packs/multiverso-wikidata
python3 pack_manager.py rebuild --packs ../../catalog-packs \
  --assets ../../assets/cards/catalog
```

Wikidata's structured data is CC0. The importer tags that metadata license, retains the source QID/URL and optional work label, and deliberately leaves image fields empty. The query service has usage limits; the importer requests at most 500 direct-class or 100 subclass records per query, retries with backoff, and waits between pages. It never scrapes websites or copies upstream images. A metadata license does not grant rights to character artwork or establish trademark permission.

To make a single franchise/work package, pass its exact `--work` label to `build_pack.py`. The pack manager can export, install, list, remove, and rebuild offline ZIP packages:

```sh
python3 pack_manager.py export ../../catalog-packs/multiverso-wikidata /tmp/multiverso.zip
python3 pack_manager.py install /tmp/multiverso.zip --packs ../../catalog-packs
python3 pack_manager.py list --packs ../../catalog-packs
python3 pack_manager.py remove multiverso-wikidata --packs ../../catalog-packs
python3 pack_manager.py rebuild --packs ../../catalog-packs --assets ../../assets/cards/catalog
```

Install replaces the matching pack ID. Rebuild deduplicates by `(source, source_id)` and then card ID, never by display name alone, and writes the combined host catalog plus per-pack SHA-256 manifests. Package ZIPs remain local source/build artifacts. Rebuild the APK to make host-side packs available. Guests query the host for up to 40 catalog/collection rows at a time; they do not download full franchise packs or the full catalog. No external service is contacted during play.

The current bundled catalog is rebuilt from the two enabled packs (10,845 unique cards). Each pack retains its own attribution and license metadata; the code license does not override the catalog's separate terms.

## Artwork rights

Each Commons file needs its own license, attribution, source URL, and any ShareAlike obligations checked before packaging. The Commons reuse guidance warns that a file being present on Commons does not waive attribution/license conditions, and depictions of fictional characters may still have separate underlying rights. No Wikidata P18/Commons image is downloaded by these scripts. Until a particular depiction's reuse rights are verified, cards are text-only rather than using an invented portrait or a character photo.

## Balance and integrity

The host loads card and rarity JSON at room creation, computes a catalog hash, and sends the same selected pack/count/hash to both players. The host chooses each card using `SecureRandom`; clients can only request draw/throw. Card rarity selection uses configured weights; a card is uniform inside its selected rarity in the active pack. Power and game stats generated for Wikidata entries derive from a stable QID hash, are unrelated to canonical abilities/popularity, and are not represented as official character attributes.
