package com.lumacontrol.filtro;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * One at a time, full screen: → keep (copy to Google Photos folder), ← trash, ↑ later. The AI's hint shows on top.
 * Every decision is written down at once (see Decided) and things move when you leave, so until then all can be undone.
 */
public class ReviewActivity extends Ui {
    private final Handler h = new Handler(Looper.getMainLooper());
    private List<Media.Item> items = new ArrayList<>();
    private int idx;
    private Deque<Object[]> undo = new ArrayDeque<>(); // {item, action}; survives turning the phone or changing the order
    /** How many of these screens are alive: while one is, the start screen doesn't move what is waiting. */
    static int open;
    /** Copies go one after another and finish even if you leave. */
    private static final java.util.concurrent.ExecutorService disk = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Set<Media.Item> wanted = Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>()); private static final Set<Media.Item> copied = Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    private volatile boolean closed; private boolean leaving; private int limit; private String nextAt; private View summary; // nextAt: where a short session goes on next time
    private final Set<String> hashes = new HashSet<>();
    private ImageView img, back; private Bitmap nextShot; private String nextKey; // the following photo waits behind the card
    private TextView counter, hint, info, from, first; private FrameLayout stage, card; private Clip clip; private List<Media.Item> plain = new ArrayList<>(); private boolean resume; private String by; // by: the order in use; plain: the order before starting halfway

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); open++;
        @SuppressWarnings("unchecked") Deque<Object[]> before = (Deque<Object[]>) getLastNonConfigurationInstance(); if (before != null) { undo = before; for (Object[] u : before) if ((int) u[1] == 1) wanted.add((Media.Item) u[0]); }
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG); root.setClipChildren(false);
        LinearLayout top = new LinearLayout(this); top.setOrientation(LinearLayout.VERTICAL); top.setPadding(dp(16), dp(50), dp(16), dp(4));
        counter = text("", 14, MUTED, false); top.addView(largeTitle("Revisar")); LinearLayout cr = new LinearLayout(this); cr.setGravity(Gravity.CENTER_VERTICAL); cr.addView(counter, new LinearLayout.LayoutParams(0, -2, 1)); first = chip("⤒ Desde el principio", ACC2, ACC); first.setTextSize(13); first.setPadding(dp(12), dp(5), dp(12), dp(5)); first.setVisibility(View.GONE); first.setOnClickListener(v -> fromStart()); cr.addView(first); top.addView(cr);
        hint = text("", 15, FG, true); hint.setPadding(dp(12), dp(6), dp(12), dp(6)); hint.setSingleLine(true); hint.setEllipsize(android.text.TextUtils.TruncateAt.END); top.addView(hint, lp(-2, -2, 8));
        info = text("", 13, MUTED, false); top.addView(info, lp(-2, -2, 6));
        root.addView(top);
        stage = new FrameLayout(this); stage.setClipChildren(false); stage.setClipToPadding(false);
        back = new ImageView(this); back.setScaleType(ImageView.ScaleType.FIT_CENTER); back.setBackground(round(0xff000000, 32)); back.setClipToOutline(true); back.setVisibility(View.INVISIBLE);
        img = new ImageView(this); img.setScaleType(ImageView.ScaleType.FIT_CENTER); card = new FrameLayout(this); card.setBackground(round(0xff000000, 32)); card.setClipToOutline(true); card.setElevation(dp(10)); card.addView(img, new FrameLayout.LayoutParams(-1, -1)); clip = new Clip(this, this::openItem); card.addView(clip, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(-1, -1); il.setMargins(dp(18), dp(10), dp(18), dp(14)); stage.addView(back, new FrameLayout.LayoutParams(il)); stage.addView(card, il);
        FrameLayout.LayoutParams shl = new FrameLayout.LayoutParams(dp(46), dp(46), Gravity.BOTTOM | Gravity.END); shl.rightMargin = dp(30); shl.bottomMargin = dp(26);
        stage.addView(shareButton(() -> { if (items != null && idx < items.size()) { Media.Item s0 = items.get(idx); shareWhatsApp(s0.uri, s0.video); } }), shl);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        from = text("", 15, FG, true); from.setGravity(Gravity.CENTER); from.setSingleLine(true); from.setEllipsize(android.text.TextUtils.TruncateAt.END);
        from.setPadding(dp(16), dp(7), dp(16), dp(7)); from.setBackground(glass(0xccffffff)); from.setElevation(dp(2));
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-2, -2); fl.gravity = Gravity.CENTER_HORIZONTAL; fl.leftMargin = fl.rightMargin = dp(20); root.addView(from, fl);
        LinearLayout bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER); bar.setPadding(0, dp(14), 0, dp(30)); bar.setClipChildren(false); bar.setClipToPadding(false);
        bar.addView(named("Deshacer", orb("↶", 0xff8e8ea0, 0xff5c5c6e, 50, this::undo)));
        bar.addView(named("A la papelera", orb("✕", 0xffff6b8b, 0xffe0457b, 66, () -> act(-1))));
        bar.addView(named("Después", orb("★", 0xffffd66b, 0xfff5a142, 66, () -> act(0))));
        bar.addView(named("Guardar", orb("✓", 0xff7fe0a8, 0xff3fbf7f, 66, () -> act(1))));
        bar.addView(named("A la bóveda", orb("🔒", 0xffa38bff, 0xff6c4cf0, 50, this::vault)));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        swipe();
        counter.setText("Cargando…");
        long[] only = getIntent().getLongArrayExtra("ids");
        String mode = getIntent().getStringExtra("mode"); limit = getIntent().getIntExtra("limit", 0); by = getIntent().hasExtra("by") ? getIntent().getStringExtra("by") : order(this); boolean newest = getIntent().hasExtra("by") && by.equals("Recientes"); resume = only == null && mode == null && !Find.active() && !"Aleatorio".equals(by);
        String at = getIntent().getBooleanExtra("fresh", false) ? null : Media.prefs(this).getString("reviewAt", null); getIntent().removeExtra("fresh"); // only the first time: turning the phone keeps the place
        new Thread(() -> { List<Media.Item> l = Media.pending(this, false);
            if (only != null) { Map<Long, Media.Item> m = new HashMap<>(); for (Media.Item it : l) m.put(it.id, it); l = new ArrayList<>(); for (long x : only) if (m.containsKey(x)) l.add(m.get(x)); }
            else if (Find.active()) l = Find.run(this, l, Find.q).items;
            java.time.LocalDate today = java.time.LocalDate.now(); if (mode != null) l.removeIf(it -> !fits(mode, it.taken, today));
            String ord = "random".equals(mode) ? "Aleatorio" : mode != null ? "Recientes" : by;
            if (only == null || getIntent().getBooleanExtra("reorder", false)) {
                if ("Aleatorio".equals(ord)) Collections.shuffle(l);
                else if ("Antiguas".equals(ord)) l.sort((x, y) -> Long.compare(x.taken, y.taken));
                else l.sort((x, y) -> Long.compare(y.taken, x.taken));
            }
            plain = new ArrayList<>(l); boolean halfway = startAt(l, only != null ? getIntent().getStringExtra("start") : resume ? at : null, Media.Item::key);
            if (limit > 0 && l.size() > limit) { nextAt = l.get(limit).key(); l = new ArrayList<>(l.subList(0, limit)); }
            List<Media.Item> got = l;
            runOnUiThread(() -> { items = got; first.setVisibility(halfway && limit == 0 ? View.VISIBLE : View.GONE); show(); }); }).start();
        if (only == null && Find.active()) top.addView(findChip(this::recreate), 1, lp(-2, -2, 6));
        TextView title = (TextView) top.getChildAt(0);
        title.setText(getIntent().hasExtra("title") ? getIntent().getStringExtra("title") : "random".equals(mode) ? "Aleatorio" : "recent".equals(mode) || newest ? "Recientes" : "day".equals(mode) ? "Un día como hoy" : limit > 0 ? "Solo " + limit : "Una por una");
        LinearLayout tl = new LinearLayout(this);
        TextView oc = chip("↕ " + (only != null ? "Como en la lista" : by) + " ▾", CARD, FG); oc.setElevation(dp(1)); if (mode != null) oc.setVisibility(View.GONE);
        oc.setOnClickListener(v -> { String[] o = {"Recientes", "Antiguas", "Aleatorio"};
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Ordenar").setItems(o, (d, w) -> {
                Media.prefs(this).edit().putString("reviewOrder", o[w]).apply(); getIntent().putExtra("reorder", true); getIntent().removeExtra("by"); recreate(); }).show(); });
        tl.addView(oc);
        TextView gc = chip("▦ Cuadrícula", CARD, FG); gc.setElevation(dp(1));
        gc.setOnClickListener(v -> { if (items.isEmpty()) return; long[] x = new long[items.size() - Math.min(idx, items.size())]; for (int i = 0; i < x.length; i++) x[i] = items.get(idx + i).id;
            settle(() -> { startActivity(new Intent(this, AllActivity.class).putExtra("ids", x).putExtra("title", title.getText().toString())); finish(); }); });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2); if (mode == null) gl.leftMargin = dp(8); tl.addView(gc, gl);
        top.addView(tl, 1, lp(-2, -2, 8));
    }
    /** Material "glass": translucent fill, thin light border. */
    android.graphics.drawable.GradientDrawable glass(int fill) {
        android.graphics.drawable.GradientDrawable d = round(fill, 99); d.setStroke(dp(1), 0x66ffffff); return d;
    }
    private static View named(String what, View v) { v.setContentDescription(what); return v; }
    /** The order you chose for «Una por una» (the old setting «Más viejas primero» counts until you choose here). */
    static String order(android.content.Context c) { return Say.order(Media.prefs(c).getString("reviewOrder", Media.prefs(c).getBoolean("oldest", false) ? "Antiguas" : "Recientes")); }
    /** Which photos each way in brings: recent = the last 30 days, day = this same day in other years, random = all. */
    static boolean fits(String mode, long taken, java.time.LocalDate today) {
        java.time.LocalDate d = java.time.Instant.ofEpochMilli(taken).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        return "recent".equals(mode) ? !d.isBefore(today.minusDays(30)) : !"day".equals(mode) || d.getYear() < today.getYear() && d.getMonthValue() == today.getMonthValue() && d.getDayOfMonth() == today.getDayOfMonth();
    }
    /** Turns the list so it begins at that one; what was before goes to the end, so nothing is skipped. */
    static <T> boolean startAt(List<T> l, String key, java.util.function.Function<T, String> of) {
        if (key == null) return false; for (int i = 1; i < l.size(); i++) if (key.equals(of.apply(l.get(i)))) { Collections.rotate(l, -i); return true; } return false;
    }
    private void fromStart() {
        if (idx > items.size()) return; List<Media.Item> now = new ArrayList<>(items.subList(0, idx)); Set<Media.Item> rest = new HashSet<>(items.subList(idx, items.size())); for (Media.Item it : plain) if (rest.contains(it)) now.add(it);
        items = now; first.setVisibility(View.GONE); show();
    }
    @Override protected void onPause() { super.onPause(); clip.stop(); }
    private void show() {
        if (idx >= items.size()) {
            clip.set(null); if (resume) Media.prefs(this).edit().putString("reviewAt", nextAt).apply(); // null: from the beginning
            if (undo.isEmpty() && Decided.keys(this).isEmpty()) { Toast.makeText(this, "No queda nada por revisar aquí", Toast.LENGTH_LONG).show(); finish(); } else summary(true); return;
        }
        Media.Item it = items.get(idx);
        int bin = Decided.list(this, Decided.TRASH).size(), kept = count(1);
        counter.setText((idx + 1) + " de " + items.size() + (bin == 0 ? "" : "  ·  " + bin + " a la papelera") + (kept == 0 ? "" : "  ·  " + kept + (kept == 1 ? " guardada" : " guardadas")));
        boolean sent = Math.abs(it.taken - it.date) < 86400_000L; // else the file is newer than the photo: only its real day is known
        info.setText(new SimpleDateFormat(sent ? "EEE d MMM yyyy · h:mm a" : "EEE d MMM yyyy", new Locale("es")).format(new Date(sent ? it.date : it.taken)) + " · " + (it.size < 1048576 ? "<1 MB" : Media.mb(it.size))
            + (it.path.contains("Video") ? " · video" : ""));
        clip.set(it.video ? it.uri : null); if (resume) Media.prefs(this).edit().putString("reviewAt", it.key()).putString("reviewBy", by).apply();
        boolean known = it.chat != null && !Media.NO_CHAT.equals(it.chat);
        from.setText(known ? "💬  De " + it.chat : "💬  Remitente desconocido · exporta el chat para saberlo");
        from.setTextColor(known ? FG : MUTED); from.setTextSize(known ? 15 : 12.5f);
        hint.setText("✨ Analizando…"); hint.setTextColor(ACC); hint.setBackground(round(ACC2, 99));
        final int my = idx;
        Bitmap ready = it.key().equals(nextKey) ? nextShot : null;
        img.setImageBitmap(ready); back.setVisibility(View.INVISIBLE); back.setImageBitmap(null); nextShot = null; nextKey = null;
        Media.Item after = my + 1 < items.size() ? items.get(my + 1) : null;
        new Thread(() -> {
            if (ready == null) { Bitmap b = Media.thumb(this, it, 1440); runOnUiThread(() -> { if (my == idx && b != null) img.setImageBitmap(b); }); }
            Bitmap n = after == null || my != idx ? null : Media.thumb(this, after, 1440);
            if (n != null) runOnUiThread(() -> { if (my == idx) { nextShot = n; nextKey = after.key(); back.setImageBitmap(n); } });
            Ai.Verdict v = Ai.judge(this, it, hashes);
            runOnUiThread(() -> { if (my == idx) verdict(v, false); });
        }).start();
    }
    /** The next photo comes forward as the card leaves: 0 = at rest, 1 = gone. */
    private void peek(float k) {
        if (nextShot == null) return;
        back.animate().cancel(); back.setVisibility(View.VISIBLE); float s = 0.92f + 0.08f * Math.min(1, k); back.setScaleX(s); back.setScaleY(s);
    }
    private void verdict(Ai.Verdict v, boolean asking) {
        hint.setText((v.kind == Ai.KEEP ? "✨ Guardar · " : v.kind == Ai.TRASH ? "✨ Basura · " : "✨ Tú decides · ") + v.why + (asking ? "  · ☁️ consultando…" : ""));
        hint.setTextColor(v.kind == Ai.KEEP ? GREEN : v.kind == Ai.TRASH ? RED : FG); hint.setBackground(round(v.kind == Ai.KEEP ? GREEN2 : v.kind == Ai.TRASH ? RED2 : 0xffe9e8f2, 99));
    }
    /** Encrypts this one into the vault, then removes the WhatsApp original for good. */
    private void vault() {
        if (idx >= items.size()) return;
        Media.Item it = items.get(idx);
        Vault.unlock(this, "Mover a la bóveda", () -> new Thread(() -> {
            boolean ok = Vault.add(this, it) != null;
            runOnUiThread(() -> {
                if (!ok) { Toast.makeText(this, "No se pudo cifrar", Toast.LENGTH_SHORT).show(); return; }
                purge(Collections.singletonList(it), () -> { Media.markDone(this, Collections.singletonList(it), true); items.remove(it); show(); vaultNote(); });
            });
        }).start());
    }
    /** 1 keep, -1 trash, 0 later. */
    private void act(int a) {
        if (idx >= items.size() || flying || leaving) return; flying = true;
        Media.Item it = items.get(idx); clip.stop();
        if (a == 1) { wanted.add(it); android.content.Context app = getApplicationContext(); disk.execute(() -> save(app, it)); }
        else if (a == -1) Decided.add(this, it, Decided.TRASH);
        undo.push(new Object[]{it, a});
        if (nextShot != null) { if (back.getVisibility() != View.VISIBLE) peek(0); back.animate().scaleX(1f).scaleY(1f).setDuration(160).start(); }
        card.animate().translationX(a == 0 ? 0 : a * card.getWidth()).translationY(a == 0 ? -card.getHeight() : 0).alpha(0f).setDuration(160).withEndAction(() -> {
            card.setTranslationX(0); card.setTranslationY(0); card.setRotation(0); card.setRotationY(0); verdict.set(0, 0); card.setAlpha(1f); back.setVisibility(View.INVISIBLE);
            flying = false; idx++; show();
        }).start();
    }
    private boolean flying;
    /** Copies one to «WhatsApp guardadas» (off the main thread). Only a complete copy counts as kept. */
    private void save(android.content.Context app, Media.Item it) {
        if (!wanted.contains(it)) return; List<Media.Item> one = Collections.singletonList(it); boolean ok = Media.keep(app, it);
        if (!ok) { runOnUiThread(() -> { undo.removeIf(u -> u[0] == it); wanted.remove(it); Toast.makeText(app, "No se pudo guardar: sigue por revisar", Toast.LENGTH_LONG).show(); if (!closed && idx < items.size()) { items.remove(it); items.add(it); idx = Math.max(0, idx - 1); show(); } }); return; }
        if (!wanted.contains(it)) { Media.unkeep(app, it); return; } // undone while it was copying
        copied.add(it); Media.markDone(app, one, true); if (it.wa()) Decided.add(app, it, Decided.KEPT);
        if (closed) { copied.remove(it); Decided.settle(app); } // you left before it finished
    }
    private void unsave(Media.Item it) { wanted.remove(it); android.content.Context app = getApplicationContext(); disk.execute(() -> { if (copied.remove(it)) { Decided.remove(app, Collections.singletonList(it), Decided.KEPT); Media.unkeep(app, it); } }); }
    private int count(int a) { int n = 0; for (Object[] u : undo) if ((int) u[1] == a) n++; return n; }
    private void undo() {
        if (flying || leaving) return; Object[] u = undo.poll(); if (u == null) return;
        Media.Item it = (Media.Item) u[0]; int a = (int) u[1];
        if (a == -1) Decided.remove(this, Collections.singletonList(it), Decided.TRASH); if (a == 1) unsave(it);
        int at = items.indexOf(it); if (at < 0) items.add(at = Math.min(idx, items.size()), it); idx = at; show();
    }
    /** Everything decided here goes back to pending. */
    private void undoAll() {
        for (Object[] u : undo) if ((int) u[1] == 1) unsave((Media.Item) u[0]); undo.clear();
        android.content.Context app = getApplicationContext(); Decided.remove(this, Decided.list(this, Decided.TRASH), Decided.TRASH);
        leaving = true; disk.execute(() -> runOnUiThread(() -> { Toast.makeText(app, "Listo: todas quedaron otra vez por revisar", Toast.LENGTH_LONG).show(); settle(this::finish, true); }));
    }
    /** Moves what you decided (one system confirmation if there is no own trash) and goes on. */
    private void settle(Runnable then) { settle(then, false); }
    private void settle(Runnable then, boolean again) {
        if (leaving && !again) { finish(); return; } leaving = true; closed = true; Ai.save(this); List<Media.Item> l = Decided.list(this, 0); copied.clear();
        if (l.isEmpty()) then.run(); else trash(l, () -> { Decided.remove(this, l, 0); then.run(); });
    }
    // ---------- the summary ----------
    /** How it went: at the end, or when you leave after a while. Nothing has moved yet, so it can still be undone. */
    private void summary(boolean end) {
        clip.stop(); LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setBackgroundColor(BG); c.setGravity(Gravity.CENTER_VERTICAL); c.setPadding(dp(24), dp(50), dp(24), dp(36)); c.setClickable(true);
        List<Media.Item> bin = Decided.list(this, Decided.TRASH); long by = 0; for (Media.Item it : bin) by += it.size;
        c.addView(largeTitle(end ? "¡Listo!" : "Vas bien")); c.addView(text(by > 0 ? "Vas a liberar " + (by < 1048576 ? "menos de 1 MB" : Media.mb(by)) : "Así te fue en esta tanda", 17, MUTED, false), lp(-2, -2, 6));
        LinearLayout r = new LinearLayout(this); number(r, bin.size(), "a la papelera", RED); number(r, count(1), "guardadas", GREEN); number(r, count(0), "para después", ACC); c.addView(r, lp(-1, -2, 24));
        c.addView(text("Lo de la papelera se puede recuperar durante 30 días.", 13.5f, MUTED, false), lp(-1, -2, 14));
        Runnable back = () -> { ((ViewGroup) c.getParent()).removeView(c); summary = null; };
        if (!end) big(c, "Seguir revisando", ACC, 0xffffffff, 28, () -> { back.run(); show(); });
        else if (limit > 0 && nextAt != null) big(c, "Otras " + limit, ACC, 0xffffffff, 28, () -> settle(() -> { startActivity(new Intent(getIntent())); finish(); }));
        boolean only = end && (limit == 0 || nextAt == null); big(c, "Terminar", only ? ACC : CARD, only ? 0xffffffff : FG, only ? 28 : 10, () -> settle(this::finish));
        if (!undo.isEmpty()) { LinearLayout u = new LinearLayout(this); u.setGravity(Gravity.CENTER);
            if (end) { TextView one = chip("↶ Volver a la última", 0, ACC); one.setOnClickListener(v -> { back.run(); undo(); }); u.addView(one); }
            TextView all = chip("Deshacer todo", 0, RED); all.setOnClickListener(v -> new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Deshacer todo?").setMessage("Las fotos de esta tanda vuelven a quedar por revisar y se quitan las copias recién guardadas.")
                .setPositiveButton("Deshacer todo", (d, w) -> undoAll()).setNegativeButton("Cancelar", null).show()); u.addView(all); c.addView(u, lp(-1, -2, 14)); }
        summary = c; addContentView(c, new ViewGroup.LayoutParams(-1, -1)); c.setAlpha(0f); c.animate().alpha(1f).setDuration(180).start();
    }
    private void number(LinearLayout r, int n, String what, int color) {
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(dp(14), dp(16), dp(8), dp(16)); b.setBackground(round(CARD, 22)); b.setElevation(dp(1));
        b.addView(display(number(n), 30, color, 800)); b.addView(text(what, 13, MUTED, false), lp(-2, -2, 4)); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1); if (r.getChildCount() > 0) l.leftMargin = dp(8); r.addView(b, l);
    }
    private void big(LinearLayout c, String s, int bg, int fg, int top, Runnable r) { TextView t = button(s, bg, fg); t.setOnClickListener(v -> r.run()); c.addView(t, lp(-1, -2, top)); }
    @Override public Object onRetainNonConfigurationInstance() { return undo; }
    @Override protected void onDestroy() { open--; super.onDestroy(); }
    @Override public void onBackPressed() { if (summary == null && count(1) + Decided.list(this, Decided.TRASH).size() >= 5 && !leaving) summary(false); else settle(this::finish); }

    private Verdict verdict;
    /** What letting go would do, drawn on the photo itself. */
    static final class Verdict extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); private final float d; private float x, up;
        Verdict(float d) { this.d = d; p.setTextAlign(android.graphics.Paint.Align.CENTER); p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); }
        void set(float x, float up) { this.x = Math.max(-1, Math.min(1, x)); this.up = Math.max(0, Math.min(1, up)); invalidateSelf(); }
        @Override public void draw(android.graphics.Canvas c) {
            boolean side = Math.abs(x) >= up * .8f; float k = side ? Math.abs(x) : up; if (k < .12f) return;
            android.graphics.Rect b = getBounds(); int col = side ? x > 0 ? 0x17a663 : 0xe5484d : 0x5b4cf0; float cx = side ? x > 0 ? b.left : b.right : b.centerX(), cy = side ? b.centerY() : b.bottom, r = Math.max(b.width(), b.height()) * (.45f + .4f * k);
            p.setShader(new android.graphics.RadialGradient(cx, cy, r, new int[]{(int) (225 * k) << 24 | col, (int) (110 * k) << 24 | col, col}, null, android.graphics.Shader.TileMode.CLAMP)); c.drawRect(b, p); p.setShader(null);
            float s = (30 + 22 * k) * d, mx = side ? x > 0 ? b.left + 62 * d : b.right - 62 * d : b.centerX(), my = side ? b.top + 74 * d : b.bottom - 74 * d;
            p.setColor((int) (255 * k) << 24 | col); c.drawCircle(mx, my, s * .8f, p); p.setColor((int) (255 * k) << 24 | 0xffffff); p.setTextSize(s); c.drawText(side ? x > 0 ? "✓" : "✕" : "↑", mx, my + s * .36f, p);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
    private void swipe() {
        verdict = new Verdict(getResources().getDisplayMetrics().density); card.setForeground(verdict);
        stage.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); moved = false; return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                        if (Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8)) moved = true;
                        card.setTranslationX(dx); card.setTranslationY(Math.min(0, dy)); card.setRotation(dx / 40f); card.setCameraDistance(9000 * getResources().getDisplayMetrics().density); card.setRotationY(Math.max(-22, Math.min(22, dx / v.getWidth() * 34))); verdict.set(dx / (v.getWidth() * 0.28f), -dy / (v.getHeight() * 0.2f)); if (moved) peek(Math.max(Math.abs(dx), -dy) / v.getWidth());
                        return true;
                    }
                    case MotionEvent.ACTION_UP: {
                        float dx = e.getRawX() - sx, dy = e.getRawY() - sy; stage.setBackgroundColor(0);
                        float w = v.getWidth() * 0.28f;
                        if (dx > w) act(1); else if (dx < -w) act(-1); else if (dy < -v.getHeight() * 0.2f) act(0);
                        else { verdict.set(0, 0); card.animate().translationX(0).translationY(0).rotation(0).rotationY(0).setInterpolator(new android.view.animation.OvershootInterpolator(2.4f)).setDuration(380).withEndAction(() -> card.animate().setInterpolator(null)).start(); if (!moved) { if (!clip.tap()) openItem(); } else back.animate().scaleX(0.92f).scaleY(0.92f).setDuration(150).start(); }
                        return true;
                    }
                }
                return false;
            }
        });
    }
    /** Back from «Buscar parecidas»: what you already sent to the trash or kept there doesn't come up again. */
    @Override protected void onRestart() {
        super.onRestart(); if (items == null || items.isEmpty() || idx >= items.size()) return;
        new Thread(() -> { Set<String> left = new HashSet<>(); for (Media.Item it : Media.pending(this, false)) left.add(it.key());
            runOnUiThread(() -> { if (isFinishing() || idx >= items.size()) return; List<Media.Item> rest = new ArrayList<>(); for (Media.Item it : items.subList(idx, items.size())) if (left.contains(it.key())) rest.add(it);
                if (rest.size() == items.size() - idx) return; List<Media.Item> now = new ArrayList<>(items.subList(0, idx)); now.addAll(rest); items = now; show(); }); }).start();
    }
    private void openItem() {
        if (idx >= items.size()) return;
        Media.Item it = items.get(idx);
        openViewer(it);
    }
}
