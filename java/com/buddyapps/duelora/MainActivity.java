package com.buddyapps.duelora;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

public class MainActivity extends Activity implements LocalGameServer.Listener {
    private static final int BG = Color.rgb(16, 16, 26);
    private static final int PANEL = Color.rgb(29, 29, 45);
    private static final int PURPLE = Color.rgb(130, 87, 255);
    private static final int CYAN = Color.rgb(34, 211, 238);
    private LocalGameServer server;
    private TextView status;
    private TextView address;
    private TextView roomCode;
    private TextView players;
    private Button hostButton;
    private Button startButton;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildScreen();
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(28), dp(24), dp(28));
        root.setBackgroundColor(BG);
        scroll.addView(root);

        TextView brand = text("D U E L O R A", 15, CYAN, true);
        brand.setLetterSpacing(0.13f);
        root.addView(brand);
        TextView title = text("Que empiece el duelo.", 30, Color.WHITE, true);
        title.setPadding(0, dp(12), 0, dp(4));
        root.addView(title);
        root.addView(text("Minijuegos cara a cara, en tu red y sin Internet.", 16,
                Color.rgb(190, 190, 208), false));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        card.setBackgroundColor(PANEL);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = dp(28);
        root.addView(card, cardParams);

        card.addView(text("SALA LOCAL", 12, CYAN, true));
        status = text("Tu teléfono será el anfitrión de la partida.", 17, Color.WHITE, true);
        status.setPadding(0, dp(12), 0, dp(12));
        card.addView(status);
        hostButton = button("Crear sala local", PURPLE);
        hostButton.setOnClickListener(v -> toggleServer());
        card.addView(hostButton);

        address = text("", 15, Color.WHITE, true);
        address.setTextIsSelectable(true);
        address.setPadding(0, dp(18), 0, dp(4));
        card.addView(address);
        roomCode = text("", 14, CYAN, true);
        roomCode.setPadding(0, dp(4), 0, dp(14));
        card.addView(roomCode);
        Button copy = button("Copiar enlace de invitación", Color.rgb(59, 59, 82));
        copy.setOnClickListener(v -> copyInvite());
        card.addView(copy);

        TextView help = text("Conecta los teléfonos a la misma Wi-Fi o al punto de acceso "
                + "de otro teléfono. En el invitado, abre el enlace en Safari o Chrome. "
                + "Si usas un punto de acceso, actívalo manualmente en Ajustes; algunos "
                + "bloquean la comunicación entre dispositivos.", 14,
                Color.rgb(190, 190, 208), false);
        help.setPadding(0, dp(16), 0, 0);
        card.addView(help);

        LinearLayout gameCard = new LinearLayout(this);
        gameCard.setOrientation(LinearLayout.VERTICAL);
        gameCard.setPadding(dp(20), dp(20), dp(20), dp(20));
        gameCard.setBackgroundColor(PANEL);
        LinearLayout.LayoutParams gameParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gameParams.topMargin = dp(16);
        root.addView(gameCard, gameParams);
        gameCard.addView(text("JUEGO DISPONIBLE", 12, CYAN, true));
        TextView gameTitle = text("Tres en raya", 22, Color.WHITE, true);
        gameTitle.setPadding(0, dp(10), 0, dp(4));
        gameCard.addView(gameTitle);
        gameCard.addView(text("Dos jugadores · turnos alternos · el servidor valida "
                + "cada movimiento y mantiene el marcador.", 14,
                Color.rgb(190, 190, 208), false));
        players = text("Aún no hay jugadores conectados.", 14, Color.WHITE, true);
        players.setPadding(0, dp(14), 0, dp(12));
        gameCard.addView(players);
        startButton = button("Iniciar partida", CYAN);
        startButton.setTextColor(BG);
        startButton.setEnabled(false);
        startButton.setOnClickListener(v -> {
            if (server != null) {
                server.startGame();
            }
        });
        gameCard.addView(startButton);

        TextView footer = text("Las partidas se alojan en este teléfono. No se crean cuentas "
                + "ni se envían datos a Internet.", 13, Color.rgb(145, 145, 166), false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(22), 0, dp(8));
        root.addView(footer);
        setContentView(scroll);
    }

    private void toggleServer() {
        if (server != null) {
            server.stop();
            server = null;
            hostButton.setText("Crear sala local");
            address.setText("");
            roomCode.setText("");
            players.setText("Aún no hay jugadores conectados.");
            startButton.setEnabled(false);
            status.setText("La sala se ha cerrado.");
            return;
        }
        String ip = findLocalIpv4();
        if (ip == null) {
            status.setText("Conecta este teléfono a una Wi-Fi o activa un punto de acceso "
                    + "para alojar la sala.");
            return;
        }
        try {
            server = new LocalGameServer(getAssets(), this, InetAddress.getByName(ip));
            server.start();
            String invite = "http://" + ip + ":" + server.getPort()
                    + "/?key=" + server.getRoomKey();
            hostButton.setText("Cerrar sala");
            address.setText(invite);
            roomCode.setText("Código de sala: " + server.getRoomKey());
            status.setText("Sala activa · Comparte el enlace con tus invitados.");
            Toast.makeText(this, "Servidor local iniciado", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            server = null;
            status.setText("No se pudo iniciar el servidor: " + e.getMessage());
        }
    }

    private void copyInvite() {
        if (server == null || address.getText().length() == 0
                || address.getText().toString().startsWith("No se")) {
            Toast.makeText(this, "Primero crea una sala con una conexión Wi-Fi activa.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Invitación Duelora", address.getText()));
        Toast.makeText(this, "Enlace copiado", Toast.LENGTH_SHORT).show();
    }

    private String findLocalIpv4() {
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!network.isUp() || network.isLoopback()) {
                    continue;
                }
                for (java.net.InetAddress address : Collections.list(network.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()
                            && !address.isLinkLocalAddress() && address.isSiteLocalAddress()) {
                        String name = network.getName().toLowerCase();
                        if (name.startsWith("wlan") || name.startsWith("ap")
                                || name.startsWith("swlan")) {
                            return address.getHostAddress();
                        }
                    }
                }
            }
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!network.isUp() || network.isLoopback()) {
                    continue;
                }
                for (java.net.InetAddress address : Collections.list(network.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()
                            && !address.isLinkLocalAddress() && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    @Override
    public void onRoomUpdate(int online, int total, String message) {
        runOnUiThread(() -> {
            if (server == null) {
                return;
            }
            players.setText(online + " conectado" + (online == 1 ? "" : "s")
                    + " · " + total + " en la sala");
            startButton.setEnabled(online >= 2);
            if (message != null && !message.isEmpty()) {
                status.setText(message);
            }
        });
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private Button button(String value, int color) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
        return button;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        if (server != null) {
            server.stop();
            server = null;
        }
        super.onDestroy();
    }
}
