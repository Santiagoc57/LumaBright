package com.lumacontrol.filtro;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.Size;
import android.view.*;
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
        if (!getIntent().getBooleanExtra("secure", false) && "content".equals(uri.getScheme())) {
            TextView sh = shareButton(() -> shareWhatsApp(uri, getIntent().getBooleanExtra("video", false)));
            FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.BOTTOM | Gravity.END); sl.bottomMargin = dp(90); sl.rightMargin = dp(20); root.addView(sh, sl);
        }
        setContentView(root);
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
            @Override public boolean onDoubleTap(MotionEvent e) {
                float s = base[0]; m.setScale(s, s); m.postTranslate((iv.getWidth() - bm.getWidth() * s) / 2f, (iv.getHeight() - bm.getHeight() * s) / 2f); iv.setImageMatrix(m); return true; }
        });
        iv.setOnTouchListener((v, e) -> { sg.onTouchEvent(e); if (!sg.isInProgress()) gd.onTouchEvent(e); return true; });
    }
}
