package com.lumacontrol.filtro;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.Size;
import android.content.Intent;
import android.view.*;
import java.util.*;
import android.widget.*;

/** In-app viewer: pinch-zoom photos, play videos with the usual controls. */
public class ViewerActivity extends Ui {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uri uri = Uri.parse(getIntent().getStringExtra("uri"));
        if (getIntent().getBooleanExtra("secure", false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(0xff000000);
        if (getIntent().getBooleanExtra("video", false)) {
            VideoView vv = new VideoView(this);
            MediaController mc = new MediaController(this); mc.setAnchorView(vv); vv.setMediaController(mc);
            vv.setVideoURI(uri); vv.setOnPreparedListener(mp -> { mp.setLooping(true); vv.start(); mc.show(2500); });
            root.addView(vv, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        } else {
            ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.MATRIX);
            root.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            new Thread(() -> {
                Bitmap bm = null;
                try { bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (d, info, src) -> {
                    Size s = info.getSize(); int max = Math.max(s.getWidth(), s.getHeight()); if (max > 3000) d.setTargetSampleSize(max / 2000); }); } catch (Exception ignored) {}
                Bitmap f = bm; runOnUiThread(() -> { if (f != null) { iv.setImageBitmap(f); zoom(iv, f); } });
            }).start();
        }
        TextView close = text("✕", 20, 0xffffffff, false); close.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(0x66333333); close.setBackground(d);
        close.setOnClickListener(v -> finish());
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.END); cl.topMargin = dp(40); cl.rightMargin = dp(16);
        root.addView(close, cl);
        if (!getIntent().getBooleanExtra("secure", false)) {
            info = info(uri, getIntent().getBooleanExtra("video", false));
            FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM); il.setMargins(dp(12), 0, dp(12), dp(24)); root.addView(info, il);
        }
        setContentView(root);
    }
    private View info;
    /** Where it is saved + Fondo / Abrir con / Enviar. Tap the photo to hide or show it. */
    private View info(Uri uri, boolean video) {
        LinearLayout p = new LinearLayout(this); p.setOrientation(LinearLayout.VERTICAL); p.setPadding(dp(16), dp(12), dp(16), dp(12)); p.setBackground(round(0xcc1b1b23, 22));
        TextView where = text("", 13.5f, 0xffffffff, true), meta = text("", 12.5f, 0xffc8c8d4, false); p.addView(where); p.addView(meta, lp(-1, -2, 2));
        new Thread(() -> {
            String path = null, name = null; long size = 0, date = 0; int w = 0, h = 0;
            if ("file".equals(uri.getScheme())) { java.io.File f = new java.io.File(uri.getPath()); path = f.getParent(); name = f.getName(); size = f.length(); date = f.lastModified(); }
            else try (android.database.Cursor cu = getContentResolver().query(uri, new String[]{android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                    android.provider.MediaStore.MediaColumns.SIZE, android.provider.MediaStore.MediaColumns.WIDTH, android.provider.MediaStore.MediaColumns.HEIGHT,
                    android.provider.MediaStore.MediaColumns.DATE_TAKEN, android.provider.MediaStore.MediaColumns.DATE_MODIFIED}, null, null, null)) {
                if (cu != null && cu.moveToFirst()) { path = cu.getString(0); name = cu.getString(1); size = cu.getLong(2); w = cu.getInt(3); h = cu.getInt(4); date = cu.getLong(5); if (date == 0) date = cu.getLong(6) * 1000; }
            } catch (Exception ignored) {}
            String pretty = path == null ? "—" : path.replace("Android/media/com.whatsapp/WhatsApp/Media/", "WhatsApp › ").replaceAll("/$", "").replace("/", " › ");
            String chat = getIntent().getStringExtra("chat");
            String m = (date > 0 ? new java.text.SimpleDateFormat("d MMM yyyy · h:mm a", new Locale("es")).format(new Date(date)) : "") + (size > 0 ? " · " + Media.mb(size) : "") + (w > 0 ? " · " + w + "×" + h : "")
                + (chat != null && !Media.NO_CHAT.equals(chat) ? "\nChat: " + chat : "") + (name != null ? "\n" + name : "");
            String full = (path == null ? "" : path) + (name == null ? "" : name);
            runOnUiThread(() -> { where.setText("📍 " + pretty); meta.setText(m);
                where.setOnLongClickListener(v -> { getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("ruta", full)); Toast.makeText(this, "Ruta copiada", Toast.LENGTH_SHORT).show(); return true; }); });
        }).start();
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER); p.addView(row, lp(-1, -2, 10));
        if (!video) btn(row, "🖼", "Fondo", () -> wallpaper(uri));
        btn(row, "📂", "Abrir con…", () -> { Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, video ? "video/*" : "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { startActivity(Intent.createChooser(i, "Abrir con")); } catch (Exception e) { Toast.makeText(this, "No hay app para abrirla", Toast.LENGTH_SHORT).show(); } });
        btn(row, "↗", "Enviar", () -> { Intent i = new Intent(Intent.ACTION_SEND).setType(video ? "video/*" : "image/*").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Enviar")); });
        return p;
    }
    private void btn(LinearLayout row, String ic, String label, Runnable r) {
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setGravity(Gravity.CENTER); b.setPadding(dp(6), dp(6), dp(6), dp(4));
        b.addView(text(ic, 20, 0xffffffff, false)); TextView t = text(label, 12, 0xffffffff, true); t.setGravity(Gravity.CENTER); b.addView(t);
        b.setBackground(round(0x22ffffff, 14)); press(b, r);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1); l.setMargins(dp(4), 0, dp(4), 0); row.addView(b, l);
    }
    /** Android's own «set as wallpaper» (crop, home / lock / both); falls back to «Usar como…». */
    private void wallpaper(Uri uri) {
        try { startActivity(android.app.WallpaperManager.getInstance(this).getCropAndSetWallpaperIntent(uri)); return; } catch (Exception ignored) {}
        Intent i = new Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(uri, "image/*").putExtra("mimeType", "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(Intent.createChooser(i, "Usar como fondo")); } catch (Exception e) { Toast.makeText(this, "No se pudo abrir el fondo de pantalla", Toast.LENGTH_SHORT).show(); }
    }
    /** Fit, then pinch to zoom, drag to pan, double tap to reset. */
    private void zoom(ImageView iv, Bitmap bm) {
        Matrix m = new Matrix(); float[] base = {1};
        iv.post(() -> {
            float s = Math.min((float) iv.getWidth() / bm.getWidth(), (float) iv.getHeight() / bm.getHeight()); base[0] = s;
            m.setScale(s, s); m.postTranslate((iv.getWidth() - bm.getWidth() * s) / 2f, (iv.getHeight() - bm.getHeight() * s) / 2f); iv.setImageMatrix(m);
        });
        ScaleGestureDetector sg = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector g) { m.postScale(g.getScaleFactor(), g.getScaleFactor(), g.getFocusX(), g.getFocusY()); iv.setImageMatrix(m); return true; }
        });
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) { m.postTranslate(-dx, -dy); iv.setImageMatrix(m); return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { if (info != null) info.setVisibility(info.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                float s = base[0]; m.setScale(s, s); m.postTranslate((iv.getWidth() - bm.getWidth() * s) / 2f, (iv.getHeight() - bm.getHeight() * s) / 2f); iv.setImageMatrix(m); return true; }
        });
        iv.setOnTouchListener((v, e) -> { sg.onTouchEvent(e); if (!sg.isInProgress()) gd.onTouchEvent(e); return true; });
    }
}
