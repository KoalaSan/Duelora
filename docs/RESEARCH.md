# Technology and license research

Research date: 2026-12-23. Repository metadata was checked through the GitHub repository API; links point to the projects' upstream sources. Licenses below are the upstream SPDX identifiers returned by GitHub at research time. None of their source code is vendored into Duelora.

| Project | License | Relevance / decision |
|---|---|---|
| [Phaser](https://github.com/phaserjs/phaser) | MIT | Mature HTML5 game framework; unnecessary for the first turn-based board game, and bundling it would increase the offline payload. |
| [PixiJS](https://github.com/pixijs/pixijs) | MIT | WebGL/canvas renderer, not a game/network solution by itself; not needed yet. |
| [Ktor](https://github.com/ktorio/ktor) | Apache-2.0 | Kotlin server framework with HTTP/WebSocket support; unsuitable for the provided Java-only, no-Gradle build. |
| [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd) | BSD-3-Clause | Small embedded HTTP server candidate; external dependency not usable in the supplied build pipeline. |
| [Java-WebSocket](https://github.com/TooTallNate/Java-WebSocket) | MIT | Java WebSocket implementation candidate; not bundled to keep the current APK dependency-free. |
| [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform) | Apache-2.0 | Modern UI option, but the available Android skill explicitly restricts this build to framework Java (no AndroidX/Gradle). |
| [Now in Android](https://github.com/android/nowinandroid) | Apache-2.0 | Reference architecture/sample, not a compatible library for the constrained toolchain; no code copied. |
| [boardgame.io](https://github.com/boardgameio/boardgame.io) | MIT | Server-authoritative board-game framework; it requires a JavaScript server/runtime and a broader packaging setup than this minimal embedded host. |
| [ZXing](https://github.com/zxing/zxing) | Apache-2.0 | QR encode/decode library; not bundled yet because external dependencies are unsupported in the current build. |

Android Network Service Discovery is available through [`NsdManager`](https://developer.android.com/develop/connectivity/wifi/use-nsd) and is suitable for a later same-network discovery feature. The initial version deliberately uses a directly shareable IPv4 URL instead. Safari and modern browsers implement the [standard WebSocket API](https://developer.mozilla.org/en-US/docs/Web/API/WebSocket); the client avoids camera, Web Bluetooth, service workers, and other APIs with secure-context restrictions. Plain local HTTP/WebSocket is therefore used without relying on iOS-specific APIs, but is not encrypted.

### Collection and character metadata

- The PokeAPI v2 endpoint `https://pokeapi.co/api/v2/pokemon?limit=100` responds with 1,351 names and a pagination link (checked 2026-12-23). The old `https://pokeapi.co/docs/v2` page returned 404 during this check; the API endpoint itself was reachable. GitHub lists the PokeAPI server repository code as BSD-3-Clause, but that is not a license grant for Pokémon names, game data, characters, or images. Duelora's adapter therefore writes pending metadata candidates only; they are not added to the redistributable catalog.
- Wikidata structured metadata is CC0-1.0; the importer preserves QIDs and source URLs and fetches no images. Automated class matches require classification review, and CC0 metadata does not clear character art, trademarks, or underlying character rights.
- Commons image licenses and attribution apply per file, while depictions may have separate underlying character rights. No automated character image ingestion is enabled.
- `boardgame.io` (MIT) was considered for server-authoritative game state. It was not reused: its JavaScript server/runtime does not fit the app's dependency-free Java/Android build, and the card rules are compact enough to validate in the existing host.
- The collection store uses Android `SQLiteOpenHelper`, not Room: the provided build is plain Java with no Gradle/AndroidX dependency support. The SQLite schema keeps player-owned inventory separate from catalog assets.

The selected app license is MIT because the delivered implementation is original and currently has no vendored third-party source or runtime libraries. Android itself is supplied by the user's platform/build environment.
