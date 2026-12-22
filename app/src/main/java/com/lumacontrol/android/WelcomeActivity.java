package com.lumacontrol.android;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.*;
import android.net.Uri;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;
import java.util.*;

/** The first minutes of Luma Control: see how the light works, give it its permissions and leave with your pass. */
public class WelcomeActivity extends Welcome {
    static final int HELLO = 0, LIGHT = 1, PANEL = 2, DONE = 3;
    static final int[] BIAS = {-10, 0, 10};
    final int[] taste = {-1};

    @Override int pages() { return DONE + 1; }
    @Override int accent() { return 0xFFA9E7B5; }
    @Override int ink() { return 0xFF0E2A1A; }
    @Override boolean skippable(int p) { return true; }
    @Override Backdrop backdrop() { return new Day(this); }
    @Override View make(int p) { return p == HELLO ? hello() : p == LIGHT ? light() : p == PANEL ? panel() : done(); }

    View hello() {
        next("Empezar", true, () -> show(LIGHT));
        LinearLayout in = (LinearLayout) cover("Luma Control", new String[][]{{"☀️", "El brillo sigue la luz que te rodea"}, {"🎛️", "Tu propio panel de notificaciones y botones"}, {"🎧", "Audífonos más suaves o más fuertes"}}, "Son 2 pasos. Funciona sin cuenta.");
        if (firstTime() && once(this).getBoolean("back", false)) in.addView(bold("✓ Tu copia ya está aquí. Faltan los permisos.", 15, accent()));
        else if (firstTime()) link(in, "¿La usabas en otro teléfono? Recupera tu copia", () -> startActivity(new android.content.Intent(this, HelpActivity.class).putExtra("copy", Help.OPEN)));
        return in;
    }

