# Local multiplayer protocol v1

Transport is WebSocket over the same HTTP origin: `ws://<host>:<port>/ws?key=<room-key>`. The room key is also required to fetch `/`; the Android host creates a new key for each room. Client text messages are JSON, limited to 4 KiB and 40 messages/second. Every client message carries a monotonically increasing `seq`; duplicates and out-of-order sequences are ignored.

## Client messages

- `{"type":"join","seq":1,"name":"Ada","avatar":0,"id":""}` joins a room. On reconnect, include the `id` from the last `welcome`.
- `{"type":"move","seq":2,"cell":4}` requests a move in cell 0–8. The server accepts it only if the sender is one of the selected competitors, it is their turn, the match is active, and the cell is empty.
- `{"type":"ping","seq":3,"clientTime":123}` requests an RTT sample.

## Server messages

- `welcome`: assigned player `id` and room code.
- `state`: full roster and authoritative game state (`board`, `turn`, `winner`, `round`, `paused`, `over`). The board values are 0 empty, 1 X, 2 O.
- `error`: rejected/invalid join or action.
- `pong`: echoes sequence and client timestamp.

The host's native app starts a round. It selects two online participants, randomly assigns the first turn and broadcasts state. A win awards 100 room points; a draw awards 50 to each competitor. Scores reset when the room closes; persistent profiles and configurable bonuses are future work. If a selected player disconnects, the round pauses. Rejoining with the stored player ID restores the same participant; the round resumes when both are online.

The host is authoritative for state and score, but local HTTP has no confidentiality or transport-level authentication beyond possession of the room key. Do not treat this protocol as suitable for public or untrusted networks.
