package com.lumacontrol.android;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.OutputStream;
import java.util.*;

/** Screenshot editor, Xiaomi style: drag the corners to crop, then Share / Save / Delete. */
public class ShotEditActivity extends Activity {
    private Uri src; private Bitmap bmp; private CropView crop;
    private final List<Uri> made = new ArrayList<>();
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        src = getIntent().getData();
        getWindow().setStatusBarColor(0xff000000); getWindow().setNavigationBarColor(0xff000000);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(0xff000000);
        TextView hint = new TextView(this); hint.setText("Arrastra las esquinas o los bordes para recortar"); hint.setTextColor(0xff9aa4ac); hint.setTextSize(13);
        hint.setGravity(Gravity.CENTER); hint.setPadding(0, dp(40), 0, dp(8)); root.addView(hint);
        crop = new CropView(this); root.addView(crop, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER); bar.setPadding(dp(12), dp(12), dp(12), dp(28));
        bar.addView(button("🗑", "Borrar", v -> confirmDelete()), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button("↺", "Restaurar", v -> crop.reset()), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button("📤", "Compartir", v -> doShare()), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button("✓", "Guardar", v -> doSave()), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bar);
        setContentView(root);
        new Thread(() -> {
            Bitmap x = null;
            try { x = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), src), (d, i, s) -> d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)); } catch (Exception ignored) {}
            Bitmap r = x;
            runOnUiThread(() -> { if (r == null) { Toast.makeText(this, "No se pudo abrir la captura", Toast.LENGTH_SHORT).show(); finish(); } else { bmp = r; crop.setBitmap(r); } });
        }).start();
    }
    private View button(String icon, String label, View.OnClickListener l) {
        TextView t = new TextView(this); t.setText(icon + "\n" + label); t.setTextColor(0xffeef2f5); t.setTextSize(13); t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(8), 0, dp(8));
        GradientDrawable g = new GradientDrawable(); g.setColor(0x1affffff); g.setCornerRadius(dp(16));
        t.setBackground(g); t.setOnClickListener(l);
        FrameLayout f = new FrameLayout(this); f.setPadding(dp(5), 0, dp(5), 0); f.addView(t, new FrameLayout.LayoutParams(-1, -2));
        return f;
    }

    /** The cropped picture saved as a new screenshot, or the original when nothing was cut. */
    private Uri result() {
        Rect r = crop.cropInBitmap();
        if (r == null || bmp == null || (r.width() >= bmp.getWidth() - 2 && r.height() >= bmp.getHeight() - 2)) return src;
        if (!made.isEmpty() && r.equals(lastCut)) return made.get(made.size() - 1);
        Bitmap out = Bitmap.createBitmap(bmp, r.left, r.top, r.width(), r.height());
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, "Screenshot_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + "_recorte.png");
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Screenshots");
        Uri u = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        if (u == null) return src;
        try (OutputStream os = getContentResolver().openOutputStream(u)) { out.compress(Bitmap.CompressFormat.PNG, 100, os); }
        catch (Exception e) { getContentResolver().delete(u, null, null); return src; }
        made.add(u); lastCut = new Rect(r);
        return u;
    }
    private Rect lastCut;

    private void doShare() {
        Uri u = result();
        Intent s = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        s.setClipData(ClipData.newRawUri("", u));
        shared = true;
        startActivity(Intent.createChooser(s, "Compartir captura").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }
    private boolean shared = false;
    @Override protected void onResume() {
        super.onResume();
        if (shared) { shared = false; new Handler(Looper.getMainLooper()).postDelayed(this::afterShare, 250); }
    }
    private void afterShare() {
        if (isFinishing()) return;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("¿Borrar la captura?")
            .setMessage("Ya la compartiste. Puedes borrarla para no llenar la galería (queda 30 días en la papelera).")
            .setPositiveButton("Borrar", (d, w) -> deleteAll()).setNegativeButton("Conservar", (d, w) -> finish()).show();
    }
    private void doSave() {
        Uri u = result();
        if (u.equals(src)) { finish(); return; }
        Toast.makeText(this, "✂️ Recorte guardado", Toast.LENGTH_SHORT).show();
        trash(Collections.singletonList(src), 2);   // replace the original with the crop
    }
    private void confirmDelete() { deleteAll(); }
    private void deleteAll() { List<Uri> all = new ArrayList<>(made); all.add(src); trash(all, 1); }
    private void trash(List<Uri> l, int req) {
        try {
            PendingIntent pi = MediaStore.createTrashRequest(getContentResolver(), l, true);
            startIntentSenderForResult(pi.getIntentSender(), req, null, 0, 0, 0);
        } catch (Exception e) { Toast.makeText(this, "No se pudo borrar", Toast.LENGTH_SHORT).show(); finish(); }
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 1) Toast.makeText(this, res == RESULT_OK ? "🗑 Captura borrada" : "No se borró", Toast.LENGTH_SHORT).show();
        PanelService.changed();
        finish();
    }

    /** Shows the picture fit to the view, with a movable crop frame. */
    static class CropView extends View {
        private Bitmap b; private final RectF dst = new RectF(), c = new RectF();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private int mode = 0; private float lx, ly; private final float d;
        CropView(Context ctx) { super(ctx); d = ctx.getResources().getDisplayMetrics().density; }
        void setBitmap(Bitmap x) { b = x; requestLayout(); fit(); c.set(dst); invalidate(); }
        void reset() { c.set(dst); invalidate(); }
        private void fit() {
            if (b == null || getWidth() == 0) return;
            float pad = 20 * d, w = getWidth() - 2 * pad, h = getHeight() - 2 * pad;
            float s = Math.min(w / b.getWidth(), h / b.getHeight());
            float bw = b.getWidth() * s, bh = b.getHeight() * s;
            dst.set((getWidth() - bw) / 2, (getHeight() - bh) / 2, (getWidth() + bw) / 2, (getHeight() + bh) / 2);
        }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { fit(); c.set(dst); }
        Rect cropInBitmap() {
            if (b == null || dst.width() <= 0) return null;
            float s = b.getWidth() / dst.width();
            Rect r = new Rect(Math.round((c.left - dst.left) * s), Math.round((c.top - dst.top) * s), Math.round((c.right - dst.left) * s), Math.round((c.bottom - dst.top) * s));
            r.intersect(0, 0, b.getWidth(), b.getHeight());
            return r.width() < 8 || r.height() < 8 ? null : r;
        }
        @Override protected void onDraw(Canvas cv) {
            if (b == null) return;
            cv.drawBitmap(b, null, dst, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xa0000000);
            cv.drawRect(dst.left, dst.top, dst.right, c.top, p); cv.drawRect(dst.left, c.bottom, dst.right, dst.bottom, p);
            cv.drawRect(dst.left, c.top, c.left, c.bottom, p); cv.drawRect(c.right, c.top, dst.right, c.bottom, p);
            p.setStyle(Paint.Style.STROKE); p.setColor(0xffffffff); p.setStrokeWidth(1.5f * d); cv.drawRect(c, p);
            p.setColor(0x55ffffff); p.setStrokeWidth(d);
            for (int i = 1; i < 3; i++) { float x = c.left + c.width() * i / 3, y = c.top + c.height() * i / 3; cv.drawLine(x, c.top, x, c.bottom, p); cv.drawLine(c.left, y, c.right, y, p); }
            p.setColor(0xffffffff); p.setStrokeWidth(4 * d); p.setStrokeCap(Paint.Cap.ROUND); float L = 22 * d;
            float[][] k = {{c.left, c.top, 1, 1}, {c.right, c.top, -1, 1}, {c.left, c.bottom, 1, -1}, {c.right, c.bottom, -1, -1}};
            for (float[] q : k) { cv.drawLine(q[0], q[1], q[0] + q[2] * L, q[1], p); cv.drawLine(q[0], q[1], q[0], q[1] + q[3] * L, p); }
            float mx = c.centerX(), my = c.centerY();
            cv.drawLine(mx - L / 2, c.top, mx + L / 2, c.top, p); cv.drawLine(mx - L / 2, c.bottom, mx + L / 2, c.bottom, p);
            cv.drawLine(c.left, my - L / 2, c.left, my + L / 2, p); cv.drawLine(c.right, my - L / 2, c.right, my + L / 2, p);
        }
        // mode bits: 1 left, 2 top, 4 right, 8 bottom, 16 move
        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY(), t = 32 * d, min = 48 * d;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mode = 0;
                    if (Math.abs(x - c.left) < t && y > c.top - t && y < c.bottom + t) mode |= 1;
                    if (Math.abs(x - c.right) < t && y > c.top - t && y < c.bottom + t) mode |= 4;
                    if (Math.abs(y - c.top) < t && x > c.left - t && x < c.right + t) mode |= 2;
                    if (Math.abs(y - c.bottom) < t && x > c.left - t && x < c.right + t) mode |= 8;
                    if (mode == 0 && c.contains(x, y)) mode = 16;
                    lx = x; ly = y; getParent().requestDisallowInterceptTouchEvent(true); return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = x - lx, dy = y - ly; lx = x; ly = y;
                    if (mode == 16) {
                        dx = Math.max(dst.left - c.left, Math.min(dst.right - c.right, dx)); dy = Math.max(dst.top - c.top, Math.min(dst.bottom - c.bottom, dy));
                        c.offset(dx, dy);
                    } else {
                        if ((mode & 1) != 0) c.left = Math.max(dst.left, Math.min(c.right - min, c.left + dx));
                        if ((mode & 4) != 0) c.right = Math.min(dst.right, Math.max(c.left + min, c.right + dx));
                        if ((mode & 2) != 0) c.top = Math.max(dst.top, Math.min(c.bottom - min, c.top + dy));
                        if ((mode & 8) != 0) c.bottom = Math.min(dst.bottom, Math.max(c.top + min, c.bottom + dy));
                    }
                    invalidate(); return true;
                }
            }
            return true;
        }
    }
}