    View light() {
        View[] out = new View[1];
        LinearLayout in = page("Mueve el sol", "Así se comporta tu pantalla: baja en lo oscuro y sube al sol.", true, out);
        in.addView(new SunDemo(this), new LinearLayout.LayoutParams(-1, dp(230)));
        label(in, "¿Cómo te gusta?");
        Flow f = new Flow(this, dp(10));
        in.addView(f);
        one(f, new String[]{"Más oscuro", "Normal", "Más claro"}, taste, () -> { });
        View gap = new View(this);
        in.addView(gap, new LinearLayout.LayoutParams(1, dp(18)));
        boolean on = Settings.System.canWrite(this);
        permit(in, "🔆", "Cambiar el brillo", "Android lo llama «modificar ajustes». Solo se usa para el brillo.", on, () -> open(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName()))));
        watch = () -> "" + Settings.System.canWrite(this);
        next(on ? "Continuar" : "Seguir sin el brillo", true, () -> {
            SharedPreferences p = getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
            if (taste[0] >= 0) p.edit().putInt("bias", BIAS[taste[0]]).apply();
            show(PANEL);
        });
        return out[0];
    }

    boolean listed(String setting) { String s = Settings.Secure.getString(getContentResolver(), setting); return s != null && s.contains(getPackageName() + "/"); }

    View panel() {
        View[] out = new View[1];
        LinearLayout in = page("Tu panel", "Desliza desde el borde de arriba y sale el tuyo. Es opcional.", true, out);
        in.addView(new PanelDemo(this), new LinearLayout.LayoutParams(-1, dp(190)));
        View gap = new View(this);
        in.addView(gap, new LinearLayout.LayoutParams(1, dp(14)));
        boolean acc = listed("enabled_accessibility_services"), nls = listed("enabled_notification_listeners"), post = android.os.Build.VERSION.SDK_INT < 33 || has("android.permission.POST_NOTIFICATIONS");
        permit(in, "👆", "Abrirlo con el dedo", "En Accesibilidad elige «Luma Control». Sirve para dibujar el panel encima.", acc, () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        permit(in, "🔔", "Mostrar tus notificaciones", "Se leen aquí mismo y no salen de tu teléfono.", nls, () -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        permit(in, "📌", "Avisarte", "Para el control de brillo y el modo noche.", post, () -> ask("android.permission.POST_NOTIFICATIONS"));
        if (!acc || !nls) restricted(in);
        watch = () -> "" + listed("enabled_accessibility_services") + listed("enabled_notification_listeners") + (android.os.Build.VERSION.SDK_INT < 33 || has("android.permission.POST_NOTIFICATIONS"));
        next(acc && nls ? "Continuar" : "Seguir así", true, () -> show(DONE));
        return out[0];
    }

    View done() {
        Pass p = new Pass(this) {
            @Override void art(Canvas c, float l, float t, float w, float hh) { Day.draw(c, this.p, l, t, w, hh, 0.36f, 0); }
        };
        boolean on = Settings.System.canWrite(this), pan = listed("enabled_accessibility_services");
        p.brand = "LUMA CONTROL";
        p.kind = "LUZ PROPIA";
        p.name = phone();
        p.colors = new int[]{0xFF1F5B4A, 0xFF17334A, 0xFF0C1A26};
        p.accent = accent();
        p.rows = new String[][]{{"Brillo", on ? "Sigue la luz de alrededor" : "Sin activar"}, {"Panel", pan ? "Se abre con el dedo" : "Sin activar"}};
        int now = Curve.toPercent(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128));
        p.stub = new String[][]{{"Ahora", now + " %"}, {"Desde", String.valueOf(java.time.LocalDate.now().getYear())}};
        return finale("Todo listo", "Muévelo para verlo brillar y tira del talón para entrar", p, "Entrar", () -> sharePass(p, "Luma Control"), null, null);
    }

    @Override void end() {
        if (firstTime() && Settings.System.canWrite(this) && !BrightnessService.running && getSystemService(android.hardware.SensorManager.class).getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT) != null) BrightnessService.setEnabled(this, true);
        leave(MainActivity.class);
    }

    static int mix(int a, int b, float k) {
        k = Math.max(0, Math.min(1, k));
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * k), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * k), (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k));
    }

    /** A day that goes by behind the first page: night, dawn, noon, dusk. */
    static final class Day extends Backdrop {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Day(Context c) { super(c); }

        static final int[] TOP = {0xFF070B1F, 0xFF33477F, 0xFF2F86D6, 0xFF3A3F78, 0xFF070B1F}, LOW = {0xFF1A2350, 0xFFF0A06E, 0xFFA8DBF5, 0xFFEE8A5B, 0xFF1A2350};

        /** «k» is the moment of the day, 0 to 1. */
        static void draw(Canvas c, Paint p, float l, float t, float w, float hh, float k, float s) {
            float q = k * 4;
            int i = Math.min(3, (int) q);
            int top = mix(TOP[i], TOP[i + 1], q - i), low = mix(LOW[i], LOW[i + 1], q - i);
            p.setShader(new LinearGradient(0, t, 0, t + hh, top, low, Shader.TileMode.CLAMP));
            c.drawRect(l, t, l + w, t + hh, p);
            p.setShader(null);
            float night = Math.max(0, 1 - Math.min(k, 1 - k) * 7);
            if (night > 0) {
                Random r = new Random(5);
                for (int n = 0; n < 60; n++) {
                    p.setColor(Color.WHITE);
                    p.setAlpha((int) (night * (90 + 120 * Math.abs(Math.sin(s * 0.8 + n)))));
                    c.drawCircle(l + r.nextFloat() * w, t + r.nextFloat() * hh * 0.8f, w * (0.0015f + r.nextFloat() * 0.0022f), p);
                }
                p.setAlpha(255);
            }
            // the sun crosses by day, the moon by night
            boolean day = k > 0.16f && k < 0.84f;
            float a = day ? (k - 0.16f) / 0.68f : k >= 0.84f ? (k - 0.84f) / 0.32f : (k + 0.16f) / 0.32f;
            float x = l + w * (0.06f + 0.88f * a), y = t + hh * (0.78f - 0.56f * (float) Math.sin(Math.PI * a)), r = w * 0.085f;
            int glow = day ? 0xFFF3B0 : 0xB9C8FF;
            p.setShader(new RadialGradient(x, y, r * 5, new int[]{glow | 0x99000000, glow | 0x33000000, glow}, new float[]{0, 0.35f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r * 5, p);
            p.setShader(null);
            p.setColor(day ? 0xFFFFF4C7 : 0xFFE8EDFF);
            c.drawCircle(x, y, r, p);
            if (!day) { p.setColor(mix(top, low, 0.4f)); c.drawCircle(x + r * 0.42f, y - r * 0.22f, r * 0.86f, p); }
            // hills
            for (int n = 0; n < 3; n++) {
                Path h = new Path();
                float base = t + hh * (0.72f + n * 0.1f), amp = hh * (0.075f - n * 0.012f);
                h.moveTo(l, t + hh);
                for (int j = 0; j <= 24; j++) h.lineTo(l + w * j / 24f, base + amp * (float) Math.sin(j * 0.42 + n * 2.1) + amp * 0.4f * (float) Math.sin(j * 0.9 + n));
                h.lineTo(l + w, t + hh);
                h.close();
                p.setColor(mix(mix(low, 0xFF0A1420, 0.62f), 0xFF070C12, n / 2.6f));
                c.drawPath(h, p);
            }
        }

        @Override void paint(Canvas c, int w, int hh, float s) {
            draw(c, p, 0, 0, w, hh * 0.72f, (0.24f + s / 26f) % 1f, s);
            p.setShader(new LinearGradient(0, hh * 0.3f, 0, hh * 0.72f, BG & 0xFFFFFF, BG, Shader.TileMode.CLAMP));
            c.drawRect(0, hh * 0.3f, w, hh, p);
            p.setShader(null);
        }
    }

    /** Drag the sun: the little phone does what yours will do. */
    static final class SunDemo extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float k = 0.3f;
        boolean touched;
        final android.animation.ValueAnimator show;

        SunDemo(Context c) {
            super(c);
            setContentDescription("Demostración: al mover el sol cambia el brillo");
            show = android.animation.ValueAnimator.ofFloat(0.16f, 0.62f, 0.42f).setDuration(2600);
            show.setStartDelay(500);
            show.addUpdateListener(a -> { if (!touched) { k = (float) a.getAnimatedValue(); invalidate(); } });
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (Backdrop.MOVES) show.start(); }
        @Override protected void onDetachedFromWindow() { show.cancel(); super.onDetachedFromWindow(); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            getParent().requestDisallowInterceptTouchEvent(true);
            touched = true;
            float was = k;
            k = Math.max(0.02f, Math.min(0.98f, (e.getX() / getWidth() - 0.06f) / 0.88f));
            if ((int) (k * 12) != (int) (was * 12)) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            invalidate();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), d = Welcome.dp(getContext(), 1), up = (float) Math.sin(Math.PI * k), lit = (float) Math.pow(up, 1.4);
            Path card = new Path();
            card.addRoundRect(0, 0, w, hh, 20 * d, 20 * d, Path.Direction.CW);
            c.save();
            c.clipPath(card);
            int top = mix(0xFF0A1028, 0xFF2F86D6, lit), low = mix(0xFF1B2450, mix(0xFFF0A06E, 0xFFB5E2F7, lit), Math.min(1, lit * 2.2f));
            p.setShader(new LinearGradient(0, 0, 0, hh, top, low, Shader.TileMode.CLAMP));
            c.drawPaint(p);
            p.setShader(null);
            float x = w * (0.06f + 0.88f * k), y = hh * (0.84f - 0.64f * up), r = 17 * d;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * d);
            p.setColor(0x4DFFFFFF);
            p.setPathEffect(new DashPathEffect(new float[]{4 * d, 6 * d}, 0));
            Path arc = new Path();
            for (int i = 0; i <= 40; i++) { float a = i / 40f, ax = w * (0.06f + 0.88f * a), ay = hh * (0.84f - 0.64f * (float) Math.sin(Math.PI * a)); if (i == 0) arc.moveTo(ax, ay); else arc.lineTo(ax, ay); }
            c.drawPath(arc, p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            // the phone
            float pw = 74 * d, ph = 128 * d, px = w / 2 - pw / 2, py = hh - ph * 0.86f;
            p.setColor(0xFF0B0D10);
            c.drawRoundRect(px, py, px + pw, py + ph, 13 * d, 13 * d, p);
            int screen = mix(0xFF14181C, 0xFFF7FBFF, 0.08f + 0.92f * lit);
            p.setShader(new RadialGradient(w / 2, py + ph / 2, ph * 1.1f, (screen & 0xFFFFFF) | ((int) (120 * lit) << 24), screen & 0xFFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(w / 2, py + ph / 2, ph * 1.1f, p);
            p.setShader(null);
            p.setColor(screen);
            c.drawRoundRect(px + 4 * d, py + 4 * d, px + pw - 4 * d, py + ph, 10 * d, 10 * d, p);
            int pct = Math.max(2, Math.round(lit * 100));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Welcome.heavy());
            p.setTextSize(23 * d);
            p.setColor(lit > 0.45f ? 0xFF10151C : 0xFFF1F5F6);
            c.drawText(pct + " %", w / 2, py + 52 * d, p);
            p.setTypeface(Typeface.DEFAULT);
            p.setTextSize(11 * d);
            c.drawText("de brillo", w / 2, py + 68 * d, p);
            // the sun on top, to be grabbed
            p.setShader(new RadialGradient(x, y, r * 3, 0x99FFF3B0, 0x00FFF3B0, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r * 3, p);
            p.setShader(null);
            p.setColor(0xFFFFF1B8);
            c.drawCircle(x, y, r, p);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setTextSize(14 * d);
            p.setColor(0xFFFFFFFF);
            p.setShadowLayer(4 * d, 0, d, 0x80000000);
            c.drawText(lit < 0.12f ? "Cuarto oscuro" : lit < 0.45f ? "Luz de la casa" : lit < 0.8f ? "Junto a la ventana" : "A pleno sol", 16 * d, 26 * d, p);
            p.clearShadowLayer();
            c.restore();
        }
    }

    /** A finger slides down and the panel comes with it, again and again; or with your finger. */
    static final class PanelDemo extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final long t0 = System.nanoTime();
        float own = -1;
        PanelDemo(Context c) { super(c); setContentDescription("Demostración: el panel baja al deslizar"); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            getParent().requestDisallowInterceptTouchEvent(true);
            own = e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL ? -1 : Math.max(0, Math.min(1, e.getY() / (getHeight() * 0.8f)));
            invalidate();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), d = Welcome.dp(getContext(), 1), s = (System.nanoTime() - t0) / 1e9f % 4f;
            float k = own >= 0 ? own : !Backdrop.MOVES ? 1 : s < 0.6f ? 0 : s < 1.4f ? (s - 0.6f) / 0.8f : s < 3.2f ? 1 : s < 3.7f ? 1 - (s - 3.2f) / 0.5f : 0;
            k = k * k * (3 - 2 * k);
            Path card = new Path();
            card.addRoundRect(0, 0, w, hh, 20 * d, 20 * d, Path.Direction.CW);
            c.save();
            c.clipPath(card);
            p.setShader(new LinearGradient(0, 0, w, hh, 0xFF27405A, 0xFF1F5B4A, Shader.TileMode.CLAMP));
            c.drawPaint(p);
            p.setShader(null);
            float ph = hh - 26 * d, y = -ph + ph * k;
            p.setColor(0xF010151C);
            c.drawRoundRect(12 * d, y - 30 * d, w - 12 * d, y + ph, 22 * d, 22 * d, p);
            float size = 38 * d, gap = (w - 48 * d - size * 5) / 4;
            for (int i = 0; i < 5; i++) {
                float x = 24 * d + i * (size + gap), in = Math.max(0, Math.min(1, k * 1.8f - i * 0.14f));
                p.setColor(i == 0 || i == 3 ? 0xFFA9E7B5 : 0xFF2A3642);
                c.drawCircle(x + size / 2, y + 34 * d, size / 2 * in, p);
            }
            p.setColor(0xFF2A3642);
            c.drawRoundRect(24 * d, y + 66 * d, w - 24 * d, y + 80 * d, 7 * d, 7 * d, p);
            p.setColor(0xFFFFD98A);
            c.drawRoundRect(24 * d, y + 66 * d, 24 * d + (w - 48 * d) * (0.2f + 0.45f * k), y + 80 * d, 7 * d, 7 * d, p);
            for (int i = 0; i < 2; i++) {
                float ny = y + (92 + i * 34) * d;
                p.setColor(0xFF1B2530);
                c.drawRoundRect(24 * d, ny, w - 24 * d, ny + 28 * d, 10 * d, 10 * d, p);
                p.setColor(i == 0 ? 0xFF4ADE80 : 0xFF60A5FA);
                c.drawCircle(40 * d, ny + 14 * d, 7 * d, p);
                p.setColor(0x80FFFFFF);
                c.drawRoundRect(56 * d, ny + 8 * d, w * (i == 0 ? 0.62f : 0.5f), ny + 12 * d, 2 * d, 2 * d, p);
                p.setColor(0x40FFFFFF);
                c.drawRoundRect(56 * d, ny + 17 * d, w * (i == 0 ? 0.5f : 0.7f), ny + 21 * d, 2 * d, 2 * d, p);
            }
            if (own < 0 && s < 1.6f && Backdrop.MOVES) {
                p.setColor(0x66FFFFFF);
                c.drawCircle(w / 2, 10 * d + (hh - 30 * d) * k, 15 * d, p);
                p.setColor(0xCCFFFFFF);
                c.drawCircle(w / 2, 10 * d + (hh - 30 * d) * k, 8 * d, p);
            }
            c.restore();
            if (Backdrop.MOVES && isAttachedToWindow()) postInvalidateOnAnimation();
        }
    }
}
