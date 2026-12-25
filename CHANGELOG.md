# Changelog

## 0.12.0
- Redesigned the in-match hand as a larger poker-style fan of five cards with flat, non-glazed art.
- Added visible ATK/DEF text on hand cards and larger opponent card backs that stay hidden until both players play.
- Kept tap-to-select for individual cards from the hand/deck, swipe-up launch animations, and launch of any selected mazo card.
- Added an in-match battle log for selections, throws, and round results.
- Added tactile feedback for card selection and throws on supported devices.
- Added Escape handling for the expanded card viewer and preserved keyboard/button controls.
- Updated release metadata and combat polishing for Android, Safari, and Chrome.

## 0.3.0
- Added a persistent local collection, rewards, coin packs, crafting, deck building, deck battles, and profile backup/import.
- Added the verified, text-only ARK creature pack and merged 493 cards into the offline host catalog.
- Kept unverified ARK creature pages out of the catalog and omitted all ARK artwork.

## 0.2.0
- Added a server-authoritative simultaneous character-card duel and text-first offline franchise packs.
- Added local pack import/export/update/removal, deduplication, browser IndexedDB downloads, and a Wikidata metadata importer.
- Kept unverified supplied art clearly marked; imported Wikidata cards contain no character images.

## 0.1.4
- Added a standalone Android APK build script for local and GitHub Actions builds.

## 0.1.3
- Restrict fallback interface selection to private IPv4 addresses.

## 0.1.2
- Bind the room server only to the selected private local IPv4 interface.

## 0.1.1
- Added automated guest-client behavior and offline-resource checks.
- Added GitHub Actions packaging and stable-key release configuration.

## 0.1.0
- Added a native Android room host with a local HTTP/WebSocket server.
- Added the self-contained mobile web guest client and server-authoritative Tic-tac-toe.
- Added local score tracking, reconnect recovery, a room invitation key, and offline-network guidance.
