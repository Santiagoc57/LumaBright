package com.lumacontrol.android;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The frame every Luma uses for its first minutes: pages that slide, a strip that fills, one big button and a pass with your name at the end. Each app only says what's in its pages. */
public abstract class Welcome extends Activity {
    static final int BG = 0xFF050506, FG = 0xFFF4F4F5, SOFT = 0xFFD4D4D8, DIM = 0xFFA1A1AA, PANEL = 0xE6141417, GOOD = 0xFF4ADE80, WRONG = 0xFFFCA5A5;

    final Handler h = new Handler(Looper.getMainLooper());
    final ExecutorService work = Executors.newFixedThreadPool(5);
    FrameLayout stage;
    Backdrop wall;
    Strip strip;
    ImageView back;
    TextView next, skip;
    int step = -1;
    Runnable onNext = () -> { };

    // ---------- what each app says ----------
    /** How many pages, the first and the last included. */
    abstract int pages();
    abstract View make(int page);
    abstract Backdrop backdrop();
    /** Its colour, and the one that reads on top of it. */
    abstract int accent();
    abstract int ink();
    abstract boolean skippable(int page);
    /** The big button of the last page, or «back» there. */
    abstract void end();

    // ---------- only once ----------
    static android.content.SharedPreferences once(Context c) { return c.getSharedPreferences("luma_welcome", MODE_PRIVATE); }

    /** Someone who has just installed it; whoever already used the app before this existed isn't bothered. */
    static boolean fresh(Context c) {
        String[] l = new java.io.File(c.getDataDir(), "shared_prefs").list();
        android.content.SharedPreferences p = once(c);
        if (p.contains("done")) return !p.getBoolean("done", true);
        boolean updated = false;
        try { android.content.pm.PackageInfo i = c.getPackageManager().getPackageInfo(c.getPackageName(), 0); updated = i.firstInstallTime != i.lastUpdateTime; } catch (Exception ignored) { }
        boolean now = !(updated && l != null && l.length > 0);
        p.edit().putBoolean("done", !now).apply();
        return now;
    }

    boolean firstTime() { return !once(this).getBoolean("done", true); }

