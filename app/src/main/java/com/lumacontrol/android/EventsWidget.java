package com.lumacontrol.android;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;
import java.util.List;

/**
 * "Luma Eventos": a real home-screen widget (fixed, placed under the clock) that fills with what is happening —
 * music, calls, orders, rides, downloads, timers — up to 3 stacked glass cards, and empties when they end.
 */
public class EventsWidget extends AppWidgetProvider {
    static final String MEDIA = "com.lumacontrol.android.EV_MEDIA";
    static final float[] SPEEDS = {1f, 1.25f, 1.5f, 1.75f, 2f};
    private static final int[] S = {R.id.ev_s0, R.id.ev_s1, R.id.ev_s2}, I = {R.id.ev_i0, R.id.ev_i1, R.id.ev_i2},
        T = {R.id.ev_t0, R.id.ev_t1, R.id.ev_t2}, X = {R.id.ev_x0, R.id.ev_x1, R.id.ev_x2}, P = {R.id.ev_p0, R.id.ev_p1, R.id.ev_p2};
    private static final int[] SP = {R.id.ev_sp0, R.id.ev_sp1, R.id.ev_sp2, R.id.ev_sp3, R.id.ev_sp4};
    private static final int[] C = {R.id.ev_c0, R.id.ev_c1, R.id.ev_c2};

    static class Ev {
        CharSequence title, text; Bitmap img; int max, prog; boolean ind, media, playing, youtube; PendingIntent open;
        String key; // what the ✕ hides
        boolean call, pin;
    }
    private static String lastSig;

