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

    private final Runnable poll = new Runnable() { @Override public void run() { refresh(); h.postDelayed(this, offline ? 8000 : robot != null && robot.viaCloud() ? 6000 : st != null && (st.cleaning() || st.returning()) ? 2000 : 3000); } };
    private Trail trail;
    private MapView mapView;
    private String job; // "zone" or "spot" while one of those is running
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
        Check.schedule(this); Sched.arm(this);
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        start();
    }

    private void start() {
        root.removeAllViews(); mapRoot = null; mapView = null; sheet = null; draftWalls = null; draftZones = null;
        robot = Home.robot(this);
        if (robot == null) { setup(); return; }
        scroll = new ScrollView(this); scroll.setClipToPadding(false);
        page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(dp(20), dp(26), dp(20), dp(120)); page.setClipToPadding(false); page.setClipChildren(false);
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
        if (tab == 1 && mapRoot != null && (mapView.touching || sheet.busy())) { mapView.invalidate(); return; } // not under the finger: the next poll does it
        String s = sig();
        if (s.equals(lastSig)) return;
        lastSig = s;
        page.removeAllViews(); dial = null;
        // the map is a screen of its own: it doesn't live inside the page that scrolls
        scroll.setVisibility(tab == 1 ? View.GONE : View.VISIBLE);
        if (mapRoot != null) mapRoot.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
        getWindow().setStatusBarColor(tab == 1 ? MAP_BG : BG);
        if (tab == 1) { map(); return; }
        if (offline) {
            banner = text(this, wifi == null ? "El teléfono no está en el Wi-Fi de la casa. Conéctalo y vuelvo a intentar." : "El Wi-Fi está flojo aquí: no contesta la aspiradora. Sigo intentando…", 13.5f, CLAY, SANS_MED);
            banner.setBackground(round(CLAY_SOFT, 16)); banner.setPadding(dp(14), dp(10), dp(14), dp(10));
            page.addView(banner, lp(-1, -2, 0));
        }
        if (tab == 0) today(); else if (tab == 2) cleaning(); else care();
    }

    private void today() {
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text(this, greeting(), 14, MUTED, SANS), new LinearLayout.LayoutParams(0, -2, 1));
        if (!offline && robot != null && robot.viaCloud()) {
            TextView net = text(this, "Por internet", 12, SAGE, SANS_MED); net.setBackground(round(SAGE_SOFT, 12)); net.setPadding(dp(10), dp(4), dp(10), dp(4));
            top.addView(net);
        }
        page.addView(top, lp(-1, -2, offline ? 14 : 0));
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
        main.setOnClickListener(v -> mainAction());
        row.addView(main, new LinearLayout.LayoutParams(0, dp(62), 1));
        View home = iconRound(R.drawable.i_home, "Base");
        home.setOnClickListener(v -> { if (st == null) return; st.state = 4; send("volver a la base", Robot::home); });
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(62), dp(62)); hl.leftMargin = dp(10); row.addView(home, hl);
        if (on || paused) {
            View stop = iconRound(R.drawable.i_stop, "Parar");
            stop.setOnClickListener(v -> {
                int edge = st.edge; String j = job; job = null; st.state = 1;
                send("parar", r -> { if ("zone".equals(j)) r.stopZone(); else if ("spot".equals(j)) r.stopSpot(); else r.stop(edge); });
            });
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(dp(62), dp(62)); sl.leftMargin = dp(10); row.addView(stop, sl);
        }
        page.addView(row, lp(-1, -2, 22));

        org.json.JSONArray zs = Home.zones(this);
        for (int i = 0; i < zs.length(); i++) if (zs.optJSONObject(i).optBoolean("meal")) {
            org.json.JSONObject z = zs.optJSONObject(i);
            TextView meal = text(this, "Después de comer  ·  " + z.optString("name"), 15.5f, SAGE, SANS_MED);
            meal.setGravity(Gravity.CENTER); meal.setBackground(round(SAGE_SOFT, 26));
            meal.setOnClickListener(v -> { if (st == null) return; job = "zone"; st.state = 3; Watch.start(this); send("limpiar " + z.optString("name"), r -> Home.cleanZone(r, z)); });
            page.addView(meal, lp(-1, dp(54), 12));
        }
        if (zs.length() > 0) {
            page.addView(eyebrow(this, "Tus zonas"), lp(-1, -2, 20));
            HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.setClipToPadding(false);
            LinearLayout chips = new LinearLayout(this); hs.addView(chips);
            for (int i = 0; i < zs.length(); i++) {
                org.json.JSONObject z = zs.optJSONObject(i);
                String extra = z.optInt("suction", -1) == 3 ? " · turbo" : z.optInt("mop", -1) == 2 ? " · trapear" : z.optInt("times", 1) > 1 ? " · ×2" : "";
                TextView ch = text(this, z.optString("name") + extra, 14.5f, INK, SANS_MED);
                ch.setBackground(outline(SURFACE, LINE, 22)); ch.setPadding(dp(18), dp(12), dp(18), dp(12));
                ch.setOnClickListener(v -> { if (st == null) return; job = "zone"; st.state = 3; Watch.start(this); send("limpiar " + z.optString("name"), r -> Home.cleanZone(r, z)); });
                ch.setOnLongClickListener(v -> { editZone(z, null); return true; });
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2); cl.rightMargin = dp(8); chips.addView(ch, cl);
            }
            page.addView(hs, lp(-1, -2, 8));
        }

        if (st == null) return;
        page.addView(modesCard(), lp(-1, -2, 18));

        TextView find = pill("Hacer sonar la aspiradora", false);
        find.setOnClickListener(v -> send("buscarla", Robot::find));
        page.addView(find, lp(-1, dp(52), 14));
    }

    /** What it will do: mode, power and water, as round icons. */
    private View modesCard() {
        LinearLayout c = card(this);
        c.addView(eyebrow(this, "Qué hace"));
        c.addView(iconChoice(new String[]{"Aspirar", "Aspirar y trapear", "Trapear"}, new int[]{R.drawable.i_fan3, R.drawable.i_vacmop, R.drawable.i_drop3}, st.mopMode,
            i -> { st.mopMode = i; send("cambiar el modo", r -> r.mopMode(i)); lastSig = ""; render(); }), lp(-1, -2, 14));
        if (st.mopMode != 0 && !st.mopAttached())
            c.addView(note("Para trapear, pon el tanque de agua con la mopa."), lp(-1, -2, 10));
        c.addView(eyebrow(this, "Potencia"), lp(-1, -2, 16));
        c.addView(iconChoice(Robot.SUCTION, new int[]{R.drawable.i_moon, R.drawable.i_fan1, R.drawable.i_fan2, R.drawable.i_fan3}, clamp(st.suction, 0, 3),
            i -> { st.suction = i; send("cambiar la potencia", r -> r.suction(i)); lastSig = ""; render(); }), lp(-1, -2, 14));
        if (st.mopMode != 0) {
            c.addView(eyebrow(this, "Agua"), lp(-1, -2, 16));
            c.addView(iconChoice(Robot.WATER, new int[]{R.drawable.i_drop1, R.drawable.i_drop2, R.drawable.i_drop3}, clamp(st.water - 11, 0, 2),
                i -> { st.water = 11 + i; send("cambiar el agua", r -> r.water(11 + i)); lastSig = ""; render(); }), lp(-1, -2, 14));
        }
        return c;
    }

    /** Start, pause or carry on, whatever fits now. */
    private void mainAction() {
        if (st == null) return;
        int edge = st.edge;
        if (st.cleaning() && "spot".equals(job)) { st.state = 1; job = null; send("parar", Robot::stopSpot); }
        else if (st.cleaning() && "zone".equals(job)) { st.state = 2; send("pausar", Robot::pauseZone); }
        else if (st.paused() && "zone".equals(job)) { st.state = 3; send("seguir", r -> r.m.call("set_mode", new org.json.JSONArray().put(3).put(1))); }
        else if (st.cleaning()) { st.state = 2; send("pausar", r -> r.pause(edge)); }
        else { st.state = st.mopMode == 0 ? 3 : st.mopMode == 2 ? 7 : 6; Watch.start(this); send("empezar", r -> { Home.beforeStart(this, r); r.start(edge); }); }
        lastSig = ""; render();
    }

    // ───────────── icons ─────────────

    private ImageView ic(int res, int color, int sizeDp) {
        ImageView v = new ImageView(this); v.setImageResource(res); v.setColorFilter(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))); return v;
    }
    /** A round floating button with an icon (the map's side tools). */
    private View fab(int res, boolean on, String label, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(on ? round(SAGE, 22) : round(SURFACE, 22)); f.setElevation(dp(on ? 4 : 3));
        ImageView i = ic(res, on ? SURFACE : INK, 22);
        f.addView(i, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        f.setContentDescription(label); f.setOnClickListener(l);
        f.setOnLongClickListener(v -> { Toast.makeText(this, label, Toast.LENGTH_SHORT).show(); return true; });
        return f;
    }
    /** Xiaomi-style choice: round icons with a label under each; the chosen one filled. */
    private View iconChoice(String[] labels, int[] icons, int sel, Ui.Pick pick) {
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < labels.length; i++) {
            final int k = i; boolean on = i == sel;
            LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout circle = new FrameLayout(this);
            circle.setBackground(on ? round(SAGE, 29) : outline(SURFACE, LINE, 29)); if (on) circle.setElevation(dp(3));
            circle.addView(ic(icons[i], on ? SURFACE : MUTED, 26), new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
            col.addView(circle, new LinearLayout.LayoutParams(dp(58), dp(58)));
            TextView t = text(this, labels[i], 12.5f, on ? SAGE : MUTED, on ? SANS_MED : SANS); t.setGravity(Gravity.CENTER); t.setMaxLines(2);
            col.addView(t, lp(-1, -2, 6));
            col.setOnClickListener(v -> { if (k != sel) pick.on(k); });
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return row;
    }
    /** Area · time · battery, each with its icon. */
    private View statStrip() {
        LinearLayout s = new LinearLayout(this); s.setBackground(round(SURFACE, 22)); s.setElevation(dp(1)); s.setPadding(dp(8), dp(12), dp(8), dp(12));
        int area = st == null ? 0 : st.area, min = st == null ? 0 : st.minutes;
        if (st != null && area == 0 && min == 0) { // like Mi Home: show the last cleaning when it's resting
            org.json.JSONArray hh = Home.history(this);
            if (hh.length() > 0) { org.json.JSONObject last = hh.optJSONObject(hh.length() - 1); area = last.optInt("area"); min = last.optInt("min"); }
        }
        String[][] cells = {{st == null ? "–" : String.valueOf(area), "m²", "Área"}, {st == null ? "–" : String.valueOf(min), "min", "Tiempo"}, {st == null ? "–" : String.valueOf(st.battery), "%", "Batería"}};
        int[] icons = {R.drawable.i_area, R.drawable.i_timer, st != null && st.docked() && st.battery < 100 ? R.drawable.i_bolt : R.drawable.i_battery};
        for (int i = 0; i < 3; i++) {
            LinearLayout c = new LinearLayout(this); c.setGravity(Gravity.CENTER); c.setOrientation(LinearLayout.VERTICAL);
            LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
            top.addView(ic(icons[i], i == 2 && st != null && st.battery <= 20 ? CLAY : SAGE, 16));
            TextView v = text(this, " " + cells[i][0], 21, INK, SERIF); top.addView(v);
            top.addView(text(this, " " + cells[i][1], 12, MUTED, SANS));
            c.addView(top); TextView cap = text(this, cells[i][2], 12, MUTED, SANS); cap.setGravity(Gravity.CENTER); c.addView(cap);
            s.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
            if (i < 2) { View dv = new View(this); dv.setBackgroundColor(LINE); s.addView(dv, new LinearLayout.LayoutParams(dp(1), -1)); }
        }
        return s;
    }
    /** Two big cards under the map: what it's doing (tap → base), and start / pause. */
    private View actionCards() {
        LinearLayout row = new LinearLayout(this);
        boolean on = st != null && st.cleaning(), paused = st != null && st.paused(), home = st != null && st.returning(), dock = st != null && st.docked();
        int sIcon = dock ? R.drawable.i_bolt : home ? R.drawable.i_home : on ? R.drawable.i_fan3 : R.drawable.i_home;
        int sColor = dock ? 0xff3fae6a : home ? 0xff3fae6a : on ? SAGE : INK;
        String sText = st == null ? "Conectando" : dock ? (st.battery < 100 ? "Cargando" : "En la base") : home ? "Volviendo" : on ? "Limpiando" : "A la base";
        row.addView(bigCard(sIcon, sColor, sText, v -> { if (st == null || st.docked()) return; st.state = 4; send("volver a la base", Robot::home); lastSig = ""; render(); }), new LinearLayout.LayoutParams(0, dp(78), 1));
        View gap = new View(this); row.addView(gap, new LinearLayout.LayoutParams(dp(10), 1));
        row.addView(bigCard(on ? R.drawable.i_pause : R.drawable.i_play, on ? CLAY : SAGE, on ? "Pausar" : paused ? "Seguir" : "Limpiar", v -> mainAction()), new LinearLayout.LayoutParams(0, dp(78), 1));
        return row;
    }
    private View bigCard(int res, int color, String label, View.OnClickListener l) {
        LinearLayout c = new LinearLayout(this); c.setGravity(Gravity.CENTER_VERTICAL); c.setPadding(dp(16), 0, dp(12), 0);
        c.setBackground(round(SURFACE, 22)); c.setElevation(dp(1));
        FrameLayout circle = new FrameLayout(this); circle.setBackground(round(color, 22));
        circle.addView(ic(res, SURFACE, 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        c.addView(circle, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView t = text(this, label, 17, INK, SANS_MED); t.setPadding(dp(12), 0, 0, 0); c.addView(t);
        c.setOnClickListener(l); return c;
    }

    private int histShown = -1;
    private boolean planBusy; private String planMsg;

    // ───────────────────────── the map ─────────────────────────

    private static final int MAP_BG = 0xffe9e6df;
    private FrameLayout mapRoot, over;   // over: numbers, tools and hints floating on the map
    private Sheet sheet;                 // the controls, stuck to the bottom
    private LinearLayout panel;          // takes the sheet's place while picking or editing
    private org.json.JSONArray draftWalls, draftZones; // what's being edited; nothing is saved until «Guardar»
    private String draftWas; private boolean savingWalls;

    private boolean editing() { return draftWalls != null; }
    private void again() { lastSig = ""; render(); }

    /** Round tools on the right edge: spot, zone, edit, whole house. */
    private View mapTools() {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(10), dp(6), dp(14), dp(10)); col.setClipToPadding(false);
        int[] icons = {R.drawable.i_pin, R.drawable.i_zone, R.drawable.i_edit, R.drawable.i_target};
        String[] names = {"Limpiar un punto", "Limpiar una zona", "Editar paredes y zonas", "Ver toda la casa"};
        View.OnClickListener[] acts = {
            v -> { boolean was = mapView.pick == 1; stopPicking(); if (!was) mapView.pick = 1; again(); },
            v -> { boolean was = mapView.pick == 2; stopPicking(); if (!was) { mapView.pick = 2; mapView.cleanBox(); } again(); },
            v -> startEdit(null),
            v -> mapView.resetView()};
        for (int i = 0; i < 4; i++) {
            if (editing() && i < 3) continue;
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(46), dp(46)); l.bottomMargin = dp(12);
            col.addView(fab(icons[i], i < 2 && mapView.pick == i + 1, names[i], acts[i]), l);
        }
        return col;
    }
    private void stopPicking() { mapView.clearSelection(); mapView.pick = 0; }

    // ── editing: on a copy, sent to the robot in one go ──

    private void startEdit(org.json.JSONObject selected) {
        stopPicking();
        draftWalls = Home.walls(this); draftZones = Home.zones(this); draftWas = draftWalls + "" + draftZones;
        mapView.edit = true; mapView.heat = false; mapView.overlays(draftZones, draftWalls);
        if (selected != null) for (int i = 0; i < draftZones.length(); i++) if (draftZones.optJSONObject(i).optLong("id") == selected.optLong("id")) mapView.select(draftZones.optJSONObject(i));
        again();
    }
    private void endEdit() { draftWalls = null; draftZones = null; mapView.edit = false; stopPicking(); again(); }
    private void cancelEdit() {
        if (savingWalls) return;
        if ((draftWalls + "" + draftZones).equals(draftWas)) { endEdit(); return; }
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
        Home.saveZones(this, draftZones); shortcuts();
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
    private void removeSelected() {
        for (org.json.JSONArray a : new org.json.JSONArray[]{draftWalls, draftZones})
            for (int i = a.length() - 1; i >= 0; i--) if (a.opt(i) == mapView.boxObj) a.remove(i);
        mapView.clearSelection(); again();
    }

    @Override public void onBackPressed() {
        if (tab == 1 && mapView != null) {
            if (editing()) { cancelEdit(); return; }
            if (mapView.pick != 0 || mapView.spot != null || mapView.box != null) { stopPicking(); again(); return; }
            if (sheet.isOpen()) { sheet.close(); return; }
        }
        super.onBackPressed();
    }

    private void fetchPlan() {
        if (planBusy) return; planBusy = true; planMsg = null; lastSig = ""; render();
        io.execute(() -> {
            String msg;
            try {
                Plan p = Plan.download(this);
                // the plan and get_curpos may not share an origin: line them up on the robot if both are known
                double ox = 0, oy = 0;
                // checked on the real robot: the plan uses the same frame as get_curpos (metres from the dock), so no shift
                android.util.Log.i("LumaPlan", "plano " + p.width + "x" + p.height + " cuartos=" + p.boxes.keySet() + " nombres=" + p.names.size()
                    + " base=" + java.util.Arrays.toString(p.dock) + " robot=" + java.util.Arrays.toString(p.robot) + " recorrido=" + java.util.Arrays.toString(trail.robot));
                prefs.edit().putFloat("planOffX", (float) ox).putFloat("planOffY", (float) oy).apply();
                double fx = ox, fy = oy;
                h.post(() -> { if (mapView != null) mapView.plan(p, fx, fy); });
                msg = p.boxes.isEmpty()
                    ? "Plano actualizado. Xiaomi todavía no lo ha dividido en cuartos."
                    : "Plano actualizado: " + p.boxes.size() + (p.boxes.size() == 1 ? " cuarto" : " cuartos") + ". Toca uno para limpiarlo.";
            } catch (Exception e) { msg = e.getMessage() != null ? e.getMessage() : "No pude bajar el plano"; android.util.Log.w("LumaPlan", "fallo: " + msg); }
            String m = msg; h.post(() -> { planBusy = false; planMsg = m; lastSig = ""; render(); });
        });
    }

    private void buildMap() {
        mapView = new MapView(this);
        mapView.set(trail, new MapView.Listener() {
            public void touched() { sheet.close(); }
            public void spot(double x, double y) { again(); }
            public void changed() { again(); }
            public void selected(org.json.JSONObject o) { mapView.select(o); again(); }
        });
        Plan cp = Plan.cached(this);
        if (cp != null) mapView.plan(cp, prefs.getFloat("planOffX", 0), prefs.getFloat("planOffY", 0));
        mapRoot = new FrameLayout(this); mapRoot.setBackgroundColor(MAP_BG);
        mapRoot.addView(mapView, new FrameLayout.LayoutParams(-1, -1));
        over = new FrameLayout(this); mapRoot.addView(over, new FrameLayout.LayoutParams(-1, -1));
        sheet = new Sheet(this, dp(94));
        sheet.idle = this::render; // whatever had to wait while it moved
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM); sl.topMargin = dp(150); // open, it leaves the numbers in sight
        mapRoot.addView(sheet, sl);
        panel = new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL); panel.setElevation(dp(6)); panel.setClickable(true);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); float r = dp(26);
        g.setColor(SURFACE); g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0}); panel.setBackground(g); panel.setPadding(dp(18), dp(18), dp(18), dp(18));
        mapRoot.addView(panel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        // the house is fitted in whatever the bottom panel leaves free (an open sheet just covers it)
        View.OnLayoutChangeListener fit = (v, l, t, rr, b, ol, ot, or, ob) -> {
            float in = panel.getVisibility() == View.VISIBLE ? panel.getHeight() : sheet.peek();
            if (in != mapView.insetBottom) { mapView.insetBottom = in; mapView.invalidate(); }
        };
        sheet.addOnLayoutChangeListener(fit); panel.addOnLayoutChangeListener(fit);
        mapView.insetTop = dp(136); mapView.insetRight = dp(56);
        root.addView(mapRoot, root.indexOfChild(bar), new FrameLayout.LayoutParams(-1, -1));
    }

    private void map() {
        if (mapRoot == null) buildMap();
        org.json.JSONArray stuckRaw = Home.stuckList(this);
        List<double[]> spots = new java.util.ArrayList<>();
        for (int i = 0; i < stuckRaw.length(); i++) spots.add(new double[]{stuckRaw.optJSONObject(i).optDouble("x"), stuckRaw.optJSONObject(i).optDouble("y"), 1});
        List<double[]> hot = Home.hotspots(stuckRaw); spots.addAll(hot);
        mapView.stuck(spots);
        if (editing()) mapView.overlays(draftZones, draftWalls); else mapView.overlays(Home.zones(this), Home.walls(this));
        mapView.state(st == null ? 0 : st.cleaning() ? 1 : st.returning() ? 2 : st.docked() ? 3 : 0);

        // floating on the map
        over.removeAllViews();
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.VERTICAL);
        TextView hn = text(this, editing() ? "Editar mapa" : st == null ? "Conectando…" : Robot.stateText(st), 19, INK, SERIF); hn.setGravity(Gravity.CENTER); head.addView(hn, lp(-1, -2, 0));
        String under = editing() ? "Toca algo para moverlo, estirarlo o borrarlo" : offline ? (wifi == null ? "El teléfono no está en el Wi-Fi de la casa" : "No contesta. Sigo intentando…") : robot != null && robot.viaCloud() ? "Por internet" : null;
        if (under != null) { TextView t = text(this, under, 13, offline && !editing() ? CLAY : MUTED, SANS); t.setGravity(Gravity.CENTER); head.addView(t, lp(-1, -2, 0)); }
        FrameLayout.LayoutParams hdl = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP); hdl.topMargin = dp(8); over.addView(head, hdl);
        if (!editing()) {
            FrameLayout.LayoutParams stl = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP); stl.topMargin = dp(58); stl.leftMargin = dp(14); stl.rightMargin = dp(14);
            over.addView(statStrip(), stl);
        }
        FrameLayout.LayoutParams tll = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END); tll.topMargin = dp(editing() ? 58 : 132);
        over.addView(mapTools(), tll);
        // one note at a time; tap it to dismiss
        String note = null; Runnable off = null;
        if (editing() || mapView.pick != 0) { }
        else if (histShown >= 0) { note = "Estás viendo una limpieza anterior  ✕"; off = () -> { histShown = -1; mapView.showPath(null); }; }
        else if (mapView.heat) { note = "Claro: casi nunca pasa · verde oscuro: pasa siempre  ✕"; off = () -> mapView.heat = false; }
        else if (planBusy) note = "Bajando el plano…";
        else if (planMsg != null) { note = planMsg + "  ✕"; off = () -> planMsg = null; }
        if (note != null) {
            TextView info = text(this, note, 13, INK, SANS); info.setBackground(round(SURFACE, 16)); info.setPadding(dp(14), dp(9), dp(14), dp(9)); info.setElevation(dp(2));
            Runnable fo = off; if (off != null) info.setOnClickListener(v -> { fo.run(); again(); });
            FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START); il.topMargin = dp(140); il.leftMargin = dp(14); il.rightMargin = dp(76);
            over.addView(info, il);
        }
        if (trail.cells.isEmpty() && mapView.plan == null && !editing()) {
            TextView e = text(this, "Todavía no hay mapa.\nPon a limpiar la aspiradora y verás su recorrido, aunque cierres la app.", 14, MUTED, SANS);
            e.setGravity(Gravity.CENTER); FrameLayout.LayoutParams el = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER); el.leftMargin = dp(40); el.rightMargin = dp(76); over.addView(e, el);
        }

        // bottom: the sheet, or a panel for what's being picked or edited
        boolean busyPanel = editing() || mapView.pick != 0 || mapView.spot != null || mapView.box != null;
        panel.setVisibility(busyPanel ? View.VISIBLE : View.GONE); sheet.setVisibility(busyPanel ? View.GONE : View.VISIBLE); bar.setVisibility(busyPanel ? View.GONE : View.VISIBLE);
        panel.removeAllViews();
        if (editing()) editPanel(); else if (busyPanel) pickPanel();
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
        org.json.JSONObject o = mapView.boxObj; boolean zone = mapView.boxKind == MapView.NAMED, wall = mapView.boxKind == MapView.WALL, dock = MapView.blocksDock(o);
        top.addView(text(this, zone ? o.optString("name") : wall ? "Pared virtual" : "Zona prohibida", 17, INK, SANS_MED));
        TextView t = text(this, dock ? "Ojo: tapa la base. No podría salir ni volver." : zone ? "Arrástrala, o estira sus esquinas." : wall ? "Mueve cada punta. No cruzará esta línea." : "No entrará aquí. Estira las esquinas.", 13.5f, dock ? CLAY : MUTED, dock ? SANS_MED : SANS);
        t.setMaxLines(1); t.setEllipsize(android.text.TextUtils.TruncateAt.END); top.addView(t, lp(-1, -2, 2));
        LinearLayout row = new LinearLayout(this);
        TextView del = pill("Borrar", false); del.setTextColor(CLAY); del.setOnClickListener(v -> removeSelected()); row.addView(del, new LinearLayout.LayoutParams(0, dp(48), 1));
        if (zone) { TextView n = pill("Renombrar", false); n.setOnClickListener(v -> editZone(o, null)); LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, dp(48), 1); nl.leftMargin = dp(8); row.addView(n, nl); }
        TextView done = pill("Listo", false); done.setTextColor(SAGE); done.setOnClickListener(v -> { mapView.clearSelection(); again(); });
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, dp(48), 1); dl.leftMargin = dp(8); row.addView(done, dl);
        top.addView(row, lp(-1, -2, 12));
    }
    private void editAdd(LinearLayout top) {
        LinearLayout add = new LinearLayout(this);
        String[] names = {"Añadir pared", "Añadir zona prohibida", "Añadir zona con nombre"}; int[] icons = {R.drawable.i_wall, R.drawable.i_block, R.drawable.i_zone}, kinds = {MapView.WALL, MapView.NOGO, MapView.NAMED};
        for (int i = 0; i < 3; i++) {
            final int k = kinds[i];
            LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout circ = new FrameLayout(this); circ.setBackground(round(i < 2 ? CLAY_SOFT : SAGE_SOFT, 26));
            circ.addView(ic(icons[i], i < 2 ? CLAY : SAGE, 24), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
            c.addView(circ, new LinearLayout.LayoutParams(dp(52), dp(52)));
            TextView t = text(this, names[i], 12.5f, INK, SANS_MED); t.setGravity(Gravity.CENTER); t.setPadding(dp(6), 0, dp(6), 0); c.addView(t, lp(-1, -2, 6));
            c.setOnClickListener(v -> addItem(k)); add.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        }
        top.addView(add);
    }

    /** Cleaning one place: a spot, a room, a zone drawn now or a saved one. */
    private void pickPanel() {
        String name; String hint; Runnable go = null; String goText = "Limpiar aquí";
        org.json.JSONObject saved = mapView.boxObj; int room = -1;
        if (saved != null) {
            name = saved.optString("name"); hint = mapView.sizeText() + (saved.optInt("times", 1) > 1 ? " · dos pasadas" : ""); goText = "Limpiar " + name;
            go = () -> { job = "zone"; send("limpiar " + name(saved), r -> Home.cleanZone(r, saved)); };
        } else if (mapView.box != null) {
            name = "Limpiar una zona"; hint = "Arrastra el cuadro y estira sus esquinas."; goText = "Limpiar esta zona";
            double[] z = mapView.box.clone(); int n = zoneTimes;
            go = () -> { job = "zone"; send("limpiar la zona", r -> { Home.beforeStart(this, r); r.zone(z[0], z[1], z[2], z[3], n); }); };
        } else if (mapView.spot != null) {
            double[] q = mapView.spot.clone(); room = mapView.roomAt(q[0], q[1]);
            if (mapView.pick == 1 || room < 0) {
                name = "Limpiar un punto"; hint = "Un cuadro de 1,5 m. Toca otro sitio para cambiarlo."; room = -1;
                go = () -> { job = "spot"; send("limpiar el punto", r -> { Home.beforeStart(this, r); r.spot(q[0], q[1]); }); };
            } else {
                name = mapView.plan.name(room); hint = "Limpia el cuarto entero."; goText = "Limpiar " + name;
                int id = room, edge = st == null ? 0 : st.edge; String rn = name;
                go = () -> { job = null; send("limpiar " + rn, r -> { Home.beforeStart(this, r); r.startRooms(edge, new int[]{id}); }); };
            }
        } else { name = "Limpiar un punto"; hint = "Toca en el mapa el sitio que quieres limpiar."; }

        panel.addView(text(this, name, 17, INK, SANS_MED)); panel.addView(text(this, hint, 13.5f, MUTED, SANS), lp(-1, -2, 2));
        if (mapView.boxKind == MapView.CLEAN) panel.addView(segmented(this, new String[]{"Una pasada", "Dos pasadas"}, zoneTimes - 1, i -> { zoneTimes = i + 1; again(); }), lp(-1, -2, 12));
        LinearLayout more = new LinearLayout(this);
        if (saved != null) {
            TextView a = pill("Mover o estirar", false); a.setOnClickListener(v -> startEdit(saved)); more.addView(a, new LinearLayout.LayoutParams(0, dp(46), 1));
            TextView b = pill("Nombre y opciones", false); b.setOnClickListener(v -> editZone(saved, null)); LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, dp(46), 1); bl.leftMargin = dp(10); more.addView(b, bl);
        } else if (mapView.boxKind == MapView.CLEAN) {
            TextView a = pill("Guardar con nombre", false); a.setOnClickListener(v -> editZone(null, mapView.box.clone())); more.addView(a, new LinearLayout.LayoutParams(0, dp(46), 1));
        } else if (room >= 0) {
            int id = room; TextView a = pill("Cambiar nombre", false); a.setOnClickListener(v -> renameRoom(id)); more.addView(a, new LinearLayout.LayoutParams(0, dp(46), 1));
        }
        if (more.getChildCount() > 0) panel.addView(more, lp(-1, -2, 12));
        LinearLayout row = new LinearLayout(this);
        TextView no = pill("Cancelar", false); no.setOnClickListener(v -> { stopPicking(); again(); }); row.addView(no, new LinearLayout.LayoutParams(0, dp(52), 2));
        if (go != null) {
            Runnable fg = go; TextView ok = pill(goText, true); ok.setMaxLines(1); ok.setEllipsize(android.text.TextUtils.TruncateAt.END); ok.setPadding(dp(12), 0, dp(12), 0);
            ok.setOnClickListener(v -> { if (st == null) return; st.state = 3; stopPicking(); Watch.start(this); fg.run(); }); // stay on the map to watch it go
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(0, dp(52), 3); gl.leftMargin = dp(10); row.addView(ok, gl);
        }
        panel.addView(row, lp(-1, -2, 14));
    }
    private static String name(org.json.JSONObject z) { return z.optString("name"); }

    private void renameRoom(int id) {
        EditText e = new EditText(this); e.setSingleLine(true); e.setText(mapView.plan.name(id)); e.selectAll();
        FrameLayout f = new FrameLayout(this); f.setPadding(dp(22), dp(10), dp(22), 0); f.addView(e);
        new android.app.AlertDialog.Builder(this).setTitle("Nombre del cuarto").setView(f)
            .setPositiveButton("Guardar", (d, w) -> { String n = e.getText().toString().trim(); if (!n.isEmpty()) Plan.rename(this, mapView.plan, id, n); again(); })
            .setNegativeButton("Cancelar", null).show();
    }

    private View menuRow(int icon, String t, String s, Runnable act) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.setPadding(0, dp(10), 0, dp(10));
        FrameLayout circ = new FrameLayout(this); circ.setBackground(round(SAGE_SOFT, 20)); circ.addView(ic(icon, SAGE, 20), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        l.addView(circ, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(14), 0, 0, 0);
        c.addView(text(this, t, 15.5f, INK, SANS_MED)); c.addView(text(this, s, 13, MUTED, SANS)); l.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(text(this, "›", 22, MUTED, SANS)); l.setOnClickListener(v -> act.run()); return l;
    }

    /** Always in sight: state and start. Pulled up: how it cleans, and everything about the map. */
    private void fillSheet(List<double[]> hot) {
        sheet.head.removeAllViews(); sheet.head.addView(actionCards());
        LinearLayout b = sheet.body; b.removeAllViews();
        if (st != null) b.addView(modesCard(), lp(-1, -2, 2));

        org.json.JSONArray zs = Home.zones(this); int nw = Home.walls(this).length();
        LinearLayout m = card(this); b.addView(m, lp(-1, -2, 14));
        m.addView(eyebrow(this, "Mapa"));
        m.addView(menuRow(R.drawable.i_edit, "Paredes y zonas", nw + (nw == 1 ? " límite" : " límites") + " · " + zs.length() + (zs.length() == 1 ? " zona con nombre" : " zonas con nombre"), () -> { sheet.close(); startEdit(null); }), lp(-1, -2, 6));
        m.addView(menuRow(R.drawable.i_fire, mapView.heat ? "Ocultar el mapa de calor" : "Por dónde pasa más", "Descubre los rincones que se le olvidan", () -> { mapView.heat = !mapView.heat; sheet.close(); again(); }));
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
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE d MMM · HH:mm", new java.util.Locale("es"));
            for (int i = hist.length() - 1; i >= Math.max(0, hist.length() - 12); i--) {
                org.json.JSONObject r = hist.optJSONObject(i); final int idx = i;
                LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(10), 0, dp(10));
                row.addView(text(this, f.format(new java.util.Date(r.optLong("t"))), 14, i == histShown ? SAGE : INK, SANS), new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(text(this, r.optInt("area") + " m² · " + r.optInt("min") + " min", 14, MUTED, SANS));
                row.setOnClickListener(v -> {
                    List<double[]> pts = new java.util.ArrayList<>(); org.json.JSONArray p = r.optJSONArray("path");
                    for (int k = 0; p != null && k + 1 < p.length(); k += 2) pts.add(new double[]{p.optInt(k) / 100.0, p.optInt(k + 1) / 100.0, 0});
                    histShown = idx; mapView.showPath(pts); sheet.close(); again();
                });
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
            try { Home.sendWalls(this, robot, w); h.post(() -> { lastSig = ""; render(); }); }
            catch (Exception e) { h.post(() -> { Toast.makeText(this, "La aspiradora no aceptó los límites", Toast.LENGTH_SHORT).show(); lastSig = ""; render(); }); }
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
            opts.addView(segmented(this, new String[]{"Igual", "Aspirar", "Asp.+trap.", "Trapear"}, mop[0] + 1, i -> { mop[0] = i - 1; paint[0].run(); }), lp(-1, -2, 6));
            opts.addView(eyebrow(this, "Potencia"), lp(-1, -2, 14));
            opts.addView(segmented(this, new String[]{"Igual", "Silencio", "Normal", "Media", "Turbo"}, suc[0] + 1, i -> { suc[0] = i - 1; paint[0].run(); }), lp(-1, -2, 6));
            opts.addView(eyebrow(this, "Pasadas"), lp(-1, -2, 14));
            opts.addView(segmented(this, new String[]{"Una", "Dos"}, times[0] - 1, i -> { times[0] = i + 1; paint[0].run(); }), lp(-1, -2, 6));
            opts.addView(row("Botón «Después de comer»", "Un botón grande en Hoy y en el icono para esta zona", meal[0], () -> { meal[0] = !meal[0]; paint[0].run(); }), lp(-1, -2, 10));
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
            for (int i = 0; i < order.size() && l.size() < 2; i++) {
                org.json.JSONObject o = order.get(i);
                l.add(new android.content.pm.ShortcutInfo.Builder(this, "zona" + o.optLong("id")).setShortLabel(o.optBoolean("meal") ? "Después de comer" : o.optString("name"))
                    .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_robot))
                    .setIntent(new android.content.Intent(this, Act.class).setAction("zone").putExtra("zone", o.optLong("id"))).build());
            }
            sm.setDynamicShortcuts(l);
        } catch (Exception ignored) { }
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
        page.addView(boxes(), lp(-1, -2, 14));
        page.addView(habits(), lp(-1, -2, 14));
        page.addView(stats(), lp(-1, -2, 14));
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

        page.addView(schedules(), lp(-1, -2, 14));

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
        s.addView(text(this, "Wi-Fi: IP " + prefs.getString("ip", "?") + (offline ? "  ·  sin respuesta" : robot != null && robot.viaCloud() ? "  ·  no contesta, uso internet" : "  ·  conectada"), 14, INK, SANS), lp(-1, -2, 8));
        Cloud cl = Cloud.of(this);
        s.addView(divider());
        s.addView(text(this, "Desde cualquier lugar", 16, INK, SANS_MED), lp(-1, -2, 4));
        s.addView(text(this, cl.ready() ? "Con tu cuenta de Xiaomi (" + cl.who() + "). Si el Wi-Fi no llega, las órdenes van por internet."
            : "Entra con tu cuenta de Xiaomi para manejarla desde la calle y para el aviso al salir de casa.", 13.5f, MUTED, SANS), lp(-1, -2, 2));
        if (cl.ready()) {
            s.addView(row("Preguntar al llegar a casa", "Si sigue limpiando cuando vuelves, te ofrece mandarla a la base", prefs.getBoolean("askOnArrive", true),
                () -> { prefs.edit().putBoolean("askOnArrive", !prefs.getBoolean("askOnArrive", true)).apply(); lastSig = ""; render(); }), lp(-1, -2, 6));
            s.addView(row("Preguntar al salir de casa", "Al irte, te ofrece ponerla a limpiar (se revisa cada 15 min)", prefs.getBoolean("askOnLeave", true),
                () -> { prefs.edit().putBoolean("askOnLeave", !prefs.getBoolean("askOnLeave", true)).apply(); lastSig = ""; render(); }), lp(-1, -2, 6));
            TextView out = text(this, "Cerrar sesión de Xiaomi", 13.5f, CLAY, SANS_MED); out.setPadding(0, dp(10), 0, dp(4));
            out.setOnClickListener(v -> { cl.logout(); lastSig = ""; render(); });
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

    private View boxes() {
        LinearLayout c = card(this);
        c.addView(eyebrow(this, "Depósito y tanque"));
        int bin = prefs.getInt("binArea", 0), tank = prefs.getInt("tankMin", 0);
        int bp = Math.min(100, bin * 100 / Home.BIN_M2), tp = Math.min(100, tank * 100 / Home.TANK_MIN);
        LinearLayout r1 = new LinearLayout(this); r1.setGravity(Gravity.CENTER_VERTICAL);
        r1.addView(text(this, "Depósito de polvo", 15, INK, SANS_MED), new LinearLayout.LayoutParams(0, -2, 1));
        r1.addView(text(this, "~" + bp + " % · " + bin + " m²", 14, bp >= 90 ? CLAY : MUTED, SANS));
        c.addView(r1, lp(-1, -2, 10)); c.addView(bar(100 - bp), lp(-1, dp(8), 8));
        LinearLayout r2 = new LinearLayout(this); r2.setGravity(Gravity.CENTER_VERTICAL);
        r2.addView(text(this, "Agua usada", 15, INK, SANS_MED), new LinearLayout.LayoutParams(0, -2, 1));
        r2.addView(text(this, "~" + tp + " % · " + tank + " min", 14, tp >= 90 ? CLAY : MUTED, SANS));
        c.addView(r2, lp(-1, -2, 14)); c.addView(bar(100 - tp), lp(-1, dp(8), 8));
        LinearLayout br = new LinearLayout(this);
        TextView e1 = pill("Lo vacié", false); e1.setOnClickListener(v -> { prefs.edit().putInt("binArea", 0).putBoolean("binTold", false).apply(); lastSig = ""; render(); });
        br.addView(e1, new LinearLayout.LayoutParams(0, dp(46), 1));
        TextView e2 = pill("Lo llené", false); e2.setOnClickListener(v -> { prefs.edit().putInt("tankMin", 0).putBoolean("tankTold", false).apply(); lastSig = ""; render(); });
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
        c.addView(segmented(this, new String[]{"No", "10 %", "15 %", "20 %", "25 %"}, sel, i -> { prefs.edit().putInt("lowLimit", opts[i]).apply(); lastSig = ""; render(); }), lp(-1, -2, 10));
        if (lim > 0) c.addView(row("Seguir cuando cargue", "Al llegar al 80 % retoma la limpieza", prefs.getBoolean("resumeAfter", true),
            () -> { prefs.edit().putBoolean("resumeAfter", !prefs.getBoolean("resumeAfter", true)).apply(); lastSig = ""; render(); }), lp(-1, -2, 6));
        c.addView(divider());
        c.addView(eyebrow(this, "Quieta fuera de la base"), lp(-1, -2, 6));
        int still = prefs.getInt("idleLimit", Home.IDLE_MIN);
        int[] mins = {0, 5, 10, 20, 30}; int at = 2; for (int i = 0; i < mins.length; i++) if (mins[i] == still) at = i;
        c.addView(text(this, "Si se queda parada o en pausa este tiempo, vuelve sola a cargar y te avisa.", 13.5f, MUTED, SANS), lp(-1, -2, 4));
        c.addView(segmented(this, new String[]{"No", "5 min", "10 min", "20 min", "30 min"}, at, i -> { prefs.edit().putInt("idleLimit", mins[i]).apply(); lastSig = ""; render(); }), lp(-1, -2, 10));
        c.addView(divider());
        boolean night = prefs.getBoolean("night", false);
        c.addView(row("Modo noche", "Al empezar de noche: potencia Silencio y voz baja", night,
            () -> { prefs.edit().putBoolean("night", !prefs.getBoolean("night", false)).apply(); lastSig = ""; render(); }), lp(-1, -2, 6));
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
        l.addView(text(this, String.format(java.util.Locale.US, "%02d:00", prefs.getInt(key, def)), 20, INK, SERIF));
        l.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> { prefs.edit().putInt(key, hh).apply(); lastSig = ""; render(); }, prefs.getInt(key, def), 0, true).show());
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
        String perWeek = String.format(java.util.Locale.US, "%.1f", hist.length() / weeks).replace('.', ',');
        c.addView(text(this, "Unas " + perWeek + " limpiezas por semana. Limpia más " + dn[best] + ".", 14, MUTED, SANS), lp(-1, -2, 10));
        return c;
    }
    private View statCell(String big, String small) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        l.addView(text(this, big, 24, INK, SERIF)); l.addView(text(this, small, 12.5f, MUTED, SANS)); return l;
    }

    private View schedules() {
        LinearLayout c = card(this);
        c.addView(eyebrow(this, "Programaciones"));
        c.addView(text(this, "Las lanza el teléfono, así que solo funcionan si estás en el Wi-Fi de la casa a esa hora.", 13.5f, MUTED, SANS), lp(-1, -2, 6));
        org.json.JSONArray a = Sched.all(this);
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.optJSONObject(i); final int idx = i;
            org.json.JSONObject z = o.optLong("zone") == 0 ? null : Home.zone(this, o.optLong("zone"));
            String what = o.optLong("zone") == 0 ? "Toda la casa" : z == null ? "Zona borrada" : z.optString("name");
            View r = row(String.format(java.util.Locale.US, "%02d:%02d  ·  %s", o.optInt("h"), o.optInt("m"), what), Sched.label(o) + "  ·  mantén pulsado para cambiar", o.optBoolean("on", true), () -> {
                try { org.json.JSONArray all = Sched.all(this); all.getJSONObject(idx).put("on", !all.getJSONObject(idx).optBoolean("on", true)); Sched.save(this, all); lastSig = ""; render(); } catch (Exception ignored) { }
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
        long[] zone = {o == null ? 0 : o.optLong("zone")};
        int[] suc = {o == null ? -1 : o.optInt("suction", -1)};
        org.json.JSONArray zs = Home.zones(this);
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(22), dp(10), dp(22), 0);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            f.removeAllViews();
            TextView time = text(this, String.format(java.util.Locale.US, "%02d:%02d", hm[0], hm[1]), 34, INK, SERIF); time.setGravity(Gravity.CENTER);
            time.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> { hm[0] = hh; hm[1] = mm; paint[0].run(); }, hm[0], hm[1], true).show());
            f.addView(time);
            LinearLayout dr = new LinearLayout(this);
            for (int i = 0; i < 7; i++) {
                final int bit = 1 << i; boolean on = (days[0] & bit) != 0;
                TextView d = text(this, Sched.DAYS[i], 14, on ? SURFACE : INK, SANS_MED); d.setGravity(Gravity.CENTER);
                d.setBackground(on ? round(SAGE, 18) : outline(SURFACE, LINE, 18));
                d.setOnClickListener(v -> { days[0] ^= bit; paint[0].run(); });
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(38), 1); l.setMargins(dp(2), 0, dp(2), 0); dr.addView(d, l);
            }
            f.addView(dr, lp(-1, -2, 12));
            String[] zn = new String[zs.length() + 1]; zn[0] = "Toda la casa"; int sel = 0;
            for (int i = 0; i < zs.length(); i++) { zn[i + 1] = zs.optJSONObject(i).optString("name"); if (zs.optJSONObject(i).optLong("id") == zone[0]) sel = i + 1; }
            f.addView(eyebrow(this, "Qué limpia"), lp(-1, -2, 14));
            f.addView(segmented(this, zn, sel, i -> { zone[0] = i == 0 ? 0 : zs.optJSONObject(i - 1).optLong("id"); paint[0].run(); }), lp(-1, -2, 6));
            if (zone[0] == 0) {
                f.addView(eyebrow(this, "Potencia"), lp(-1, -2, 14));
                f.addView(segmented(this, new String[]{"Igual", "Silencio", "Normal", "Media", "Turbo"}, suc[0] + 1, i -> { suc[0] = i - 1; paint[0].run(); }), lp(-1, -2, 6));
            }
        };
        paint[0].run();
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this).setTitle(o == null ? "Nueva programación" : "Programación").setView(f)
            .setPositiveButton("Guardar", (d, w) -> {
                try {
                    org.json.JSONObject n = new org.json.JSONObject().put("id", o == null ? System.currentTimeMillis() : o.optLong("id")).put("days", days[0])
                        .put("h", hm[0]).put("m", hm[1]).put("zone", zone[0]).put("suction", suc[0]).put("on", true);
                    if (idx >= 0) all.put(idx, n); else all.put(n);
                    Sched.save(this, all); lastSig = ""; render();
                    android.app.AlarmManager am = getSystemService(android.app.AlarmManager.class);
                    if (android.os.Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms())
                        Toast.makeText(this, "Puede empezar unos minutos tarde: Android no dio permiso de alarmas exactas", Toast.LENGTH_LONG).show();
                } catch (Exception ignored) { }
            }).setNegativeButton("Cancelar", null);
        if (o != null) b.setNeutralButton("Borrar", (d, w) -> { all.remove(idx); Sched.save(this, all); lastSig = ""; render(); });
        b.show();
    }

    @Override protected void onActivityResult(int rq, int res, android.content.Intent data) {
        super.onActivityResult(rq, res, data);
        if (rq == 50) { if (res == RESULT_OK) { start(); h.removeCallbacks(poll); h.post(poll); } else { lastSig = ""; render(); } return; }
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

    private View iconRound(int res, String label) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER);
        l.setBackground(outline(SURFACE, LINE, 31));
        l.addView(ic(res, INK, 22)); TextView t = text(this, label, 11.5f, INK, SANS_MED); t.setGravity(Gravity.CENTER); l.addView(t);
        l.setContentDescription(label); return l;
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
