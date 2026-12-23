# Duelora progress

Last updated: 2026-12-23

## Delivered in v0.1.0
- [x] Native Android host UI and custom local IP/port invitation link.
- [x] Embedded, self-contained Safari/Chrome client served by the host.
- [x] HTTP + WebSocket transport with a random per-room key.
- [x] One playable game: server-authoritative two-player Tic-tac-toe, validated turns, room scores, and disconnect pause/reconnect.
- [x] Original app icon, privacy/network guidance, architecture/protocol/research notes.

## Not yet implemented
- [ ] QR generation/scanning and NSD/mDNS room discovery.
- [ ] A native app join client; Android guests can use the invitation in a browser.
- [ ] Additional minigames, game/mode selection, tournaments, long-term statistics, badges, and profiles.
- [ ] Persistent translations, themes, accessibility settings, and media catalogue.
- [ ] Automated Android-to-Android, Android-to-iPhone, hotspot, latency, and device lifecycle tests.
- [ ] APK/AAB output and GitHub repository/release publication.

## Verification state
- Source inspection and repository/license research completed.
- Node-based guest-client behavior and offline-asset tests pass.
- APK build was attempted after the on-phone Android toolchain setup. The environment's OpenJDK currently exits before starting (`Failed to mark memory page as executable - check if grsecurity/PaX is enabled`), so Java compilation and APK packaging could not yet be verified here.
- No physical-network/device tests have been run.
