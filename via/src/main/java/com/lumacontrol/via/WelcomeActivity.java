package com.lumacontrol.via;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.*;
import java.util.*;

/** The first minutes of Luma Vía: the GPS, how it tells you, and starting by itself. */
public class WelcomeActivity extends Welcome {
    static final int HELLO = 0, GPS = 1, TELL = 2, ALONE = 3, DONE = 4;
    static final int[] CITY = {200, 300, 500}, ROAD = {1000, 2000, 3000};
    final int[] city = {1}, road = {1};
    TextToSpeech tts;

    @Override int pages() { return DONE + 1; }
    @Override int accent() { return 0xFFFFC857; }
    @Override int ink() { return 0xFF2B1D00; }
    @Override boolean skippable(int p) { return true; }
    @Override Backdrop backdrop() { return new Road(this); }
    @Override View make(int p) { return p == HELLO ? hello() : p == GPS ? gps() : p == TELL ? tell() : p == ALONE ? alone() : done(); }

    @Override protected void onCreate(android.os.Bundle b) {
        for (int i = 0; i < 3; i++) { if (Cams.prefs(this).getInt("cityM", 300) == CITY[i]) city[0] = i; if (Cams.prefs(this).getInt("roadM", 2000) == ROAD[i]) road[0] = i; }
        super.onCreate(b);
    }

    @Override protected void onDestroy() { if (tts != null) tts.shutdown(); super.onDestroy(); }

    View hello() {
        next("Empezar", true, () -> show(GPS));
        LinearLayout in = (LinearLayout) cover("Luma Vía", new String[][]{{"📷", "Te avisa de cámaras y radares con voz"}, {"🗺️", "Habla por encima de Maps o Waze"}, {"🚗", "Se enciende sola cuando manejas"}}, "Son 3 pasos. Hazlos con el carro parado.");
        if (firstTime() && once(this).getBoolean("back", false)) in.addView(bold("✓ Tu copia ya está aquí. Faltan los permisos.", 15, accent()));
        else if (firstTime()) link(in, "¿La usabas en otro teléfono? Recupera tu copia", () -> startActivity(new android.content.Intent(this, HelpActivity.class).putExtra("copy", Help.OPEN)));
        return in;
    }

