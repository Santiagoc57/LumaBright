package com.lumacontrol.filtro;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;

/** A video that plays inside the card of «Una por una»: it lies over the still picture and moves with the card. Drag the line to jump. */
final class Clip extends FrameLayout {
    private final Ui ui; private final TextView glyph, time; private final SeekBar line; private final LinearLayout foot; private final Runnable full;
    private TextureView tv; private Surface out; private MediaPlayer mp; private boolean ready, dragging; private Uri uri;
    private final Runnable tick = new Runnable() { @Override public void run() { if (mp == null || !ready) return; if (!dragging) { line.setProgress(mp.getCurrentPosition()); clock(mp.getCurrentPosition()); } postDelayed(this, 200); } };

    /** full: opens the same video in full screen. */
    Clip(Ui u, Runnable full) {
        super(u); ui = u; this.full = full;
        glyph = u.text("▶", 54, 0xffffffff, true); glyph.setShadowLayer(u.dp(10), 0, u.dp(1), 0x99000000); addView(glyph, new LayoutParams(-2, -2, Gravity.CENTER));
        foot = new LinearLayout(u); foot.setGravity(Gravity.CENTER_VERTICAL); foot.setPadding(u.dp(6), 0, u.dp(10), 0); foot.setBackground(u.round(0x99000000, 99));
        TextView big = u.text("⛶", 20, 0xffffffff, true); big.setGravity(Gravity.CENTER); big.setContentDescription("Pantalla completa"); big.setOnClickListener(v -> this.full.run()); foot.addView(big, new LinearLayout.LayoutParams(u.dp(40), u.dp(44)));
        line = new SeekBar(u); line.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffffffff)); line.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffffffff)); line.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x88ffffff)); line.setContentDescription("Avance del video");
        line.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int at, boolean user) { if (user && mp != null && ready) { mp.seekTo(at, MediaPlayer.SEEK_CLOSEST); clock(at); } }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; } @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; } });
        foot.addView(line, new LinearLayout.LayoutParams(0, u.dp(44), 1)); time = u.text("", 12, 0xffffffff, true); foot.addView(time);
        LayoutParams l = new LayoutParams(-1, -2, Gravity.BOTTOM); l.setMargins(u.dp(12), 0, u.dp(70), u.dp(13)); addView(foot, l); foot.setVisibility(GONE); setVisibility(GONE);
    }
    /** Gets the card ready for a video (null: this one isn't a video). Nothing sounds until you tap. */
    void set(Uri u) { stop(); uri = u; setVisibility(u == null ? GONE : VISIBLE); }
    /** Tap: play, pause, go on. False when this card is not a video. */
    boolean tap() {
        if (uri == null) return false;
        if (mp == null) { open(); return true; } if (!ready) return true;
        if (mp.isPlaying()) { mp.pause(); focus(false); removeCallbacks(tick); glyph.setVisibility(VISIBLE); setKeepScreenOn(false); } else go();
        return true;
    }
    private void go() { focus(true); mp.start(); glyph.setVisibility(GONE); setKeepScreenOn(true); removeCallbacks(tick); post(tick); }
    private void open() {
        glyph.setVisibility(GONE); MediaPlayer p = mp = new MediaPlayer(); ready = false;
        p.setOnPreparedListener(m -> { if (m != mp) return; ready = true; line.setMax(Math.max(1, m.getDuration())); foot.setVisibility(VISIBLE); fit(); go(); });
        p.setOnVideoSizeChangedListener((m, w, h) -> { if (m == mp) fit(); }); p.setLooping(true);
        p.setOnErrorListener((m, a, b) -> { if (m == mp) fail(); return true; });
        tv = new TextureView(getContext()); tv.setOpaque(false); // the still picture shows until the first frame
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { if (p != mp) return; try { out = new Surface(s); p.setDataSource(getContext(), uri); p.setSurface(out); p.prepareAsync(); } catch (Exception e) { fail(); } }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { } @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; } @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { } });
        addView(tv, 0, new LayoutParams(-1, -1, Gravity.CENTER));
    }
    /** Same place and proportions as the still picture under it. */
    private void fit() {
        if (tv == null || mp == null || mp.getVideoWidth() <= 0 || getWidth() <= 0) return; float k = Math.min((float) getWidth() / mp.getVideoWidth(), (float) getHeight() / mp.getVideoHeight());
        LayoutParams l = (LayoutParams) tv.getLayoutParams(); l.width = Math.round(mp.getVideoWidth() * k); l.height = Math.round(mp.getVideoHeight() * k); tv.setLayoutParams(l);
    }
    private void fail() { stop(); Toast.makeText(getContext(), "No se pudo reproducir aquí: abre la pantalla completa", Toast.LENGTH_SHORT).show(); foot.setVisibility(VISIBLE); }
    private void clock(int ms) { int s = ms / 1000; time.setText(s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60); }
    /** Other music goes quiet while the video sounds, and comes back after. */
    private void focus(boolean on) {
        AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE); if (am == null) return;
        if (on) { if (req == null) req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).build(); am.requestAudioFocus(req); } else if (req != null) { am.abandonAudioFocusRequest(req); req = null; }
    }
    private AudioFocusRequest req;
    /** Back to the still picture. */
    void stop() {
        removeCallbacks(tick); MediaPlayer p = mp; mp = null; ready = false; dragging = false; if (p != null) { p.release(); focus(false); }
        if (out != null) { out.release(); out = null; } if (tv != null) { removeView(tv); tv = null; }
        glyph.setVisibility(VISIBLE); foot.setVisibility(GONE); line.setProgress(0); setKeepScreenOn(false);
    }
}
