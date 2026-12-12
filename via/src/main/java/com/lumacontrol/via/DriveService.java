package com.lumacontrol.via;

import android.app.*;
import android.content.*;
import android.location.*;
import android.media.*;
import android.os.*;
import android.speech.tts.TextToSpeech;
import java.util.*;

/**
 * Driving mode: follows the GPS, looks only at cameras ahead of you and in your direction,
 * and speaks at ~1 km and ~300 m (ducking Google Maps for a moment). Also warns if you're over the limit near one.
 */
public class DriveService extends Service implements LocationListener, TextToSpeech.OnInitListener {
    static volatile boolean running;
    static volatile Location last;
    // Streets of the Maps/Waze route (last maneuvers), with the time each was seen.
    private static final Map<String, Long> routeKeys = new HashMap<>();
    static synchronized void route(Set<String> k) {
        long now = System.currentTimeMillis();
        for (String s : k) routeKeys.put(s, now);
        routeKeys.values().removeIf(t -> now - t > 15 * 60_000L);
    }
    private static synchronized int onRoute(Cams.Cam c) {   // -1 no route info, 0 not on it, 1 on it
        if (routeKeys.isEmpty()) return -1;
        for (String s : Roads.keys(c.name + " " + c.place + " " + c.address)) if (routeKeys.containsKey(s)) return 1;
        return 0;
    }
    // Live state for the driving screen.
    static volatile float liveKmh, liveNextD, liveKm; static volatile Cams.Cam liveNext; static volatile int liveLimit, livePassed, liveOver, liveFar = 1000;
    static final String STOP = "stop", ADD = "add", MUTE = "mute";
    private static final String CH = "drive", CH_ALERT = "alert";

    private LocationManager lm;
    private TextToSpeech tts; private boolean ttsReady;
    private AudioManager am; private AudioFocusRequest focus;
    private ToneGenerator tone;
    private final Map<String, Integer> stage = new HashMap<>();   // 1 = far warning said, 2 = near warning said, 3 = passed
    private final Map<String, Float> minDist = new HashMap<>();
    private final Set<String> overWarned = new HashSet<>();
    private final Map<String, Float> lastD = new HashMap<>();      // distance on the previous fix
    private final Map<String, Integer> closing = new HashMap<>();  // consecutive fixes truly heading at the camera
    private final Map<String, Integer> alertSector = new HashMap<>();
    /** 8 compass sectors: the same camera can be wrong from one road and right from another. */
    private static int sector(float hd) { return Math.round(((hd % 360) + 360) % 360 / 45f) % 8; }
    private boolean muted(String id, int sec) { return p().getStringSet("mute", Collections.emptySet()).contains(id + "|" + sec); }
    private void mute(String id, int sec) {
        Set<String> m = new HashSet<>(p().getStringSet("mute", Collections.emptySet())); m.add(id + "|" + sec);
        p().edit().putStringSet("mute", m).apply();
    }
    /** Warned but never got close: probably a parallel road. Twice from the same direction → stop warning there. */
    private void learn(String id, boolean falseAlarm) {
        Integer sec = alertSector.remove(id); if (sec == null) return;
        String key = "false_" + id + "|" + sec;
        if (!falseAlarm) { p().edit().remove(key).apply(); return; }
        int n = p().getInt(key, 0) + 1;
        p().edit().putInt(key, n).apply();
        if (n >= 2) mute(id, sec);
    }
    private long startedAt; private int passed, overCount; private float maxKmh; private double km; private long movingMs; private Location prev;
    private final Handler h = new Handler(Looper.getMainLooper());
    private String lastNote = "";

