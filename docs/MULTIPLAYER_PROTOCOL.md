# Local multiplayer protocol v1

Transport is WebSocket over the same HTTP origin: `ws://<host>:<port>/ws?key=<room-key>`. The room key is also required to fetch `/` and the local catalog endpoints; the Android host creates a new key for each room. Client text messages are JSON, limited to 4 KiB and 40 messages/second. Every client message carries a monotonically increasing `seq`; duplicates and out-of-order sequences are ignored.

## Client messages

- `{"type":"join","seq":1,"name":"Ada","avatar":0,"id":""}` joins a room. On reconnect, include the `id` from the last `welcome`.
- `{"type":"move","seq":2,"cell":4}` requests a move in cell 0–8. The server accepts it only if the sender is one of the selected competitors, it is their turn, the match is active, and the cell is empty.
- `{"type":"choice","seq":3,"choice":0}` selects rock, paper, or scissors (0–2). The server hides both choices until both players have chosen.
- `{"type":"draw","seq":4}` privately draws exactly one card for the sender. Duplicate draws return the same card.
- `{"type":"throw","seq":5}` commits the sender's private card. The server reveals both cards and resolves powers only after both players throw.
- `{"type":"ping","seq":3,"clientTime":123}` requests an RTT sample.

## Server messages

- `welcome`: assigned player `id` and room code.
- `state`: full roster and authoritative game state (`board`, `turn`, `winner`, `round`, `paused`, `over`). The board values are 0 empty, 1 X, 2 O.
- `private_card`: sent only to that player's WebSocket after draw/reconnect; contains their card only.
- `reveal`: both cards, score breakdown and round points, sent only after both throws.
- `error`: rejected/invalid join or action.
- `pong`: echoes sequence and client timestamp.

The host's native app starts a game and, for cards, selects an installed pack, match length (5/10/20), and randomizes the two online participants. A card draw is chosen by host `SecureRandom`, with configured rarity weights and uniform choice in that rarity. Card stats and power resolution run on the host. A card win awards 100 room points, a tie 50 each. Private cards are never included in room state. RPS hides choices until both selections arrive. Tic-tac-toe accepts only validated turn/cell updates. Scores reset when the room closes; persistent profiles and configurable bonuses are future work. If a selected player disconnects, the round pauses. Rejoining with the stored player ID restores the same participant and card state.

Catalog state includes a SHA-256 hash of card data, rarities, and installed-pack manifest plus the selected pool ID/count. Both players therefore use the host's same catalog snapshot for the match. Collection queries return at most 40 card rows at a time; the browser never downloads the complete catalog. Its IndexedDB cache contains only a small profile summary and is not authoritative. Profile backup/export transfers the player's sparse inventory and deck IDs as JSON; imports are validated against the host's current card IDs.

The host is authoritative for state and score, but local HTTP has no confidentiality or transport-level authentication beyond possession of the room key. Do not treat this protocol as suitable for public or untrusted networks.
