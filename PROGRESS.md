# Duelora progress

Last updated: v0.3.0

Repository: https://github.com/KoalaSan/Duelora

## Delivered
- [x] Native Android room host bound to one private local IPv4 interface.
- [x] Self-contained Safari/Chrome guest client served by the host.
- [x] HTTP + WebSocket transport with a random per-room key.
- [x] Server-authoritative Tic-tac-toe, rock-paper-scissors, and simultaneous character-card duel with host-selected pack/rounds.
- [x] Offline host catalog, pack manifest/hash generation, local pack manager, SQLite player collections, and paginated browser collection protocol.
- [x] Imported and deduplicated 10,352 Wikidata fictional-character QIDs into an offline, text-only playable pack.
- [x] Added 493 verified ARK creature cards (178 verified wiki pages); excluded seven cards for three unverified pages and included no ARK images.
- [x] Added local player inventory, starter cards, daily/match rewards, coins, packs, duplicate materials/crafting, deck editing, custom-deck battles, and profile backup/import.
- [x] Wikidata CC0 metadata importer; no character images fetched.
- [x] Original app icon, privacy/network guidance, architecture/protocol/research notes.
- [x] Public independent GitHub repository, source ZIP, GitHub Actions APK build, and APK artifact.

## Not yet implemented
- [ ] QR generation/scanning and NSD/mDNS room discovery.
- [ ] Native app join client; Android guests currently join in a browser.
- [ ] Trading, missions, tournaments, leaderboards, and most of the other requested games.
- [ ] Extended collection features such as badges, achievements, complete franchise-specific assets, and cross-device sync service.
- [ ] Persistent translations, themes, accessibility settings, and media catalogue.
- [ ] AAB packaging and a GitHub Release. Release publishing is wired to tags but requires a stable signing keystore configured as repository Actions secrets.
- [ ] Automated Android-to-Android, Android-to-iPhone, hotspot, latency, lifecycle, battery, and security integration tests.

## Verification
- Node guest-client tests: 4 passed; Python importer/package/catalog tests: 16 passed, including the combined 10,845-card catalog and ARK license/image checks.
- Android manifest/icon XML, catalog JSON, pack SHA-256 hashes, offline asset checks, and Git whitespace checks: passed.
- GitHub Actions run [51324780224](https://github.com/KoalaSan/Duelora/actions/runs/51324780224): successful; APK compiled, signed, verified by `apksigner`, and ZIP packaged.
- No v0.3.0 APK is available yet: local Java tools fail at JVM startup because executable memory pages cannot be marked in this environment. CI has not yet built this expansion.
- No physical-device or cross-network play tests have been run.
- The supplied 300-card assets remain license-unverified and archived locally outside the installable catalog and APK assets. The 10,352 count is based on automated Wikidata class matches; those classifications have not been manually audited, and no licensed character images are included.

## 0.3.1 · Isla de Duelora
Mapa nativo con selección de los cuatro modos, sala y acceso a la colección. Invitados con fondo local protegido por la clave de sala. 4 pruebas Node superadas. La JVM del teléfono falla al iniciar, compilación delegada a Actions. Pendiente comprobar en dispositivos.
