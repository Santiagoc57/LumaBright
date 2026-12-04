package com.lumacontrol.android;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.camera2.*;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.wifi.WifiManager;
import android.os.*;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.format.DateUtils;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Luma Panel: an own notification shade drawn as an accessibility overlay.
 * A thin strip at the top edge catches the swipe-down; the panel shows quick toggles,
 * Luma's brightness, the active media session and a condensed notification list.
 */
public class PanelService extends AccessibilityService {
    static volatile PanelService instance;
    private static final int FG = 0xfff4f8fa, MUTED = 0xffb3c2ce, ACCENT = 0xffa9e7b5, ON_TEXT = 0xff0e2a1a;
    private WindowManager wm;
    private View edge;
    private FrameLayout panel;
    private LinearLayout col;
    private final Handler h = new Handler(Looper.getMainLooper());
    private long shownAt;
    private float downY;
    private CameraManager cams;
    private String torchId;
    private boolean torchOn;
    private final Runnable rebuild = this::build;
    /** Key of the notification being answered inline; rebuilds wait while typing. */
    private String replyKey;

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    // ---------- lifecycle ----------
    @Override protected void onServiceConnected() {
        instance = this;
        wm = getSystemService(WindowManager.class);
        cams = getSystemService(CameraManager.class);
        try {
            for (String id : cams.getCameraIdList()) {
                Boolean f = cams.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(f)) { torchId = id; break; }
            }
            cams.registerTorchCallback(new CameraManager.TorchCallback() {
                @Override public void onTorchModeChanged(String id, boolean on) { if (id.equals(torchId)) { torchOn = on; changed(); } }
            }, h);
        } catch (Exception ignored) {}
        addEdge();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        // Another app/launcher came to the front (e.g. Home pressed): close the panel.
        if (replyKey != null) return; // keyboard opening is not "another app"
        if (panel != null && e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            && e.getPackageName() != null && !getPackageName().contentEquals(e.getPackageName())
            && SystemClock.uptimeMillis() - shownAt > 600) hide();
    }
    @Override public void onInterrupt() {}
    @Override public void onDestroy() {
        removePanel();
        if (edge != null) { try { wm.removeView(edge); } catch (Exception ignored) {} edge = null; }
        instance = null;
        super.onDestroy();
    }

    /** Called when notifications, media or toggles change. */
    static void changed() {
        PanelService s = instance;
        if (s == null || s.replyKey != null) return;
        s.h.removeCallbacks(s.rebuild);
        s.h.postDelayed(s.rebuild, 150);
    }

    // ---------- top-edge trigger ----------
    private void addEdge() {
        edge = new View(this);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(26),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP;
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        edge.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: downY = ev.getRawY(); break;
                case MotionEvent.ACTION_MOVE: if (ev.getRawY() - downY > dp(30) && panel == null) show(); break;
                case MotionEvent.ACTION_UP: if (ev.getRawY() - downY > dp(12) && panel == null) show(); break;
            }
            return true;
        });
        wm.addView(edge, lp);
    }

    // ---------- panel window ----------
    void show() {
        if (panel != null) { build(); return; }
        panel = new FrameLayout(this) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) hide(); return true; }
                return super.dispatchKeyEvent(e);
            }
        };
        panel.setBackgroundColor(0xcc0b1118);
        panel.setOnClickListener(v -> hide());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(34), dp(14), dp(24));
        col.setClickable(true);
        scroll.addView(col);
        panel.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT);
        lp.dimAmount = 0.25f;
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (Build.VERSION.SDK_INT >= 31) { lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND; lp.setBlurBehindRadius(dp(28)); }
        build();
        panel.setAlpha(0f); col.setTranslationY(-dp(60));
        wm.addView(panel, lp);
        panel.animate().alpha(1f).setDuration(180).start();
        col.animate().translationY(0).setDuration(220).start();
        shownAt = SystemClock.uptimeMillis();
    }

    void hide() {
        if (panel == null) return;
        FrameLayout p = panel;
        col.animate().translationY(-dp(60)).setDuration(160).start();
        p.animate().alpha(0f).setDuration(160).withEndAction(this::removePanel).start();
    }
    private void removePanel() {
        if (panel != null) { try { wm.removeView(panel); } catch (Exception ignored) {} }
        panel = null; col = null; replyKey = null;
    }

    // ---------- helpers ----------
    private TextView text(CharSequence s, float size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
    private GradientDrawable glass(int radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x2bffffff, 0x14ffffff});
        d.setCornerRadius(dp(radius)); d.setStroke(dp(1), 0x33ffffff); return d;
    }
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setBackground(glass(24));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10); col.addView(c, lp);
        return c;
    }
    private void section(String s) {
        TextView t = text(s, 13, MUTED, true); t.setPadding(dp(8), dp(14), 0, 0); col.addView(t);
    }
    private void open(Intent i) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
        hide();
    }
    private void send(PendingIntent pi) {
        if (pi == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                pi.send(this, 0, null, null, null, null, o.toBundle());
            } else pi.send();
        } catch (PendingIntent.CanceledException ignored) {}
    }

    // ---------- content ----------
    private void build() {
        if (col == null) return;
        col.removeAllViews();
        header();
        toggles();
        brightness();
        media();
        notifications();
        TextView close = text("︿", 22, MUTED, false); close.setGravity(Gravity.CENTER); close.setPadding(0, dp(14), 0, dp(6));
        close.setOnClickListener(v -> hide());
        col.addView(close, new LinearLayout.LayoutParams(-1, -2));
    }

    private void header() {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(8), 0, dp(4), dp(6));
        boolean h24 = android.text.format.DateFormat.is24HourFormat(this);
        Date now = new Date();
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL);
        t.addView(text(new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(now), 30, FG, false));
        t.addView(text(new SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(now), 14, MUTED, false));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView gear = text("⚙", 22, FG, false); gear.setPadding(dp(12), dp(6), dp(12), dp(6));
        gear.setOnClickListener(v -> open(new Intent(this, MainActivity.class)));
        r.addView(gear);
        col.addView(r);
    }

    private void toggles() {
        LinearLayout r = new LinearLayout(this); r.setPadding(0, dp(6), 0, dp(4));
        WifiManager wifi = getApplicationContext().getSystemService(WifiManager.class);
        boolean wifiOn = wifi != null && wifi.isWifiEnabled();
        BluetoothManager bm = getSystemService(BluetoothManager.class);
        BluetoothAdapter ba = bm == null ? null : bm.getAdapter();
        boolean btOn = false;
        try { btOn = ba != null && ba.isEnabled(); } catch (SecurityException ignored) {}
        boolean rot = Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
        AudioManager am = getSystemService(AudioManager.class);
        boolean ring = am.getRingerMode() == AudioManager.RINGER_MODE_NORMAL;

        toggle(r, "📶", wifiOn, () -> open(Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.Panel.ACTION_WIFI) : new Intent(Settings.ACTION_WIFI_SETTINGS)));
        toggle(r, "ᛒ", btOn, () -> open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        toggle(r, "🔦", torchOn, () -> {
            if (torchId == null) return;
            try { cams.setTorchMode(torchId, !torchOn); } catch (Exception ignored) {}
        });
        toggle(r, "⟳", rot, () -> {
            if (!Settings.System.canWrite(this)) { open(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))); return; }
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, rot ? 0 : 1); build();
        });
        toggle(r, ring ? "🔔" : "📳", ring, () -> {
            try { am.setRingerMode(ring ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_NORMAL); } catch (SecurityException ignored) {}
            build();
        });
        toggle(r, "⚙️", false, () -> open(new Intent(Settings.ACTION_SETTINGS)));
        col.addView(r);
    }
    private void toggle(LinearLayout r, String icon, boolean on, Runnable act) {
        TextView b = text(icon, 20, on ? ON_TEXT : FG, false);
        b.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL);
        if (on) d.setColors(new int[]{0xffc4f5cd, 0xffa9e7b5}); else { d.setColor(0x26ffffff); d.setStroke(dp(1), 0x33ffffff); }
        b.setBackground(d);
        b.setOnClickListener(v -> act.run());
        FrameLayout cell = new FrameLayout(this);
        cell.addView(b, new FrameLayout.LayoutParams(dp(50), dp(50), Gravity.CENTER));
        r.addView(cell, new LinearLayout.LayoutParams(0, dp(56), 1));
    }

    private void brightness() {
        SharedPreferences p = getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
        LinearLayout c = card(); c.setOrientation(LinearLayout.HORIZONTAL); c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(16), dp(6), dp(8), dp(6));
        c.addView(text("☀", 18, FG, false));
        SeekBar bar = new SeekBar(this); bar.setMax(100);
        int pct = Curve.toPercent(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128));
        bar.setProgress(pct);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffffffff));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x55ffffff));
        boolean auto = p.getInt("mode", 0) == 0 && BrightnessService.running;
        TextView a = text("A", 15, auto ? ON_TEXT : FG, true); a.setGravity(Gravity.CENTER);
        GradientDrawable ad = new GradientDrawable(); ad.setShape(GradientDrawable.OVAL);
        if (auto) ad.setColor(ACCENT); else { ad.setColor(0x26ffffff); ad.setStroke(dp(1), 0x33ffffff); }
        a.setBackground(ad);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (!user) return;
                p.edit().putInt("mode", 1).putInt("fixed", v).apply();
                BrightnessService.jump = v;
                if (Settings.System.canWrite(PanelService.this)) {
                    try {
                        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
                        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Curve.toSystem(v));
                    } catch (SecurityException ignored) {}
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { build(); LumaWidget.update(PanelService.this); }
        });
        c.addView(bar, new LinearLayout.LayoutParams(0, dp(44), 1));
        a.setOnClickListener(v -> {
            boolean nowAuto = !(p.getInt("mode", 0) == 0 && BrightnessService.running);
            p.edit().putInt("mode", nowAuto ? 0 : 1).putInt("fixed", Curve.toPercent(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128))).apply();
            if (nowAuto && !BrightnessService.running && Settings.System.canWrite(this)) {
                try { BrightnessService.setEnabled(this, true); } catch (RuntimeException ignored) {}
            }
            h.postDelayed(this::build, 300);
        });
        c.addView(a, new LinearLayout.LayoutParams(dp(38), dp(38)));
    }

    private void media() {
        if (NotifListener.instance == null) return;
        List<MediaController> list;
        try {
            list = getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(this, NotifListener.class));
        } catch (SecurityException e) { return; }
        if (list.isEmpty()) return;
        MediaController mc = list.get(0);
        MediaMetadata md = mc.getMetadata();
        if (md == null) return;
        PlaybackState st = mc.getPlaybackState();
        boolean playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
        LinearLayout c = card(); c.setOrientation(LinearLayout.HORIZONTAL); c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(12), dp(10), dp(8), dp(10));
        Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art != null) {
            ImageView iv = new ImageView(this); iv.setImageBitmap(art); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(10)); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48)); lp.rightMargin = dp(12); c.addView(iv, lp);
        }
        LinearLayout info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(String.valueOf(md.getString(MediaMetadata.METADATA_KEY_TITLE)), 15, FG, true); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        TextView sub = text(artist == null ? appName(mc.getPackageName()) : artist, 13, MUTED, false); sub.setSingleLine(true); sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(title); info.addView(sub);
        info.setOnClickListener(v -> { PendingIntent pi = mc.getSessionActivity(); if (pi != null) { send(pi); hide(); } });
        c.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        MediaController.TransportControls tc = mc.getTransportControls();
        mediaBtn(c, "⏮", tc::skipToPrevious);
        mediaBtn(c, playing ? "⏸" : "▶", playing ? tc::pause : tc::play);
        mediaBtn(c, "⏭", tc::skipToNext);
    }
    private void mediaBtn(LinearLayout c, String s, Runnable r) {
        TextView b = text(s, 20, ACCENT, false); b.setGravity(Gravity.CENTER);
        b.setOnClickListener(v -> { r.run(); h.postDelayed(this::build, 400); });
        c.addView(b, new LinearLayout.LayoutParams(dp(44), dp(44)));
    }

    private String appName(String pkg) {
        try { PackageManager pm = getPackageManager(); return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); }
        catch (PackageManager.NameNotFoundException e) { return pkg; }
    }

    private void notifications() {
        NotifListener nl = NotifListener.instance;
        if (nl == null) {
            LinearLayout c = card(); c.setPadding(dp(16), dp(14), dp(16), dp(14));
            c.addView(text("Activa el acceso a notificaciones de Luma para verlas aquí.", 14, FG, false));
            c.setOnClickListener(v -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
            return;
        }
        StatusBarNotification[] all;
        try { all = nl.getActiveNotifications(); } catch (Exception e) { all = null; }
        List<StatusBarNotification> convo = new ArrayList<>(), rest = new ArrayList<>();
        if (all != null) for (StatusBarNotification s : all) {
            Notification n = s.getNotification();
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue;
            if (s.getPackageName().equals(getPackageName())) continue;
            CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE), body = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            if (title == null && body == null) continue;
            if (Notification.CATEGORY_MESSAGE.equals(n.category) || n.extras.containsKey(Notification.EXTRA_MESSAGES)) convo.add(s); else rest.add(s);
        }
        Comparator<StatusBarNotification> byTime = (x, y) -> Long.compare(y.getPostTime(), x.getPostTime());
        convo.sort(byTime); rest.sort(byTime);
        if (convo.isEmpty() && rest.isEmpty()) {
            TextView t = text("Sin notificaciones", 14, MUTED, false); t.setGravity(Gravity.CENTER); t.setPadding(0, dp(24), 0, dp(8));
            col.addView(t, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        if (!convo.isEmpty()) { section("Conversaciones"); group(convo, nl); }
        if (!rest.isEmpty()) { section("Notificaciones"); group(rest, nl); }
        LinearLayout foot = new LinearLayout(this); foot.setGravity(Gravity.END); foot.setPadding(0, dp(8), dp(4), 0);
        TextView settings = text("Ajustes de notificaciones", 14, FG, false); settings.setPadding(dp(12), dp(8), dp(12), dp(8));
        settings.setOnClickListener(v -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        TextView clear = text("Borrar todo", 14, ACCENT, true); clear.setPadding(dp(12), dp(8), dp(12), dp(8));
        clear.setOnClickListener(v -> { try { nl.cancelAllNotifications(); } catch (Exception ignored) {} });
        foot.addView(settings); foot.addView(clear);
        col.addView(foot);
    }

    private void group(List<StatusBarNotification> items, NotifListener nl) {
        LinearLayout c = card();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) { View d = new View(this); d.setBackgroundColor(0x1fffffff); c.addView(d, new LinearLayout.LayoutParams(-1, 1)); }
            c.addView(item(items.get(i), nl));
        }
    }

    /** The notification's free-text reply action (WhatsApp, Telegram, SMS…), if any. */
    private static Notification.Action replyAction(Notification n) {
        if (n.actions == null) return null;
        for (Notification.Action a : n.actions) {
            android.app.RemoteInput[] ri = a.getRemoteInputs();
            if (ri == null) continue;
            for (android.app.RemoteInput r : ri) if (r.getAllowFreeFormInput()) return a;
        }
        return null;
    }

    private View replyBox(Notification.Action a) {
        LinearLayout box = new LinearLayout(this); box.setGravity(Gravity.CENTER_VERTICAL); box.setPadding(0, dp(8), 0, dp(2));
        EditText et = new EditText(this);
        et.setHint("Escribe una respuesta…"); et.setHintTextColor(MUTED); et.setTextColor(FG); et.setTextSize(14);
        et.setBackground(glass(18)); et.setPadding(dp(12), dp(8), dp(12), dp(8)); et.setMaxLines(4);
        box.addView(et, new LinearLayout.LayoutParams(0, -2, 1));
        TextView send = text("➤", 20, ON_TEXT, false); send.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(ACCENT); send.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40)); lp.leftMargin = dp(8); box.addView(send, lp);
        TextView cancel = text("✕", 16, MUTED, false); cancel.setGravity(Gravity.CENTER);
        cancel.setOnClickListener(v -> { replyKey = null; build(); });
        box.addView(cancel, new LinearLayout.LayoutParams(dp(34), dp(40)));
        send.setOnClickListener(v -> {
            String msg = et.getText().toString().trim();
            if (msg.isEmpty()) return;
            Intent fill = new Intent();
            Bundle res = new Bundle();
            for (android.app.RemoteInput ri : a.getRemoteInputs()) res.putCharSequence(ri.getResultKey(), msg);
            android.app.RemoteInput.addResultsToIntent(a.getRemoteInputs(), fill, res);
            try { a.actionIntent.send(this, 0, fill); Toast.makeText(this, "Enviado", Toast.LENGTH_SHORT).show(); }
            catch (PendingIntent.CanceledException e) { Toast.makeText(this, "No se pudo enviar", Toast.LENGTH_SHORT).show(); }
            replyKey = null;
            h.postDelayed(this::build, 300);
        });
        et.requestFocus();
        h.postDelayed(() -> {
            android.view.inputmethod.InputMethodManager im = getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (im != null) im.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        }, 150);
        return box;
    }

    private View item(StatusBarNotification s, NotifListener nl) {
        Notification n = s.getNotification();
        Bundle x = n.extras;
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(14), dp(10), dp(12), dp(10));
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        int accent = n.color != 0 && n.color != Notification.COLOR_DEFAULT ? (n.color | 0xff000000) : ACCENT;
        if (Color.luminance(accent) < 0.18f) accent = ACCENT;
        if (n.getSmallIcon() != null) {
            Drawable d = n.getSmallIcon().loadDrawable(this);
            if (d != null) {
                d.mutate().setTint(accent);
                ImageView iv = new ImageView(this); iv.setImageDrawable(d);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(14), dp(14)); lp.rightMargin = dp(6); head.addView(iv, lp);
            }
        }
        head.addView(text(appName(s.getPackageName()), 12, accent, true));
        head.addView(text("  " + DateUtils.getRelativeTimeSpanString(s.getPostTime(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE), 12, MUTED, false));
        body.addView(head);

        CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence txt = x.getCharSequence(Notification.EXTRA_TEXT);
        if (title != null) { TextView t = text(title, 15, FG, true); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); t.setPadding(0, dp(3), 0, 0); body.addView(t); }
        if (txt != null) { TextView t = text(txt, 13, 0xffdde6ec, false); t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END); body.addView(t); }
        Notification.Action reply = replyAction(n);
        if (reply != null && !s.getKey().equals(replyKey)) {
            TextView rb = text("↩ Responder", 13, accent, true); rb.setPadding(0, dp(6), dp(16), dp(2));
            rb.setOnClickListener(v -> { replyKey = s.getKey(); build(); });
            body.addView(rb, new LinearLayout.LayoutParams(-2, -2));
        }
        if (reply != null && s.getKey().equals(replyKey)) body.addView(replyBox(reply));
        r.addView(body, new LinearLayout.LayoutParams(0, -2, 1));

        Icon large = n.getLargeIcon();
        if (large != null) {
            Drawable d = large.loadDrawable(this);
            if (d != null) {
                ImageView iv = new ImageView(this); iv.setImageDrawable(d); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setClipToOutline(true);
                iv.setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); } });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(38), dp(38)); lp.leftMargin = dp(10); r.addView(iv, lp);
            }
        }
        r.setOnClickListener(v -> {
            send(n.contentIntent);
            if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) { try { nl.cancelNotification(s.getKey()); } catch (Exception ignored) {} }
            hide();
        });
        r.setOnLongClickListener(v -> {
            if (s.isClearable()) { try { nl.cancelNotification(s.getKey()); } catch (Exception ignored) {} }
            else Toast.makeText(this, "Esta notificación no se puede descartar", Toast.LENGTH_SHORT).show();
            return true;
        });
        return r;
    }
}
