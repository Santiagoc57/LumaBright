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
    static final int BG = 0xff000000, CARD = 0xff1c1c1e, SEP = 0xff38383a, FG = 0xffffffff, MUTED = 0xff8e8e93, ACC = 0xff0a84ff, GREEN = 0xff30d158, RED = 0xffff453a;
    static final int REQ_TRASH = 41;
    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    TextView text(CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); return t;
    }
    GradientDrawable round(int c, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(r)); return g; }
    TextView button(String s, int bg, int fg) {
        TextView b = text(s, 17, fg, true); b.setGravity(Gravity.CENTER); b.setPadding(dp(16), dp(15), dp(16), dp(15)); b.setBackground(round(bg, 14));
        b.setOnTouchListener((v, e) -> { if (e.getAction() == MotionEvent.ACTION_DOWN) v.setAlpha(0.6f); else if (e.getAction() != MotionEvent.ACTION_MOVE) v.setAlpha(1f); return false; });
        return b;
    }
    LinearLayout.LayoutParams lp(int w, int h, int top) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h); l.topMargin = dp(top); return l; }

    /** iOS large title. */
    TextView largeTitle(String s) { TextView t = text(s, 34, FG, true); t.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)); t.setLetterSpacing(-0.01f); return t; }
    /** iOS section caption above a grouped list. */
    TextView caption(String s) { TextView t = text(s.toUpperCase(new Locale("es")), 13, MUTED, false); t.setPadding(dp(16), dp(26), dp(16), dp(7)); return t; }
    /** iOS inset grouped list; add rows with {@link #row}. */
    LinearLayout group() { LinearLayout g = new LinearLayout(this); g.setOrientation(LinearLayout.VERTICAL); g.setBackground(round(CARD, 12)); return g; }
    View row(LinearLayout g, String icon, int iconBg, String title, String value, Runnable r) {
        if (g.getChildCount() > 0) { View sep = new View(this); sep.setBackgroundColor(SEP); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, 1); l.leftMargin = dp(icon == null ? 16 : 58); g.addView(sep, l); }
        LinearLayout r0 = new LinearLayout(this); r0.setGravity(Gravity.CENTER_VERTICAL); r0.setPadding(dp(16), dp(11), dp(14), dp(11)); r0.setMinimumHeight(dp(48));
        if (icon != null) { TextView ic = text(icon, 15, FG, false); ic.setGravity(Gravity.CENTER); ic.setBackground(round(iconBg, 7));
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(29), dp(29)); il.rightMargin = dp(13); r0.addView(ic, il); }
        r0.addView(text(title, 17, FG, false), new LinearLayout.LayoutParams(0, -2, 1));
        if (value != null) { TextView v = text(value, 17, MUTED, false); v.setSingleLine(true); v.setEllipsize(android.text.TextUtils.TruncateAt.END); v.setMaxWidth(dp(170)); r0.addView(v); }
        if (r != null) { r0.addView(text("  ›", 20, 0xff5a5a5e, false)); r0.setOnClickListener(x -> r.run());
            r0.setOnTouchListener((x, e) -> { if (e.getAction() == MotionEvent.ACTION_DOWN) x.setBackgroundColor(0xff2c2c2e); else if (e.getAction() != MotionEvent.ACTION_MOVE) x.setBackground(null); return false; }); }
        g.addView(r0); return r0;
    }
    void openViewer(Media.Item it) {
        startActivity(new Intent(this, ViewerActivity.class).putExtra("uri", it.uri.toString()).putExtra("video", it.video));
    }

    private List<Media.Item> trashing = new ArrayList<>();
    private Runnable afterTrash;
    void trash(List<Media.Item> items, Runnable after) {
        if (items.isEmpty()) { if (after != null) after.run(); return; }
        List<Uri> uris = new ArrayList<>(); for (Media.Item it : items) uris.add(it.uri);
        trashing = new ArrayList<>(items); afterTrash = after;
        try { startIntentSenderForResult(MediaStore.createTrashRequest(getContentResolver(), uris, true).getIntentSender(), REQ_TRASH, null, 0, 0, 0); }
        catch (Exception e) { Toast.makeText(this, "No se pudo mover a la papelera", Toast.LENGTH_SHORT).show(); }
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_TRASH) return;
        if (res == RESULT_OK) {
            long freed = 0; for (Media.Item it : trashing) freed += it.size;
            Media.markDone(this, trashing, true);
            SharedPreferences p = Media.prefs(this);
            p.edit().putLong("freed", p.getLong("freed", 0) + freed).putInt("trashed", p.getInt("trashed", 0) + trashing.size()).apply();
            Toast.makeText(this, trashing.size() + " a la papelera · " + Media.mb(freed) + " liberados", Toast.LENGTH_SHORT).show();
        }
        trashing = new ArrayList<>();
        Runnable a = afterTrash; afterTrash = null; if (a != null) a.run();
    }
}
