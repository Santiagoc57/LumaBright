package com.lumacontrol.filtro;

import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.util.Size;
import android.view.*;
import android.widget.*;
import java.util.*;

/**
 * In-app viewer: pinch-zoom photos, play videos, swipe left / right to the next one.
 * Top: discard / keep / vault at once. Bottom: wallpaper / open with / send. Tap the photo to hide or show the bars.
 */
public class ViewerActivity extends Ui {
    /** The list it was opened from (set by the grid just before opening). */
    static List<Media.Item> list; static volatile boolean changed;
    private List<Media.Item> items; private int index; private boolean secure;
    private FrameLayout stage; private LinearLayout top, bottom; private boolean zoomed, barsOn = true;
    private GestureDetector swipe;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        secure = getIntent().getBooleanExtra("secure", false);
        if (secure) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (list != null && !secure) { items = new ArrayList<>(list); index = Math.max(0, Math.min(items.size() - 1, getIntent().getIntExtra("index", 0))); }
        list = null;
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(0xff000000);
        stage = new FrameLayout(this); root.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        // top: close + discard / keep / vault
        top = pill(); FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL); tl.topMargin = dp(40); root.addView(top, tl);
        act(top, R.drawable.ln_close, "Cerrar", this::finish);
        if (!secure && items != null) {
            sep(top);
            act(top, R.drawable.ln_trash, "Papelera", this::trashOne);
            act(top, R.drawable.ln_heart, "Guardar", this::keepOne);
            act(top, R.drawable.ln_lock, "Bóveda", this::vaultOne);
            act(top, R.drawable.ln_person, "Es una persona o mascota", () -> { Media.Item it = cur(); if (it != null) pickPerson(Collections.singletonList(it), () -> changed = true); });
        }
        // bottom: wallpaper / open with / send
        if (!secure) {
            bottom = pill(); FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); bl.bottomMargin = dp(28); root.addView(bottom, bl);
        }
        swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onFling(MotionEvent a, MotionEvent e, float vx, float vy) {
                if (zoomed || items == null || a == null || Math.abs(vx) < Math.abs(vy) * 1.5f || Math.abs(e.getX() - a.getX()) < dp(60)) return false;
                go(vx < 0 ? 1 : -1); return true; }
        });
        setContentView(root);
        show();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e) { if (swipe != null && e.getPointerCount() == 1) swipe.onTouchEvent(e); return super.dispatchTouchEvent(e); }

    private Media.Item cur() { return items == null || items.isEmpty() ? null : items.get(index); }
    private Uri uri() { Media.Item it = cur(); return it != null ? it.uri : Uri.parse(getIntent().getStringExtra("uri")); }
    private boolean video() { Media.Item it = cur(); return it != null ? it.video : getIntent().getBooleanExtra("video", false); }

    private void go(int d) {
        int n = index + d; if (n < 0 || n >= items.size()) { Toast.makeText(this, d > 0 ? "Es la última" : "Es la primera", Toast.LENGTH_SHORT).show(); return; }
        index = n; stage.setTranslationX(d * dp(40)); stage.setAlpha(0.4f); stage.animate().translationX(0).alpha(1).setDuration(160).start(); show();
    }
    private void show() {
        stage.removeAllViews(); zoomed = false; Uri uri = uri(); boolean video = video();
        if (video) {
            VideoView vv = new VideoView(this);
            MediaController mc = new MediaController(this); mc.setAnchorView(vv); vv.setMediaController(mc);
            vv.setVideoURI(uri); vv.setOnPreparedListener(mp -> { mp.setLooping(true); vv.start(); mc.show(2500); });
            stage.addView(vv, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        } else {
            ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.MATRIX);
            stage.addView(iv, new FrameLayout.LayoutParams(-1, -1)); int at = index;
            new Thread(() -> {
                Bitmap bm = null;
                try { bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (d, info, src) -> {
                    Size s = info.getSize(); int max = Math.max(s.getWidth(), s.getHeight()); if (max > 3000) d.setTargetSampleSize(max / 2000); }); } catch (Exception ignored) {}
                Bitmap f = bm; runOnUiThread(() -> { if (at != index || isFinishing()) return; if (f != null) { iv.setImageBitmap(f); zoom(iv, f); } });
            }).start();
        }
        if (bottom != null) {
            bottom.removeAllViews();
            if (!video) act(bottom, R.drawable.ln_wallpaper, "Poner de fondo", () -> wallpaper(uri));
            act(bottom, R.drawable.ln_open, "Abrir en la galería", () -> { Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(shareable(uri), video ? "video/*" : "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { startActivity(i); } catch (Exception e) { Toast.makeText(this, "No hay app para abrirla", Toast.LENGTH_SHORT).show(); } });
            Media.Item it0 = cur();
            if (it0 != null && it0.binKey == null) act(bottom, R.drawable.ln_similar, "Buscar parecidas", () -> similarTo(Collections.singletonList(it0)));
            String key0 = it0 == null && !secure ? getIntent().getStringExtra("key") : null; // opened from «Una por una»
            if (key0 != null) act(bottom, R.drawable.ln_similar, "Buscar parecidas", () -> startActivity(new Intent(this, AllActivity.class).putExtra("like", key0)));
            act(bottom, R.drawable.ln_share, "Enviar", () -> { if (it0 != null) sendMenu(Collections.singletonList(it0)); else { Intent i = new Intent(Intent.ACTION_SEND).setType(video ? "video/*" : "image/*").putExtra(Intent.EXTRA_STREAM, shareable(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); startActivity(Intent.createChooser(i, "Enviar")); } });
        }
    }
    @Override void afterSend(List<Media.Item> l, boolean gone) { if (gone) removeCur("Listo"); }
    // ---- one-tap decisions on the photo you are looking at ----
    private void removeCur(String msg) {
        changed = true; Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        items.remove(index); if (items.isEmpty()) { finish(); return; } if (index >= items.size()) index = items.size() - 1; show();
    }
    private void trashOne() { Media.Item it = cur(); if (it == null) return; trash(Collections.singletonList(it), () -> removeCur("A la papelera")); }
    private void keepOne() {
        Media.Item it = cur(); if (it == null) return;
        new Thread(() -> { boolean ok = Media.keep(this, it); if (ok) Media.markDone(this, Collections.singletonList(it), true);
            runOnUiThread(() -> { if (!ok) { Toast.makeText(this, "No se pudo guardar", Toast.LENGTH_SHORT).show(); return; }
                if (it.wa()) trash(Collections.singletonList(it), () -> removeCur("Guardada ♥")); else removeCur("Guardada ♥"); }); }).start();
    }
    private void vaultOne() {
        Media.Item it = cur(); if (it == null) return;
        Vault.unlock(this, "Mover a la bóveda", () -> new Thread(() -> { boolean ok = Vault.add(this, it) != null;
            runOnUiThread(() -> { if (!ok) { Toast.makeText(this, "No se pudo cifrar", Toast.LENGTH_SHORT).show(); return; }
                purge(Collections.singletonList(it), () -> { Media.markDone(this, Collections.singletonList(it), true); removeCur("Cifrada en la bóveda 🔒"); vaultNote(); }); }); }).start());
    }
    // ---- bars, same style as the selection bar ----
    private LinearLayout pill() { LinearLayout p = new LinearLayout(this); p.setGravity(Gravity.CENTER_VERTICAL); p.setPadding(dp(8), dp(4), dp(8), dp(4)); p.setBackground(round(CARD, 99)); p.setElevation(dp(10)); return p; }
    private void sep(LinearLayout p) { View s = new View(this); s.setBackgroundColor(SEP); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(1), dp(24)); l.setMargins(dp(4), 0, dp(4), 0); p.addView(s, l); }
    private void act(LinearLayout p, int ic, String name, Runnable r) {
        ImageView b = new ImageView(this); b.setImageResource(ic); b.setColorFilter(FG); b.setPadding(dp(11), dp(11), dp(11), dp(11)); b.setContentDescription(name);
        press(b, r); b.setOnLongClickListener(v -> { Toast.makeText(this, name, Toast.LENGTH_SHORT).show(); return true; });
        p.addView(b, new LinearLayout.LayoutParams(dp(46), dp(46)));
    }
    private void toggleBars() { barsOn = !barsOn; for (View v : new View[]{top, bottom}) if (v != null) v.animate().alpha(barsOn ? 1 : 0).withEndAction(() -> v.setVisibility(barsOn ? View.VISIBLE : View.GONE)).withStartAction(() -> v.setVisibility(View.VISIBLE)).setDuration(150).start(); }
    /** Android's own «set as wallpaper» (crop, home / lock / both); falls back to «Usar como…». */
    private void wallpaper(Uri uri) {
        try { startActivity(android.app.WallpaperManager.getInstance(this).getCropAndSetWallpaperIntent(uri)); return; } catch (Exception ignored) {}
        Intent i = new Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(shareable(uri), "image/*").putExtra("mimeType", "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(Intent.createChooser(i, "Usar como fondo")); } catch (Exception e) { Toast.makeText(this, "No se pudo abrir el fondo de pantalla", Toast.LENGTH_SHORT).show(); }
    }
    /** Fit, then pinch to zoom, drag to pan (when zoomed), double tap to reset. */
    private void zoom(ImageView iv, Bitmap bm) {
        Matrix m = new Matrix(); float[] base = {1}, scale = {1};
        iv.post(() -> {
            float s = Math.min((float) iv.getWidth() / bm.getWidth(), (float) iv.getHeight() / bm.getHeight()); base[0] = scale[0] = s;
            m.setScale(s, s); m.postTranslate((iv.getWidth() - bm.getWidth() * s) / 2f, (iv.getHeight() - bm.getHeight() * s) / 2f); iv.setImageMatrix(m);
        });
        ScaleGestureDetector sg = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector g) { m.postScale(g.getScaleFactor(), g.getScaleFactor(), g.getFocusX(), g.getFocusY()); scale[0] *= g.getScaleFactor(); zoomed = scale[0] > base[0] * 1.05f; iv.setImageMatrix(m); return true; }
        });
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) { if (!zoomed) return false; m.postTranslate(-dx, -dy); iv.setImageMatrix(m); return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { toggleBars(); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                float s = base[0]; scale[0] = s; zoomed = false; m.setScale(s, s); m.postTranslate((iv.getWidth() - bm.getWidth() * s) / 2f, (iv.getHeight() - bm.getHeight() * s) / 2f); iv.setImageMatrix(m); return true; }
        });
        iv.setOnTouchListener((v, e) -> { sg.onTouchEvent(e); if (!sg.isInProgress()) gd.onTouchEvent(e); return true; });
    }
}
