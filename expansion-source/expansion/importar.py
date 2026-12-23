#!/usr/bin/env python3
"""Discover character metadata for local, human-reviewed Duelora catalog packs.

API access does not grant rights to redistribute franchise names, datasets, or images.
Images are never fetched; every output candidate stays non-playable until reviewed.
"""

import argparse
import hashlib
import json
import time
import urllib.error
import urllib.parse
import urllib.request

USER_AGENT = "DueloraCatalogImporter/0.2 (https://github.com/KoalaSan/Duelora)"
WIKIDATA_ENDPOINT = "https://query.wikidata.org/sparql"


def normalize(source, ident, name, category, source_url="", franchise="",
              metadata_license="unknown"):
    name = " ".join(str(name).split())
    source_id = str(ident)
    key = f"{source}:{source_id}"
    return {
        "id": key,
        "name": name,
        "category": category,
        "franchise": franchise,
        "source": source,
        "source_id": source_id,
        "source_url": source_url,
        "metadata_license": metadata_license,
        "image_url": None,
        "image_license": "not-provided",
        "rights_status": "metadata-cc0-image-not-provided"
        if metadata_license == "CC0-1.0" else "pending",
        "playable": False,
        "seed": hashlib.sha256(key.encode("utf-8")).hexdigest(),
    }


def fetch(url, accept="application/json"):
    request = urllib.request.Request(
        url,
        headers={"User-Agent": USER_AGENT, "Accept": accept},
    )
    for attempt in range(4):
        try:
            with urllib.request.urlopen(request, timeout=60) as response:
                return json.load(response)
        except (OSError, ValueError, urllib.error.HTTPError):
            if attempt == 3:
                raise
            time.sleep(min(16, 2 ** attempt))


def wikidata_page(offset, limit, language):
    query = f"""
SELECT ?item ?itemLabel (SAMPLE(?workLabel) AS ?workLabel) WHERE {{
  ?type wdt:P279 wd:Q95074.
  ?item wdt:P31 ?type.
  OPTIONAL {{ ?item wdt:P1441 ?work. }}
  SERVICE wikibase:label {{ bd:serviceParam wikibase:language "{language},en". }}
}}
GROUP BY ?item ?itemLabel
ORDER BY ?item
LIMIT {limit}
OFFSET {offset}
"""
    url = WIKIDATA_ENDPOINT + "?" + urllib.parse.urlencode(
        {"query": query, "format": "json"}
    )
    data = fetch(url, "application/sparql-results+json")
    rows = []
    for binding in data["results"]["bindings"]:
        uri = binding["item"]["value"]
        qid = uri.rsplit("/", 1)[-1]
        rows.append(normalize(
            "wikidata",
            qid,
            binding.get("itemLabel", {}).get("value", ""),
            "fictional-character",
            source_url=uri.replace("http://www.wikidata.org", "https://www.wikidata.org"),
            franchise=binding.get("workLabel", {}).get("value", ""),
            metadata_license="CC0-1.0",
        ))
    return rows


def wikidata_subclass_page(offset, limit, language):
    query = f"""
SELECT ?item (SAMPLE(?label) AS ?itemLabel) WHERE {{
  ?type wdt:P279 wd:Q95074.
  ?item wdt:P31 ?type.
  ?item rdfs:label ?label.
  FILTER(LANG(?label) = "{language}" || LANG(?label) = "en")
}}
GROUP BY ?item
ORDER BY ?item
LIMIT {limit}
OFFSET {offset}
"""
    url = WIKIDATA_ENDPOINT + "?" + urllib.parse.urlencode(
        {"query": query, "format": "json"}
    )
    data = fetch(url, "application/sparql-results+json")
    rows = []
    for binding in data["results"]["bindings"]:
        uri = binding["item"]["value"]
        qid = uri.rsplit("/", 1)[-1]
        rows.append(normalize(
            "wikidata",
            qid,
            binding.get("itemLabel", {}).get("value", ""),
            "fictional-character",
            source_url=f"https://www.wikidata.org/wiki/{qid}",
            metadata_license="CC0-1.0",
        ))
    return rows


def api_page(source, page_number):
    if source == "pokemon":
        data = fetch(
            f"https://pokeapi.co/api/v2/pokemon?limit=100&offset={(page_number - 1) * 100}"
        )
        return [
            normalize(source, row["url"].rstrip("/").split("/")[-1], row["name"],
                      "pokemon", row["url"])
            for row in data["results"]
        ]
    if source == "rick":
        data = fetch(f"https://rickandmortyapi.com/api/character?page={page_number}")
        return [
            normalize(source, row["id"], row["name"], "animation",
                      row["url"], "Rick and Morty")
            for row in data["results"]
        ]
    if source == "anime":
        data = fetch(f"https://api.jikan.moe/v4/top/characters?page={page_number}")
        return [
            normalize(source, row["mal_id"], row["name"], "anime", row["url"],
                      metadata_license="pending")
            for row in data["data"]
        ]
    raise ValueError(f"Unknown source: {source}")


def candidates(source, limit, language="es"):
    seen = set()
    if source in ("wikidata", "wikidata-subclasses"):
        page_size = min(100 if source == "wikidata-subclasses" else 500, limit)
        offset = 0
        while len(seen) < limit:
            page = wikidata_subclass_page if source == "wikidata-subclasses" else wikidata_page
            batch = page(offset, min(page_size, limit - len(seen)), language)
            if not batch:
                break
            for candidate in batch:
                if candidate["id"] not in seen and candidate["name"]:
                    seen.add(candidate["id"])
                    yield candidate
            offset += len(batch)
            if len(batch) < page_size:
                break
            time.sleep(2)
        return

    page_number = 1
    while len(seen) < limit:
        batch = api_page(source, page_number)
        if not batch:
            break
        for candidate in batch:
            if candidate["id"] not in seen and candidate["name"]:
                seen.add(candidate["id"])
                yield candidate
                if len(seen) >= limit:
                    break
        page_number += 1
        time.sleep(2 if source == "anime" else 0.5)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", choices=("wikidata", "wikidata-subclasses",
                                             "pokemon", "rick", "anime"),
                        required=True)
    parser.add_argument("--limit", type=int, default=100)
    parser.add_argument("--language", default="es")
    parser.add_argument("--out", default="candidates.jsonl")
    args = parser.parse_args()
    if args.limit < 1 or args.limit > 100_000:
        parser.error("--limit must be between 1 and 100000")
    if not args.language.isalpha() or len(args.language) > 8:
        parser.error("--language must be a short language tag")

    count = 0
    with open(args.out, "w", encoding="utf-8") as output:
        for candidate in candidates(args.source, args.limit, args.language):
            output.write(json.dumps(candidate, ensure_ascii=False) + "\n")
            count += 1
    print(f"Wrote {count} non-playable metadata candidates to {args.out}")
    print("Review source terms, cross-source identity, franchise attribution, and image rights before packaging.")


if __name__ == "__main__":
    main()
