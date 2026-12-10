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
    private final Runnable tick = new Runnable() { @Override public void run() { if (DriveService.running) build(); h.postDelayed(this, 10000); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(18), dp(28), dp(18), dp(40));
        sv.addView(col); setContentView(sv);
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (Build.VERSION.SDK_INT >= 29 && checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.ACTIVITY_RECOGNITION);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
        MotionReceiver.register(this);
        if (Cams.prefs(this).getLong("updated", 0) == 0) new Thread(() -> { Cams.update(this); runOnUiThread(this::build); }).start();
    }
    @Override protected void onResume() { super.onResume(); build(); h.postDelayed(tick, 10000); }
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
                .setItems(names, (d, w) -> { p().edit().putString("voice_name", vs.get(w).getName()).apply(); preview(); build(); })
                .setNegativeButton("Cerrar", null).show();
        });
    }

    private SharedPreferences p() { return Cams.prefs(this); }

    private void build() {
        col.removeAllViews();
        List<Cams.Cam> cams = Cams.all(this);
        int act = 0; for (Cams.Cam k : cams) if (k.active) act++;
        col.addView(text("Luma Vía", 30, FG, true));
        long up = p().getLong("updated", 0);
        col.addView(text(act + " cámaras activas · " + (cams.size() - act) + " inactivas" + (up > 0 ? "\nMedellín (SIMM) y área metropolitana (ANSV) · actualizada el " + new SimpleDateFormat("d MMM", new Locale("es")).format(new Date(up)) : "\nMedellín, Bello, Itagüí, Envigado, Sabaneta, Caldas, Oriente…"), 14, MUTED, false));

        boolean on = DriveService.running;
        TextView go = text(on ? "Terminar viaje" : "Empezar a manejar", 18, on ? FG : BG, true);
        go.setGravity(Gravity.CENTER); go.setPadding(0, dp(18), 0, dp(18)); go.setBackground(round(on ? 0xff33414f : ACC, 18));
        go.setOnClickListener(v -> {
            if (DriveService.running) DriveService.stop(this);
            else if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
            else DriveService.start(this);
            h.postDelayed(this::build, 400);
        });
        col.addView(go, lp(-1, -2, 18));
        if (on) col.addView(text("Abre Google Maps normal: Luma Vía te habla por encima. Desde la notificación puedes marcar «➕ Cámara aquí».", 13, MUTED, false), lp(-1, -2, 8));
        Trips.show(this, col);

        if (Build.VERSION.SDK_INT >= 29 && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED && !p().getStringSet("cars", Collections.emptySet()).isEmpty())
            col.addView(warn("Para arrancar solo con el Bluetooth del carro, permite la ubicación «Todo el tiempo».", () ->
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))), lp(-1, -2, 12));

        section("Avisos");
        toggle("Voz", "Te dice dónde está la cámara y el límite", "voice", true);
        toggle("Pitido", "Un sonido corto antes de cada aviso", "beep", true);
        toggle("Vibrar", null, "vibrate", false);
        toggle("Imagen del punto en la notificación", "Foto de la cámara o un mapa con su ubicación y sentido", "picture", true);
        toggle("Incluir cámaras inactivas", "La Alcaldía las marca inactivas, pero pueden volver a prenderse", "inactive", false);
        choice("Primer aviso", "far", 1000, new int[]{500, 1000, 1500}, new String[]{"500 m", "1 km", "1,5 km"});
        choice("Límite si la cámara no tiene uno", "limit", 50, new int[]{30, 50, 60, 80}, new String[]{"30", "50", "60", "80"});
        toggle("Saludo al empezar", null, "hello", true);
        String vn = p().getString("voice_name", null);
        TextView voice = row("Voz: " + (vn == null ? "femenina suave (automática)" : vn.replaceAll("^[a-z]{2}-[a-z]{2}-x-", "").replace("-local", "")), "Toca para elegir otra y escucharla");
        voice.setOnClickListener(v -> pickVoice());
        choiceF("Ritmo de la voz", "rate", 0.9f, new float[]{0.8f, 0.9f, 1.0f}, new String[]{"Calmado", "Suave", "Normal"});

        section("Se activa sola");
        toggle("Al navegar con Maps, Zaxor o Waze", "Empieza cuando arrancas una ruta y termina al acabarla", "autoNav", true);
        if (!notifAccess()) col.addView(warn("Falta permitir a Luma Vía ver las notificaciones, para saber cuándo navegas.", () ->
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))), lp(-1, -2, 8));
        toggle("Al detectar que vas en carro", "Aunque no navegues ni tengas el Bluetooth del carro", "autoMotion", true);

        section("Mi carro");
        Set<String> cars = p().getStringSet("cars", Collections.emptySet());
        TextView car = row(cars.isEmpty() ? "Arrancar solo al conectar el Bluetooth del carro" : "Se activa con: " + carNames(cars), "Toca para elegir");
        car.setOnClickListener(v -> pickCar());

        section("Lista");
        TextView upd = row("Actualizar listas oficiales", "Alcaldía de Medellín y Agencia Nacional de Seguridad Vial (todo el país)");
        upd.setOnClickListener(v -> { Toast.makeText(this, "Actualizando…", Toast.LENGTH_SHORT).show(); new Thread(() -> { int n = Cams.update(this); runOnUiThread(() -> { Toast.makeText(this, n > 0 ? n + " cámaras en las listas oficiales" : "No se pudo actualizar", Toast.LENGTH_SHORT).show(); build(); }); }).start(); });

        Location here = DriveService.last;
        if (here == null) try { here = getSystemService(LocationManager.class).getLastKnownLocation(LocationManager.GPS_PROVIDER); } catch (SecurityException ignored) {}
        if (here == null) try { here = getSystemService(LocationManager.class).getLastKnownLocation(LocationManager.NETWORK_PROVIDER); } catch (SecurityException ignored) {}
        final Location me = here;
        List<Cams.Cam> sorted = new ArrayList<>(cams);
        if (me != null) sorted.sort(Comparator.comparingDouble(k -> dist(me, k)));
        section(me != null ? "Cámaras más cercanas" : "Cámaras");
        for (Cams.Cam k : sorted) camRow(k, me);
    }

    private final Set<String> openCams = new HashSet<>();
    private Cams.Cam photoFor;
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 9 || res != RESULT_OK || data == null || data.getData() == null || photoFor == null) return;
        Cams.Cam k = photoFor; Uri u = data.getData();
        new Thread(() -> { boolean ok = MapShot.setOwn(this, k, u); runOnUiThread(() -> { Toast.makeText(this, ok ? "Foto guardada: saldrá en el aviso" : "No se pudo usar esa imagen", Toast.LENGTH_SHORT).show(); build(); }); }).start();
    }
    private void camRow(Cams.Cam k, Location me) {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(14), dp(12), dp(14), dp(12));
        r.setBackground(round(CARD, 16));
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
            LinearLayout acts = new LinearLayout(this);
            acts.addView(go, new LinearLayout.LayoutParams(0, -2, 1));
            TextView sv = text("Street View", 14, ACC, true); sv.setPadding(dp(14), dp(12), dp(14), dp(12));
            sv.setOnClickListener(v -> MapShot.streetView(this, k));
            acts.addView(sv);
            TextView ph = text(MapShot.hasOwn(this, k) ? "Cambiar foto" : "Poner foto", 14, ACC, true); ph.setPadding(dp(14), dp(12), dp(14), dp(12));
            ph.setOnClickListener(v -> { photoFor = k; startActivityForResult(new Intent(Intent.ACTION_PICK).setType("image/*"), 9); });
            acts.addView(ph);
            box.addView(acts);
        }
        r.setOnClickListener(v -> { if (!openCams.remove(k.id)) openCams.add(k.id); build(); });
        r.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this).setTitle(k.place).setMessage(k.mine ? "¿Borrar esta cámara que agregaste?" : "¿Quitar esta cámara de tus avisos? (ya no existe, está mal ubicada…)")
                .setPositiveButton("Quitar", (d, w) -> { Cams.remove(this, k); build(); }).setNegativeButton("Cancelar", null).show();
            return true;
        });
        col.addView(box, lp(-1, -2, 8));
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
    private void section(String s) { TextView t = text(s.toUpperCase(new Locale("es")), 12, MUTED, true); t.setLetterSpacing(0.08f); col.addView(t, lp(-1, -2, 24)); }
    private void toggle(String title, String sub, String key, boolean def) {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(14), dp(10), dp(8), dp(10)); r.setBackground(round(CARD, 16));
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL);
        b.addView(text(title, 15, FG, false)); if (sub != null) b.addView(text(sub, 12.5f, MUTED, false));
        r.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(this); sw.setChecked(p().getBoolean(key, def));
        sw.setOnCheckedChangeListener((v, c) -> { p().edit().putBoolean(key, c).apply(); if (key.equals("autoMotion")) MotionReceiver.register(this); });
        r.addView(sw); r.setOnClickListener(v -> sw.toggle());
        col.addView(r, lp(-1, -2, 8));
    }
    private void choice(String title, String key, int def, int[] vals, String[] labels) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.VERTICAL); r.setPadding(dp(14), dp(10), dp(14), dp(12)); r.setBackground(round(CARD, 16));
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
        r.addView(row); col.addView(r, lp(-1, -2, 8));
    }
    private boolean notifAccess() {
        String l = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return l != null && l.contains(getPackageName());
    }
    private void choiceF(String title, String key, float def, float[] vals, String[] labels) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.VERTICAL); r.setPadding(dp(14), dp(10), dp(14), dp(12)); r.setBackground(round(CARD, 16));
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
        r.addView(row); col.addView(r, lp(-1, -2, 8));
    }
    private TextView row(String title, String sub) {
        TextView t = text(title + (sub == null ? "" : "\n" + sub), 15, FG, false); t.setPadding(dp(14), dp(12), dp(14), dp(12)); t.setBackground(round(CARD, 16));
        col.addView(t, lp(-1, -2, 8)); return t;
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