    /** Out: to the app the first time, or back to where it was opened from. */
    void leave(Class<?> home) {
        boolean first = firstTime();
        once(this).edit().putBoolean("done", true).apply();
        if (first) startActivity(new Intent(this, home).putExtra("welcomed", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }

    // ---------- what the phone allows ----------
    /** What a page of permissions depends on: when you come back and it changed, the page shows it. */
    java.util.function.Supplier<String> watch;
    String watched = "";

    @Override protected void onResume() { super.onResume(); if (watch != null && !watch.get().equals(watched)) show(step); }

    boolean has(String permission) { return checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED; }

    /** Android stops asking after two times; then only its own screen can. */
    void ask(String... permissions) {
        android.content.SharedPreferences p = once(this);
        boolean closed = p.getBoolean("asked_" + permissions[0], false) && !shouldShowRequestPermissionRationale(permissions[0]);
        p.edit().putBoolean("asked_" + permissions[0], true).apply();
        if (closed) details(); else requestPermissions(permissions, 1);
    }

    void details() { open(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }

    void open(Intent i) { try { startActivity(i); } catch (Exception e) { toast("Tu teléfono no tiene esa pantalla. Búscala en Ajustes."); } }

    /** Apps that don't come from the store need one more step for the sensitive permissions. */
    void restricted(LinearLayout in) {
        if (android.os.Build.VERSION.SDK_INT < 33) return;
        LinearLayout c = box(in), more = column();
        more.setVisibility(View.GONE);
        link(c, "¿Android no te deja activarlo?", () -> { more.setVisibility(more.getVisibility() == View.GONE ? View.VISIBLE : View.GONE); rise(more, 0); });
        c.addView(more);
        more.addView(text("Pasa con las apps que no vienen de la Play Store. Se arregla una sola vez:\n\n1. Toca «Permitir» arriba y deja que Android diga que no.\n2. Vuelve y toca «Abrir los datos de la app».\n3. En el menú ⋮ elige «Permitir ajustes restringidos».\n4. Vuelve y toca «Permitir» otra vez.", 14, SOFT));
        link(more, "Abrir los datos de la app ›", this::details);
    }

    /** What you called your phone. */
    String phone() { String n = android.provider.Settings.Global.getString(getContentResolver(), "device_name"); return n == null || n.trim().isEmpty() ? android.os.Build.MODEL : n.replaceAll("\\s*\\(.*", "").trim(); }

    // ---------- the frame ----------
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        wall = backdrop();
        wall.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(wall, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout col = column();
        col.setClipChildren(false);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        // the bars and the keyboard push what you touch, not what's behind
        root.setOnApplyWindowInsetsListener((v, in) -> { col.setPadding(0, in.getSystemWindowInsetTop(), 0, in.getSystemWindowInsetBottom()); return in; });
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(16), dp(8), dp(12), dp(8));
        back = new ImageView(this);
        back.setImageDrawable(new Glyph(Glyph.BACK, FG));
        back.setBackground(line(round(0x991E1E22, dp(22)), 0x33FFFFFF));
        back.setPadding(dp(12), dp(12), dp(12), dp(12));
        back.setContentDescription("Atrás");
        back.setOnClickListener(v -> onBackPressed());
        top.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        strip = new Strip(this, Math.max(1, pages() - 2), accent());
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, dp(28), 1);
        sl.setMargins(0, 0, 0, 0);
        top.addView(strip, sl);
        skip = bold("Saltar", 14, SOFT);
        skip.setGravity(Gravity.CENTER);
        skip.setMinHeight(dp(48));
        skip.setMinWidth(dp(56));
        skip.setOnClickListener(v -> show(step + 1));
        top.addView(skip);
        col.addView(top);
        stage = new FrameLayout(this);
        stage.setClipChildren(false);
        col.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        next = bold("", 17, ink());
        next.setGravity(Gravity.CENTER);
        next.setMinHeight(dp(56));
        next.setOnClickListener(v -> { if (next.isEnabled()) { tap(v); onNext.run(); } });
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.setMargins(dp(20), dp(8), dp(20), dp(20));
        col.addView(next, nl);
        setContentView(root);
        // on a dark page the clock and the buttons go in white, also in the apps that are light
        View deco = getWindow().getDecorView();
        deco.setSystemUiVisibility(deco.getSystemUiVisibility() & ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
        if (android.os.Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        show(b != null ? b.getInt("step", 0) : first());
    }

    /** Where it starts when it isn't coming back from a rotation. */
    int first() { return 0; }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("step", step); }

    @Override protected void onDestroy() { work.shutdownNow(); h.removeCallbacksAndMessages(null); super.onDestroy(); }

    @Override public void onBackPressed() { if (step == pages() - 1) end(); else if (step > 0) show(step - 1); else super.onBackPressed(); }

    void hideKeys() { ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(stage.getWindowToken(), 0); }

    void show(int to) {
        int dir = to >= step ? 1 : -1, last = pages() - 1;
        boolean same = to == step;
        step = Math.max(0, Math.min(last, to));
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(stage.getWindowToken(), 0);
        View old = stage.getChildCount() > 0 ? stage.getChildAt(stage.getChildCount() - 1) : null;
        for (int i = stage.getChildCount() - 2; i >= 0; i--) stage.removeViewAt(i);
        watch = null;
        View page = make(step);
        watched = watch == null ? "" : watch.get();
        stage.addView(page, new FrameLayout.LayoutParams(-1, -1));
        if (old != null) {
            float w = getResources().getDisplayMetrics().widthPixels;
            old.setEnabled(false);
            old.animate().translationX(same ? 0 : -dir * w * 0.3f).alpha(0).setStartDelay(0).setDuration(220).withEndAction(() -> stage.removeView(old));
            if (!same) {
                page.setTranslationX(dir * w * 0.5f);
                page.animate().translationX(0).setDuration(400).setInterpolator(new DecelerateInterpolator(2.2f));
            }
        }
        LinearLayout in = page.findViewWithTag("in");
        for (int i = 0; in != null && i < in.getChildCount(); i++) rise(in.getChildAt(i), 60 + i * 55);
        boolean mid = step > 0 && step < last;
        back.setVisibility(mid ? View.VISIBLE : View.INVISIBLE);
        strip.animate().alpha(mid ? 1 : 0).setDuration(250);
        strip.to(step);
        skip.setVisibility(mid && skippable(step) ? View.VISIBLE : View.INVISIBLE);
        wall.page(step, last);
    }

    void next(String name, boolean on, Runnable go) {
        next.setText(name);
        next.setEnabled(on);
        next.setTextColor(on ? ink() : DIM);
        next.setBackground(round(on ? accent() : 0xFF2A2A2F, dp(28)));
        onNext = go;
    }

    // ---------- pieces for the pages ----------
    int dp(float v) { return dp(this, v); }
    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    static GradientDrawable round(int color, float r) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(r); return d; }
    GradientDrawable line(GradientDrawable d, int color) { d.setStroke(dp(1), color); return d; }
    /** The lettering of the titles. */
    Typeface face() { return heavy(); }
    static Typeface heavy() { return Typeface.create("sans-serif-black", Typeface.NORMAL); }

    LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }

    TextView text(String s, float sp, int color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setLineSpacing(0, 1.12f); return t; }

