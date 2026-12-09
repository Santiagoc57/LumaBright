package com.lumacontrol.android;

import android.accessibilityservice.AccessibilityService;
import android.app.*;
import android.content.*;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/**
 * Things that live next to the panel inside the accessibility service:
 *  • Night dimmer: a black/amber layer over the whole screen (below the minimum brightness), controlled from its notification.
 *  • Quick screenshot card (Xiaomi style): right after a screenshot → Crop, Share, Delete.
 *  • TikTok: right after a video is saved → share it to WhatsApp in one tap.
 */
final class Extras {
    private Extras() {}
    static final String DIM_CH = "dim", ACT = "com.lumacontrol.android.DIM";
    private static AccessibilityServiceRef S;
    /** Small holder so static helpers can reach the running service. */
    private static final class AccessibilityServiceRef { PanelService svc; WindowManager wm; Handler h = new Handler(Looper.getMainLooper()); }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE); }
    private static int dp(Context c, float n) { return Math.round(n * c.getResources().getDisplayMetrics().density); }

    static void start(PanelService s) {
        S = new AccessibilityServiceRef(); S.svc = s; S.wm = s.getSystemService(WindowManager.class);
        if (prefs(s).getBoolean("dimOn", false)) showDim();
        watchMedia();
        S.h.post(nightTick);
        try { BtVolume.start(s); ThreeFinger.start(s); } catch (Exception ignored) {}
    }
    static void stop() {
        if (S == null) return;
        BtVolume.stop(); ThreeFinger.stop();
        removeDim(); hideCard();
        try { if (obs != null) S.svc.getContentResolver().unregisterContentObserver(obs); } catch (Exception ignored) {}
        obs = null; S = null;
    }

    // =============== automatic night mode ===============
    // At «nightAt» the dimmer (dark + warm) turns on by itself; it turns off when the Luma Clima alarm is stopped,
    // or at «dayAt» as a fallback. Only what the automation turned on is turned off by it.
    private static final Runnable nightTick = new Runnable() { public void run() {
        if (S == null) return;
        try { nightCheck(S.svc); } catch (Exception ignored) {}
        S.h.postDelayed(this, 60_000);
    } };
    static void nightCheck(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("nightAuto", true)) return;
        java.util.Calendar k = java.util.Calendar.getInstance();
        int now = k.get(java.util.Calendar.HOUR_OF_DAY) * 60 + k.get(java.util.Calendar.MINUTE);
        int night = p.getInt("nightAt", 22 * 60), day = p.getInt("dayAt", 8 * 60);
        boolean isNight = night > day ? (now >= night || now < day) : (now >= night && now < day);
        // One «night» per evening: keyed by the date the night started.
        if (now < day) k.add(java.util.Calendar.DAY_OF_YEAR, -1);
        String tag = k.get(java.util.Calendar.YEAR) + "-" + k.get(java.util.Calendar.DAY_OF_YEAR);
        if (isNight && !tag.equals(p.getString("nightDone", ""))) {
            p.edit().putString("nightDone", tag).putBoolean("nightAutoOn", true).apply();
            if (!p.getBoolean("dimOn", false)) setDim(c, true);
        } else if (!isNight && p.getBoolean("nightAutoOn", false)) morning(c);
    }
    /** Morning: the alarm was stopped (or it's «dayAt»): undo what the automation turned on. */
    static void morning(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("nightAutoOn", false)) return;
        p.edit().putBoolean("nightAutoOn", false).apply();
        if (p.getBoolean("dimOn", false)) setDim(c, false);
    }
    public static class MorningReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { morning(c); }
    }

    // =============== night dimmer ===============
    private static View dimView;
    static int level(Context c) { return prefs(c).getInt("dimAmount", 45); }   // 0–85 % darker
    static int warm(Context c) { return prefs(c).getInt("dimWarm", 20); }      // 0–100 amber

    static void toggleDim(Context c) { setDim(c, !prefs(c).getBoolean("dimOn", false)); }
    static void setDim(Context c, boolean on) {
        prefs(c).edit().putBoolean("dimOn", on).apply();
        if (on) showDim(); else removeDim();
        notifyDim(c);
    }
    private static int dimColor(Context c) {
        float a = Math.min(.88f, level(c) / 100f), w = warm(c) / 100f;
        return Color.argb(Math.round(255 * a), Math.round(120 * w), Math.round(55 * w), 0);
    }
    /** With WRITE_SECURE_SETTINGS (granted once over adb) the dimmer uses Android's own «extra dim» + night light:
     *  they're applied by the display, so they never show up in screenshots. Otherwise a black/amber overlay. */
    static boolean nativeDim(Context c) {
        return Build.VERSION.SDK_INT >= 31 && c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }
    private static void applyNative(Context c, boolean on) {
        ContentResolver r = c.getContentResolver();
        try {
            if (on) {
                Settings.Secure.putInt(r, "reduce_bright_colors_level", Math.min(100, Math.round(level(c) * 1.15f)));
                Settings.Secure.putInt(r, "reduce_bright_colors_activated", 1);
                int w = warm(c);
                if (w > 0) Settings.Secure.putInt(r, "night_display_color_temperature", Math.round(4082 - w / 100f * (4082 - 2596)));
                Settings.Secure.putInt(r, "night_display_activated", w > 0 ? 1 : 0);
            } else {
                Settings.Secure.putInt(r, "reduce_bright_colors_activated", 0);
                Settings.Secure.putInt(r, "night_display_activated", 0);
            }
        } catch (Exception ignored) {}
    }
    private static void showDim() {
        if (S == null) return;
        if (nativeDim(S.svc)) { if (dimView != null) { try { S.wm.removeView(dimView); } catch (Exception ignored) {} dimView = null; } applyNative(S.svc, true); return; }
        if (dimView != null) { dimView.setBackgroundColor(dimColor(S.svc)); return; }
        Point sz = new Point(); S.wm.getDefaultDisplay().getRealSize(sz);
        int big = Math.max(sz.x, sz.y) + 400;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(big, big,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START; lp.x = -200; lp.y = -200;
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
        dimView = new View(S.svc); dimView.setBackgroundColor(dimColor(S.svc));
        try { S.wm.addView(dimView, lp); } catch (Exception e) { dimView = null; }
    }
    private static void removeDim() {
        if (S != null && nativeDim(S.svc) && !prefs(S.svc).getBoolean("dimOn", false)) applyNative(S.svc, false);
        if (dimView != null && S != null) try { S.wm.removeView(dimView); } catch (Exception ignored) {}
        dimView = null;
    }
    private static PendingIntent dimAct(Context c, String what, int code) {
        return PendingIntent.getBroadcast(c, code, new Intent(ACT).setClass(c, DimReceiver.class).putExtra("do", what), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    static void notifyDim(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!prefs(c).getBoolean("dimOn", false)) { nm.cancel(31); return; }
        nm.createNotificationChannel(new NotificationChannel(DIM_CH, "Atenuador de pantalla", NotificationManager.IMPORTANCE_LOW));
        String t = "🌙 Atenuador · " + level(c) + "% más oscuro" + (warm(c) > 0 ? " · cálido " + warm(c) + "%" : "");
        try {
            nm.notify(31, new Notification.Builder(c, DIM_CH).setSmallIcon(R.drawable.qs_dim).setContentTitle(t)
                .setContentText(S == null ? "Activa Luma Panel en Accesibilidad para que funcione" : "Toca los botones para ajustar")
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
                .addAction(new Notification.Action.Builder(null, "☀ Más claro", dimAct(c, "lighter", 32)).build())
                .addAction(new Notification.Action.Builder(null, "🌑 Más oscuro", dimAct(c, "darker", 33)).build())
                .addAction(new Notification.Action.Builder(null, warm(c) >= 80 ? "Sin color" : "🟠 Más cálido", dimAct(c, "warm", 34)).build())
                .setDeleteIntent(dimAct(c, "off", 35))
                .setContentIntent(dimAct(c, "off", 36)).setSubText("Toca para apagar").build());
        } catch (SecurityException ignored) {}
    }
    public static class DimReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            SharedPreferences p = prefs(c);
            switch (String.valueOf(i.getStringExtra("do"))) {
                case "lighter": p.edit().putInt("dimAmount", Math.max(5, level(c) - 10)).apply(); break;
                case "darker": p.edit().putInt("dimAmount", Math.min(85, level(c) + 10)).apply(); break;
                case "warm": p.edit().putInt("dimWarm", warm(c) >= 80 ? 0 : warm(c) + 20).apply(); break;
                case "off": setDim(c, false); PanelService.changed(); return;
            }
            showDim(); notifyDim(c);
        }
    }

    // =============== media watcher ===============
    private static ContentObserver obs;
    private static long lastImg = -1, lastVid = -1;
    private static final Runnable check = Extras::checkMedia;
    private static void watchMedia() {
        obs = new ContentObserver(S.h) { @Override public void onChange(boolean self) { S.h.removeCallbacks(check); S.h.postDelayed(check, 700); } };
        try {
            S.svc.getContentResolver().registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, obs);
            S.svc.getContentResolver().registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, obs);
        } catch (Exception ignored) {}
        // Remember what's already there, so only new files pop up.
        new Thread(() -> { long[] a = newest(true, 1_000_000), b = newest(false, 1_000_000); lastImg = a == null ? 0 : a[0]; lastVid = b == null ? 0 : b[0]; }).start();
    }
    static final String[] TIKTOK = {"com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go", "com.ss.android.ugc.aweme"};
    /** {id, isScreenshotOrTiktok(1/0)} of the newest image/video added in the last {@code secs} seconds. */
    private static long[] newest(boolean image, long secs) {
        if (S == null) return null;
        Uri base = image ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String[] cols = Build.VERSION.SDK_INT >= 29
            ? new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.OWNER_PACKAGE_NAME}
            : new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME};
        try (Cursor c = S.svc.getContentResolver().query(base, cols, MediaStore.MediaColumns.DATE_ADDED + ">?",
                new String[]{String.valueOf(System.currentTimeMillis() / 1000 - secs)}, MediaStore.MediaColumns._ID + " DESC")) {
            if (c == null || !c.moveToFirst()) return null;
            String name = String.valueOf(c.getString(1)).toLowerCase(), path = cols.length > 2 ? String.valueOf(c.getString(2)).toLowerCase() : "",
                owner = cols.length > 3 ? String.valueOf(c.getString(3)) : "";
            boolean hit;
            if (image) hit = name.contains("screenshot") || path.contains("screenshot") || name.contains("captura");
            else { hit = path.contains("tiktok") || name.contains("tiktok"); for (String t : TIKTOK) hit |= t.equals(owner); }
            return new long[]{c.getLong(0), hit ? 1 : 0};
        } catch (Exception e) { return null; }
    }
    private static void checkMedia() {
        if (S == null) return;
        new Thread(() -> {
            long[] img = newest(true, 20), vid = newest(false, 90);
            S.h.post(() -> {
                if (S == null) return;
                if (img != null && img[0] > lastImg) { lastImg = img[0]; if (img[1] == 1 && prefs(S.svc).getBoolean("quickShot", true)) showShotCard(img[0]); }
                if (vid != null && vid[0] > lastVid) { lastVid = vid[0]; if (vid[1] == 1 && prefs(S.svc).getBoolean("tiktokShare", true)) showVideoCard(vid[0]); }
            });
        }).start();
    }

    // =============== floating card ===============
    private static View card; private static int cardDir = -1;
    private static final Runnable autoHide = Extras::hideCard;
    static void hideCard() {
        if (S != null) S.h.removeCallbacks(autoHide);
        if (card != null && S != null) { View v = card; v.animate().alpha(0).translationY(cardDir * dp(S.svc, cardDir > 0 ? 120 : 30)).setDuration(180).withEndAction(() -> { try { S.wm.removeView(v); } catch (Exception ignored) {} }).start(); }
        card = null;
    }
    private static void hideSoon(long ms) { S.h.removeCallbacks(autoHide); S.h.postDelayed(autoHide, ms); }

    private static LinearLayout shell() {
        Context c = S.svc;
        LinearLayout box = new LinearLayout(c); box.setOrientation(LinearLayout.HORIZONTAL); box.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(0xf2202327); bg.setCornerRadius(dp(c, 22)); bg.setStroke(dp(c, 1), 0x33ffffff);
        box.setBackground(bg); box.setElevation(dp(c, 8)); box.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 8));
        return box;
    }
    private static void present(View v) { present(v, false); }
    private static void present(View v, boolean bottom) {
        hideCardNow();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(bottom ? WindowManager.LayoutParams.MATCH_PARENT : WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, PixelFormat.TRANSLUCENT);
        int dir = -1;
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; lp.y = dp(S.svc, bottom ? 36 : 44);
        if (bottom) { FrameLayout f = new FrameLayout(S.svc); f.setPadding(dp(S.svc, 10), 0, dp(S.svc, 10), 0); f.addView(v, new FrameLayout.LayoutParams(-1, -2)); v = f; }
        card = v; cardDir = dir; v.setAlpha(0); v.setTranslationY(-dp(S.svc, 30));
        // Swipe it up (or sideways) to dismiss.
        float[] d0 = new float[2];
        View vv = v;
        vv.setOnTouchListener((x, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) { d0[0] = e.getRawX(); d0[1] = e.getRawY(); S.h.removeCallbacks(autoHide); }
            else if (e.getAction() == MotionEvent.ACTION_MOVE) { float dy = e.getRawY() - d0[1]; x.setTranslationY(dir > 0 ? Math.max(0, dy) : Math.min(0, dy)); if (dir < 0) x.setTranslationX(e.getRawX() - d0[0]); }
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                if (dir * (e.getRawY() - d0[1]) > dp(S.svc, 30) || (dir < 0 && Math.abs(e.getRawX() - d0[0]) > dp(S.svc, 90))) hideCard();
                else { x.animate().translationX(0).translationY(0).setDuration(150).start(); hideSoon(6000); }
            }
            return true;
        });
        try { S.wm.addView(vv, lp); vv.animate().alpha(1).translationY(0).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(2)).start(); }
        catch (Exception e) { card = null; }
    }
    private static void hideCardNow() { if (card != null) { try { S.wm.removeView(card); } catch (Exception ignored) {} card = null; } S.h.removeCallbacks(autoHide); }

    private static TextView btn(String icon, String label, View.OnClickListener l) {
        Context c = S.svc;
        TextView t = new TextView(c); t.setText(icon + "\n" + label); t.setGravity(Gravity.CENTER); t.setTextColor(0xffeef2f5); t.setTextSize(11.5f);
        t.setLineSpacing(dp(c, 2), 1); t.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6));
        GradientDrawable g = new GradientDrawable(); g.setColor(0x14ffffff); g.setCornerRadius(dp(c, 14)); t.setBackground(g);
        t.setOnClickListener(l);
        return t;
    }
    private static void add(LinearLayout box, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.leftMargin = dp(S.svc, 6); box.addView(v, lp);
    }
    private static void thumb(ImageView iv, Uri u, int w, int h) {
        new Thread(() -> {
            Bitmap b = null;
            try { b = S.svc.getContentResolver().loadThumbnail(u, new android.util.Size(w * 2, h * 2), null); } catch (Exception ignored) {}
            Bitmap r = b; if (r != null && S != null) S.h.post(() -> iv.setImageBitmap(r));
        }).start();
    }

    static Uri imgUri(long id) { return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id); }
    static Uri vidUri(long id) { return ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id); }

    private static void showShotCard(long id) {
        Context c = S.svc; Uri u = imgUri(id);
        Runnable edit = () -> { hideCardNow(); c.startActivity(new Intent(c, ShotEditActivity.class).setData(u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK)); };
        String lum = lumina(c, "image/*");
        sheet(u, edit, new View[]{
            lum == null ? null : appBtn(lum, R.drawable.ic_sh_spark, 0xff1d9e75, "Enviar a Lumina", v -> { hideCard(); share(c, u, "image/*", lum); }),
            appBtn(whatsapp(c), R.drawable.ic_sh_chat, 0xff25d366, "WhatsApp", v -> { hideCard(); deleteAfterSend(u); share(c, u, "image/*", whatsapp(c)); }),
            round(R.drawable.ic_sh_folder, 0x33ffffff, "Capturas", v -> { hideCard(); openShots(c, u); })}, 7000);
    }
    /** TikTok bookmark tapped: small pill «Enviar a Lumina» for a few seconds. */
    static void tiktokSaved(String pkg) {
        if (S == null) return;
        Context c = S.svc; String lum = lumina(c, "text/plain");
        if (lum == null) return;
        LinearLayout box = new LinearLayout(c); box.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(0xeb1c1c1e); bg.setCornerRadius(dp(c, 24)); bg.setStroke(1, 0x1fffffff);
        box.setBackground(bg); box.setElevation(dp(c, 12)); box.setPadding(dp(c, 6), dp(c, 6), dp(c, 16), dp(c, 6));
        ImageView ic = new ImageView(c); try { ic.setImageDrawable(c.getPackageManager().getApplicationIcon(lum)); } catch (Exception ignored) {}
        ic.setClipToOutline(true); GradientDrawable o = new GradientDrawable(); o.setShape(GradientDrawable.OVAL); ic.setBackground(o);
        box.addView(ic, new LinearLayout.LayoutParams(dp(c, 36), dp(c, 36)));
        TextView t = new TextView(c); t.setText("Enviar a Lumina"); t.setTextColor(0xffffffff); t.setTextSize(15); t.setPadding(dp(c, 10), 0, 0, 0);
        box.addView(t);
        box.setOnClickListener(v -> { hideCardNow(); PanelService s = PanelService.instance; if (s != null) S.h.postDelayed(s::tiktokToLumina, 250); });
        FrameLayout wrap = new FrameLayout(c); wrap.setPadding(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 12)); wrap.addView(box);
        present(wrap); hideSoon(6000);
    }
    /** Verification code arrived (SMS, mail…): a pill on top, tap = copy it. */
    static void codePill(String code, String from) {
        if (S == null) return;
        Context c = S.svc; S.h.post(() -> {
            LinearLayout box = new LinearLayout(c); box.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable(); bg.setColor(0xeb1c1c1e); bg.setCornerRadius(dp(c, 24)); bg.setStroke(1, 0x1fffffff);
            box.setBackground(bg); box.setElevation(dp(c, 12)); box.setPadding(dp(c, 18), dp(c, 10), dp(c, 18), dp(c, 10));
            TextView t = new TextView(c); t.setText("📋  Copiar código " + code); t.setTextColor(0xffffffff); t.setTextSize(15);
            box.addView(t);
            TextView f = new TextView(c); f.setText("  · " + from); f.setTextColor(0x99ffffff); f.setTextSize(13); f.setSingleLine(true);
            box.addView(f);
            box.setOnClickListener(v -> {
                android.content.ClipboardManager cm = c.getSystemService(android.content.ClipboardManager.class);
                android.content.ClipData d = android.content.ClipData.newPlainText("Código", code);
                if (android.os.Build.VERSION.SDK_INT >= 33) { android.os.PersistableBundle e = new android.os.PersistableBundle(); e.putBoolean("android.content.extra.IS_SENSITIVE", true); d.getDescription().setExtras(e); }
                cm.setPrimaryClip(d);
                t.setText("✓  Código copiado"); f.setText(""); hideSoon(900);
            });
            FrameLayout wrap = new FrameLayout(c); wrap.setPadding(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 12)); wrap.addView(box);
            present(wrap); hideSoon(15000);
        });
    }
    /** Open the folder with all the screenshots (Files app), or the gallery as a fallback. */
    static void openShots(Context c, Uri u) {
        Intent f = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://com.android.externalstorage.documents/document/primary%3APictures%2FScreenshots"), "vnd.android.document/directory")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { c.startActivity(f); return; } catch (Exception ignored) {}
        try { c.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "image/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION)); } catch (Exception ignored) {}
    }
    // Shared to WhatsApp: once the «Send» button is pressed there, the screenshot goes to the trash.
    static Uri pendingDel; static long pendingAt;
    static void deleteAfterSend(Uri u) { pendingDel = u; pendingAt = SystemClock.uptimeMillis(); }
    static void whatsappClick(CharSequence what) {
        if (pendingDel == null || S == null) return;
        if (SystemClock.uptimeMillis() - pendingAt > 10 * 60_000) { pendingDel = null; return; }
        String w = String.valueOf(what).toLowerCase();
        if (!(w.contains("enviar") || w.contains("send"))) return;
        Uri u = pendingDel; pendingDel = null;
        S.h.postDelayed(() -> { if (S != null) S.svc.startActivity(new Intent(S.svc, ShotTrashActivity.class).setData(u).putExtra("quiet", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)); }, 5000);
    }
    /** After sharing: small pill «Delete the screenshot?» for 15 s. */
    private static void askDelete(Uri u) {
        Context c = S.svc;
        LinearLayout box = shell();
        TextView q = new TextView(c); q.setText("¿Borrar la captura?"); q.setTextColor(0xffeef2f5); q.setTextSize(14); q.setPadding(dp(c, 10), 0, dp(c, 4), 0);
        box.addView(q);
        add(box, btn("🗑", "Borrar", v -> { hideCardNow(); trash(c, u); }));
        add(box, btn("✓", "Conservar", v -> hideCard()));
        S.h.postDelayed(() -> { present(box); hideSoon(15000); }, 600);
    }
    private static void showVideoCard(long id) {
        Context c = S.svc; Uri u = vidUri(id);
        String lum = lumina(c, "video/*");
        sheet(u, null, new View[]{
            lum == null ? null : appBtn(lum, R.drawable.ic_sh_spark, 0xff1d9e75, "Enviar a Lumina", v -> { hideCard(); share(c, u, "video/*", lum); }),
            appBtn(whatsapp(c), R.drawable.ic_sh_chat, 0xff25d366, "WhatsApp", v -> { hideCard(); share(c, u, "video/*", whatsapp(c)); }),
            round(R.drawable.ic_sh_share, 0x33ffffff, "Compartir", v -> { hideCard(); share(c, u, "video/*", null); })}, 10000);
    }
    /** iPhone-style card: thumbnail on the left (tap = edit), round icon buttons on the right. Swipe up to dismiss. */
    private static void sheet(Uri u, Runnable onThumb, View[] btns, long ms) {
        Context c = S.svc;
        LinearLayout box = new LinearLayout(c); box.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(0xeb1c1c1e); bg.setCornerRadius(dp(c, 24)); bg.setStroke(1, 0x1fffffff);
        box.setBackground(bg); box.setElevation(dp(c, 12)); box.setPadding(dp(c, 8), dp(c, 8), dp(c, 10), dp(c, 8));
        ImageView iv = new ImageView(c); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setClipToOutline(true);
        GradientDrawable ib = new GradientDrawable(); ib.setCornerRadius(dp(c, 14)); ib.setColor(0xff000000); iv.setBackground(ib);
        box.addView(iv, new LinearLayout.LayoutParams(dp(c, 52), dp(c, 52))); thumb(iv, u, 52, 52);
        if (onThumb != null) iv.setOnClickListener(v -> onThumb.run());
        box.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
        for (View b : btns) if (b != null) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(c, 46), dp(c, 46)); p.leftMargin = dp(c, 10); box.addView(b, p); }
        present(box, true); hideSoon(ms);
    }
    /** The app's own launcher icon (WhatsApp, Lumina…), falling back to a coloured round icon. */
    private static ImageView appBtn(String pkg, int fallback, int color, String what, View.OnClickListener l) {
        Context c = S.svc;
        android.graphics.drawable.Drawable d = null;
        if (pkg != null) try { d = c.getPackageManager().getApplicationIcon(pkg); } catch (Exception ignored) {}
        if (d == null) return round(fallback, color, what, l);
        ImageView b = new ImageView(c); b.setImageDrawable(d); b.setScaleType(ImageView.ScaleType.FIT_CENTER); b.setContentDescription(what);
        b.setClipToOutline(true); GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(0); b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }
    private static ImageView round(int icon, int color, String what, View.OnClickListener l) {
        Context c = S.svc;
        ImageView b = new ImageView(c); b.setImageResource(icon); b.setScaleType(ImageView.ScaleType.CENTER); b.setContentDescription(what);
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(color); b.setBackground(g);
        b.setPadding(dp(c, 11), dp(c, 11), dp(c, 11), dp(c, 11)); b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setOnClickListener(l);
        return b;
    }
    private static TextView pill(String icon, String label, View.OnClickListener l) {
        Context c = S.svc;
        TextView t = new TextView(c); t.setText(icon + "\n" + label); t.setGravity(Gravity.CENTER); t.setTextColor(0xffeef2f5); t.setTextSize(12);
        t.setLineSpacing(dp(c, 3), 1); t.setPadding(0, dp(c, 9), 0, dp(c, 9));
        GradientDrawable g = new GradientDrawable(); g.setColor(0xff2a2f34); g.setCornerRadius(dp(c, 14)); t.setBackground(g);
        t.setOnClickListener(l);
        return t;
    }
    /** Package of the installed «Lumina» app (a web app) that accepts shares, or null. */
    static String lumina(Context c, String type) {
        try {
            Intent s = new Intent(Intent.ACTION_SEND).setType(type);
            for (android.content.pm.ResolveInfo ri : c.getPackageManager().queryIntentActivities(s, 0)) {
                String lb = String.valueOf(ri.loadLabel(c.getPackageManager())) + " " + String.valueOf(ri.activityInfo.applicationInfo.loadLabel(c.getPackageManager()));
                if (lb.toLowerCase().contains("lumina")) return ri.activityInfo.packageName;
            }
        } catch (Exception ignored) {}
        return null;
    }
    /** Screenshot without the night dimmer in it: lift the layer, shoot, put it back. */
    static void screenshot(AccessibilityService svc, long delay) {
        boolean dimmed = dimView != null;
        if (dimmed) removeDim();
        Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(() -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT), dimmed ? Math.max(delay, 250) : delay);
        if (dimmed) h.postDelayed(() -> { if (S != null && prefs(S.svc).getBoolean("dimOn", false)) showDim(); }, Math.max(delay, 250) + 1400);
    }
    private static String whatsapp(Context c) {
        for (String p : new String[]{"com.whatsapp", "com.whatsapp.w4b"})
            try { c.getPackageManager().getPackageInfo(p, 0); return p; } catch (Exception ignored) {}
        return null;
    }
    static void share(Context c, Uri u, String type, String pkg) {
        Intent s = new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        s.setClipData(ClipData.newRawUri("", u));
        Intent go = pkg != null ? s.setPackage(pkg) : Intent.createChooser(s, "Compartir");
        go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { c.startActivity(go); }
        catch (Exception e) { if (pkg != null) share(c, u, type, null); else Toast.makeText(c, "No se pudo compartir", Toast.LENGTH_SHORT).show(); }
    }
    static void trash(Context c, Uri u) {
        c.startActivity(new Intent(c, ShotTrashActivity.class).setData(u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }
}
