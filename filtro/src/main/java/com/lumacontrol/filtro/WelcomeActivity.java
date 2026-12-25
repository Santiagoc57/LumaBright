package com.lumacontrol.filtro;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;
import java.util.*;

/** The first minutes of Luma Clean: see your photos, try the gesture without touching any of yours, choose what to clean. */
public class WelcomeActivity extends Welcome {
    static final int HELLO = 0, PHOTOS = 1, TRY = 2, WHERE = 3, DONE = 4;
    final int[] source = {0};

    @Override int pages() { return DONE + 1; }
    @Override int accent() { return 0xFFC99BFF; }
    @Override int ink() { return 0xFF26084A; }
    @Override boolean skippable(int p) { return true; }
    @Override Backdrop backdrop() { return new Rain(this); }
    @Override View make(int p) { return p == HELLO ? hello() : p == PHOTOS ? photos() : p == TRY ? tryIt() : p == WHERE ? where() : done(); }

    @Override protected void onCreate(android.os.Bundle b) { source[0] = Media.source(this); super.onCreate(b); }

    View hello() {
        next("Empezar", true, () -> show(PHOTOS));
        return cover("Luma Clean", new String[][]{{"🧹", "Saca la basura de WhatsApp y de la cámara"}, {"🔎", "Busca fotos por lo que se ve en ellas"}, {"🔒", "Todo pasa dentro de tu teléfono"}}, "Son 3 pasos. Nada se borra sin que tú digas.");
    }

