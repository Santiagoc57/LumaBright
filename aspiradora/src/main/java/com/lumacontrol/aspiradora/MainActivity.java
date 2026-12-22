package com.lumacontrol.aspiradora;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.lumacontrol.aspiradora.Ui.*;

public class MainActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private Robot robot;
    private Robot.Status st;
    private int[] parts, dnd;
    private boolean offline, busy;
    private String lastSig = "";
    private int tab;
    private FrameLayout root;
    private LinearLayout page, bar;
    private ScrollView scroll;
    private DialView dial;
    private TextView title, sub, banner;

    private final Runnable poll = new Runnable() { @Override public void run() { refresh(); h.postDelayed(this, offline ? 8000 : st != null && (st.cleaning() || st.returning()) ? 2000 : 3000); } };
    private Trail trail;
    private MapView mapView;
    private String job; // "zone" or "spot" while one of those is running
    private int prevState = -1;
    private long savedAt;
    private int zoneTimes = 1;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.dens = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("robot", MODE_PRIVATE);
        // adb: am start -n com.lumacontrol.aspiradora/.MainActivity --es token X [--es ip Y]
        String tk = getIntent().getStringExtra("token");
        if (Miio.validToken(tk)) prefs.edit().putString("token", tk.trim().toLowerCase()).apply();
        String ip = getIntent().getStringExtra("ip");
        if (ip != null && !ip.trim().isEmpty()) prefs.edit().putString("ip", ip.trim()).apply();
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root = new FrameLayout(this); root.setBackgroundColor(BG); setContentView(root);
        pinWifi();
        trail = Trail.of(this);
        Check.schedule(this);
        start();
    }

    private void start() {
        root.removeAllViews();
        String token = prefs.getString("token", null), ip = prefs.getString("ip", null);
        if (!Miio.validToken(token) || ip == null) { setup(); return; }
        robot = new Robot(new Miio(ip, token));
        scroll = new ScrollView(this); scroll.setClipToPadding(false);
        page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(dp(20), dp(26), dp(20), dp(120));
        scroll.addView(page); root.addView(scroll);
        tabBar();
        render();
    }

    @Override protected void onResume() { super.onResume(); if (robot != null) { h.removeCallbacks(poll); h.post(poll); } }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(poll); }
    @Override protected void onDestroy() {
        if (wifiCb != null) try { cm.unregisterNetworkCallback(wifiCb); } catch (Exception ignored) { }
        Miio.binder = null; io.shutdownNow(); super.onDestroy();
    }

    // When the Wi-Fi is weak Android sends traffic over 4G, where the robot can't be reached.
    // Asking for the Wi-Fi network itself (no internet needed) and binding our sockets to it keeps talking to the robot.
    private android.net.ConnectivityManager cm;
    private android.net.ConnectivityManager.NetworkCallback wifiCb;
    private volatile android.net.Network wifi;
    private void pinWifi() {
        cm = getSystemService(android.net.ConnectivityManager.class);
        Miio.binder = s -> { android.net.Network n = wifi; if (n != null) n.bindSocket(s); };
        wifiCb = new android.net.ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(android.net.Network n) { wifi = n; h.post(() -> { if (robot != null && offline) refresh(); }); }
            @Override public void onLost(android.net.Network n) { if (n.equals(wifi)) wifi = null; h.post(() -> { lastSig = ""; render(); }); }
        };
        try {
            cm.requestNetwork(new android.net.NetworkRequest.Builder()
                .addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), wifiCb);
        } catch (Exception e) { wifiCb = null; }
    }

    // ───────────────────────── first run ─────────────────────────

    private void setup() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(24), dp(48), dp(24), dp(40));
        sv.addView(col); root.addView(sv);
        DialView d = new DialView(this); d.set(-1, 0);
        col.addView(d, new LinearLayout.LayoutParams(-1, dp(220)));
        TextView t = text(this, "Hola, vamos a\nconocer tu aspiradora", 30, INK, SERIF); col.addView(t, lp(-1, -2, 18));
        col.addView(text(this, "La app habla directo con la Mop P por tu Wi-Fi, sin pasar por Xiaomi. Solo necesita su token: los 32 caracteres que te dio el extractor.", 15, MUTED, SANS), lp(-1, -2, 10));

        LinearLayout c = card(this); col.addView(c, lp(-1, -2, 22));
        c.addView(eyebrow(this, "Token"));
        EditText tok = field("32 letras y números", prefs.getString("token", "")); c.addView(tok, lp(-1, -2, 8));
        c.addView(eyebrow(this, "Dirección en tu Wi-Fi"), lp(-1, -2, 16));
        EditText ip = field("Se busca sola", prefs.getString("ip", "")); ip.setInputType(InputType.TYPE_CLASS_PHONE); c.addView(ip, lp(-1, -2, 8));
        TextView msg = text(this, "", 13.5f, MUTED, SANS); c.addView(msg, lp(-1, -2, 10));

        TextView find = pill("Buscar en mi Wi-Fi", false);
        find.setOnClickListener(v -> {
            msg.setText("Buscando…");
            io.execute(() -> {
                List<String[]> found = Miio.discover(2500);
                h.post(() -> {
                    if (found.isEmpty()) msg.setText("No contestó ningún aparato Xiaomi. Escribe la IP a mano (la muestra el extractor o tu router).");
                    else if (found.size() == 1) { ip.setText(found.get(0)[0]); msg.setText("Encontrado en " + found.get(0)[0]); }
                    else {
                        String[] items = new String[found.size()];
                        for (int i = 0; i < items.length; i++) items[i] = found.get(i)[0] + "   ·  id " + found.get(i)[1];
                        new android.app.AlertDialog.Builder(this).setTitle("¿Cuál es la aspiradora?")
                            .setItems(items, (dd, w) -> ip.setText(found.get(w)[0])).show();
                        msg.setText("Contestaron " + found.size() + " aparatos Xiaomi.");
                    }
                });
            });
        });
        c.addView(find, lp(-1, dp(50), 14));

        TextView go = pill("Conectar", true); col.addView(go, lp(-1, dp(56), 20));
        go.setOnClickListener(v -> {
            String tk = tok.getText().toString().trim(), a = ip.getText().toString().trim();
            if (!Miio.validToken(tk)) { msg.setText("El token debe tener 32 caracteres (0-9 y a-f)."); msg.setTextColor(CLAY); return; }
            if (a.isEmpty()) { msg.setText("Falta la dirección: toca «Buscar en mi Wi-Fi»."); msg.setTextColor(CLAY); return; }
            msg.setTextColor(MUTED); msg.setText("Probando…");
            io.execute(() -> {
                try {
                    Robot r = new Robot(new Miio(a, tk)); r.status();
                    h.post(() -> { prefs.edit().putString("token", tk.toLowerCase()).putString("ip", a).apply(); start(); h.removeCallbacks(poll); h.post(poll); });
                } catch (Exception e) {
                    h.post(() -> { msg.setTextColor(CLAY); msg.setText("No contestó. Revisa el token y que el teléfono esté en la misma Wi-Fi. (" + e.getClass().getSimpleName() + ")"); });
                }
            });
        });
    }

    private EditText field(String hint, String val) {
        EditText e = new EditText(this); e.setHint(hint); e.setText(val); e.setTextColor(INK); e.setHintTextColor(MUTED);
        e.setTextSize(16); e.setTypeface(Typeface_mono()); e.setSingleLine(true);
        e.setBackground(round(BG, 14)); e.setPadding(dp(14), dp(12), dp(14), dp(12));
        return e;
    }
    private static android.graphics.Typeface Typeface_mono() { return android.graphics.Typeface.MONOSPACE; }

    private TextView pill(String s, boolean primary) {
        TextView t = text(this, s, 15.5f, primary ? SURFACE : INK, SANS_MED);
        t.setGravity(Gravity.CENTER); t.setBackground(primary ? round(INK, 28) : outline(SURFACE, LINE, 28));
        return t;
    }

    // ───────────────────────── tabs ─────────────────────────

    private void tabBar() {
        bar = new LinearLayout(this); bar.setBackground(round(INK, 30)); bar.setPadding(dp(5), dp(5), dp(5), dp(5)); bar.setElevation(dp(8));
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-1, dp(60), Gravity.BOTTOM);
        l.setMargins(dp(40), 0, dp(40), dp(22)); root.addView(bar, l);
        paintBar();
    }
    private void paintBar() {
        bar.removeAllViews();
        String[] names = {"Hoy", "Mapa", "Limpieza", "Cuidado"};
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView t = text(this, names[i], 14, i == tab ? INK : 0xffb9b3a8, SANS_MED); t.setGravity(Gravity.CENTER);
            if (i == tab) t.setBackground(round(BG, 26));
            t.setOnClickListener(v -> { if (tab != k) { tab = k; paintBar(); lastSig = ""; render(); scroll.scrollTo(0, 0); if (k == 3) loadCare(); } });
            bar.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
        }
    }

    // ───────────────────────── data ─────────────────────────

    private void refresh() {
        if (busy) return; busy = true;
        io.execute(() -> {
            Robot.Status s = null;
            try { s = robot.status(); }
            catch (Exception e) {
                // The router may have given the robot a new address: look for it once.
                List<String[]> found = Miio.discover(1500);
                if (found.size() == 1 && !found.get(0)[0].equals(robot.m.ip())) {
                    robot.m.setIp(found.get(0)[0]); prefs.edit().putString("ip", found.get(0)[0]).apply();
                    try { s = robot.status(); } catch (Exception ignored) { }
                }
            }
            boolean moved = false;
            if (s != null) {
                Check.note(this, s);
                boolean run = s.cleaning() || s.returning() || s.paused();
                boolean wasRun = prevState == 3 || prevState == 6 || prevState == 7 || prevState == 4 || prevState == 2;
                if ((s.cleaning()) && !wasRun) trail.newRun();
                if (run) try { moved = trail.add(robot.positions()); } catch (Exception ignored) { }
                if ((moved && System.currentTimeMillis() - savedAt > 30000) || (wasRun && !run)) { trail.save(); savedAt = System.currentTimeMillis(); }
                if (!run) job = null;
                prevState = s.state;
            }
            Robot.Status fs = s; boolean fm = moved;
            h.post(() -> { busy = false; offline = fs == null; if (fs != null) st = fs; render(); if (fm && mapView != null) mapView.invalidate(); });
        });
    }

    private void loadCare() {
        io.execute(() -> {
            int[] p = null, d = null;
            try { p = robot.consumables(); } catch (Exception ignored) { }
            try { d = robot.dnd(); } catch (Exception ignored) { }
            int[] fp = p, fd = d;
            h.post(() -> { if (fp != null) parts = fp; if (fd != null) dnd = fd; lastSig = ""; render(); });
        });
    }

    /** Runs a command off the main thread; the screen already shows the new value. */
    private interface Cmd { void run(Robot r) throws Exception; }
    private void send(String what, Cmd c) {
        lastSig = ""; render();
        io.execute(() -> {
            try { c.run(robot); h.postDelayed(this::refresh, 900); }
            catch (Exception e) { h.post(() -> { Toast.makeText(this, "No se pudo: " + what, Toast.LENGTH_SHORT).show(); refresh(); }); }
        });
    }

    private String sig() {
        if (st == null) return "none" + offline + tab + (wifi != null);
        return tab + "|" + offline + (wifi != null) + "|" + st.state + st.error + st.battery + st.suction + st.water + st.mopMode + st.area + st.minutes
            + st.edge + st.volume + st.light + st.repeat + st.route + st.mopType + "|" + java.util.Arrays.toString(parts) + java.util.Arrays.toString(dnd);
    }

    // ───────────────────────── screens ─────────────────────────

    private void render() {
        if (page == null) return;
        String s = sig();
        if (s.equals(lastSig)) return;
        lastSig = s;
        page.removeAllViews(); dial = null;
        if (offline) {
            banner = text(this, wifi == null ? "El teléfono no está en el Wi-Fi de la casa. Conéctalo y vuelvo a intentar." : "El Wi-Fi está flojo aquí: no contesta la aspiradora. Sigo intentando…", 13.5f, CLAY, SANS_MED);
            banner.setBackground(round(CLAY_SOFT, 16)); banner.setPadding(dp(14), dp(10), dp(14), dp(10));
            page.addView(banner, lp(-1, -2, 0));
        }
        if (tab == 0) today(); else if (tab == 1) map(); else if (tab == 2) cleaning(); else care();
    }

    private void today() {
        TextView hello = text(this, greeting(), 14, MUTED, SANS); page.addView(hello, lp(-1, -2, offline ? 14 : 0));
        title = text(this, st == null ? "Conectando…" : Robot.stateText(st), 32, INK, SERIF);
        page.addView(title, lp(-1, -2, 2));

        dial = new DialView(this);
        int mode = st == null ? 5 : offline ? 5 : (st.error > 0 && st.error < 2000) ? 4 : st.cleaning() ? 1 : st.returning() ? 2 : st.docked() && st.battery < 100 ? 3 : 0;
        dial.set(st == null ? -1 : st.battery, mode);
        page.addView(dial, lp(-1, dp(290), 8));

        if (st != null) {
            String line = st.area > 0 || st.minutes > 0 ? "Última limpieza: " + st.area + " m² en " + st.minutes + " min" : "Sin limpiezas recientes";
            sub = text(this, line, 14, MUTED, SANS); sub.setGravity(Gravity.CENTER);
            page.addView(sub, lp(-1, -2, 0));
        }

        // big actions
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        boolean on = st != null && st.cleaning(), paused = st != null && st.paused();
        TextView main = pill(on ? "Pausar" : paused ? "Seguir" : "Limpiar", true);
        main.setTextSize(17);
        if (on) main.setBackground(round(CLAY, 30));
        main.setOnClickListener(v -> {
            if (st == null) return;
            int edge = st.edge;
            if (st.cleaning() && "spot".equals(job)) { st.state = 1; job = null; send("parar", Robot::stopSpot); }
            else if (st.cleaning() && "zone".equals(job)) { st.state = 2; send("pausar", Robot::pauseZone); }
            else if (st.paused() && "zone".equals(job)) { st.state = 3; send("seguir", r -> r.m.call("set_mode", new org.json.JSONArray().put(3).put(1))); }
            else if (st.cleaning()) { st.state = 2; send("pausar", r -> r.pause(edge)); }
            else { st.state = st.mopMode == 0 ? 3 : st.mopMode == 2 ? 7 : 6; send("empezar", r -> r.start(edge)); }
        });
        row.addView(main, new LinearLayout.LayoutParams(0, dp(62), 1));
        TextView home = roundBtn("⌂", "Base");
        home.setOnClickListener(v -> { if (st == null) return; st.state = 4; send("volver a la base", Robot::home); });
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(62), dp(62)); hl.leftMargin = dp(10); row.addView(home, hl);
        if (on || paused) {
            TextView stop = roundBtn("■", "Parar");
            stop.setOnClickListener(v -> {
                int edge = st.edge; String j = job; job = null; st.state = 1;
                send("parar", r -> { if ("zone".equals(j)) r.stopZone(); else if ("spot".equals(j)) r.stopSpot(); else r.stop(edge); });
            });
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(dp(62), dp(62)); sl.leftMargin = dp(10); row.addView(stop, sl);
        }
        page.addView(row, lp(-1, -2, 22));

        if (st == null) return;
        // what it will do
        LinearLayout c = card(this); page.addView(c, lp(-1, -2, 18));
        c.addView(eyebrow(this, "Qué hace"));
        c.addView(segmented(this, Robot.MOP, st.mopMode, i -> { st.mopMode = i; send("cambiar el modo", r -> r.mopMode(i)); }), lp(-1, -2, 10));
        if (st.mopMode != 0 && !st.mopAttached())
            c.addView(note("Para trapear, pon el tanque de agua con la mopa."), lp(-1, -2, 10));
        c.addView(eyebrow(this, "Potencia"), lp(-1, -2, 16));
        c.addView(segmented(this, Robot.SUCTION, clamp(st.suction, 0, 3), i -> { st.suction = i; send("cambiar la potencia", r -> r.suction(i)); }), lp(-1, -2, 10));
        if (st.mopMode != 0) {
            c.addView(eyebrow(this, "Agua"), lp(-1, -2, 16));
            c.addView(segmented(this, Robot.WATER, clamp(st.water - 11, 0, 2), i -> { st.water = 11 + i; send("cambiar el agua", r -> r.water(11 + i)); }), lp(-1, -2, 10));
        }

        TextView find = pill("Hacer sonar la aspiradora", false);
        find.setOnClickListener(v -> send("buscarla", Robot::find));
        page.addView(find, lp(-1, dp(52), 14));
    }

    private void map() {
        page.addView(text(this, "Mapa", 32, INK, SERIF), lp(-1, -2, offline ? 14 : 0));
        page.addView(text(this, "Se dibuja solo mientras limpia con la app abierta. Toca un punto para limpiar ahí, o mantén pulsado y arrastra para marcar una zona.", 14, MUTED, SANS), lp(-1, -2, 4));
        FrameLayout box = new FrameLayout(this); box.setBackground(round(SURFACE, 26)); box.setElevation(dp(1));
        if (mapView == null) {
            mapView = new MapView(this);
            mapView.set(trail, new MapView.Listener() {
                public void spot(double x, double y) { lastSig = ""; render(); }
                public void zone(double a, double b, double c, double d) { lastSig = ""; render(); }
            });
        }
        if (mapView.getParent() != null) ((ViewGroup) mapView.getParent()).removeView(mapView);
        box.addView(mapView, new FrameLayout.LayoutParams(-1, -1));
        if (trail.cells.isEmpty()) {
            TextView e = text(this, "Todavía no hay mapa.\nPon a limpiar la aspiradora con esta pantalla abierta y verás su recorrido.", 14, MUTED, SANS);
            e.setGravity(Gravity.CENTER); e.setPadding(dp(24), 0, dp(24), 0);
            box.addView(e, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        }
        page.addView(box, lp(-1, dp(400), 16));

        if (mapView.spot != null || mapView.zone != null) {
            LinearLayout c = card(this); page.addView(c, lp(-1, -2, 14));
            boolean isZone = mapView.zone != null;
            if (isZone) {
                double[] z = mapView.zone;
                c.addView(eyebrow(this, String.format(java.util.Locale.US, "Zona de %.1f × %.1f m", z[2] - z[0], z[3] - z[1])));
                c.addView(segmented(this, new String[]{"Una pasada", "Dos pasadas"}, zoneTimes - 1, i -> { zoneTimes = i + 1; lastSig = ""; render(); }), lp(-1, -2, 10));
            } else c.addView(eyebrow(this, "Limpia un cuadro de 1,5 m alrededor del punto"));
            LinearLayout row = new LinearLayout(this);
            TextView go = pill(isZone ? "Limpiar esta zona" : "Limpiar aquí", true);
            go.setOnClickListener(v -> {
                if (st == null) return;
                if (isZone) { double[] z = mapView.zone.clone(); int n = zoneTimes; job = "zone"; send("limpiar la zona", r -> r.zone(z[0], z[1], z[2], z[3], n)); }
                else { double[] p = mapView.spot.clone(); job = "spot"; send("limpiar el punto", r -> r.spot(p[0], p[1])); }
                st.state = 3; mapView.clearSelection(); tab = 0; paintBar(); lastSig = ""; render();
            });
            row.addView(go, new LinearLayout.LayoutParams(0, dp(54), 1));
            TextView no = pill("Cancelar", false);
            no.setOnClickListener(v -> { mapView.clearSelection(); lastSig = ""; render(); });
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(dp(120), dp(54)); nl.leftMargin = dp(10); row.addView(no, nl);
            c.addView(row, lp(-1, -2, 12));
        }

        if (!trail.cells.isEmpty()) {
            TextView clear = text(this, "Borrar el mapa y empezar de nuevo", 13.5f, MUTED, SANS_MED);
            clear.setGravity(Gravity.CENTER); clear.setPadding(0, dp(14), 0, dp(14));
            clear.setOnClickListener(v -> new android.app.AlertDialog.Builder(this).setMessage("¿Borrar el mapa dibujado? La aspiradora no pierde nada; solo se borra el dibujo de esta app.")
                .setPositiveButton("Borrar", (dd, w) -> { trail.clear(); mapView.clearSelection(); lastSig = ""; render(); })
                .setNegativeButton("No", null).show());
            page.addView(clear, lp(-1, -2, 8));
        }
    }

    private void cleaning() {
        page.addView(text(this, "Limpieza", 32, INK, SERIF), lp(-1, -2, offline ? 14 : 0));
        page.addView(text(this, "Se guarda en la aspiradora y vale para la próxima vez.", 14, MUTED, SANS), lp(-1, -2, 4));
        if (st == null) return;

        LinearLayout c = card(this); page.addView(c, lp(-1, -2, 20));
        c.addView(row("Pasada doble", "Limpia todo dos veces", st.repeat == 1, () -> { st.repeat = st.repeat == 1 ? 0 : 1; boolean v = st.repeat == 1; send("cambiar la pasada doble", r -> r.repeat(v)); }));
        c.addView(divider());
        c.addView(row("Bordes primero", "Repasa las paredes (solo la próxima limpieza)", st.edge == 2, () -> { st.edge = st.edge == 2 ? 0 : 2; boolean v = st.edge == 2; send("cambiar bordes", r -> r.edge(v)); }));

        LinearLayout m = card(this); page.addView(m, lp(-1, -2, 14));
        m.addView(eyebrow(this, "Ruta al trapear"));
        m.addView(segmented(this, new String[]{"En S  (rápida)", "En Y  (a fondo)"}, clamp(st.route, 0, 1), i -> { st.route = i; send("cambiar la ruta", r -> r.route(i)); }), lp(-1, -2, 10));

        LinearLayout r2 = card(this); page.addView(r2, lp(-1, -2, 14));
        r2.addView(eyebrow(this, "Volumen de la voz"));
        SeekBar vol = new SeekBar(this); vol.setMax(10); vol.setProgress(clamp(st.volume, 0, 10));
        vol.setProgressTintList(android.content.res.ColorStateList.valueOf(SAGE));
        vol.setThumbTintList(android.content.res.ColorStateList.valueOf(SAGE));
        TextView vv = text(this, volText(st.volume), 14, INK, SANS_MED);
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) { vv.setText(volText(p)); }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { int p = s.getProgress(); st.volume = p; send("cambiar el volumen", r -> r.volume(p)); }
        });
        r2.addView(vv, lp(-1, -2, 8)); r2.addView(vol, lp(-1, -2, 4));
        r2.addView(divider());
        r2.addView(row("Luz del botón", "El anillo de luz de la aspiradora", st.light == 1, () -> { st.light = st.light == 1 ? 0 : 1; boolean v = st.light == 1; send("cambiar la luz", r -> r.light(v)); }));

        // manual drive
        LinearLayout d = card(this); page.addView(d, lp(-1, -2, 14));
        d.addView(eyebrow(this, "Manejarla a mano"));
        d.addView(text(this, "Mantén pulsada una flecha.", 13.5f, MUTED, SANS), lp(-1, -2, 4));
        d.addView(pad(), lp(-1, -2, 12));
    }

    private void care() {
        page.addView(text(this, "Cuidado", 32, INK, SERIF), lp(-1, -2, offline ? 14 : 0));
        page.addView(text(this, "Batería, piezas y cuándo puede hacer ruido.", 14, MUTED, SANS), lp(-1, -2, 4));
        page.addView(battery(), lp(-1, -2, 20));
        LinearLayout c = card(this); page.addView(c, lp(-1, -2, 14));
        c.addView(eyebrow(this, "Piezas"));
        if (parts == null) c.addView(text(this, "Leyendo…", 14, MUTED, SANS), lp(-1, -2, 10));
        else for (int i = 0; i < 4; i++) {
            int left = Math.max(0, Robot.LIFE[i] - parts[i]), pct = Math.round(100f * left / Robot.LIFE[i]);
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(text(this, Robot.PARTS[i], 15, INK, SANS_MED), new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(text(this, left + " h", 14, pct < 10 ? CLAY : MUTED, SANS));
            final int part = i;
            TextView reset = text(this, "  Nueva", 13, SAGE, SANS_MED); reset.setPadding(dp(8), dp(4), 0, dp(4));
            reset.setOnClickListener(v -> new android.app.AlertDialog.Builder(this).setMessage("¿Pusiste " + Robot.PARTS[part].toLowerCase() + " nuevo? El contador vuelve a cero.")
                .setPositiveButton("Sí, es nuevo", (dd, w) -> { parts[part] = 0; send("reiniciar la pieza", rb -> rb.resetPart(part)); })
                .setNegativeButton("No", null).show());
            r.addView(reset);
            c.addView(r, lp(-1, -2, 14));
            c.addView(bar(pct), lp(-1, dp(8), 8));
        }

        LinearLayout d = card(this); page.addView(d, lp(-1, -2, 14));
        if (dnd == null) { d.addView(eyebrow(this, "No molestar")); d.addView(text(this, "Leyendo…", 14, MUTED, SANS), lp(-1, -2, 10)); }
        else {
            d.addView(row("No molestar", "Sin voz ni seguir limpiando tras cargar en esas horas", dnd[0] == 1, () -> {
                dnd[0] = dnd[0] == 1 ? 0 : 1; int[] x = dnd.clone(); send("cambiar no molestar", r -> r.setDnd(x)); }));
            if (dnd[0] == 1) {
                LinearLayout times = new LinearLayout(this);
                times.addView(timeChip("Desde", 1), new LinearLayout.LayoutParams(0, dp(64), 1));
                View sp = new View(this); times.addView(sp, new LinearLayout.LayoutParams(dp(10), 1));
                times.addView(timeChip("Hasta", 3), new LinearLayout.LayoutParams(0, dp(64), 1));
                d.addView(times, lp(-1, -2, 12));
            }
        }

        LinearLayout s = card(this); page.addView(s, lp(-1, -2, 14));
        s.addView(eyebrow(this, "Conexión"));
        s.addView(text(this, "IP " + prefs.getString("ip", "?") + (offline ? "  ·  sin respuesta" : "  ·  conectada"), 14, INK, SANS), lp(-1, -2, 8));
        TextView change = pill("Cambiar token o dirección", false);
        change.setOnClickListener(v -> { h.removeCallbacks(poll); page = null; root.removeAllViews(); setup(); });
        s.addView(change, lp(-1, dp(50), 12));
    }

    private View battery() {
        org.json.JSONObject t = Check.read(this);
        org.json.JSONArray runs = t.optJSONArray("runs"), ch = t.optJSONArray("charges");
        int nr = runs == null ? 0 : runs.length(), nc = ch == null ? 0 : ch.length();
        LinearLayout c = card(this);
        c.addView(eyebrow(this, "Batería"));
        LinearLayout big = new LinearLayout(this); big.setGravity(Gravity.BOTTOM);
        big.addView(text(this, String.format(java.util.Locale.US, "%.1f", t.optDouble("cycles", 0)).replace('.', ','), 40, INK, SERIF));
        big.addView(text(this, "  ciclos de carga contados", 14, MUTED, SANS), new LinearLayout.LayoutParams(-2, -2));
        c.addView(big, lp(-1, -2, 6));
        int health = Tracker.health(runs);
        String hText = health >= 0 ? "Salud estimada: " + health + " %" + (health < 75 ? "  ·  ya rinde bastante menos" : health < 90 ? "  ·  empieza a gastarse" : "  ·  como nueva")
            : "Para estimar la salud necesito 6 limpiezas de al menos 3 m² (llevo " + nr + ").";
        c.addView(text(this, hText, 14.5f, health >= 0 && health < 75 ? CLAY : INK, SANS_MED), lp(-1, -2, 8));
        if (nr > 0) {
            double recent = Tracker.perM2(runs, nr - 5, nr);
            c.addView(text(this, String.format(java.util.Locale.US, "Gasta %.0f %% por cada 10 m² (últimas limpiezas)", recent * 10), 14, MUTED, SANS), lp(-1, -2, 6));
            c.addView(new Spark(this, runs), lp(-1, dp(56), 10));
        }
        if (nc > 0) {
            double m = Tracker.minPerPct(ch, nc - 5, nc) * 100;
            c.addView(text(this, String.format(java.util.Locale.US, "Carga completa: unas %d h %02d min", (int) m / 60, (int) m % 60), 14, MUTED, SANS), lp(-1, -2, 6));
        }
        long since = t.optLong("since", 0);
        if (since > 0) c.addView(text(this, "Contando desde el " + new java.text.SimpleDateFormat("d 'de' MMMM", new java.util.Locale("es")).format(new java.util.Date(since))
            + ". Se revisa sola cada 15 min cuando estás en el Wi-Fi de la casa.", 12.5f, MUTED, SANS), lp(-1, -2, 10));
        TextView tip = text(this, "Para cuidarla: déjala en la base entre limpiezas, no la dejes descargada días y, si la guardas, que quede a media carga.", 13, SAGE, SANS);
        tip.setBackground(round(SAGE_SOFT, 14)); tip.setPadding(dp(12), dp(9), dp(12), dp(9));
        c.addView(tip, lp(-1, -2, 12));
        return c;
    }

    /** Small bars: battery % per 10 m² of each cleaning, oldest left. Taller = spends more. */
    static class Spark extends View {
        private final org.json.JSONArray runs; private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Spark(Context c, org.json.JSONArray r) { super(c); runs = r; }
        @Override protected void onDraw(android.graphics.Canvas c) {
            int n = Math.min(24, runs.length()), from = runs.length() - n; if (n == 0) return;
            double max = 0; for (int i = from; i < runs.length(); i++) max = Math.max(max, Tracker.perM2(runs, i, i + 1));
            float w = getWidth() / (float) 24, gap = w * 0.3f;
            for (int i = 0; i < n; i++) {
                double v = Tracker.perM2(runs, from + i, from + i + 1);
                float bh = (float) (getHeight() * (max > 0 ? v / max : 0)); float x = i * w;
                p.setColor(i == n - 1 ? SAGE : LINE);
                c.drawRoundRect(x, getHeight() - Math.max(bh, dp(3)), x + w - gap, getHeight(), dp(3), dp(3), p);
            }
        }
    }

    // ───────────────────────── pieces ─────────────────────────

    private View timeChip(String label, int idx) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER);
        l.setBackground(round(BG, 18));
        l.addView(text(this, label, 12, MUTED, SANS));
        l.addView(text(this, String.format("%02d:%02d", dnd[idx], dnd[idx + 1]), 20, INK, SERIF));
        l.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> {
            dnd[idx] = hh; dnd[idx + 1] = mm; int[] x = dnd.clone(); send("cambiar la hora", r -> r.setDnd(x));
        }, dnd[idx], dnd[idx + 1], true).show());
        return l;
    }

    private View pad() {
        GridLayout g = new GridLayout(this); g.setColumnCount(3); g.setRowCount(3);
        String[] sym = {"", "▲", "", "◀", "", "▶", "", "▼", ""};
        int[] dir = {0, 1, 0, 2, 0, 3, 0, 4, 0};
        int size = dp(66);
        for (int i = 0; i < 9; i++) {
            View v;
            if (dir[i] == 0) v = new View(this);
            else {
                TextView t = text(this, sym[i], 20, INK, SANS); t.setGravity(Gravity.CENTER); t.setBackground(round(BG, 33));
                final int dd = dir[i];
                t.setOnTouchListener((vv, e) -> {
                    if (e.getAction() == MotionEvent.ACTION_DOWN) { vv.setBackground(round(SAGE_SOFT, 33)); drive(dd); }
                    else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) { vv.setBackground(round(BG, 33)); drive(5); }
                    return true;
                });
                v = t;
            }
            GridLayout.LayoutParams l = new GridLayout.LayoutParams(); l.width = size; l.height = size; l.setMargins(dp(4), dp(4), dp(4), dp(4));
            g.addView(v, l);
        }
        LinearLayout wrap = new LinearLayout(this); wrap.setGravity(Gravity.CENTER); wrap.addView(g);
        return wrap;
    }

    private volatile int driving = 5;
    private void drive(int dir) {
        driving = dir;
        if (dir == 5) { io.execute(() -> { try { robot.move(5); } catch (Exception ignored) { } }); return; }
        new Thread(() -> {
            while (driving == dir) { try { robot.move(dir); Thread.sleep(150); } catch (Exception e) { break; } }
        }).start();
    }

    private View row(String t, String s, boolean on, Runnable flip) {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, dp(6), 0, dp(6));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(this, t, 16, INK, SANS_MED));
        tx.addView(text(this, s, 13, MUTED, SANS));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        View tg = toggle(this, on, v -> flip.run());
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(52), dp(30)); tl.leftMargin = dp(12); r.addView(tg, tl);
        r.setOnClickListener(v -> flip.run());
        return r;
    }

    private View divider() { View v = new View(this); v.setBackgroundColor(LINE); v.setLayoutParams(lp(-1, dp(1), 10)); return v; }

    private View bar(int pct) {
        FrameLayout f = new FrameLayout(this); f.setBackground(round(BG, 4));
        View fill = new View(this); fill.setBackground(round(pct < 10 ? CLAY : SAGE, 4));
        f.addView(fill, new FrameLayout.LayoutParams(0, -1));
        f.post(() -> { ViewGroup.LayoutParams l = fill.getLayoutParams(); l.width = f.getWidth() * Math.max(2, pct) / 100; fill.setLayoutParams(l); });
        return f;
    }

    private TextView note(String s) {
        TextView t = text(this, s, 13.5f, CLAY, SANS_MED); t.setBackground(round(CLAY_SOFT, 14)); t.setPadding(dp(12), dp(9), dp(12), dp(9)); return t;
    }

    private TextView roundBtn(String icon, String label) { Context c = this;
        TextView t = text(c, icon + "\n" + label, 12, INK, SANS_MED); t.setGravity(Gravity.CENTER);
        t.setBackground(outline(SURFACE, LINE, 31)); t.setLineSpacing(0, 0.9f);
        return t;
    }

    private static String volText(int v) { return v == 0 ? "Muda" : "Nivel " + v; }
    private static int clamp(int v, int a, int b) { return Math.max(a, Math.min(b, v)); }
    private static String greeting() {
        int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return hr < 12 ? "Buenos días" : hr < 19 ? "Buenas tardes" : "Buenas noches";
    }
}