    TextView bold(String s, float sp, int color) { TextView t = text(s, sp, color); t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); return t; }

    /** The first page: the name big at the bottom, over what moves behind. */
    View cover(String name, String[][] what, String foot) {
        LinearLayout in = column();
        in.setGravity(Gravity.BOTTOM);
        in.setPadding(dp(24), 0, dp(24), dp(12));
        in.setTag("in");
        in.addView(bold("Hola, esto es", 17, accent()));
        TextView n = text(name, 52, FG);
        n.setTypeface(face());
        n.setLetterSpacing(-0.04f);
        n.setLineSpacing(0, 0.95f);
        in.addView(n);
        for (String[] w : what) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(12), 0, 0);
            r.addView(text(w[0], 22, FG));
            TextView t = text(w[1], 16, FG);
            t.setPadding(dp(14), 0, 0, 0);
            r.addView(t);
            in.addView(r);
        }
        TextView f = text(foot, 13, DIM);
        f.setPadding(0, dp(16), 0, 0);
        in.addView(f);
        return in;
    }

    /** A page with its title and explanation; out[0] is what to return. */
    LinearLayout page(String title, String what, boolean scroll, View[] out) {
        LinearLayout in = column();
        in.setPadding(dp(20), dp(12), dp(20), dp(12));
        in.setTag("in");
        TextView t = text(title, 34, FG);
        t.setTypeface(face());
        t.setLetterSpacing(-0.03f);
        t.setLineSpacing(0, 0.98f);
        in.addView(t);
        TextView w = text(what, 16, SOFT);
        w.setPadding(0, dp(8), 0, dp(18));
        in.addView(w);
        if (scroll) { ScrollView sv = new ScrollView(this); sv.setVerticalScrollBarEnabled(false); sv.addView(in); sv.setVerticalFadingEdgeEnabled(true); sv.setFadingEdgeLength(dp(28)); FrameLayout keep = new FrameLayout(this); keep.addView(sv, new FrameLayout.LayoutParams(-1, -1)); out[0] = keep; } else out[0] = in;
        return in;
    }

    LinearLayout box(LinearLayout to) {
        LinearLayout c = column();
        c.setBackground(round(PANEL, dp(20)));
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        to.addView(c, lp);
        return c;
    }

    TextView link(LinearLayout to, String s, Runnable go) {
        TextView t = bold(s, 15, accent());
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(48));
        t.setOnClickListener(v -> go.run());
        to.addView(t);
        return t;
    }

    /** Something the phone has to allow: why it's needed, a switch-like button, and a check once it's given. */
    LinearLayout permit(LinearLayout to, String icon, String name, String why, boolean on, Runnable ask) {
        LinearLayout c = box(to), r = new LinearLayout(this), t = column();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(text(icon, 26, FG));
        t.setPadding(dp(14), 0, dp(12), 0);
        t.addView(bold(name, 17, FG));
        t.addView(text(why, 14, DIM));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (on) {
            ImageView k = check(36);
            r.addView(k, new LinearLayout.LayoutParams(dp(36), dp(36)));
            pop(k, 250);
        } else {
            TextView b = bold("Permitir", 14, ink());
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(16), 0, dp(16), 0);
            b.setMinHeight(dp(44));
            b.setBackground(round(accent(), dp(22)));
            b.setOnClickListener(v -> { tap(v); ask.run(); });
            r.addView(b);
        }
        c.addView(r);
        return c;
    }

    ImageView check(int size) {
        ImageView k = new ImageView(this);
        k.setImageDrawable(new Glyph(Glyph.CHECK, Color.WHITE));
        k.setBackground(round(0xFF16A34A, dp(size / 2f)));
        int p = dp(size * 0.26f);
        k.setPadding(p, p, p, p);
        return k;
    }

    EditText field(LinearLayout to, String hint, boolean secret) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTextColor(FG);
        e.setHintTextColor(0xFF8A8A93);
        e.setHint(hint);
        e.setBackground(line(round(0xFF0C0C0E, dp(24)), 0x40FFFFFF));
        e.setPadding(dp(18), 0, dp(18), 0);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        if (secret) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.topMargin = dp(10);
        to.addView(e, lp);
        return e;
    }

    TextView state(LinearLayout to) { TextView t = text("", 14, SOFT); t.setPadding(0, dp(6), 0, dp(4)); to.addView(t); return t; }

    void say(TextView t, String s, int color) { if (t == null) return; t.setVisibility(View.VISIBLE); t.setText(s); t.setTextColor(color); rise(t, 0); }

    void chip(TextView c, boolean on) {
        GradientDrawable d = round(on ? accent() : 0xE61E1E22, dp(24));
        c.setBackground(on ? d : line(d, 0x33FFFFFF));
        c.setTextColor(on ? ink() : FG);
        c.setSelected(on);
    }

    /** Chips to pick from; «chosen» is changed with each tap. */
    <T> void chips(Flow f, List<T> ids, List<String> names, Set<T> chosen, Runnable changed) {
        for (int i = 0; i < ids.size(); i++) {
            T id = ids.get(i);
            TextView c = bold(names.get(i), 16, FG);
            c.setPadding(dp(16), dp(12), dp(18), dp(12));
            chip(c, chosen.contains(id));
            c.setOnClickListener(v -> { if (!chosen.remove(id)) chosen.add(id); chip(c, chosen.contains(id)); tap(c); changed.run(); });
            f.addView(c);
            pop(c, 140 + i * 26);
        }
    }

    /** Chips where only one is chosen. */
    void one(Flow f, String[] names, int[] on, Runnable changed) {
        for (int i = 0; i < names.length; i++) {
            int k = i;
            TextView c = bold(names[i], 16, FG);
            c.setPadding(dp(16), dp(12), dp(18), dp(12));
            chip(c, on[0] == i);
            c.setOnClickListener(v -> { on[0] = k; for (int j = 0; j < f.getChildCount(); j++) chip((TextView) f.getChildAt(j), j == k); tap(c); changed.run(); });
            f.addView(c);
            pop(c, 140 + i * 40);
        }
    }

    TextView label(LinearLayout to, String s) { TextView t = bold(s, 17, FG); t.setPadding(0, dp(10), 0, dp(10)); to.addView(t); return t; }

    void web(String url) { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { toast("No hay un navegador para abrirla"); } }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    static void rise(View v, int delay) {
        v.setAlpha(0);
        v.setTranslationY(dp(v.getContext(), 28));
        v.animate().alpha(1).translationY(0).setStartDelay(delay).setDuration(400).setInterpolator(new DecelerateInterpolator(1.8f));
    }

    static void pop(View v, int delay) {
        v.setScaleX(0);
        v.setScaleY(0);
        v.animate().scaleX(1).scaleY(1).setStartDelay(delay).setDuration(420).setInterpolator(new OvershootInterpolator(2.2f));
    }

    static void tap(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        v.setScaleX(0.93f);
        v.setScaleY(0.93f);
        v.animate().scaleX(1).scaleY(1).setStartDelay(0).setDuration(260).setInterpolator(new OvershootInterpolator(3f));
    }

    /** The last page: the pass comes out of its slot, shines when the phone moves and can be shared. */
    View finale(String title, String what, Pass pass, String action, Runnable share, Runnable extra, String extraName) {
        FrameLayout f = new FrameLayout(this);
        LinearLayout in = column();
        in.setGravity(Gravity.CENTER_HORIZONTAL);
        in.setPadding(dp(24), 0, dp(24), 0);
        TextView t = text(title, 30, FG);
        t.setTypeface(face());
        t.setLetterSpacing(-0.03f);
        t.setGravity(Gravity.CENTER);
        in.addView(t);
        TextView w = text(what, 15, SOFT);
        w.setGravity(Gravity.CENTER);
        w.setPadding(0, dp(4), 0, dp(12));
        in.addView(w);
        FrameLayout out = new FrameLayout(this);
        // the stub falls out of its place
        for (ViewGroup g : new ViewGroup[]{f, in, out}) g.setClipChildren(false);
        in.addView(out, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-1, -1);
        pl.topMargin = dp(8);
        out.addView(pass, pl);
        View slot = new View(this);
        slot.setBackground(line(round(0xFF000000, dp(5)), 0x55FFFFFF));
        out.addView(slot, new FrameLayout.LayoutParams(-1, dp(10), Gravity.TOP));
        LinearLayout links = new LinearLayout(this);
        links.setGravity(Gravity.CENTER);
        if (share != null) { TextView s = link(links, "Compartir", share); s.setPadding(dp(16), 0, dp(16), 0); }
        if (extra != null) { TextView s = link(links, extraName, extra); s.setPadding(dp(16), 0, dp(16), 0); }
        in.addView(links);
        rise(t, 0);
        rise(w, 80);
        rise(links, 1700);
        f.addView(in, new FrameLayout.LayoutParams(-1, -1));
        f.addView(new Confetti(this, accent(), 1.5f), new FrameLayout.LayoutParams(-1, -1));
        pass.print(() -> slot.animate().alpha(0).scaleX(0.6f).setStartDelay(120).setDuration(280));
        pass.torn = this::end;
        next(action, true, pass::rip);
        return f;
    }

    /** The pass as an image, to any app. */
    void sharePass(Pass p, String foot) {
        toast("Preparando la imagen…");
        work.submit(() -> {
            try {
                Bitmap b = p.picture(foot);
                java.io.File dir = new java.io.File(getCacheDir(), "share"), f = new java.io.File(dir, "pase.png");
                dir.mkdirs();
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
                Uri u = Uri.parse("content://" + authority() + "/pase.png");
                Intent i = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(android.content.ClipData.newRawUri("", u));
                h.post(() -> { if (!isDestroyed()) startActivity(Intent.createChooser(i, "Compartir")); });
            } catch (Exception | OutOfMemoryError e) { h.post(() -> toast("No se pudo crear la imagen")); }
        });
    }

    String authority() { return getPackageName() + ".share"; }

    // ---------- drawn pieces ----------
    /** What lives behind the pages. */
    static abstract class Backdrop extends View {
        static final boolean MOVES = ValueAnimator.areAnimatorsEnabled();
        final long t0 = System.nanoTime();
        /** 0 on the first page, 1 on the others: the pages need calm behind. */
        float dim;
        ValueAnimator an;

        Backdrop(Context c) { super(c); }

        float secs() { return MOVES ? (System.nanoTime() - t0) / 1e9f : 0; }

        void page(int p, int last) {
            if (an != null) an.cancel();
            an = ValueAnimator.ofFloat(dim, p == 0 ? 0 : 1).setDuration(500);
            an.addUpdateListener(x -> { dim = (float) x.getAnimatedValue(); invalidate(); });
            an.start();
        }

        abstract void paint(Canvas c, int w, int h, float s);

        @Override protected void onDraw(Canvas c) {
            if (dim < 0.99f) paint(c, getWidth(), getHeight(), secs());
            c.drawColor(((int) (dim * 255) << 24) | (BG & 0xFFFFFF));
            if (MOVES && dim < 0.99f && isAttachedToWindow()) postInvalidateOnAnimation();
        }
    }

    /** Progress as a strip of little coupons, one per page. */
    static final class Strip extends View {
        final int n, color;
        float at;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Strip(Context c, int n, int color) { super(c); this.n = n; this.color = color; }

        void to(int step) {
            setContentDescription("Paso " + Math.max(1, Math.min(n, step)) + " de " + n);
            ValueAnimator a = ValueAnimator.ofFloat(at, Math.min(n, step)).setDuration(450);
            a.setInterpolator(new DecelerateInterpolator());
            a.addUpdateListener(x -> { at = (float) x.getAnimatedValue(); invalidate(); });
            a.start();
        }

        @Override protected void onDraw(Canvas c) {
            float gap = dp(getContext(), 5), hh = dp(getContext(), 6), room = hh * 2.4f, w = (getWidth() - room * 2 - gap * (n - 1)) / n, y = (getHeight() - hh) / 2f;
            for (int i = 0; i < n; i++) {
                float x = room + i * (w + gap), k = Math.max(0, Math.min(1, at - i));
                p.setColor(0x3DFFFFFF);
                c.drawRoundRect(x, y, x + w, y + hh, hh / 2, hh / 2, p);
                if (k <= 0) continue;
                p.setColor(color);
                c.drawRoundRect(x, y, x + Math.max(hh, w * k), y + hh, hh / 2, hh / 2, p);
                if (at > i + 1 || at <= i) continue;
                float tip = x + Math.max(hh, w * k) - hh / 2, cy = getHeight() / 2f;
                p.setShader(new RadialGradient(tip, cy, hh * 2.4f, (color & 0xFFFFFF) | 0xB3000000, color & 0xFFFFFF, Shader.TileMode.CLAMP));
                c.drawCircle(tip, cy, hh * 2.4f, p);
                p.setShader(null);
                p.setColor(0xFFFFFFFF);
                c.drawCircle(tip, cy, hh * 0.32f, p);
            }
        }
    }

    /** Back arrow, check and heart, drawn, so every app has the same ones. */
    static final class Glyph extends android.graphics.drawable.Drawable {
        static final int BACK = 0, CHECK = 1, HEART = 2, NEXT = 3;
        final int kind;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(int kind, int color) { this.kind = kind; p.setColor(color); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setStyle(kind == HEART ? Paint.Style.FILL : Paint.Style.STROKE); }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height());
            c.save();
            c.translate(b.exactCenterX() - s / 2, b.exactCenterY() - s / 2);
            c.scale(s, s);
            p.setStrokeWidth(kind == CHECK ? 0.15f : 0.11f);
            Path d = new Path();
            if (kind == BACK) { d.moveTo(0.92f, 0.5f); d.lineTo(0.1f, 0.5f); d.moveTo(0.45f, 0.13f); d.lineTo(0.1f, 0.5f); d.lineTo(0.45f, 0.87f); }
            else if (kind == NEXT) { d.moveTo(0.35f, 0.15f); d.lineTo(0.7f, 0.5f); d.lineTo(0.35f, 0.85f); }
            else if (kind == CHECK) { d.moveTo(0.1f, 0.53f); d.lineTo(0.38f, 0.82f); d.lineTo(0.92f, 0.2f); }
            else { d.moveTo(0.5f, 0.92f); d.cubicTo(-0.25f, 0.42f, 0.1f, -0.08f, 0.5f, 0.26f); d.cubicTo(0.9f, -0.08f, 1.25f, 0.42f, 0.5f, 0.92f); d.close(); }
            c.drawPath(d, p);
            c.restore();
        }

        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Children one after another, down a line when they don't fit. */
    static final class Flow extends ViewGroup {
        final int gap;
        Flow(Context c, int gap) { super(c); this.gap = gap; setClipChildren(false); }

        int place(int w, boolean put) {
            int x = 0, y = 0, row = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (x > 0 && x + v.getMeasuredWidth() > w) { x = 0; y += row + gap; row = 0; }
                if (put) v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
                x += v.getMeasuredWidth() + gap;
                row = Math.max(row, v.getMeasuredHeight());
            }
            return y + row;
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
            setMeasuredDimension(w, Math.max(getSuggestedMinimumHeight(), place(w, false)));
        }

        @Override protected void onLayout(boolean c, int l, int t, int r, int b) { place(r - l, true); }
    }

    /** A pass with your name: a ticket with its stub. The light follows the phone (or your finger). */
    static class Pass extends View implements SensorEventListener {
        String brand = "", kind = "", name = "", code = "";
        String[][] rows = {}, stub = {};
        Bitmap[] pics = {};
        int[] colors = {0xFF166534, 0xFF052E16};
        int accent = 0xFF22C55E;
        Typeface face = heavy();
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float tx, ty, gx, gy;
        float[] zero;
        boolean finger, pulling, gone;
        float downY, pull, cutY = Float.MAX_VALUE, edge;
        /** Once the stub is torn off. */
        Runnable torn = () -> { };
        SensorManager sm;

        Pass(Context c) { super(c); setCameraDistance(9000 * c.getResources().getDisplayMetrics().density); }

        /** Comes down from the slot in little pulls, like a printer. */
        void print(Runnable done) {
            setAlpha(0);
            post(() -> {
                setAlpha(1);
                if (!ValueAnimator.areAnimatorsEnabled()) { done.run(); return; }
                int hh = getHeight();
                ValueAnimator a = ValueAnimator.ofFloat(0, 1).setDuration(1500);
                a.setStartDelay(300);
                a.setInterpolator(x -> { float k = x * 7, f = (float) Math.floor(k); float in = Math.min(1, (k - f) * 1.7f); return Math.min(1, (f + in * in * (3 - 2 * in)) / 7); });
                int[] tick = {-1};
                float[] y = {-hh};
                setTranslationY(-hh);
                setClipBounds(new Rect(0, hh, getWidth(), hh * 2));
                a.addUpdateListener(v -> {
                    y[0] = -hh * (1 - (float) v.getAnimatedValue());
                    setTranslationY(y[0]);
                    setClipBounds(new Rect(0, (int) -y[0], getWidth(), hh * 2));
                    int t = (int) (v.getAnimatedFraction() * 7);
                    if (t != tick[0]) { tick[0] = t; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
                });
                a.addListener(new android.animation.AnimatorListenerAdapter() { @Override public void onAnimationEnd(android.animation.Animator x) { setTranslationY(0); setClipBounds(null); done.run(); listen(); hint(); } });
                a.start();
            });
        }

        void listen() {
            if (sm != null || !isAttachedToWindow()) return;
            sm = (SensorManager) getContext().getSystemService(Context.SENSOR_SERVICE);
            Sensor s = sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
            if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
        }

        @Override protected void onDetachedFromWindow() { if (sm != null) sm.unregisterListener(this); sm = null; super.onDetachedFromWindow(); }
        @Override public void onAccuracyChanged(Sensor s, int a) { }

        @Override public void onSensorChanged(SensorEvent e) {
            if (zero == null) zero = e.values.clone();
            // «straight» is how you're holding it, and it catches up if you change your posture
            for (int i = 0; i < 3; i++) zero[i] += (e.values[i] - zero[i]) * 0.004f;
            gx = Math.max(-1, Math.min(1, (e.values[0] - zero[0]) / 3f));
            gy = Math.max(-1, Math.min(1, (e.values[1] - zero[1]) / 3f));
            if (!finger) lean(gx, gy, 0.14f);
        }

        void lean(float x, float y, float k) {
            float nx = tx + (x - tx) * k, ny = ty + (y - ty) * k;
            if (Math.abs(nx - tx) + Math.abs(ny - ty) < 0.0008f) return;
            tx = nx;
            ty = ny;
            setRotationY(-tx * 14);
            setRotationX(ty * 10);
            invalidate();
        }

        /** The stub gives a little by itself, so you know it comes off. */
        void hint() {
            ValueAnimator a = ValueAnimator.ofFloat(0, 1, 0, 0.6f, 0).setDuration(900);
            a.setStartDelay(500);
            a.addUpdateListener(v -> { if (!pulling && !gone) { pull = (float) v.getAnimatedValue() * dp(getContext(), 9); invalidate(); } });
            a.start();
        }

        /** Torn along the dots: it falls, and you're in. */
        void rip() {
            if (gone) return;
            gone = true;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            if (!ValueAnimator.areAnimatorsEnabled()) { torn.run(); return; }
            float from = pull, to = getHeight() * 0.7f;
            ValueAnimator a = ValueAnimator.ofFloat(0, 1).setDuration(520);
            a.addUpdateListener(v -> { float k = (float) v.getAnimatedValue(); pull = from + (to - from) * k * k; edge = k; invalidate(); });
            a.addListener(new android.animation.AnimatorListenerAdapter() { @Override public void onAnimationEnd(android.animation.Animator x) { torn.run(); } });
            a.start();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (gone) return true;
            if (a == MotionEvent.ACTION_DOWN) { pulling = e.getY() > cutY; downY = e.getY(); }
            if (pulling) {
                getParent().requestDisallowInterceptTouchEvent(true);
                if (a == MotionEvent.ACTION_MOVE) {
                    // it holds on until it doesn't
                    float d = Math.max(0, e.getY() - downY), was = pull, most = dp(getContext(), 34);
                    pull = most * (1 - (float) Math.exp(-d / (most * 1.8f)));
                    if ((int) (pull / dp(getContext(), 6)) != (int) (was / dp(getContext(), 6))) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    invalidate();
                    if (d > dp(getContext(), 90)) { pulling = false; rip(); }
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    pulling = false;
                    ValueAnimator b = ValueAnimator.ofFloat(pull, 0).setDuration(300);
                    b.setInterpolator(new OvershootInterpolator(2f));
                    b.addUpdateListener(v -> { if (!gone) { pull = (float) v.getAnimatedValue(); invalidate(); } });
                    b.start();
                }
                return true;
            }
            finger = a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE;
            if (finger) { getParent().requestDisallowInterceptTouchEvent(true); lean(Math.max(-1, Math.min(1, 1 - 2 * e.getX() / getWidth())), Math.max(-1, Math.min(1, 1 - 2 * e.getY() / getHeight())), 0.3f); }
            else if (sm == null) animate().rotationX(0).rotationY(0).setDuration(300);
            return true;
        }

        @Override protected synchronized void onDraw(Canvas c) {
            int w = getWidth(), hh = getHeight();
            if (pull <= 0 || cutY > hh) { paint(c, w, hh, true); cutY = cutOf(w, hh); return; }
            c.save();
            c.clipRect(0, 0, w, cutY);
            paint(c, w, hh, true);
            c.restore();
            if (edge > 0) c.saveLayerAlpha(-w, 0, w * 2, hh * 3, (int) (255 * (1 - edge * edge))); else c.save();
            c.translate(0, pull);
            c.rotate(pull / dp(getContext(), 14), w * 0.1f, cutY);
            c.clipRect(0, cutY, w, hh);
            paint(c, w, hh, true);
            c.restore();
        }

        /** Where the dots are. */
        static float cutOf(int vw, int vh) { float w = Math.min(vw * 0.94f, vh * 0.66f); return Math.min(vh - vw * 0.02f, w * 1.62f) * 0.77f; }

        void words(Canvas c, String s, float x, float y, float size, int color, Typeface f, float max) {
            p.setTypeface(f);
            p.setTextSize(size);
            p.setColor(color);
            while (p.measureText(s) > max && p.getTextSize() > size * 0.55f) p.setTextSize(p.getTextSize() * 0.94f);
            c.drawText(android.text.TextUtils.ellipsize(s, new android.text.TextPaint(p), max, android.text.TextUtils.TruncateAt.END).toString(), x, y, p);
        }

        void paint(Canvas c, int vw, int vh, boolean light) {
            float w = Math.min(vw * 0.94f, vh * 0.66f), hh = Math.min(vh - vw * 0.02f, w * 1.62f), l = (vw - w) / 2, t = 0, u = w / 100, cut = t + hh * 0.77f, notch = u * 4.4f;
            Path card = new Path(), holes = new Path();
            card.addRoundRect(l, t, l + w, t + hh, u * 6, u * 6, Path.Direction.CW);
            holes.addCircle(l, cut, notch, Path.Direction.CW);
            holes.addCircle(l + w, cut, notch, Path.Direction.CW);
            card.op(holes, Path.Op.DIFFERENCE);
            c.save();
            c.clipPath(card);
            p.setShader(new LinearGradient(l, t, l + w, t + hh, colors, null, Shader.TileMode.CLAMP));
            c.drawPaint(p);
            p.setShader(null);
            float art = hh * 0.36f;
            // it fades into the card, whatever its colours are there
            c.saveLayer(l, t, l + w, t + art, null);
            art(c, l, t, w, art);
            p.setShader(new LinearGradient(0, t + art * 0.45f, 0, t + art * 0.97f, 0xFF000000, 0, Shader.TileMode.CLAMP));
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            c.drawRect(l, t, l + w, t + art, p);
            p.setXfermode(null);
            p.setShader(null);
            c.restore();
            Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD), bold = face;
            float x = l + u * 7, in = w - u * 14;
            p.setTypeface(mono);
            p.setTextSize(u * 3.6f);
            float kw = p.measureText(kind);
            p.setColor(0xCC000000);
            c.drawRoundRect(x - u * 2, t + u * 5, x + u * 2 + kw, t + u * 11.5f, u * 3.2f, u * 3.2f, p);
            words(c, kind, x, t + u * 9.5f, u * 3.6f, 0xFFFFFFFF, mono, in);
            words(c, brand, x, t + art + u * 2, u * 4.2f, accent, mono, in);
            words(c, name, x, t + art + u * 14, u * 12, 0xFFFFFFFF, bold, in);
            float y = t + art + u * 24, rh = (cut - u * 5 - y) / Math.max(1, rows.length);
            for (String[] r : rows) {
                words(c, r[0].toUpperCase(Locale.ROOT), x, y, u * 3.2f, 0xB3FFFFFF, mono, in);
                words(c, r[1], x, y + u * 6.4f, u * 5.4f, 0xFFFFFFFF, Typeface.create("sans-serif-medium", Typeface.NORMAL), in);
                y += rh;
            }
            p.setColor(0x8CFFFFFF);
            p.setStrokeWidth(u * 0.6f);
            p.setPathEffect(new DashPathEffect(new float[]{u * 2, u * 2}, 0));
            p.setStyle(Paint.Style.STROKE);
            c.drawLine(l + notch * 1.6f, cut, l + w - notch * 1.6f, cut, p);
            p.setStyle(Paint.Style.FILL);
            p.setPathEffect(null);
            float sx = x, sy = cut + (t + hh - cut) * 0.36f;
            for (String[] s : stub) {
                words(c, s[0].toUpperCase(Locale.ROOT), sx, sy, u * 3, 0xB3FFFFFF, mono, in * 0.3f);
                words(c, s[1], sx, sy + u * 7, u * 5.6f, 0xFFFFFFFF, bold, in * 0.3f);
                sx += in * 0.32f;
            }
            // the bars are your name's own
            Random r = new Random((name + code).hashCode());
            float bx = l + w - u * 7 - in * 0.33f, end = l + w - u * 7;
            p.setColor(0xFFFFFFFF);
            while (bx < end) { float bw = u * (0.5f + r.nextInt(3) * 0.45f); if (bx + bw <= end) c.drawRect(bx, cut + u * 6, bx + bw, t + hh - u * 7, p); bx += bw + u * (0.6f + r.nextInt(2) * 0.5f); }
            if (light) {
                // foil: a rainbow that slides, and a shine on top
                float k = tx * 0.9f + ty * 0.5f;
                p.setShader(new LinearGradient(l + w * (k - 0.6f), t, l + w * (k + 1.1f), t + hh, new int[]{0x00FFFFFF, 0x22FF6BD6, 0x2E6BE4FF, 0x26B8FF6B, 0x22FFD76B, 0x00FFFFFF}, null, Shader.TileMode.MIRROR));
                c.drawRect(l, t, l + w, t + hh, p);
                float gxp = l + w * (0.5f + tx * 0.8f), gyp = t + hh * (0.25f - ty * 0.6f);
                p.setShader(new RadialGradient(gxp, gyp, w * 0.7f, 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                c.drawRect(l, t, l + w, t + hh, p);
                p.setShader(null);
            }
            c.restore();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, u * 0.35f));
            p.setColor(0x4DFFFFFF);
            c.drawPath(card, p);
            p.setStyle(Paint.Style.FILL);
        }

        /** The picture on top: a fan of covers, unless the app draws something else. */
        void art(Canvas c, float l, float t, float w, float hh) {
            int n = Math.min(5, pics.length);
            float pw = w * 0.32f, ph = pw * 1.5f;
            for (int o = n / 2; o >= 0; o--) for (int side = o == 0 ? 1 : -1; side <= 1; side += 2) {
                int i = n / 2 + side * o;
                if (i < 0 || i >= n || pics[i] == null) continue;
                c.save();
                c.translate(l + w / 2 + side * o * pw * 0.62f, t + hh * 0.5f + o * ph * 0.08f);
                c.rotate(side * o * 9);
                Path q = new Path();
                q.addRoundRect(-pw / 2, -ph / 2, pw / 2, ph / 2, pw * 0.07f, pw * 0.07f, Path.Direction.CW);
                c.clipPath(q);
                p.setColor(0xFFFFFFFF);
                c.drawBitmap(pics[i], null, new RectF(-pw / 2, -ph / 2, pw / 2, ph / 2), p);
                c.drawColor(((o * 40) << 24));
                c.restore();
            }
        }

        /** As an image for stories. */
        synchronized Bitmap picture(String foot) {
            Bitmap b = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            p.setShader(new LinearGradient(0, 0, 0, 1920, new int[]{colors[colors.length - 1], 0xFF050506}, null, Shader.TileMode.CLAMP));
            c.drawPaint(p);
            p.setShader(null);
            c.save();
            c.translate(90, 200);
            float kx = tx, ky = ty;
            tx = 0.25f;
            ty = 0.1f;
            paint(c, 900, 1420, true);
            tx = kx;
            ty = ky;
            c.restore();
            p.setTextAlign(Paint.Align.CENTER);
            words(c, foot, 540, 1780, 40, 0xCCFFFFFF, Typeface.create("sans-serif-medium", Typeface.NORMAL), 900);
            p.setTextAlign(Paint.Align.LEFT);
            return b;
        }
    }

    /** A handful of colours falling once. */
    static final class Confetti extends View {
        final float[][] b = new float[90][];
        final int[] col;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final long t0;

        Confetti(Context c, int accent, float after) {
            super(c);
            col = new int[]{accent, 0xFFFBBF24, 0xFFE11D48, 0xFF38BDF8, 0xFFA78BFA, 0xFFF4F4F5};
            t0 = System.nanoTime() + (long) (after * 1e9);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            Random r = new Random();
            for (int i = 0; i < b.length; i++) b[i] = new float[]{r.nextFloat(), r.nextFloat() * 0.8f, 0.35f + r.nextFloat() * 0.4f, r.nextFloat() * 360, 4 + r.nextFloat() * 5, r.nextInt(col.length)};
        }

        @Override protected void onDraw(Canvas c) {
            float s = (System.nanoTime() - t0) / 1e9f;
            if (s > 4.5f || !ValueAnimator.areAnimatorsEnabled()) return;
            for (float[] x : b) {
                float t = s - x[1];
                if (t < 0) continue;
                float y = -20 + (x[2] * t + 0.12f * t * t) * getHeight(), z = dp(getContext(), x[4]);
                if (y > getHeight()) continue;
                p.setColor(col[(int) x[5]]);
                p.setAlpha((int) (255 * Math.max(0, Math.min(1, 4.5f - s))));
                c.save();
                c.translate(x[0] * getWidth() + (float) Math.sin(t * 3 + x[3]) * z * 3, y);
                c.rotate(x[3] + t * 220);
                c.drawRect(-z, -z / 2, z, z / 2, p);
                c.restore();
            }
            postInvalidateOnAnimation();
        }
    }
}
