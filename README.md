# Duelora

Duelora is an offline-first local multiplayer game host for Android. The Android app creates a room on the local network and serves a self-contained Safari/Chrome client over HTTP; the first playable game is server-authoritative Tic-tac-toe.

## What works in this version

- Start and stop an HTTP/WebSocket room hosted on the Android phone.
- Invite devices on the same Wi-Fi or phone hotspot with a local IP URL and random room key.
- Join from a mobile browser without an account, installation, CDN, or Internet access.
- Join with a player name and avatar; up to eight guests can be present.
- Host starts a two-player round; the server validates turns and cells, pauses when a competitor disconnects, and stores scores for the room.
- Reconnect with the same browser storage to recover the player and score.

Only Tic-tac-toe is shown as playable. The rest of the requested catalogue, QR scanning/encoding, NSD discovery, tournaments, and persistent profiles are not implemented yet; they are not represented as available games.

## Build

The Android client intentionally uses plain Java and Android framework APIs so it can be built with the on-phone toolchain without Gradle or downloaded dependencies:

```sh
bash "$HOME/.agents/skills/android-app/setup-toolchain.sh"
bash "$HOME/.agents/skills/android-app/build-apk.sh" .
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
- [`PROGRESS.md`](PROGRESS.md)
