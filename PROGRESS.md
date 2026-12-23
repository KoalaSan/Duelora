# Duelora progress

Last updated: 2026-12-23 · v0.1.4

Repository: https://github.com/KoalaSan/Duelora

## Delivered
- [x] Native Android room host bound to one private local IPv4 interface.
- [x] Self-contained Safari/Chrome guest client served by the host.
- [x] HTTP + WebSocket transport with a random per-room key.
- [x] One playable game: server-authoritative two-player Tic-tac-toe, validated turns and cells, room scores, disconnect pause, and reconnect.
- [x] Original app icon, privacy/network guidance, architecture/protocol/research notes.
- [x] Public independent GitHub repository, source ZIP, GitHub Actions APK build, and APK artifact.

## Not yet implemented
- [ ] QR generation/scanning and NSD/mDNS room discovery.
- [ ] Native app join client; Android guests currently join in a browser.
- [ ] The other 49 games, tournaments/modes, persistent profiles/statistics, badges, and achievements.
- [ ] Persistent translations, themes, accessibility settings, and media catalogue.
- [ ] AAB packaging and a GitHub Release. Release publishing is wired to tags but requires a stable signing keystore configured as repository Actions secrets.
- [ ] Automated Android-to-Android, Android-to-iPhone, hotspot, latency, lifecycle, battery, and security integration tests.

## Verification
- Node guest-client tests: 2 passed (join/message flow and no external assets).
- Android manifest/icon XML and APK build-script syntax checks: passed.
- GitHub Actions run [51324780224](https://github.com/KoalaSan/Duelora/actions/runs/51324780224): successful; APK compiled, signed, verified by `apksigner`, and ZIP packaged.
- APK artifact downloaded to the local workspace at `build/app.apk` (not committed to the source repository).
- No physical-device or cross-network play tests have been run.
- The local OpenJDK in Buddy's Linux cannot initialize (`Failed to mark memory page as executable`); the APK was built by GitHub Actions instead.
