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

    // ---------- quick toggles ----------
    private void toggles() {
        WifiManager wifi = getApplicationContext().getSystemService(WifiManager.class);
        boolean wifiOn = wifi != null && wifi.isWifiEnabled();
        BluetoothManager bm = getSystemService(BluetoothManager.class);
        BluetoothAdapter ba = bm == null ? null : bm.getAdapter();
        boolean btOn = false;
        try { btOn = ba != null && ba.isEnabled(); } catch (SecurityException ignored) {}
        boolean cell = false;
        try {
            android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            cell = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR);
        } catch (Exception ignored) {}
        boolean rot = Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
        AudioManager am = getSystemService(AudioManager.class);
        boolean ring = am.getRingerMode() == AudioManager.RINGER_MODE_NORMAL;
        NotifListener nl = NotifListener.instance;
        boolean dnd = nl != null && nl.getCurrentInterruptionFilter() > NotificationListener_ALL();
        boolean loc = Build.VERSION.SDK_INT >= 28 && getSystemService(android.location.LocationManager.class).isLocationEnabled();

        LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this);
        r1.setPadding(0, dp(6), 0, 0); r2.setPadding(0, dp(2), 0, dp(4));
        tile(r1, R.drawable.qs_wifi, "Wi‑Fi", wifiOn, () -> open(Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.Panel.ACTION_WIFI) : new Intent(Settings.ACTION_WIFI_SETTINGS)),
            new Intent(Settings.ACTION_WIFI_SETTINGS));
        tile(r1, R.drawable.qs_data, "Datos", cell, () -> open(Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) : new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)),
            new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS));
        tile(r1, R.drawable.qs_bluetooth, "Bluetooth", btOn, () -> open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)), new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        tile(r1, R.drawable.qs_flashlight, "Linterna", torchOn, () -> {
            if (torchId == null) return;
            try { cams.setTorchMode(torchId, !torchOn); } catch (Exception ignored) {}
        }, null);
        tile(r1, R.drawable.qs_rotate, "Rotación", rot, () -> {
            if (!Settings.System.canWrite(this)) { open(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))); return; }
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, rot ? 0 : 1); build();
        }, new Intent(Settings.ACTION_DISPLAY_SETTINGS));
        tile(r2, ring ? R.drawable.qs_bell : R.drawable.qs_vibrate, ring ? "Sonido" : "Vibrar", ring, () -> {
            try { am.setRingerMode(ring ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_NORMAL); } catch (SecurityException ignored) {}
            build();
        }, new Intent(Settings.ACTION_SOUND_SETTINGS));
        tile(r2, R.drawable.qs_dnd, "No molestar", dnd, () -> {
            if (nl == null) { open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); return; }
            nl.requestInterruptionFilter(dnd ? android.service.notification.NotificationListenerService.INTERRUPTION_FILTER_ALL
                                             : android.service.notification.NotificationListenerService.INTERRUPTION_FILTER_PRIORITY);
            h.postDelayed(this::build, 300);
        }, new Intent("android.settings.ZEN_MODE_SETTINGS"));
        tile(r2, R.drawable.qs_location, "Ubicación", loc, () -> open(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)), new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        tile(r2, R.drawable.qs_screenshot, "Captura", false, () -> {
            hide();
            h.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT), 450);
        }, null);
        tile(r2, R.drawable.qs_settings, "Ajustes", false, () -> open(new Intent(Settings.ACTION_SETTINGS)), null);
        col.addView(r1); col.addView(r2);
    }
    private static int NotificationListener_ALL() { return android.service.notification.NotificationListenerService.INTERRUPTION_FILTER_ALL; }

    private ImageView icon(int res, int color, int size) {
        ImageView iv = new ImageView(this); iv.setImageResource(res); iv.setColorFilter(color); iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return iv;
    }

    /** Round Samsung-style tile with a label; long press opens the related settings. */
    private void tile(LinearLayout row, int res, String label, boolean on, Runnable act, Intent settings) {
        LinearLayout cell = new LinearLayout(this); cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout circle = new FrameLayout(this);
        GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL);
        if (on) d.setColors(new int[]{0xffc4f5cd, 0xffa9e7b5}); else { d.setColor(0x26ffffff); d.setStroke(dp(1), 0x33ffffff); }
        circle.setBackground(d);
        ImageView iv = icon(res, on ? ON_TEXT : FG, 24);
        circle.addView(iv, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        circle.setOnClickListener(v -> act.run());
        if (settings != null) circle.setOnLongClickListener(v -> { open(settings); return true; });
        cell.addView(circle, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView t = text(label, 11, on ? FG : MUTED, false); t.setSingleLine(true); t.setGravity(Gravity.CENTER); t.setPadding(0, dp(4), 0, dp(6));
        cell.addView(t, new LinearLayout.LayoutParams(-1, -2));
        row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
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
        mediaBtn(c, R.drawable.qs_prev, tc::skipToPrevious);
        mediaBtn(c, playing ? R.drawable.qs_pause : R.drawable.qs_play, playing ? tc::pause : tc::play);
        mediaBtn(c, R.drawable.qs_next, tc::skipToNext);
    }
    private void mediaBtn(LinearLayout c, int res, Runnable r) {
        FrameLayout b = new FrameLayout(this);
        b.addView(icon(res, ACCENT, 28), new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
        b.setOnClickListener(v -> { r.run(); h.postDelayed(this::build, 400); });
        c.addView(b, new LinearLayout.LayoutParams(dp(44), dp(44)));
    }

    private String appName(String pkg) {
        try { PackageManager pm = getPackageManager(); return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); }
        catch (PackageManager.NameNotFoundException e) { return pkg; }
    }

    // ---------- notifications ----------
    private final Set<String> expanded = new HashSet<>(), openGroups = new HashSet<>();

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
        android.service.notification.NotificationListenerService.RankingMap ranks = null;
        try { ranks = nl.getCurrentRanking(); } catch (Exception ignored) {}
        List<StatusBarNotification> convo = new ArrayList<>(), alert = new ArrayList<>(), silent = new ArrayList<>();
        if (all != null) for (StatusBarNotification s : all) {
            Notification n = s.getNotification();
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue;
            if (s.getPackageName().equals(getPackageName())) continue;
            if (n.extras.getCharSequence(Notification.EXTRA_TITLE) == null && n.extras.getCharSequence(Notification.EXTRA_TEXT) == null) continue;
            int imp = android.app.NotificationManager.IMPORTANCE_DEFAULT;
            if (ranks != null) {
                android.service.notification.NotificationListenerService.Ranking rk = new android.service.notification.NotificationListenerService.Ranking();
                if (ranks.getRanking(s.getKey(), rk)) imp = rk.getImportance();
            }
            if (Notification.CATEGORY_MESSAGE.equals(n.category) || n.extras.containsKey(Notification.EXTRA_MESSAGES)) convo.add(s);
            else if (imp <= android.app.NotificationManager.IMPORTANCE_LOW) silent.add(s);
            else alert.add(s);
        }
        if (convo.isEmpty() && alert.isEmpty() && silent.isEmpty()) {
            TextView t = text("Sin notificaciones", 14, MUTED, false); t.setGravity(Gravity.CENTER); t.setPadding(0, dp(24), 0, dp(8));
            col.addView(t, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        if (!convo.isEmpty()) { section("Conversaciones"); group(convo, nl); }
        if (!alert.isEmpty()) { section("Notificaciones"); group(alert, nl); }
        if (!silent.isEmpty()) { section("Silenciosas"); group(silent, nl); }
        LinearLayout foot = new LinearLayout(this); foot.setGravity(Gravity.END); foot.setPadding(0, dp(8), dp(4), 0);
        TextView settings = text("Ajustes de notificaciones", 14, FG, false); settings.setPadding(dp(12), dp(8), dp(12), dp(8));
        settings.setOnClickListener(v -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        TextView clear = text("Borrar todo", 14, ACCENT, true); clear.setPadding(dp(12), dp(8), dp(12), dp(8));
        clear.setOnClickListener(v -> { try { nl.cancelAllNotifications(); } catch (Exception ignored) {} });
        foot.addView(settings); foot.addView(clear);
        col.addView(foot);
    }

    /** One glass card per section; notifications of the same app collapse into "+N más". */
    private void group(List<StatusBarNotification> items, NotifListener nl) {
        items.sort((x, y) -> Long.compare(y.getPostTime(), x.getPostTime()));
        LinkedHashMap<String, List<StatusBarNotification>> byApp = new LinkedHashMap<>();
        for (StatusBarNotification s : items) byApp.computeIfAbsent(s.getPackageName(), k -> new ArrayList<>()).add(s);
        LinearLayout c = card();
        boolean first = true;
        for (Map.Entry<String, List<StatusBarNotification>> e : byApp.entrySet()) {
            List<StatusBarNotification> list = e.getValue();
            boolean open = list.size() == 1 || openGroups.contains(e.getKey());
            int show = open ? list.size() : 1;
            for (int i = 0; i < show; i++) {
                if (!first) { View d = new View(this); d.setBackgroundColor(0x1fffffff); c.addView(d, new LinearLayout.LayoutParams(-1, 1)); }
                first = false;
                c.addView(item(list.get(i), nl));
            }
            if (list.size() > 1) {
                String key = e.getKey();
                TextView more = text(open ? "Mostrar menos" : "+" + (list.size() - 1) + " más de " + appName(key), 13, ACCENT, true);
                more.setPadding(dp(14), dp(2), dp(14), dp(10));
                more.setOnClickListener(v -> { if (openGroups.contains(key)) openGroups.remove(key); else openGroups.add(key); build(); });
                c.addView(more);
            }
        }
    }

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
        boolean big = expanded.contains(s.getKey());
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.TOP); r.setPadding(dp(14), dp(10), dp(8), dp(10));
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
        CharSequence bigTxt = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (big && bigTxt != null) txt = bigTxt;
        if (title != null) { TextView t = text(title, 15, FG, true); t.setSingleLine(!big); t.setEllipsize(android.text.TextUtils.TruncateAt.END); t.setPadding(0, dp(3), 0, 0); body.addView(t); }
        if (txt != null) { TextView t = text(txt, 13, 0xffdde6ec, false); t.setMaxLines(big ? 14 : 2); t.setEllipsize(android.text.TextUtils.TruncateAt.END); body.addView(t); }

        if (big) {
            Bitmap pic = null;
            Object o = x.get(Notification.EXTRA_PICTURE);
            if (o instanceof Bitmap) pic = (Bitmap) o;
            if (pic != null) {
                ImageView iv = new ImageView(this); iv.setImageBitmap(pic); iv.setAdjustViewBounds(true); iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setClipToOutline(true);
                iv.setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline ol) { ol.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(12)); } });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(8); body.addView(iv, lp);
            }
        }

        Notification.Action reply = replyAction(n);
        LinearLayout acts = new LinearLayout(this); acts.setPadding(0, dp(4), 0, 0);
        if (reply != null && !s.getKey().equals(replyKey)) actionChip(acts, "↩ Responder", accent, () -> { replyKey = s.getKey(); build(); });
        if (big && n.actions != null) for (Notification.Action a : n.actions) {
            if (a == reply || a.title == null) continue;
            actionChip(acts, a.title.toString(), accent, () -> { send(a.actionIntent); h.postDelayed(this::build, 300); });
        }
        if (acts.getChildCount() > 0) {
            HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(acts);
            body.addView(hs);
        }
        if (reply != null && s.getKey().equals(replyKey)) body.addView(replyBox(reply));
        r.addView(body, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout side = new LinearLayout(this); side.setOrientation(LinearLayout.VERTICAL); side.setGravity(Gravity.CENTER_HORIZONTAL);
        boolean canExpand = bigTxt != null || x.get(Notification.EXTRA_PICTURE) != null || (n.actions != null && n.actions.length > (reply != null ? 1 : 0))
            || (txt != null && txt.length() > 60);
        if (canExpand) {
            FrameLayout chev = new FrameLayout(this);
            chev.addView(icon(big ? R.drawable.qs_collapse : R.drawable.qs_expand, MUTED, 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
            GradientDrawable cd = new GradientDrawable(); cd.setShape(GradientDrawable.OVAL); cd.setColor(0x1affffff); chev.setBackground(cd);
            chev.setOnClickListener(v -> { if (big) expanded.remove(s.getKey()); else expanded.add(s.getKey()); build(); });
            side.addView(chev, new LinearLayout.LayoutParams(dp(30), dp(30)));
        }
        Icon large = n.getLargeIcon();
        if (large != null) {
            Drawable d = large.loadDrawable(this);
            if (d != null) {
                ImageView iv = new ImageView(this); iv.setImageDrawable(d); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setClipToOutline(true);
                iv.setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline ol) { ol.setOval(0, 0, v.getWidth(), v.getHeight()); } });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(38), dp(38)); lp.topMargin = dp(6); side.addView(iv, lp);
            }
        }
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2); sp.leftMargin = dp(8); r.addView(side, sp);

        Runnable openIt = () -> {
            send(n.contentIntent);
            if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) { try { nl.cancelNotification(s.getKey()); } catch (Exception ignored) {} }
            hide();
        };
        Runnable dismiss = () -> {
            if (s.isClearable()) { try { nl.cancelNotification(s.getKey()); } catch (Exception ignored) {} }
            else Toast.makeText(this, "Esta notificación no se puede descartar", Toast.LENGTH_SHORT).show();
        };
        swipeable(r, openIt, dismiss, s.isClearable());
        return r;
    }

    private void actionChip(LinearLayout row, String label, int color, Runnable r) {
        TextView t = text(label, 13, color, true); t.setPadding(dp(10), dp(6), dp(10), dp(6)); t.setSingleLine(true);
        GradientDrawable d = new GradientDrawable(); d.setCornerRadius(dp(14)); d.setColor(0x1affffff); t.setBackground(d);
        t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = dp(6); lp.topMargin = dp(4); row.addView(t, lp);
    }

    /** Tap = open, long press = dismiss, horizontal swipe past 35% = dismiss (springs back otherwise). */
    private void swipeable(View v, Runnable tap, Runnable dismiss, boolean clearable) {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        v.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; boolean drag, longFired, moved;
            final Runnable longPress = () -> { longFired = true; v.setPressed(false); dismiss.run(); };
            @Override public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX(); sy = e.getRawY(); drag = longFired = moved = false;
                        h.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                        if (!drag && (Math.abs(dx) > slop || Math.abs(dy) > slop)) { moved = true; h.removeCallbacks(longPress); }
                        if (!drag && clearable && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                            drag = true; view.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (drag) { view.setTranslationX(dx); view.setAlpha(1f - Math.min(1f, Math.abs(dx) / view.getWidth())); }
                        return true;
                    }
                    case MotionEvent.ACTION_UP: {
                        h.removeCallbacks(longPress);
                        float dx = e.getRawX() - sx;
                        if (drag) {
                            if (Math.abs(dx) > view.getWidth() * 0.35f) {
                                view.animate().translationX(Math.signum(dx) * view.getWidth()).alpha(0f).setDuration(150).withEndAction(dismiss).start();
                            } else view.animate().translationX(0).alpha(1f).setDuration(150).start();
                        } else if (!longFired && !moved) tap.run();
                        return true;
                    }
                    case MotionEvent.ACTION_CANCEL:
                        h.removeCallbacks(longPress);
                        view.animate().translationX(0).alpha(1f).setDuration(150).start();
                        return true;
                }
                return false;
            }
        });
    }
}
