# Architecture

## Components

- `MainActivity`: native Android host controls, local address display, and share-by-copy action. It binds the host to IPv4 addresses of the active device interfaces; the invitation is never `localhost`.
- `LocalGameServer`: Android `ServerSocket` listener bound to all local interfaces. It serves only `/`, `/health`, and `/ws`; the web client is packaged in `assets/index.html`.
- Web guest: responsive HTML/CSS/JavaScript with no external requests, fonts, images, libraries, or CDN. It uses standard WebSocket over the same local HTTP origin.
- Room authority: the Android host owns the roster, active two-player match, board, turns, disconnect pause, and per-room scores. Clients send intent (cell selection), never scores or board snapshots.

## Why these choices

The on-phone app build environment supports Java and Android framework APIs without Gradle or AndroidX. Therefore the host is native Android, while the guest UI is a locally served browser client; no third-party networking or game-engine library is bundled. The board games and text-first card duel need no large game engine and work with Safari's standard WebSocket API.

Ktor and Java-WebSocket are maintained, permissively licensed options for a conventional Gradle build, and NanoHTTPD is a small permissive HTTP-server option. They were not included because this project must build in the supplied no-Gradle toolchain. See [`RESEARCH.md`](RESEARCH.md).

## Network and lifecycle

The host requires a private IPv4 address on Wi-Fi/hotspot and binds only to that interface address (not every device interface). It listens on port 8080 and falls back to an OS-assigned port on the same address if occupied. Guest devices use the displayed IPv4 address and random room key. Internet access, accounts, remote servers, and port forwarding are not required. The server is closed when its host activity is destroyed or the host taps **Cerrar sala**; Android may also terminate the process under memory pressure.

The server is plain HTTP on a trusted LAN. The room key reduces accidental room entry, not eavesdropping or hostile access from the same network. The current version has no TLS, network-interface allowlist, service discovery, or per-player moderator tools.

## Concurrency and bounds

The server caps open HTTP/WebSocket sockets at 16, room members at 8, incoming text messages at 4 KiB, and client messages at 40 per second. Room/game mutations are serialized on a single lock. Each new invitation gets a random room key; each player gets a random opaque identifier which the browser stores locally for reconnect.
