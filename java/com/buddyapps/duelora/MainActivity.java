package com.buddyapps.duelora;

import org.json.JSONArray;
import org.json.JSONObject;

import android.app.Activity;
import com.buddyapps.duelora.play.R;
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
    private String selectedGame = "cards-deck";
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
    private final String[] labels = {"Tres en raya", "Piedra, papel o tijera", "Cartas al azar", "Duelo de mazos", "Tres coronas"};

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

    private final TextView[] modes=new TextView[5];

    private void tile(LinearLayout row,String title,int icon,View.OnClickListener action){
        TextView t=badge(title,12);
        t.setSingleLine(true);
        t.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        t.setCompoundDrawablesWithIntrinsicBounds(0,icon,0,0);
        t.setCompoundDrawablePadding(dp(4));
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(action);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
        lp.setMargins(dp(2),0,dp(2),0);
        row.addView(t,lp);
    }

    private void modeTile(LinearLayout row,int index,String label,int icon){
        tile(row,label,icon,v->{games.setSelection(index);selectGame(index);});
        modes[index]=(TextView)row.getChildAt(row.getChildCount()-1);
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

    private android.widget.FrameLayout frame;
    private LinearLayout gameScreen;
    private android.webkit.WebView web;
    private android.webkit.ValueCallback<Uri[]> files;
    private String exportData;
    private TextView hint;

    private void leavePlayer(){
        if(web==null) return;
        frame.removeView(gameScreen);
        gameScreen.removeView(web);
        web.stopLoading();
        web.destroy();
        web=null;
        gameScreen=null;
    }

    private void joinInvite(String input){
        String url=input.trim();
        if(!url.matches("http://[0-9.]{7,15}:[0-9]{1,5}/[?]key=[A-Z2-9]{6}")){
            status.setText("Pega el enlace completo de invitación, incluido el código.");
            return;
        }
        Uri uri=Uri.parse(url);
        try{
            if(uri.getPort()<1||uri.getPort()>65535||!InetAddress.getByName(uri.getHost()).isSiteLocalAddress())
                throw new IllegalArgumentException();
        }catch(Exception e){status.setText("Usa una dirección privada de tu Wi-Fi.");return;}
        if(address.length()>0){
            status.setText("Desactiva tu servidor antes de unirte a otro.");
            return;
        }
        showPlayer(uri,false);
    }

    private void showPlayer(Uri url,boolean local){
        leavePlayer();
        gameScreen=new LinearLayout(this);
        gameScreen.setOrientation(LinearLayout.VERTICAL);
        gameScreen.setBackgroundColor(BG);
        LinearLayout bar=new LinearLayout(this);
        tab(bar,"‹ Inicio",false,v->{leavePlayer();showMap();});
        bar.addView(badge(!local?"Invitado":address.length()==0?"Individual":"Anfitrión",14),
                new LinearLayout.LayoutParams(0,-1,1));
        tab(bar,"Servidor",false,v->{leavePlayer();showPanel(true);});
        gameScreen.addView(bar,-1,dp(52));
        web=new android.webkit.WebView(this);
        web.setBackgroundColor(BG);
        android.webkit.WebSettings config=web.getSettings();
        config.setAllowFileAccess(false);
        config.setAllowContentAccess(false);
        config.setDomStorageEnabled(true);
        config.setJavaScriptEnabled(true);
        config.setUserAgentString(config.getUserAgentString()+" DueloraApp/1");
        web.setWebViewClient(new android.webkit.WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView w,android.webkit.WebResourceRequest req){
                return true;
            }
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(android.webkit.WebView w,android.webkit.WebResourceRequest req){
                Uri u=req.getUrl();
                if("http".equals(u.getScheme()) && url.getAuthority().equals(u.getAuthority())) return null;
                return new android.webkit.WebResourceResponse("text/plain","UTF-8",new java.io.ByteArrayInputStream(new byte[0]));
            }
            @Override public void onReceivedError(android.webkit.WebView w,android.webkit.WebResourceRequest req,android.webkit.WebResourceError err){
                if(req.isForMainFrame() && web==w){
                    Toast.makeText(MainActivity.this,"No se pudo conectar. Comprueba la red y el enlace de sala.",Toast.LENGTH_LONG).show();
                }
            }
        });
        web.setWebChromeClient(new android.webkit.WebChromeClient(){
            @Override public boolean onShowFileChooser(android.webkit.WebView w,android.webkit.ValueCallback<Uri[]> cb,FileChooserParams params){
                if(files!=null) return false;
                files=cb;
                try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json"),41);}
                catch(Exception e){files=null;cb.onReceiveValue(null);}
                return true;
            }
            @Override public boolean onJsPrompt(android.webkit.WebView w,String origin,String message,String data,android.webkit.JsPromptResult result){
                if(!"duelora-export".equals(message)||data==null||data.length()>2100000||exportData!=null){
                    result.cancel();return true;
                }
                try{
                    JSONObject json=new JSONObject(data);
                    String name=json.getString("name").replaceAll("[^A-Za-z0-9._-]","_");
                    exportData=json.getJSONObject("value").toString();
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                        .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,name),42);
                    result.confirm("ok");
                }catch(Exception e){exportData=null;result.cancel();}
                return true;
            }
        });
        gameScreen.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        frame.addView(gameScreen);
        web.loadUrl(url.toString());
    }

    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        Uri uri=result==RESULT_OK && data!=null?data.getData():null;
        if(request==41 && files!=null){
            files.onReceiveValue(uri==null?null:new Uri[]{uri});
            files=null;
        }
        if(request==42 && exportData!=null){
            String json=exportData;
            exportData=null;
            if(uri==null) return;
            try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                out.write(json.getBytes(StandardCharsets.UTF_8));
                out.flush();
                Toast.makeText(this,"Archivo guardado",Toast.LENGTH_SHORT).show();
            }catch(Exception e){Toast.makeText(this,"No se pudo guardar el archivo",Toast.LENGTH_LONG).show();}
        }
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
        if(web!=null){leavePlayer();showMap();}
        else if (settings.getVisibility()==View.VISIBLE) showMap();
        else super.onBackPressed();
    }

    private void buildMap() {
        frame = new android.widget.FrameLayout(this);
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
        TextView brand=badge(" DUELORA",16);
        brand.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_crown,0,0,0);
        top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView count = badge(" "+catalogCardCount()+" ",14);
        count.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_gallery,0,0,0);
        count.setBackground(surface(0xff08152a,0xff122747,0xff22416b));
        count.setContentDescription(catalogCardCount()+" cartas en el catálogo");
        count.setOnClickListener(v->launch("gallery"));
        top.addView(count);
        roomInfo = badge("Solo",14);
        roomInfo.setOnClickListener(v->showPanel(true));
        top.addView(roomInfo);
        world.addView(top,-1,dp(56));

        LinearLayout sea = new LinearLayout(this);
        sea.setOrientation(LinearLayout.VERTICAL);
        sea.setGravity(Gravity.CENTER_HORIZONTAL);
        world.setMinimumHeight(dp(650));
        world.addView(sea,new LinearLayout.LayoutParams(-1,dp(555),1));
        sea.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xff142750,0xff463196,0xff0c2349}));
        TextView tag=badge("✦   MULTIVERSE   ✦",15);
        tag.setTextColor(0xffffda68);
        tag.setPadding(0,dp(22),0,dp(4));
        sea.addView(tag);
        islandTitle=badge("Duelo de mazos",27);
        sea.addView(islandTitle);
        subtitle=badge("1 contra 1   •   5 rondas",15);
        sea.addView(subtitle);
        android.widget.ImageView art=new android.widget.ImageView(this);
        try(InputStream input=getAssets().open("duel.png")){
            art.setImageBitmap(android.graphics.BitmapFactory.decodeStream(input));
        }catch(IOException ignored){}
        art.setContentDescription("Abrir mis mazos");
        art.setPadding(dp(12),dp(10),dp(12),dp(10));
        art.setOnClickListener(v->launch("decks"));
        sea.addView(art,new LinearLayout.LayoutParams(-1,dp(152),1));
        LinearLayout choices=new LinearLayout(this);
        choices.setPadding(dp(10),0,dp(10),0);
        modeTile(choices,3,"Mazos",R.drawable.ic_decks);
        modeTile(choices,2,"Al azar",R.drawable.ic_random);
        modeTile(choices,4,"Tres coronas",R.drawable.ic_crown);
        sea.addView(choices,-1,dp(68));
        TextView mode=badge("Rondas y minijuegos",14);
        mode.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_more,0,0,0);
        mode.setBackground(surface(0xff244482,0xff152955,0xff5684d4));
        mode.setOnClickListener(v->showPanel(false));
        sea.addView(new View(this),1,dp(8));
        sea.addView(mode,dp(210),dp(44));
        sea.addView(new View(this),1,dp(14));
        play=button("BATALLAR",0xffffcf22);
        play.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));
        play.setTextSize(23);
        play.setTextColor(0xff542405);
        play.setBackgroundTintList(null);
        play.setBackground(surface(0xffffef88,0xffffbb07,0xffff9600));
        play.setElevation(dp(6));
        play.setOnClickListener(v->launch("battle"));
        sea.addView(play,dp(226),dp(65));
        hint=badge("Individual · Entrena contra Nova",13);
        hint.setPadding(0,dp(10),0,dp(14));
        sea.addView(hint);
        LinearLayout nav=new LinearLayout(this);
        nav.setPadding(dp(5),dp(5),dp(5),dp(5));
        tile(nav,"Mis cartas",R.drawable.ic_album,v->launch("album"));
        tile(nav,"Galería",R.drawable.ic_gallery,v->launch("gallery"));
        tile(nav,"Mazos",R.drawable.ic_decks,v->launch("decks"));
        tile(nav,"Sobres",R.drawable.ic_packs,v->launch("packs"));
        tile(nav,"Servidor",R.drawable.ic_server,v->showPanel(true));
        nav.getChildAt(4).setBackground(surface(0xff204e84,0xff0f315a,0xff295894));
        world.addView(nav,-1,dp(74));
        frame.addView(settings);
        setContentView(frame);
        selectGame(3);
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

        Button back=button("‹   Volver al inicio",PURPLE);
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
        status = text("Servidor apagado. Actívalo para recibir invitados por Wi-Fi.", 17, Color.WHITE, true);
        status.setPadding(0, dp(12), 0, dp(12));
        card.addView(status);
        hostButton = button("Activar modo servidor", PURPLE);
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
        Button share=button("Compartir invitación",PURPLE);
        share.setOnClickListener(v->{
            if(address.length()==0){
                Toast.makeText(this,"Activa el modo servidor primero.",Toast.LENGTH_SHORT).show();
                return;
            }
            Intent inviteIntent=new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT,address.getText().toString());
            startActivity(Intent.createChooser(inviteIntent,"Invitar a Duelora"));
        });
        card.addView(share);
        collectionButton = button("Entrar a jugar y ver colección", CYAN);
        collectionButton.setEnabled(false);
        collectionButton.setOnClickListener(v -> launch("battle"));
        collectionButton.setTextColor(BG); card.addView(collectionButton);

        android.widget.EditText invite=new android.widget.EditText(this);
        invite.setHint("Pega el enlace de otra sala");
        invite.setSingleLine(true);
        invite.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        card.addView(text("UNIRME A OTRA SALA",13,CYAN,true));
        card.addView(invite);
        Button paste=button("Pegar invitación",PURPLE);
        paste.setOnClickListener(v->{
            ClipboardManager c=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            ClipData clip=c.getPrimaryClip();
            if(clip!=null && clip.getItemCount()>0) invite.setText(clip.getItemAt(0).getText());
        });
        card.addView(paste);
        Button join=button("Unirme como jugador",PURPLE);
        join.setOnClickListener(v->joinInvite(invite.getText().toString()));
        card.addView(join);
        TextView help = text("En casa, conectaos a la misma Wi-Fi. Fuera de casa, activa tu punto de acceso y pide al rival que se conecte antes de abrir la sala. No necesitáis Internet.\n\nActiva el servidor y comparte la invitación. En el otro móvil, abre Servidor y pega el enlace o ábrelo en Safari o Chrome. Si no conecta, comprueba el aislamiento de dispositivos de la red. Usa una red de confianza.",14,0xffcfdefb,false);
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
        gameCard.addView(text("CARTAS Y MINIJUEGOS", 12, CYAN, true));
        Spinner gamePicker = games = new Spinner(this);
        ArrayAdapter<String> gameAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{"Tres en raya", "Piedra, papel o tijera",
                        "Duelo aleatorio de cartas", "Duelo de mazos","Tres coronas"});
        gameAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        gamePicker.setAdapter(gameAdapter);
        gamePicker.setSelection(3);
        gameCard.addView(gamePicker);
        Spinner packPicker = new Spinner(this);
        ArrayList<String> packLabels = new ArrayList<>();
        packLabels.add("Todas las temporadas · " + catalogCardCount() + " cartas");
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
                refreshTitle();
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
                packPicker.setVisibility((position==2||position==4)?View.VISIBLE:View.GONE);
                roundsPicker.setVisibility((position>0&&position<4)?View.VISIBLE:View.GONE);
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
        Button choose=button("Aplicar y volver",PURPLE);
        choose.setOnClickListener(v->showMap());
        gameCard.addView(choose);
        settings=scroll;
        buildMap();
    }

    private void refreshTitle() {
        subtitle.setText(selectedGame.equals("cards-crowns")?"Gana 3 rondas · Los empates no cuentan":"1 contra 1" + (selectedGame.equals("ttt") ? "" : "   •   "+selectedRounds+" rondas"));
        play.setText(selectedGame.startsWith("cards")?"BATALLAR":"JUGAR");
    }

    private void selectGame(int position) {
        islandTitle.setText(labels[position]);
        for(int i=0;i<modes.length;i++) if(modes[i]!=null){
            boolean chosen=i==position;
            modes[i].setSelected(chosen);
            modes[i].setBackground(chosen?surface(0xff5d419b,0xff342460,0xffffd15c):
                surface(0xff232c68,0xff121c4e,0xff445785));
        }

        String[] games = {"ttt", "rps", "cards", "cards-deck", "cards-crowns"};
        String[] titles = {"Tres en raya", "Piedra, papel o tijera",
                "Duelo aleatorio de cartas", "Duelo de mazos", "Tres coronas"};
        String[] descriptions = {
                "Dos jugadores · turnos alternos · el servidor valida cada movimiento.",
                "Dos jugadores · elección simultánea · el servidor valida el resultado.",
                "Roba una carta aleatoria, lánzala y activa su poder.",
                "Equipa un mazo y lanza una de tus cinco cartas por ronda. Conservas las otras cuatro.",
                "Elige entre cinco cartas. Consigue tres victorias antes que tu rival. Los empates no dan coronas."
        };
        selectedGame = games[position];
        refreshTitle();
        gameTitle.setText(titles[position]);
        gameDescription.setText(descriptions[position]);
    }

    private void toggleServer() {
        if(loading) return;
        if(server!=null && address.length()==0){
            if(findLocalIpv4()==null){status.setText("Conecta el Wi-Fi o activa tu punto de acceso.");return;}
            server.stop();
            server=null;
        }
        if (server != null) {
            server.stop();
            server = null;
            hint.setText("Individual · Entrena contra Nova");
            hostButton.setText("Activar modo servidor");
            collectionButton.setEnabled(false);
            address.setText("");
            roomCode.setText("");
            players.setText("Aún no hay jugadores conectados.");
            startButton.setEnabled(false);
            roomInfo.setText("Solo");  status.setText("La sala se ha cerrado.");
            return;
        }
        startRoom(null);
    }

    private boolean loading;
    private void launch(String page) {
        if(server==null) startRoom(page);
        else openPlayer(page);
    }

    private void startRoom(String page) {
        if(loading) return;
        boolean solo=page!=null;
        String network=solo?null:findLocalIpv4();
        if(!solo && network==null){
            showPanel(true);
            status.setText("Conecta ambos teléfonos a la misma Wi-Fi o activa un punto de acceso.");
            return;
        }
        String ip=solo?"127.0.0.1":network;
        loading=true;
        hostButton.setEnabled(false);
        play.setText("CARGANDO…");
        status.setText("Preparando las cartas…");
        new Thread(()->{
            try {
                LocalGameServer room=new LocalGameServer(this,getAssets(),this,InetAddress.getByName(ip));
                room.start();
                runOnUiThread(()->{
                    if(isDestroyed() || isFinishing()){room.stop();return;}
                    server=room;
                    loading=false;
                    refreshTitle();
                    hostButton.setEnabled(true);
                    hostButton.setText(solo?"Activar modo servidor":"Desactivar servidor");
                    hint.setText(solo?"Individual · Entrena contra Nova":"Servidor activo · Duelo por Wi-Fi");
                    collectionButton.setEnabled(!solo);
                    roomInfo.setText(solo?"Solo":"Wi-Fi");
                    address.setText(solo?"":baseUrl(ip));
                    roomCode.setText(solo?"Modo individual":"Código de sala: "+room.getRoomKey());
                    status.setText(solo?"Modo individual. Activa el servidor para invitar a otra persona.":"Comparte el enlace con tu rival.");
                    if(page!=null) openPlayer(page);
                });
            }catch(Exception e){
                runOnUiThread(()->{
                    loading=false;
                    refreshTitle();
                    hostButton.setEnabled(true);
                    showPanel(true);
                    status.setText("No se pudo abrir la sala: "+e.getMessage());
                });
            }
        },"duelora-catalog").start();
    }

    private String baseUrl(String ip){
        return "http://"+ip+":"+server.getPort()+"/?key="+server.getRoomKey();
    }

    private void openPlayer(String page){
        boolean solo=address.length()==0;
        Uri url=Uri.parse(solo?baseUrl("127.0.0.1"):address.getText().toString()).buildUpon()
            .encodedFragment("host="+server.hostKey+"&page="+page+"&mode="+selectedGame+
                "&rounds="+selectedRounds+"&pack="+selectedPack).build();
        showPlayer(url,true);
    }

    private void copyInvite() {
        if(server==null || address.length()==0){
            Toast.makeText(this,"Necesitas una sala en Wi-Fi.",Toast.LENGTH_LONG).show();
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
                        String name = network.getName().toLowerCase(java.util.Locale.ROOT);
                        if (name.startsWith("wlan") || name.startsWith("ap")
                                || name.startsWith("swlan") || name.startsWith("softap") || name.startsWith("wifi") || name.startsWith("eth")) {
                            return address.getHostAddress();
                        }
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
            if(address.length()==0) return;
            roomInfo.setText("Wi-Fi · "+online); startButton.setEnabled(online >= 2);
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
        leavePlayer();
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
