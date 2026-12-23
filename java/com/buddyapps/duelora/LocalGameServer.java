package com.buddyapps.duelora;

import android.content.res.AssetManager;
import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.Semaphore;

final class LocalGameServer {
    interface Listener {
        void onRoomUpdate(int online, int total, String message);
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
        }
        return result.toString();
    }

    private static final String WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final int MAX_CLIENTS = 8;
    private static final int MAX_MESSAGE_BYTES = 4096;
    private final AssetManager assets;
    private final CollectionStore collectionStore;
    private final Listener listener;
    private final InetAddress bindAddress;
    private final Object roomLock = new Object();
    private final Map<String, Player> players = new LinkedHashMap<>();
    private final Map<String, String> packNames = new LinkedHashMap<>();
    private final Map<String, Integer> packCounts = new LinkedHashMap<>();
    private final Map<String, CardGameRules.Card> cardsById = new LinkedHashMap<>();
    private final Map<String, List<CardGameRules.Card>> cardsByRarity = new HashMap<>();
    private final Map<String, Integer> rarityWeights = new LinkedHashMap<>();
    private final Map<String, String> selectedDecks = new HashMap<>();
    private final List<List<CardGameRules.Card>> battleDecks = new ArrayList<>();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final SecureRandom random = new SecureRandom();
    private final Semaphore connectionSlots = new Semaphore(16);
    private final String roomKey = randomCode();
    private String catalogHash = "";
    private ServerSocket serverSocket;
    private int port;
    private boolean gameStarted;
    private boolean gameOver;
    private boolean paused;
    private String gameType = "cards-deck";
    final String hostKey = randomToken();
    private final android.content.SharedPreferences owner;
    private String ownerId;
    private static final String CPU="training";
    private boolean practice(){return bindAddress.isLoopbackAddress();}
    private void addOpponent(){
        Player cpu=new Player(CPU);
        cpu.name="Nova · CPU";
        cpu.avatar=3;
        cpu.online=true;
        players.put(CPU,cpu);
        selectedDecks.put(CPU,CPU);
    }
    private int matchNumber;
    private int[] board = new int[9];
    private int[] rpsChoices = {-1, -1};
    private CardGameRules.Card[] roundCards = new CardGameRules.Card[2];
    private final CardGameRules.Hand[] hands={new CardGameRules.Hand(),new CardGameRules.Hand()};
    private final int[] playedSlot={-1,-1};
    private boolean handMode(){return crownMode() || "cards-deck".equals(gameType);}
    private boolean[] hasDrawn = new boolean[2];
    private boolean[] hasThrown = new boolean[2];
    private boolean roundComplete;
    private String[] gamePlayers = new String[2];
    private String turnId;
    private String winnerId;
    private int round;
    private int roundsPerMatch = 5;
    private int[] crowns=new int[2];
    private boolean crownMode(){return "cards-crowns".equals(gameType);}
    private String activePack = "*";
    private int lastLuckFirst;
    private int lastLuckSecond;
    private CardGameRules.Result lastCardResult;

    LocalGameServer(Context context, AssetManager assets, Listener listener, InetAddress bindAddress)
            throws IOException, JSONException {
        this.assets = assets;
        owner=context.getSharedPreferences("duelora-owner",android.content.Context.MODE_PRIVATE);
        this.listener = listener;
        this.bindAddress = bindAddress;
        this.collectionStore = new CollectionStore(context);
        battleDecks.add(new ArrayList<>());
        battleDecks.add(new ArrayList<>());
        loadCards();
    }

    void start() throws IOException {
        serverSocket = new ServerSocket();
        try {
            serverSocket.bind(new InetSocketAddress(bindAddress, 8080), 32);
        } catch (BindException occupied) {
            serverSocket.bind(new InetSocketAddress(bindAddress, 0), 32);
        }
        port = serverSocket.getLocalPort();
        running.set(true);
        Thread acceptThread = new Thread(this::acceptLoop, "duelora-http");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    int getPort() {
        return port;
    }

    String getRoomKey() {
        return roomKey;
    }

    void startGame(String requestedType, int requestedRounds, String requestedPack) {
        synchronized (roomLock) {
            if (!"ttt".equals(requestedType) && !"rps".equals(requestedType)
                    && !"cards-crowns".equals(requestedType) && !"cards".equals(requestedType) && !"cards-deck".equals(requestedType)) {
                notifyRoom("Ese juego no está disponible.");
                return;
            }
            if (!"*".equals(requestedPack) && !packNames.containsKey(requestedPack)) {
                notifyRoom("Ese paquete no está instalado en el anfitrión.");
                return;
            }
            if (!"ttt".equals(requestedType) && gameStarted && !gameOver
                    && !roundComplete) {
                notifyRoom("La ronda debe terminar antes de iniciar la siguiente.");
                return;
            }
            if ("ttt".equals(requestedType) && gameStarted && !gameOver) {
                notifyRoom("Termina la partida actual antes de reiniciarla.");
                return;
            }
            List<Player> ready = onlinePlayers();
            if ("cards-deck".equals(requestedType)) {
                List<Player> deckReady = new ArrayList<>();
                for (Player player : ready) {
                    if (selectedDecks.containsKey(player.id)) deckReady.add(player);
                }
                ready = deckReady;
            }
            if (ready.size() < 2) {
                notifyRoom("Se necesitan dos jugadores conectados"
                        + ("cards-deck".equals(requestedType)
                        ? " con un mazo seleccionado." : " para empezar."));
                return;
            }
            boolean nextCardRound = !("ttt".equals(requestedType)) && gameStarted
                    && requestedType.equals(gameType) && !gameOver && roundComplete
                    && (crownMode() || round < roundsPerMatch) && requestedPack.equals(activePack);
            if (nextCardRound) {
                round++;
            } else {
                Player first = ready.contains(players.get(ownerId)) ? players.get(ownerId) : ready.get(random.nextInt(ready.size()));
                Player second = ready.get(0) == first ? ready.get(1) : ready.get(0);
                if ("cards-deck".equals(requestedType)) {
                    String firstDeck = selectedDecks.get(first.id);
                    String secondDeck = selectedDecks.get(second.id);
                    if (firstDeck == null || secondDeck == null) {
                        notifyRoom("Ambos jugadores deben seleccionar un mazo de colección.");
                        return;
                    }
                    try {
                        JSONArray firstIds = collectionStore.deckCards(first.id, firstDeck);
                        JSONArray secondIds = CPU.equals(second.id) ? firstIds : collectionStore.deckCards(second.id, secondDeck);
                        if (!CollectionStore.isDeckSize(firstIds.length())
                                || !CollectionStore.isDeckSize(secondIds.length())) {
                            notifyRoom("Un mazo seleccionado ya no es válido.");
                            return;
                        }
                        battleDecks.set(0, resolveDeck(firstIds));
                        battleDecks.set(1, resolveDeck(secondIds));
                    } catch (JSONException | IllegalArgumentException invalidDeck) {
                        Log.e("DueloraServer", "Selected deck data is invalid", invalidDeck);
                        notifyRoom("No se pudieron cargar los mazos; vuelve a elegirlos.");
                        return;
                    }
                } else {
                    battleDecks.get(0).clear();
                    battleDecks.get(1).clear();
                }
                gamePlayers = new String[]{first.id, second.id};
                for(int i=0;i<2;i++) hands[i].reset(battleDecks.get(i));
                matchNumber++;
                crowns=new int[2];
                gameType = requestedType;
                activePack = requestedPack;
                roundsPerMatch = requestedRounds == 10 || requestedRounds == 20
                        ? requestedRounds : 5;
                round = 1;
            }
            if (isCardGame()
                    && cardsForPack(activePack).isEmpty()) {
                notifyRoom("El paquete seleccionado no contiene cartas utilizables.");
                return;
            }
            board = new int[9];
            rpsChoices = new int[]{-1, -1};
            roundCards = new CardGameRules.Card[2];
            hasDrawn = new boolean[2];
            hasThrown = new boolean[2];
            roundComplete = false;
            lastCardResult = null;
            gameStarted = true;
            gameOver = false;
            paused = false;
            winnerId = null;
            turnId = "ttt".equals(gameType)
                    ? gamePlayers[random.nextBoolean() ? 0 : 1] : null;
            if(handMode()){
                for(int i=0;i<2;i++){
                    playedSlot[i]=-1;
                    if(crownMode()){
                        while(hands[i].held.size()<5) hands[i].held.add(randomCard());
                    }else hands[i].refill(random);
                    hasDrawn[i]=true;
                }
            }
            if(practice()){
                if("ttt".equals(gameType)) turnId=ownerId;
                if("rps".equals(gameType)) rpsChoices[1]=random.nextInt(3);
                if(isCardGame()){
                    if(handMode()){
                        playedSlot[1]=random.nextInt(hands[1].held.size());
                        roundCards[1]=hands[1].play(playedSlot[1]);
                    }else roundCards[1]=randomCard();
                    hasDrawn[1]=hasThrown[1]=true;
                }
            }
            String notice;
            if ("ttt".equals(gameType)) {
                notice = "¡Tres en raya! " + playerName(turnId) + " empieza.";
            } else if ("rps".equals(gameType)) {
                notice = "¡Piedra, papel o tijera! Elegid a la vez.";
            } else if ("cards-deck".equals(gameType)) {
                notice = "Mazo barajado · ronda " + round + " de " + roundsPerMatch + ". Sacad una carta.";

            } else {
                notice = "Ronda " + round + " de " + roundsPerMatch + ". Sacad una carta.";
            }
            broadcastState(handMode()?"Elige una de tus cinco cartas y lánzala.":notice);
            if(handMode()) for(int i=0;i<2;i++) sendHand(players.get(gamePlayers[i]).connection,i);
        }
    }

    boolean isAwaitingNextRound() {
        synchronized (roomLock) {
            return gameStarted && roundComplete && !gameOver
                    && (isCardGame() || "rps".equals(gameType));
        }
    }

    void stop() {
        if (running.compareAndSet(true, false)) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }
        synchronized (roomLock) {
            for (Player player : players.values()) {
                if (player.connection != null) {
                    player.connection.close();
                    player.connection = null;
                }
            }
            players.clear();
            selectedDecks.clear();
        }
        collectionStore.close();
    }

    private void acceptLoop() {
        while (running.get()) {
            try {
                Socket socket = serverSocket.accept();
                if (!connectionSlots.tryAcquire()) {
                    writeHttp(socket.getOutputStream(), 503, "Busy", "Room is busy.");
                    socket.close();
                    continue;
                }
                socket.setTcpNoDelay(true);
                Thread thread = new Thread(() -> {
                    try {
                        handle(socket);
                    } finally {
                        connectionSlots.release();
                    }
                }, "duelora-client");
                thread.setDaemon(true);
                thread.start();
            } catch (IOException e) {
                if (running.get()) {
                    notifyRoom("La conexión local se interrumpió: " + e.getMessage());
                }
            }
        }
    }

    private void handle(Socket socket) {
        Client client = null;
        try {
            client = new Client(socket);
            socket.setSoTimeout(15000);
            InputStream in = socket.getInputStream();
            OutputStream out = socket.getOutputStream();
            String request = readLine(in);
            if (request == null) {
                return;
            }
            Map<String, String> headers = new LinkedHashMap<>();
            String line;
            int headerBytes = request.length();
            int headerCount = 0;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                headerBytes += line.length();
                if (headerBytes > 16384 || ++headerCount > 40) {
                    throw new IOException("HTTP headers exceed the room limit.");
                }
                int colon = line.indexOf(':');
                if (colon > 0) {
                    headers.put(line.substring(0, colon).trim().toLowerCase(),
                            line.substring(colon + 1).trim());
                }
            }
            String[] parts = request.split(" ");
            if (parts.length < 2) {
                writeHttp(out, 400, "Bad Request", "Malformed request.");
                return;
            }
            String path = parts[1].split("\\?", 2)[0];
            String method = parts[0];
            if ("websocket".equalsIgnoreCase(headers.get("upgrade"))) {
                String key = queryValue(parts[1], "key");
                if (!"/ws".equals(path) || !roomKey.equals(key)
                        || headers.get("sec-websocket-key") == null) {
                    writeHttp(out, 403, "Forbidden", "Invalid room invitation.");
                    return;
                }
                String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                        .digest((headers.get("sec-websocket-key") + WS_GUID)
                                .getBytes(StandardCharsets.US_ASCII)));
                String response = "HTTP/1.1 101 Switching Protocols\r\n"
                        + "Upgrade: websocket\r\nConnection: Upgrade\r\n"
                        + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n";
                out.write(response.getBytes(StandardCharsets.US_ASCII));
                out.flush();
                client.run(in);
                return;
            }
            if ("POST".equals(method)) {
                if (!"/profile/import".equals(path)
                        || !roomKey.equals(queryValue(parts[1], "key"))) {
                    writeHttp(out, 404, "Not Found", "Not found.");
                    return;
                }
                String playerId = queryValue(parts[1], "player");
                String profileToken = queryValue(parts[1], "token");
                String lengthValue = headers.get("content-length");
                int length;
                try {
                    length = Integer.parseInt(lengthValue == null ? "" : lengthValue);
                } catch (NumberFormatException invalidLength) {
                    writeHttp(out, 411, "Length Required", "A valid content length is required.");
                    return;
                }
                if (!isPlayerId(playerId) || !isAuthorizedPlayer(playerId, profileToken)
                        || length < 2 || length > 2 * 1024 * 1024) {
                    writeHttp(out, 400, "Bad Request", "Invalid player or profile size.");
                    return;
                }
                byte[] body = readExactly(in, length);
                try {
                    JSONObject backup = new JSONObject(new String(body, StandardCharsets.UTF_8));
                    collectionStore.importProfile(playerId, backup, cardsById);
                } catch (JSONException | IllegalArgumentException invalidBackup) {
                    writeHttp(out, 400, "Bad Request", "Profile backup is invalid: "
                            + invalidBackup.getMessage());
                    return;
                }
                writeHttp(out, 200, "OK", "{\"status\":\"imported\"}");
                return;
            }
            if (!"GET".equals(method)) {
                writeHttp(out, 405, "Method Not Allowed", "Only GET and profile import are supported.");
                return;
            }
            if ("/health".equals(path)) {
                writeHttp(out, 200, "OK", "{\"status\":\"ok\"}");
                return;
            }
            if (!roomKey.equals(queryValue(parts[1], "key"))) {
                writeHttp(out, 403, "Forbidden", "Use the full Duelora invitation link.");
                return;
            }
            if (path.matches("/profile/[A-Za-z0-9_-]{16,48}\\.json")) {
                String playerId = path.substring("/profile/".length(), path.length() - 5);
                if (!isAuthorizedPlayer(playerId, queryValue(parts[1], "token"))) {
                    writeHttp(out, 404, "Not Found", "Player profile not found.");
                    return;
                }
                JSONObject backup = collectionStore.exportProfile(playerId);
                byte[] data = backup.toString().getBytes(StandardCharsets.UTF_8);
                if (data.length > 2 * 1024 * 1024) {
                    writeHttp(out, 413, "Payload Too Large", "Profile backup exceeds 2 MiB.");
                    return;
                }
                writeHttpBytes(out, 200, "OK", "application/json; charset=utf-8", data);
                return;
            }
            String assetPath;
            String contentType;
            if ("/".equals(path)) {
                assetPath = "index.html";
                contentType = "text/html; charset=utf-8";
            } else if(path.matches("/art/(heroes|wild|legends|terra|ocean|myths|relics|streets|guardians)/(0|[1-9][0-9]?)")){
                byte[] image=illustration(path.substring(5));
                if(image==null) writeHttp(out,404,"Not Found","Unknown portrait.");
                else writeHttpBytes(out,200,"OK","image/jpeg",image);
                return;
            } else if ("/duel.png".equals(path)) {
                assetPath = "duel.png";
                contentType = "image/png";
            } else if ("/island.png".equals(path)) {
                assetPath = "island.png";
                contentType = "image/png";
            } else if ("/rarities.json".equals(path)) {
                assetPath = "cards/catalog/rarities.json";
                contentType = "application/json; charset=utf-8";
            } else if ("/packs.json".equals(path)) {
                assetPath = "cards/catalog/packs.json";
                contentType = "application/json; charset=utf-8";
            } else if (path.matches("/cards/C[0-9]{3}\\.svg")) {
                String cardId = path.substring("/cards/".length(), path.length() - 4);
                if (!cardsById.containsKey(cardId)) {
                    writeHttp(out, 404, "Not Found", "Card art not found.");
                    return;
                }
                assetPath = "cards/" + cardId + ".svg";
                contentType = "image/svg+xml; charset=utf-8";
            } else {
                writeHttp(out, 404, "Not Found", "Not found.");
                return;
            }
            byte[] page;
            try (InputStream asset = assets.open(assetPath)) {
                page = readFully(asset, 4 * 1024 * 1024);
            }
            writeHttpBytes(out, 200, "OK", contentType, page);
        } catch (Exception e) {
            Log.w("DueloraServer", "Client request failed (" + e.getClass().getSimpleName() + ")");
        } finally {
            if (client != null) {
                client.close();
            }
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void handleMessage(Client client, String raw) {
        if (raw.length() > MAX_MESSAGE_BYTES) {
            client.close();
            return;
        }
        try {
            JSONObject message = new JSONObject(raw);
            int seq = message.optInt("seq", -1);
            if (seq < 0 || seq <= client.lastSeq) {
                return;
            }
            client.lastSeq = seq;
            if (!client.allowMessage()) {
                client.close();
                return;
            }
            String type = message.optString("type", "");
            if ("ping".equals(type)) {
                client.send(new JSONObject().put("type", "pong").put("seq", seq)
                        .put("clientTime", message.optLong("clientTime", 0)));
                return;
            }
            synchronized (roomLock) {
                if(!running.get()) return;
                if ("join".equals(type)) {
                    if (client.id != null) {
                        client.send(error("Este navegador ya está unido a la sala."));
                        return;
                    }
                    join(client, message);
                    return;
                }
                if (client.id == null) {
                    return;
                }
                if ("host_start".equals(type)) {
                    if(!client.host){ client.send(error("Solo el anfitrión puede iniciar.")); return; }
                    if(gameStarted && !gameOver){
                        if(!roundComplete || paused){ client.send(error("Termina la ronda actual.")); return; }
                        startGame(gameType,roundsPerMatch,activePack);
                    } else {
                        String mode=message.optString("mode","cards-deck");
                        if("cards-deck".equals(mode) && !selectedDecks.containsKey(client.id)){
                            client.send(error("Equipa primero tu mazo."));return;
                        }
                        startGame(mode,message.optInt("rounds",5),
                            ("cards".equals(mode)||"cards-crowns".equals(mode))?message.optString("pack","*"):"*");
                    }
                } else if ("move".equals(type)) {
                    move(client, message.optInt("cell", -1));
                } else if ("choice".equals(type)) {
                    choose(client, message.optInt("choice", -1));
                } else if ("draw".equals(type)) {
                    drawCard(client);
                } else if ("throw".equals(type)) {
                    throwCard(client,message);
                } else if ("collection_page".equals(type)) {
                    sendCollectionPage(client, message);
                } else if ("claim_daily".equals(type)) {
                    claimDaily(client);
                } else if ("open_pack".equals(type)) {
                    openPack(client, message.optString("pack", "*"),
                            Math.max(1, Math.min(10, message.optInt("count", 1))));
                } else if ("craft_card".equals(type)) {
                    craftCard(client, message.optString("cardId", ""));
                } else if ("favorite_card".equals(type)) {
                    favoriteCard(client, message);
                } else if ("save_deck".equals(type)) {
                    saveDeck(client, message);
                } else if ("delete_deck".equals(type)) {
                    deleteDeck(client, message.optString("deckId", ""));
                } else if ("select_deck".equals(type)) {
                    selectDeck(client, message.optString("deckId", ""));
                } else if ("list_decks".equals(type)) {
                    sendDecks(client);
                } else if ("auto_deck".equals(type)) {
                    suggestDeck(client, message.optInt("size", 10),
                            Math.max(1, Math.min(4, message.optInt("maxDuplicates", 2))));
                } else if ("profile".equals(type)) {
                    sendProfile(client);
                    sendDecks(client);
                }
            }
        } catch (JSONException e) {
            client.close();
        }
    }

    private void join(Client client, JSONObject message) throws JSONException {
        String name = sanitizeName(message.optString("name", ""));
        if (name.isEmpty()) {
            client.send(new JSONObject().put("type", "error").put("message",
                    "Escribe un nombre de entre 1 y 18 caracteres."));
            return;
        }
        String requestedId = message.optString("id", "");
        client.host=hostKey.equals(message.optString("host",""))
                && client.socket.getInetAddress().equals(bindAddress);
        if(practice() && !client.host){ client.close(); return; }
        String token=message.optString("profileToken","");
        if(client.host && owner.contains("id")){
            requestedId=owner.getString("id","");
            token=owner.getString("token","");
        }
        Player player = players.get(requestedId);
        if (player != null && !collectionStore.authenticate(
                player.id, token)) {
            player = null;
        }
        if (player == null && players.size() >= MAX_CLIENTS) {
            client.send(new JSONObject().put("type", "error").put("message",
                    "La sala está llena (máximo 8 jugadores)."));
            client.close();
            return;
        }
        if (player == null) {
            String stableId = isPlayerId(requestedId)
                    && collectionStore.authenticate(requestedId,
                    token) ? requestedId : randomToken();
            player = new Player(stableId);
            players.put(player.id, player);
            collectionStore.createProfile(player.id, new ArrayList<>(cardsById.values()), random);
        }
        if (player.connection != null && player.connection != client) {
            player.connection.close();
        }
        player.name = name;
        player.avatar = Math.max(0, Math.min(7, message.optInt("avatar", 0)));
        player.online = true;
        player.connection = client;
        client.id = player.id;
        if(client.host){
            ownerId=player.id;
            if(practice() && !players.containsKey(CPU)) addOpponent();
            owner.edit().putString("id",ownerId)
                .putString("token",collectionStore.profileToken(ownerId)).apply();
        }
        client.send(new JSONObject().put("type", "welcome").put("id", player.id)
                .put("room", roomKey).put("host",client.host)
                .put("profileToken", collectionStore.profileToken(player.id)));
        client.send(new JSONObject().put("type", "profile_update")
                .put("profile", collectionStore.profile(player.id, cardsById.size())));
        client.send(new JSONObject().put("type", "decks")
                .put("decks", collectionStore.decks(player.id))
                .put("selected", selectedDecks.get(player.id)));
        int index = gamePlayerIndex(player.id);
        if (paused && isGamePlayer(player.id)) {
            paused = !gamePlayerOnline();
        }
        broadcastState(player.name + " se ha unido.");
        if (isCardGame() && index >= 0 && hasDrawn[index] && !roundComplete) {
            if(handMode()) sendHand(client,index);
            else client.send(new JSONObject().put("type", "private_card")
                    .put("round", round).put("card", cardJson(roundCards[index])));
        }
        if (isCardGame() && index >= 0 && roundComplete && lastCardResult != null) {
            sendReveal(client);
        }
        notifyRoom(player.name + " se ha unido a la sala.");
    }

    private void move(Client client, int cell) throws JSONException {
        if (!"ttt".equals(gameType) || !gameStarted || gameOver || paused
                || !client.id.equals(turnId)
                || cell < 0 || cell >= board.length || board[cell] != 0
                || !isGamePlayer(client.id)) {
            client.send(error("Movimiento no válido o no es tu turno."));
            return;
        }
        board[cell] = client.id.equals(gamePlayers[0]) ? 1 : 2;
        if(practice() && winner()==0 && !isDraw()){
            List<Integer> free=new ArrayList<>();
            for(int i=0;i<board.length;i++) if(board[i]==0) free.add(i);
            board[free.get(random.nextInt(free.size()))]=2;
        }
        int winner = winner();
        if (winner != 0) {
            gameOver = true;
            roundComplete = true;
            winnerId = winner == 1 ? gamePlayers[0] : gamePlayers[1];
            players.get(winnerId).score += 100;
            awardRound(winnerId);
            broadcastState(playerName(winnerId) + " gana esta ronda · +100 puntos.");
        } else if (isDraw()) {
            gameOver = true;
            roundComplete = true;
            players.get(gamePlayers[0]).score += 50;
            players.get(gamePlayers[1]).score += 50;
            awardRound(null);
            broadcastState("Empate · +50 puntos para cada jugador.");
        } else {
            turnId = practice() ? ownerId : client.id.equals(gamePlayers[0]) ? gamePlayers[1] : gamePlayers[0];
            broadcastState("Turno de " + playerName(turnId) + ".");
        }
    }

    private void choose(Client client, int choice) throws JSONException {
        int playerIndex = gamePlayerIndex(client.id);
        if (!"rps".equals(gameType) || !gameStarted || gameOver || paused
                || playerIndex < 0 || choice < 0 || choice > 2
                || rpsChoices[playerIndex] != -1) {
            client.send(error("Elección no válida para esta ronda."));
            return;
        }
        rpsChoices[playerIndex] = choice;
        if (rpsChoices[0] == -1 || rpsChoices[1] == -1) {
            broadcastState(playerName(client.id) + " ya ha elegido; esperando al rival.");
            return;
        }
        int result = (rpsChoices[0] - rpsChoices[1] + 3) % 3;
        roundComplete = true;
        gameOver = round >= roundsPerMatch;
        if (result == 0) {
            players.get(gamePlayers[0]).score += 50;
            players.get(gamePlayers[1]).score += 50;
            awardRound(null);
            broadcastState("Empate · +50 puntos para cada jugador.");
        } else {
            winnerId = result == 1 ? gamePlayers[0] : gamePlayers[1];
            players.get(winnerId).score += 100;
            awardRound(winnerId);
            broadcastState(playerName(winnerId) + " gana · +100 puntos.");
        }
    }

    private void sendHand(Client client,int index){
        if(client==null) return;
        try{
            JSONArray cards=new JSONArray();
            for(CardGameRules.Card card:hands[index].held) cards.put(cardJson(card));

            client.send(new JSONObject().put("type","private_hand").put("cards",cards)
                .put("round",round).put("match",matchNumber).put("played",playedSlot[index]));
        }catch(JSONException e){Log.e("DueloraServer","Unable to encode player hand",e);}
    }

    private void drawCard(Client client) throws JSONException {
        int index = gamePlayerIndex(client.id);
        if (!isCardGame() || !gameStarted || gameOver || paused || index < 0) {
            client.send(error("No puedes sacar una carta ahora."));
            return;
        }
        if(handMode()){ sendHand(client,index); return; }
        if (hasDrawn[index]) {
            client.send(new JSONObject().put("type", "private_card")
                    .put("round", round).put("card", cardJson(roundCards[index])));
            return;
        }
        roundCards[index] = "cards-deck".equals(gameType)
                ? battleDecks.get(index).get((round - 1) % battleDecks.get(index).size())
                : randomCard();
        hasDrawn[index] = true;
        client.send(new JSONObject().put("type", "private_card")
                .put("round", round).put("card", cardJson(roundCards[index])));
        broadcastState(playerName(client.id) + " ha sacado su carta.");
    }

    private void throwCard(Client client,JSONObject request) throws JSONException {
        int index = gamePlayerIndex(client.id);
        if (!isCardGame() || !gameStarted || gameOver || paused
                || index < 0 || !hasDrawn[index] || hasThrown[index]) {
            client.send(error("Primero saca tu carta y lánzala una sola vez."));
            return;
        }
        if(handMode()){
            int slot=request.optInt("slot",-1);
            if(request.optInt("round",-1)!=round || request.optInt("match",-1)!=matchNumber
                    || slot<0 || slot>=hands[index].held.size()){
                client.send(error("La mano ha cambiado. Selecciona de nuevo."));return;
            }
            playedSlot[index]=slot;
            roundCards[index]=hands[index].play(slot);
        }
        hasThrown[index] = true;
        if (!hasThrown[0] || !hasThrown[1]) {
            broadcastState(playerName(client.id) + " ha lanzado; esperando al rival.");
            return;
        }
        lastLuckFirst = random.nextInt(501);
        lastLuckSecond = random.nextInt(501);
        lastCardResult = CardGameRules.resolve(roundCards[0], roundCards[1],
                lastLuckFirst, lastLuckSecond);
        players.get(gamePlayers[0]).score += lastCardResult.firstPoints;
        players.get(gamePlayers[1]).score += lastCardResult.secondPoints;
        awardRound(lastCardResult.firstPoints > lastCardResult.secondPoints
                ? gamePlayers[0] : lastCardResult.secondPoints > lastCardResult.firstPoints
                ? gamePlayers[1] : null);
        roundComplete = true;
        gameOver = round >= roundsPerMatch;
        if(crownMode()){
            gameOver=CardGameRules.recordCrown(crowns,lastCardResult);
            if(gameOver) winnerId=gamePlayers[crowns[0]>=3?0:1];
        }
        String resultText = lastCardResult.draw ? "Empate: +50 puntos para cada jugador."
                : playerName(lastCardResult.firstPoints > 0 ? gamePlayers[0] : gamePlayers[1])
                    + " gana la ronda.";
        if(crownMode() && gameOver) resultText=playerName(winnerId)+" gana las tres coronas.";
        broadcastState(resultText);
        broadcastReveal();
    }

    private void broadcastReveal() {
        for (Player player : players.values()) {
            if (player.connection != null) {
                sendReveal(player.connection);
            }
        }
    }

    private void sendReveal(Client client) {
        try {
            JSONObject reveal = new JSONObject();
            reveal.put("type", "reveal");
            reveal.put("round", round);
            reveal.put("first", cardJson(roundCards[0]));
            reveal.put("second", cardJson(roundCards[1]));
            reveal.put("firstScore", lastCardResult.firstScore);
            reveal.put("secondScore", lastCardResult.secondScore);
            reveal.put("firstPoints", lastCardResult.firstPoints);
            reveal.put("secondPoints", lastCardResult.secondPoints);
            reveal.put("firstLuck", lastLuckFirst);
            reveal.put("secondLuck", lastLuckSecond);
            client.send(reveal);
        } catch (JSONException e) {
            Log.e("DueloraServer", "Unable to encode card reveal");
        }
    }

    private boolean isCardGame() {
        return crownMode() || "cards".equals(gameType) || "cards-deck".equals(gameType);
    }

    private List<CardGameRules.Card> resolveDeck(JSONArray cardIds) throws JSONException {
        List<CardGameRules.Card> deck = new ArrayList<>();
        for (int i = 0; i < cardIds.length(); i++) {
            CardGameRules.Card card = cardsById.get(cardIds.getString(i));
            if (card == null) throw new IllegalArgumentException("Deck references an unknown card.");
            deck.add(card);
        }
        Collections.shuffle(deck, random);
        return deck;
    }

    private void awardRound(String winnerId) {
        for (String id : gamePlayers) {
            if(CPU.equals(id)) continue;
            boolean won = id.equals(winnerId);
            int coins = winnerId == null ? 25 : won ? 50 : 15;
            int xp = winnerId == null ? 50 : won ? 100 : 25;
            collectionStore.awardMatch(id, coins, xp, won);
            Player player = players.get(id);
            if (player != null && player.connection != null) {
                try {
                    player.connection.send(new JSONObject().put("type", "profile_update")
                            .put("profile", collectionStore.profile(id, cardsById.size())));
                } catch (JSONException e) {
                    Log.e("DueloraServer", "Unable to update player profile", e);
                }
            }
        }
    }

    private void sendCollectionPage(Client client, JSONObject request) throws JSONException {
        String query = request.optString("query", "").trim().toLowerCase(Locale.ROOT);
        if (query.length() > 64) {
            client.send(error("La búsqueda admite hasta 64 caracteres."));
            return;
        }
        String pack = request.optString("pack", "");
        String status = request.optString("status", "owned");
        int offset = Math.max(0, Math.min(cardsById.size(), request.optInt("offset", 0)));
        int limit = Math.max(1, Math.min(40, request.optInt("limit", 30)));
        Map<String, CollectionStore.InventoryItem> inventory = collectionStore.inventory(client.id);
        JSONArray rows = new JSONArray();
        JSONObject progress=new JSONObject();
        for(String id:inventory.keySet()){
            CardGameRules.Card c=cardsById.get(id);
            if(c!=null) progress.put(c.pack,progress.optInt(c.pack,0)+1);
        }
        String rarity=request.optString("rarity","");
        int matched = 0;
        boolean hasMore = false;
        for (CardGameRules.Card card : cardsById.values()) {
            CollectionStore.InventoryItem item = inventory.get(card.id);
            boolean owned = item != null;
            if(!rarity.isEmpty() && !rarity.equals(card.rarity)) continue;
            if("favorites".equals(status) && (!owned || !item.favorite)) continue;
            if ("owned".equals(status) && !owned) continue;
            if ("missing".equals(status) && owned) continue;
            if ("illustrated".equals(status) && (!portraits.has(card.id) || symbolic(card.id))) continue;
            if ("symbolic".equals(status) && !symbolic(card.id)) continue;
            if (!pack.isEmpty() && !pack.equals(card.pack)) continue;
            if (!query.isEmpty() && !(card.name.toLowerCase(Locale.ROOT).contains(query)
                    || card.franchise.toLowerCase(Locale.ROOT).contains(query))) continue;
            if (matched++ < offset) continue;
            if (rows.length() >= limit) {
                hasMore = true;
                continue;
            }
            JSONObject row = cardJson(card);
            row.put("owned", owned);
            row.put("quantity", owned ? item.quantity : 0);
            row.put("favorite", owned && item.favorite);
            row.put("variant", owned ? item.variant : "normal");
            row.put("obtainedAt", owned ? item.obtainedAt : JSONObject.NULL);
            rows.put(row);
        }
        client.send(new JSONObject().put("type", "collection_page")
                .put("requestId", request.optString("requestId", ""))
                .put("progress",progress).put("total",matched).put("offset", offset).put("hasMore", hasMore).put("cards", rows)
                .put("profile", collectionStore.profile(client.id, cardsById.size())));
    }

    private void claimDaily(Client client) throws JSONException {
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        List<CardGameRules.Card> rewards = new ArrayList<>();
        rewards.add(randomCardFromPool("world-10",0));
        for (int i = 0; i < 2; i++) rewards.add(randomCardFromPool("*", 0));
        if (!collectionStore.claimDaily(client.id, date, rewards)) {
            client.send(error("Ya reclamaste la recompensa diaria de hoy."));
            return;
        }
        JSONArray cards = new JSONArray();
        for (CardGameRules.Card card : rewards) cards.put(cardJson(card));
        client.send(new JSONObject().put("type", "reward")
                .put("message", "Recompensa diaria: 150 monedas, 50 XP y 3 cartas.")
                .put("cards", cards));
        sendProfile(client);
    }

    private void openPack(Client client, String packId, int packCount) throws JSONException {
        if (!"*".equals(packId) && !packNames.containsKey(packId)) {
            client.send(error("Ese paquete no está instalado en el anfitrión."));
            return;
        }
        JSONObject profile = collectionStore.profile(client.id, cardsById.size());
        int cost = 100 * packCount;
        if (profile.optInt("coins") < cost) {
            client.send(error("No tienes monedas suficientes para esa cantidad de sobres."));
            return;
        }
        List<CardGameRules.Card> rewards = new ArrayList<>();
        int pity = profile.optInt("pity");
        for (int i = 0; i < packCount * 5; i++) {
            CardGameRules.Card card = randomCardFromPool(packId, pity >= 9 ? 3 : 0);
            rewards.add(card);
            pity = CollectionStore.rarityRank(card.rarity)
                    >= CollectionStore.rarityRank("epica") ? 0 : pity + 1;
        }
        if (!collectionStore.purchasePack(client.id, cost, rewards)) {
            client.send(error("No hay monedas suficientes para abrir los sobres."));
            return;
        }
        JSONArray cards = new JSONArray();
        for (CardGameRules.Card card : rewards) cards.put(cardJson(card));
        client.send(new JSONObject().put("type", "pack_opened")
                .put("cards", cards).put("cost", cost));
        sendProfile(client);
    }

    private void craftCard(Client client, String cardId) throws JSONException {
        CardGameRules.Card card = cardsById.get(cardId);
        if (card == null || !collectionStore.craft(client.id, card, 1)) {
            client.send(error("No tienes suficientes materiales para crear esa carta."));
            return;
        }
        client.send(new JSONObject().put("type", "crafted").put("card", cardJson(card)));
        sendProfile(client);
    }

    private void favoriteCard(Client client, JSONObject request) throws JSONException {
        String cardId = request.optString("cardId", "");
        if (!cardsById.containsKey(cardId)
                || !collectionStore.setFavorite(client.id, cardId,
                request.optBoolean("favorite", false))) {
            client.send(error("Solo puedes marcar como favorita una carta que posees."));
            return;
        }
        client.send(new JSONObject().put("type", "favorite_saved").put("cardId", cardId));
        sendProfile(client);
    }

    private void saveDeck(Client client, JSONObject request) throws JSONException {
        JSONArray cards = request.optJSONArray("cards");
        if (cards == null) {
            client.send(error("Faltan cartas para guardar el mazo."));
            return;
        }
        try {
            collectionStore.saveDeck(client.id, request.optString("deckId", randomToken()),
                    request.optString("name", ""), cards, request.optString("cover", ""),
                    Math.max(1, Math.min(4, request.optInt("maxDuplicates", 2))),
                    cardsById);
            sendDecks(client);
        } catch (IllegalArgumentException e) {
            client.send(error(e.getMessage()));
        }
    }

    private void deleteDeck(Client client, String deckId) throws JSONException {
        if (!collectionStore.deleteDeck(client.id, deckId)) {
            client.send(error("No se encontró ese mazo."));
            return;
        }
        if(deckId.equals(selectedDecks.get(client.id))) selectedDecks.remove(client.id);
        sendDecks(client);
        broadcastState("Mazos actualizados.");
    }

    private void selectDeck(Client client, String deckId) throws JSONException {
        if (gameStarted && !gameOver && !roundComplete) {
            client.send(error("No puedes cambiar el mazo durante una partida."));
            return;
        }
        JSONArray cards = collectionStore.deckCards(client.id, deckId);
        if (!CollectionStore.isDeckSize(cards.length())) {
            client.send(error("Elige un mazo válido de 10, 20, 30 o 40 cartas."));
            return;
        }
        selectedDecks.put(client.id, deckId);
        sendDecks(client);
        broadcastState(playerName(client.id) + " ha preparado su mazo.");
    }

    private void suggestDeck(Client client, int size, int maxDuplicates) throws JSONException {
        if (!CollectionStore.isDeckSize(size)) {
            client.send(error("Elige un mazo de 10, 20, 30 o 40 cartas."));
            return;
        }
        Map<String, CollectionStore.InventoryItem> owned = collectionStore.inventory(client.id);
        List<CardGameRules.Card> candidates = new ArrayList<>();
        for (Map.Entry<String, CollectionStore.InventoryItem> entry : owned.entrySet()) {
            CardGameRules.Card card = cardsById.get(entry.getKey());
            if (card == null) continue;
            int count = Math.min(maxDuplicates, entry.getValue().quantity);
            for (int i = 0; i < count; i++) candidates.add(card);
        }
        Collections.shuffle(candidates, random);
        Collections.sort(candidates, (first, second) -> Integer.compare(
                cardBalance(second), cardBalance(first)));
        JSONArray suggestion = new JSONArray();
        Map<String, Integer> copies = new HashMap<>();
        int premium = 0;
        int mythical = 0;
        for (CardGameRules.Card card : candidates) {
            int count = copies.containsKey(card.id) ? copies.get(card.id) : 0;
            if (count >= maxDuplicates) continue;
            boolean high = CollectionStore.rarityRank(card.rarity)
                    >= CollectionStore.rarityRank("legendaria");
            boolean mythic = "mitica".equals(card.rarity);
            if ((high && premium >= size / 3)
                    || (mythic && mythical >= Math.max(1, size / 10))) continue;
            suggestion.put(card.id);
            copies.put(card.id, count + 1);
            if (high) premium++;
            if (mythic) mythical++;
            if (suggestion.length() == size) break;
        }
        if (suggestion.length() != size) {
            client.send(error("No tienes suficientes cartas para ese mazo equilibrado."));
            return;
        }
        client.send(new JSONObject().put("type", "deck_suggestion").put("cards", suggestion));
    }

    private static int cardBalance(CardGameRules.Card card) {
        int score = card.attack + card.defense;
        if ("reflejo".equals(card.power) || "contra".equals(card.power)) score += 40;
        if ("escudo".equals(card.power) || "anular".equals(card.power)) score += 25;
        return score;
    }

    private void sendDecks(Client client) throws JSONException {
        client.send(new JSONObject().put("type", "decks")
                .put("decks", collectionStore.decks(client.id))
                .put("selected", selectedDecks.get(client.id)));
    }

    private void sendProfile(Client client) throws JSONException {
        client.send(new JSONObject().put("type", "profile_update")
                .put("profile", collectionStore.profile(client.id, cardsById.size())));
    }

    private CardGameRules.Card randomCardFromPool(String packId, int minimumRarity) {
        List<String> eligibleRarities = new ArrayList<>();
        int total = 0;
        for (Map.Entry<String, Integer> entry : rarityWeights.entrySet()) {
            if (CollectionStore.rarityRank(entry.getKey()) < minimumRarity) continue;
            boolean hasCards = false;
            for (CardGameRules.Card card : cardsByRarity.get(entry.getKey())) {
                if ("*".equals(packId) || packId.equals(card.pack)) {
                    hasCards = true;
                    break;
                }
            }
            if (hasCards) {
                eligibleRarities.add(entry.getKey());
                total += entry.getValue();
            }
        }
        if (total == 0) return randomCardFromPool(packId, 0);
        int roll = random.nextInt(total);
        String selected = eligibleRarities.get(eligibleRarities.size() - 1);
        for (String rarity : eligibleRarities) {
            roll -= rarityWeights.get(rarity);
            if (roll < 0) {
                selected = rarity;
                break;
            }
        }
        List<CardGameRules.Card> eligible = new ArrayList<>();
        for (CardGameRules.Card card : cardsByRarity.get(selected)) {
            if ("*".equals(packId) || packId.equals(card.pack)) eligible.add(card);
        }
        return eligible.get(random.nextInt(eligible.size()));
    }

    private JSONObject portraits,editions;
    private final Map<String,byte[]> artCache=new HashMap<>();
    private android.graphics.Bitmap sheet;
    private String currentSheet="";

    private boolean symbolic(String id){
        String tile=portraits.optString(id,"");
        return tile.startsWith("relics/") && Integer.parseInt(tile.substring(7))<30
                || tile.startsWith("myths/") && Integer.parseInt(tile.substring(6))>=30;
    }

    // Only bundled atlases and valid cells are addressable.
    private synchronized byte[] illustration(String key) throws IOException {
        if(artCache.containsKey(key)) return artCache.get(key);
        String[] parts=key.split("/");
        String name=parts[0];
        int size="legends".equals(name)?4:6;
        int cell=Integer.parseInt(parts[1]);
        if(cell>=size*size) return null;
        if(!name.equals(currentSheet)){
            try(InputStream input=assets.open("illustrations/"+name+".png")){
                android.graphics.Bitmap decoded=android.graphics.BitmapFactory.decodeStream(input);
                if(decoded==null) throw new IOException("Missing illustration");
                if(sheet!=null) sheet.recycle();
                sheet=decoded;
                currentSheet=name;
            }
        }
        int width=sheet.getWidth(),height=sheet.getHeight();
        int x=cell%size,y=cell/size;
        int left=x*width/size, right=(x+1)*width/size;
        if("myths".equals(name)){
            int[] cuts={0,222,426,629,836,1045,1254};
            left=cuts[x]; right=cuts[x+1];
        }
        android.graphics.Bitmap portrait=android.graphics.Bitmap.createBitmap(sheet,
            left+4,y*height/size+4,right-left-8,height/size-8);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try{
            if(!portrait.compress(android.graphics.Bitmap.CompressFormat.JPEG,93,out))
                throw new IOException("Cannot encode illustration");
        }finally{portrait.recycle();}
        byte[] data=out.toByteArray();
        artCache.put(key,data);
        return data;
    }

    private void loadCards() throws IOException, JSONException {
        editions=new JSONObject(new String(readAsset("illustrations/editions.json",512*1024),StandardCharsets.UTF_8));
        portraits=new JSONObject(new String(readAsset("illustrations/index.json",128*1024),StandardCharsets.UTF_8));
        byte[] catalogBytes = readAsset("cards/catalog/cards.json", 16 * 1024 * 1024);
        byte[] rarityBytes = readAsset("cards/catalog/rarities.json", 64 * 1024);
        byte[] packBytes = readAsset("cards/catalog/packs.json", 256 * 1024);
        JSONArray catalog = new JSONArray(new String(catalogBytes, StandardCharsets.UTF_8));
        JSONArray packs = new JSONArray(new String(packBytes, StandardCharsets.UTF_8));
        for (int i = 0; i < packs.length(); i++) {
            JSONObject pack = packs.getJSONObject(i);
            String id = pack.getString("id");
            if (!id.matches("[a-z0-9][a-z0-9-]{0,62}") || packNames.containsKey(id)) {
                throw new IOException("Invalid or duplicate catalog pack: " + id);
            }
            packNames.put(id, pack.getString("name"));
            packCounts.put(id, pack.getInt("active_count"));
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(catalogBytes);
            digest.update(rarityBytes);
            digest.update(packBytes);
            catalogHash = hex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IOException("SHA-256 is unavailable.", impossible);
        }
        if (catalog.length() == 0 || catalog.length() > 25000) {
            throw new IOException("The installed card pack count is outside supported limits.");
        }
        Map<String, Integer> loadedPackCounts = new HashMap<>();
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject row = catalog.getJSONObject(i);
            String id = row.getString("id");
            String rarity = row.getString("rareza");
            String art = row.optString("arte", "");
            String packId = row.optString("pack", "");
            boolean originalArt = id.matches("C[0-9]{3}")
                    && art.matches("assets/C[0-9]{3}\\.svg")
                    && id.equals(art.substring("assets/".length(), art.length() - 4));
            boolean textOnlyPackCard = (id.matches("WQ[1-9][0-9]*")
                    || id.matches("ARK[0-9]{4}")) && art.isEmpty();
            boolean world=id.matches("DL[0-9]{3}") && art.matches("(heroes|streets|guardians)/[0-9]{1,2}")
                    && art.equals(portraits.optString(id,"")) && packId.matches("world-(0[4-9]|10)");
            if ((!world && !originalArt && !textOnlyPackCard)
                    || !row.has("nombre") || !row.has("ataque") || !row.has("defensa")
                    || !row.has("poder") || cardsById.containsKey(id)
                    || !packNames.containsKey(packId)) {
                throw new IOException("Invalid or duplicate card pack entry: " + id);
            }
            CardGameRules.Card card = new CardGameRules.Card(id, row.getString("nombre"),
                    rarity, row.getInt("ataque"), row.getInt("defensa"),
                    row.getString("poder"), art, packId,
                    row.optString("franquicia", "Duelora Original"),
                    row.optString("source_url", ""), row.optString("metadata_license", "MIT"),
                    row.optString("image_license", "MIT"));
            if (card.attack < 0 || card.defense < 0
                    || !isSupportedPower(card.power)) {
                throw new IOException("Invalid card stats or power: " + id);
            }
            cardsById.put(id, card);
            loadedPackCounts.put(packId, loadedPackCounts.containsKey(packId)
                    ? loadedPackCounts.get(packId) + 1 : 1);
            if (!cardsByRarity.containsKey(rarity)) {
                cardsByRarity.put(rarity, new ArrayList<>());
            }
            cardsByRarity.get(rarity).add(card);
        }
        JSONArray rarities = new JSONArray(new String(rarityBytes, StandardCharsets.UTF_8));
        int weightTotal = 0;
        for (int i = 0; i < rarities.length(); i++) {
            JSONObject rarity = rarities.getJSONObject(i);
            String name = rarity.getString("rareza");
            int weight = rarity.getInt("peso");
            if (weight <= 0) {
                throw new IOException("Invalid rarity weight: " + name);
            }
            if (cardsByRarity.get(name) == null) {
                cardsByRarity.put(name, new ArrayList<>());
            }
            rarityWeights.put(name, weight);
            weightTotal += weight;
        }
        if (weightTotal != 100) {
            throw new IOException("Rarity weights must total exactly 100.");
        }
        for (String id : packNames.keySet()) {
            if (loadedPackCounts.get(id) == null
                    || loadedPackCounts.get(id).intValue() != packCounts.get(id).intValue()) {
                throw new IOException("Installed pack card count does not match manifest: " + id);
            }
        }
        for (String rarity : cardsByRarity.keySet()) {
            if (!rarityWeights.containsKey(rarity)) {
                throw new IOException("Card catalog uses an unknown rarity: " + rarity);
            }
        }
    }

    private byte[] readAsset(String name, int maximum) throws IOException {
        try (InputStream input = assets.open(name)) {
            return readFully(input, maximum);
        }
    }

    private static boolean isSupportedPower(String power) {
        return "ninguno".equals(power) || "doble".equals(power) || "contra".equals(power)
                || "robo".equals(power) || "azar".equals(power) || "reflejo".equals(power)
                || "anular".equals(power) || "escudo".equals(power);
    }

    private CardGameRules.Card randomCard() {
        int total = 0;
        Map<String, List<CardGameRules.Card>> eligible = new HashMap<>();
        for (String rarity : cardsByRarity.keySet()) {
            List<CardGameRules.Card> matches = new ArrayList<>();
            for (CardGameRules.Card card : cardsByRarity.get(rarity)) {
                if ("*".equals(activePack) || activePack.equals(card.pack)) {
                    matches.add(card);
                }
            }
            eligible.put(rarity, matches);
            if (!matches.isEmpty()) {
                total += rarityWeights.get(rarity);
            }
        }
        int roll = random.nextInt(total);
        String selected = null;
        for (String rarity : cardsByRarity.keySet()) {
            if (eligible.get(rarity).isEmpty()) {
                continue;
            }
            roll -= rarityWeights.get(rarity);
            if (roll < 0) {
                selected = rarity;
                break;
            }
        }
        List<CardGameRules.Card> cards = eligible.get(selected);
        return cards.get(random.nextInt(cards.size()));
    }

    private List<CardGameRules.Card> cardsForPack(String packId) {
        List<CardGameRules.Card> result = new ArrayList<>();
        for (CardGameRules.Card card : cardsById.values()) {
            if ("*".equals(packId) || packId.equals(card.pack)) {
                result.add(card);
            }
        }
        return result;
    }

    private JSONObject cardJson(CardGameRules.Card card) throws JSONException {
        boolean illustrated=portraits.has(card.id);
        boolean symbolicArt=symbolic(card.id);
        int edition=editions.optInt(card.id,-1);
        String tile=edition>=0?"guardians/"+(edition%36):portraits.getString(card.id);
        return new JSONObject().put("id", card.id).put("name", card.name)
                .put("rarity", card.rarity).put("attack", card.attack)
                .put("defense", card.defense).put("power", card.power)
                .put("edition",edition).put("art","/art/"+tile).put("portrait",illustrated && !symbolicArt).put("symbolic",symbolicArt)
                .put("pack", card.pack).put("franchise", card.franchise)
                .put("sourceUrl", card.sourceUrl).put("metadataLicense", card.metadataLicense)
                .put("imageLicense", symbolicArt?"Arte simbólico de Duelora":illustrated?"Ilustración original de Duelora":"Guardián simbólico de Duelora");
    }

    private void broadcastState(String notice) {
        JSONObject state = stateMessage(notice);
        for (Player player : players.values()) {
            if (player.connection != null) {
                player.connection.send(state);
            }
        }
    }

    private JSONObject stateMessage(String notice) {
        JSONObject state = new JSONObject();
        JSONArray roster = new JSONArray();
        try {
            state.put("type", "state");
            state.put("notice", notice == null ? "" : notice);
            for (Player player : players.values()) {
                int gamePlayer = gamePlayerIndex(player.id);
                JSONObject entry = new JSONObject().put("id", player.id)
                        .put("name", player.name).put("avatar", player.avatar)
                        .put("score", player.score).put("online", player.online)
                        .put("chosen", gamePlayer >= 0 && rpsChoices[gamePlayer] >= 0)
                        .put("deckSelected", selectedDecks.containsKey(player.id));
                if (player.id.equals(gamePlayers[0])) {
                    entry.put("symbol", "X");
                } else if (player.id.equals(gamePlayers[1])) {
                    entry.put("symbol", "O");
                }
                roster.put(entry);
            }
            state.put("players", roster);
            JSONObject game = new JSONObject();
            game.put("practice",practice());
            game.put("type", gameType);
            game.put("match",matchNumber);
            game.put("catalogHash", catalogHash);
            game.put("catalogCards", cardsById.size());
            game.put("poolPack", activePack);
            game.put("poolPackName", "*".equals(activePack) ? "Todos los paquetes"
                    : packNames.get(activePack));
            game.put("poolCardCount", cardsForPack(activePack).size());
            game.put("started", gameStarted);
            game.put("over", gameOver);
            game.put("paused", paused);
            game.put("board", new JSONArray(board));
            game.put("turn", turnId == null ? JSONObject.NULL : turnId);
            game.put("winner", winnerId == null ? JSONObject.NULL : winnerId);
            game.put("round", round);
            game.put("rounds", crownMode()?0:roundsPerMatch);
            if(crownMode()) game.put("crowns",new JSONArray(crowns));
            game.put("roundComplete", roundComplete);
            game.put("handMode",handMode());
            game.put("drawn", new JSONArray(hasDrawn));
            game.put("thrown", new JSONArray(hasThrown));
            if (roundComplete && "rps".equals(gameType)) {
                game.put("choices", new JSONArray(rpsChoices));
            }
            state.put("game", game);
        } catch (JSONException e) {
            Log.e("DueloraServer", "Unable to encode room state", e);
        }
        return state;
    }

    private JSONObject error(String message) {
        try {
            return new JSONObject().put("type", "error").put("message", message);
        } catch (JSONException e) {
            throw new IllegalStateException("Unable to encode protocol error.", e);
        }
    }

    private void connectionClosed(Client client) {
        synchronized (roomLock) {
            if (client.id == null) {
                return;
            }
            Player player = players.get(client.id);
            if (player == null || player.connection != client) {
                return;
            }
            player.online = false;
            player.connection = null;
            if (gameStarted && !gameOver && isGamePlayer(player.id)) {
                paused = true;
            }
            broadcastState(player.name + " se desconectó.");
            notifyRoom(player.name + " se desconectó.");
        }
    }

    private List<Player> onlinePlayers() {
        List<Player> online = new ArrayList<>();
        for (Player player : players.values()) {
            if (player.online && (player.connection != null || CPU.equals(player.id))) {
                online.add(player);
            }
        }
        return online;
    }

    private boolean gamePlayerOnline() {
        Player first = players.get(gamePlayers[0]);
        Player second = players.get(gamePlayers[1]);
        return first != null && second != null && first.online && second.online;
    }

    private boolean isGamePlayer(String id) {
        return id != null && (id.equals(gamePlayers[0]) || id.equals(gamePlayers[1]));
    }

    private int gamePlayerIndex(String id) {
        if (id == null) {
            return -1;
        }
        if (id.equals(gamePlayers[0])) {
            return 0;
        }
        if (id.equals(gamePlayers[1])) {
            return 1;
        }
        return -1;
    }

    private String playerName(String id) {
        Player player = players.get(id);
        return player == null ? "Jugador" : player.name;
    }

    private int winner() {
        int[][] lines = {{0,1,2},{3,4,5},{6,7,8},{0,3,6},{1,4,7},{2,5,8},
                {0,4,8},{2,4,6}};
        for (int[] line : lines) {
            if (board[line[0]] != 0 && board[line[0]] == board[line[1]]
                    && board[line[1]] == board[line[2]]) {
                return board[line[0]];
            }
        }
        return 0;
    }

    private boolean isDraw() {
        for (int cell : board) {
            if (cell == 0) {
                return false;
            }
        }
        return true;
    }

    private void notifyRoom(String message) {
        int online = 0;
        int total;
        synchronized (roomLock) {
            for (Player player : players.values()) {
                if (player.online) {
                    online++;
                }
            }
            total = players.size();
        }
        listener.onRoomUpdate(online, total, message);
        synchronized(roomLock){
            Player host=players.get(ownerId);
            if(host!=null && host.connection!=null && host.connection.host && message!=null){
                try{host.connection.send(new JSONObject().put("type","host_notice").put("message",message));}
                catch(JSONException ignored){}
            }
        }
    }

    private static String sanitizeName(String name) {
        String clean = name.replaceAll("[\\p{Cntrl}<>]", "").trim();
        if (clean.length() > 18) {
            clean = clean.substring(0, 18);
        }
        return clean;
    }

    private String randomToken() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String randomCode() {
        final char[] chars = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            code.append(chars[random.nextInt(chars.length)]);
        }
        return code.toString();
    }

    private static String queryValue(String target, String name) {
        int query = target.indexOf('?');
        if (query < 0) {
            return "";
        }
        for (String part : target.substring(query + 1).split("&")) {
            String[] pair = part.split("=", 2);
            if (pair.length == 2 && name.equals(pair[0])) {
                try {
                    return URLDecoder.decode(pair[1], "UTF-8");
                } catch (java.io.UnsupportedEncodingException impossible) {
                    throw new IllegalStateException("UTF-8 is unavailable.", impossible);
                }
            }
        }
        return "";
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int value;
        while ((value = in.read()) != -1) {
            if (value == '\n') {
                break;
            }
            if (value != '\r') {
                line.write(value);
            }
            if (line.size() > 8192) {
                throw new IOException("HTTP header too large.");
            }
        }
        if (value == -1 && line.size() == 0) {
            return null;
        }
        return new String(line.toByteArray(), StandardCharsets.US_ASCII);
    }

    private static byte[] readFully(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = in.read(buffer)) != -1) {
            if (out.size() + count > maxBytes) {
                throw new IOException("Asset exceeds size limit.");
            }
            out.write(buffer, 0, count);
        }
        return out.toByteArray();
    }

    private static byte[] readExactly(InputStream in, int length) throws IOException {
        byte[] body = new byte[length];
        int offset = 0;
        while (offset < length) {
            int count = in.read(body, offset, length - offset);
            if (count < 0) throw new IOException("Truncated HTTP request body.");
            offset += count;
        }
        return body;
    }

    private static boolean isPlayerId(String value) {
        return value != null && value.matches("[A-Za-z0-9_-]{16,48}");
    }

    private boolean isKnownPlayer(String playerId) {
        synchronized (roomLock) {
            return players.containsKey(playerId);
        }
    }

    private boolean isAuthorizedPlayer(String playerId, String token) {
        synchronized (roomLock) {
            return players.containsKey(playerId)
                    && collectionStore.authenticate(playerId, token);
        }
    }

    private static void writeHttp(OutputStream out, int code, String status, String body)
            throws IOException {
        byte[] content = body.getBytes(StandardCharsets.UTF_8);
        writeHttpBytes(out, code, status, "text/plain; charset=utf-8", content);
    }

    private static void writeHttpBytes(OutputStream out, int code, String status,
                                       String contentType, byte[] content) throws IOException {
        out.write(("HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "X-Content-Type-Options: nosniff\r\n"
                + ("image/jpeg".equals(contentType)?"Cache-Control: private, max-age=3600\r\n":"Cache-Control: no-store\r\n")
                + "Content-Length: " + content.length + "\r\n"
                + "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.write(content);
        out.flush();
    }

    private final class Client {
        final Socket socket;
        final OutputStream out;
        String id;
        boolean host;
        int lastSeq = -1;
        long rateWindow;
        int messageCount;
        boolean closed;

        Client(Socket socket) throws IOException {
            this.socket = socket;
            this.out = socket.getOutputStream();
        }

        void run(InputStream in) throws IOException {
            socket.setSoTimeout(0);
            while (running.get() && !socket.isClosed()) {
                int first = in.read();
                if (first < 0) {
                    break;
                }
                int second = in.read();
                if (second < 0) {
                    break;
                }
                if ((first & 0x70) != 0) {
                    throw new IOException("Unsupported WebSocket frame flags.");
                }
                int opcode = first & 0x0f;
                boolean masked = (second & 0x80) != 0;
                long length = second & 0x7f;
                if (length == 126) {
                    length = readUnsigned(in, 2);
                } else if (length == 127) {
                    length = readUnsigned(in, 8);
                }
                if (length > MAX_MESSAGE_BYTES || !masked) {
                    throw new IOException("Invalid WebSocket frame.");
                }
                if ((opcode & 0x08) != 0 && ((first & 0x80) == 0 || length > 125)) {
                    throw new IOException("Invalid WebSocket control frame.");
                }
                byte[] mask = new byte[4];
                readExact(in, mask, 4);
                byte[] payload = new byte[(int) length];
                readExact(in, payload, payload.length);
                for (int i = 0; i < payload.length; i++) {
                    payload[i] ^= mask[i & 3];
                }
                if (opcode == 8) {
                    break;
                }
                if (opcode == 9) {
                    writeFrame(10, payload);
                } else if (opcode == 1) {
                    handleMessage(this, new String(payload, StandardCharsets.UTF_8));
                } else if (opcode != 10) {
                    throw new IOException("Unsupported WebSocket frame.");
                }
            }
        }

        boolean allowMessage() {
            long now = System.currentTimeMillis();
            if (now - rateWindow >= 1000) {
                rateWindow = now;
                messageCount = 0;
            }
            return ++messageCount <= 40;
        }

        void send(JSONObject message) {
            try {
                writeFrame(1, message.toString().getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
                close();
            }
        }

        private synchronized void writeFrame(int opcode, byte[] payload) throws IOException {
            if (closed) {
                return;
            }
            out.write(0x80 | opcode);
            if (payload.length < 126) {
                out.write(payload.length);
            } else if (payload.length <= 65535) {
                out.write(126);
                out.write((payload.length >>> 8) & 0xff);
                out.write(payload.length & 0xff);
            } else {
                throw new IOException("WebSocket message too large.");
            }
            out.write(payload);
            out.flush();
        }

        void close() {
            synchronized (this) {
                if (closed) {
                    return;
                }
                closed = true;
            }
            try {
                socket.close();
            } catch (IOException ignored) {
            }
            connectionClosed(this);
        }
    }

    private static long readUnsigned(InputStream in, int bytes) throws IOException {
        long result = 0;
        for (int i = 0; i < bytes; i++) {
            int value = in.read();
            if (value < 0) {
                throw new IOException("Truncated WebSocket frame.");
            }
            result = (result << 8) | value;
        }
        return result;
    }

    private static void readExact(InputStream in, byte[] target, int length) throws IOException {
        int offset = 0;
        while (offset < length) {
            int count = in.read(target, offset, length - offset);
            if (count < 0) {
                throw new IOException("Truncated WebSocket frame.");
            }
            offset += count;
        }
    }

    private static final class Player {
        final String id;
        String name;
        int avatar;
        int score;
        boolean online;
        Client connection;

        Player(String id) {
            this.id = id;
        }
    }
}