    // ---------- the permission ----------
    static final String[] READ = Build.VERSION.SDK_INT >= 33 ? new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO} : new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    boolean sees() { return has(READ[0]); }
    boolean tells() { return Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS); }

    View photos() {
        View[] out = new View[1];
        LinearLayout in = page("Déjame verlas", "Las fotos no salen de aquí: la inteligencia vive en tu teléfono.", true, out);
        boolean see = sees();
        permit(in, "🖼️", "Tus fotos y videos", "Elige «Permitir todo», para poder encontrar las repetidas.", see, () -> ask(READ));
        permit(in, "🔔", "Avisarte", "Cuando termine de analizar, y un recuerdo cada noche si quieres.", tells(), () -> ask(Manifest.permission.POST_NOTIFICATIONS));
        watch = () -> "" + sees() + tells();
        if (see) {
            LinearLayout c = box(in);
            TextView n = text("…", 44, FG);
            n.setTypeface(heavy());
            c.addView(n);
            c.addView(text("fotos y videos tuyos para mirar", 15, SOFT));
            work.submit(() -> {
                int all = 0;
                try (android.database.Cursor q = getContentResolver().query(android.provider.MediaStore.Files.getContentUri("external"), new String[]{"_id"}, "media_type in (1,3)", null, null)) { if (q != null) all = q.getCount(); } catch (Exception ignored) { }
                int fa = all;
                h.post(() -> {
                    if (isDestroyed()) return;
                    android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(0, fa).setDuration(1100);
                    a.setInterpolator(new android.view.animation.DecelerateInterpolator(2));
                    a.addUpdateListener(x -> n.setText(many((int) x.getAnimatedValue())));
                    a.start();
                });
            });
        }
        next(see ? "Continuar" : "Seguir sin permiso", true, () -> show(TRY));
        return out[0];
    }

    static String many(int n) { return String.format(Locale.US, "%,d", n).replace(',', L.en ? ',' : '.'); }

    // ---------- the gesture ----------
    View tryIt() {
        View[] out = new View[1];
        LinearLayout in = page("Pruébalo", "Izquierda, a la papelera. Derecha, la guardas. Estas son de mentira.", false, out);
        in.setClipChildren(false);
        in.setClipToPadding(false);
        TextView said = text(" ", 15, SOFT);
        said.setGravity(android.view.Gravity.CENTER);
        Deck d = new Deck(this, (left, keep, trash) -> {
            said.setText(left > 0 ? "Quedan " + left : "Así de fácil: " + keep + (keep == 1 ? " guardada, " : " guardadas, ") + trash + " a la papelera");
            if (left == 0) { pop(said, 0); next("Entendido", true, () -> show(WHERE)); }
        });
        in.addView(d, new LinearLayout.LayoutParams(-1, 0, 1));
        in.addView(said, new LinearLayout.LayoutParams(-1, dp(34)));
        next("Continuar", true, () -> show(WHERE));
        return out[0];
    }

    // ---------- what to go through ----------
    View where() {
        View[] out = new View[1];
        LinearLayout in = page("¿Por dónde empezamos?", "Lo cambias cuando quieras.", true, out);
        Flow f = new Flow(this, dp(10));
        in.addView(f);
        one(f, new String[]{"💬  WhatsApp", "📷  Cámara", "📱  Todo el teléfono"}, source, () -> { });
        LinearLayout c = box(in);
        ((LinearLayout.LayoutParams) c.getLayoutParams()).topMargin = dp(20);
        c.addView(bold("Nada se pierde de una", 17, FG));
        TextView t = text("Lo que descartas va a la papelera y se puede recuperar por 30 días. Si tus fotos de la cámara están en Google Fotos, la copia de allá no se toca.", 14, SOFT);
        t.setPadding(0, dp(4), 0, 0);
        c.addView(t);
        next("Continuar", true, () -> {
            if (source[0] != Media.source(this)) { Media.prefs(this).edit().putInt("source", source[0]).apply(); new java.io.File(getFilesDir(), "found.json").delete(); }
            show(DONE);
        });
        return out[0];
    }

    // ---------- ready ----------
    View done() {
        Pass p = new Pass(this) {
            @Override void art(Canvas c, float l, float t, float w, float hh) {
                for (int i = 0; i < 5; i++) {
                    c.save();
                    c.translate(l + w * (0.14f + i * 0.18f), t + hh * (0.46f + (i % 2) * 0.1f));
                    c.rotate((i - 2) * 9);
                    photo(c, this.p, i, w * 0.27f, w * 0.34f);
                    c.restore();
                }
            }
        };
        p.brand = "LUMA FILTRO";
        p.kind = "GALERÍA LIMPIA";
        p.name = phone();
        p.accent = accent();
        p.colors = new int[]{0xFF6D3BC4, 0xFF9B3B78, 0xFF24103F};
        p.rows = new String[][]{{"Empieza por", Media.SOURCES[source[0]]}, {"Por revisar", sees() ? "Contando…" : "Falta el permiso"}};
        p.stub = new String[][]{{"Nube", "No"}, {"Desde", String.valueOf(java.time.LocalDate.now().getYear())}};
        if (sees()) work.submit(() -> {
            String s = "Todo al día";
            try {
                List<Media.Item> l = Media.pending(this, false);
                long by = 0;
                for (Media.Item i : l) by += i.size;
                if (!l.isEmpty()) s = many(l.size()) + " · " + Media.mb(by);
            } catch (Exception e) { s = "Listo para empezar"; }
            String fs = s;
            h.post(() -> { p.rows[1][1] = fs; p.invalidate(); });
        });
        return finale("Ya puedes limpiar", "Muévelo para verlo brillar y tira del talón para entrar", p, "Entrar", () -> sharePass(p, "Luma Clean"), null, null);
    }

    @Override void end() { leave(MainActivity.class); }

    // ---------- photos that are nobody's ----------
    static final int[][] LOOK = {{0xFF6BB7FF, 0xFFFFD6A5, 0xFF2F6B4F}, {0xFFFF8FB1, 0xFFFFC371, 0xFF7A3E9D}, {0xFF2E3D75, 0xFFE9875E, 0xFF2A1D33}, {0xFFB8F2E6, 0xFF5EC6B8, 0xFF1C6E7D}, {0xFFFDE68A, 0xFFFB923C, 0xFF9A3412}, {0xFFC7D2FE, 0xFF818CF8, 0xFF3730A3}};

    /** A little landscape, a portrait, a message or a meme, centred on 0,0. */
    static void photo(Canvas c, Paint p, int i, float w, float hh) {
        int[] k = LOOK[Math.floorMod(i, LOOK.length)];
        float l = -w / 2, t = -hh / 2, r = w * 0.09f;
        Path q = new Path();
        q.addRoundRect(l, t, l + w, t + hh, r, r, Path.Direction.CW);
        c.save();
        c.clipPath(q);
        p.setAlpha(255);
        p.setShader(new LinearGradient(0, t, 0, t + hh, k[0], k[1], Shader.TileMode.CLAMP));
        c.drawRect(l, t, l + w, t + hh, p);
        p.setShader(null);
        switch (Math.floorMod(i, 4)) {
            case 0:  // mountains
                p.setColor(0xF2FFFFFF);
                c.drawCircle(l + w * 0.72f, t + hh * 0.25f, w * 0.1f, p);
                for (int n = 0; n < 2; n++) {
                    Path m = new Path();
                    m.moveTo(l - w * 0.2f, t + hh);
                    m.lineTo(l + w * (0.25f + n * 0.4f), t + hh * (0.45f + n * 0.12f));
                    m.lineTo(l + w * (0.85f + n * 0.4f), t + hh);
                    m.close();
                    p.setColor(n == 0 ? k[2] : (k[2] & 0xFFFFFF) | 0xB3000000);
                    c.drawPath(m, p);
                }
                break;
            case 1:  // someone
                p.setColor(k[2]);
                c.drawCircle(0, t + hh * 0.42f, w * 0.18f, p);
                c.drawRoundRect(l + w * 0.18f, t + hh * 0.64f, l + w * 0.82f, t + hh * 1.3f, w * 0.3f, w * 0.3f, p);
                break;
            case 2:  // a «good morning»
                p.setColor(0xFFFFFFFF);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Welcome.heavy());
                p.setTextSize(w * 0.15f);
                c.drawText("Feliz", 0, t + hh * 0.42f, p);
                c.drawText("martes", 0, t + hh * 0.56f, p);
                p.setTextSize(w * 0.2f);
                c.drawText("🌹", 0, t + hh * 0.82f, p);
                p.setTextAlign(Paint.Align.LEFT);
                break;
            default:  // a screenshot
                p.setColor(0xFFF8FAFC);
                c.drawRect(l, t, l + w, t + hh, p);
                p.setColor(k[2]);
                c.drawRect(l, t, l + w, t + hh * 0.13f, p);
                for (int n = 0; n < 5; n++) {
                    boolean me = n % 2 == 1;
                    p.setColor(me ? k[1] : 0xFFE2E8F0);
                    float y = t + hh * (0.2f + n * 0.15f);
                    c.drawRoundRect(me ? l + w * 0.35f : l + w * 0.07f, y, me ? l + w * 0.93f : l + w * 0.6f, y + hh * 0.1f, w * 0.04f, w * 0.04f, p);
                }
        }
        c.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, w * 0.008f));
        p.setColor(0x40FFFFFF);
        c.drawPath(q, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Photos falling slowly; now and then one flies away. */
    static final class Rain extends Backdrop {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Rain(Context c) { super(c); }

        @Override void paint(Canvas c, int w, int hh, float s) {
            Random r = new Random(11);
            for (int i = 0; i < 13; i++) {
                float z = 0.55f + r.nextFloat() * 0.6f, pw = w * 0.3f * z, x = r.nextFloat() * w, sp = 0.028f + 0.03f * z, off = r.nextFloat(), rot = (r.nextFloat() - 0.5f) * 34;
                float turn = s * sp + off, k = turn % 1;
                int round = (int) turn;
                float y = -pw + (hh * 0.86f + pw * 2) * k, fly = (i + round) % 4 == 0 ? Math.max(0, (k - 0.34f) / 0.12f) : 0;
                if (fly > 1.6f) continue;
                c.save();
                c.translate(x + (i % 2 == 0 ? -1 : 1) * fly * fly * w * 0.9f, y);
                c.rotate(rot + (float) Math.sin(s * 0.7 + i) * 5 + fly * (i % 2 == 0 ? -40 : 40));
                photo(c, p, i + round, pw, pw * 1.28f);
                c.restore();
            }
            p.setColor(0xFF000000);  // the photos leave it half transparent
            p.setShader(new LinearGradient(0, 0, 0, hh * 0.7f, new int[]{0x33050506, 0x59050506, 0xFF050506}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hh, p);
            p.setShader(null);
        }
    }

    interface Gone { void gone(int left, int kept, int trashed); }

    /** A pile to swipe, just like the real one. */
    static final class Deck extends View {
        static final int N = 5;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Gone say;
        int at, kept, trashed;
        float dx, downX;
        boolean busy;
        android.animation.ValueAnimator an;

        Deck(Context c, Gone say) { super(c); this.say = say; setContentDescription("Pila de fotos de prueba: desliza a los lados"); }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!Backdrop.MOVES) return;
            // a hint of both sides
            an = android.animation.ValueAnimator.ofFloat(0, -0.16f, 0, 0.16f, 0).setDuration(1500);
            an.setStartDelay(700);
            an.addUpdateListener(x -> { dx = (float) x.getAnimatedValue() * getWidth(); invalidate(); });
            an.start();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (busy || at >= N) return true;
            getParent().requestDisallowInterceptTouchEvent(true);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: if (an != null) an.cancel(); downX = e.getX() - dx; return true;
                case MotionEvent.ACTION_MOVE: {
                    float was = dx, lim = getWidth() * 0.22f;
                    dx = e.getX() - downX;
                    if (Math.abs(was) < lim != Math.abs(dx) < lim) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    invalidate();
                    return true;
                }
                default: {
                    boolean go = Math.abs(dx) > getWidth() * 0.22f, right = dx > 0;
                    busy = go;
                    an = android.animation.ValueAnimator.ofFloat(dx, go ? (right ? 1.3f : -1.3f) * getWidth() : 0).setDuration(go ? 230 : 320);
                    if (!go) an.setInterpolator(new android.view.animation.OvershootInterpolator(1.8f));
                    an.addUpdateListener(x -> { dx = (float) x.getAnimatedValue(); invalidate(); });
                    if (go) an.addListener(new android.animation.AnimatorListenerAdapter() { @Override public void onAnimationEnd(android.animation.Animator x) {
                        at++; dx = 0; busy = false;
                        if (right) kept++; else trashed++;
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        say.gone(N - at, kept, trashed);
                        invalidate();
                    } });
                    an.start();
                    return true;
                }
            }
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), ph = Math.min(hh * 0.92f, w * 0.98f), pw = ph * 0.76f, away = Math.min(1, Math.abs(dx) / (w * 0.5f));
            if (at >= N) {
                p.setColor(0xFF16A34A);
                c.drawCircle(w / 2, hh / 2, w * 0.13f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeWidth(w * 0.022f);
                p.setColor(Color.WHITE);
                Path k = new Path();
                k.moveTo(w / 2 - w * 0.055f, hh / 2 + w * 0.005f);
                k.lineTo(w / 2 - w * 0.012f, hh / 2 + w * 0.047f);
                k.lineTo(w / 2 + w * 0.06f, hh / 2 - w * 0.045f);
                c.drawPath(k, p);
                p.setStyle(Paint.Style.FILL);
                return;
            }
            for (int i = Math.min(N - 1, at + 2); i >= at; i--) {
                float depth = i - at - (i > at ? away : 0), z = 1 - 0.06f * depth;
                c.save();
                c.translate(w / 2 + (i == at ? dx : 0), hh / 2 + depth * hh * 0.035f);
                if (i == at) c.rotate(dx / w * 16); else c.rotate((i % 2 == 0 ? 2.5f : -2.5f) * depth);
                c.scale(z, z);
                photo(c, p, i * 5 + 2, pw, ph);
                if (i == at && Math.abs(dx) > w * 0.04f) {
                    boolean right = dx > 0;
                    int a = (int) (255 * Math.min(1, Math.abs(dx) / (w * 0.22f)));
                    p.setColor(((int) (a * 0.35f) << 24) | (right ? 0x16A34A : 0xE11D48));
                    c.drawRoundRect(-pw / 2, -ph / 2, pw / 2, ph / 2, pw * 0.09f, pw * 0.09f, p);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTypeface(Welcome.heavy());
                    p.setTextSize(pw * 0.13f);
                    String s = right ? "GUARDAR" : "BASURA";
                    float tw = p.measureText(s);
                    p.setColor((a << 24) | (right ? 0x16A34A : 0xE11D48));
                    c.drawRoundRect(-tw / 2 - pw * 0.07f, -ph * 0.07f, tw / 2 + pw * 0.07f, ph * 0.075f, pw * 0.05f, pw * 0.05f, p);
                    p.setColor((a << 24) | 0xFFFFFF);
                    c.drawText(s, 0, ph * 0.035f, p);
                    p.setTextAlign(Paint.Align.LEFT);
                }
                c.restore();
            }
        }
    }
}
