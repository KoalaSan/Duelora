# Expansión de personajes existentes

The Python 3 importer uses only the standard library. Wikidata structured metadata is CC0; importing does not fetch pictures. The direct fictional-character class query produced 9,383 candidates, below 10,000. A separate query imports instances of its direct subclasses. Review both source classifications and deduplicate by Wikidata QID before claiming a verified character count.

```sh
python importar.py --source wikidata --limit 10000 --language es \
  --out ../data/wikidata-fictional-10000.jsonl
python importar.py --source wikidata-subclasses --limit 2000 --language es \
  --out ../data/wikidata-fictional-subclasses.jsonl
python build_pack.py --input ../data/wikidata-fictional-10000.jsonl \
  ../data/wikidata-fictional-subclasses.jsonl \
  --franchise "Multiverso Wikidata" --out ../../catalog-packs/multiverso-wikidata
python pack_manager.py rebuild --packs ../../catalog-packs \
  --assets ../../assets/cards/catalog
```

Wikidata's metadata license does not license images, and does not resolve trademark or character-rights questions. Imported cards are text-only; verify character classification and applicable rights before distributing. Jikan, AniList, TMDB, TVmaze, IGDB, PokeAPI, and other listed sources remain research leads only—API access does not imply redistribution rights. The unit tests run with `python -m unittest discover -s . -p 'test_*.py'`.