    static boolean placed(Context c) {
        int[] ids = AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, EventsWidget.class));
        return ids != null && ids.length > 0;
    }

    static Bitmap bitmap(Drawable d, int size) {
        if (d == null) return null;
        if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) return scale(((BitmapDrawable) d).getBitmap(), size);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b); d.setBounds(0, 0, size, size); d.draw(cv);
        return b;
    }
    static Bitmap scale(Bitmap b, int size) {
        if (b == null) return null;
        if (b.getWidth() <= size && b.getHeight() <= size) return b;
        float k = (float) size / Math.max(b.getWidth(), b.getHeight());
        return Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
    }

    /** Media item first (slot 0 has the controls); up to 3 cards. Skips redraws when nothing changed. */
    static void push(Context c, List<Ev> evs, float speed) {
        if (!placed(c)) return;
        StringBuilder sig = new StringBuilder();
        for (Ev e : evs) sig.append(e.key).append('|').append(e.title).append('|').append(e.text).append('|').append(e.prog).append('|').append(e.playing).append('|').append(e.img == null ? 0 : e.img.getGenerationId()).append(';');
        sig.append(speed);
        String sg = sig.toString();
        if (sg.equals(lastSig)) return;
        lastSig = sg;
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_events);
        boolean crowded = evs.size() > 1 && evs.get(0).media;   // music card is tall: keep the rest to one compact line
        v.setViewVisibility(R.id.ev_m, View.GONE);
        for (int i = 0; i < 3; i++) {
            if (i >= evs.size()) { v.setViewVisibility(S[i], View.GONE); continue; }
            Ev e = evs.get(i);
            if (i == 0 && e.media) { media(c, v, e, speed); v.setViewVisibility(S[0], View.GONE); continue; }
            v.setViewVisibility(S[i], View.VISIBLE);
            v.setTextViewText(T[i], e.title == null ? "" : e.title);
            v.setTextViewText(X[i], e.text == null ? "" : e.text);
            v.setViewVisibility(X[i], e.text == null || e.text.length() == 0 ? View.GONE : View.VISIBLE);
            v.setViewVisibility(I[i], e.pin ? View.GONE : View.VISIBLE);
            boolean multi = e.pin && !crowded;
            v.setBoolean(T[i], "setSingleLine", !multi); v.setInt(T[i], "setMaxLines", multi ? 3 : 1);
            if (e.pin) { int d = Math.round(c.getResources().getDisplayMetrics().density * (crowded ? 8 : 12)); v.setViewPadding(S[i], d * 2, d, d, d); v.setTextViewTextSize(T[i], android.util.TypedValue.COMPLEX_UNIT_SP, crowded ? 15 : 17); }
            if (e.img != null) v.setImageViewBitmap(I[i], e.img); else v.setImageViewResource(I[i], R.drawable.qs_bell);
            if (e.max > 0 || e.ind) { v.setViewVisibility(P[i], View.VISIBLE); v.setProgressBar(P[i], Math.max(1, e.max), e.prog, e.ind); }
            else v.setViewVisibility(P[i], View.GONE);
            if (e.open != null) v.setOnClickPendingIntent(S[i], e.open);
            Intent ci = new Intent(MEDIA).setClass(c, EventsWidget.class).putExtra("cmd", "close").putExtra("key", e.key);
            v.setOnClickPendingIntent(C[i], PendingIntent.getBroadcast(c, 70 + i, ci, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            if (i == 0) {
                int vis = e.media ? View.VISIBLE : View.GONE;
                v.setViewVisibility(R.id.ev_prev, vis); v.setViewVisibility(R.id.ev_play, vis); v.setViewVisibility(R.id.ev_next, vis);
                v.setViewVisibility(R.id.ev_speed, e.media && e.youtube && Build.VERSION.SDK_INT >= 29 ? View.VISIBLE : View.GONE);
                if (e.media) {
                    v.setImageViewResource(R.id.ev_play, e.playing ? R.drawable.qs_pause : R.drawable.qs_play);
                    v.setOnClickPendingIntent(R.id.ev_prev, cmd(c, "prev", 0, 81));
                    v.setOnClickPendingIntent(R.id.ev_play, cmd(c, e.playing ? "pause" : "play", 0, 82));
                    v.setOnClickPendingIntent(R.id.ev_next, cmd(c, "next", 0, 83));
                    for (int k = 0; k < SP.length; k++) {
                        v.setOnClickPendingIntent(SP[k], cmd(c, "speed", SPEEDS[k], 90 + k));
                        boolean on = Math.abs(speed - SPEEDS[k]) < 0.01f;
                        v.setInt(SP[k], "setBackgroundResource", on ? R.drawable.widget_btn_on : R.drawable.widget_btn);
                    }
                }
            }
        }
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        m.updateAppWidget(m.getAppWidgetIds(new ComponentName(c, EventsWidget.class)), v);
    }

    /** Design B: big cover art with title over it, one speed chip that cycles, centered controls. */
    private static void media(Context c, RemoteViews v, Ev e, float speed) {
        v.setViewVisibility(R.id.ev_m, View.VISIBLE);
        if (e.img != null) v.setImageViewBitmap(R.id.ev_mimg, e.img); else v.setImageViewResource(R.id.ev_mimg, R.drawable.qs_movie);
        v.setTextViewText(R.id.ev_mt, e.title == null ? "" : e.title);
        v.setTextViewText(R.id.ev_mx, e.text == null ? "" : e.text);
        if (e.max > 0) { v.setViewVisibility(R.id.ev_mp, View.VISIBLE); v.setProgressBar(R.id.ev_mp, e.max, e.prog, false); } else v.setViewVisibility(R.id.ev_mp, View.GONE);
        if (e.open != null) { v.setOnClickPendingIntent(R.id.ev_mimg, e.open); }
        v.setOnClickPendingIntent(R.id.ev_mc, PendingIntent.getBroadcast(c, 69, new Intent(MEDIA).setClass(c, EventsWidget.class).putExtra("cmd", "close").putExtra("key", e.key), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        v.setImageViewResource(R.id.ev_mplay, e.playing ? R.drawable.qs_pause : R.drawable.qs_play);
        v.setOnClickPendingIntent(R.id.ev_mprev, cmd(c, "prev", 0, 81));
        v.setOnClickPendingIntent(R.id.ev_mplay, cmd(c, e.playing ? "pause" : "play", 0, 82));
        v.setOnClickPendingIntent(R.id.ev_mnext, cmd(c, "next", 0, 83));
        boolean sp = e.youtube && Build.VERSION.SDK_INT >= 29;
        v.setViewVisibility(R.id.ev_msp, sp ? View.VISIBLE : View.GONE);
        if (sp) {
            int[] ms = {R.id.ev_ms0, R.id.ev_ms1, R.id.ev_ms2, R.id.ev_ms3, R.id.ev_ms4};
            for (int k = 0; k < ms.length; k++) {
                boolean on = Math.abs(speed - SPEEDS[k]) < 0.01f;
                v.setInt(ms[k], "setBackgroundResource", on ? R.drawable.widget_btn_on : R.drawable.widget_btn);
                v.setOnClickPendingIntent(ms[k], cmd(c, "speed", SPEEDS[k], 90 + k));
            }
        }
    }

    private static PendingIntent cmd(Context c, String what, float value, int code) {
        Intent i = new Intent(MEDIA).setClass(c, EventsWidget.class).putExtra("cmd", what).putExtra("v", value);
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { lastSig = null; PanelService.islandChanged(); }

    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        if (!MEDIA.equals(i.getAction())) return;
        if ("close".equals(i.getStringExtra("cmd"))) { PanelService.hideWidgetEvent(c, i.getStringExtra("key")); return; }
        MediaController mc = null;
        try {
            List<MediaController> list = c.getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(c, NotifListener.class));
            for (MediaController m : list) { PlaybackState st = m.getPlaybackState(); if (st != null && st.getState() == PlaybackState.STATE_PLAYING) { mc = m; break; } }
            if (mc == null && !list.isEmpty()) mc = list.get(0);
        } catch (Exception ignored) {}
        if (mc == null) return;
        MediaController.TransportControls tc = mc.getTransportControls();
        switch (String.valueOf(i.getStringExtra("cmd"))) {
            case "prev": tc.skipToPrevious(); break;
            case "next": tc.skipToNext(); break;
            case "play": tc.play(); break;
            case "pause": tc.pause(); break;
            case "speed": {
                float v = i.getFloatExtra("v", 1f);
                PanelService s = PanelService.instance;
                if (s != null) s.setSpeed(mc, v); else if (Build.VERSION.SDK_INT >= 29) tc.setPlaybackSpeed(v);
                break;
            }
        }
        PanelService.islandChanged();
    }
}