    static void start(Context c) { start(c, "manual"); }
    /** {@code by}: "manual", "car", "nav", "motion" — automatic starts are stopped by the same trigger. */
    static void start(Context c, String by) {
        if (!running) Cams.prefs(c).edit().putString("by", by).apply();
        Intent i = new Intent(c, DriveService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }
    static String by(Context c) { return running ? Cams.prefs(c).getString("by", "manual") : null; }
    static void stop(Context c) { c.startService(new Intent(c, DriveService.class).setAction(STOP)); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "Modo manejo", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel a = new NotificationChannel(CH_ALERT, "Cámara cerca", NotificationManager.IMPORTANCE_HIGH);
        a.setSound(null, null); a.enableVibration(true); nm.createNotificationChannel(a);
        am = getSystemService(AudioManager.class);
        tts = new TextToSpeech(this, this);
        try { tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90); } catch (Exception ignored) {}
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String act = i == null ? null : i.getAction();
        if (STOP.equals(act)) { finish(); return START_NOT_STICKY; }
        if (ADD.equals(act)) { addHere(); return START_STICKY; }
        if (MUTE.equals(act)) {
            String cid = i.getStringExtra("id"); int sec = i.getIntExtra("sec", -1);
            if (cid != null && sec >= 0) { mute(cid, sec); stage.put(cid, 3); alertSector.remove(cid); }
            getSystemService(NotificationManager.class).cancel(2);
            if (tts != null) tts.stop();
            return START_STICKY;
        }
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, note("Buscando GPS…", null), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        else startForeground(1, note("Buscando GPS…", null));
        if (!running) {
            running = true; startedAt = System.currentTimeMillis();
            lm = getSystemService(LocationManager.class);
            try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this, Looper.getMainLooper()); }
            catch (SecurityException e) { notifyText("Luma Vía necesita permiso de ubicación"); finish(); return START_NOT_STICKY; }
            DriveTile.refresh(this);
            Bubble.show(this); ViaWidget.push(this, true);
            // Weekly refresh of the official list.
            if (System.currentTimeMillis() - Cams.prefs(this).getLong("updated", 0) > 7 * 86400_000L) new Thread(() -> Cams.update(this)).start();
        }
        return START_STICKY;
    }

    @Override public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS) return;
        applyVoice(tts, this);
        tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
        tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
            @Override public void onStart(String u) {}
            @Override public void onDone(String u) { release(); }
            @Override public void onError(String u) { release(); }
        });
        ttsReady = true;
        if (Cams.prefs(this).getBoolean("hello", true)) say(helloText());
    }

    private SharedPreferences p() { return Cams.prefs(this); }

    /** Your chosen voice; by default a female Spanish voice, a bit slower and softer. */
    static void applyVoice(TextToSpeech t, Context c) {
        SharedPreferences p = Cams.prefs(c);
        t.setLanguage(new Locale("es", "US"));
        String want = p.getString("voice_name", null);
        android.speech.tts.Voice pick = null;
        try {
            List<android.speech.tts.Voice> es = spanish(t);
            for (android.speech.tts.Voice v : es) if (v.getName().equals(want)) pick = v;
            if (pick == null) for (String hint : new String[]{"es-us-x-sfb", "es-us-x-esf", "es-es-x-eea", "female"})
                for (android.speech.tts.Voice v : es) if (pick == null && v.getName().toLowerCase(Locale.ROOT).contains(hint)) pick = v;
        } catch (Exception ignored) {}
        if (pick != null) t.setVoice(pick);
        t.setSpeechRate(p.getFloat("rate", 0.9f));
        t.setPitch(p.getFloat("pitch", 1.05f));
    }
    static List<android.speech.tts.Voice> spanish(TextToSpeech t) {
        List<android.speech.tts.Voice> out = new ArrayList<>();
        Set<android.speech.tts.Voice> all = t.getVoices();
        if (all != null) for (android.speech.tts.Voice v : all)
            if ("spa".equals(v.getLocale().getISO3Language()) && !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) && !v.isNetworkConnectionRequired()) out.add(v);
        out.sort((a, b) -> a.getName().compareTo(b.getName()));
        return out;
    }

    @Override public void onLocationChanged(Location l) {
        last = l;
        float step = prev == null ? 0 : prev.distanceTo(l);
        if (prev != null) {
            km += prev.distanceTo(l) / 1000.0;
            long dt = l.getTime() - prev.getTime();
            if (l.hasSpeed() && l.getSpeed() > 1.5f && dt > 0 && dt < 10_000) movingMs += dt; // average speed counts only time in motion
        }
        prev = l;
        float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : 0;
        if (kmh > maxKmh && kmh < 200) maxKmh = kmh;
        boolean moving = l.hasSpeed() && l.getSpeed() > 2.5f && l.hasBearing();
        float hd = l.getBearing();
        int far = p().getInt("far", 1000), near = 300;
        boolean inactive = p().getBoolean("inactive", false);
        int defLimit = p().getInt("limit", 50);

        Cams.Cam next = null; float nextD = Float.MAX_VALUE;
        float[] r = new float[2];
        for (Cams.Cam k : Cams.all(this)) {
            if (!k.active && !inactive) continue;
            Location.distanceBetween(l.getLatitude(), l.getLongitude(), k.lat, k.lon, r);
            float d = r[0], toCam = r[1];
            if (d > far + 600) {
                if (stage.containsKey(k.id) && d > far + 800) {
                    Float m0 = minDist.get(k.id); if (m0 != null && m0 > 150) learn(k.id, true);
                    stage.remove(k.id); minDist.remove(k.id); overWarned.remove(k.id); lastD.remove(k.id); closing.remove(k.id);
                }
                continue;
            }
            // Approach check: the distance must drop by most of what we moved (a parallel road barely closes in).
            Float ld = lastD.put(k.id, d);
            if (ld != null && step > 3) closing.put(k.id, (ld - d) >= 0.7f * step ? (closing.containsKey(k.id) ? closing.get(k.id) : 0) + 1 : 0);
            int cl = closing.containsKey(k.id) ? closing.get(k.id) : 0;
            Float md = minDist.get(k.id);
            if (md == null || d < md) minDist.put(k.id, d);
            int st = stage.containsKey(k.id) ? stage.get(k.id) : 0;
            // Passed it: we got close and now it's falling behind.
            if (md != null && md < 120 && d > md + 60 && st < 3) { stage.put(k.id, 3); if (st >= 1) { passed++; learn(k.id, false); } continue; }
            if (st >= 3 || !moving) continue;
            // Cross-track: how far to the side of our line of travel the camera sits. Other side of the river = hundreds of metres.
            double side = d * Math.sin(Math.toRadians(angle(hd, toCam)));
            int rt = onRoute(k);   // on the Maps route → trust it more; off the route → be stricter
            double slack = rt == 1 ? Math.max(80, d * 0.2) : rt == 0 ? Math.max(35, d * 0.07) : Math.max(50, d * 0.12);
            boolean ahead = d < 60 || (angle(hd, toCam) < (rt == 1 ? 60 : 50) && side < slack);
            if (rt == 1 && cl < 4) cl = Math.max(cl, 2) + (cl >= 2 ? 2 : 0);
            if (muted(k.id, sector(hd))) continue;
            boolean sameWay = k.heading < 0 || angle(hd, k.heading) < 60;
            if (!ahead || !sameWay) continue;
            if (d < nextD) { nextD = d; next = k; }
            int limit = Roads.limitFor(k, defLimit);
            if (st < 1 && d <= far && d > near + 150 && cl >= 4) {
                alertSector.put(k.id, sector(hd));
                stage.put(k.id, 1);
                alert(k, "En " + distText(d) + ", " + kindSpoken(k) + " " + k.spoken() + ". " + limitSpoken(k, limit));
            } else if (st < 2 && d <= near && (cl >= 2 || d < 120)) {
                if (!alertSector.containsKey(k.id)) alertSector.put(k.id, sector(hd));
                stage.put(k.id, 2);
                String s = (k.kind.equals("radar") ? "Radar" : "Cámara") + " en " + distText(d) + ".";
                if (kmh > limit + 3) { s += " Vas a " + Math.round(kmh) + ", baja a " + limit + "."; overWarned.add(k.id); overCount++; }
                else if (st < 1) s = "En " + distText(d) + ", " + kindSpoken(k) + " " + k.spoken() + ". " + limitSpoken(k, limit);
                alert(k, s);
            } else if (st == 2 && d < near && kmh > limit + 5 && !overWarned.contains(k.id)) {
                overWarned.add(k.id); overCount++;
                beep(); say("Baja a " + limit + ".");
            }
        }
        liveKmh = kmh; liveNext = next; liveNextD = nextD; liveKm = (float) km; livePassed = passed; liveOver = overCount; liveFar = far;
        liveLimit = next == null ? 0 : Roads.limitFor(next, defLimit);
        Bubble.update(Math.round(kmh), liveLimit, next != null && kmh > liveLimit + 3);
        ViaWidget.push(this, false);
        String txt = next == null ? (moving ? "Sin cámaras cerca · " + Math.round(kmh) + " km/h" : "Esperando movimiento…")
            : next.kindLabel() + " en " + distText(nextD) + " · " + (next.place == null || next.place.isEmpty() ? next.name : next.place);
        if (!txt.equals(lastNote)) { lastNote = txt; getSystemService(NotificationManager.class).notify(1, note(txt, next)); }
    }

    private String helloText() {
        String by = Cams.prefs(this).getString("by", "manual");
        return "nav".equals(by) ? "Hola. Mientras navegas, yo te cuido de las cámaras." : "motion".equals(by) ? "Veo que vas manejando. Te aviso de las cámaras." : "Hola. Te aviso de las cámaras en el camino.";
    }
    private String kindSpoken(Cams.Cam k) { return k.kind.equals("radar") ? "radar de velocidad" : "cámara de fotodetección"; }
    private String limitSpoken(Cams.Cam k, int limit) {
        return k.kind.equals("radar") ? "Pasa a menos de " + limit + "." : "Respeta el semáforo y pasa a menos de " + limit + ".";
    }
    static String distText(float d) {
        if (d >= 950) return "1 kilómetro";
        if (d >= 100) return (Math.round(d / 50f) * 50) + " metros";
        return "unos metros";
    }
    private static float angle(float a, float b) { float x = Math.abs(((a - b) % 360 + 360) % 360); return x > 180 ? 360 - x : x; }

    private void alert(Cams.Cam k, String text) {
        if (p().getBoolean("beep", true)) beep();
        if (p().getBoolean("voice", true)) h.postDelayed(() -> say(text), 250);
        Vibrator v = getSystemService(Vibrator.class);
        if (v != null && p().getBoolean("vibrate", false)) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 120, 80, 120}, -1));
        Notification.Builder nb = new Notification.Builder(this, CH_ALERT).setSmallIcon(R.drawable.ic_cam)
            .setContentTitle(k.kindLabel() + (k.limit > 0 ? " · " + k.limit + " km/h" : "")).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
            .addAction(new Notification.Action.Builder(null, "No paso por aquí", PendingIntent.getService(this, 3,
                new Intent(this, DriveService.class).setAction(MUTE).putExtra("id", k.id).putExtra("sec", last != null ? sector(last.getBearing()) : -1),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build())
            .setTimeoutAfter(25000).setAutoCancel(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_NAVIGATION);
        getSystemService(NotificationManager.class).notify(2, nb.build());
        // Then the same notification with the picture of the spot (photo if the city published one, else a map with the camera and its direction).
        if (p().getBoolean("picture", true)) new Thread(() -> {
            android.graphics.Bitmap b = MapShot.get(this, k);
            if (b == null) return;
            nb.setStyle(new Notification.BigPictureStyle().bigPicture(b).setSummaryText(text)).setLargeIcon(b);
            h.post(() -> getSystemService(NotificationManager.class).notify(2, nb.build()));
        }).start();
    }
    private void beep() { try { if (tone != null) tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 180); } catch (Exception ignored) {} }
    private void say(String s) {
        if (!ttsReady) return;
        if (Build.VERSION.SDK_INT >= 26) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build();
            am.requestAudioFocus(focus);
        }
        tts.speak(s, TextToSpeech.QUEUE_ADD, null, "v" + SystemClock.uptimeMillis());
    }
    private void release() { if (focus != null && Build.VERSION.SDK_INT >= 26) am.abandonAudioFocusRequest(focus); }

    /** "➕ Cámara aquí": saves the spot (and your direction) to your own list. */
    private void addHere() {
        Location l = last;
        if (l == null) { notifyText("Aún no hay GPS para guardar la cámara"); return; }
        Cams.addMine(this, l.getLatitude(), l.getLongitude(), l.hasBearing() && l.getSpeed() > 2 ? l.getBearing() : -1, null, null);
        say("Cámara guardada.");
        new Thread(() -> {
            // Name it after the street, so later alerts can say where it is.
            try {
                List<Address> a = new Geocoder(this, new Locale("es", "CO")).getFromLocation(l.getLatitude(), l.getLongitude(), 1);
                if (a != null && !a.isEmpty()) {
                    List<Cams.Cam> m = Cams.mine(this); Cams.Cam k = m.get(m.size() - 1);
                    Cams.remove(this, k);
                    Cams.addMine(this, k.lat, k.lon, k.heading, a.get(0).getFeatureName(), a.get(0).getThoroughfare());
                }
            } catch (Exception ignored) {}
        }).start();
    }

    private Notification note(String text, Cams.Cam next) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, DriveService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent add = PendingIntent.getService(this, 2, new Intent(this, DriveService.class).setAction(ADD), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_cam).setContentTitle("Luma Vía · manejando")
            .setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null, "➕ Cámara aquí", add).build())
            .addAction(new Notification.Action.Builder(null, "Terminar", stop).build()).build();
    }
    private void notifyText(String s) {
        getSystemService(NotificationManager.class).notify(3, new Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_cam).setContentTitle("Luma Vía").setContentText(s).setAutoCancel(true).build());
    }

    private boolean stopping;
    private void finish() {
        if (stopping) return;
        if (running && km > 0.5) {
            long min = (System.currentTimeMillis() - startedAt) / 60000;
            String s = String.format(Locale.getDefault(), "%.1f km en %d min · %d cámaras · máx %d km/h%s", km, min, passed, Math.round(maxKmh),
                overCount > 0 ? " · " + overCount + " veces por encima del límite" : " · siempre dentro del límite 👏");
            Cams.prefs(this).edit().putString("lastTrip", s).apply();
            Trips.add(this, startedAt, km, min, movingMs, maxKmh, passed, overCount);
            getSystemService(NotificationManager.class).notify(4, new Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_cam)
                .setContentTitle("Resumen del viaje").setContentText(s).setStyle(new Notification.BigTextStyle().bigText(s)).setAutoCancel(true).build());
            if (p().getBoolean("voice", true) && p().getBoolean("summary", true)) {
                String v = String.format(Locale.getDefault(), "Llegaste. Viaje de %s kilómetros", km < 10 ? String.format(Locale.getDefault(), "%.1f", km).replace('.', ',') : String.valueOf(Math.round(km)));
                v += passed == 0 ? ", sin cámaras en el camino." : ", pasaste " + (passed == 1 ? "una cámara" : passed + " cámaras");
                if (passed > 0) v += overCount == 0 ? " sin excesos. Muy bien." : overCount == 1 ? " y una vez por encima del límite." : " y " + overCount + " veces por encima del límite.";
                say(v);
                stopping = true;
            }
        }
        running = false;
        if (lm != null) lm.removeUpdates(this);
        DriveTile.refresh(this); Bubble.hide(this); ViaWidget.push(this, true);
        if (stopping) { h.postDelayed(() -> { stopForeground(true); stopSelf(); }, 9000); return; }
        stopForeground(true); stopSelf();
    }
    @Override public void onDestroy() {
        running = false;
        if (lm != null) lm.removeUpdates(this);
        if (tts != null) tts.shutdown();
        if (tone != null) tone.release();
        release();
        super.onDestroy();
    }
    @Override public void onProviderDisabled(String p) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onStatusChanged(String p, int s, Bundle b) {}
}
