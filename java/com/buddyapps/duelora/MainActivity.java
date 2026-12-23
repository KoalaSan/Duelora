package com.buddyapps.duelora;

import org.json.JSONArray;
import org.json.JSONObject;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MainActivity extends Activity implements LocalGameServer.Listener {
    private static final int BG = 0xff0a2046;
    private static final int PANEL = Color.rgb(29, 29, 45);
    private static final int PURPLE = 0xff1968ce;
    private static final int CYAN = 0xffffd446;
    private LocalGameServer server;
    private TextView status;
    private TextView address;
    private TextView roomCode;
    private TextView players;
    private Button hostButton;
    private Button startButton;
    private Button collectionButton;
    private TextView gameTitle;
    private TextView gameDescription;
    private String selectedGame = "ttt";
    private int selectedRounds = 5;
    private String selectedPack = "*";
    private List<PackOption> packOptions = new ArrayList<>();

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        packOptions = loadPackOptions();
        buildScreen();
    }

    private ScrollView settings, home;
    private LinearLayout roomPanel, gamePanel;
    private Button play;
    private TextView roomInfo, islandTitle, subtitle;
    private Spinner games;
    private final String[] labels = {"Tres en raya", "Piedra, papel o tijera", "Cartas al azar", "Duelo de mazos"};

    private android.graphics.drawable.GradientDrawable surface(int top, int bottom, int edge) {
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top,bottom});
        bg.setCornerRadius(dp(15));
        bg.setStroke(dp(2),edge);
        return bg;
    }

    private TextView badge(String label, int size) {
        TextView t = text(label,size,Color.WHITE,true);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));
        t.setShadowLayer(dp(3),0,dp(2),0xff071636);
        t.setPadding(dp(4),dp(4),dp(4),dp(4));
        return t;
    }

    private void tab(LinearLayout row, String label, boolean active, View.OnClickListener action) {
        TextView t = badge(label,14);
        if(active) {
            t.setBackground(surface(0xffffef87,0xffffb416,0xffffde54));
            t.setTextColor(0xff542508);
            t.setShadowLayer(0,0,0,0);
        }
        t.setOnClickListener(action);
        row.addView(t,new LinearLayout.LayoutParams(0,-1,1));
    }

    private void showPanel(boolean room) {
        home.setVisibility(View.GONE);
        settings.setVisibility(View.VISIBLE);
        roomPanel.setVisibility(room ? View.VISIBLE : View.GONE);
        gamePanel.setVisibility(room ? View.GONE : View.VISIBLE);
        settings.scrollTo(0,0);
    }

    private void showMap() {
        settings.setVisibility(View.GONE);
        home.setVisibility(View.VISIBLE);
    }

    @Override public void onBackPressed() {
        if (settings.getVisibility()==View.VISIBLE) showMap();
        else super.onBackPressed();
    }

    private void buildMap() {
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i.consumeSystemWindowInsets();
        });
        frame.setBackgroundColor(0xff0a1c39);
        home = new ScrollView(this);
        home.setFillViewport(true);
        frame.addView(home);
        LinearLayout world = new LinearLayout(this);
        world.setOrientation(LinearLayout.VERTICAL);
        world.setGravity(Gravity.CENTER_HORIZONTAL);
        home.addView(world);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8),dp(5),dp(8),dp(5));
        top.setBackgroundColor(0xff0b1c37);
        top.addView(badge("🦊  DUELORA",17),new LinearLayout.LayoutParams(0,-2,1));
        TextView count = badge(" 🃏 "+catalogCardCount()+" ",14);
        count.setBackground(surface(0xff08152a,0xff122747,0xff22416b));
        count.setContentDescription(catalogCardCount()+" cartas en el catálogo");
        count.setOnClickListener(v->showPanel(false));
        top.addView(count);
        roomInfo = badge("⚡ Local",14);
        roomInfo.setOnClickListener(v->showPanel(true));
        top.addView(roomInfo);
        world.addView(top,-1,dp(56));

        LinearLayout sea = new LinearLayout(this);
        sea.setOrientation(LinearLayout.VERTICAL);
        sea.setGravity(Gravity.CENTER_HORIZONTAL);
        world.setMinimumHeight(dp(650));
        try (InputStream stream=getAssets().open("island.png")) {
            android.graphics.Bitmap picture=android.graphics.BitmapFactory.decodeStream(stream);
            sea.setBackground(new android.graphics.drawable.BitmapDrawable(getResources(),picture){
                @Override public int getMinimumHeight(){return 0;}
                @Override public int getMinimumWidth(){return 0;}
                @Override public void draw(android.graphics.Canvas canvas){
                    float w=getBounds().width(), h=getBounds().height();
                    float scale=Math.min(w/picture.getWidth(),h/picture.getHeight());
                    android.graphics.Matrix transform=new android.graphics.Matrix();
                    transform.setScale(scale,scale);
                    transform.postTranslate((w-picture.getWidth()*scale)/2,(h-picture.getHeight()*scale)/2);
                    android.graphics.BitmapShader water=new android.graphics.BitmapShader(picture,
                        android.graphics.Shader.TileMode.CLAMP,android.graphics.Shader.TileMode.MIRROR);
                    water.setLocalMatrix(transform);
                    android.graphics.Paint brush=new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
                    brush.setShader(water);
                    canvas.drawRect(0,0,w,h,brush);
                }
            });
        } catch(IOException e){sea.setBackgroundColor(0xff1268cb);}
        world.addView(sea,new LinearLayout.LayoutParams(-1,dp(520),1));
        LinearLayout tools=new LinearLayout(this);
        tools.setPadding(dp(14),dp(9),dp(14),0);
        for(boolean isRoom:new boolean[]{false,true}){
            TextView tool=badge(isRoom?"📡 Sala":"🎮 Juegos",14);
            tool.setBackground(surface(0xbb174b91,0xcc0b2856,0x4464dfff));
            tool.setOnClickListener(v->showPanel(isRoom));
            tools.addView(tool,dp(104),dp(48));
            if(!isRoom) tools.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        }
        sea.addView(tools,-1,-2);
        LinearLayout selector=new LinearLayout(this);
        selector.setGravity(Gravity.CENTER);
        TextView prev=badge("‹",32), next=badge("›",32);
        prev.setContentDescription("Juego anterior");
        next.setContentDescription("Juego siguiente");
        prev.setOnClickListener(v->cycle((games.getSelectedItemPosition()+3)%4));
        next.setOnClickListener(v->cycle((games.getSelectedItemPosition()+1)%4));
        selector.addView(prev,dp(48),dp(55));
        islandTitle=badge(labels[0],26);
        islandTitle.setSingleLine();
        islandTitle.setAutoSizeTextTypeUniformWithConfiguration(12,26,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        islandTitle.setOnClickListener(v->showPanel(false));
        selector.addView(islandTitle,new LinearLayout.LayoutParams(0,dp(54),1));
        selector.addView(next,dp(48),dp(55));
        sea.addView(selector,-1,-2);
        subtitle=badge("1 / 4   •   2 jugadores",16);
        subtitle.setTextColor(0xffffdc54);
        sea.addView(subtitle);
        sea.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));
        play=button("EMPEZAR",0xffffcf22);
        play.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));
        play.setTextSize(23);
        play.setTextColor(0xff542405);
        play.setBackgroundTintList(null);
        play.setBackground(surface(0xffffef88,0xffffbb07,0xffff9600));
        play.setElevation(dp(6));
        play.setOnClickListener(v->{
            if(server==null) toggleServer();
            if(startButton.isEnabled()) startButton.performClick();
            showPanel(true);
        });
        sea.addView(play,dp(226),dp(65));
        TextView hint=badge("Dos teléfonos · Una misma red Wi-Fi",13);
        hint.setPadding(0,dp(10),0,dp(14));
        sea.addView(hint);
        LinearLayout nav=new LinearLayout(this);
        nav.setPadding(dp(5),dp(5),dp(5),dp(5));
        tab(nav,"🎮\nJuegos",false,v->showPanel(false));
        tab(nav,"⚔️\nDuelo",true,v->play.performClick());
        tab(nav,"🃏\nColección",false,v->{
            if(server==null) toggleServer();
            if(server==null) showPanel(true); else openLocalGuest();
        });
        tab(nav,"📡\nSala",false,v->showPanel(true));
        world.addView(nav,-1,dp(74));
        frame.addView(settings);
        setContentView(frame);
        showMap();
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(28), dp(24), dp(28));
        root.setBackgroundColor(BG);
        scroll.addView(root);

        Button back=button("‹   Volver a la isla",PURPLE);
        back.setOnClickListener(v->showMap());
        root.addView(back);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        roomPanel=card; card.setBackground(surface(0xff164688,0xff0d2854,0xff347ccc));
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
        collectionButton = button("Entrar a jugar y ver colección", CYAN);
        collectionButton.setEnabled(false);
        collectionButton.setOnClickListener(v -> openLocalGuest());
        collectionButton.setTextColor(BG); card.addView(collectionButton);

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
        gamePanel=gameCard; gameCard.setBackground(surface(0xff164688,0xff0d2854,0xff347ccc));
        LinearLayout.LayoutParams gameParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gameParams.topMargin = dp(16);
        root.addView(gameCard, gameParams);
        gameCard.addView(text("JUEGOS DISPONIBLES", 12, CYAN, true));
        Spinner gamePicker = games = new Spinner(this);
        ArrayAdapter<String> gameAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{"Tres en raya", "Piedra, papel o tijera",
                        "Duelo aleatorio de cartas", "Duelo de mazos"});
        gameAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        gamePicker.setAdapter(gameAdapter);
        gameCard.addView(gamePicker);
        Spinner packPicker = new Spinner(this);
        ArrayList<String> packLabels = new ArrayList<>();
        packLabels.add("Todos los paquetes · " + catalogCardCount() + " cartas");
        for (PackOption pack : packOptions) {
            packLabels.add(pack.name + " · " + pack.count);
        }
        ArrayAdapter<String> packAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, packLabels);
        packAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        packPicker.setAdapter(packAdapter);
        packPicker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedPack = position == 0 ? "*" : packOptions.get(position - 1).id;
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        Spinner roundsPicker = new Spinner(this);
        ArrayAdapter<String> roundsAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, new String[]{"5 rondas", "10 rondas", "20 rondas"});
        roundsAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        roundsPicker.setAdapter(roundsAdapter);
        gameCard.addView(packPicker);
        gameCard.addView(roundsPicker);
        roundsPicker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedRounds = new int[]{5, 10, 20}[position];
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        gameTitle = text("Tres en raya", 22, Color.WHITE, true);
        gameTitle.setPadding(0, dp(10), 0, dp(4));
        gameCard.addView(gameTitle);
        gameDescription = text("Dos jugadores · turnos alternos · el servidor valida "
                + "cada movimiento.", 14, Color.rgb(190, 190, 208), false);
        gameCard.addView(gameDescription);
        gamePicker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectGame(position);
                packPicker.setVisibility(position==2?View.VISIBLE:View.GONE);
                roundsPicker.setVisibility(position>=2?View.VISIBLE:View.GONE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        players = text("Aún no hay jugadores conectados.", 14, Color.WHITE, true);
        players.setPadding(0, dp(14), 0, dp(12));
        card.addView(players);
        startButton = button("Iniciar partida", CYAN);
        startButton.setTextColor(BG);
        startButton.setEnabled(false);
        startButton.setOnClickListener(v -> {
            if (server != null) {
                server.startGame(selectedGame, selectedRounds, selectedPack);
            }
        });
        card.addView(startButton);

        TextView footer = text("Las partidas se alojan en este teléfono. No se crean cuentas "
                + "ni se envían datos a Internet.", 13, Color.rgb(145, 145, 166), false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(22), 0, dp(8));
        root.addView(footer);
        Button choose=button("Volver al mapa",PURPLE);
        choose.setOnClickListener(v->showMap());
        gameCard.addView(choose);
        settings=scroll;
        buildMap();
    }

    private void cycle(int index) {
        games.setSelection(index);
        selectGame(index);
    }

    private void selectGame(int position) {
        islandTitle.setText(labels[position]);
        subtitle.setText((position+1)+" / 4   •   2 jugadores");
        String[] games = {"ttt", "rps", "cards", "cards-deck"};
        String[] titles = {"Tres en raya", "Piedra, papel o tijera",
                "Duelo aleatorio de cartas", "Duelo de mazos"};
        String[] descriptions = {
                "Dos jugadores · turnos alternos · el servidor valida cada movimiento.",
                "Dos jugadores · elección simultánea · el servidor valida el resultado.",
                "Roba una carta aleatoria, lánzala y activa su poder.",
                "Cada jugador debe seleccionar un mazo de cartas que posea en su colección."
        };
        selectedGame = games[position];
        gameTitle.setText(titles[position]);
        gameDescription.setText(descriptions[position]);
    }

    private void toggleServer() {
        if (server != null) {
            server.stop();
            server = null;
            hostButton.setText("Crear sala local");
            collectionButton.setEnabled(false);
            address.setText("");
            roomCode.setText("");
            players.setText("Aún no hay jugadores conectados.");
            startButton.setEnabled(false);
            roomInfo.setText("⚡ Local"); play.setText("EMPEZAR"); status.setText("La sala se ha cerrado.");
            return;
        }
        String ip = findLocalIpv4();
        if (ip == null) {
            status.setText("Conecta este teléfono a una Wi-Fi o activa un punto de acceso "
                    + "para alojar la sala.");
            return;
        }
        try {
            server = new LocalGameServer(this, getAssets(), this, InetAddress.getByName(ip));
            server.start();
            String invite = "http://" + ip + ":" + server.getPort()
                    + "/?key=" + server.getRoomKey();
            roomInfo.setText("🟢 0"); play.setText("VER SALA"); hostButton.setText("Cerrar sala");
            collectionButton.setEnabled(true);
            address.setText(invite);
            roomCode.setText("Código de sala: " + server.getRoomKey());
            status.setText("Sala activa · Comparte el enlace con tus invitados.");
            Toast.makeText(this, "Servidor local iniciado", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            if (server != null) server.stop();
            server = null;
            collectionButton.setEnabled(false);
            status.setText("No se pudo iniciar el servidor: " + e.getMessage());
        }

    }

    private void openLocalGuest() {
        if (server == null || address.getText().length() == 0) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address.getText().toString())));
        } catch (Exception e) {
            Toast.makeText(this, "No hay un navegador disponible para abrir la colección.",
                    Toast.LENGTH_LONG).show();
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

    private List<PackOption> loadPackOptions() {
        ArrayList<PackOption> result = new ArrayList<>();
        try (InputStream input = getAssets().open("cards/catalog/packs.json")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (bytes.size() + count > 256 * 1024) {
                    throw new IOException("El manifiesto de paquetes es demasiado grande.");
                }
                bytes.write(buffer, 0, count);
            }
            JSONArray manifests = new JSONArray(new String(bytes.toByteArray(),
                    StandardCharsets.UTF_8));
            for (int i = 0; i < manifests.length(); i++) {
                JSONObject manifest = manifests.getJSONObject(i);
                result.add(new PackOption(manifest.getString("id"),
                        manifest.getString("name"), manifest.getInt("active_count")));
            }
            return result;
        } catch (Exception e) {
            throw new IllegalStateException("No se pudieron leer los paquetes del catálogo.", e);
        }
    }

    private int catalogCardCount() {
        int count = 0;
        for (PackOption pack : packOptions) {
            count += pack.count;
        }
        return count;
    }

    @Override
    public void onRoomUpdate(int online, int total, String message) {
        runOnUiThread(() -> {
            if (server == null) {
                return;
            }
            players.setText(online + " conectado" + (online == 1 ? "" : "s")
                    + " · " + total + " en la sala");
            roomInfo.setText("🟢 "+online); play.setText(online<2?"VER SALA":server.isAwaitingNextRound()?"SIGUIENTE":"EMPEZAR"); startButton.setEnabled(online >= 2);
            if (message != null && !message.isEmpty()) {
                status.setText(message);
            }
            if (server.isAwaitingNextRound()) {
                startButton.setText("Siguiente ronda");
            } else {
                startButton.setText("Iniciar partida");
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

    private static final class PackOption {
        final String id;
        final String name;
        final int count;

        PackOption(String id, String name, int count) {
            this.id = id;
            this.name = name;
            this.count = count;
        }
    }
}
