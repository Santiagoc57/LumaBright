package com.lumacontrol.via;

import android.content.Context;
import android.graphics.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Picture of a camera's spot for the alert: the city's photo when it has one, otherwise a small map
 * (OpenStreetMap tiles) with the camera marked and an arrow for the direction it watches. Cached on disk.
 */
class MapShot {
    static final int W = 720, H = 360, Z = 17;

    static File ownFile(Context c, Cams.Cam k) { File d = new File(c.getFilesDir(), "photos"); d.mkdirs(); return new File(d, k.id.replaceAll("[^a-zA-Z0-9.,-]", "_") + ".jpg"); }
    static boolean hasOwn(Context c, Cams.Cam k) { return ownFile(c, k).exists(); }
    /** Your own picture of the spot (e.g. a Street View screenshot you took), cropped to 2:1. */
    static boolean setOwn(Context c, Cams.Cam k, android.net.Uri u) {
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 2;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            if (b == null) return false;
            Bitmap out = crop(b);
            try (FileOutputStream f = new FileOutputStream(ownFile(c, k))) { out.compress(Bitmap.CompressFormat.JPEG, 88, f); }
            return true;
        } catch (Exception e) { return false; }
    }
    /** Opens Google Street View a few metres before the camera, looking the way traffic goes towards it. */
    static void streetView(Context c, Cams.Cam k) {
        double lat = k.lat, lon = k.lon; float yaw = Math.max(0, k.heading);
        if (k.heading >= 0) { double back = 45, r = Math.toRadians(k.heading); lat -= back * Math.cos(r) / 111320.0; lon -= back * Math.sin(r) / (111320.0 * Math.cos(Math.toRadians(k.lat))); }
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(String.format(java.util.Locale.US, "google.streetview:cbll=%.6f,%.6f&cbp=0,%.0f,0,0,0", lat, lon, yaw)));
        for (String pkg : new String[]{"com.google.android.apps.maps", "app.zaxor.android.apps.maps"}) {
            try { c.startActivity(new android.content.Intent(i).setPackage(pkg).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (Exception ignored) {}
        }
        c.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(String.format(java.util.Locale.US,
            "https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=%.6f,%.6f&heading=%.0f", lat, lon, yaw))).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    private static Bitmap crop(Bitmap b) {
        float k = Math.max((float) W / b.getWidth(), (float) H / b.getHeight());
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        float w = b.getWidth() * k, h = b.getHeight() * k;
        new Canvas(out).drawBitmap(b, null, new RectF((W - w) / 2, (H - h) / 2, (W + w) / 2, (H + h) / 2), new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    static Bitmap get(Context c, Cams.Cam k) {
        File own = ownFile(c, k);
        if (own.exists()) { Bitmap b = BitmapFactory.decodeFile(own.getPath()); if (b != null) return b; }
        File dir = new File(c.getCacheDir(), "shots"); dir.mkdirs();
        File f = new File(dir, k.id.replaceAll("[^a-zA-Z0-9.,-]", "_") + ".jpg");
        if (f.exists()) { Bitmap b = BitmapFactory.decodeFile(f.getPath()); if (b != null) return b; }
        Bitmap out = null;
        if (k.photo != null) out = photo(k.photo);
        if (out == null) out = map(k);
        if (out != null) try (FileOutputStream o = new FileOutputStream(f)) { out.compress(Bitmap.CompressFormat.JPEG, 85, o); } catch (Exception ignored) {}
        return out;
    }

    private static Bitmap photo(String url) {
        try {
            Bitmap b = BitmapFactory.decodeStream(open(url));
            if (b == null) return null;
            // Center-crop to 2:1.
            float k = Math.max((float) W / b.getWidth(), (float) H / b.getHeight());
            Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            float w = b.getWidth() * k, h = b.getHeight() * k;
            cv.drawBitmap(b, null, new RectF((W - w) / 2, (H - h) / 2, (W + w) / 2, (H + h) / 2), new Paint(Paint.FILTER_BITMAP_FLAG));
            return out;
        } catch (Exception e) { return null; }
    }

    private static Bitmap map(Cams.Cam k) {
        try {
            double n = Math.pow(2, Z);
            double px = (k.lon + 180) / 360 * n * 256;
            double latR = Math.toRadians(k.lat);
            double py = (1 - Math.log(Math.tan(latR) + 1 / Math.cos(latR)) / Math.PI) / 2 * n * 256;
            double left = px - W / 2.0, top = py - H / 2.0;
            Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            cv.drawColor(0xffe8e4dc);
            int tx0 = (int) Math.floor(left / 256), tx1 = (int) Math.floor((left + W) / 256);
            int ty0 = (int) Math.floor(top / 256), ty1 = (int) Math.floor((top + H) / 256);
            Paint pf = new Paint(Paint.FILTER_BITMAP_FLAG);
            int got = 0;
            for (int tx = tx0; tx <= tx1; tx++) for (int ty = ty0; ty <= ty1; ty++) {
                try {
                    Bitmap t = BitmapFactory.decodeStream(open("https://tile.openstreetmap.org/" + Z + "/" + tx + "/" + ty + ".png"));
                    if (t != null) { cv.drawBitmap(t, (float) (tx * 256 - left), (float) (ty * 256 - top), pf); got++; }
                } catch (Exception ignored) {}
            }
            if (got == 0) return null;
            float cx = W / 2f, cy = H / 2f;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            // Direction it watches.
            if (k.heading >= 0) {
                cv.save(); cv.rotate(k.heading, cx, cy);
                p.setColor(0xccff3b30); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(10); p.setStrokeCap(Paint.Cap.ROUND);
                cv.drawLine(cx, cy + 70, cx, cy - 60, p);
                Path ar = new Path(); ar.moveTo(cx, cy - 92); ar.lineTo(cx - 24, cy - 52); ar.lineTo(cx + 24, cy - 52); ar.close();
                p.setStyle(Paint.Style.FILL); cv.drawPath(ar, p);
                cv.restore();
            }
            // Marker.
            p.setStyle(Paint.Style.FILL); p.setColor(0x33000000); cv.drawCircle(cx + 2, cy + 3, 30, p);
            p.setColor("radar".equals(k.kind) ? 0xffff3b30 : 0xffffb300); cv.drawCircle(cx, cy, 28, p);
            p.setColor(0xffffffff); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5); cv.drawCircle(cx, cy, 28, p);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(k.limit > 0 ? 24 : 26);
            cv.drawText(k.limit > 0 ? String.valueOf(k.limit) : "📷", cx, cy + 9, p);
            // Attribution (required by OpenStreetMap).
            p.setTextSize(16); p.setTextAlign(Paint.Align.RIGHT); p.setTypeface(Typeface.DEFAULT);
            Paint bg = new Paint(); bg.setColor(0xb3ffffff);
            cv.drawRect(W - 190, H - 24, W, H, bg);
            p.setColor(0xff333333); cv.drawText("© OpenStreetMap", W - 8, H - 7, p);
            return out;
        } catch (Exception e) { return null; }
    }

    private static InputStream open(String u) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        h.setConnectTimeout(8000); h.setReadTimeout(10000);
        h.setRequestProperty("User-Agent", "LumaVia/1.0 (Android; personal speed-camera alerts)");
        return h.getInputStream();
    }
}
