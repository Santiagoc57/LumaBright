package com.lumacontrol.filtro;

import android.content.*;
import android.content.pm.*;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.view.*;
import android.view.animation.OvershootInterpolator;
import android.widget.*;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;

/** Files one at a time, like the photos: → stays where it is (and isn't asked again), ← trash (30 days to restore), ↑ later. */
public class FileReviewActivity extends Ui {
    /** One move at a time, in order; they finish even if you leave. */
    static final java.util.concurrent.ExecutorService disk = java.util.concurrent.Executors.newSingleThreadExecutor();
    /** Handed over in memory: thousands of paths don't fit in an Intent. */
    private static List<File> given; private static Map<File, String> givenWhy; private static Map<File, File> givenTwin; private static boolean givenChosen; private static String givenStart;
    static void start(Ui from, List<File> files, boolean chosen, Map<File, String> why, Map<File, File> twin, File at) {
        given = new ArrayList<>(files); givenChosen = chosen; givenWhy = why; givenTwin = twin; givenStart = at == null ? null : at.getPath(); from.startActivity(new Intent(from, FileReviewActivity.class));
    }
    private static SharedPreferences kept(Context c) { return c.getSharedPreferences("files_kept", MODE_PRIVATE); }
    private static String key(File f, long size) { return f.getPath() + "|" + size; }
    /** Size and date, read once: while a file comes back from the trash the disk has no answer. */
    private final Map<File, long[]> meta = new java.util.concurrent.ConcurrentHashMap<>();
    private long[] meta(File f) { return meta.computeIfAbsent(f, x -> new long[]{x.length(), x.lastModified()}); }

    /** What a card shows: a picture, or an icon with some text. */
    private static final class Look { Bitmap pic; Drawable icon; String text = ""; }
    private final class Card extends FrameLayout {
        final ImageView pic, icon; final TextView glyph, words; File file;
        Card() {
            super(FileReviewActivity.this); setBackground(round(CARD, 32)); setClipToOutline(true);
            LinearLayout mid = new LinearLayout(getContext()); mid.setOrientation(LinearLayout.VERTICAL); mid.setGravity(Gravity.CENTER); mid.setPadding(dp(26), dp(20), dp(26), dp(20));
            glyph = FileReviewActivity.this.text("", 84, FG, false); glyph.setGravity(Gravity.CENTER); mid.addView(glyph);
            icon = new ImageView(getContext()); mid.addView(icon, new LinearLayout.LayoutParams(dp(112), dp(112)));
            words = FileReviewActivity.this.text("", 14, MUTED, false); words.setMaxLines(9); words.setEllipsize(android.text.TextUtils.TruncateAt.END); words.setGravity(Gravity.CENTER); mid.addView(words, lp(-2, -2, 16));
            addView(mid, new LayoutParams(-1, -1)); pic = new ImageView(getContext()); pic.setScaleType(ImageView.ScaleType.FIT_CENTER); addView(pic, new LayoutParams(-1, -1));
        }
        void fill(File f) {
            file = f; Look k = f == null ? null : LOOKS.get(f.getPath()); pic.setImageBitmap(k == null ? null : k.pic); pic.setBackgroundColor(k != null && k.pic != null ? 0xfff0f0f6 : 0);
            icon.setImageDrawable(k == null ? null : k.icon); icon.setVisibility(k != null && k.icon != null ? VISIBLE : GONE);
            glyph.setText(f == null ? "" : f.equals(playing) ? "⏸" : FilesActivity.glyph(f.getName())); glyph.setVisibility(icon.getVisibility() == VISIBLE ? GONE : VISIBLE);
            words.setText(k == null ? "" : k.text); words.setVisibility(words.length() == 0 ? GONE : VISIBLE);
        }
    }
    private final android.util.LruCache<String, Look> LOOKS = new android.util.LruCache<String, Look>(64 << 20) { @Override protected int sizeOf(String k, Look v) { return v.pic == null ? 1 << 18 : v.pic.getByteCount(); } };

