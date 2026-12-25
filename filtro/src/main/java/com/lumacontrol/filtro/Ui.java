package com.lumacontrol.filtro;

import android.app.Activity;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Shared look and the "move to trash" flow (one system confirmation for the whole batch; recoverable for 30 days). */
abstract class Ui extends Activity {
    static final int BG = 0xfff4f4fa, CARD = 0xffffffff, SEP = 0xffe8e8ef, FG = 0xff1b1b23, MUTED = 0xff70707c, ACC = 0xff5b4cf0, ACC2 = 0xffece9ff, GREEN = 0xff17a663, GREEN2 = 0xffdcf5e8, RED = 0xffe5484d, RED2 = 0xffffe4e4;
    static final int REQ_RESTORE = 42, REQ_PURGE = 43;
    static final int REQ_TRASH = 41;
    /** How many of our screens are on: the analysis gives them room while you use the app. */
    static volatile int shown;
    @Override protected void onResume() { super.onResume(); shown++; if (sent != null && sentAway) originals(); }
    @Override protected void onPause() { super.onPause(); shown = Math.max(0, shown - 1); if (sent != null) sentAway = true; }
    @Override public void setContentView(View v) {
        super.setContentView(v); // no back button: Android's back gesture / button
    }
    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    TextView text(CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); return t;
    }
    GradientDrawable round(int c, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(r)); return g; }
    TextView button(String s, int bg, int fg) {
        TextView b = text(s, 17, fg, true); b.setGravity(Gravity.CENTER); b.setPadding(dp(16), dp(15), dp(16), dp(15)); b.setBackground(round(bg, 28));
        b.setOnTouchListener((v, e) -> { if (e.getAction() == MotionEvent.ACTION_DOWN) v.setAlpha(0.6f); else if (e.getAction() != MotionEvent.ACTION_MOVE) v.setAlpha(1f); return false; });
        return b;
    }
    /** Round gradient button with a soft colored glow (PhotoClean style). */
    TextView orb(String glyph, int c1, int c2, int sizeDp, Runnable r) {
        TextView t = text(glyph, sizeDp > 60 ? 28 : 22, 0xffffffff, true); t.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2}); d.setShape(GradientDrawable.OVAL); t.setBackground(d);
        t.setElevation(dp(10)); if (android.os.Build.VERSION.SDK_INT >= 28) { t.setOutlineSpotShadowColor(c2); t.setOutlineAmbientShadowColor(c2); }
        t.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(70).withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()).start(); r.run(); });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)); l.leftMargin = l.rightMargin = dp(7); l.gravity = Gravity.CENTER_VERTICAL; t.setLayoutParams(l); return t;
    }
    LinearLayout.LayoutParams lp(int w, int h, int top) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h); l.topMargin = dp(top); return l; }

    /** iOS large title. */
    /** Which albums the current screen works on. */
    TextView scope() {
        Set<String> a = Media.albums(this);
        TextView t = chip(a.isEmpty() ? "📁 Todos los chats" : "📁 " + String.join(", ", a), ACC2, ACC); t.setTextSize(12.5f); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setOnClickListener(v -> startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)));
        return t;
    }
    TextView largeTitle(String s) { TextView t = display(s, 34, FG, 800); t.setLetterSpacing(-0.03f); return t; }
    /** Section caption: bold, uppercase, spaced (PhotoClean style). */
    TextView caption(String s) { TextView t = display(s.toUpperCase(new Locale("es")), 14, 0xff3a3a46, 800); t.setLetterSpacing(0.06f); t.setPadding(dp(4), dp(28), dp(4), dp(10)); return t; }

    // ---------- display font (Bricolage Grotesque, OFL) ----------
    private static final Map<Integer, Typeface> FONTS = new HashMap<>();
    Typeface font(int wght) {
        synchronized (FONTS) {
            Typeface t = FONTS.get(wght); if (t != null) return t;
            try { t = new Typeface.Builder(getAssets(), "fonts/display.ttf").setFontVariationSettings("'wght' " + wght + ", 'opsz' 48").build(); } catch (Exception e) { t = null; }
            if (t == null) t = Typeface.create("sans-serif", Typeface.BOLD);
            FONTS.put(wght, t); return t;
        }
    }
    TextView display(CharSequence s, float sp, int color, int wght) { TextView t = text(s, sp, color, false); t.setTypeface(font(wght)); t.setIncludeFontPadding(false); return t; }
    /** Small rounded label with a colored dot: «• 56 por revisar». */
    TextView pill(CharSequence s, int dot, int bg, int fg) {
        android.text.SpannableString sp = new android.text.SpannableString("●  " + s);
        sp.setSpan(new android.text.style.ForegroundColorSpan(dot), 0, 1, 0); sp.setSpan(new android.text.style.RelativeSizeSpan(0.7f), 0, 1, 0);
        TextView t = text(sp, 13.5f, fg, false); t.setTypeface(font(500)); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(dp(12), dp(6), dp(14), dp(7)); t.setBackground(round(bg, 99)); return t;
    }
    /** Rounded square with a white vector icon on a gradient. */
    View iconBox(int res, int c1, int c2, int sizeDp, int radius) {
        ImageView iv = new ImageView(this); iv.setImageResource(res); iv.setColorFilter(0xffffffff); iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int p = dp(sizeDp * 0.24f); iv.setPadding(p, p, p, p);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2}); d.setCornerRadius(dp(radius)); iv.setBackground(d);
        iv.setElevation(dp(3)); if (android.os.Build.VERSION.SDK_INT >= 28) { iv.setOutlineSpotShadowColor(c2); iv.setOutlineAmbientShadowColor(c2); }
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))); return iv;
    }
    /** Pastel gradient card: icon, big title, status pill (PhotoClean quick access). */
    TextView gradTile(LinearLayout row, int icon, String title, String status, int c1, int c2, Runnable r) {
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(16), dp(16), dp(14), dp(16));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.BL_TR, new int[]{0xffffffff, 0xffffffff, (c1 & 0x00ffffff) | 0x66000000});
        bg.setCornerRadius(dp(30)); bg.setStroke(dp(1), 0xfff0eff5); t.setBackground(bg); t.setElevation(dp(2));
        t.addView(iconBox(icon, c1, c2, 46, 14));
        TextView ti = display(title, 23, FG, 800); ti.setLetterSpacing(-0.03f); ti.setSingleLine(true); ti.setEllipsize(android.text.TextUtils.TruncateAt.END); t.addView(ti, lp(-2, -2, 16));
        TextView pl = pill(status, c1, 0xccf1f0f5, 0xff55555f); t.addView(pl, lp(-2, -2, 10));
        press(t, r);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1); if (row.getChildCount() > 0) l.leftMargin = dp(12);
        row.addView(t, l); return pl;
    }
    android.graphics.drawable.Drawable heroBg() {
        GradientDrawable rainbow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xff1fd1c1, 0xff6ee7b7, 0xfffcd34d, 0xfffb923c, 0xfff472b6, 0xffa855f7, 0xff6366f1});
        GradientDrawable sides = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xf2000000, 0x22000000, 0x00000000, 0x22000000, 0xf2000000});
        GradientDrawable down = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0x33000000, 0xcc000000, 0xff000000});
        GradientDrawable diag = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xcc000000, 0x00000000, 0x00000000});
        for (GradientDrawable g : new GradientDrawable[]{rainbow, sides, down, diag}) g.setCornerRadius(dp(36));
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{rainbow, diag, sides, down});
    }
    void sparkle(FrameLayout f, int gravity, int mx, int my, int sp) {
        TextView s = text("✦", sp, 0xffffffff, false); s.setAlpha(0.9f);
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, -2, gravity);
        if ((gravity & Gravity.END) == Gravity.END) l.rightMargin = dp(mx); else l.leftMargin = dp(mx);
        if ((gravity & Gravity.BOTTOM) == Gravity.BOTTOM) l.bottomMargin = dp(my); else l.topMargin = dp(my);
        f.addView(s, l);
        s.animate().alpha(0.35f).setDuration(1400 + mx * 10).withEndAction(() -> s.animate().alpha(0.95f).setDuration(1400).start()).start();
    }
    void press(View t, Runnable r) {
        t.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); r.run(); });
        t.setOnTouchListener((v, e) -> { if (e.getAction() == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).start(); else if (e.getAction() != MotionEvent.ACTION_MOVE) v.animate().scaleX(1f).scaleY(1f).setDuration(140).start(); return false; });
    }
    /** iOS inset grouped list; add rows with {@link #row}. */
    LinearLayout group() { LinearLayout g = new LinearLayout(this); g.setOrientation(LinearLayout.VERTICAL); g.setBackground(round(CARD, 24)); g.setElevation(dp(1)); g.setClipToOutline(true); return g; }
    View row(LinearLayout g, String icon, int iconBg, String title, String value, Runnable r) {
        if (g.getChildCount() > 0) { View sep = new View(this); sep.setBackgroundColor(SEP); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, 1); l.leftMargin = dp(icon == null ? 16 : 58); g.addView(sep, l); }
        LinearLayout r0 = new LinearLayout(this); r0.setGravity(Gravity.CENTER_VERTICAL); r0.setPadding(dp(16), dp(11), dp(14), dp(11)); r0.setMinimumHeight(dp(48));
        if (icon != null) { TextView ic = text(icon, 15, 0xffffffff, true); ic.setGravity(Gravity.CENTER); ic.setBackground(round(iconBg, 7));
            ic.setBackground(round(iconBg, 10)); LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(32), dp(32)); il.rightMargin = dp(13); r0.addView(ic, il); }
        r0.addView(text(title, 17, FG, false), new LinearLayout.LayoutParams(0, -2, 1));
        if (value != null) { TextView v = text(value, 17, MUTED, false); v.setSingleLine(true); v.setEllipsize(android.text.TextUtils.TruncateAt.END); v.setMaxWidth(dp(170)); r0.addView(v); }
        if (r != null) { r0.addView(text("  ›", 20, 0xffc4c4cc, false)); r0.setOnClickListener(x -> r.run());
            r0.setOnTouchListener((x, e) -> { if (e.getAction() == MotionEvent.ACTION_DOWN) x.setBackgroundColor(0xfff0eff6); else if (e.getAction() != MotionEvent.ACTION_MOVE) x.setBackground(null); return false; }); }
        g.addView(r0); return r0;
    }
    /** Hidden chats' files come as file://, which Android forbids handing to other apps: give them a content:// instead. */
    Uri shareable(Uri u) {
        if (u == null || !"file".equals(u.getScheme())) return u;
        try { return androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".files", new java.io.File(u.getPath())); } catch (Exception e) { return u; }
    }
    /** Opens WhatsApp's «send to…» with this photo or video (falls back to the share menu). */
    void shareWhatsApp(Uri uri, boolean video) {
        Intent i = new Intent(Intent.ACTION_SEND).setType(video ? "video/*" : "image/*").putExtra(Intent.EXTRA_STREAM, shareable(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(new Intent(i).setPackage("com.whatsapp")); }
        catch (Exception e) { startActivity(Intent.createChooser(i, "Compartir")); }
    }
    /** Small round WhatsApp-green share button. */
    TextView shareButton(Runnable r) {
        TextView t = text("↗", 20, 0xffffffff, true); t.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xff3ee07a, 0xff1fa855}); d.setShape(GradientDrawable.OVAL); t.setBackground(d);
        t.setElevation(dp(14)); t.setContentDescription("Compartir en WhatsApp"); press(t, r); return t;
    }
    void openViewer(Media.Item it) {
        startActivity(new Intent(this, ViewerActivity.class).putExtra("uri", it.uri.toString()).putExtra("video", it.video).putExtra("chat", it.chat).putExtra("key", it.binKey == null ? it.key() : null));
    }

    // ---------- thumbnails, cells, hold-to-peek ----------
    static final android.util.LruCache<String, android.graphics.Bitmap> THUMBS = new android.util.LruCache<String, android.graphics.Bitmap>((int) (Runtime.getRuntime().maxMemory() / 6)) {
        @Override protected int sizeOf(String k, android.graphics.Bitmap b) { return b.getByteCount(); } };
    static final java.util.concurrent.ExecutorService POOL = java.util.concurrent.Executors.newFixedThreadPool(4);
    void loadThumb(ImageView iv, Media.Item it, int px) {
        String k = it.key() + "@" + (px > 400 ? 2 : 1); iv.setTag(k);
        android.graphics.Bitmap b = THUMBS.get(k); if (b != null) { iv.setImageBitmap(b); return; }
        iv.setImageDrawable(null);
        POOL.execute(() -> { android.graphics.Bitmap bm = Media.thumb(this, it, px > 400 ? 720 : 360); if (bm == null) return; THUMBS.put(k, bm);
            runOnUiThread(() -> { if (k.equals(iv.getTag())) { iv.setImageBitmap(bm); iv.setAlpha(0f); iv.animate().alpha(1f).setDuration(120).start(); } }); });
    }
    int cols() { return Media.prefs(this).getInt("cols", 3); }
    int cellSize(int cols, int sidePad) { return (getResources().getDisplayMetrics().widthPixels - dp(sidePad) * 2 - dp(4) * (cols - 1)) / cols; }
    /** Square thumbnail with Material check. sel == null → no selection. Hold → big preview while pressed. */
    FrameLayout cell(Media.Item it, int size, Set<String> sel, Runnable onTap) {
        FrameLayout cell = new FrameLayout(this);
        cell.setBackground(round(0xffe4e4ec, size > dp(150) ? 20 : 12)); cell.setClipToOutline(true);
        ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cell.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        loadThumb(iv, it, size);
        if (it.video) { TextView pv = text("▶", 12, 0xffffffff, true); pv.setPadding(dp(7), dp(2), dp(7), dp(2)); pv.setBackground(round(0x88000000, 99));
            FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START); l.leftMargin = l.bottomMargin = dp(6); cell.addView(pv, l); }
        if (sel != null) {
            TextView mark = text("", 13, 0xffffffff, true); mark.setGravity(Gravity.CENTER);
            FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP | Gravity.END); ml.topMargin = ml.rightMargin = dp(6);
            cell.addView(mark, ml);
            Runnable paint = () -> { boolean on = sel.contains(it.key());
                GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(on ? ACC : 0x33000000); d.setStroke(dp(1.6f), 0xffffffff); mark.setBackground(d);
                mark.setText(on ? "✓" : ""); iv.animate().scaleX(on ? 1f : 0.9f).scaleY(on ? 1f : 0.9f).alpha(on ? 1f : 0.55f).setDuration(110).start(); };
            iv.setScaleX(sel.contains(it.key()) ? 1f : 0.9f); iv.setScaleY(iv.getScaleX()); iv.setAlpha(sel.contains(it.key()) ? 1f : 0.55f); paint.run();
            cell.setOnClickListener(v -> { if (onTap != null) { onTap.run(); return; } if (!sel.remove(it.key())) sel.add(it.key()); v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); paint.run(); onSelection(); });
        } else if (onTap != null) cell.setOnClickListener(v -> onTap.run());
        cell.setOnLongClickListener(v -> { peek(it); return true; });
        return cell;
    }
    void onSelection() {}

    private View peekView; private boolean peekSticky;
    /** Press and hold a thumbnail: it opens big as a card until you lift the finger. */
    void peek(Media.Item it) {
        unpeek();
        FrameLayout ov = new FrameLayout(this); ov.setBackgroundColor(0x99101018);
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setBackground(round(CARD, 28)); card.setClipToOutline(true); card.setElevation(dp(12));
        ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.FIT_CENTER); iv.setAdjustViewBounds(true); iv.setBackgroundColor(0xff101014);
        int w = getResources().getDisplayMetrics().widthPixels - dp(36);
        iv.setMaxHeight((int) (getResources().getDisplayMetrics().heightPixels * 0.68));
        card.addView(iv, new LinearLayout.LayoutParams(-1, -2));
        Ai.Verdict v = Ai.cached(this, it);
        String date = new java.text.SimpleDateFormat("d MMM yyyy · h:mm a", new Locale("es")).format(new Date(it.date));
        TextView t = text((it.chat != null && !Media.NO_CHAT.equals(it.chat) ? it.chat + " · " : "") + date + " · " + Media.mb(it.size), 13, MUTED, false);
        t.setPadding(dp(18), dp(12), dp(18), v == null ? dp(14) : dp(2)); card.addView(t);
        if (v != null) { TextView h = text("✨ " + v.why, 15, v.kind == Ai.KEEP ? GREEN : v.kind == Ai.TRASH ? RED : FG, true); h.setPadding(dp(18), 0, dp(18), dp(14)); card.addView(h); }
        if (!it.video && Meaning.vec(this, it.key()) != null) {
            TextView like = text("🔍  Buscar parecidas", 16, ACC, true); like.setGravity(Gravity.CENTER); like.setPadding(0, dp(14), 0, dp(14)); like.setBackgroundColor(ACC2);
            like.setOnClickListener(x -> { unpeek(); similarTo(Collections.singletonList(it)); });
            card.addView(like, new LinearLayout.LayoutParams(-1, -2));
        }
        ov.setOnClickListener(x -> unpeek()); card.setOnClickListener(x -> {});
        ov.addView(card, new FrameLayout.LayoutParams(w, -2, Gravity.CENTER));
        ((ViewGroup) getWindow().getDecorView()).addView(ov, new FrameLayout.LayoutParams(-1, -1));
        card.setScaleX(0.86f); card.setScaleY(0.86f); card.setAlpha(0f); card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(170).start();
        ov.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        peekView = ov; peekSticky = false;
        POOL.execute(() -> { android.graphics.Bitmap b = Media.thumb(this, it, 1280); if (b != null) runOnUiThread(() -> iv.setImageBitmap(b)); });
    }
    /** «Buscar parecidas» from one photo or several (up to 20 examples). */
    void similarTo(List<Media.Item> l) {
        StringBuilder s = new StringBuilder(); for (int i = 0; i < Math.min(20, l.size()); i++) s.append(i == 0 ? "" : "\n").append(l.get(i).key());
        startActivity(new Intent(this, AllActivity.class).putExtra("like", s.toString()));
    }
    @Override public void onBackPressed() { if (peekView != null) unpeek(); else super.onBackPressed(); }
    /** «Aa» badge: the words appear written in the photo / its description. */
    void exactBadge(FrameLayout c) {
        TextView t = text("Aa", 10, 0xffffffff, true); t.setPadding(dp(5), dp(1), dp(5), dp(1)); t.setBackground(round(0x99000000, 99));
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START); tl.setMargins(dp(5), 0, 0, dp(5)); c.addView(t, tl);
    }
    /** «🔍 perro ✕»: shows the search that is filtering this screen; ✕ clears it everywhere. */
    TextView findChip(Runnable cleared) {
        TextView c = chip("🔍 " + Find.q.trim() + "   ✕", ACC2, ACC);
        c.setOnClickListener(v -> { Find.q = ""; cleared.run(); }); return c;
    }
    void unpeek() { if (peekView != null) { ((ViewGroup) getWindow().getDecorView()).removeView(peekView); peekView = null; } }
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (peekView != null && !peekSticky && (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)) { peekSticky = true; MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle(); return true; }
        return super.dispatchTouchEvent(e);
    }
    /** Segmented control: thumbnails per row. */
    View sizePicker(Runnable changed) {
        LinearLayout seg = new LinearLayout(this); seg.setBackground(round(0xffe9e8f2, 99)); seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        int cur = cols();
        for (int n : new int[]{1, 2, 3, 4, 6}) {
            TextView o = text(n == 1 ? "▢" : n == 2 ? "▢▢" : n == 3 ? "▦" : n == 4 ? "⊞" : "⣿", 13, n == cur ? FG : MUTED, true);
            o.setGravity(Gravity.CENTER); o.setPadding(dp(12), dp(6), dp(12), dp(6)); if (n == cur) { o.setBackground(round(CARD, 99)); o.setElevation(dp(1)); }
            o.setOnClickListener(v -> { Media.prefs(this).edit().putInt("cols", n).apply(); changed.run(); });
            seg.addView(o);
        }
        return seg;
    }
    /** Line icon (white vector, tinted). */
    ImageView icon(int res, int color, int sizeDp) { ImageView i = new ImageView(this); i.setImageResource(res); i.setColorFilter(color); i.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))); return i; }
    /** Round icon-only button (40 dp). */
    ImageView iconButton(int res, String desc, Runnable r) {
        ImageView b = new ImageView(this); b.setImageResource(res); b.setColorFilter(FG); b.setPadding(dp(9), dp(9), dp(9), dp(9)); b.setContentDescription(desc);
        b.setBackground(round(CARD, 99)); b.setElevation(dp(1)); press(b, r);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(40), dp(40)); l.leftMargin = dp(6); l.topMargin = l.bottomMargin = dp(2); b.setLayoutParams(l); return b;
    }
    /** Menu chip: line icon + label + ▾ (Orden, Chats, Filtros, Sin…). */
    TextView menuChip(int res, String label, boolean on) {
        TextView t = text(label, 13.5f, on ? 0xffffffff : FG, true); t.setGravity(Gravity.CENTER_VERTICAL); t.setSingleLine(true);
        android.graphics.drawable.Drawable d = getDrawable(res).mutate(); d.setTint(on ? 0xffffffff : FG); d.setBounds(0, 0, dp(17), dp(17));
        android.graphics.drawable.Drawable e = getDrawable(R.drawable.ln_expand).mutate(); e.setTint(on ? 0xffffffff : MUTED); e.setBounds(0, 0, dp(16), dp(16));
        t.setCompoundDrawables(d, null, e, null); t.setCompoundDrawablePadding(dp(6));
        t.setPadding(dp(12), dp(8), dp(8), dp(8)); t.setBackground(round(on ? FG : CARD, 99)); if (!on) t.setElevation(dp(1)); return t;
    }
    /** Bottom sheet with rounded top. */
    android.app.Dialog sheet(String title, View content) { return sheet(title, content, null); }
    /** footer stays fixed under the scrolling content. */
    android.app.Dialog sheet(String title, View content, View footer) {
        android.app.Dialog d = new android.app.Dialog(this);
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(20), dp(10), dp(20), dp(24));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(CARD); bg.setCornerRadii(new float[]{dp(26), dp(26), dp(26), dp(26), 0, 0, 0, 0}); box.setBackground(bg);
        View grab = new View(this); grab.setBackground(round(0xffd9d8e3, 99)); LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(dp(40), dp(5)); gl.gravity = Gravity.CENTER_HORIZONTAL; box.addView(grab, gl);
        if (title != null) box.addView(display(title, 20, FG, 800), lp(-2, -2, 14));
        ScrollView sv = new ScrollView(this); sv.addView(content); box.addView(sv, new LinearLayout.LayoutParams(-1, -2)); if (footer != null) box.addView(footer, lp(-1, -2, 12));
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE); d.setContentView(box);
        android.view.Window w = d.getWindow(); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0)); w.setGravity(Gravity.BOTTOM);
        w.setLayout(-1, -2); w.getAttributes().windowAnimations = android.R.style.Animation_InputMethod;
        content.measure(View.MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().widthPixels - dp(40), View.MeasureSpec.EXACTLY), 0);
        int max = (int) (getResources().getDisplayMetrics().heightPixels * (footer != null ? 0.64f : 0.72f)); if (content.getMeasuredHeight() > max) sv.setLayoutParams(new LinearLayout.LayoutParams(-1, max));
        d.show(); return d;
    }
    /** One row of a sheet: label, count on the right, checked state. */
    View sheetRow(String label, String right, boolean on, Runnable r) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setBackground(round(on ? ACC2 : 0x00000000, 14));
        row.addView(text(label, 15.5f, on ? ACC : FG, on), new LinearLayout.LayoutParams(0, -2, 1));
        if (right != null) row.addView(text(right, 14, on ? ACC : MUTED, false));
        if (on) { ImageView ck = icon(R.drawable.ln_selected, ACC, 18); ((LinearLayout.LayoutParams) ck.getLayoutParams()).leftMargin = dp(10); row.addView(ck); }
        row.setOnClickListener(v -> r.run()); return row;
    }
    // ---------- filters shared by photos and files ----------
    /** The button of the open filter sheet («Ver 234»), null when closed. */
    TextView applyBtn;
    interface Sections { void fill(LinearLayout c, Runnable upd); }
    static String number(int v) { return String.format(Locale.US, "%,d", v).replace(',', L.en ? ',' : '.'); }
    private boolean hiding; private final Set<String> unfolded = new HashSet<>(); private List<List<String>> saysYes; private List<String> saysNo;
    /** Pick «Ver solo» or «Esconder» once and then tap things. A sentence on top says what the list will show, and the button how many are left. */
    void filterSheet(String hint, String note, Set<String> want, Set<String> excl, Set<String> words, int now, Sections sections, Runnable changed) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); android.app.Dialog[] d = new android.app.Dialog[1]; hiding = false; unfolded.clear();
        TextView says = text("", 15, FG, false); says.setPadding(dp(14), dp(11), dp(14), dp(11)); says.setBackground(round(0xfff4f4fa, 16)); c.addView(says, lp(-1, -2, 4));
        LinearLayout seg = new LinearLayout(this); seg.setBackground(round(0xffe9e8f2, 99)); seg.setPadding(dp(4), dp(4), dp(4), dp(4)); TextView see = text("Ver solo", 15, FG, true), hide = text("Esconder", 15, FG, true);
        for (TextView t : new TextView[]{see, hide}) { t.setGravity(Gravity.CENTER); t.setPadding(0, dp(9), 0, dp(9)); seg.addView(t, new LinearLayout.LayoutParams(0, -2, 1)); } c.addView(seg, lp(-1, -2, 12));
        LinearLayout wr = new LinearLayout(this); wr.setGravity(Gravity.CENTER_VERTICAL); EditText w = new EditText(this); w.setHint(hint); w.setSingleLine(true); w.setTextSize(15); w.setTextColor(FG); w.setHintTextColor(MUTED);
        w.setBackground(round(0xfff0eff6, 99)); w.setPadding(dp(16), dp(11), dp(16), dp(11)); w.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE); wr.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
        TextView add = chip("Esconder", RED2, RED); LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, -2); al.leftMargin = dp(8); wr.addView(add, al); c.addView(wr, lp(-1, -2, 12));
        LinearLayout opts = new LinearLayout(this); opts.setOrientation(LinearLayout.VERTICAL); c.addView(opts);
        Runnable[] fill = new Runnable[1]; Runnable upd = () -> { fill[0].run(); changed.run(); };
        Runnable addWord = () -> { boolean any = false; for (String x : w.getText().toString().split(",")) if (x.trim().length() > 1) { words.add(x.trim().toLowerCase(new Locale("es"))); any = true; } if (any) { w.setText(""); upd.run(); } };
        add.setOnClickListener(v -> addWord.run()); w.setOnEditorActionListener((v, a, e) -> { addWord.run(); return false; });
        fill[0] = () -> { opts.removeAllViews(); refill = fill[0]; saysYes = new ArrayList<>(); saysNo = new ArrayList<>(); wr.setVisibility(hiding ? View.VISIBLE : View.GONE);
            see.setTextColor(hiding ? MUTED : 0xffffffff); see.setBackground(hiding ? null : round(ACC, 99)); hide.setTextColor(hiding ? 0xffffffff : MUTED); hide.setBackground(hiding ? round(RED, 99) : null); see.setSelected(!hiding); hide.setSelected(hiding);
            if (!words.isEmpty()) { List<View> l = new ArrayList<>(); for (String x : words) l.add(filterChip("«" + x + "»", -1, false, true, () -> { words.remove(x); upd.run(); })); opts.addView(sheetHeader("Palabras escondidas")); opts.addView(wrap(l)); }
            if (hiding && note != null) opts.addView(text(note, 12.5f, MUTED, false), lp(-1, -2, 6)); sections.fill(opts, upd); for (String x : words) saysNo.add("«" + x + "»"); says.setText(sentence(saysYes, saysNo)); };
        see.setOnClickListener(v -> { hiding = false; fill[0].run(); }); hide.setOnClickListener(v -> { hiding = true; fill[0].run(); }); fill[0].run();
        LinearLayout foot = new LinearLayout(this); TextView clr = button("Limpiar", 0xfff0eff6, FG); clr.setOnClickListener(v -> { want.clear(); excl.clear(); words.clear(); upd.run(); }); foot.addView(clr, new LinearLayout.LayoutParams(-2, -2));
        applyBtn = button("Ver " + number(now), ACC, 0xffffffff); applyBtn.setOnClickListener(v -> { addWord.run(); d[0].dismiss(); }); LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, -2, 1); bl.leftMargin = dp(8); foot.addView(applyBtn, bl);
        d[0] = sheet("Filtros", c, foot); d[0].setOnDismissListener(x -> { applyBtn = null; refill = null; });
        d[0].getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
    }
    private Runnable refill;
    /** Same section adds up («Fotos o Videos»), different sections narrow («y además»). */
    static String sentence(List<List<String>> yes, List<String> no) {
        if (yes.isEmpty() && no.isEmpty()) return "Ahora se ve todo. Elige abajo qué quieres ver o qué quieres esconder.";
        List<String> g = new ArrayList<>(); for (List<String> x : yes) g.add(String.join(" o ", x));
        return (g.isEmpty() ? "Se ve todo" : "Se ve solo: " + String.join(" + ", g)) + (no.isEmpty() ? "" : ", menos " + String.join(", ", no));
    }
    /** g[0] = header, the rest = keys. count: -1 = unknown; things with none are left out. Long sections show the first ones and «+N más». */
    void filterSection(LinearLayout c, String[] g, Set<String> want, Set<String> excl, Map<String, Integer> cnt, java.util.function.ToIntFunction<String> count, java.util.function.Function<String, String> label, Runnable upd) {
        List<View> l = new ArrayList<>(); List<String> on = new ArrayList<>(); int more = 0; boolean all = unfolded.contains(g[0]) || g.length <= 10;
        for (int i = 1; i < g.length; i++) { String k = g[i], s = label.apply(k); boolean yes = want.contains(k), no = excl.contains(k); Integer n0 = cnt.get(k); int n = n0 != null ? n0 : count.applyAsInt(k); cnt.put(k, n); if (n == 0 && !yes && !no) continue;
            if (yes) on.add(s); if (no) saysNo.add(s); if (!all && l.size() >= 6 && !yes && !no) { more++; continue; }
            l.add(filterChip(s, n, yes, no, () -> { if (yes || no) { want.remove(k); excl.remove(k); } else (hiding ? excl : want).add(k); upd.run(); })); }
        if (!on.isEmpty()) saysYes.add(on); if (l.isEmpty()) return;
        if (more > 0) { TextView t = chip("+" + more + " más", 0x00000000, ACC); t.setOnClickListener(v -> { unfolded.add(g[0]); if (refill != null) refill.run(); }); l.add(t); }
        c.addView(sheetHeader(g[0])); c.addView(wrap(l));
    }
    private TextView filterChip(String s, int n, boolean yes, boolean no, Runnable r) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder((yes ? "✓ " : no ? "✕ " : "") + s); int at = b.length();
        if (n >= 0) { b.append("  " + number(n)); b.setSpan(new android.text.style.ForegroundColorSpan(yes || no ? 0xccffffff : MUTED), at, b.length(), 0); b.setSpan(new android.text.style.RelativeSizeSpan(0.85f), at, b.length(), 0); }
        TextView t = chip("", yes ? ACC : no ? RED : 0xfff0eff6, yes || no ? 0xffffffff : FG); t.setText(b); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); t.setSelected(yes || no); t.setContentDescription((yes ? "Se ve: " : no ? "Escondido: " : "") + s); t.setOnClickListener(v -> r.run()); return t;
    }
    /** Chips one after another, as many per line as fit. */
    LinearLayout wrap(List<View> l) {
        LinearLayout box = new LinearLayout(this), row = null; box.setOrientation(LinearLayout.VERTICAL); int max = getResources().getDisplayMetrics().widthPixels - dp(40), w = 0;
        for (View v : l) { v.measure(View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST), 0); int z = v.getMeasuredWidth(); if (row == null || w + z > max) { row = new LinearLayout(this); box.addView(row, lp(-1, -2, box.getChildCount() == 0 ? 2 : 8)); w = 0; }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(z, -2); p.rightMargin = dp(8); row.addView(v, p); w += z + dp(8); }
        return box;
    }
    /** An active filter in plain words; a tap removes it. */
    TextView activeChip(String label, boolean yes, Runnable remove) {
        TextView t = chip(label + "  ✕", yes ? ACC2 : RED2, yes ? ACC : RED); t.setTextSize(13.5f); t.setSingleLine(true); t.setContentDescription("Quitar filtro: " + label); t.setOnClickListener(v -> remove.run());
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(8); t.setLayoutParams(l); return t;
    }
    TextView sheetHeader(String s) { TextView t = text(s.toUpperCase(new Locale("es")), 12, MUTED, true); t.setLetterSpacing(0.06f); t.setPadding(dp(14), dp(16), 0, dp(4)); return t; }
    TextView chip(String s, int bg, int fg) { TextView t = text(s, 14, fg, true); t.setPadding(dp(14), dp(8), dp(14), dp(8)); t.setBackground(round(bg, 99)); return t; }

    private List<Media.Item> restoring = new ArrayList<>(); private Runnable afterOther;
    void restore(List<Media.Item> items, Runnable after) { other(items, after, true); }
    void purge(List<Media.Item> items, Runnable after) { other(items, after, false); }
    private void other(List<Media.Item> items, Runnable after, boolean restore) {
        if (items.isEmpty()) return;
        if (items.get(0).binKey != null) {
            POOL.execute(() -> { int n = restore ? Bin.restore(this, items) : Bin.purge(items); if (restore) Media.markDone(this, items, false);
                runOnUiThread(() -> { Toast.makeText(this, n + (restore ? " restauradas a su lugar" : " borradas para siempre"), Toast.LENGTH_SHORT).show(); if (after != null) after.run(); }); });
            return;
        }
        List<Uri> uris = new ArrayList<>(); for (Media.Item it : items) uris.add(it.uri);
        restoring = new ArrayList<>(items); afterOther = after;
        try { startIntentSenderForResult((restore ? MediaStore.createTrashRequest(getContentResolver(), uris, false) : MediaStore.createDeleteRequest(getContentResolver(), uris)).getIntentSender(), restore ? REQ_RESTORE : REQ_PURGE, null, 0, 0, 0); }
        catch (Exception e) { Toast.makeText(this, "No se pudo", Toast.LENGTH_SHORT).show(); }
    }

    private List<Media.Item> trashing = new ArrayList<>();
    private Runnable afterTrash;
    /** Everything you chose goes, documents included: what to keep is your call. */
    void trash(List<Media.Item> items, Runnable after) {
        if (items.isEmpty()) { if (after != null) after.run(); return; }
        if (Bin.usable()) { // own trash: no system dialog, can't be wiped by WhatsApp
            Toast.makeText(this, "Moviendo a la papelera…", Toast.LENGTH_SHORT).show();
            POOL.execute(() -> { List<Media.Item> moved = Bin.put(this, items); runOnUiThread(() -> { trashing = new ArrayList<>(moved); afterTrash = after; onActivityResult(REQ_TRASH, RESULT_OK, null); }); });
            return;
        }
        List<Uri> uris = new ArrayList<>(); for (Media.Item it : items) uris.add(it.uri);
        trashing = new ArrayList<>(items); afterTrash = after;
        try { startIntentSenderForResult(MediaStore.createTrashRequest(getContentResolver(), uris, true).getIntentSender(), REQ_TRASH, null, 0, 0, 0); }
        catch (Exception e) { Toast.makeText(this, "No se pudo mover a la papelera", Toast.LENGTH_SHORT).show(); }
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_RESTORE || req == REQ_PURGE) {
            if (res == RESULT_OK) {
                if (req == REQ_RESTORE) Media.markDone(this, restoring, false);
                Toast.makeText(this, restoring.size() + (req == REQ_RESTORE ? " restauradas" : " borradas para siempre"), Toast.LENGTH_SHORT).show();
            }
            Runnable a = afterOther; afterOther = null; if (a != null) a.run(); return;
        }
        if (req != REQ_TRASH) return;
        if (res == RESULT_OK) {
            long freed = 0; int junk = 0; for (Media.Item it : trashing) { boolean moved; synchronized (Media.MOVED) { moved = Media.MOVED.remove(it.key()); } if (!moved) { freed += it.size; junk++; Learn.record(this, it, Ai.TRASH); } }
            Media.markDone(this, trashing, true);
            SharedPreferences p = Media.prefs(this);
            p.edit().putLong("freed", p.getLong("freed", 0) + freed).putInt("trashed", p.getInt("trashed", 0) + junk).apply();
            int moved = trashing.size() - junk;
            Toast.makeText(this, (moved > 0 ? moved + " con copia en «WhatsApp guardadas» (original a la papelera)" + (junk > 0 ? " · " : "") : "") + (junk > 0 ? junk + " a la papelera · " + Media.mb(freed) + " liberados" : ""), Toast.LENGTH_SHORT).show();
        }
        trashing = new ArrayList<>();
        Runnable a = afterTrash; afterTrash = null; if (a != null) a.run();
    }
    /** Once, the first time something goes into the vault. */
    void vaultNote() {
        if (isFinishing() || Media.prefs(this).getBoolean("vaultNote", false)) return; Media.prefs(this).edit().putBoolean("vaultNote", true).apply();
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Ahora solo existe en la bóveda").setMessage(VaultActivity.RISK + "\n\nHaz una copia de seguridad con contraseña para no depender de este celular.")
            .setPositiveButton("Hacer copia", (d, w) -> startActivity(new Intent(this, BackupActivity.class))).setNegativeButton("Después", null).show();
    }
    /** «Es…»: these photos are a person (new or one of yours) or a pet. */
    void pickPerson(List<Media.Item> l, Runnable after) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); android.app.Dialog[] d = new android.app.Dialog[1];
        Runnable[] done = new Runnable[1];
        java.util.function.Consumer<String> put = name -> { d[0].dismiss(); new Thread(() -> { Faces.assign(this, name, keysOf(l)); runOnUiThread(() -> {
            Toast.makeText(this, l.size() + (l.size() == 1 ? " foto" : " fotos") + " en " + name, Toast.LENGTH_SHORT).show(); if (after != null) after.run(); Auto.explain(this, "👤 " + name); }); }).start(); };
        c.addView(sheetRow("＋ Nueva persona…", null, false, () -> {
            android.widget.EditText e = new android.widget.EditText(this); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS); e.setHint("Nombre");
            FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Quién es?").setView(f)
                .setPositiveButton("Guardar", (x, w) -> { String n = e.getText().toString().trim(); if (!n.isEmpty()) put.accept(n); }).setNegativeButton("Cancelar", null).show(); }));
        c.addView(sheetRow("＋ Nueva mascota…", null, false, () -> {
            android.widget.EditText e = new android.widget.EditText(this); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS); e.setHint("Nombre de la mascota");
            FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Cómo se llama?").setView(f)
                .setPositiveButton("Guardar", (x, w) -> { String n = e.getText().toString().trim(); if (!n.isEmpty()) putPet(n, l, d[0], after); }).setNegativeButton("Cancelar", null).show(); }));
        List<String> pets = Find.pets(this);
        if (!pets.isEmpty()) c.addView(sheetHeader("Tus mascotas"));
        for (String n : pets) c.addView(sheetRow("🐾 " + n, null, false, () -> putPet(n, l, d[0], after)));
        List<String> names = new ArrayList<>(Faces.named(this).keySet());
        if (!names.isEmpty()) c.addView(sheetHeader("Tus personas"));
        for (String n : names) c.addView(sheetRow(n, null, false, () -> put.accept(n)));
        d[0] = sheet("¿Quién es?", c);
    }
    private void putPet(String name, List<Media.Item> l, android.app.Dialog d, Runnable after) {
        d.dismiss(); Find.addPet(this, name, keysOf(l));
        Toast.makeText(this, l.size() + (l.size() == 1 ? " foto" : " fotos") + " de " + name + " · búscala escribiendo «" + name + "»", Toast.LENGTH_LONG).show();
        if (after != null) after.run(); Auto.explain(this, "🐾 " + name);
    }
    static Set<String> keysOf(List<Media.Item> l) { Set<String> s = new HashSet<>(); for (Media.Item it : l) s.add(it.key()); return s; }
    // ---------- «Enviar»: one list everywhere (grid and viewer) ----------
    private static final String[][] DEST = {{"💬", "WhatsApp", "com.whatsapp"}, {"☁", "Google Fotos", "com.google.android.apps.photos"},
        {"📁", "Google Drive · ahí eliges o creas la carpeta", "com.google.android.apps.docs"}, {"🗂", "OneDrive · ahí eliges o creas la carpeta", "com.microsoft.skydrive"}};
    private List<Media.Item> sent; private boolean sentAway; private String sentTo;
    /** After «¿Y los originales?»: gone = they left this list (trash / moved). */
    void afterSend(List<Media.Item> l, boolean gone) {}
    void sendMenu(List<Media.Item> l) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); android.app.Dialog[] d = new android.app.Dialog[1];
        android.content.pm.PackageManager pm = getPackageManager(); Set<String> done = new HashSet<>();
        c.addView(sheetRow("📂  Carpeta en el celular · nueva o una tuya", null, false, () -> { d[0].dismiss(); pickFolder(l); }));
        for (String[] x : DEST) { if (pm.getLaunchIntentForPackage(x[2]) == null) continue; done.add(x[2]);
            c.addView(sheetRow(x[0] + "  " + x[1], null, false, () -> { d[0].dismiss(); sent = new ArrayList<>(l); sentAway = false; share(l, x[2], null); })); }
        boolean v = false; for (Media.Item it : l) if (it.video) v = true;
        List<android.content.pm.ResolveInfo> ri = pm.queryIntentActivities(new Intent(l.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE).setType(v ? "video/*" : "image/*"), 0);
        ri.sort((a, b) -> String.valueOf(a.loadLabel(pm)).compareToIgnoreCase(String.valueOf(b.loadLabel(pm))));
        boolean head = false;
        for (android.content.pm.ResolveInfo r : ri) { String pk = r.activityInfo.packageName; if (done.contains(pk) || pk.equals(getPackageName())) continue;
            if (!head) { c.addView(sheetHeader("Otras apps")); head = true; }
            String app = String.valueOf(r.loadLabel(pm)), act = r.activityInfo.name;
            LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(14), dp(9), dp(14), dp(9));
            ImageView ic = new ImageView(this); ic.setImageDrawable(r.loadIcon(pm)); row.addView(ic, new LinearLayout.LayoutParams(dp(28), dp(28)));
            TextView t = text(app, 15.5f, FG, false); t.setPadding(dp(14), 0, 0, 0); row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(x -> { d[0].dismiss(); sent = new ArrayList<>(l); sentAway = false; share(l, pk, act); }); c.addView(row); }
        d[0] = sheet("Enviar " + l.size() + (l.size() == 1 ? " archivo" : " archivos"), c);
    }
    void share(List<Media.Item> l, String pkg, String activity) {
        ArrayList<Uri> u = new ArrayList<>(); boolean v = false, p = false; for (Media.Item it : l) { u.add(shareable(it.uri)); if (it.video) v = true; else p = true; }
        Intent i = l.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, u.get(0)) : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u);
        i.setType(v && p ? "*/*" : v ? "video/*" : "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        sentTo = pkg; if (activity != null) i.setClassName(pkg, activity); else if (pkg != null) i.setPackage(pkg);
        try { startActivity(i); } catch (Exception e) { sent = null; startActivity(Intent.createChooser(i, "Enviar")); }
    }
    /** Pictures/<carpeta>: copies them there (they show up in the gallery), then asks what to do with the originals. */
    private void pickFolder(List<Media.Item> l) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); android.app.Dialog[] d = new android.app.Dialog[1];
        java.util.function.Consumer<String> go = name -> { d[0].dismiss();
            Set<String> mine = new LinkedHashSet<>(Media.prefs(this).getStringSet("myFolders", new HashSet<>())); mine.add(name); Media.prefs(this).edit().putStringSet("myFolders", mine).apply();
            Toast.makeText(this, "Copiando a Pictures/" + name + "…", Toast.LENGTH_SHORT).show();
            POOL.execute(() -> { int ok = 0; for (Media.Item it : l) if (Media.copyTo(this, it, "Pictures/" + name)) ok++; int k = ok;
                runOnUiThread(() -> { Toast.makeText(this, k + " en Pictures/" + name, Toast.LENGTH_SHORT).show(); sent = new ArrayList<>(l); sentAway = true; sentTo = null; originals(); }); }); };
        c.addView(sheetRow("＋ Nueva carpeta…", null, false, () -> {
            EditText e = new EditText(this); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); e.setHint("Ej. Referentes");
            FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Nombre de la carpeta").setView(f)
                .setPositiveButton("Crear", (x, w) -> { String n = e.getText().toString().trim().replaceAll("[/\\\\:*?\"<>|]", ""); if (!n.isEmpty()) go.accept(n); }).setNegativeButton("Cancelar", null).show(); }));
        List<String> mine = new ArrayList<>(new TreeSet<>(Media.prefs(this).getStringSet("myFolders", new HashSet<>())));
        if (!mine.isEmpty()) c.addView(sheetHeader("Tus carpetas"));
        for (String n : mine) c.addView(sheetRow("📂  " + n, null, false, () -> go.accept(n)));
        d[0] = sheet("¿A qué carpeta?", c);
    }
    private void originals() {
        if (sent == null || !sentAway) return; List<Media.Item> l = sent; sent = null;
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Y los originales?")
            .setMessage("¿Qué hago con " + (l.size() == 1 ? "el original" : "los " + l.size() + " originales") + "?")
            .setPositiveButton("Papelera (30 días)", (x, w) -> { if ("com.google.android.apps.photos".equals(sentTo)) Media.toPhotos(this, l); trash(l, () -> afterSend(l, true)); })
            .setNeutralButton("Carpeta «Enviados»", (x, w) -> POOL.execute(() -> { int ok = Media.moveTo(this, l, "Pictures/Enviados");
                runOnUiThread(() -> { Toast.makeText(this, ok + " movidos a Pictures/Enviados", Toast.LENGTH_SHORT).show(); afterSend(l, true); }); }))
            .setNegativeButton("Dejarlos", (x, w) -> afterSend(l, false)).show();
    }
}
