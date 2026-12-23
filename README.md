# Duelora

Duelora is an offline-first local multiplayer game host for Android. The Android app creates a room on the local network and serves a self-contained Safari/Chrome client over HTTP. It includes server-authoritative Tic-tac-toe, rock-paper-scissors, and a simultaneous character-card duel with selectable offline packs.

## What works in this version

- Start and stop an HTTP/WebSocket room hosted on the Android phone.
- Invite devices on the same Wi-Fi or phone hotspot with a local IP URL and random room key.
- Join from a mobile browser without an account, installation, CDN, or Internet access.
- Join with a player name and avatar; up to eight guests can be present.
- Host starts a two-player round; the server validates game actions, pauses when a competitor disconnects, and stores scores for the room.
- Card-duel draws, hidden throws, reveal, power resolution, and scoring are host-authoritative; both players share the host-selected pack and round limit.
- The match screen shows a compact battle log, supports card selection and swipe/press throwing, and provides tactile feedback on supported Android and browser devices.
- The host keeps the full catalog and SQLite-backed player collections. Browser guests request bounded pages rather than downloading the full catalog; browser profile persistence is local to that browser.
- Player profiles include starter cards, match/daily rewards, coins, packs, duplicate materials, deck building, and custom-deck battles. Profile backup/import is available for transfers.
- Hosts can install, export, update, and remove offline packs with the local package manager before building the app.
- Reconnect with the same browser storage to recover the player and score.

The rights holder authorized distribution of the 300 illustrated Duelora Original cards in this repository and APK. The bundled offline catalog contains 10,352 Wikidata entries plus 493 ARK creature entries whose pages were verified against the ARK Wiki. Three unverified ARK page titles (covering seven supplied card IDs) were excluded. ARK metadata is subject to CC BY-NC-SA 4.0 where lawfully licensable; this pack is not cleared for commercial redistribution. No ARK artwork is included because image rights were not established. Wikidata results are automated classification matches, not a human-verified census. Wikidata entries use symbolic Guardian illustrations with variant colors, crests and effects. All 177 ARK entries have distinct original animal, fantasy or symbolic illustrations shared across editions. Seven original seasons contain 108 cards; Duelora stats and powers are original game values, not canon.

Collections, profiles, and decks are implemented locally, but trading, missions, tournaments, rankings, and most requested minigames are not yet implemented. QR scanning/encoding and NSD discovery are also not implemented. See [`PROGRESS.md`](PROGRESS.md) for scope and device-test status.

See [`docs/CARD_CATALOG.md`](docs/CARD_CATALOG.md) for source limits, pack commands, deduplication, and image-rights handling.

## Build

The Android client intentionally uses plain Java and Android framework APIs so it can be built with the on-phone toolchain without Gradle or downloaded dependencies:

```sh
bash "$HOME/.agents/skills/android-app/setup-toolchain.sh"
bash ./build-apk.sh .
```

The APK is written to `build/app.apk`. A GitHub Actions workflow builds the APK and a project ZIP on pushes to `main` and creates a release when a `duelora-v*` tag is pushed.

For updateable GitHub releases, configure the repository Actions secrets `DUELORA_KEYSTORE_BASE64` and `DUELORA_KEY_PASSWORD` with a release keystore whose alias is `apps` (the store and key passwords must match). Keep a private backup of that key. Push-to-main APK artifacts use a temporary CI key and are not suitable for updating a previous release.

## Play locally

1. Install and open Duelora on the Android device that will host.
2. Connect all devices to the same Wi-Fi, or manually enable a phone hotspot and connect the other devices to it.
3. Tap **Crear sala local** and share the full invitation URL shown in the app. Do not remove its `?key=...` part.
4. Open that URL in Safari, Chrome, or another browser on each guest device and choose a name/avatar.
5. Once two players are connected, the host taps **Iniciar partida**.

The host and guests must be able to reach each other on the local network. Some guest Wi-Fi networks and hotspots enable client isolation; if the invitation does not load, disable that setting if available or use a different Wi-Fi/hotspot. The Android app does not change hotspot settings or open router ports.

The room is plain HTTP and is intended only for a trusted local network. Anyone who obtains the invitation URL can join, and other devices on that network may observe traffic. Do not use the game link on a public or untrusted network.

## Project docs

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- [`docs/MULTIPLAYER_PROTOCOL.md`](docs/MULTIPLAYER_PROTOCOL.md)
- [`docs/RESEARCH.md`](docs/RESEARCH.md)
- [`docs/CARD_CATALOG.md`](docs/CARD_CATALOG.md)
- [`PROGRESS.md`](PROGRESS.md)
