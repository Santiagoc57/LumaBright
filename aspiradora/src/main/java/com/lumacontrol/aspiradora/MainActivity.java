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
    /** 0 the house; the rest are pages over it. */
    private static final int HOUSE = 0, CARE = 1, CLEANING = 2, SCHEDULES = 3, HABITS = 4, LINK = 5, BOXES = 6, PARTS = 7, BATTERY = 8, STATS = 9, ROUTINE = 10;
    private int screen; private boolean choosing; // choosing: the «Limpiar» panel for the whole house is open
    private FrameLayout root;
    private LinearLayout page;
    private ScrollView scroll;

    private final Runnable poll = new Runnable() { @Override public void run() { refresh(); h.postDelayed(this, offline ? 8000 : robot != null && robot.viaCloud() ? 6000 : st != null && (st.cleaning() || st.returning()) ? 2000 : 3000); } };
    private Trail trail;
    private MapView mapView;
    private String job; // "spot" while one is running
    private final List<Integer> chosen = new java.util.ArrayList<>(); private int openRoom = -1; // rooms to clean, in order; the one whose settings are open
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
        root = new FrameLayout(this); root.setBackgroundColor(BG); setContentView(root);
        pinWifi();
        trail = Trail.of(this);
        Check.schedule(this); Sched.arm(this);
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        start();
    }

    private void start() {
        root.removeAllViews(); mapRoot = null; mapView = null; sheet = null; draftWalls = null; draftZones = null; draftFurn = null; screen = HOUSE; choosing = false; chosen.clear();
        robot = Home.robot(this);
        if (robot == null) { setup(); return; }
        heard = false; if (st == null) st = Home.lastStatus(this); // what it was doing last time, until it answers
        if (parts == null) parts = ints("parts"); if (dnd == null) dnd = ints("dnd");
        buildMap();
        scroll = new ScrollView(this); scroll.setClipToPadding(false); scroll.setBackgroundColor(BG);
        page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(dp(20), dp(10), dp(20), dp(32)); page.setClipToPadding(false); page.setClipChildren(false);
        scroll.addView(page); root.addView(scroll);
        render();
        long t = getIntent().getLongExtra("run", 0); getIntent().removeExtra("run"); if (t != 0) onNewIntent(new android.content.Intent().putExtra("run", t));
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
            @Override public void onLost(android.net.Network n) { if (n.equals(wifi)) wifi = null; h.post(() -> { again(); }); }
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
        ImageView d = new ImageView(this); d.setImageResource(R.drawable.ic_robot);
        col.addView(d, new LinearLayout.LayoutParams(-1, dp(150)));
        TextView t = text(this, "Hola, vamos a\nconocer tu aspiradora", 30, INK, SANS_MED); col.addView(t, lp(-1, -2, 18));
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
        TextView xi = text(this, "¿Sin token? Entra con tu cuenta de Xiaomi y lo busco yo", 14, SAGE, SANS_MED);
        xi.setGravity(Gravity.CENTER); xi.setPadding(0, dp(16), 0, dp(16));
        xi.setOnClickListener(v -> startActivityForResult(new android.content.Intent(this, LoginActivity.class), 50));
        col.addView(xi, lp(-1, -2, 6));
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
        TextView t = text(this, s, 15.5f, primary ? ON : INK, SANS_MED);
        t.setGravity(Gravity.CENTER); t.setBackground(primary ? round(SAGE, 28) : outline(SURFACE, LINE, 28));
        return t;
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
                Miio lm = robot.local();
                if (lm != null && found.size() == 1 && !found.get(0)[0].equals(lm.ip())) {
                    lm.setIp(found.get(0)[0]); prefs.edit().putString("ip", found.get(0)[0]).apply();
                    try { s = robot.status(); } catch (Exception ignored) { }
                }
            }
            boolean moved = false;
            if (s != null) {
                moved = Home.observe(this, robot, s);
                if (!(s.cleaning() || s.returning() || s.paused())) job = null;
                if (s.cleaning() || s.returning()) h.post(() -> Watch.start(this));
            }
            Robot.Status fs = s; boolean fm = moved;
            h.post(() -> { busy = false; offline = fs == null; why = fs == null && robot != null ? robot.why() : null; if (fs != null) { st = fs; heard = true; } if (page != null) checkEnded(); render(); if (fm && mapView != null) mapView.invalidate(); });
        });
    }

    private void loadCare() {
        io.execute(() -> {
            int[] p = null, d = null;
            try { p = robot.consumables(); } catch (Exception ignored) { }
            try { d = robot.dnd(); } catch (Exception ignored) { }
            int[] fp = p, fd = d;
            h.post(() -> { if (fp != null) { parts = fp; prefs.edit().putString("parts", java.util.Arrays.toString(fp)).apply(); } if (fd != null) { dnd = fd; prefs.edit().putString("dnd", java.util.Arrays.toString(fd)).apply(); } again(); });
        });
    }

    private int[] ints(String key) {
        try { org.json.JSONArray a = new org.json.JSONArray(prefs.getString(key, "")); int[] v = new int[a.length()]; for (int i = 0; i < v.length; i++) v[i] = a.getInt(i); return v; }
        catch (Exception e) { return null; }
    }

    /** Runs a command off the main thread; the screen already shows the new value. */
    private interface Cmd { void run(Robot r) throws Exception; }
    private void send(String what, Cmd c) {
        tick(); again();
        io.execute(() -> {
            try { c.run(robot); h.postDelayed(this::refresh, 900); }
            catch (Exception e) { h.post(() -> {
                Toast.makeText(this, "No se pudo: " + what, Toast.LENGTH_SHORT).show();
                Robot.Status was = Home.lastStatus(this); if (was != null) st = was; // take back what the screen had assumed
                again(); refresh();
            }); }
        });
    }

    private String sig() {
        String s = screen + "|" + stateTitle() + stateLine() + java.util.Arrays.toString(parts) + java.util.Arrays.toString(dnd);
        return st == null ? s : s + st.save();
    }

    // ───────────────────────── screens ─────────────────────────

    private String why;     // what Xiaomi's cloud said when it couldn't reach it either
    private boolean heard; // it has answered since the app opened
    private void go(int s) {
        screen = s; again(); scroll.scrollTo(0, 0);
        if (s == CARE || s == PARTS || s == HABITS) loadCare(); if (s == STATS) monthBack = 0;
    }
    private void render() {
        if (page == null) return;
        if (screen == HOUSE && (mapView.touching || sheet.busy())) { mapView.invalidate(); return; } // not under the finger: the next poll does it
        String s = sig();
        if (s.equals(lastSig)) return;
        lastSig = s;
        page.removeAllViews();
        scroll.setVisibility(screen == HOUSE ? View.GONE : View.VISIBLE); mapRoot.setVisibility(screen == HOUSE ? View.VISIBLE : View.GONE);
        switch (screen) {
            case HOUSE: map(); break;
            case CARE: header("Cuidado", null); care(); break;
            case CLEANING: header("Limpieza y sonido", "Se guarda en la aspiradora y vale para la próxima vez."); cleaning(); break;
            case SCHEDULES: header("Programaciones", null); page.addView(schedules(), lp(-1, -2, 16)); break;
            case HABITS: header("Hábitos y silencio", null); page.addView(quiet(), lp(-1, -2, 16)); page.addView(habits(), lp(-1, -2, 14)); break;
            case LINK: header("Conexión y copia", null); link(); break;
            case BOXES: header("Depósito y agua", null); page.addView(boxes(), lp(-1, -2, 16)); break;
            case PARTS: header("Piezas", null); page.addView(pieces(), lp(-1, -2, 16)); break;
            case BATTERY: header("Batería", null); page.addView(battery(), lp(-1, -2, 16)); break;
            case ROUTINE: routinePage(); break;
            default: header("Tus limpiezas", null); page.addView(stats(), lp(-1, -2, 16)); page.addView(monthCard(), lp(-1, -2, 14));
        }
    }
    /** Title of a page with its way back; says so when what's below is not live. */
    private void header(String name, String under) {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text(this, "‹", 34, INK, SANS); back.setGravity(Gravity.CENTER); back.setPadding(0, 0, 0, dp(6)); back.setContentDescription("Volver"); back.setOnClickListener(v -> onBackPressed());
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(44), dp(48)); bl.leftMargin = -dp(14); r.addView(back, bl);
        r.addView(text(this, name, 24, INK, SANS_MED)); page.addView(r);
        if (under != null) page.addView(text(this, under, 14, MUTED, SANS), lp(-1, -2, 2));
        if (offline) {
            TextView b = note((why != null ? why + ". " : wifi == null ? "El teléfono no está en el Wi-Fi de la casa. " : "La aspiradora no contesta. ") + (st == null ? "Sigo intentando." : "Ves lo último que se supo, " + Say.ago(System.currentTimeMillis() - prefs.getLong("lastAt", 0)) + "."));
            page.addView(b, lp(-1, -2, 12));
        }
    }

    /** What it's doing, in a few words. */
    private String stateTitle() {
        if (st == null) return offline ? Home.lastText(this, "Sin conexión") : "Conectando";
        if (st.cleaning() && !(st.error > 0 && st.error < 2000)) {
            if (Scan.active(this)) return "Escaneando la casa";
            double[] at = trail.robot; int room = at == null ? -1 : mapView.roomAt(at[0], at[1]);
            return (st.mopMode == 2 ? "Trapeando" : "Limpiando") + (room >= 0 ? " " + mapView.plan.name(room) : "");
        }
        return Robot.stateText(st);
    }
    private String stateLine() {
        if (!heard && !offline) return st == null ? "Buscando la aspiradora" : "Conectando";
        if (offline) return (why != null ? why : wifi == null ? "Sin el Wi-Fi de la casa" : "No contesta") + (st == null ? "" : ", visto " + Say.ago(System.currentTimeMillis() - prefs.getLong("lastAt", 0)));
        String net = robot != null && robot.viaCloud() ? ", por internet" : "";
        if (st.cleaning()) {
            String step = Jobs.line(this, mapView.plan); if (step != null) return step + ", batería " + st.battery + " %" + net;
            int left = prefs.getBoolean("part", false) ? 0 : Say.left(Home.history(this), st.area, st.minutes);
            return (left > 0 ? "Termina en unos " + left + " min" : st.area + " m² en " + st.minutes + " min") + ", batería " + st.battery + " %" + net;
        }
        return "Batería " + st.battery + " %" + net;
    }

    /** How it cleans: power, what it does and water. */
    private void modes(LinearLayout c) {
        c.addView(eyebrow(this, "Potencia"));
        c.addView(buttons(Robot.SUCTION, new int[]{R.drawable.i_moon, R.drawable.i_fan1, R.drawable.i_fan2, R.drawable.i_fan3}, clamp(st.suction, 0, 3),
            i -> { st.suction = i; send("cambiar la potencia", r -> { Jobs.changed(this, 1, i); r.suction(i); }); }), lp(-1, -2, 8));
        c.addView(segmented(this, new String[]{"Aspirar", "Ambos", "Trapear"}, clamp(st.mopMode, 0, 2), i -> { st.mopMode = i; send("cambiar el modo", r -> { Jobs.changed(this, 0, i); r.mopMode(i); }); }), lp(-1, -2, 12));
        if (st.mopMode == 0) return;
        if (!st.mopAttached()) c.addView(note("Para trapear, pon el tanque de agua con la mopa."), lp(-1, -2, 10));
        c.addView(eyebrow(this, "Agua"), lp(-1, -2, 12));
        c.addView(segmented(this, Robot.WATER, clamp(st.water - 11, 0, 2), i -> { st.water = 11 + i; send("cambiar el agua", r -> { Jobs.changed(this, 2, 11 + i); r.water(11 + i); }); }), lp(-1, -2, 8));
    }

    /** The same for one room: nothing is sent, it's remembered for every time that room is cleaned. */
    private void roomModes(LinearLayout c, int id) {
        org.json.JSONObject o = Jobs.opts(this, id); int[] h = Queue.how(new org.json.JSONObject(), o, usualHow(), false);
        c.addView(buttons(Robot.SUCTION, new int[]{R.drawable.i_moon, R.drawable.i_fan1, R.drawable.i_fan2, R.drawable.i_fan3}, clamp(h[1], 0, 3), i -> roomSet(id, "suction", i)));
        c.addView(segmented(this, new String[]{"Aspirar", "Ambos", "Trapear"}, clamp(h[0], 0, 2), i -> roomSet(id, "mop", i)), lp(-1, -2, 12));
        c.addView(segmented(this, new String[]{"Una pasada", "Dos pasadas"}, h[3], i -> roomSet(id, "times", i + 1)), lp(-1, -2, 10));
        if (h[0] == 0) return;
        boolean noTank = st != null && !st.mopAttached(); if (noTank) c.addView(note("Para trapear, pon el tanque de agua con la mopa."), lp(-1, -2, 10));
        if ("wood".equals(o.optString("floor"))) { if (!noTank) c.addView(text(this, "Con poca agua, porque el suelo es de madera.", 13.5f, MUTED, SANS), lp(-1, -2, 12)); return; }
        c.addView(eyebrow(this, "Agua"), lp(-1, -2, 12));
        c.addView(segmented(this, Robot.WATER, clamp(h[2] - 11, 0, 2), i -> roomSet(id, "water", 11 + i)), lp(-1, -2, 8));
    }
    /** How it cleans now; before it has ever answered, plain vacuuming. */
    private int[] usualHow() { return st == null ? new int[]{0, 1, 11, 0} : new int[]{st.mopMode, st.suction, st.water, st.repeat}; }
    private void roomSet(int id, String k, Object v) { tick(); try { Jobs.setOpts(this, id, Jobs.opts(this, id).put(k, v)); } catch (Exception ignored) { } again(); }

    private void notYet() { Toast.makeText(this, "Todavía no hay conexión con la aspiradora", Toast.LENGTH_SHORT).show(); }
    /** Sends it to one or several places. */
    private void clean(String what, org.json.JSONArray places) {
        if (st == null) { notYet(); return; }
        stopPicking(); sheet.close(); job = null; st.state = st.mopMode == 0 ? 3 : st.mopMode == 2 ? 7 : 6; Watch.start(this);
        send(what, r -> Jobs.start(this, r, places));
    }

    /** Only to draw the map. From the dock and with battery, or the robot may not keep it. */
    private void scanHouse() {
        if (st == null || offline) { notYet(); return; }
        String no = !st.docked() ? "Ponla primero en su base: si sale de otro sitio, el mapa no se guarda." : st.battery < 60 ? "Espera a que cargue un poco más: tiene que recorrer toda la casa sin parar." : null;
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this).setTitle("Escanear la casa");
        if (no != null) b.setMessage(no).setPositiveButton("Entendido", null);
        else b.setMessage("Va pegada a las paredes y con la potencia más baja, para hacer el mapa. Aspira un poco, porque no conozco en este modelo un modo de solo escanear.\n\nAbre las puertas y no la pares ni la levantes hasta que vuelva sola. Si hace un mapa nuevo, puede reemplazar el que tienes, con sus cuartos.")
            .setNegativeButton("Cancelar", null).setPositiveButton("Escanear", (d, w) -> {
                stopPicking(); sheet.close(); job = null; st.state = 3; Watch.start(this); send("escanear la casa", r -> Scan.start(this, r)); });
        b.show();
    }

    /** Start, pause or carry on, whatever fits now. */
    private void mainAction() {
        if (st == null) return;
        int edge = st.edge;
        if (st.cleaning() && "spot".equals(job)) { st.state = 1; job = null; send("parar", Robot::stopSpot); }
        else if (st.cleaning() && Jobs.zone(this)) { st.state = 2; send("pausar", Robot::pauseZone); }
        else if (st.paused() && Jobs.zone(this)) { st.state = 3; send("seguir", Robot::resumeZone); }
        else if (st.cleaning()) { st.state = 2; send("pausar", r -> r.pause(edge)); }
        else { boolean more = st.paused(); st.state = st.mopMode == 0 ? 3 : st.mopMode == 2 ? 7 : 6; Watch.start(this); send("empezar", r -> { if (more) r.start(edge); else Jobs.house(this, r); }); }
        again();
    }

    // ───────────── icons ─────────────

    private ImageView ic(int res, int color, int sizeDp) {
        ImageView v = new ImageView(this); v.setImageResource(res); v.setColorFilter(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))); return v;
    }
    /** A round floating button with an icon (the map's tools). */
    private View fab(int res, boolean on, String label, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(on ? round(SAGE, 22) : round(SURFACE, 22)); f.setElevation(dp(on ? 4 : 3));
        ImageView i = ic(res, on ? ON : INK, 20);
        f.addView(i, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        f.setContentDescription(label); f.setOnClickListener(l);
        f.setOnLongClickListener(v -> { Toast.makeText(this, label, Toast.LENGTH_SHORT).show(); return true; });
        return f;
    }
    /** A row of plain buttons, one chosen. */
    private View buttons(String[] labels, int[] icons, int sel, Ui.Pick pick) {
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < labels.length; i++) {
            final int k = i; boolean on = i == sel;
            LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setGravity(Gravity.CENTER);
            b.setBackground(on ? round(SAGE, 18) : outline(BG, LINE, 18));
            b.addView(ic(icons[i], on ? ON : MUTED, 24));
            TextView t = text(this, labels[i], 13.5f, on ? ON : INK, SANS_MED); t.setGravity(Gravity.CENTER); t.setMaxLines(1); b.addView(t, lp(-1, -2, 4));
            b.setOnClickListener(v -> { if (k != sel) pick.on(k); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(70), 1); if (i > 0) l.leftMargin = dp(8); row.addView(b, l);
        }
        return row;
    }

    private org.json.JSONObject past; // the finished cleaning on the map
    private long lastRunSeen = -1;    // to notice when one ends with the app open
    private void openRun(org.json.JSONObject run) { stopPicking(); past = run; Plan q = Plan.of(this, run); mapView.foreign = q == null || q.tag != Maps.tag(this); if (mapView.foreign) mapView.plan(q, 0, 0); mapView.replay(Home.path(run)); mapView.gaps(Home.gaps(run)); sheet.close(); again(); }
    private org.json.JSONObject runOf(long t) {
        org.json.JSONArray h = Home.history(this); for (int i = h.length() - 1; i >= 0; i--) if (h.optJSONObject(i).optLong("t") == t) return h.optJSONObject(i);
        return null;
    }
    /** From the notice of a finished cleaning. */
    @Override protected void onNewIntent(android.content.Intent i) {
        super.onNewIntent(i); long t = i.getLongExtra("run", 0); if (t == 0 || page == null || editing()) return;
        org.json.JSONObject run = runOf(t); if (run != null) { screen = HOUSE; openRun(run); }
    }
    /** A cleaning that has just ended opens its summary, unless the person is busy with something. */
    private void checkEnded() {
        org.json.JSONArray h = Home.history(this); long t = h.length() == 0 ? 0 : h.optJSONObject(h.length() - 1).optLong("t");
        boolean ended = lastRunSeen >= 0 && t > lastRunSeen; lastRunSeen = t;
        if (ended && screen == HOUSE && !editing() && !choosing && chosen.isEmpty() && mapView.pick == 0 && mapView.spot == null && mapView.box == null && !sheet.isOpen() && !mapView.touching) openRun(h.optJSONObject(h.length() - 1));
    }
    /** A past cleaning: watch it again, keep it or share it. */
    private void runPanel() {
        org.json.JSONObject run = past; String rooms = mapView.roomsOf(run); List<double[]> gaps = Home.gaps(run);
        panel.addView(text(this, Ticket.when(run), 20, INK, SANS_MED));
        panel.addView(text(this, run.optInt("area") + " m² en " + run.optInt("min") + " min" + (rooms.isEmpty() ? "" : ". " + rooms), 14, MUTED, SANS), lp(-1, -2, 2));
        LinearLayout row = new LinearLayout(this); boolean canSave = android.os.Build.VERSION.SDK_INT >= 29;
        TextView a = pill("Repetir", false), b = pill("Guardar", false), c = pill("Compartir", false);
        a.setOnClickListener(v -> { tick(); mapView.replay(Home.path(run)); });
        String file = "Limpieza " + new java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", java.util.Locale.US).format(new java.util.Date(run.optLong("t")));
        b.setOnClickListener(v -> picture(() -> Ticket.draw(this, run), file, false)); c.setOnClickListener(v -> picture(() -> Ticket.draw(this, run), file, true));
        for (TextView t : canSave ? new TextView[]{a, b, c} : new TextView[]{a, c}) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(50), 1); if (t != a) l.leftMargin = dp(8); row.addView(t, l); }
        panel.addView(row, lp(-1, -2, 16));
        boolean redo = !gaps.isEmpty() && st != null && !st.cleaning() && !st.paused() && System.currentTimeMillis() - run.optLong("t") < 12 * 3600000L;
        if (!gaps.isEmpty()) panel.addView(text(this, gaps.size() == 1 ? "En naranja, el hueco por donde no pasó." : "En naranja, los " + gaps.size() + " huecos por donde no pasó.", 14, CLAY, SANS), lp(-1, -2, 14));
        if (redo) {
            org.json.JSONArray todo = new org.json.JSONArray(); for (double[] g : gaps) todo.put(Jobs.rect(g[0] - 0.1, g[1] - 0.1, g[2] + 0.1, g[3] + 0.1, 1));
            TextView go = pill(gaps.size() == 1 ? "Repasar el hueco" : "Repasar los huecos", true); go.setOnClickListener(v -> clean("repasar los huecos", todo)); panel.addView(go, lp(-1, dp(56), 10));
        }
        TextView ok = pill("Listo", !redo); ok.setOnClickListener(v -> { stopPicking(); again(); }); panel.addView(ok, lp(-1, dp(redo ? 50 : 56), 10));
    }
    private void picture(java.util.function.Supplier<android.graphics.Bitmap> draw, String file, boolean share) {
        io.execute(() -> {
            try {
                android.graphics.Bitmap b = draw.get();
                if (share) {
                    android.net.Uri u = Shared.put(this, b);
                    android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/png").putExtra(android.content.Intent.EXTRA_STREAM, u).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    i.setClipData(android.content.ClipData.newRawUri("", u));
                    h.post(() -> startActivity(android.content.Intent.createChooser(i, "Compartir la limpieza"))); return;
                }
                android.content.ContentValues v = new android.content.ContentValues(); v.put("_display_name", file + ".png");
                v.put("mime_type", "image/png"); v.put("relative_path", "Pictures/Luma Aspiradora");
                android.net.Uri u = getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                try (java.io.OutputStream o = getContentResolver().openOutputStream(u)) { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); }
                h.post(() -> { tick(); Toast.makeText(this, "Guardada en tus fotos", Toast.LENGTH_SHORT).show(); });
            } catch (Exception e) { h.post(() -> Toast.makeText(this, "No se pudo hacer la imagen", Toast.LENGTH_SHORT).show()); }
        });
    }
    /** A soft tap under the finger; quiet if the phone has touch vibration off. */
    private void tick() { root.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK); }

    private boolean planBusy; private String planMsg;

    // ───────────────────────── the map ─────────────────────────

    private FrameLayout mapRoot, over;   // over: state, tools and hints floating on the map
    private Sheet sheet;                 // the controls, stuck to the bottom
    private LinearLayout panel; private ScrollView panelBox; // takes the sheet's place while choosing, picking or editing
    private org.json.JSONArray draftWalls, draftZones, draftFurn; // what's being edited; nothing is saved until «Guardar»
    private String draftWas; private boolean savingWalls;

    private boolean editing() { return draftWalls != null; }
    private void again() { lastSig = ""; render(); }

    /** Round tools under the state: spot, zone, edit, whole house. */
    private View mapTools() {
        LinearLayout col = new LinearLayout(this);
        int[] icons = {R.drawable.i_pin, R.drawable.i_zone, R.drawable.i_edit, R.drawable.i_target};
        String[] names = {"Limpiar un punto", "Limpiar una zona", "Editar paredes y zonas", "Ver toda la casa"};
        View.OnClickListener[] acts = {
            v -> { boolean was = mapView.pick == 1; stopPicking(); if (!was) mapView.pick = 1; again(); },
            v -> { boolean was = mapView.pick == 2; stopPicking(); if (!was) { mapView.pick = 2; mapView.cleanBox(); } again(); },
            v -> startEdit(null),
            v -> mapView.resetView()};
        for (int i = 0; i < 4; i++) {
            if (editing() && i < 3) continue;
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(40), dp(40)); l.leftMargin = dp(6);
            col.addView(fab(icons[i], i < 2 && mapView.pick == i + 1, names[i], acts[i]), l);
        }
        return col;
    }
    private void stopPicking() { choosing = false; if (past != null) { past = null; if (mapView.foreign) { mapView.foreign = false; mapView.plan(Plan.cached(this), 0, 0); } mapView.showPath(null); mapView.gaps(new java.util.ArrayList<>()); } chosen.clear(); openRoom = -1; mapView.clearSelection(); mapView.pick = 0; }

    // ── editing: on a copy, sent to the robot in one go ──

    private void startEdit(org.json.JSONObject selected) {
        stopPicking();
        draftWalls = Home.walls(this); draftZones = Home.zones(this); draftFurn = Jobs.furniture(this); draftWas = draftWalls + "" + draftZones + draftFurn;
        mapView.edit = true; mapView.heat = false; mapView.overlays(draftZones, draftWalls); mapView.furniture(draftFurn);
        if (selected != null) for (org.json.JSONArray a : new org.json.JSONArray[]{draftZones, draftFurn}) for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optLong("id") == selected.optLong("id")) mapView.select(a.optJSONObject(i));
        again();
    }
    private void endEdit() { draftWalls = null; draftZones = null; draftFurn = null; mapView.edit = false; stopPicking(); again(); }
    private void cancelEdit() {
        if (savingWalls) return;
        if ((draftWalls + "" + draftZones + draftFurn).equals(draftWas)) { endEdit(); return; }
        new android.app.AlertDialog.Builder(this).setMessage("¿Salir sin guardar los cambios del mapa?")
            .setPositiveButton("Salir", (d, w) -> endEdit()).setNegativeButton("Seguir editando", null).show();
    }
    private void saveEdit(boolean sure) {
        if (savingWalls) return;
        org.json.JSONArray w = draftWalls;
        for (int i = 0; !sure && i < w.length(); i++) if (MapView.blocksDock(w.optJSONObject(i))) {
            mapView.select(w.optJSONObject(i)); again();
            new android.app.AlertDialog.Builder(this).setMessage("Esta zona prohibida tapa la base: la aspiradora no podría salir ni volver a cargar.")
                .setPositiveButton("Corregir", null).setNegativeButton("Guardar igual", (d, x) -> saveEdit(true)).show();
            return;
        }
        Home.saveZones(this, draftZones); prefs.edit().putString(Maps.key(this, "furniture"), draftFurn.toString()).apply(); shortcuts();
        if (w.toString().equals(Home.walls(this).toString())) { endEdit(); return; }
        savingWalls = true; again();
        io.execute(() -> {
            boolean ok; try { Home.sendWalls(this, robot, w); ok = true; } catch (Exception e) { ok = false; }
            boolean fine = ok;
            h.post(() -> {
                savingWalls = false; if (mapView == null || !editing()) return;
                Toast.makeText(this, fine ? "Guardado en la aspiradora" : "La aspiradora no contestó. Tus cambios siguen aquí: prueba otra vez.", Toast.LENGTH_LONG).show();
                if (fine) endEdit(); else again();
            });
        });
    }
    private void addItem(int kind) {
        try {
            double[] b = mapView.fresh(kind); org.json.JSONObject o = new org.json.JSONObject();
            if (kind == MapView.WALL) o.put("kind", 2).put("x1", b[0]).put("y1", b[1]).put("x2", b[2]).put("y2", b[3]);
            else o.put("a", b[0]).put("b", b[1]).put("c", b[2]).put("d", b[3]);
            if (kind == MapView.NOGO) o.put("kind", 3);
            if (kind == MapView.NAMED) { o.put("id", System.currentTimeMillis()).put("name", "Zona " + (draftZones.length() + 1)); draftZones.put(o); } else draftWalls.put(o);
            mapView.select(o); again();
        } catch (Exception ignored) { }
    }
    private void addFurniture() {
        String[] n = new String[Furniture.KINDS.length]; for (int i = 0; i < n.length; i++) n[i] = Furniture.name(Furniture.KINDS[i]);
        new android.app.AlertDialog.Builder(this).setTitle("¿Qué mueble?").setItems(n, (d, w) -> {
            try {
                double[] b = mapView.fresh(MapView.NAMED); double x = (b[0] + b[2]) / 2, y = (b[1] + b[3]) / 2, a = Furniture.SIZE[w][0] / 2, e = Furniture.SIZE[w][1] / 2;
                org.json.JSONObject o = new org.json.JSONObject().put("id", System.currentTimeMillis()).put("furn", Furniture.KINDS[w]).put("dir", 0).put("a", x - a).put("b", y - e).put("c", x + a).put("d", y + e);
                draftFurn.put(o); mapView.select(o); again();
            } catch (Exception ignored) { }
        }).show();
    }
    private void removeSelected() {
        for (org.json.JSONArray a : new org.json.JSONArray[]{draftWalls, draftZones, draftFurn})
            for (int i = a.length() - 1; i >= 0; i--) if (a.opt(i) == mapView.boxObj) a.remove(i);
        mapView.clearSelection(); again();
    }

    @Override public void onBackPressed() {
        if (page != null && screen != HOUSE) { go(screen == CARE || screen == ROUTINE ? HOUSE : CARE); return; }
        if (page != null) {
            if (editing()) { cancelEdit(); return; }
            if (choosing || past != null || !chosen.isEmpty() || mapView.pick != 0 || mapView.spot != null || mapView.box != null) { stopPicking(); again(); return; }
            if (sheet.isOpen()) { sheet.close(); return; }
        }
        super.onBackPressed();
    }

    private void fetchPlan() {
        if (planBusy) return; planBusy = true; planMsg = null; again();
        io.execute(() -> {
            String msg;
            try {
                Plan p = Plan.download(this);
                // checked on the real robot: the plan uses the same frame as get_curpos, so no shift
                android.util.Log.i("LumaPlan", "plano " + p.width + "x" + p.height + " cuartos=" + p.boxes.keySet() + " nombres=" + p.names.size()
                    + " base=" + java.util.Arrays.toString(p.dock) + " robot=" + java.util.Arrays.toString(p.robot) + " recorrido=" + java.util.Arrays.toString(trail.robot));
                msg = p.id == Maps.NEW ? null : p.boxes.isEmpty()
                    ? "Plano actualizado. Xiaomi todavía no lo ha dividido en cuartos."
                    : "Plano actualizado: " + p.boxes.size() + (p.boxes.size() == 1 ? " cuarto" : " cuartos") + ". Toca uno para limpiarlo.";
            } catch (Exception e) { msg = e.getMessage() != null ? e.getMessage() : "No pude bajar el plano"; android.util.Log.w("LumaPlan", "fallo: " + msg); }
            String m = msg; h.post(() -> { planBusy = false; planMsg = m; again(); });
        });
    }

    private void buildMap() {
        mapView = new MapView(this); mapView.view3d(prefs.getBoolean("view3d", true), true);
        mapView.set(trail, new MapView.Listener() {
            public void touched() { sheet.close(); }
            public void spot(double x, double y) { tick(); again(); }
            public void room(int id) { // one more, or one less
                tick(); List<Integer> was = new java.util.ArrayList<>(chosen); stopPicking(); chosen.addAll(was);
                if (!chosen.remove((Integer) id)) chosen.add(id);
                again();
            }
            public void changed() { again(); }
            public void selected(org.json.JSONObject o) { if (!editing()) stopPicking(); mapView.select(o); again(); }
        });
        Plan cp = Plan.cached(this);
        if (cp != null) mapView.plan(cp, 0, 0); planShown = Maps.version;
        mapRoot = new FrameLayout(this); mapRoot.setBackgroundColor(BG);
        mapRoot.addView(mapView, new FrameLayout.LayoutParams(-1, -1));
        over = new FrameLayout(this); mapRoot.addView(over, new FrameLayout.LayoutParams(-1, -1));
        sheet = new Sheet(this, dp(6));
        sheet.idle = this::render; // whatever had to wait while it moved
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM); sl.topMargin = dp(66); // open, it leaves the state in sight
        mapRoot.addView(sheet, sl);
        panel = new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL); panel.setClickable(true);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); float r = dp(26);
        g.setColor(PANEL); g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0}); panel.setBackground(g); panel.setPadding(dp(18), dp(18), dp(18), dp(18));
        panelBox = new ScrollView(this); panelBox.setElevation(dp(6)); panelBox.addView(panel); mapRoot.addView(panelBox, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        // the house is fitted in whatever the bottom panel leaves free (an open sheet just covers it)
        View.OnLayoutChangeListener fit = (v, l, t, rr, b, ol, ot, or, ob) -> {
            mapView.bottom(panelBox.getVisibility() == View.VISIBLE ? panelBox.getHeight() : sheet.peek());
        };
        sheet.addOnLayoutChangeListener(fit); panelBox.addOnLayoutChangeListener(fit);
        mapView.insetTop = dp(118);
        root.addView(mapRoot, new FrameLayout.LayoutParams(-1, -1));
    }

    private int planShown;
    private void map() {
        if (planShown != Maps.version && !editing() && past == null) { // another plan has arrived, by itself or by hand
            planShown = Maps.version; Plan np = Plan.cached(this);
            if (mapView.plan != null && np != null && np.tag != mapView.plan.tag) stopPicking(); // what was being chosen is on the other map
            mapView.plan(np, 0, 0);
        }
        org.json.JSONArray stuckRaw = Home.stuckList(this);
        List<double[]> spots = new java.util.ArrayList<>();
        for (int i = 0; i < stuckRaw.length(); i++) spots.add(new double[]{stuckRaw.optJSONObject(i).optDouble("x"), stuckRaw.optJSONObject(i).optDouble("y"), 1});
        List<double[]> hot = Home.hotspots(stuckRaw); spots.addAll(hot);
        mapView.stuck(spots); mapView.history(Home.history(this));
        mapView.looks(chosen); mapView.furniture(editing() ? draftFurn : mapView.foreign ? new org.json.JSONArray() : Jobs.furniture(this)); if (mapView.foreign) mapView.stuck(new java.util.ArrayList<>());
        if (editing()) mapView.overlays(draftZones, draftWalls); else if (mapView.foreign) mapView.overlays(null, null); else mapView.overlays(Home.zones(this), Home.walls(this));
        mapView.state(st == null ? 0 : st.cleaning() ? 1 : st.returning() ? 2 : st.docked() ? 3 : 0);

        // floating on the map
        over.removeAllViews();
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.VERTICAL); head.setPadding(dp(18), dp(8), dp(14), 0);
        for (int i = 0; i < 2; i++) {
            TextView t = i == 0 ? text(this, editing() ? "Editar mapa" : stateTitle(), 22, INK, SANS_MED)
                : text(this, editing() ? "Toca algo para moverlo, estirarlo o borrarlo" : stateLine(), 14, offline && !editing() ? CLAY : MUTED, SANS);
            t.setMaxLines(1); t.setEllipsize(android.text.TextUtils.TruncateAt.END); head.addView(t);
        }
        LinearLayout tools = new LinearLayout(this); tools.setGravity(Gravity.CENTER_VERTICAL);
        View views = new View(this);
        if (!editing()) {
            LinearLayout sg = segmented(this, new String[]{"Casa 3D", "Normal"}, mapView.view3d() ? 0 : 1, i -> { tick(); prefs.edit().putBoolean("view3d", i == 0).apply(); mapView.view3d(i == 0, false); again(); });
            sg.setBackground(round(SURFACE, 22)); views = sg;
        }
        tools.addView(views, new LinearLayout.LayoutParams(0, editing() ? 1 : -2, 1)); tools.addView(mapTools()); head.addView(tools, lp(-1, -2, 8));
        over.addView(head, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        // one note at a time; tap it to dismiss
        String note = null; Runnable off = null;
        if (editing() || choosing || past != null || !chosen.isEmpty() || mapView.pick != 0) { }
        else if (mapView.heat) { note = "Oscuro: casi nunca pasa. Brillante: pasa siempre  ✕"; off = () -> mapView.heat = false; }
        else if (planBusy) note = "Un momento, preparando el plano…";
        else if (planMsg != null) { note = planMsg + "  ✕"; off = () -> planMsg = null; }
        else if (Maps.unsaved(this)) note = "Mapa nuevo, sin guardar. No la pares ni la muevas: se guarda si termina y vuelve sola a su base.";
        if (note != null) {
            TextView info = text(this, note, 13, INK, SANS); info.setBackground(round(SURFACE, 16)); info.setPadding(dp(14), dp(9), dp(14), dp(9)); info.setElevation(dp(2));
            Runnable fo = off; if (off != null) info.setOnClickListener(v -> { fo.run(); again(); });
            FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START); il.topMargin = dp(120); il.leftMargin = dp(14); il.rightMargin = dp(14);
            over.addView(info, il);
        }
        if (trail.cells.isEmpty() && mapView.plan == null && !editing()) {
            TextView e = text(this, "Todavía no hay mapa.\nPon a limpiar la aspiradora y verás su recorrido, aunque cierres la app.", 14, MUTED, SANS);
            e.setGravity(Gravity.CENTER); FrameLayout.LayoutParams el = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER); el.leftMargin = dp(40); el.rightMargin = dp(40); over.addView(e, el);
        }

        // bottom: the sheet, or a panel for what's being picked or edited
        boolean busyPanel = editing() || choosing || past != null || !chosen.isEmpty() || mapView.pick != 0 || mapView.spot != null || mapView.box != null;
        panelBox.setVisibility(busyPanel ? View.VISIBLE : View.GONE); sheet.setVisibility(busyPanel ? View.GONE : View.VISIBLE);
        panel.removeAllViews();
        if (editing()) editPanel(); else if (choosing) housePanel(); else if (past != null) runPanel(); else if (!chosen.isEmpty()) roomsPanel(); else if (busyPanel) pickPanel();
        fillSheet(hot);
        mapView.invalidate();
    }

    private void editPanel() {
        // same height with or without something selected, so the map doesn't jump
        LinearLayout top = new LinearLayout(this); top.setOrientation(LinearLayout.VERTICAL); top.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(top, new LinearLayout.LayoutParams(-1, dp(122)));
        if (mapView.boxObj != null) editSelected(top); else editAdd(top);
        LinearLayout row = new LinearLayout(this);
        TextView no = pill("Cancelar", false); no.setOnClickListener(v -> cancelEdit()); row.addView(no, new LinearLayout.LayoutParams(0, dp(52), 1));
        TextView ok = pill(savingWalls ? "Guardando…" : "Guardar", true); ok.setOnClickListener(v -> saveEdit(false));
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(0, dp(52), 1); ol.leftMargin = dp(10); row.addView(ok, ol);
        panel.addView(row, lp(-1, -2, 14));
    }
    private void editSelected(LinearLayout top) {
        org.json.JSONObject o = mapView.boxObj; boolean furn = mapView.boxKind == MapView.FURN, zone = mapView.boxKind == MapView.NAMED, wall = mapView.boxKind == MapView.WALL, dock = !furn && MapView.blocksDock(o);
        top.addView(text(this, furn ? Furniture.name(o.optString("furn")) : zone ? o.optString("name") : wall ? "Pared virtual" : "Zona prohibida", 17, INK, SANS_MED));
        TextView t = text(this, dock ? "Ojo: tapa la base. No podría salir ni volver." : furn ? "Ponlo en su sitio y estira las esquinas a su tamaño." : zone ? "Arrástrala, o estira sus esquinas." : wall ? "Mueve cada punta. No cruzará esta línea." : "No entrará aquí. Estira las esquinas.", 13.5f, dock ? CLAY : MUTED, dock ? SANS_MED : SANS);
        t.setMaxLines(1); t.setEllipsize(android.text.TextUtils.TruncateAt.END); top.addView(t, lp(-1, -2, 2));
        LinearLayout row = new LinearLayout(this);
        TextView del = pill("Borrar", false); del.setTextColor(CLAY); del.setOnClickListener(v -> removeSelected()); row.addView(del, new LinearLayout.LayoutParams(0, dp(48), 1));
        if (zone) { TextView n = pill("Renombrar", false); n.setOnClickListener(v -> editZone(o, null)); LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, dp(48), 1); nl.leftMargin = dp(8); row.addView(n, nl); }
        if (furn) { TextView n = pill("Girar", false); n.setOnClickListener(v -> { tick(); Furniture.turn(o); mapView.select(o); again(); }); LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, dp(48), 1); nl.leftMargin = dp(8); row.addView(n, nl); }
        TextView done = pill("Listo", false); done.setTextColor(SAGE); done.setOnClickListener(v -> { mapView.clearSelection(); again(); });
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, dp(48), 1); dl.leftMargin = dp(8); row.addView(done, dl);
        top.addView(row, lp(-1, -2, 12));
    }
    private void editAdd(LinearLayout top) {
        LinearLayout add = new LinearLayout(this);
        String[] names = {"Pared", "Zona prohibida", "Zona con nombre", "Mueble"}; int[] icons = {R.drawable.i_wall, R.drawable.i_block, R.drawable.i_zone, R.drawable.i_sofa}, kinds = {MapView.WALL, MapView.NOGO, MapView.NAMED, MapView.FURN};
        for (int i = 0; i < 4; i++) {
            final int k = kinds[i];
            LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout circ = new FrameLayout(this); circ.setBackground(round(i < 2 ? CLAY_SOFT : SAGE_SOFT, 26));
            circ.addView(ic(icons[i], i < 2 ? CLAY : SAGE, 24), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
            c.addView(circ, new LinearLayout.LayoutParams(dp(52), dp(52)));
            TextView t = text(this, names[i], 12.5f, INK, SANS_MED); t.setGravity(Gravity.CENTER); t.setPadding(dp(6), 0, dp(6), 0); c.addView(t, lp(-1, -2, 6));
            c.setContentDescription("Añadir: " + names[i]); c.setOnClickListener(v -> { if (k == MapView.FURN) addFurniture(); else addItem(k); }); add.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        }
        top.addView(add);
    }

    private TextView link(String s, Runnable act) { TextView n = text(this, s, 14, SAGE, SANS_MED); n.setPadding(dp(10), dp(8), 0, dp(8)); n.setOnClickListener(v -> act.run()); return n; }
    private void startRow(Runnable go) {
        LinearLayout row = new LinearLayout(this);
        TextView no = pill(st == null ? "Listo" : "Cancelar", false); no.setOnClickListener(v -> { stopPicking(); again(); }); row.addView(no, new LinearLayout.LayoutParams(0, dp(56), 2));
        TextView ok = pill("Empezar a limpiar", true); ok.setOnClickListener(v -> go.run());
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(0, dp(56), 3); ol.leftMargin = dp(10); if (st != null) row.addView(ok, ol); // nothing to start until it has answered once
        panel.addView(row, lp(-1, -2, 18));
    }
    /** Ready to clean the whole house. */
    private void housePanel() {
        panel.addView(text(this, "Toda la casa", 22, INK, SANS_MED));
        int usual = Say.usual(Home.history(this)); String bat = st == null ? "" : st.battery + " % de batería";
        panel.addView(text(this, st == null ? "Todavía no hay conexión con la aspiradora" : usual > 0 ? "Unos " + usual + " min, con " + bat : "Con " + bat, 14, MUTED, SANS), lp(-1, -2, 2));
        if (st != null) {
            boolean each = Jobs.eachWay(this, mapView.plan);
            if (Jobs.own(this, mapView.plan)) panel.addView(segmented(this, new String[]{"Cada cuarto a su manera", "Igual en todos"}, each ? 0 : 1, i -> { prefs.edit().putBoolean("eachWay", i == 0).apply(); again(); }), lp(-1, -2, 16));
            LinearLayout m = new LinearLayout(this); m.setOrientation(LinearLayout.VERTICAL);
            if (each) for (int id : mapView.plan.boxes.keySet()) m.addView(text(this, mapView.plan.name(id) + ": " + roomHow(id), 14, INK, SANS), lp(-1, -2, 6)); else modes(m);
            panel.addView(m, lp(-1, -2, each ? 8 : 16));
        }
        startRow(() -> { if (st == null) return; stopPicking(); job = null; mainAction(); });
    }
    private String roomHow(int id) {
        int[] h = Queue.how(new org.json.JSONObject(), Jobs.opts(this, id), usualHow(), false);
        return Robot.MOP[clamp(h[0], 0, 2)] + ", " + Robot.SUCTION[clamp(h[1], 0, 3)] + (h[3] == 1 ? ", dos pasadas" : "");
    }
    /** One or several rooms, in the order they were tapped. */
    private void roomsPanel() {
        int n = chosen.size(); Plan p = mapView.plan; String bat = st == null ? "Todavía no hay conexión con la aspiradora" : "Con " + st.battery + " % de batería";
        if (n == 1) {
            int id = chosen.get(0); long at = mapView.cleanedAt(id);
            LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(text(this, p.name(id), 22, INK, SANS_MED), new LinearLayout.LayoutParams(0, -2, 1)); top.addView(link("Nombre y suelo", () -> editRoom(id))); panel.addView(top);
            panel.addView(text(this, (at > 0 ? "Se limpió " + Say.ago(System.currentTimeMillis() - at) + ". " : "") + (p.boxes.size() > 1 ? "Toca otro cuarto para añadirlo" : bat), 14, MUTED, SANS), lp(-1, -2, 2));
            LinearLayout m = new LinearLayout(this); m.setOrientation(LinearLayout.VERTICAL); roomModes(m, id); panel.addView(m, lp(-1, -2, 16));
        } else {
            panel.addView(text(this, n + " cuartos, en este orden", 22, INK, SANS_MED)); panel.addView(text(this, bat, 14, MUTED, SANS), lp(-1, -2, 2));
            for (int i = 0; i < n; i++) {
                int id = chosen.get(i); LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.setMinimumHeight(dp(52));
                TextView num = text(this, String.valueOf(i + 1), 15, ON, SANS_MED); num.setGravity(Gravity.CENTER); num.setBackground(round(SAGE, 14)); l.addView(num, new LinearLayout.LayoutParams(dp(28), dp(28)));
                LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(12), 0, 0, 0); t.addView(text(this, p.name(id), 16, INK, SANS_MED)); t.addView(text(this, roomHow(id), 13, MUTED, SANS)); l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                l.addView(link(openRoom == id ? "Cerrar" : "Cambiar", () -> { openRoom = openRoom == id ? -1 : id; again(); }));
                l.addView(link("Quitar", () -> { chosen.remove((Integer) id); again(); })); panel.addView(l, lp(-1, -2, i == 0 ? 12 : 4));
                if (openRoom == id) { LinearLayout m = new LinearLayout(this); m.setOrientation(LinearLayout.VERTICAL); roomModes(m, id); panel.addView(m, lp(-1, -2, 8)); }
            }
        }
        if (n == 2 && p.id > Maps.HOME && st != null && st.docked()) {
            TextView f = pill("Fusionar en un solo cuarto", false); int a = chosen.get(0), b = chosen.get(1);
            f.setOnClickListener(v -> new android.app.AlertDialog.Builder(this).setTitle("¿Fusionar estos cuartos?").setMessage("Cambia el mapa guardado en la aspiradora, y también se verá en la app de Xiaomi. Para volver a dividirlos tendrás que hacerlo allí.")
                .setPositiveButton("Fusionar", (dd, w) -> join(p, a, b)).setNegativeButton("Cancelar", null).show());
            panel.addView(f, lp(-1, dp(46), 12));
        }
        org.json.JSONArray go = new org.json.JSONArray(); for (int id : chosen) go.put(Jobs.step("room:" + id));
        startRow(() -> clean(n == 1 ? "limpiar el cuarto" : "limpiar los cuartos", go));
    }

    private void join(Plan p, int a, int b) {
        if (planBusy) return; planBusy = true; planMsg = null; stopPicking(); again();
        io.execute(() -> {
            boolean ok = false; try { ok = Maps.join(this, robot, p, a, b); } catch (Exception ignored) { }
            String m = ok ? "Listo, ahora son un solo cuarto." : "No se fusionaron. Tienen que estar pegados: si lo están, prueba en la app de Xiaomi.";
            h.post(() -> { planBusy = false; planMsg = m; again(); });
        });
    }

    /** Cleaning one place: a spot, a zone drawn now or a saved one. */
    private void pickPanel() {
        String name; String hint; Runnable go = null; String goText = "Limpiar aquí";
        org.json.JSONObject saved = mapView.boxObj;
        boolean furn = saved != null && saved.has("furn");
        if (furn) {
            String kind = saved.optString("furn"); double[] z = Furniture.around(mapView.box); name = Furniture.name(kind); hint = "Limpia el mueble y 60 cm a cada lado."; goText = "Limpiar alrededor";
            go = () -> clean("limpiar alrededor", Jobs.one(Jobs.rect(z[0], z[1], z[2], z[3], 1)));
        } else if (saved != null) {
            name = saved.optString("name"); hint = mapView.sizeText() + (saved.optInt("times", 1) > 1 ? ", dos pasadas" : ""); goText = "Limpiar " + name;
            go = () -> clean("limpiar " + saved.optString("name"), Jobs.one(Jobs.step("zone:" + saved.optLong("id"))));
        } else if (mapView.box != null) {
            name = "Limpiar una zona"; hint = "Arrastra el cuadro y estira sus esquinas."; goText = "Limpiar esta zona";
            double[] z = mapView.box.clone(); int n = zoneTimes;
            go = () -> clean("limpiar la zona", Jobs.one(Jobs.rect(z[0], z[1], z[2], z[3], n)));
        } else if (mapView.spot != null) {
            double[] q = mapView.spot.clone();
            name = "Limpiar un punto"; hint = "Un cuadro de 1,5 m. Toca otro sitio para cambiarlo.";
            go = () -> { st.state = 3; stopPicking(); Watch.start(this); job = "spot"; send("limpiar el punto", r -> { Home.beforePart(this, r); r.spot(q[0], q[1]); }); };
        } else { name = "Limpiar un punto"; hint = "Toca en el mapa el sitio que quieres limpiar."; }

        panel.addView(text(this, name, 17, INK, SANS_MED)); panel.addView(text(this, hint, 13.5f, MUTED, SANS), lp(-1, -2, 2));
        if (mapView.boxKind == MapView.CLEAN) panel.addView(segmented(this, new String[]{"Una pasada", "Dos pasadas"}, zoneTimes - 1, i -> { zoneTimes = i + 1; again(); }), lp(-1, -2, 12));
        LinearLayout more = new LinearLayout(this);
        if (saved != null) {
            TextView a = pill("Mover o estirar", false); a.setOnClickListener(v -> startEdit(saved)); more.addView(a, new LinearLayout.LayoutParams(0, dp(46), 1));
            if (!furn) { TextView b = pill("Nombre y opciones", false); b.setOnClickListener(v -> editZone(saved, null)); LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, dp(46), 1); bl.leftMargin = dp(10); more.addView(b, bl); }
        } else if (mapView.boxKind == MapView.CLEAN) {
            TextView a = pill("Guardar con nombre", false); a.setOnClickListener(v -> editZone(null, mapView.box.clone())); more.addView(a, new LinearLayout.LayoutParams(0, dp(46), 1));
        }
        if (more.getChildCount() > 0) panel.addView(more, lp(-1, -2, 12));
        LinearLayout row = new LinearLayout(this);
        TextView no = pill("Cancelar", false); no.setOnClickListener(v -> { stopPicking(); again(); }); row.addView(no, new LinearLayout.LayoutParams(0, dp(52), 2));
        if (go != null) {
            Runnable fg = go; TextView ok = pill(goText, true); ok.setMaxLines(1); ok.setEllipsize(android.text.TextUtils.TruncateAt.END); ok.setPadding(dp(12), 0, dp(12), 0);
            ok.setOnClickListener(v -> { if (st != null) fg.run(); }); // stay on the map to watch it go
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(0, dp(52), 3); gl.leftMargin = dp(10); row.addView(ok, gl);
        }
        panel.addView(row, lp(-1, -2, 14));
    }

    private void editRoom(int id) {
        EditText e = new EditText(this); e.setSingleLine(true); e.setText(mapView.plan.name(id));
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(22), dp(10), dp(22), 0); f.addView(e);
        String[] kinds = {"", "wood", "tile"}; String was = Jobs.opts(this, id).optString("floor"); int[] fl = {was.equals("wood") ? 1 : was.equals("tile") ? 2 : 0};
        LinearLayout o = new LinearLayout(this); o.setOrientation(LinearLayout.VERTICAL); f.addView(o); Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            o.removeAllViews(); o.addView(eyebrow(this, "Suelo"), lp(-1, -2, 14));
            o.addView(segmented(this, new String[]{"Sin marcar", "Madera", "Baldosa"}, fl[0], i -> { fl[0] = i; paint[0].run(); }), lp(-1, -2, 6));
            o.addView(text(this, "En madera, al trapear usa siempre poca agua.", 13, MUTED, SANS), lp(-1, -2, 8));
        };
        paint[0].run();
        new android.app.AlertDialog.Builder(this).setTitle("Nombre y suelo").setView(f)
            .setPositiveButton("Guardar", (d, w) -> {
                String n = e.getText().toString().trim(); if (!n.isEmpty()) Plan.rename(this, mapView.plan, id, n);
                org.json.JSONObject v = Jobs.opts(this, id); v.remove("floor"); try { if (fl[0] > 0) v.put("floor", kinds[fl[0]]); } catch (Exception ignored) { } Jobs.setOpts(this, id, v); again();
            }).setNegativeButton("Cancelar", null).show();
    }

    // ── routines ──

    private long routine; // the one open
    private void openRoutine(long id) { routine = id; go(ROUTINE); }
    private void newRoutine() {
        try {
            org.json.JSONArray a = Jobs.routines(this); long id = System.currentTimeMillis();
            a.put(new org.json.JSONObject().put("id", id).put("name", a.length() == 0 ? "Visitas" : "Rutina " + (a.length() + 1)).put("steps", Jobs.one(Jobs.step("all").put("mop", 0).put("suction", 2).put("times", 1))));
            saveRoutines(a); openRoutine(id);
        } catch (Exception ignored) { }
    }
    private void saveRoutines(org.json.JSONArray a) { prefs.edit().putString("routines", a.toString()).apply(); shortcuts(); }
    private interface Change { void on(org.json.JSONObject r) throws Exception; }
    private void change(Change c) {
        org.json.JSONArray a = Jobs.routines(this); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optLong("id") == routine) try { c.on(a.getJSONObject(i)); } catch (Exception ignored) { }
        saveRoutines(a); again();
    }
    private void routinePage() {
        org.json.JSONObject r = Jobs.routine(this, routine); if (r == null) { screen = HOUSE; h.post(this::again); return; }
        header(r.optString("name"), "Se hace todo seguido, en este orden.");
        org.json.JSONArray steps = r.optJSONArray("steps"); LinearLayout c = card(this); page.addView(c, lp(-1, -2, 16));
        for (int i = 0; i < steps.length(); i++) {
            final int k = i; org.json.JSONObject s = steps.optJSONObject(i); LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.setMinimumHeight(dp(56));
            TextView num = text(this, String.valueOf(i + 1), 15, ON, SANS_MED); num.setGravity(Gravity.CENTER); num.setBackground(round(SAGE, 14)); l.addView(num, new LinearLayout.LayoutParams(dp(28), dp(28)));
            LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(12), 0, 0, 0); t.addView(text(this, Jobs.label(this, mapView.plan, s.optString("what")), 16, INK, SANS_MED)); t.addView(text(this, Jobs.how(s), 13, MUTED, SANS)); l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            if (i > 0) l.addView(link("Subir", () -> change(o -> { org.json.JSONArray a = o.getJSONArray("steps"); Object x = a.get(k); a.put(k, a.get(k - 1)); a.put(k - 1, x); })));
            if (steps.length() > 1) l.addView(link("Quitar", () -> change(o -> o.getJSONArray("steps").remove(k))));
            l.setOnClickListener(v -> editStep(s, n -> change(o -> o.getJSONArray("steps").put(k, n)))); c.addView(l, lp(-1, -2, i == 0 ? 0 : 4));
        }
        TextView add = pill("Añadir otro sitio", false); add.setOnClickListener(v -> editStep(Jobs.step("all"), n -> change(o -> o.getJSONArray("steps").put(n)))); c.addView(add, lp(-1, dp(50), 12));
        TextView go = pill("Empezar", true); go.setOnClickListener(v -> { long id = routine; if (st == null) { notYet(); return; } go(HOUSE); clean("empezar la rutina", Jobs.one(Jobs.step("routine:" + id))); }); page.addView(go, lp(-1, dp(56), 16));
        LinearLayout row = new LinearLayout(this);
        TextView name = pill("Cambiar nombre", false); name.setOnClickListener(v -> {
            EditText e = new EditText(this); e.setSingleLine(true); e.setText(r.optString("name")); FrameLayout f = new FrameLayout(this); f.setPadding(dp(22), dp(10), dp(22), 0); f.addView(e);
            new android.app.AlertDialog.Builder(this).setTitle("Nombre de la rutina").setView(f).setPositiveButton("Guardar", (d, w) -> { String n = e.getText().toString().trim(); if (!n.isEmpty()) change(o -> o.put("name", n)); }).setNegativeButton("Cancelar", null).show();
        }); row.addView(name, new LinearLayout.LayoutParams(0, dp(50), 1));
        TextView del = pill("Borrar", false); del.setTextColor(CLAY); del.setOnClickListener(v -> new android.app.AlertDialog.Builder(this).setMessage("¿Borrar esta rutina?").setPositiveButton("Borrar", (d, w) -> {
            org.json.JSONArray a = Jobs.routines(this); for (int i = a.length() - 1; i >= 0; i--) if (a.optJSONObject(i).optLong("id") == routine) a.remove(i); saveRoutines(a); go(HOUSE);
        }).setNegativeButton("No", null).show());
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, dp(50), 1); dl.leftMargin = dp(10); row.addView(del, dl); page.addView(row, lp(-1, -2, 10));
        page.addView(text(this, "También la puedes programar a una hora, y sale al mantener pulsado el icono de la app.", 13, MUTED, SANS), lp(-1, -2, 14));
    }
    /** Every place it can be sent to: the whole house, what's due, rooms and saved zones (and routines, for a schedule). */
    private List<String> places(boolean routines) {
        List<String> l = new java.util.ArrayList<>(); l.add("all"); Plan p = mapView.plan;
        if (p != null && p.boxes.size() > 1) { l.add("due"); for (int id : p.boxes.keySet()) l.add("room:" + id); }
        org.json.JSONArray z = Home.zones(this); for (int i = 0; i < z.length(); i++) l.add("zone:" + z.optJSONObject(i).optLong("id"));
        z = Jobs.routines(this); for (int i = 0; routines && i < z.length(); i++) l.add("routine:" + z.optJSONObject(i).optLong("id"));
        return l;
    }
    /** Two columns of plain buttons, one chosen. */
    private void placeButtons(LinearLayout f, List<String> l, String sel, java.util.function.Consumer<String> pick) {
        for (int i = 0; i < l.size(); i += 2) {
            LinearLayout r = new LinearLayout(this);
            for (int k = i; k < i + 2; k++) {
                LinearLayout.LayoutParams w = new LinearLayout.LayoutParams(0, dp(44), 1); if (k > i) w.leftMargin = dp(8);
                if (k >= l.size()) { r.addView(new View(this), w); continue; }
                String v = l.get(k); boolean on = v.equals(sel); TextView t = text(this, Jobs.label(this, mapView.plan, v), 14, on ? ON : INK, SANS_MED); t.setGravity(Gravity.CENTER); t.setMaxLines(1); t.setEllipsize(android.text.TextUtils.TruncateAt.END); t.setPadding(dp(8), 0, dp(8), 0);
                t.setBackground(on ? round(SAGE, 16) : outline(SURFACE, LINE, 16)); t.setOnClickListener(x -> pick.accept(v)); r.addView(t, w);
            }
            f.addView(r, lp(-1, -2, i == 0 ? 6 : 8));
        }
    }
    private void editStep(org.json.JSONObject s, java.util.function.Consumer<org.json.JSONObject> done) {
        String[] what = {s.optString("what")}; int[] mop = {s.optInt("mop", -1)}, suc = {s.optInt("suction", -1)}, times = {s.optInt("times", 0)};
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(22), dp(10), dp(22), dp(6)); ScrollView sv = new ScrollView(this); sv.addView(f);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            f.removeAllViews(); f.addView(eyebrow(this, "Dónde")); placeButtons(f, places(false), what[0], v -> { what[0] = v; paint[0].run(); });
            f.addView(eyebrow(this, "Qué hace"), lp(-1, -2, 14)); f.addView(segmented(this, new String[]{"Igual", "Aspirar", "Ambos", "Trapear"}, mop[0] + 1, i -> { mop[0] = i - 1; paint[0].run(); }), lp(-1, -2, 6));
            f.addView(eyebrow(this, "Potencia"), lp(-1, -2, 14)); f.addView(segmented(this, new String[]{"Igual", "Silencio", "Normal", "Media", "Turbo"}, suc[0] + 1, i -> { suc[0] = i - 1; paint[0].run(); }), lp(-1, -2, 6));
            f.addView(eyebrow(this, "Pasadas"), lp(-1, -2, 14)); f.addView(segmented(this, new String[]{"Igual", "Una", "Dos"}, times[0], i -> { times[0] = i; paint[0].run(); }), lp(-1, -2, 6));
        };
        paint[0].run();
        new android.app.AlertDialog.Builder(this).setView(sv).setPositiveButton("Guardar", (d, w) -> {
            org.json.JSONObject n = Jobs.step(what[0]); try { if (mop[0] >= 0) n.put("mop", mop[0]); if (suc[0] >= 0) n.put("suction", suc[0]); if (times[0] > 0) n.put("times", times[0]); } catch (Exception ignored) { } done.accept(n);
        }).setNegativeButton("Cancelar", null).show();
    }

    private View menuRow(int icon, String t, String s, Runnable act) { LinearLayout l = tapRow(icon, t, s, act); l.addView(text(this, "›", 22, MUTED, SANS)); return l; }
    /** One that does it right there: no arrow, it doesn't lead anywhere. */
    private LinearLayout tapRow(int icon, String t, String s, Runnable act) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.setPadding(0, dp(10), 0, dp(10));
        FrameLayout circ = new FrameLayout(this); circ.setBackground(round(SAGE_SOFT, 20)); circ.addView(ic(icon, SAGE, 20), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        l.addView(circ, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(14), 0, 0, 0);
        c.addView(text(this, t, 15.5f, INK, SANS_MED)); c.addView(text(this, s, 13, MUTED, SANS)); l.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        l.setOnClickListener(v -> act.run()); return l;
    }

    /** Always in sight: start or pause. Pulled up: zones, care, the map and the history. */
    private void fillSheet(List<double[]> hot) {
        sheet.head.removeAllViews();
        boolean on = st != null && st.cleaning(), paused = st != null && st.paused();
        LinearLayout acts = new LinearLayout(this); acts.setGravity(Gravity.CENTER_VERTICAL);
        TextView main = pill(on ? "Pausar" : paused ? "Seguir" : "Limpiar", true); main.setTextSize(17);
        main.setOnClickListener(v -> { if (on || paused) { mainAction(); return; } tick(); stopPicking(); choosing = true; sheet.close(); again(); });
        acts.addView(main, new LinearLayout.LayoutParams(0, dp(58), 1));
        if (st != null && !st.docked() && !st.returning()) {
            View home = iconRound(R.drawable.i_home, "Base"); home.setOnClickListener(v -> { st.state = 4; job = null; send("volver a la base", r -> Jobs.home(this, r)); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(58), dp(58)); l.leftMargin = dp(10); acts.addView(home, l);
        }
        if (on || paused) {
            View stop = iconRound(R.drawable.i_stop, "Parar");
            stop.setOnClickListener(v -> {
                int edge = st.edge; String j = job; job = null; st.state = 1;
                send("parar", r -> { boolean z = Jobs.zone(this); Queue q = Jobs.clear(this); if (z) r.stopZone(); else if ("spot".equals(j)) r.stopSpot(); else r.stop(edge); Jobs.restore(r, q); });
            });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(58), dp(58)); l.leftMargin = dp(10); acts.addView(stop, l);
        }
        sheet.head.addView(acts);
        LinearLayout b = sheet.body; b.removeAllViews();
        org.json.JSONArray zs = Home.zones(this); int nw = Home.walls(this).length();
        if (st != null) for (int i = 0; i < zs.length(); i++) if (zs.optJSONObject(i).optBoolean("meal")) {
            org.json.JSONObject z = zs.optJSONObject(i);
            TextView meal = text(this, "Después de comer: " + z.optString("name"), 15.5f, SAGE, SANS_MED); meal.setGravity(Gravity.CENTER); meal.setBackground(round(SAGE_SOFT, 26));
            meal.setOnClickListener(v -> clean("limpiar " + z.optString("name"), Jobs.one(Jobs.step("zone:" + z.optLong("id")))));
            b.addView(meal, lp(-1, dp(54), 2));
        }
        if (!on && !paused) {
            LinearLayout q = card(this); b.addView(q, lp(-1, -2, 12)); q.addView(eyebrow(this, "Empieza al tocarlo")); int due = mapView.plan != null && mapView.plan.boxes.size() > 1 ? mapView.due() : -1;
            if (due >= 0) { long at = mapView.cleanedAt(due); q.addView(tapRow(R.drawable.i_play, "Limpiar lo que falta", mapView.plan.name(due) + (at > 0 ? ", se limpió " + Say.ago(System.currentTimeMillis() - at) : ", no hay ninguna limpieza guardada"), () -> clean("limpiar lo que falta", Jobs.one(Jobs.step("room:" + due))))); }
            org.json.JSONArray rs = Jobs.routines(this);
            for (int i = 0; i < rs.length(); i++) {
                org.json.JSONObject o = rs.optJSONObject(i); long id = o.optLong("id"); org.json.JSONArray ss = o.optJSONArray("steps"); List<String> n = new java.util.ArrayList<>(); for (int k = 0; k < ss.length(); k++) n.add(Jobs.label(this, mapView.plan, ss.optJSONObject(k).optString("what")));
                LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.addView(tapRow(R.drawable.i_play, o.optString("name"), String.join(", ", n), () -> clean("empezar la rutina", Jobs.one(Jobs.step("routine:" + id)))), new LinearLayout.LayoutParams(0, -2, 1)); l.addView(link("Cambiar", () -> openRoutine(id))); q.addView(l);
            }
            q.addView(menuRow(R.drawable.i_edit, "Nueva rutina", "Varios sitios seguidos, cada uno a su manera", this::newRoutine));
        }
        if (on || paused) { LinearLayout how = card(this); modes(how); b.addView(how, lp(-1, -2, 12)); } // still or docked, the «Limpiar» panel has them
        LinearLayout g = card(this); b.addView(g, lp(-1, -2, 12));
        List<String> needs = needs();
        g.addView(menuRow(R.drawable.i_timer, "Cuidado y ajustes", needs.isEmpty() ? "Todo en orden" : needs.get(0), () -> go(CARE)));
        g.addView(menuRow(R.drawable.i_sound, "Hacerla sonar", "Para encontrarla si se perdió", () -> send("buscarla", Robot::find)));

        LinearLayout m = card(this); b.addView(m, lp(-1, -2, 14));
        m.addView(eyebrow(this, "Mapa"));
        m.addView(menuRow(R.drawable.i_edit, "Paredes, zonas y muebles", nw + (nw == 1 ? " límite" : " límites") + " y " + zs.length() + (zs.length() == 1 ? " zona con nombre" : " zonas con nombre"), () -> { sheet.close(); startEdit(null); }), lp(-1, -2, 6));
        m.addView(menuRow(R.drawable.i_fire, mapView.heat ? "Ocultar el mapa de calor" : "Por dónde pasa más", "Descubre los rincones que se le olvidan", () -> { mapView.heat = !mapView.heat; sheet.close(); again(); }));
        if (!on && !paused) m.addView(menuRow(R.drawable.i_target, "Escanear la casa", "Recorre los bordes en silencio para hacer el mapa", this::scanHouse));
        if (Cloud.of(this).ready()) m.addView(menuRow(R.drawable.i_cloud, "Actualizar el plano", "Baja de Xiaomi el de la última limpieza", () -> { sheet.close(); fetchPlan(); again(); }));
        if (!trail.cells.isEmpty()) m.addView(menuRow(R.drawable.i_stop, "Borrar el dibujo", "Empieza de nuevo el recorrido de esta app", () ->
            new android.app.AlertDialog.Builder(this).setMessage("¿Borrar el mapa dibujado? La aspiradora no pierde nada; solo se borra el dibujo de esta app.")
                .setPositiveButton("Borrar", (dd, w) -> { trail.clear(); again(); }).setNegativeButton("No", null).show()));

        if (zs.length() > 0) {
            LinearLayout z = card(this); b.addView(z, lp(-1, -2, 14)); z.addView(eyebrow(this, "Tus zonas"));
            for (int i = 0; i < zs.length(); i++) {
                org.json.JSONObject o = zs.optJSONObject(i);
                z.addView(menuRow(R.drawable.i_zone, o.optString("name"), "Verla en el mapa para limpiarla o cambiarla", () -> { sheet.close(); mapView.select(o); again(); }), lp(-1, -2, i == 0 ? 6 : 0));
            }
        }

        if (!hot.isEmpty()) {
            LinearLayout hc = card(this); b.addView(hc, lp(-1, -2, 14));
            hc.addView(eyebrow(this, "Donde se atasca"));
            for (double[] hp : hot) {
                LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(8), 0, dp(4));
                int rid = mapView.roomAt(hp[0], hp[1]);
                row.addView(text(this, "Se atascó " + (int) hp[2] + " veces" + (rid >= 0 ? " en " + mapView.plan.name(rid) : " en el mismo sitio"), 14.5f, INK, SANS), new LinearLayout.LayoutParams(0, -2, 1));
                TextView no = text(this, "Prohibir", 13.5f, CLAY, SANS_MED); no.setPadding(dp(10), dp(6), 0, dp(6));
                no.setOnClickListener(v -> {
                    addWall(new org.json.JSONObject(), 3, hp[0] - 0.6, hp[1] - 0.6, hp[0] + 0.6, hp[1] + 0.6);
                    try { org.json.JSONArray a = Home.stuckList(this), keep = new org.json.JSONArray();
                        for (int i = 0; i < a.length(); i++) if (Math.hypot(a.getJSONObject(i).optDouble("x") - hp[0], a.getJSONObject(i).optDouble("y") - hp[1]) >= 0.8) keep.put(a.get(i));
                        prefs.edit().putString("stuck", keep.toString()).apply(); } catch (Exception ignored) { }
                });
                row.addView(no); hc.addView(row);
            }
            hc.addView(text(this, "«Prohibir» pone una zona prohibida de 1,2 m alrededor.", 12.5f, MUTED, SANS), lp(-1, -2, 6));
        }

        org.json.JSONArray hist = Home.history(this);
        if (hist.length() > 0) {
            LinearLayout hc = card(this); b.addView(hc, lp(-1, -2, 14));
            hc.addView(eyebrow(this, "Historial"));
            long weekAgo = System.currentTimeMillis() - 7L * 86400000; int wArea = 0, wMin = 0, wN = 0;
            for (int i = 0; i < hist.length(); i++) { org.json.JSONObject r = hist.optJSONObject(i); if (r.optLong("t") > weekAgo) { wArea += r.optInt("area"); wMin += r.optInt("min"); wN++; } }
            hc.addView(text(this, "Esta semana: " + wN + (wN == 1 ? " limpieza, " : " limpiezas, ") + wArea + " m² en " + (wMin / 60 > 0 ? wMin / 60 + " h " : "") + wMin % 60 + " min", 15, INK, SANS_MED), lp(-1, -2, 8));
            hc.addView(text(this, "Toca una para verla otra vez. En el mapa, el suelo se apaga con los días sin limpiar.", 13, MUTED, SANS), lp(-1, -2, 4));
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE d MMM, HH:mm", new java.util.Locale("es"));
            for (int i = hist.length() - 1; i >= Math.max(0, hist.length() - 12); i--) { // tap one to watch it again
                org.json.JSONObject r = hist.optJSONObject(i);
                LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(10), 0, dp(10));
                row.addView(text(this, f.format(new java.util.Date(r.optLong("t"))), 14, INK, SANS), new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(text(this, r.optInt("area") + " m² en " + r.optInt("min") + " min", 14, MUTED, SANS));
                row.setOnClickListener(v -> openRun(r));
                hc.addView(row);
            }
        }
    }

    private void addWall(org.json.JSONObject o, int kind, double a, double b, double c, double d) {
        try {
            if (kind == 2) o.put("kind", 2).put("x1", a).put("y1", b).put("x2", c).put("y2", d);
            else o.put("kind", 3).put("a", a).put("b", b).put("c", c).put("d", d);
            org.json.JSONArray w = Home.walls(this); w.put(o); pushWalls(w);
        } catch (Exception ignored) { }
    }
    private void pushWalls(org.json.JSONArray w) {
        io.execute(() -> {
            try { Home.sendWalls(this, robot, w); h.post(() -> { again(); }); }
            catch (Exception e) { h.post(() -> { Toast.makeText(this, "La aspiradora no aceptó los límites", Toast.LENGTH_SHORT).show(); again(); }); }
        });
    }

    /** New zone (rect given) or edit (z given): name, what it does, power. */
    private void editZone(org.json.JSONObject z, double[] rect) {
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(22), dp(10), dp(22), 0);
        EditText name = new EditText(this); name.setHint("Nombre (p. ej. Comedor)"); name.setText(z == null ? "" : z.optString("name")); name.setSingleLine(true);
        f.addView(name);
        int[] mop = {z == null ? -1 : z.optInt("mop", -1)}, suc = {z == null ? -1 : z.optInt("suction", -1)}, times = {z == null ? zoneTimes : z.optInt("times", 1)};
        boolean[] meal = {z != null && z.optBoolean("meal")};
        LinearLayout opts = new LinearLayout(this); opts.setOrientation(LinearLayout.VERTICAL); f.addView(opts);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            opts.removeAllViews();
            opts.addView(eyebrow(this, "Qué hace"), lp(-1, -2, 14));
            opts.addView(segmented(this, new String[]{"Igual", "Aspirar", "Ambos", "Trapear"}, mop[0] + 1, i -> { mop[0] = i - 1; paint[0].run(); }), lp(-1, -2, 6));
            opts.addView(eyebrow(this, "Potencia"), lp(-1, -2, 14));
            opts.addView(segmented(this, new String[]{"Igual", "Silencio", "Normal", "Media", "Turbo"}, suc[0] + 1, i -> { suc[0] = i - 1; paint[0].run(); }), lp(-1, -2, 6));
            opts.addView(eyebrow(this, "Pasadas"), lp(-1, -2, 14));
            opts.addView(segmented(this, new String[]{"Una", "Dos"}, times[0] - 1, i -> { times[0] = i + 1; paint[0].run(); }), lp(-1, -2, 6));
            opts.addView(row("Botón «Después de comer»", "Un botón propio en el panel de abajo y en el icono de la app", meal[0], () -> { meal[0] = !meal[0]; paint[0].run(); }), lp(-1, -2, 10));
        };
        paint[0].run();
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this).setTitle(z == null ? "Guardar zona" : "Editar zona").setView(f)
            .setPositiveButton("Guardar", (d, w) -> {
                try {
                    org.json.JSONArray all = draftZones != null ? draftZones : Home.zones(this);
                    org.json.JSONObject o = z;
                    if (o == null) { o = new org.json.JSONObject().put("id", System.currentTimeMillis()).put("a", rect[0]).put("b", rect[1]).put("c", rect[2]).put("d", rect[3]); all.put(o); }
                    else for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i).optLong("id") == z.optLong("id")) { o = all.optJSONObject(i); }
                    String nm = name.getText().toString().trim();
                    if (meal[0]) for (int i = 0; i < all.length(); i++) all.optJSONObject(i).remove("meal"); // only one
                    o.put("name", nm.isEmpty() ? "Zona " + all.length() : nm).put("mop", mop[0]).put("suction", suc[0]).put("times", times[0]).put("meal", meal[0]);
                    if (draftZones == null) { Home.saveZones(this, all); shortcuts(); if (mapView != null) stopPicking(); } again();
                } catch (Exception ignored) { }
            }).setNegativeButton("Cancelar", null);
        if (z != null) b.setNeutralButton("Borrar", (d, w) -> {
            org.json.JSONArray all = draftZones != null ? draftZones : Home.zones(this), out = new org.json.JSONArray();
            for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i).optLong("id") != z.optLong("id")) out.put(all.optJSONObject(i));
            if (draftZones != null) draftZones = out; else { Home.saveZones(this, out); shortcuts(); }
            if (mapView != null) { mapView.clearSelection(); mapView.pick = 0; } again();
        });
        b.show();
    }

    /** Saved zones also show up when you long-press the app icon. */
    private void shortcuts() {
        try {
            android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
            java.util.List<android.content.pm.ShortcutInfo> l = new java.util.ArrayList<>();
            org.json.JSONArray z = Home.zones(this);
            java.util.List<org.json.JSONObject> order = new java.util.ArrayList<>();
            for (int i = 0; i < z.length(); i++) if (z.optJSONObject(i).optBoolean("meal")) order.add(0, z.optJSONObject(i)); else order.add(z.optJSONObject(i));
            org.json.JSONArray rs = Jobs.routines(this); int first = !order.isEmpty() && order.get(0).optBoolean("meal") ? 1 : 0; for (int i = rs.length() - 1; i >= 0; i--) order.add(first, rs.optJSONObject(i));
            for (int i = 0; i < order.size() && l.size() < 2; i++) {
                org.json.JSONObject o = order.get(i);
                l.add(new android.content.pm.ShortcutInfo.Builder(this, "zona" + o.optLong("id")).setShortLabel(o.optBoolean("meal") ? "Después de comer" : o.optString("name"))
                    .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_robot))
                    .setIntent(new android.content.Intent(this, Act.class).setAction(o.has("steps") ? "routine" : "zone").putExtra("zone", o.optLong("id"))).build());
            }
            sm.setDynamicShortcuts(l);
        } catch (Exception ignored) { }
    }

    private void cleaning() {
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

    /** What asks for a hand today. */
    private List<String> needs() { return Say.needs(prefs.getInt("binArea", 0) * 100 / Home.BIN_M2, prefs.getInt("tankMin", 0) * 100 / Home.TANK_MIN, parts); }

    /** First what needs doing, then how each thing is, then the settings. */
    private void care() {
        List<String> needs = needs();
        LinearLayout top = card(this); page.addView(top, lp(-1, -2, 16));
        if (needs.isEmpty()) { top.addView(text(this, "Todo en orden", 20, SAGE, SANS_MED)); top.addView(text(this, "Nada que hacer hoy", 14, MUTED, SANS), lp(-1, -2, 2)); }
        else for (int i = 0; i < needs.size(); i++) top.addView(text(this, needs.get(i), i == 0 ? 20 : 16, CLAY, SANS_MED), lp(-1, -2, i == 0 ? 0 : 6));

        int bin = Math.min(100, prefs.getInt("binArea", 0) * 100 / Home.BIN_M2), tank = Math.min(100, prefs.getInt("tankMin", 0) * 100 / Home.TANK_MIN);
        org.json.JSONArray runs = Check.read(this).optJSONArray("runs"), hist = Home.history(this); int health = Tracker.health(runs);
        org.json.JSONObject last = hist.length() == 0 ? null : hist.optJSONObject(hist.length() - 1);
        LinearLayout c = card(this); page.addView(c, lp(-1, -2, 14));
        c.addView(careRow(R.drawable.i_stop, "Depósito", bin == 0 ? "Vacío" : bin + " % lleno", bin >= 90, BOXES));
        c.addView(careRow(R.drawable.i_drop2, "Agua", tank == 0 ? "Sin usar" : tank + " % usada", tank >= 90, BOXES));
        c.addView(careRow(R.drawable.i_mop, "Piezas", parts == null ? "Sin datos" : Say.worn(parts) >= 0 ? "Cambiar una" : "Bien", parts != null && Say.worn(parts) >= 0, PARTS));
        c.addView(careRow(R.drawable.i_battery, "Batería", health >= 0 ? "Salud " + health + " %" : "Midiendo, " + Math.min(6, runs == null ? 0 : runs.length()) + " de 6", health >= 0 && health < 75, BATTERY));
        c.addView(careRow(R.drawable.i_area, "Última limpieza", last == null ? "Ninguna" : last.optInt("area") + " m², " + Say.ago(System.currentTimeMillis() - last.optLong("t")), false, STATS));

        page.addView(eyebrow(this, "Ajustes"), lp(-1, -2, 22));
        LinearLayout s = card(this); page.addView(s, lp(-1, -2, 8));
        int on = 0; org.json.JSONArray sch = Sched.all(this); for (int i = 0; i < sch.length(); i++) if (sch.optJSONObject(i).optBoolean("on", true)) on++;
        s.addView(careRow(R.drawable.i_vacmop, "Limpieza y sonido", "", false, CLEANING));
        s.addView(careRow(R.drawable.i_timer, "Programaciones", on == 0 ? "Ninguna" : on + (on == 1 ? " activa" : " activas"), false, SCHEDULES));
        s.addView(careRow(R.drawable.i_moon, "Hábitos y silencio", "", false, HABITS));
        s.addView(careRow(R.drawable.i_cloud, "Conexión y copia", "", false, LINK));
        View lang = careRow(R.drawable.i_edit, "Idioma · Language", L.get(this).isEmpty() ? "Auto" : L.name(this), false, CARE); lang.setOnClickListener(v -> language()); s.addView(lang);
    }
    private void language() {
        String[] n = new String[L.NAMES.length]; int on = 0;
        for (int k = 0; k < n.length; k++) { n[k] = L.NAMES[k][1]; if (L.NAMES[k][0].equals(L.get(this))) on = k; }
        new android.app.AlertDialog.Builder(this).setTitle("Idioma · Language")
            .setSingleChoiceItems(n, on, (d, w) -> { d.dismiss(); if (!L.NAMES[w][0].equals(L.get(this))) L.set(this, L.NAMES[w][0]); }).setNegativeButton("Cancelar", null).show();
    }
    private View careRow(int icon, String name, String value, boolean warn, int to) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.setMinimumHeight(dp(52));
        l.addView(ic(icon, warn ? CLAY : SAGE, 20));
        TextView n = text(this, name, 16, INK, SANS_MED); n.setPadding(dp(14), 0, dp(8), 0); l.addView(n);
        TextView v = text(this, value, 14.5f, warn ? CLAY : MUTED, SANS); v.setGravity(Gravity.END); l.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
        TextView go = text(this, "›", 22, MUTED, SANS); go.setPadding(dp(10), 0, 0, dp(3)); l.addView(go);
        l.setOnClickListener(x -> go(to)); return l;
    }

    private View pieces() {
        LinearLayout c = card(this);
        if (parts == null) c.addView(text(this, offline ? "Se verán cuando la aspiradora conteste." : "Leyendo…", 14, MUTED, SANS));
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
            c.addView(bar(pct, pct < 10), lp(-1, dp(8), 8));
        }
        return c;
    }

    private View quiet() {
        LinearLayout d = card(this);
        if (dnd == null) { d.addView(eyebrow(this, "No molestar")); d.addView(text(this, offline ? "Se verá cuando la aspiradora conteste." : "Leyendo…", 14, MUTED, SANS), lp(-1, -2, 10)); }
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

        return d;
    }

    private void link() {
        LinearLayout bk = card(this); page.addView(bk, lp(-1, -2, 14));
        bk.addView(eyebrow(this, "Copia de seguridad"));
        bk.addView(text(this, "Zonas, límites, programaciones, historial, batería, el dibujo del mapa y la clave de tu aspiradora, en un archivo. Guárdalo en un lugar privado.", 13.5f, MUTED, SANS), lp(-1, -2, 6));
        LinearLayout br = new LinearLayout(this);
        TextView save = pill("Guardar copia", false);
        save.setOnClickListener(v -> startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE)
            .setType("application/json").putExtra(android.content.Intent.EXTRA_TITLE, "Luma Aspiradora " + new java.text.SimpleDateFormat("yyyy-MM-dd").format(new java.util.Date()) + ".json"), 41));
        br.addView(save, new LinearLayout.LayoutParams(0, dp(50), 1));
        TextView load = pill("Recuperar", false);
        load.setOnClickListener(v -> startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("*/*"), 42));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(0, dp(50), 1); ll.leftMargin = dp(10); br.addView(load, ll);
        bk.addView(br, lp(-1, -2, 12));

        LinearLayout s = card(this); page.addView(s, lp(-1, -2, 14));
        s.addView(eyebrow(this, "Conexión"));
        s.addView(text(this, (offline ? "No contesta" : robot != null && robot.viaCloud() ? "No contesta por Wi-Fi, uso internet" : "Conectada") + ". Dirección " + prefs.getString("ip", "?"), 14, INK, SANS), lp(-1, -2, 8));
        Cloud cl = Cloud.of(this);
        s.addView(divider());
        s.addView(text(this, "Desde cualquier lugar", 16, INK, SANS_MED), lp(-1, -2, 4));
        s.addView(text(this, cl.ready() ? "Con tu cuenta de Xiaomi (" + cl.who() + "). Si el Wi-Fi no llega, las órdenes van por internet."
            : "Entra con tu cuenta de Xiaomi para manejarla desde la calle y para el aviso al salir de casa.", 13.5f, MUTED, SANS), lp(-1, -2, 2));
        if (cl.ready()) {
            s.addView(row("Preguntar al llegar a casa", "Si sigue limpiando cuando vuelves, te ofrece mandarla a la base", prefs.getBoolean("askOnArrive", true),
                () -> { prefs.edit().putBoolean("askOnArrive", !prefs.getBoolean("askOnArrive", true)).apply(); again(); }), lp(-1, -2, 6));
            s.addView(row("Preguntar al salir de casa", "Al irte, te ofrece ponerla a limpiar (se revisa cada 15 min)", prefs.getBoolean("askOnLeave", true),
                () -> { prefs.edit().putBoolean("askOnLeave", !prefs.getBoolean("askOnLeave", true)).apply(); again(); }), lp(-1, -2, 6));
            TextView out = text(this, "Cerrar sesión de Xiaomi", 13.5f, CLAY, SANS_MED); out.setPadding(0, dp(10), 0, dp(4));
            out.setOnClickListener(v -> { cl.logout(); again(); });
            s.addView(out);
        } else {
            TextView in = pill("Entrar con Xiaomi", true);
            in.setOnClickListener(v -> startActivityForResult(new android.content.Intent(this, LoginActivity.class), 50));
            s.addView(in, lp(-1, dp(50), 10));
        }
        TextView change = pill("Cambiar token o dirección", false);
        change.setOnClickListener(v -> { h.removeCallbacks(poll); page = null; root.removeAllViews(); setup(); });
        s.addView(change, lp(-1, dp(50), 12));
    }

    private View battery() {
        org.json.JSONObject t = Check.read(this);
        org.json.JSONArray runs = t.optJSONArray("runs"), ch = t.optJSONArray("charges");
        int nr = runs == null ? 0 : runs.length(), nc = ch == null ? 0 : ch.length();
        LinearLayout c = card(this);
        LinearLayout big = new LinearLayout(this); big.setGravity(Gravity.BOTTOM);
        big.addView(text(this, Say.num(t.optDouble("cycles", 0)), 40, INK, SANS_MED));
        big.addView(text(this, "  ciclos de carga contados", 14, MUTED, SANS), new LinearLayout.LayoutParams(-2, -2));
        c.addView(big, lp(-1, -2, 6));
        int health = Tracker.health(runs);
        String hText = health >= 0 ? "Salud estimada: " + health + " %" + (health < 75 ? ", ya rinde bastante menos" : health < 90 ? ", empieza a gastarse" : ", como nueva")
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

    private View boxes() {
        LinearLayout c = card(this);
        int bin = prefs.getInt("binArea", 0), tank = prefs.getInt("tankMin", 0);
        int bp = Math.min(100, bin * 100 / Home.BIN_M2), tp = Math.min(100, tank * 100 / Home.TANK_MIN);
        LinearLayout r1 = new LinearLayout(this); r1.setGravity(Gravity.CENTER_VERTICAL);
        r1.addView(text(this, "Depósito de polvo", 15, INK, SANS_MED), new LinearLayout.LayoutParams(0, -2, 1));
        r1.addView(text(this, bin == 0 ? "Vacío" : bp + " % lleno, " + bin + " m²", 14, bp >= 90 ? CLAY : MUTED, SANS));
        c.addView(r1); if (bin > 0) c.addView(bar(bp, bp >= 90), lp(-1, dp(8), 8));
        LinearLayout r2 = new LinearLayout(this); r2.setGravity(Gravity.CENTER_VERTICAL);
        r2.addView(text(this, "Agua del tanque", 15, INK, SANS_MED), new LinearLayout.LayoutParams(0, -2, 1));
        r2.addView(text(this, tank == 0 ? "Sin usar" : tp + " % usada, " + tank + " min", 14, tp >= 90 ? CLAY : MUTED, SANS));
        c.addView(r2, lp(-1, -2, 14)); if (tank > 0) c.addView(bar(tp, tp >= 90), lp(-1, dp(8), 8));
        LinearLayout br = new LinearLayout(this);
        TextView e1 = pill("Lo vacié", false); e1.setOnClickListener(v -> { prefs.edit().putInt("binArea", 0).putBoolean("binTold", false).apply(); again(); });
        br.addView(e1, new LinearLayout.LayoutParams(0, dp(46), 1));
        TextView e2 = pill("Lo llené", false); e2.setOnClickListener(v -> { prefs.edit().putInt("tankMin", 0).putBoolean("tankTold", false).apply(); again(); });
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, dp(46), 1); l2.leftMargin = dp(10); br.addView(e2, l2);
        c.addView(br, lp(-1, -2, 14));
        c.addView(text(this, "Es una estimación por m² y minutos de trapeo. Sacar y volver a poner el depósito también lo pone a cero.", 12.5f, MUTED, SANS), lp(-1, -2, 8));
        return c;
    }

    private View habits() {
        LinearLayout c = card(this);
        c.addView(eyebrow(this, "Batería baja"));
        int lim = prefs.getInt("lowLimit", 15);
        int[] opts = {0, 10, 15, 20, 25}; int sel = 2; for (int i = 0; i < opts.length; i++) if (opts[i] == lim) sel = i;
        c.addView(text(this, "Si limpiando baja de este nivel, vuelve a la base y te avisa.", 13.5f, MUTED, SANS), lp(-1, -2, 4));
        c.addView(segmented(this, new String[]{"No", "10 %", "15 %", "20 %", "25 %"}, sel, i -> { prefs.edit().putInt("lowLimit", opts[i]).apply(); again(); }), lp(-1, -2, 10));
        if (lim > 0) c.addView(row("Seguir cuando cargue", "Al llegar al 80 % retoma la limpieza", prefs.getBoolean("resumeAfter", true),
            () -> { prefs.edit().putBoolean("resumeAfter", !prefs.getBoolean("resumeAfter", true)).apply(); again(); }), lp(-1, -2, 6));
        c.addView(divider());
        c.addView(eyebrow(this, "Quieta fuera de la base"), lp(-1, -2, 6));
        int still = prefs.getInt("idleLimit", Home.IDLE_MIN);
        int[] mins = {0, 5, 10, 20, 30}; int at = 2; for (int i = 0; i < mins.length; i++) if (mins[i] == still) at = i;
        c.addView(text(this, "Si se queda parada o en pausa este tiempo, vuelve sola a cargar y te avisa.", 13.5f, MUTED, SANS), lp(-1, -2, 4));
        c.addView(segmented(this, new String[]{"No", "5 min", "10 min", "20 min", "30 min"}, at, i -> { prefs.edit().putInt("idleLimit", mins[i]).apply(); again(); }), lp(-1, -2, 10));
        c.addView(divider());
        boolean night = prefs.getBoolean("night", false);
        c.addView(row("Modo noche", "Al empezar de noche: potencia Silencio y voz baja", night,
            () -> { prefs.edit().putBoolean("night", !prefs.getBoolean("night", false)).apply(); again(); }), lp(-1, -2, 6));
        if (night) {
            LinearLayout times = new LinearLayout(this);
            times.addView(hourChip("Desde", "nightFrom", 21), new LinearLayout.LayoutParams(0, dp(64), 1));
            View sp = new View(this); times.addView(sp, new LinearLayout.LayoutParams(dp(10), 1));
            times.addView(hourChip("Hasta", "nightTo", 7), new LinearLayout.LayoutParams(0, dp(64), 1));
            c.addView(times, lp(-1, -2, 10));
        }
        return c;
    }

    private View hourChip(String label, String key, int def) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER); l.setBackground(round(BG, 18));
        l.addView(text(this, label, 12, MUTED, SANS));
        l.addView(text(this, String.format(java.util.Locale.US, "%02d:00", prefs.getInt(key, def)), 20, INK, SANS_MED));
        l.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> { prefs.edit().putInt(key, hh).apply(); again(); }, prefs.getInt(key, def), 0, true).show());
        return l;
    }

    private View stats() {
        LinearLayout c = card(this);
        c.addView(eyebrow(this, "Desde que usas la app"));
        org.json.JSONArray hist = Home.history(this);
        int area = 0, min = 0; int[] perDay = new int[7]; long first = Long.MAX_VALUE;
        java.util.Calendar k = java.util.Calendar.getInstance();
        for (int i = 0; i < hist.length(); i++) {
            org.json.JSONObject r = hist.optJSONObject(i); area += r.optInt("area"); min += r.optInt("min");
            k.setTimeInMillis(r.optLong("t")); perDay[(k.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7]++; first = Math.min(first, r.optLong("t"));
        }
        if (hist.length() == 0) { c.addView(text(this, "Aquí verás los m², las horas y tus días de limpieza.", 14, MUTED, SANS), lp(-1, -2, 8)); return c; }
        LinearLayout big = new LinearLayout(this);
        big.addView(statCell(String.valueOf(area), "m² limpios"), new LinearLayout.LayoutParams(0, -2, 1));
        big.addView(statCell((min / 60) + " h " + (min % 60), "limpiando"), new LinearLayout.LayoutParams(0, -2, 1));
        big.addView(statCell(String.valueOf(hist.length()), hist.length() == 1 ? "limpieza" : "limpiezas"), new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(big, lp(-1, -2, 8));
        double weeks = Math.max(1, (System.currentTimeMillis() - first) / (7.0 * 86400000));
        int best = 0; for (int i = 1; i < 7; i++) if (perDay[i] > perDay[best]) best = i;
        String[] dn = {"los lunes", "los martes", "los miércoles", "los jueves", "los viernes", "los sábados", "los domingos"};
        String perWeek = Say.num(hist.length() / weeks);
        c.addView(text(this, "Unas " + perWeek + " limpiezas por semana. Limpia más " + dn[best] + ".", 14, MUTED, SANS), lp(-1, -2, 10));
        return c;
    }
    private int monthBack; // 0 this month, 1 the one before…
    private View monthCard() {
        LinearLayout c = card(this); java.util.Calendar k = java.util.Calendar.getInstance(); k.set(java.util.Calendar.DAY_OF_MONTH, 1); k.add(java.util.Calendar.MONTH, -monthBack); int y = k.get(java.util.Calendar.YEAR), mo = k.get(java.util.Calendar.MONTH);
        org.json.JSONArray hist = Home.history(this); Rooms.Month m = Rooms.month(mapView.plan, hist, y, mo); boolean older = false; k.set(y, mo, 1, 0, 0, 0); for (int i = 0; i < hist.length(); i++) older |= hist.optJSONObject(i).optLong("t") < k.getTimeInMillis();
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.addView(eyebrow(this, "Resumen del mes"), new LinearLayout.LayoutParams(0, -2, 1));
        if (older) top.addView(link("Anterior", () -> { monthBack++; again(); })); if (monthBack > 0) top.addView(link("Siguiente", () -> { monthBack--; again(); })); c.addView(top);
        if (m.n == 0) { c.addView(text(this, Ticket.monthName(y, mo) + ": ninguna limpieza.", 14, MUTED, SANS), lp(-1, -2, 8)); return c; }
        String room = m.room < 0 || mapView.plan == null || mapView.plan.boxes.size() < 2 ? null : mapView.plan.name(m.room);
        ImageView v = new ImageView(this); v.setAdjustViewBounds(true); v.setImageBitmap(Ticket.month(m, y, mo, room)); v.setContentDescription(Ticket.monthName(y, mo) + ": " + m.area + " m², " + m.n + (m.n == 1 ? " limpieza" : " limpiezas")); c.addView(v, lp(-1, -2, 8));
        LinearLayout row = new LinearLayout(this); String file = String.format(java.util.Locale.US, "Resumen %d-%02d", y, mo + 1); boolean canSave = android.os.Build.VERSION.SDK_INT >= 29;
        TextView a = pill("Guardar", false), b = pill("Compartir", false); a.setOnClickListener(x -> picture(() -> Ticket.month(m, y, mo, room), file, false)); b.setOnClickListener(x -> picture(() -> Ticket.month(m, y, mo, room), file, true));
        if (canSave) row.addView(a, new LinearLayout.LayoutParams(0, dp(50), 1)); LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, dp(50), 1); if (canSave) bl.leftMargin = dp(8); row.addView(b, bl); c.addView(row, lp(-1, -2, 12));
        return c;
    }
    private View statCell(String big, String small) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        l.addView(text(this, big, 24, INK, SANS_MED)); l.addView(text(this, small, 12.5f, MUTED, SANS)); return l;
    }

    private View schedules() {
        LinearLayout c = card(this);
        c.addView(text(this, "Las lanza el teléfono, así que solo funcionan si estás en el Wi-Fi de la casa a esa hora.", 13.5f, MUTED, SANS));
        org.json.JSONArray a = Sched.all(this);
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.optJSONObject(i); final int idx = i;
            String what = Jobs.label(this, mapView.plan, Sched.what(o));
            View r = row(String.format(java.util.Locale.US, "%02d:%02d, %s", o.optInt("h"), o.optInt("m"), what), Sched.label(o) + ". Mantén pulsado para cambiar", o.optBoolean("on", true), () -> {
                try { org.json.JSONArray all = Sched.all(this); all.getJSONObject(idx).put("on", !all.getJSONObject(idx).optBoolean("on", true)); Sched.save(this, all); again(); } catch (Exception ignored) { }
            });
            r.setOnLongClickListener(v -> { editSched(idx); return true; });
            c.addView(r, lp(-1, -2, 8));
        }
        TextView add = pill("Nueva programación", false);
        add.setOnClickListener(v -> editSched(-1));
        c.addView(add, lp(-1, dp(50), 12));
        return c;
    }

    private void editSched(int idx) {
        org.json.JSONArray all = Sched.all(this);
        org.json.JSONObject o = idx >= 0 ? all.optJSONObject(idx) : null;
        int[] days = {o == null ? 0x1f : o.optInt("days")}, hm = {o == null ? 10 : o.optInt("h"), o == null ? 0 : o.optInt("m")};
        String[] what = {o == null ? "all" : Sched.what(o)};
        int[] suc = {o == null ? -1 : o.optInt("suction", -1)};
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(22), dp(10), dp(22), dp(6)); ScrollView sv = new ScrollView(this); sv.addView(f);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            f.removeAllViews();
            TextView time = text(this, String.format(java.util.Locale.US, "%02d:%02d", hm[0], hm[1]), 34, INK, SANS_MED); time.setGravity(Gravity.CENTER);
            time.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> { hm[0] = hh; hm[1] = mm; paint[0].run(); }, hm[0], hm[1], true).show());
            f.addView(time);
            LinearLayout dr = new LinearLayout(this);
            for (int i = 0; i < 7; i++) {
                final int bit = 1 << i; boolean on = (days[0] & bit) != 0;
                TextView d = text(this, Sched.DAYS[i], 14, on ? ON : INK, SANS_MED); d.setGravity(Gravity.CENTER);
                d.setBackground(on ? round(SAGE, 18) : outline(SURFACE, LINE, 18));
                d.setOnClickListener(v -> { days[0] ^= bit; paint[0].run(); });
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(38), 1); l.setMargins(dp(2), 0, dp(2), 0); dr.addView(d, l);
            }
            f.addView(dr, lp(-1, -2, 12));
            f.addView(eyebrow(this, "Qué limpia"), lp(-1, -2, 14));
            placeButtons(f, places(true), what[0], v -> { what[0] = v; paint[0].run(); });
            if (!what[0].startsWith("zone:") && !what[0].startsWith("routine:")) { // those have their own
                f.addView(eyebrow(this, "Potencia"), lp(-1, -2, 14));
                f.addView(segmented(this, new String[]{"Igual", "Silencio", "Normal", "Media", "Turbo"}, suc[0] + 1, i -> { suc[0] = i - 1; paint[0].run(); }), lp(-1, -2, 6));
            }
        };
        paint[0].run();
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this).setTitle(o == null ? "Nueva programación" : "Programación").setView(sv)
            .setPositiveButton("Guardar", (d, w) -> {
                try {
                    org.json.JSONObject n = new org.json.JSONObject().put("id", o == null ? System.currentTimeMillis() : o.optLong("id")).put("days", days[0])
                        .put("h", hm[0]).put("m", hm[1]).put("what", what[0]).put("suction", what[0].startsWith("zone:") || what[0].startsWith("routine:") ? -1 : suc[0]).put("on", true);
                    if (idx >= 0) all.put(idx, n); else all.put(n);
                    Sched.save(this, all); again();
                    android.app.AlarmManager am = getSystemService(android.app.AlarmManager.class);
                    if (android.os.Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms())
                        Toast.makeText(this, "Puede empezar unos minutos tarde: Android no dio permiso de alarmas exactas", Toast.LENGTH_LONG).show();
                } catch (Exception ignored) { }
            }).setNegativeButton("Cancelar", null);
        if (o != null) b.setNeutralButton("Borrar", (d, w) -> { all.remove(idx); Sched.save(this, all); again(); });
        b.show();
    }

    @Override protected void onActivityResult(int rq, int res, android.content.Intent data) {
        super.onActivityResult(rq, res, data);
        if (rq == 50) { if (res == RESULT_OK) { start(); h.removeCallbacks(poll); h.post(poll); } else { again(); } return; }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri u = data.getData();
        io.execute(() -> {
            String msg;
            try {
                if (rq == 41) {
                    try (java.io.OutputStream out = getContentResolver().openOutputStream(u, "wt")) { out.write(Backup.write(this).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
                    msg = "Copia guardada";
                } else {
                    java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                    try (java.io.InputStream in = getContentResolver().openInputStream(u)) { byte[] k = new byte[8192]; for (int n; (n = in.read(k)) > 0; ) { b.write(k, 0, n); if (b.size() > 8 << 20) throw new Exception("Ese archivo es demasiado grande"); } }
                    msg = "Recuperado: " + Backup.read(this, b.toString("UTF-8"));
                    h.post(() -> { trail = Trail.of(this); start(); h.removeCallbacks(poll); h.post(poll); });
                }
            } catch (Exception e) { msg = e.getMessage() != null ? e.getMessage() : "No se pudo"; }
            String m = msg; h.post(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
        });
    }

    // ───────────────────────── pieces ─────────────────────────

    private View timeChip(String label, int idx) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER);
        l.setBackground(round(BG, 18));
        l.addView(text(this, label, 12, MUTED, SANS));
        l.addView(text(this, String.format("%02d:%02d", dnd[idx], dnd[idx + 1]), 20, INK, SANS_MED));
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

    private View bar(int pct, boolean warn) {
        FrameLayout f = new FrameLayout(this); f.setBackground(round(BG, 4));
        View fill = new View(this); fill.setBackground(round(warn ? CLAY : SAGE, 4));
        f.addView(fill, new FrameLayout.LayoutParams(0, -1));
        f.post(() -> { ViewGroup.LayoutParams l = fill.getLayoutParams(); l.width = f.getWidth() * Math.max(2, pct) / 100; fill.setLayoutParams(l); });
        return f;
    }

    private TextView note(String s) {
        TextView t = text(this, s, 13.5f, CLAY, SANS_MED); t.setBackground(round(CLAY_SOFT, 14)); t.setPadding(dp(12), dp(9), dp(12), dp(9)); return t;
    }

    private View iconRound(int res, String label) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER);
        l.setBackground(outline(SURFACE, LINE, 31));
        l.addView(ic(res, INK, 22)); TextView t = text(this, label, 11.5f, INK, SANS_MED); t.setGravity(Gravity.CENTER); l.addView(t);
        l.setContentDescription(label); return l;
    }
    private static String volText(int v) { return v == 0 ? "Muda" : "Nivel " + v; }
    private static int clamp(int v, int a, int b) { return Math.max(a, Math.min(b, v)); }
}
