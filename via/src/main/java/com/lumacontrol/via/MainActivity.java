package com.lumacontrol.via;

import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    static final int BG = 0xff0f1720, CARD = 0xff18232f, FG = 0xffeef3f7, MUTED = 0xff8fa1b3, ACC = 0xffffc857, RED = 0xffff6b6b;
    private LinearLayout col;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean wasRunning;
    private final Runnable tick = new Runnable() { @Override public void run() {
        if (DriveService.running != wasRunning) build(); else if (DriveService.running) updateDash();
        h.postDelayed(this, 1000); } };
    private TextView dKmh, dLimit, dPlace, dKind, dDist, dKm, dCams, dOver, dState; private RingView ring; private BarView dBar;
    private LinearLayout group;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Welcome.fresh(this)) { startActivity(new Intent(this, WelcomeActivity.class)); finish(); return; }
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(18), dp(28), dp(18), dp(40));
        sv.addView(col); setContentView(sv);
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (Build.VERSION.SDK_INT >= 29 && checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.ACTIVITY_RECOGNITION);
        if (!need.isEmpty() && !getIntent().getBooleanExtra("welcomed", false)) requestPermissions(need.toArray(new String[0]), 1);
        MotionReceiver.register(this); DriveService.voiceOnce(this);
        h.postDelayed(() -> { if (!DriveService.running) Update.auto(this); }, 1500); // never over the driving screen
        if (Cams.prefs(this).getLong("updated", 0) == 0) new Thread(() -> { Cams.update(this); runOnUiThread(this::build); }).start();
    }
    @Override protected void onResume() { super.onResume(); build(); h.postDelayed(tick, 1000); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { MotionReceiver.register(this); build(); }
    @Override protected void onDestroy() { if (tts != null) tts.shutdown(); super.onDestroy(); }
    private android.speech.tts.TextToSpeech tts;
    private void withTts(Runnable r) {
        if (tts != null) { r.run(); return; }
        tts = new android.speech.tts.TextToSpeech(this, st -> runOnUiThread(r));
    }
    private void preview() {
        withTts(() -> { DriveService.applyVoice(tts, this); tts.speak("En un kilómetro, radar de velocidad a la altura de Aguacatala. Pasa a menos de 60.", android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "p"); });
    }
    private void pickVoice() {
        withTts(() -> {
            List<android.speech.tts.Voice> vs = DriveService.spanish(tts);
            if (vs.isEmpty()) { Toast.makeText(this, "Instala voces en español en Ajustes › Texto a voz", Toast.LENGTH_LONG).show(); return; }
            String[] names = new String[vs.size()];
            for (int i = 0; i < vs.size(); i++) { android.speech.tts.Voice v = vs.get(i); names[i] = v.getLocale().getDisplayCountry(new Locale("es")) + " · " + v.getName().replaceAll("^[a-z]{2}-[a-z]{2}-x-", "").replace("-local", ""); }
            new AlertDialog.Builder(this).setTitle("Voz (toca para escucharla)")
                .setItems(names, (d, w) -> { p().edit().putString(L.en ? "voice_name_en" : "voice_name", vs.get(w).getName()).apply(); preview(); build(); })
                .setNegativeButton("Cerrar", null).show();
        });
    }

    private SharedPreferences p() { return Cams.prefs(this); }

    private void build() {
        col.removeAllViews();
        boolean ready = Cams.loaded(); List<Cams.Cam> cams = ready ? Cams.all(this) : new ArrayList<>();
        if (!ready && !loading) { loading = true; new Thread(() -> { Cams.all(this); runOnUiThread(() -> { loading = false; if (!isDestroyed()) build(); }); }).start(); }
        int act = 0; for (Cams.Cam k : cams) if (k.active) act++;
        group = null; wasRunning = DriveService.running;
        if (DriveService.running) dashboard();
        TextView big = text(DriveService.running ? "Ajustes" : "Luma Vía", 34, FG, true);
        col.addView(big, lp(-1, -2, DriveService.running ? 28 : 90));
        long up = p().getLong("updated", 0);
        col.addView(text(!ready ? "Cargando las cámaras…\n " : act + " cámaras activas · " + (cams.size() - act) + " inactivas" + (up > 0 ? "\nMedellín (SIMM) y área metropolitana (ANSV) · actualizada el " + new SimpleDateFormat("d MMM", new Locale("es")).format(new Date(up)) : "\nMedellín, Bello, Itagüí, Envigado, Sabaneta, Caldas, Oriente…"), 14, MUTED, false));

        boolean on = DriveService.running;
        TextView go = text("Empezar a manejar", 18, BG, true);
        go.setGravity(Gravity.CENTER); go.setPadding(0, dp(18), 0, dp(18)); go.setBackground(round(ACC, 99));
        if (on) go.setVisibility(View.GONE);
        go.setOnClickListener(v -> {
            if (DriveService.running) DriveService.stop(this);
            else if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
            else DriveService.start(this);
            h.postDelayed(this::build, 400);
        });
        col.addView(go, lp(-1, -2, 18));
        if (false) col.addView(text("Abre Google Maps normal: Luma Vía te habla por encima. Desde la notificación puedes marcar «➕ Cámara aquí».", 13, MUTED, false), lp(-1, -2, 8));
        Trips.show(this, col);

        if (Build.VERSION.SDK_INT >= 29 && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED && !p().getStringSet("cars", Collections.emptySet()).isEmpty())
            col.addView(warn("Para arrancar solo con el Bluetooth del carro, permite la ubicación «Todo el tiempo».", () ->
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))), lp(-1, -2, 12));

        section("Avisos", "🔔", 0xffd85a30);
        toggle("Voz", "Te dice dónde está la cámara y el límite", "voice", true);
        toggle("Pitido", "Un sonido corto antes de cada aviso", "beep", true);
        toggle("Vibrar", null, "vibrate", false);
        toggle("Imagen del punto en la notificación", "Foto de la cámara o un mapa con su ubicación y sentido", "picture", true);
        toggle("Incluir cámaras inactivas", "La Alcaldía las marca inactivas, pero pueden volver a prenderse", "inactive", false);
        choice("Avisar en ciudad a", "cityM", 300, new int[]{200, 300, 500}, new String[]{"200 m", "300 m", "500 m"});
        choice("Avisar en carretera a (y otra vez a 500 m)", "roadM", 2000, new int[]{1000, 2000, 3000}, new String[]{"1 km", "2 km", "3 km"});
        choice("Límite en ciudad si la cámara no tiene uno", "limit", 50, new int[]{30, 50, 60, 80}, new String[]{"30", "50", "60", "80"});
        toggle("Saludo al empezar", null, "hello", true);
        toggle("Resumen al llegar", "Te dice los km, cámaras y excesos del viaje", "summary", true);
        toggle("Burbuja encima de Maps", "Un circulito con tu velocidad y el límite; arrástralo donde quieras", "bubble", true);
        if (p().getBoolean("bubble", true) && !Settings.canDrawOverlays(this)) target().addView(warn("Para la burbuja, permite «Mostrar sobre otras apps».", () ->
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())))));
        section("Voz", "🔊", 0xff378add);
        String vn = p().getString(L.en ? "voice_name_en" : "voice_name", null);
        TextView voice = row("Voz: " + (vn == null ? "femenina suave (automática)" : vn.replaceAll("^[a-z]{2}-[a-z]{2}-x-", "").replace("-local", "")), "Toca para elegir otra y escucharla");
        voice.setOnClickListener(v -> pickVoice());
        choiceF("Ritmo de la voz", "rate", 0.9f, new float[]{0.8f, 0.9f, 1.0f}, new String[]{"Calmado", "Suave", "Normal"});

        section("Se activa sola", "🚗", 0xff1d9e75);
        toggle("Al navegar con Maps, Zaxor o Waze", "Empieza cuando arrancas una ruta y termina al acabarla", "autoNav", true);
        if (!notifAccess()) target().addView(warn("Falta permitir a Luma Vía ver las notificaciones, para saber cuándo navegas.", () ->
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))), lp(-1, -2, 8));
        toggle("Al detectar que vas en carro", "Aunque no navegues ni tengas el Bluetooth del carro", "autoMotion", true);

        section("Mi carro", "🎧", 0xff7f77dd);
        Set<String> cars = p().getStringSet("cars", Collections.emptySet());
        TextView car = row(cars.isEmpty() ? "Arrancar solo al conectar el Bluetooth del carro" : "Se activa con: " + carNames(cars), "Toca para elegir");
        car.setOnClickListener(v -> pickCar());

        section("Lista oficial", "🔄", 0xff888780);
        TextView upd = row("Actualizar listas oficiales", "Alcaldía de Medellín y Agencia Nacional de Seguridad Vial (todo el país)");
        upd.setOnClickListener(v -> { Toast.makeText(this, "Actualizando…", Toast.LENGTH_SHORT).show(); new Thread(() -> { int n = Cams.update(this); runOnUiThread(() -> { Toast.makeText(this, n > 0 ? n + " cámaras en las listas oficiales" : "No se pudo actualizar", Toast.LENGTH_SHORT).show(); build(); }); }).start(); });

        section("Luma Vía", "❔", 0xff888780);
        row("Copia de seguridad y ayuda", "Guarda tus viajes, invita a alguien y mira qué pasa con tus datos").setOnClickListener(v -> startActivity(new Intent(this, HelpActivity.class)));

        Set<String> muted = p().getStringSet("mute", Collections.emptySet());
        if (!muted.isEmpty()) {
            section("Silenciadas", "🔕", 0xff5f5e5a);
            String[] dirs = {"norte", "nororiente", "oriente", "suroriente", "sur", "suroccidente", "occidente", "noroccidente"};
            for (String m : new TreeSet<>(muted)) {
                int bar = m.lastIndexOf('|'); String id = m.substring(0, bar); int sec = Integer.parseInt(m.substring(bar + 1));
                String nm = id; for (Cams.Cam k : cams) if (k.id.equals(id)) nm = k.place == null || k.place.isEmpty() ? k.name : k.place;
                TextView r = row(nm, "Yendo hacia el " + dirs[sec] + " · toca para volver a avisar");
                r.setOnClickListener(v -> {
                    Set<String> s2 = new HashSet<>(p().getStringSet("mute", Collections.emptySet())); s2.remove(m);
                    p().edit().putStringSet("mute", s2).remove("false_" + m).apply(); build();
                });
            }
        }
        Location here = DriveService.last;
        if (here == null) try { here = getSystemService(LocationManager.class).getLastKnownLocation(LocationManager.GPS_PROVIDER); } catch (SecurityException ignored) {}
        if (here == null) try { here = getSystemService(LocationManager.class).getLastKnownLocation(LocationManager.NETWORK_PROVIDER); } catch (SecurityException ignored) {}
        final Location me = here;
        if (!ready) return;
        List<Cams.Cam> sorted = byDistance(cams, me);
        section(me != null ? "Cámaras más cercanas" : "Cámaras", "📍", 0xffd4537e);
        group = null;
        for (Cams.Cam k : sorted.subList(0, Math.min(NEAR, sorted.size()))) col.addView(camView(k, me, this::build), lp(-1, -2, 8));
        if (sorted.size() > NEAR) {
            TextView all = text("Ver las " + sorted.size() + " cámaras", 16, ACC, true); all.setGravity(Gravity.CENTER); all.setPadding(0, dp(16), 0, dp(16)); all.setBackground(round(CARD, 99));
            all.setOnClickListener(v -> allCams(me)); col.addView(all, lp(-1, -2, 14));
        }
    }
    /** Rows on the main screen; the whole list has its own screen, which only draws what is on sight. */
    private static final int NEAR = 20;
    private boolean loading;
    private static List<Cams.Cam> byDistance(List<Cams.Cam> cams, Location me) {
        List<Cams.Cam> l = new ArrayList<>(cams); if (me == null) return l;
        Map<Cams.Cam, Float> d = new IdentityHashMap<>(); for (Cams.Cam k : l) d.put(k, dist(me, k));
        l.sort(Comparator.comparing(d::get)); return l;
    }
    private static boolean matches(Cams.Cam k, String w) {
        for (String x : new String[]{k.name, k.place, k.address, k.town, k.address == null ? null : Cams.speak(k.address)}) if (x != null && Cams.norm(x).contains(w)) return true;
        return false;
    }
    /** Every camera, nearest first, with a search box. */
    private void allCams(Location me) {
        Dialog dg = new Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG); root.setPadding(dp(18), dp(18), dp(18), 0);
        LinearLayout hd = new LinearLayout(this); hd.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("←", 24, FG, true); back.setGravity(Gravity.CENTER); back.setBackground(round(CARD, 99)); back.setContentDescription("Volver"); back.setOnClickListener(v -> dg.dismiss());
        hd.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView t = text("Cámaras", 24, FG, true); t.setPadding(dp(14), 0, 0, 0); hd.addView(t); root.addView(hd);
        EditText q = new EditText(this); q.setHint("Busca un lugar o una calle"); q.setHintTextColor(MUTED); q.setTextColor(FG); q.setTextSize(16); q.setSingleLine(true);
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); q.setBackground(round(CARD, 99)); q.setPadding(dp(18), dp(13), dp(18), dp(13)); root.addView(q, lp(-1, -2, 14));
        TextView none = text("No hay cámaras con ese nombre", 15, MUTED, false); none.setGravity(Gravity.CENTER); none.setPadding(0, dp(40), 0, 0); none.setVisibility(View.GONE); root.addView(none);
        ListView lv = new ListView(this); lv.setDivider(null); lv.setSelector(android.R.color.transparent); lv.setVerticalScrollBarEnabled(false); lv.setClipToPadding(false); lv.setPadding(0, 0, 0, dp(30));
        root.addView(lv, lp(-1, 0, 6)); ((LinearLayout.LayoutParams) lv.getLayoutParams()).weight = 1;
        List<Cams.Cam> shown = new ArrayList<>();
        BaseAdapter[] ad = new BaseAdapter[1];
        Runnable fill = () -> {
            String w = Cams.norm(q.getText().toString()); shown.clear();
            for (Cams.Cam k : byDistance(Cams.all(this), me)) if (w.isEmpty() || matches(k, w)) shown.add(k);
            none.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE); ad[0].notifyDataSetChanged();
        };
        ad[0] = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup pa) {
                FrameLayout f = old instanceof FrameLayout ? (FrameLayout) old : new FrameLayout(MainActivity.this);
                f.removeAllViews(); f.setPadding(0, dp(8), 0, 0); f.addView(camView(shown.get(i), me, fill)); return f;
            }
        };
        lv.setAdapter(ad[0]); fill.run();
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) { fill.run(); lv.setSelection(0); }
        });
        dg.setContentView(root); dg.setOnDismissListener(x -> { if (!isDestroyed()) build(); });
        Window w = dg.getWindow(); w.setLayout(-1, -1); w.setStatusBarColor(BG); w.setNavigationBarColor(BG); w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dg.show();
    }

    private final Set<String> openCams = new HashSet<>();
    private View camView(Cams.Cam k, Location me, Runnable redraw) {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(14), dp(12), dp(14), dp(12));
        r.setBackground(null);
        TextView badge = text(k.kind.equals("radar") ? "km/h" : "📷", 12, k.active ? BG : MUTED, true);
        badge.setGravity(Gravity.CENTER); badge.setBackground(round(k.active ? (k.kind.equals("radar") ? RED : ACC) : 0xff2b3946, 12));
        r.addView(badge, new LinearLayout.LayoutParams(dp(44), dp(32)));
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(dp(12), 0, 0, 0);
        TextView t = text(k.place == null || k.place.isEmpty() ? k.name : k.place, 15, k.active ? FG : MUTED, true); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
        b.addView(t);
        String sub = (k.limit > 0 ? k.limit + " km/h · " : "") + (k.address == null ? "" : k.address) + (k.active ? "" : " · inactiva") + (k.heading >= 0 ? " · " + dirName(k.heading) : "");
        TextView s = text(sub.replaceFirst("^ · ", ""), 12.5f, MUTED, false); s.setSingleLine(true); s.setEllipsize(TextUtils.TruncateAt.END);
        b.addView(s);
        r.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        if (me != null) { float d = dist(me, k); r.addView(text(d >= 1000 ? String.format(Locale.getDefault(), "%.1f km", d / 1000) : Math.round(d) + " m", 13, FG, false)); }
        // Tap = show the picture of the spot (photo or map with its direction) and a button to open it in Maps.
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setBackground(round(CARD, 16));
        r.setBackground(null);
        box.addView(r);
        if (openCams.contains(k.id)) {
            ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setAdjustViewBounds(true);
            iv.setClipToOutline(true); iv.setBackground(round(0xff24313e, 12));
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(-1, dp(170)); il.leftMargin = il.rightMargin = dp(12);
            box.addView(iv, il);
            new Thread(() -> { android.graphics.Bitmap bm = MapShot.get(this, k); runOnUiThread(() -> { if (bm != null) iv.setImageBitmap(bm); else Toast.makeText(this, "Sin internet para cargar la imagen", Toast.LENGTH_SHORT).show(); }); }).start();
            TextView go = text("Ver en Google Maps", 14, ACC, true); go.setPadding(dp(14), dp(12), dp(14), dp(12));
            go.setOnClickListener(v -> {
                Uri u = Uri.parse("geo:" + k.lat + "," + k.lon + "?q=" + k.lat + "," + k.lon + "(" + Uri.encode(k.kindLabel() + " · " + (k.place == null ? "" : k.place)) + ")");
                try { startActivity(new Intent(Intent.ACTION_VIEW, u).setPackage("com.google.android.apps.maps")); } catch (Exception e) { startActivity(new Intent(Intent.ACTION_VIEW, u)); }
            });
            box.addView(go);
        }
        r.setOnClickListener(v -> { if (!openCams.remove(k.id)) openCams.add(k.id); redraw.run(); });
        r.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this).setTitle(k.place).setMessage(k.mine ? "¿Borrar esta cámara que agregaste?" : "¿Quitar esta cámara de tus avisos? (ya no existe, está mal ubicada…)")
                .setPositiveButton("Quitar", (d, w) -> { Cams.remove(this, k); redraw.run(); }).setNegativeButton("Cancelar", null).show();
            return true;
        });
        return box;
    }
    private static float dist(Location me, Cams.Cam k) { float[] r = new float[1]; Location.distanceBetween(me.getLatitude(), me.getLongitude(), k.lat, k.lon, r); return r[0]; }
    private static String dirName(float h) { String[] n = {"hacia el norte", "hacia el oriente", "hacia el sur", "hacia el occidente"}; return n[Math.round(h / 90f) % 4]; }

    private void pickCar() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 2); return; }
        BluetoothAdapter ad = getSystemService(BluetoothManager.class).getAdapter();
        if (ad == null) return;
        List<BluetoothDevice> devs = new ArrayList<>(ad.getBondedDevices());
        String[] names = new String[devs.size()]; boolean[] sel = new boolean[devs.size()];
        Set<String> cars = new HashSet<>(p().getStringSet("cars", Collections.emptySet()));
        for (int i = 0; i < devs.size(); i++) { names[i] = devs.get(i).getName(); sel[i] = cars.contains(devs.get(i).getAddress()); }
        new AlertDialog.Builder(this).setTitle("¿Cuál es tu carro?")
            .setMultiChoiceItems(names, sel, (d, w, c) -> { if (c) cars.add(devs.get(w).getAddress()); else cars.remove(devs.get(w).getAddress()); })
            .setPositiveButton("Listo", (d, w) -> {
                p().edit().putStringSet("cars", cars).apply(); build();
                if (!cars.isEmpty() && Build.VERSION.SDK_INT >= 29 && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 3);
            }).show();
    }
    private String carNames(Set<String> cars) {
        List<String> n = new ArrayList<>();
        try { for (BluetoothDevice d : getSystemService(BluetoothManager.class).getAdapter().getBondedDevices()) if (cars.contains(d.getAddress())) n.add(d.getName()); } catch (SecurityException ignored) {}
        return n.isEmpty() ? cars.size() + " dispositivo(s)" : TextUtils.join(", ", n);
    }

    // ---------- small UI helpers ----------
    /** One UI style: a rounded group card with a coloured icon header; rows inside are split by hairlines. */
    private void section(String s, String icon, int color) {
        group = new LinearLayout(this); group.setOrientation(LinearLayout.VERTICAL); group.setBackground(round(CARD, 24)); group.setPadding(0, dp(6), 0, dp(6));
        LinearLayout hd = new LinearLayout(this); hd.setGravity(Gravity.CENTER_VERTICAL); hd.setPadding(dp(14), dp(8), dp(14), dp(4));
        TextView ic = text(icon, 15, FG, false); ic.setGravity(Gravity.CENTER); ic.setBackground(round(color, 10));
        hd.addView(ic, new LinearLayout.LayoutParams(dp(32), dp(32)));
        TextView t = text(s, 16, FG, true); t.setPadding(dp(12), 0, 0, 0); hd.addView(t);
        group.addView(hd);
        col.addView(group, lp(-1, -2, 14));
    }
    private LinearLayout target() { return group != null ? group : col; }
    private void add(View v) {
        if (group != null) {
            if (group.getChildCount() > 1) { View line = new View(this); line.setBackgroundColor(0xff2a3644); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, 1); l.leftMargin = dp(58); l.rightMargin = dp(14); group.addView(line, l); }
            v.setPadding(dp(58), v.getPaddingTop(), v.getPaddingRight(), v.getPaddingBottom());
            group.addView(v, new LinearLayout.LayoutParams(-1, -2));
        } else col.addView(v, lp(-1, -2, 8));
    }

    // ---------- driving screen (iOS / CarPlay style) ----------
    private void dashboard() {
        LinearLayout d = new LinearLayout(this); d.setOrientation(LinearLayout.VERTICAL); d.setBackground(round(0xff000000, 32)); d.setPadding(dp(16), dp(16), dp(16), dp(16));
        dState = text("", 12, MUTED, false); d.addView(dState);
        FrameLayout rf = new FrameLayout(this);
        ring = new RingView(); rf.addView(ring, new FrameLayout.LayoutParams(dp(210), dp(210), Gravity.CENTER));
        LinearLayout sp = new LinearLayout(this); sp.setOrientation(LinearLayout.VERTICAL); sp.setGravity(Gravity.CENTER);
        dKmh = text("0", 72, FG, true); dKmh.setGravity(Gravity.CENTER); sp.addView(dKmh);
        TextView u = text("km/h", 14, MUTED, false); u.setGravity(Gravity.CENTER); sp.addView(u);
        rf.addView(sp, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        d.addView(rf, lp(-1, dp(220), 8));
        // next camera card
        LinearLayout nc = new LinearLayout(this); nc.setGravity(Gravity.CENTER_VERTICAL); nc.setBackground(round(0xff1c1c1e, 24)); nc.setPadding(dp(14), dp(14), dp(14), dp(14));
        dLimit = text("–", 20, 0xff000000, true); dLimit.setGravity(Gravity.CENTER);
        GradientDrawable sign = new GradientDrawable(); sign.setShape(GradientDrawable.OVAL); sign.setColor(0xffffffff); sign.setStroke(dp(6), 0xffe24b4a); dLimit.setBackground(sign);
        nc.addView(dLimit, new LinearLayout.LayoutParams(dp(58), dp(58)));
        LinearLayout mid = new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL); mid.setPadding(dp(12), 0, dp(8), 0);
        mid.addView(text("Próxima cámara", 12, MUTED, false));
        dPlace = text("", 16, FG, true); dPlace.setMaxLines(2); dPlace.setEllipsize(TextUtils.TruncateAt.END); mid.addView(dPlace);
        dKind = text("", 12.5f, ACC, false); mid.addView(dKind);
        nc.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout rt = new LinearLayout(this); rt.setOrientation(LinearLayout.VERTICAL); rt.setGravity(Gravity.END);
        dDist = text("", 26, FG, true); dDist.setGravity(Gravity.END); rt.addView(dDist);
        TextView mt = text("metros", 12, MUTED, false); mt.setGravity(Gravity.END); rt.addView(mt);
        nc.addView(rt);
        d.addView(nc, lp(-1, -2, 8));
        dBar = new BarView(); d.addView(dBar, lp(-1, dp(8), 10));
        // trip stats
        LinearLayout st = new LinearLayout(this);
        dKm = stat(st, "km viaje", 0); dCams = stat(st, "cámaras", 8); dOver = stat(st, "excesos", 8);
        d.addView(st, lp(-1, -2, 12));
        TextView stop = text("Detener", 17, 0xffffffff, true); stop.setGravity(Gravity.CENTER); stop.setPadding(0, dp(16), 0, dp(16)); stop.setBackground(round(0xffe24b4a, 99));
        stop.setOnClickListener(v -> { DriveService.stop(this); h.postDelayed(this::build, 400); });
        d.addView(stop, lp(-1, -2, 14));
        col.addView(d);
        updateDash();
    }
    private TextView stat(LinearLayout row, String label, int left) {
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setGravity(Gravity.CENTER); b.setBackground(round(0xff1c1c1e, 18)); b.setPadding(0, dp(10), 0, dp(10));
        TextView v = text("0", 20, FG, true); v.setGravity(Gravity.CENTER); b.addView(v);
        TextView l = text(label, 11.5f, MUTED, false); l.setGravity(Gravity.CENTER); b.addView(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1); p.leftMargin = dp(left); row.addView(b, p);
        return v;
    }
    private void updateDash() {
        if (dKmh == null) return;
        int kmh = Math.round(DriveService.liveKmh); Cams.Cam n = DriveService.liveNext; int lim = DriveService.liveLimit;
        boolean over = n != null && lim > 0 && kmh > lim + 3;
        dKmh.setText(String.valueOf(kmh)); dKmh.setTextColor(over ? RED : FG);
        ring.set(Math.min(1f, kmh / 120f), over ? RED : ACC);
        String by = DriveService.by(this);
        dState.setText("Activo · " + ("nav".equals(by) ? "navegando" : "motion".equals(by) ? "por movimiento" : "car".equals(by) ? "Bluetooth del carro" : "manual"));
        if (n == null) {
            dLimit.setText("–"); dPlace.setText(DriveService.last == null ? "Buscando GPS…" : "Sin cámaras adelante"); dKind.setText(""); dDist.setText("–"); dBar.set(0);
        } else {
            dLimit.setText(String.valueOf(lim));
            dPlace.setText(n.place == null || n.place.isEmpty() ? n.name : n.place);
            dKind.setText(n.kindLabel() + (n.heading >= 0 ? " · " + dirName(n.heading).replace("hacia el ", "sentido ") : ""));
            float dd = DriveService.liveNextD; dDist.setText(String.valueOf(Math.round(dd / 10f) * 10));
            dBar.set(1f - Math.min(1f, dd / Math.max(1, DriveService.liveFar)));
        }
        dKm.setText(String.format(Locale.getDefault(), "%.1f", DriveService.liveKm));
        dCams.setText(String.valueOf(DriveService.livePassed));
        dOver.setText(String.valueOf(DriveService.liveOver)); dOver.setTextColor(DriveService.liveOver > 0 ? RED : 0xff5dcaa5);
    }
    private class RingView extends View {
        float f; int c = ACC; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        RingView() { super(MainActivity.this); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); }
        void set(float f, int c) { this.f = f; this.c = c; invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float w = dp(12), r = Math.min(getWidth(), getHeight()) / 2f - w; float cx = getWidth() / 2f, cy = getHeight() / 2f;
            RectF o = new RectF(cx - r, cy - r, cx + r, cy + r); p.setStrokeWidth(w);
            p.setColor(0xff2a2a2a); cv.drawArc(o, 135, 270, false, p);
            p.setColor(c); if (f > 0) cv.drawArc(o, 135, 270 * f, false, p);
        }
    }
    private class BarView extends View {
        float f; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        BarView() { super(MainActivity.this); }
        void set(float f) { this.f = f; invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float h = getHeight(), r = h / 2;
            p.setColor(0xff2a2a2a); cv.drawRoundRect(0, 0, getWidth(), h, r, r, p);
            p.setColor(ACC); if (f > 0) cv.drawRoundRect(0, 0, Math.max(h, getWidth() * f), h, r, r, p);
        }
    }
    private void toggle(String title, String sub, String key, boolean def) {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(14), dp(10), dp(8), dp(10)); r.setBackground(null);
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL);
        b.addView(text(title, 15, FG, false)); if (sub != null) b.addView(text(sub, 12.5f, MUTED, false));
        r.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(this); sw.setChecked(p().getBoolean(key, def));
        sw.setOnCheckedChangeListener((v, c) -> { p().edit().putBoolean(key, c).apply(); if (key.equals("autoMotion")) MotionReceiver.register(this); });
        r.addView(sw); r.setOnClickListener(v -> sw.toggle());
        add(r);
    }
    private void choice(String title, String key, int def, int[] vals, String[] labels) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.VERTICAL); r.setPadding(dp(14), dp(10), dp(14), dp(12)); r.setBackground(null);
        r.addView(text(title, 15, FG, false));
        LinearLayout row = new LinearLayout(this); row.setPadding(0, dp(8), 0, 0);
        int cur = p().getInt(key, def);
        for (int i = 0; i < vals.length; i++) {
            int v = vals[i]; boolean sel = v == cur;
            TextView c = text(labels[i], 14, sel ? BG : FG, true); c.setGravity(Gravity.CENTER); c.setPadding(0, dp(8), 0, dp(8));
            c.setBackground(round(sel ? ACC : 0xff24313e, 12));
            c.setOnClickListener(x -> { p().edit().putInt(key, v).apply(); build(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1); if (i > 0) l.leftMargin = dp(6);
            row.addView(c, l);
        }
        r.addView(row); add(r);
    }
    private boolean notifAccess() {
        String l = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return l != null && l.contains(getPackageName());
    }
    private void choiceF(String title, String key, float def, float[] vals, String[] labels) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.VERTICAL); r.setPadding(dp(14), dp(10), dp(14), dp(12)); r.setBackground(null);
        r.addView(text(title, 15, FG, false));
        LinearLayout row = new LinearLayout(this); row.setPadding(0, dp(8), 0, 0);
        float cur = p().getFloat(key, def);
        for (int i = 0; i < vals.length; i++) {
            float v = vals[i]; boolean sel = Math.abs(v - cur) < 0.01f;
            TextView c = text(labels[i], 14, sel ? BG : FG, true); c.setGravity(Gravity.CENTER); c.setPadding(0, dp(8), 0, dp(8));
            c.setBackground(round(sel ? ACC : 0xff24313e, 12));
            c.setOnClickListener(x -> { p().edit().putFloat(key, v).apply(); preview(); build(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1); if (i > 0) l.leftMargin = dp(6);
            row.addView(c, l);
        }
        r.addView(row); add(r);
    }
    private TextView row(String title, String sub) {
        TextView t = text(title + (sub == null ? "" : "\n" + sub), 15, FG, false); t.setPadding(dp(14), dp(12), dp(14), dp(12));
        add(t); return t;
    }
    private TextView warn(String s, Runnable r) { TextView t = text("⚠️  " + s, 13.5f, FG, false); t.setPadding(dp(14), dp(12), dp(14), dp(12)); t.setBackground(round(0xff4a3a1a, 14)); t.setOnClickListener(v -> r.run()); return t; }
    private TextView text(CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
    private GradientDrawable round(int c, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(r)); return g; }
    private LinearLayout.LayoutParams lp(int w, int h, int top) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h); l.topMargin = dp(top); return l; }
    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
