package com.buddyapps.duelora;

import android.content.res.AssetManager;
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
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.Semaphore;

final class LocalGameServer {
    interface Listener {
        void onRoomUpdate(int online, int total, String message);
    }

    private static final String WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final int MAX_CLIENTS = 8;
    private static final int MAX_MESSAGE_BYTES = 4096;
    private final AssetManager assets;
    private final Listener listener;
    private final InetAddress bindAddress;
    private final Object roomLock = new Object();
    private final Map<String, Player> players = new LinkedHashMap<>();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final SecureRandom random = new SecureRandom();
    private final Semaphore connectionSlots = new Semaphore(16);
    private final String roomKey = randomCode();
    private ServerSocket serverSocket;
    private int port;
    private boolean gameStarted;
    private boolean gameOver;
    private boolean paused;
    private int[] board = new int[9];
    private String[] gamePlayers = new String[2];
    private String turnId;
    private String winnerId;
    private int round;

    LocalGameServer(AssetManager assets, Listener listener, InetAddress bindAddress) {
        this.assets = assets;
        this.listener = listener;
        this.bindAddress = bindAddress;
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

    void startGame() {
        synchronized (roomLock) {
            List<Player> ready = onlinePlayers();
            if (ready.size() < 2) {
                notifyRoom("Se necesitan dos jugadores conectados para empezar.");
                return;
            }
            Player first = ready.get(random.nextInt(ready.size()));
            Player second = ready.get(0) == first ? ready.get(1) : ready.get(0);
            gamePlayers = new String[]{first.id, second.id};
            board = new int[9];
            gameStarted = true;
            gameOver = false;
            paused = false;
            winnerId = null;
            round++;
            turnId = random.nextBoolean() ? first.id : second.id;
            broadcastState("¡Partida " + round + "! " + playerName(turnId) + " empieza.");
        }
    }

    void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        try {
            serverSocket.close();
        } catch (IOException ignored) {
        }
        synchronized (roomLock) {
            for (Player player : players.values()) {
                if (player.connection != null) {
                    player.connection.close();
                    player.connection = null;
                }
            }
            players.clear();
        }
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
            if (parts.length < 2 || !"GET".equals(parts[0])) {
                writeHttp(out, 405, "Method Not Allowed", "Only GET is supported.");
                return;
            }
            String path = parts[1].split("\\?", 2)[0];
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
            if ("/health".equals(path)) {
                writeHttp(out, 200, "OK", "{\"status\":\"ok\"}");
                return;
            }
            if (!"/".equals(path)) {
                writeHttp(out, 404, "Not Found", "Not found.");
                return;
            }
            if (!roomKey.equals(queryValue(parts[1], "key"))) {
                writeHttp(out, 403, "Forbidden", "Use the full Duelora invitation link.");
                return;
            }
            byte[] page;
            try (InputStream asset = assets.open("index.html")) {
                page = readFully(asset, 512 * 1024);
            }
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n"
                    + "Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n"
                    + "Content-Length: " + page.length + "\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            out.write(page);
            out.flush();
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
                if ("move".equals(type)) {
                    move(client, message.optInt("cell", -1));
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
        Player player = players.get(requestedId);
        if (player == null && players.size() >= MAX_CLIENTS) {
            client.send(new JSONObject().put("type", "error").put("message",
                    "La sala está llena (máximo 8 jugadores)."));
            client.close();
            return;
        }
        if (player == null) {
            player = new Player(randomToken());
            players.put(player.id, player);
        }
        if (player.connection != null && player.connection != client) {
            player.connection.close();
        }
        player.name = name;
        player.avatar = Math.max(0, Math.min(7, message.optInt("avatar", 0)));
        player.online = true;
        player.connection = client;
        client.id = player.id;
        client.send(new JSONObject().put("type", "welcome").put("id", player.id)
                .put("room", roomKey));
        if (paused && isGamePlayer(player.id)) {
            paused = !gamePlayerOnline();
        }
        broadcastState(player.name + " se ha unido.");
        notifyRoom(player.name + " se ha unido a la sala.");
    }

    private void move(Client client, int cell) throws JSONException {
        if (!gameStarted || gameOver || paused || !client.id.equals(turnId)
                || cell < 0 || cell >= board.length || board[cell] != 0
                || !isGamePlayer(client.id)) {
            client.send(error("Movimiento no válido o no es tu turno."));
            return;
        }
        board[cell] = client.id.equals(gamePlayers[0]) ? 1 : 2;
        int winner = winner();
        if (winner != 0) {
            gameOver = true;
            winnerId = winner == 1 ? gamePlayers[0] : gamePlayers[1];
            players.get(winnerId).score += 100;
            broadcastState(playerName(winnerId) + " gana esta ronda · +100 puntos.");
        } else if (isDraw()) {
            gameOver = true;
            players.get(gamePlayers[0]).score += 50;
            players.get(gamePlayers[1]).score += 50;
            broadcastState("Empate · +50 puntos para cada jugador.");
        } else {
            turnId = client.id.equals(gamePlayers[0]) ? gamePlayers[1] : gamePlayers[0];
            broadcastState("Turno de " + playerName(turnId) + ".");
        }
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
                JSONObject entry = new JSONObject().put("id", player.id)
                        .put("name", player.name).put("avatar", player.avatar)
                        .put("score", player.score).put("online", player.online);
                if (player.id.equals(gamePlayers[0])) {
                    entry.put("symbol", "X");
                } else if (player.id.equals(gamePlayers[1])) {
                    entry.put("symbol", "O");
                }
                roster.put(entry);
            }
            state.put("players", roster);
            JSONObject game = new JSONObject();
            game.put("started", gameStarted);
            game.put("over", gameOver);
            game.put("paused", paused);
            game.put("board", new JSONArray(board));
            game.put("turn", turnId == null ? JSONObject.NULL : turnId);
            game.put("winner", winnerId == null ? JSONObject.NULL : winnerId);
            game.put("round", round);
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
            if (player.online && player.connection != null) {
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
                return pair[1];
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

    private static void writeHttp(OutputStream out, int code, String status, String body)
            throws IOException {
        byte[] content = body.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: text/plain; charset=utf-8\r\n"
                + "X-Content-Type-Options: nosniff\r\n"
                + "Content-Length: " + content.length + "\r\n"
                + "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.write(content);
        out.flush();
    }

    private final class Client {
        final Socket socket;
        final OutputStream out;
        String id;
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