    private List<File> items = new ArrayList<>(); private Map<File, String> why = new HashMap<>(); private Map<File, File> twin = new HashMap<>(); private List<File> skipped = new ArrayList<>();
    private final Set<File> gone = new HashSet<>(); // on their way to the trash: the disk may be a moment behind
    private int idx, binned; private long freed; private boolean leaving; private final Deque<Object[]> undo = new ArrayDeque<>(); // {file, action}
    private Clip clip; private List<File> plain = new ArrayList<>(); private TextView counter, hint, name, info, again, first; private FrameLayout stage; private Card card, back; private ReviewActivity.Verdict verdict;
    private android.media.MediaPlayer player; private File playing;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); if (given == null) { finish(); return; } // Android closed the app meanwhile: the list screen makes it again
        List<File> in = given; boolean chosen = givenChosen; String at = givenStart; why = givenWhy; twin = givenTwin;
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG); root.setClipChildren(false);
        LinearLayout top = new LinearLayout(this); top.setOrientation(LinearLayout.VERTICAL); top.setPadding(dp(16), dp(50), dp(16), dp(4));
        top.addView(largeTitle("Una por una")); counter = text("Cargando…", 14, MUTED, false); LinearLayout cr = new LinearLayout(this); cr.setGravity(Gravity.CENTER_VERTICAL); cr.addView(counter, new LinearLayout.LayoutParams(0, -2, 1)); top.addView(cr);
        again = chip("", ACC2, ACC); again.setVisibility(View.GONE); again.setOnClickListener(v -> { items.addAll(skipped); skipped = new ArrayList<>(); again.setVisibility(View.GONE); show(); }); top.addView(again, lp(-2, -2, 8));
        first = chip("⤒ Desde el principio", ACC2, ACC); first.setTextSize(13); first.setPadding(dp(12), dp(5), dp(12), dp(5)); first.setVisibility(View.GONE); first.setOnClickListener(v -> { if (flying) return; List<File> now = new ArrayList<>(items.subList(0, idx)); Set<File> rest = new HashSet<>(items.subList(idx, items.size())); for (File f : plain) if (rest.remove(f)) now.add(f); now.addAll(rest); items = now; first.setVisibility(View.GONE); show(); }); cr.addView(first);
        hint = text("", 15, FG, true); hint.setPadding(dp(12), dp(6), dp(12), dp(6)); hint.setSingleLine(true); hint.setEllipsize(android.text.TextUtils.TruncateAt.END); top.addView(hint, lp(-2, -2, 8));
        info = text("", 13, MUTED, false); info.setSingleLine(true); info.setEllipsize(android.text.TextUtils.TruncateAt.END); top.addView(info, lp(-2, -2, 6)); root.addView(top);
        stage = new FrameLayout(this); stage.setClipChildren(false); stage.setClipToPadding(false); back = new Card(); back.setVisibility(View.INVISIBLE); card = new Card(); card.setElevation(dp(10)); clip = new Clip(this, () -> { if (idx < items.size()) FilesActivity.view(this, items.get(idx)); }); card.addView(clip, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(-1, -1); il.setMargins(dp(18), dp(10), dp(18), dp(14)); stage.addView(back, new FrameLayout.LayoutParams(il)); stage.addView(card, il);
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(dp(46), dp(46), Gravity.BOTTOM | Gravity.END); sl.rightMargin = dp(30); sl.bottomMargin = dp(26);
        stage.addView(shareButton(() -> { if (idx < items.size()) FilesActivity.send(this, Collections.singletonList(items.get(idx))); }), sl); root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        name = text("", 15, FG, true); name.setGravity(Gravity.CENTER); name.setMaxLines(2); name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); name.setPadding(dp(24), dp(2), dp(24), 0); root.addView(name, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER); bar.setPadding(0, dp(14), 0, dp(30)); bar.setClipChildren(false); bar.setClipToPadding(false);
        View[] o = {orb("↶", 0xff8e8ea0, 0xff5c5c6e, 50, this::undo), orb("✕", 0xffff6b8b, 0xffe0457b, 66, () -> act(-1)), orb("↑", 0xffa38bff, 0xff6c4cf0, 66, () -> act(0)), orb("✓", 0xff7fe0a8, 0xff3fbf7f, 66, () -> act(1))};
        String[] d = {"Deshacer", "A la papelera", "Después", "Conservar"}; for (int i = 0; i < o.length; i++) { o[i].setContentDescription(d[i]); bar.addView(o[i]); }
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2)); setContentView(root); swipe();
        POOL.execute(() -> { SharedPreferences k = kept(this); List<File> l = new ArrayList<>(), no = new ArrayList<>(); for (File f : in) if (f.exists()) (!chosen && k.contains(key(f, meta(f)[0])) ? no : l).add(f);
            plain = new ArrayList<>(l); boolean halfway = ReviewActivity.startAt(l, at, File::getPath);
            runOnUiThread(() -> { items = l; skipped = no; first.setVisibility(halfway ? View.VISIBLE : View.GONE);
                if (l.isEmpty() && !no.isEmpty()) { items = no; skipped = new ArrayList<>(); Toast.makeText(this, "Ya los habías conservado todos: aquí van otra vez", Toast.LENGTH_LONG).show(); }
                if (!skipped.isEmpty()) { again.setText("Ver también " + number(skipped.size()) + (skipped.size() == 1 ? " que conservaste" : " que conservaste antes")); again.setVisibility(View.VISIBLE); }
                show(); }); });
    }
    @Override protected void onPause() { super.onPause(); stopPlay(); if (clip != null) clip.stop(); }

    private void paintCount() { counter.setText(number(Math.min(idx + 1, items.size())) + " de " + number(items.size()) + (binned > 0 ? "  ·  " + number(binned) + " a la papelera (" + FilesActivity.size(freed) + ")" : "")); }
    private void show() {
        if (idx >= items.size()) { if (leaving) return; leaving = true; clip.set(null); card.setVisibility(View.INVISIBLE); back.setVisibility(View.INVISIBLE); Toast.makeText(this, binned > 0 ? "¡Listo! " + number(binned) + " a la papelera: " + FilesActivity.size(freed) : "¡Listo! Revisaste todo.", Toast.LENGTH_LONG).show(); finish(); return; }
        File f = items.get(idx); clip.set("Videos".equals(FilesActivity.type(f.getName())) ? android.net.Uri.fromFile(f) : null); paintCount(); name.setText(f.getName());
        info.setText(new SimpleDateFormat("d MMM yyyy", new Locale("es")).format(new Date(meta(f)[1])) + " · " + FilesActivity.size(meta(f)[0]) + " · " + FilesActivity.catOf(f));
        String w = why.get(f); File other = twin.get(f); boolean alone = "Copia repetida".equals(w) && other != null && (gone.contains(other) || !other.exists()); // its original was thrown away: no longer a spare
        hint.setText(alone ? "Ojo: la otra copia ya no está" : w != null ? "✨ " + w : FilesActivity.type(f.getName())); hint.setTextColor(w != null && !alone ? RED : FG); hint.setBackground(round(w != null && !alone ? RED2 : 0xffe9e8f2, 99));
        card.fill(f); File after = idx + 1 < items.size() ? items.get(idx + 1) : null; back.setVisibility(View.INVISIBLE); back.fill(after); look(f); if (after != null) look(after);
    }
    private void look(File f) {
        if (LOOKS.get(f.getPath()) != null) return;
        POOL.execute(() -> { if (isDestroyed()) return; Look k = new Look(); String t = FilesActivity.type(f.getName());
            try {
                if (t.equals("PDF")) k.pic = DocText.preview(f, 1080); else if (t.equals("Imágenes") || t.equals("Videos")) k.pic = OtherActivity.thumbOf(f, 1080);
                else if (t.equals("Audios")) { String d = DocText.duration(f); k.text = d.isEmpty() ? "Toca para escuchar" : d + " min · toca para escuchar"; }
                else if (f.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) { PackageManager pm = getPackageManager(); PackageInfo p = pm.getPackageArchiveInfo(f.getPath(), 0);
                    if (p != null) { ApplicationInfo a = p.applicationInfo; a.sourceDir = a.publicSourceDir = f.getPath(); k.icon = a.loadIcon(pm); k.text = a.loadLabel(pm) + "\nVersión " + p.versionName; } }
                else if (DocText.readable(f)) { String s = DocText.get(this, f); k.text = s.length() > 600 ? s.substring(0, 600) + "…" : s; }
            } catch (Throwable ignored) {} // a broken file still gets its glyph and its name
            runOnUiThread(() -> { LOOKS.put(f.getPath(), k); if (f.equals(card.file)) card.fill(f); if (f.equals(back.file)) back.fill(f); }); });
    }
    /** 1 stays, -1 trash, 0 later. */
    private void act(int a) {
        if (idx >= items.size() || flying) return; File f = items.get(idx); stopPlay(); clip.stop(); flying = true;
        if (a == 1) kept(this).edit().putBoolean(key(f, meta(f)[0]), true).apply();
        if (a == -1) { long z = meta(f)[0]; binned++; freed += z; free(z); gone.add(f);
            disk.execute(() -> { boolean ok = !Bin.putFiles(this, Collections.singletonList(f)).isEmpty(); if (!ok) runOnUiThread(() -> { gone.remove(f); binned--; freed -= z; free(-z); undo.removeIf(u -> u[0] == f); paintCount(); Toast.makeText(this, "No se pudo mover «" + f.getName() + "»", Toast.LENGTH_LONG).show(); }); }); }
        undo.push(new Object[]{f, a, meta(f)[0]}); peek(1);
        card.animate().setInterpolator(null).translationX(a == 0 ? 0 : a * card.getWidth()).translationY(a == 0 ? -card.getHeight() : 0).alpha(0f).setDuration(160).withEndAction(() -> { rest(); idx++; show(); }).start();
    }
    private boolean flying;
    private void rest() { flying = false; card.setTranslationX(0); card.setTranslationY(0); card.setRotation(0); card.setRotationY(0); card.setAlpha(1f); verdict.set(0, 0); }
    private void free(long z) { SharedPreferences p = Media.prefs(this); p.edit().putLong("freed", Math.max(0, p.getLong("freed", 0) + z)).apply(); }
    private void undo() {
        if (flying) return; Object[] u = undo.poll(); if (u == null) return; File f = (File) u[0]; int a = (int) u[1]; long z = (long) u[2]; stopPlay();
        if (a == 1) kept(this).edit().remove(key(f, z)).apply();
        if (a != -1) { idx = Math.max(0, items.indexOf(f)); show(); return; }
        gone.remove(f); binned--; freed -= z; free(-z); idx = Math.max(0, items.indexOf(f)); show(); // the card comes back at once, the file right behind it
        disk.execute(() -> { if (!Bin.back(this, f)) runOnUiThread(() -> { items.remove(f); show(); Toast.makeText(this, "No se pudo devolver: búscalo en Papelera", Toast.LENGTH_LONG).show(); }); });
    }
    private void peek(float k) { if (back.file == null) return; back.animate().cancel(); back.setVisibility(View.VISIBLE); float s = 0.92f + 0.08f * Math.min(1, k); back.setScaleX(s); back.setScaleY(s); }
    private void swipe() {
        verdict = new ReviewActivity.Verdict(getResources().getDisplayMetrics().density); card.setForeground(verdict); card.setCameraDistance(9000 * getResources().getDisplayMetrics().density);
        stage.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; boolean moved, on;
            @Override public boolean onTouch(View v, MotionEvent e) {
                float dx = e.getRawX() - sx, dy = e.getRawY() - sy, w = v.getWidth() * 0.28f;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: on = !flying && idx < items.size(); sx = e.getRawX(); sy = e.getRawY(); moved = false; return true;
                    case MotionEvent.ACTION_MOVE: if (!on) return true; if (Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8)) moved = true; if (!moved) return true;
                        card.setTranslationX(dx); card.setTranslationY(Math.min(0, dy)); card.setRotation(dx / 40f); card.setRotationY(Math.max(-22, Math.min(22, dx / v.getWidth() * 34))); verdict.set(dx / w, -dy / (v.getHeight() * 0.2f)); peek(Math.max(Math.abs(dx), -dy) / v.getWidth()); return true;
                    case MotionEvent.ACTION_UP: if (!on) return true; if (dx > w) act(1); else if (dx < -w) act(-1); else if (dy < -v.getHeight() * 0.2f) act(0); else { home(); if (!moved) open(); } return true;
                    case MotionEvent.ACTION_CANCEL: if (on) home(); return true;
                }
                return false;
            }
            void home() { verdict.set(0, 0); card.animate().translationX(0).translationY(0).rotation(0).rotationY(0).setInterpolator(new OvershootInterpolator(2.4f)).setDuration(380).start(); }
        });
    }
    private void stopPlay() { if (player != null) { player.release(); player = null; } if (playing != null) { playing = null; card.fill(card.file); } }
    private void open() {
        if (clip.tap()) return; File f = items.get(idx); if (!"Audios".equals(FilesActivity.type(f.getName()))) { FilesActivity.view(this, f); return; }
        boolean same = f.equals(playing); stopPlay(); if (same) return;
        try { player = new android.media.MediaPlayer(); player.setDataSource(f.getPath()); player.prepare(); player.setOnCompletionListener(m -> stopPlay()); player.start(); playing = f; card.fill(f); } catch (Exception e) { stopPlay(); Toast.makeText(this, "No se pudo reproducir", Toast.LENGTH_SHORT).show(); }
    }
}
