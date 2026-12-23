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

The selected app license is MIT because the delivered implementation is original and currently has no vendored third-party source or runtime libraries. Android itself is supplied by the user's platform/build environment.
