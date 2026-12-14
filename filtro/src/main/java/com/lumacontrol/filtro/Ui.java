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
    static final int BG = 0xff0e1116, CARD = 0xff1a1f27, FG = 0xffeef3f7, MUTED = 0xff8d9aa7, ACC = 0xff5ec8ff, GREEN = 0xff25d366, RED = 0xffff5a5a;
    static final int REQ_TRASH = 41;
    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    TextView text(CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); return t;
    }
    GradientDrawable round(int c, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(r)); return g; }
    TextView button(String s, int bg, int fg) {
        TextView b = text(s, 16, fg, true); b.setGravity(Gravity.CENTER); b.setPadding(dp(16), dp(15), dp(16), dp(15)); b.setBackground(round(bg, 99)); return b;
    }
    LinearLayout.LayoutParams lp(int w, int h, int top) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h); l.topMargin = dp(top); return l; }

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