    // ---------- permissions ----------
    boolean tells() { return Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS); }

    View gps() {
        View[] out = new View[1];
        LinearLayout in = page("¿Por dónde vas?", "Para saber qué cámara tienes adelante.", true, out);
        boolean on = has(Manifest.permission.ACCESS_FINE_LOCATION);
        permit(in, "📍", "Ubicación precisa", "Se usa mientras manejas y no sale de tu teléfono.", on, () -> ask(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION));
        permit(in, "🔔", "Avisos en pantalla", "Tu velocidad y la próxima cámara mientras manejas.", tells(), () -> ask(Manifest.permission.POST_NOTIFICATIONS));
        watch = () -> "" + has(Manifest.permission.ACCESS_FINE_LOCATION) + tells();
        LinearLayout c = box(in);
        TextView n = text("…", 44, FG);
        n.setTypeface(heavy());
        c.addView(n);
        c.addView(text("cámaras y radares de las listas oficiales, ya en tu teléfono", 15, SOFT));
        work.submit(() -> { int k = cams(); h.post(() -> { if (isDestroyed()) return; android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(0, k).setDuration(1100); a.setInterpolator(new android.view.animation.DecelerateInterpolator(2)); a.addUpdateListener(x -> n.setText(String.valueOf(x.getAnimatedValue()))); a.start(); }); });
        next(on ? "Continuar" : "Seguir sin GPS", true, () -> show(TELL));
        return out[0];
    }

    int cams() { int n = 0; for (Cams.Cam k : new ArrayList<>(Cams.all(this))) if (k.active) n++; return n; }

    // ---------- how it tells you ----------
    View tell() {
        View[] out = new View[1];
        LinearLayout in = page("¿Con cuánto tiempo?", "En carretera te aviso dos veces: lejos y a 500 metros.", true, out);
        in.addView(new Approaching(this), new LinearLayout.LayoutParams(-1, dp(170)));
        label(in, "En ciudad");
        Flow f = new Flow(this, dp(10));
        in.addView(f);
        one(f, new String[]{"200 m", "300 m", "500 m"}, city, () -> { });
        TextView l = label(in, "En carretera");
        l.setPadding(0, dp(20), 0, dp(10));
        Flow g = new Flow(this, dp(10));
        in.addView(g);
        one(g, new String[]{"1 km", "2 km", "3 km"}, road, () -> { });
        TextView s = link(in, "🔊  Escuchar un aviso", this::hear);
        ((LinearLayout.LayoutParams) s.getLayoutParams()).topMargin = dp(12);
        next("Continuar", true, () -> { save(); show(ALONE); });
        return out[0];
    }

    void save() {
        android.content.SharedPreferences p = Cams.prefs(this);
        if (p.getInt("cityM", 300) != CITY[city[0]]) p.edit().putInt("cityM", CITY[city[0]]).apply();
        if (p.getInt("roadM", 2000) != ROAD[road[0]]) p.edit().putInt("roadM", ROAD[road[0]]).apply();
    }

    void hear() {
        Runnable r = () -> { DriveService.applyVoice(tts, this); tts.speak("En " + new String[]{"doscientos", "trescientos", "quinientos"}[city[0]] + " metros, radar de velocidad. Pasa a menos de sesenta.", TextToSpeech.QUEUE_FLUSH, null, "p"); };
        if (tts != null) { r.run(); return; }
        tts = new TextToSpeech(this, st -> h.post(() -> { if (isDestroyed()) return; if (st == TextToSpeech.SUCCESS) r.run(); else toast("Tu teléfono no tiene una voz instalada"); }));
    }

    // ---------- by itself ----------
    boolean listens() { String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners"); return s != null && s.contains(getPackageName() + "/"); }
    boolean moves() { return Build.VERSION.SDK_INT < 29 || has(Manifest.permission.ACTIVITY_RECOGNITION); }

    View alone() {
        View[] out = new View[1];
        LinearLayout in = page("Que se prenda sola", "Así no tienes que acordarte. También hay un botón para empezar a mano.", true, out);
        boolean l = listens(), m = moves(), o = Settings.canDrawOverlays(this);
        permit(in, "🗺️", "Cuando navegas", "Ve si Maps o Waze te está guiando. Las demás notificaciones las ignora.", l, () -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        permit(in, "🚗", "Cuando vas en carro", "El teléfono reconoce el movimiento.", m, () -> ask(Manifest.permission.ACTIVITY_RECOGNITION));
        permit(in, "🫧", "Burbuja encima del mapa", "Tu velocidad y el límite, siempre a la vista.", o, () -> open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        if (!l) restricted(in);
        watch = () -> "" + listens() + moves() + Settings.canDrawOverlays(this);
        next(l && m && o ? "Continuar" : "Seguir así", true, () -> show(DONE));
        return out[0];
    }

    // ---------- ready ----------
    View done() {
        Pass p = new Pass(this) {
            @Override void art(Canvas c, float l, float t, float w, float hh) {
                c.save();
                c.translate(l, t);
                Road.draw(c, this.p, w, hh * 1.25f, 1.7f);
                float r = w * 0.115f, x = w * 0.8f, y = hh * 0.36f;
                sign(c, this.p, x, y, r, "60");
                c.restore();
            }
        };
        p.brand = "LUMA VÍA";
        p.kind = "COPILOTO";
        p.name = phone();
        p.accent = accent();
        p.colors = new int[]{0xFF6B4A12, 0xFF2B3140, 0xFF10151D};
        p.rows = new String[][]{{"Te avisa a", CITY[city[0]] + " m en ciudad y " + ROAD[road[0]] / 1000 + " km en carretera"}, {"Arranca", listens() || moves() ? "Sola, cuando manejas" : "Cuando tú digas"}};
        p.stub = new String[][]{{"Cámaras", "…"}, {"Desde", String.valueOf(java.time.LocalDate.now().getYear())}};
        work.submit(() -> { int n = cams(); h.post(() -> { p.stub[0][1] = String.valueOf(n); p.invalidate(); }); });
        return finale("Buen viaje", "Muévelo para verlo brillar y tira del talón para entrar", p, "Entrar", () -> sharePass(p, "Luma Vía"), null, null);
    }

    @Override void end() { leave(MainActivity.class); }

    /** The round sign with its limit. */
    static void sign(Canvas c, Paint p, float x, float y, float r, String n) {
        p.setShader(null);
        p.setColor(0xFFE24B4A);
        c.drawCircle(x, y, r, p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(x, y, r * 0.78f, p);
        p.setColor(0xFF10151D);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Welcome.heavy());
        p.setTextSize(r * 0.95f);
        c.drawText(n, x, y + r * 0.34f, p);
        p.setTextAlign(Paint.Align.LEFT);
    }

    /** A road at dusk that never ends. */
    static final class Road extends Backdrop {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Road(Context c) { super(c); }

        static void draw(Canvas c, Paint p, float w, float hh, float s) {
            float hor = hh * 0.42f, cx = w * 0.5f;
            p.setShader(new LinearGradient(0, 0, 0, hor, new int[]{0xFF0B1024, 0xFF3A2A5C, 0xFFF08A4B}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hor + 1, p);
            p.setShader(new RadialGradient(cx, hor, w * 0.5f, 0xB3FFD27A, 0x00FFD27A, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hor + 1, p);
            p.setShader(null);
            Random r = new Random(3);
            // the city far away, with its windows
            for (int i = 0; i < 26; i++) {
                float bw = w * (0.03f + r.nextFloat() * 0.035f), x = w * i / 25f - bw / 2, bh = hh * (0.02f + r.nextFloat() * 0.07f) * (0.5f + Math.abs(i - 12.5f) / 12f);
                p.setColor(0xFF1A1730);
                c.drawRect(x, hor - bh, x + bw, hor + 1, p);
                p.setColor(0x99FFD98A);
                for (int k = 0; k < 4; k++) if (r.nextFloat() > 0.45f) c.drawRect(x + bw * (0.2f + r.nextFloat() * 0.5f), hor - bh * (0.2f + r.nextFloat() * 0.65f), x + bw * (0.2f + r.nextFloat() * 0.5f) + w * 0.004f, hor - bh * 0.2f, p);
            }
            p.setShader(new LinearGradient(0, hor, 0, hh, 0xFF241E33, 0xFF0B0D14, Shader.TileMode.CLAMP));
            c.drawRect(0, hor, w, hh, p);
            Path road = new Path();
            road.moveTo(cx - w * 0.012f, hor);
            road.lineTo(cx + w * 0.012f, hor);
            road.lineTo(cx + w * 0.72f, hh);
            road.lineTo(cx - w * 0.72f, hh);
            road.close();
            p.setShader(new LinearGradient(0, hor, 0, hh, 0xFF3B3547, 0xFF15171F, Shader.TileMode.CLAMP));
            c.drawPath(road, p);
            p.setShader(null);
            // what comes: z goes from far (0) to here (1)
            for (int i = 0; i < 12; i++) {
                float z = (i / 12f + s * 0.16f) % 1f, a = z * z * z, b = (float) Math.pow(z + 0.035f, 3);
                float y = hor + (hh - hor) * a, y2 = hor + (hh - hor) * b, ww = w * 0.013f;
                Path d = new Path();
                d.moveTo(cx - ww * a, y);
                d.lineTo(cx + ww * a, y);
                d.lineTo(cx + ww * b, y2);
                d.lineTo(cx - ww * b, y2);
                d.close();
                p.setColor(0xFFFFE3A0);
                p.setAlpha((int) (255 * Math.min(1, z * 2)));
                c.drawPath(d, p);
                // posts at the sides
                for (int q = -1; q <= 1; q += 2) {
                    float x = cx + q * (w * 0.03f + w * 0.76f * a), ph = hh * 0.2f * a;
                    p.setColor(0xFF6D6880);
                    p.setAlpha((int) (220 * Math.min(1, z * 2)));
                    c.drawRect(x - w * 0.006f * a, y - ph, x + w * 0.006f * a, y, p);
                    p.setColor(0xFFFF7A59);
                    p.setAlpha((int) (255 * Math.min(1, z * 2)));
                    c.drawCircle(x, y - ph, w * 0.014f * a, p);
                }
                p.setAlpha(255);
            }
        }

        @Override void paint(Canvas c, int w, int hh, float s) {
            draw(c, p, w, hh * 0.8f, s);
            float z = (s * 0.16f) % 1f, a = z * z * z;
            // every so often a limit sign goes by
            if (((int) (s * 0.16f)) % 2 == 0 && z > 0.25f) sign(c, p, w * 0.5f + w * 0.03f + w * 0.6f * a, hh * 0.8f * (0.42f + 0.58f * a) - hh * 0.22f * a, w * 0.12f * a, "60");
            p.setShader(new LinearGradient(0, hh * 0.34f, 0, hh * 0.62f, BG & 0xFFFFFF, (BG & 0xFFFFFF) | 0xF2000000, Shader.TileMode.CLAMP));
            c.drawRect(0, hh * 0.34f, w, hh, p);
            p.setShader(null);
        }
    }

    /** What will happen: you get closer, the sign lights up and it speaks at the distance you chose. */
    final class Approaching extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final long t0 = System.nanoTime();
        Approaching(Context c) { super(c); setContentDescription("Demostración: el aviso sale antes de la cámara"); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), d = dp(1), s = (System.nanoTime() - t0) / 1e9f, k = Backdrop.MOVES ? s % 5f / 5f : 0.6f;
            Path card = new Path();
            card.addRoundRect(0, 0, w, hh, 20 * d, 20 * d, Path.Direction.CW);
            c.save();
            c.clipPath(card);
            p.setShader(new LinearGradient(0, 0, 0, hh, 0xFF2B2440, 0xFF14181F, Shader.TileMode.CLAMP));
            c.drawPaint(p);
            p.setShader(null);
            float y = hh * 0.74f, x0 = 28 * d, x1 = w - 46 * d, cam = x1, here = x0 + (x1 - x0) * k, warn = cam - (x1 - x0) * (0.22f + 0.2f * city[0]);
            p.setColor(0xFF2D3340);
            c.drawRoundRect(0, y - 13 * d, w, y + 13 * d, 0, 0, p);
            p.setColor(0x80FFE3A0);
            for (float x = -((s * 60 * d) % (26 * d)); x < w; x += 26 * d) c.drawRect(x, y - d, x + 13 * d, y + d, p);
            p.setColor(0x33FFC857);
            c.drawRect(warn, y - 13 * d, cam, y + 13 * d, p);
            boolean told = here > warn && here < cam;
            // the camera on its post
            p.setColor(0xFF8A93A3);
            c.drawRect(cam - 1.5f * d, y - 62 * d, cam + 1.5f * d, y - 13 * d, p);
            p.setColor(told ? 0xFFFF6B6B : 0xFFB9C2D0);
            c.drawRoundRect(cam - 15 * d, y - 74 * d, cam + 9 * d, y - 58 * d, 4 * d, 4 * d, p);
            p.setColor(0xFF10151D);
            c.drawCircle(cam - 9 * d, y - 66 * d, 4 * d, p);
            // you
            if (told) for (int i = 0; i < 3; i++) {
                float q = (s * 1.4f + i / 3f) % 1f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2 * d);
                p.setColor(((int) (160 * (1 - q)) << 24) | 0xFFC857);
                c.drawCircle(here, y, (14 + 34 * q) * d, p);
                p.setStyle(Paint.Style.FILL);
            }
            p.setColor(0xFFFFC857);
            c.drawRoundRect(here - 17 * d, y - 8 * d, here + 17 * d, y + 8 * d, 6 * d, 6 * d, p);
            p.setColor(0xFF2B1D00);
            c.drawRoundRect(here - 1 * d, y - 6 * d, here + 9 * d, y + 6 * d, 3 * d, 3 * d, p);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setTextSize(15 * d);
            p.setColor(told ? 0xFFFFFFFF : 0xFFA1A1AA);
            c.drawText(told ? "«En " + CITY[city[0]] + " metros, radar»" : here >= cam ? "Pasaste la cámara" : "Sin cámaras cerca", 18 * d, 32 * d, p);
            c.restore();
            if (Backdrop.MOVES && isAttachedToWindow()) postInvalidateOnAnimation();
        }
    }
}
