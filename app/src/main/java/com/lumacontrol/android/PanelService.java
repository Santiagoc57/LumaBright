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
import android.text.TextUtils;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Luma Panel: an own notification shade drawn as an accessibility overlay.
 * A thin strip at the top edge catches the swipe-down (the panel follows the finger);
 * the panel shows configurable quick toggles, Luma's brightness, media and a condensed notification list.
 */
public class PanelService extends AccessibilityService {
    static volatile PanelService instance;
    private static final int FG = 0xfff4f8fa, MUTED = 0xffb3c2ce;

    // ---------- quick toggle catalog (shared with PanelSettingsActivity) ----------
    static final String[] TILE_IDS = {"wifi", "data", "bluetooth", "torch", "rotate", "sound", "dnd", "location", "screenshot", "settings",
        "airplane", "hotspot", "battery", "lock", "power", "luma", "clima", "sleep", "cinema", "wallet", "dim"};
    static final String[] TILE_NAMES = {"Wi‑Fi", "Datos", "Bluetooth", "Linterna", "Rotación", "Sonido", "No molestar", "Ubicación", "Captura", "Ajustes",
        "Modo avión", "Punto de acceso", "Ahorro batería", "Bloquear", "Apagar", "Luma", "Luma Clima", "Dormir", "Cine", "Billetera", "Extra oscuro"};
    static final int[] TILE_ICONS = {R.drawable.qs_wifi, R.drawable.qs_data, R.drawable.qs_bluetooth, R.drawable.qs_flashlight, R.drawable.qs_rotate,
        R.drawable.qs_bell, R.drawable.qs_dnd, R.drawable.qs_location, R.drawable.qs_screenshot, R.drawable.qs_settings,
        R.drawable.qs_airplane, R.drawable.qs_hotspot, R.drawable.qs_battery, R.drawable.qs_lock, R.drawable.ic_power, R.drawable.qs_sun, R.drawable.qs_cloud, R.drawable.qs_moon, R.drawable.qs_movie, R.drawable.qs_wallet, R.drawable.qs_dim};
    static final String DEFAULT_TILES = "wifi,data,bluetooth,torch,rotate,sound,dnd,location,screenshot,settings";
    static final int[] ACCENTS = {0xffa9e7b5, 0xff8ecbff, 0xffb9a6ff, 0xffffa8c5, 0xffffc27a, 0xfff6e27f, 0xff7fe0d6, 0xffffffff};

    private WindowManager wm;
    private View edge;
    private FrameLayout panel;
    private ScrollView scroll;
    private LinearLayout col;
    private final Handler h = new Handler(Looper.getMainLooper());
    private long shownAt, downT;
    private float downY;
    private boolean dragging;
    private CameraManager cams;
    private String torchId;
    private boolean torchOn;
    private final java.util.LinkedHashSet<String> torchIds = new java.util.LinkedHashSet<>();
    private volatile boolean fingerDown; private long lastTouchAt;
    private boolean closeAllowed;
    private long quietUntil; // our own invisible helper screens (trash) don't close the panel
    private final Runnable rebuild = new Runnable() { public void run() { if (fingerDown) { h.postDelayed(this, 400); return; } build(); } };
    /** Notification cards already shown in this opening: new ones fade in; the rest stay put. */
    private final Set<String> seenCards = new HashSet<>();
    /** Key of the notification being answered inline; rebuilds wait while typing. */
    private String replyKey;
    /** "Check" bookkeeping (Chronotif-style New/Earlier): a check = panel open ≥1.5 s or touched. */
    private long openedWall;
    private boolean interacted;
    private View preview;
    private boolean runningOpen, tilesOpen, tilesMore, tileGesture;
    private int tilePage;
    /** When we open system UI ourselves (power menu, screenshot), don't treat it as the shade. */
    private long ownActionAt;
    private View tilesWrap;
    private float tileY;
    /** Media card swiped away: hidden until the track or app changes. */
    private String hiddenMedia;
    private SeekBar seek; private TextView seekTime; private MediaController seekMc; private boolean seeking;
    /** Current look, read from prefs on every build. */
    private int acc, onAcc, cardBg;
    /** Dismissed but still undoable ("Deshacer"); really cancelled after a few seconds or when the panel closes. */
    private final LinkedHashSet<String> pendingGone = new LinkedHashSet<>();
    private final Set<String> pendingHide = new HashSet<>();
    private View snack;
    private final Runnable commit = this::commitPending;
    /** One line from Luma Clima ("24° Nublado · Lluvia en ~15 min"), fetched when the panel opens. */
    private volatile String weatherLine;
    private final Set<String> revealed = new HashSet<>();
    /** App filter chosen from the icon row above the list (null = all). */
    private String filterPkg;
    /** Swipe-up-to-close tracking. */
    private float closeY; private boolean closing;
    private static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("(?<![\\d.,])(\\d{3}[- ]\\d{3}|\\d{4,8})(?![\\d.,])");
    private static final java.util.regex.Pattern CODE_HINT = java.util.regex.Pattern.compile("(?i)c[oó]digo|code|otp|verific|clave|pin\\b|token|contraseña de un solo uso|one.time");
    private SharedPreferences prefs() { return getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE); }
    private final Runnable seekTick = new Runnable() { public void run() { updateSeek(); if (panel != null) h.postDelayed(this, 1000); } };

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    // ---------- lifecycle ----------
    /** Home / Recents pressed (even when already on the home screen, where no app comes to the front): close the panel. */
    private final BroadcastReceiver navKeys = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String r = String.valueOf(i.getStringExtra("reason"));
            if (panel != null && (r.equals("homekey") || r.equals("recentapps") || r.equals("assist"))
                && SystemClock.uptimeMillis() - shownAt > 300) hide();
        }
    };
    @Override protected void onServiceConnected() {
        instance = this;
        wm = getSystemService(WindowManager.class);
        try { Extras.start(this); } catch (Exception ignored) {}
        try {
            // New screenshot while the panel is open → show it right away.
            shotObs = new android.database.ContentObserver(h) { @Override public void onChange(boolean self) { if (panel != null) changed(); } };
            getContentResolver().registerContentObserver(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, shotObs);
        } catch (Exception ignored) {}
        try {
            IntentFilter nf = new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(navKeys, nf, Context.RECEIVER_EXPORTED); else registerReceiver(navKeys, nf);
        } catch (Exception ignored) {}
        cams = getSystemService(CameraManager.class);
        try {
            for (String id : cams.getCameraIdList()) {
                try {
                    Boolean f = cams.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    Integer facing = cams.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                    if (Boolean.TRUE.equals(f) && (torchId == null || (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK))) torchId = id;
                } catch (Exception ignored) {}
            }
            cams.registerTorchCallback(new CameraManager.TorchCallback() {
                // Android only calls back for cameras that really drive a flash unit (Motorola marks others as "flash" too).
                @Override public void onTorchModeChanged(String id, boolean on) {
                    torchIds.add(id);
                    if (on || id.equals(torchId) || torchId == null || !torchIds.contains(torchId)) { torchId = id; torchOn = on; changed(); }
                }
                @Override public void onTorchModeUnavailable(String id) { torchIds.add(id); if (id.equals(torchId)) torchOn = false; }
            }, h);
        } catch (Exception ignored) {}
        addEdge();
        // One-time: put «Cine» among the buttons.
        SharedPreferences p = prefs();
        if (!p.getBoolean("addedCinema", false)) {
            String t = p.getString("tiles", DEFAULT_TILES);
            if (!(("," + t + ",").contains(",cinema,"))) t = t + ",cinema";
            p.edit().putString("tiles", t).putBoolean("addedCinema", true).apply();
        }
        if (!p.getBoolean("addedDim", false)) {
            String t = p.getString("tiles", DEFAULT_TILES);
            if (!(("," + t + ",").contains(",dim,"))) t = t + ",dim";
            p.edit().putString("tiles", t).putBoolean("addedDim", true).apply();
        }
        if (!p.getBoolean("addedWallet", false)) {
            String t = p.getString("tiles", DEFAULT_TILES);
            if (!(("," + t + ",").contains(",wallet,"))) t = t + ",wallet";
            p.edit().putString("tiles", t).putBoolean("addedWallet", true).apply();
        }
        islandChanged();
    }
    /**
     * Android 10+ won't let apps flip Wi‑Fi, Bluetooth, data or location. So: open that setting, flip its switch
     * through accessibility, close it and bring Luma Panel back — feels like a normal toggle.
     */
    /** Instant toggle with Shizuku when it's running and allowed; otherwise the open-settings-and-flip way. */
    private void viaShell(String cmd, Runnable fallback) {
        if (Sh.ready()) {
            ownActionAt = SystemClock.uptimeMillis();
            Sh.run(cmd, ok -> { if (ok) { performHapticFeedbackSafe(); h.postDelayed(this::build, 350); h.postDelayed(this::build, 1500); } else fallback.run(); });
            return;
        }
        if (Sh.running() && !shizukuDenied()) { Sh.ask(); Toast.makeText(this, "Permite Luma en Shizuku y vuelve a tocar", Toast.LENGTH_LONG).show(); return; }
        fallback.run();
    }
    private static boolean shizukuDenied() { try { return rikka.shizuku.Shizuku.shouldShowRequestPermissionRationale(); } catch (Throwable t) { return true; } }
    private int toggleTries, navSteps;
    private String[] toggleNav;
    private void autoToggle(Intent i, String... words) { autoToggleVia(i, null, words); }
    /** Like autoToggle, but when the switch isn't on the first screen, taps through {@code nav} (exact row titles, "a|b" = alternatives). */
    private void autoToggleVia(Intent i, String[] nav, String... words) {
        ownActionAt = SystemClock.uptimeMillis();
        if (panel != null) removePanel();
        try { startActivity(settingsFlags(new Intent(i))); } catch (Exception e) { Toast.makeText(this, "No se pudo abrir el ajuste", Toast.LENGTH_SHORT).show(); return; }
        toggleTries = 0; navSteps = 0; toggleNav = nav;
        h.postDelayed(() -> toggleTick(words), 350);
    }
    private void toggleTick(String[] words) {
        ownActionAt = SystemClock.uptimeMillis();
        if (++toggleTries > 14) { Toast.makeText(this, "No encontré el interruptor; cámbialo aquí", Toast.LENGTH_SHORT).show(); return; }
        List<AccessibilityNodeInfo> sw = new ArrayList<>(), roots = new ArrayList<>();
        try {
            for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || r.getPackageName() == null || getPackageName().contentEquals(r.getPackageName())) continue;
                roots.add(r);
                collectSwitches(r, sw, 0);
            }
        } catch (Exception ignored) {}
        AccessibilityNodeInfo pick = null;
        // The row title can sit a few levels above the switch (Wi‑Fi panel with Wi‑Fi off): widen step by step
        // so the nearest row wins over a neighbour's text.
        outer:
        for (int up = 1; up <= 3; up++) for (String wd : words) for (AccessibilityNodeInfo n : sw) {
            AccessibilityNodeInfo a = n;
            for (int k = 0; k < up && a != null; k++) a = a.getParent();
            String ctx = label(n) + " " + (a == null ? "" : rowText(a, 0));
            if (ctx.contains(wd)) { pick = n; break outer; }
        }
        if (pick == null && sw.size() == 1 && toggleNav == null) pick = sw.get(0);
        if (pick == null && toggleNav != null && navSteps < toggleNav.length) {
            String[] alts = toggleNav[navSteps].split("\\|");
            AccessibilityNodeInfo row = findIn(roots, x -> {
                CharSequence t = x.getText(); if (t == null) return false;
                String s = t.toString().trim();
                for (String a : alts) if (a.equalsIgnoreCase(s)) return true;
                return false;
            });
            if (row != null) { click(row); navSteps++; toggleTries = 0; h.postDelayed(() -> toggleTick(words), 600); return; }
            AccessibilityNodeInfo sc = findIn(roots, AccessibilityNodeInfo::isScrollable);
            if (sc != null) sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        }
        if (pick == null) { h.postDelayed(() -> toggleTick(words), 250); return; }
        boolean was = pick.isChecked();
        click(pick);
        performHapticFeedbackSafe();
        final int backs = navSteps + 1;
        h.postDelayed(() -> backThenShow(backs), 350);
        Toast.makeText(this, was ? "Apagado" : "Encendido", Toast.LENGTH_SHORT).show();
    }
    /** Leaves the settings screens we walked into, one Back each, then reopens Luma Panel. */
    private void backThenShow(int left) {
        ownActionAt = SystemClock.uptimeMillis();
        if (left <= 0) { performGlobalAction(GLOBAL_ACTION_HOME); return; } // end on the home screen, not back in the panel
        performGlobalAction(GLOBAL_ACTION_BACK);
        h.postDelayed(() -> backThenShow(left - 1), left == 1 ? 450 : 280);
    }
    private void collectSwitches(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int d) {
        if (n == null || d > 30) return;
        if (n.isCheckable() && n.isVisibleToUser() && n.isEnabled()) out.add(n);
        for (int k = 0; k < n.getChildCount(); k++) collectSwitches(n.getChild(k), out, d + 1);
    }
    private String rowText(AccessibilityNodeInfo n, int d) {
        if (n == null || d > 4) return "";
        StringBuilder b = new StringBuilder(label(n));
        for (int k = 0; k < n.getChildCount(); k++) b.append(' ').append(rowText(n.getChild(k), d + 1));
        return b.toString();
    }
    private void performHapticFeedbackSafe() { try { if (edge != null) edge.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING); } catch (Exception ignored) {} }

    /** Cameras that really have a flash, back-facing first. */
    private List<String> flashCams() {
        List<String> back = new ArrayList<>(), other = new ArrayList<>();
        try {
            for (String id : cams.getCameraIdList()) {
                try {
                    CameraCharacteristics ch = cams.getCameraCharacteristics(id);
                    if (!Boolean.TRUE.equals(ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) continue;
                    Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                    (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK ? back : other).add(id);
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        back.addAll(other);
        // Cameras confirmed by the torch callback go first.
        List<String> res = new ArrayList<>(torchIds);
        for (String id : back) if (!res.contains(id)) res.add(id);
        return res;
    }
    /** True only when System UI really shows its full notification shade (not a heads-up, toast or volume bar). */
    private boolean systemShadeOpen() {
        try {
            if (getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()) return false;
            int screenH = getResources().getDisplayMetrics().heightPixels;
            for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
                android.view.accessibility.AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                boolean sys = "com.android.systemui".contentEquals(String.valueOf(root.getPackageName()));
                Rect b = new Rect(); w.getBoundsInScreen(b);
                if (sys && b.height() > screenH * 0.6f && b.top <= dp(40)) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }
    private final Map<String, Long> ttCounts = new HashMap<>(); private String ttBookmarkId = "~";
    // ---- TikTok › Lumina: tap «Compartir», then the Lumina icon (or «Más» › Lumina in Android's chooser) ----
    void tiktokToLumina() {
        AccessibilityNodeInfo r = getRootInActiveWindow();
        AccessibilityNodeInfo share = r == null ? null : findNode(r, new String[]{"compartir", "share"}, true);
        if (share == null) { dumpTT(r); Toast.makeText(this, "No encontré Compartir en TikTok", Toast.LENGTH_SHORT).show(); return; }
        clickUp(share);
        pollCopy(0);
    }
    /** TikTok's share panel hides its app row from accessibility, but «Copiar ID del video» is there:
     *  copy the ID, close the panel, and a tiny screen reads the clipboard and shares the link to Lumina. */
    private void pollCopy(int n) {
        h.postDelayed(() -> {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            AccessibilityNodeInfo cp = r == null ? null : findNode(r, new String[]{"copiar enlace", "copy link", "copiar id del video", "copy video id"}, false);
            if (cp != null) {
                boolean isId = String.valueOf(cp.getText()).toLowerCase(Locale.ROOT).contains("id");
                clickUp(cp);
                h.postDelayed(() -> {
                    AccessibilityNodeInfo r2 = getRootInActiveWindow();
                    AccessibilityNodeInfo close = r2 == null ? null : findNode(r2, new String[]{"cerrar", "close"}, true);
                    if (close != null) clickUp(close);
                    startActivity(new Intent(this, ClipShareActivity.class).putExtra("id", isId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
                }, 500);
                return;
            }
            if (n == 6) dumpTT(r);
            if (n < 12) pollCopy(n + 1);
            else Toast.makeText(this, "No encontré «Copiar» en TikTok", Toast.LENGTH_SHORT).show();
        }, 300);
    }
    private static void dumpTT(AccessibilityNodeInfo r) {
        StringBuilder b = new StringBuilder(); dumpInto(r, b, 0);
        android.util.Log.i("LumaTT", "window " + (r == null ? "" : r.getPackageName()) + ": " + b);
    }
    private static void dumpInto(AccessibilityNodeInfo n, StringBuilder b, int d) {
        if (n == null || b.length() > 3500 || d > 25) return;
        if (n.getText() != null || n.getContentDescription() != null) b.append("[").append(n.getText()).append("/").append(n.getContentDescription()).append(n.isClickable() ? "*" : "").append("] ");
        for (int i = 0; i < n.getChildCount(); i++) dumpInto(n.getChild(i), b, d + 1);
    }
    private static AccessibilityNodeInfo findNode(AccessibilityNodeInfo n, String[] keys, boolean descOnly) {
        if (n == null) return null;
        String d = String.valueOf(n.getContentDescription()).toLowerCase(Locale.ROOT), t = String.valueOf(n.getText()).toLowerCase(Locale.ROOT);
        for (String k : keys) if ((d.startsWith(k) || d.equals(k)) || (!descOnly && (t.equals(k) || t.startsWith(k + " ") || t.contains(k) && k.length() > 4))) if (n.isVisibleToUser()) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo f = findNode(n.getChild(i), keys, descOnly); if (f != null) return f; }
        return null;
    }
    private static void clickUp(AccessibilityNodeInfo n) {
        for (AccessibilityNodeInfo x = n; x != null; x = x.getParent()) if (x.isClickable()) { x.performAction(AccessibilityNodeInfo.ACTION_CLICK); return; }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            String cpk = e.getPackageName() == null ? "" : e.getPackageName().toString();
            if (Arrays.asList(Extras.TIKTOK).contains(cpk)) {
                StringBuilder sb = new StringBuilder(e.getContentDescription() + " " + e.getText());
                AccessibilityNodeInfo src = e.getSource(); String vid = "";
                for (AccessibilityNodeInfo x = src; x != null && sb.length() < 400; x = x.getParent()) {
                    if (x == src) vid = String.valueOf(x.getViewIdResourceName());
                    sb.append(" | ").append(x.getContentDescription()).append(" ").append(x.isSelected() ? "[sel]" : "");
                    if (x != src && x.getChildCount() > 4) break;
                }
                String what = sb.toString().toLowerCase(Locale.ROOT);
                android.util.Log.i("LumaTT", "click " + vid + ": " + what);
                // The bookmark shows its count («4233» → «4234»): +1 on the same button = just saved.
                String num = String.valueOf(e.getText()).replaceAll("[^0-9]", "");
                boolean plusOne = false;
                if (!num.isEmpty() && num.length() < 12) { long v = Long.parseLong(num); Long prev = ttCounts.put(vid, v); plusOne = (ttBookmarkId.equals(vid) || vid.endsWith("/ia1")) && (prev == null || v != prev - 1); }
                boolean saveWord = (what.contains("favorit") || what.contains("bookmark") || what.contains("guardad") || what.contains("guardar"))
                    && !what.contains("quitar") && !what.contains("remove") && !what.contains("eliminar");
                if (saveWord && !num.isEmpty()) ttBookmarkId = vid;
                if (saveWord || plusOne) Extras.tiktokSaved(cpk);
            }
            if (Extras.pendingDel != null && e.getPackageName() != null && e.getPackageName().toString().startsWith("com.whatsapp"))
                Extras.whatsappClick(e.getContentDescription() + " " + e.getText() + " " + (e.getSource() != null ? e.getSource().getViewIdResourceName() : ""));
            return;
        }
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && e.getPackageName() != null) {
            String pk = e.getPackageName().toString();
            if (!pk.equals(getPackageName()) && !pk.equals("com.android.systemui")) {
                boolean home = pk.equals(homePackage());
                if (home != onHome) { onHome = home; islandChanged(); }
            }
        }
        // The system shade opened anyway (pulled from an uncovered spot): close it and open ours.
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && panel == null && e.getPackageName() != null
            && "com.android.systemui".contentEquals(e.getPackageName()) && prefs().getBoolean("replaceShade", true)
            && SystemClock.uptimeMillis() - ownActionAt > 1500) {
            String what = (String.valueOf(e.getClassName()) + " " + e.getText()).toLowerCase(Locale.ROOT);
            if (what.contains("notific") || what.contains("shade") || what.contains("quick settings") || what.contains("ajustes rápidos") || what.contains("persiana")) {
                // Heads-up notifications also come from System UI: only act if the full shade is really down.
                h.postDelayed(() -> {
                    if (panel != null || !systemShadeOpen()) return;
                    if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
                    h.postDelayed(() -> show(false), 200);
                }, 180);
                return;
            }
        }
        // Another app/launcher came to the front (e.g. Home pressed): close the panel.
        if (replyKey != null || dragging) return; // keyboard opening is not "another app"
        // Not for System UI (a notification banner/heads-up, volume, toasts) nor the keyboard: those aren't "another app".
        if (panel != null && e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            && e.getPackageName() != null && !getPackageName().contentEquals(e.getPackageName())
            && !"com.android.systemui".contentEquals(e.getPackageName()) && !isKeyboard(e.getPackageName())
            && !String.valueOf(e.getClassName()).contains("Toast") && SystemClock.uptimeMillis() > quietUntil
            && SystemClock.uptimeMillis() - shownAt > 600) hide();
    }
    private boolean isKeyboard(CharSequence pkg) {
        String ime = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return ime != null && pkg != null && ime.startsWith(pkg + "/");
    }
    @Override public void onInterrupt() {}
    @Override public void onDestroy() {
        try { unregisterReceiver(navKeys); } catch (Exception ignored) {}
        Extras.stop();
        try { if (shotObs != null) getContentResolver().unregisterContentObserver(shotObs); } catch (Exception ignored) {}
        removePanel();
        removeIsland();
        if (edge != null) { try { wm.removeView(edge); } catch (Exception ignored) {} edge = null; }
        instance = null;
        super.onDestroy();
    }

    // ---------- pop-up widgets (live events under the home-screen clock) ----------
    private FrameLayout island;
    private LinearLayout islandStack;
    private int islandMode = -1; // 0 = home (glass cards), 1 = small pill elsewhere
    private boolean onHome;
    private String homePkg;
    private long previewUntil;
    private final Set<String> islandShown = new HashSet<>();
    private final Runnable islandRun = this::refreshIsland;
    static void islandChanged() {
        PanelService s = instance;
        if (s == null) return;
        s.h.removeCallbacks(s.islandRun);
        s.h.postDelayed(s.islandRun, 250);
    }
    private void removeIsland() {
        if (island != null) { try { wm.removeView(island); } catch (Exception ignored) {} island = null; islandStack = null; islandMode = -1; }
    }
    private String homePackage() {
        if (homePkg == null) {
            try {
                android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
                if (ri != null && ri.activityInfo != null) homePkg = ri.activityInfo.packageName;
            } catch (Exception ignored) {}
        }
        return homePkg;
    }
    /** Shows a sample widget for a few seconds so the height can be adjusted. */
    void previewIsland() { previewUntil = SystemClock.uptimeMillis() + 6000; islandChanged(); h.postDelayed(this::refreshIsland, 6100); }

    private GradientDrawable glassCard() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x7a26313d, 0x55121a22});
        g.setCornerRadius(dp(24)); g.setStroke(dp(1), B(0x55ffffff));
        return g;
    }
    private TextView shadowText(CharSequence s, float size, int color, boolean bold) {
        TextView t = text(s, size, color, bold); t.setShadowLayer(dp(3), 0, dp(1), 0x99000000); return t;
    }

    /**
     * Pop-up widgets: while something is happening (music, a call, a Rappi/Uber order, a download, a timer)
     * glass cards appear on the home screen under the clock, stacked; each one leaves when its event ends.
     */
    private void refreshIsland() {
        try { pushEventsWidget(); } catch (Exception ignored) {}
        if (wm == null || instance != this || panel != null || !prefs().getBoolean("island", true)) { removeIsland(); return; }
        NotifListener nl = NotifListener.instance;
        boolean preview = SystemClock.uptimeMillis() < previewUntil;
        Set<String> hiddenN = prefs().getStringSet("hiddenNotifs", Collections.emptySet());
        StatusBarNotification call = null;
        List<StatusBarNotification> lives = new ArrayList<>();
        if (nl != null) try {
            for (StatusBarNotification s : nl.getActiveNotifications()) {
                if (hiddenN.contains(s.getKey())) continue;
                Notification n = s.getNotification();
                boolean ongoing = (n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE)) != 0;
                if (Notification.CATEGORY_CALL.equals(n.category) && ongoing) call = s;
                else if (isLive(n) && !s.getPackageName().equals(getPackageName()) && !n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) lives.add(s);
            }
        } catch (Exception ignored) {}
        lives.sort((x, y) -> Long.compare(y.getPostTime(), x.getPostTime()));
        while (lives.size() > 3) lives.remove(lives.size() - 1);
        MediaController mc = null;
        if (nl != null) try {
            for (MediaController m : getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(this, NotifListener.class))) {
                PlaybackState st = m.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING && m.getMetadata() != null) { mc = m; break; }
            }
        } catch (Exception ignored) {}
        boolean any = call != null || mc != null || !lives.isEmpty() || preview;
        boolean floating = prefs().getInt("popupStyle", 0) == 1;
        int mode = preview || (onHome && floating) ? 0 : !onHome && prefs().getInt("islandElsewhere", 0) == 1 ? 1 : -1;
        if (!any || mode < 0) { removeIsland(); islandShown.clear(); return; }
        acc = accent(this);
        onAcc = Color.luminance(acc) > 0.45f ? 0xff0e1a14 : 0xffffffff;
        if (island != null && islandMode != mode) removeIsland();
        if (island == null) {
            island = new FrameLayout(this);
            islandStack = new LinearLayout(this); islandStack.setOrientation(LinearLayout.VERTICAL);
            island.addView(islandStack, new FrameLayout.LayoutParams(-1, -2));
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int w = mode == 0 ? Math.round(dm.widthPixels * 0.92f) : ViewGroup.LayoutParams.WRAP_CONTENT;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            if (mode == 0) lp.y = Math.round(dm.heightPixels * prefs().getInt("islandY", 30) / 100f);
            else { int sb = 0; int rid = getResources().getIdentifier("status_bar_height", "dimen", "android"); if (rid > 0) sb = getResources().getDimensionPixelSize(rid); lp.y = sb + dp(4); }
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            try { wm.addView(island, lp); } catch (Exception e) { island = null; islandStack = null; return; }
            islandMode = mode;
        }
        islandStack.removeAllViews();
        Set<String> nowIds = new HashSet<>();
        if (mode == 1) {
            // Elsewhere: one small black pill; tap opens Luma Panel.
            LinearLayout pillV = new LinearLayout(this); pillV.setGravity(Gravity.CENTER_VERTICAL); pillV.setPadding(dp(6), dp(5), dp(12), dp(5));
            pillV.setBackground(solid(0xf2000000, 20));
            View lead; String label;
            if (call != null) { TextView ph = text("📞", 13, FG, false); ph.setGravity(Gravity.CENTER); ph.setBackground(solid(0xff2e9e6a, 12)); lead = ph; CharSequence t = call.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE); label = t == null ? "Llamada" : t.toString(); }
            else if (mc != null) { Bitmap art = artOf(mc.getMetadata()); if (art != null) { ImageView iv = new ImageView(this); iv.setImageBitmap(art); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); round(iv, 6); lead = iv; } else lead = icon(R.drawable.qs_play, acc, 18); label = String.valueOf(mc.getMetadata().getString(MediaMetadata.METADATA_KEY_TITLE)); }
            else { StatusBarNotification l = lives.get(0); lead = appBadge(l, 24); CharSequence t = l.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE); label = t == null ? appName(l.getPackageName()) : t.toString(); }
            pillV.addView(lead, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView tv = text(label, 13, FG, true); tv.setSingleLine(true); tv.setEllipsize(TextUtils.TruncateAt.END); tv.setMaxWidth(dp(160)); tv.setPadding(dp(8), 0, dp(2), 0);
            pillV.addView(tv);
            int extra = (call != null ? 1 : 0) + (mc != null ? 1 : 0) + lives.size() - 1;
            if (extra > 0) pillV.addView(text("  +" + extra, 12, MUTED, true));
            pillV.setOnClickListener(v -> show(false));
            islandStack.addView(pillV);
            return;
        }
        if (preview) {
            LinearLayout c = popCard("preview");
            TextView t = shadowText("Así se verán tus widgets emergentes", 15, FG, true); c.addView(t);
            c.addView(shadowText("Pedidos, viajes, música, descargas, temporizadores…", 12.5f, 0xffdde6ec, false));
            nowIds.add("preview");
        }
        if (call != null) {
            Notification n = call.getNotification();
            LinearLayout c = popCard("call");
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
            TextView ph = text("📞", 16, FG, false); ph.setGravity(Gravity.CENTER); ph.setBackground(solid(0xff2e9e6a, 18));
            r.addView(ph, new LinearLayout.LayoutParams(dp(36), dp(36)));
            LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(dp(12), 0, 0, 0);
            CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE), x = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            b.addView(shadowText(t == null ? "Llamada" : t, 16, FG, true));
            if (x != null) b.addView(shadowText(x, 12.5f, 0xffdde6ec, false));
            r.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(r);
            if (n.actions != null) { LinearLayout acts = new LinearLayout(this); for (Notification.Action a : n.actions) if (a.title != null) actionChip(acts, a.title.toString(), FG, () -> send(a.actionIntent)); c.addView(acts); }
            c.setOnClickListener(v -> send(n.contentIntent));
            nowIds.add("call");
        }
        if (mc != null) {
            MediaMetadata md = mc.getMetadata();
            MediaController fmc = mc;
            LinearLayout c = popCard("media");
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
            Bitmap art = artOf(md);
            if (art != null) { ImageView iv = new ImageView(this); iv.setImageBitmap(art); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); round(iv, 12); r.addView(iv, new LinearLayout.LayoutParams(dp(46), dp(46))); }
            LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(dp(12), 0, dp(4), 0);
            TextView tt = shadowText(String.valueOf(md.getString(MediaMetadata.METADATA_KEY_TITLE)), 15, FG, true); tt.setSingleLine(true); tt.setEllipsize(TextUtils.TruncateAt.END);
            String artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
            TextView ar = shadowText(artist == null ? appName(fmc.getPackageName()) : artist, 12.5f, 0xffdde6ec, false); ar.setSingleLine(true); ar.setEllipsize(TextUtils.TruncateAt.END);
            b.addView(tt); b.addView(ar);
            r.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
            MediaController.TransportControls tc = fmc.getTransportControls();
            int[] res = {R.drawable.qs_prev, R.drawable.qs_pause, R.drawable.qs_next};
            Runnable[] acts = {tc::skipToPrevious, tc::pause, tc::skipToNext};
            for (int k = 0; k < 3; k++) {
                final Runnable a = acts[k];
                FrameLayout bt = new FrameLayout(this);
                bt.addView(icon(res[k], FG, 24), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
                bt.setOnClickListener(v -> { a.run(); h.postDelayed(this::refreshIsland, 600); });
                r.addView(bt, new LinearLayout.LayoutParams(dp(38), dp(40)));
            }
            c.addView(r);
            View spd = speedRow(fmc, true);
            if (spd != null) c.addView(spd);
            c.setOnClickListener(v -> { PendingIntent pi = fmc.getSessionActivity(); if (pi != null) send(pi); });
            nowIds.add("media");
        }
        for (StatusBarNotification l : lives) {
            Notification n = l.getNotification(); Bundle x = n.extras;
            LinearLayout c = popCard(l.getKey());
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(appBadge(l, 38));
            LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(dp(12), 0, 0, 0);
            CharSequence t = x.getCharSequence(Notification.EXTRA_TITLE), tx = x.getCharSequence(Notification.EXTRA_TEXT);
            TextView tt = shadowText(t == null ? appName(l.getPackageName()) : t, 15, FG, true); tt.setSingleLine(true); tt.setEllipsize(TextUtils.TruncateAt.END);
            b.addView(tt);
            if (tx != null) { TextView tv = shadowText(tx, 12.5f, 0xffdde6ec, false); tv.setMaxLines(2); tv.setEllipsize(TextUtils.TruncateAt.END); b.addView(tv); }
            r.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
            if (x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) {
                Chronometer ch = new Chronometer(this); ch.setTextColor(T(FG)); ch.setTextSize(17); ch.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
                ch.setBase(SystemClock.elapsedRealtime() - (System.currentTimeMillis() - n.when));
                if (x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)) { ch.setCountDown(true); ch.setBase(SystemClock.elapsedRealtime() + (n.when - System.currentTimeMillis())); }
                ch.start(); r.addView(ch);
            }
            c.addView(r);
            int max = x.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
            boolean ind = x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false);
            if (max > 0 || ind) {
                ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                pb.setIndeterminate(ind); pb.setMax(Math.max(1, max)); pb.setProgress(x.getInt(Notification.EXTRA_PROGRESS, 0));
                pb.setProgressTintList(android.content.res.ColorStateList.valueOf(acc));
                pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(acc));
                pb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x40ffffff));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(8)); lp.topMargin = dp(8); c.addView(pb, lp);
            }
            c.setOnClickListener(v -> send(n.contentIntent));
            nowIds.add(l.getKey());
        }
        islandShown.retainAll(nowIds);
        islandShown.addAll(nowIds);
    }
    /** Fills the fixed "Luma Eventos" home-screen widget (if placed). */
    /** ✕ on a home-widget card: hide that event until it ends. */
    static void hideWidgetEvent(Context c, String key) {
        if (key == null) return;
        if (key.startsWith("p:")) { removeNote(c, key.substring(2)); return; } // ✕ on a pin deletes the note
        SharedPreferences p = c.getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
        Set<String> m = new HashSet<>(p.getStringSet("widgetHidden", Collections.emptySet()));
        m.add(key); p.edit().putStringSet("widgetHidden", m).apply();
        islandChanged();
    }
    private void pushEventsWidget() {
        if (!EventsWidget.placed(this)) return;
        NotifListener nl = NotifListener.instance;
        List<EventsWidget.Ev> evs = new ArrayList<>();
        float speed = 1f;
        if (nl != null) {
            Set<String> hiddenN = prefs().getStringSet("hiddenNotifs", Collections.emptySet());
            Set<String> wHidden = prefs().getStringSet("widgetHidden", Collections.emptySet());
            Set<String> seen = new HashSet<>();
            MediaController mc = null;
            try {
                for (MediaController m : getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(this, NotifListener.class))) {
                    PlaybackState st = m.getPlaybackState();
                    if (st != null && m.getMetadata() != null && (st.getState() == PlaybackState.STATE_PLAYING || st.getState() == PlaybackState.STATE_PAUSED)) {
                        if (mc == null || st.getState() == PlaybackState.STATE_PLAYING) mc = m;
                        if (st.getState() == PlaybackState.STATE_PLAYING) break;
                    }
                }
            } catch (Exception ignored) {}
            String mKey = mc == null ? null : "m:" + mc.getPackageName() + "|" + mc.getMetadata().getString(MediaMetadata.METADATA_KEY_TITLE);
            if (mKey != null) seen.add(mKey);
            if (mc != null && !wHidden.contains(mKey)) {
                MediaMetadata md = mc.getMetadata(); PlaybackState st = mc.getPlaybackState();
                EventsWidget.Ev e = new EventsWidget.Ev(); e.key = mKey;
                e.media = true; e.playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
                e.title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                String ar = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                e.text = ar == null ? appName(mc.getPackageName()) : ar;
                e.img = EventsWidget.scale(artOf(md), 160);
                if (e.img == null) e.img = EventsWidget.bitmap(appIcon(mc.getPackageName()), 96);
                e.open = mc.getSessionActivity();
                e.youtube = mc.getPackageName().toLowerCase(Locale.ROOT).contains("youtube");
                Float ch = chosenSpeed.get(mc.getPackageName());
                speed = ch != null ? ch : st == null ? 1f : st.getPlaybackSpeed();
                long dur = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
                if (dur > 0 && st != null) { e.max = (int) (dur / 1000); e.prog = (int) (st.getPosition() / 1000); }
                evs.add(e);
                if (e.youtube) { prefs().edit().putString("lastYtPkg", mc.getPackageName()).apply(); saveLastYt(e); }
            } else if (mc != null && wHidden.contains(mKey) && mc.getPackageName().toLowerCase(Locale.ROOT).contains("youtube")) {
                prefs().edit().remove("lastYt").apply();
            }
            // YouTube closed but you didn't tap ✕: keep the last video on the widget so you can find it later.
            if (evs.isEmpty() && prefs().contains("lastYt")) {
                String t = prefs().getString("lastYt", ""), key = "m:last|" + t;
                seen.add(key);
                if (wHidden.contains(key)) prefs().edit().remove("lastYt").apply();
                else {
                    EventsWidget.Ev e = new EventsWidget.Ev(); e.key = key; e.media = true; e.playing = false;
                    e.title = t; e.text = "Seguir viendo en YouTube";
                    e.img = android.graphics.BitmapFactory.decodeFile(new java.io.File(getFilesDir(), "lastyt.png").getPath());
                    String pkg = prefs().getString("lastYtPkg", "com.google.android.youtube");
                    Intent si = new Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(android.app.SearchManager.QUERY, t).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (getPackageManager().resolveActivity(si, 0) == null) si = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/results?search_query=" + android.net.Uri.encode(t))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    e.open = PendingIntent.getActivity(this, 71, si, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                    evs.add(e);
                }
            }
            try {
                List<StatusBarNotification> list = new ArrayList<>(Arrays.asList(nl.getActiveNotifications()));
                list.sort((x, y) -> Long.compare(y.getPostTime(), x.getPostTime()));
                for (StatusBarNotification sb : list) {
                    if (evs.size() >= 3) break;
                    if (hiddenN.contains(sb.getKey()) || sb.getPackageName().equals(getPackageName())) continue;
                    seen.add("n:" + sb.getKey());
                    if (wHidden.contains("n:" + sb.getKey())) continue;
                    Notification n = sb.getNotification();
                    boolean ongoing = (n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE)) != 0;
                    boolean isCall = Notification.CATEGORY_CALL.equals(n.category) && ongoing;
                    if (!isCall && (!isLive(n) || n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION))) continue;
                    EventsWidget.Ev e = new EventsWidget.Ev(); e.key = "n:" + sb.getKey();
                    e.title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
                    if (e.title == null) e.title = appName(sb.getPackageName());
                    e.text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
                    if (isCall) { e.call = true; e.text = "📞 " + (e.text == null ? "Llamada en curso" : e.text); }
                    Icon li = n.getLargeIcon();
                    Drawable d = li == null ? null : cachedIcon("l:" + sb.getKey() + "#" + sb.getPostTime(), li);
                    e.img = EventsWidget.bitmap(d != null ? d : appIcon(sb.getPackageName()), 96);
                    e.max = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0); e.prog = n.extras.getInt(Notification.EXTRA_PROGRESS, 0);
                    e.ind = n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false);
                    e.open = n.contentIntent;
                    if (isCall) evs.add(evs.isEmpty() || !evs.get(0).media ? 0 : 1, e); else evs.add(e);
                }
            } catch (Exception ignored) {}
            // Forget hidden cards that ended (song changed, notification gone), so they can come back next time.
            if (!wHidden.isEmpty() && !seen.containsAll(wHidden)) {
                Set<String> keep = new HashSet<>(wHidden); keep.retainAll(seen);
                prefs().edit().putStringSet("widgetHidden", keep).apply();
            }
        }
        // Pinned notes go right after music/calls, so they're always visible on the home screen.
        int at = 0; while (at < evs.size() && (evs.get(at).media || evs.get(at).call)) at++;
        JSONArray notes = notesList();
        for (int k = notes.length() - 1; k >= 0; k--) {
            EventsWidget.Ev e = new EventsWidget.Ev();
            e.key = "p:" + notes.optString(k); e.title = "📌 " + notes.optString(k); e.pin = true;
            evs.add(at, e);
        }
        while (evs.size() > 3) evs.remove(evs.size() - 1);
        EventsWidget.push(this, evs, speed);
    }

    private String lastYtSaved;
    private void saveLastYt(EventsWidget.Ev e) {
        if (e.title == null) return;
        String t = e.title.toString();
        if (t.equals(lastYtSaved)) return;
        lastYtSaved = t;
        prefs().edit().putString("lastYt", t).apply();
        Bitmap b = e.img;
        if (b != null) new Thread(() -> { try (java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(getFilesDir(), "lastyt.png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, o); } catch (Exception ignored) {} }).start();
    }
    // ---------- YouTube speed through its own menus (it ignores external speed requests) ----------
    /** Sets speed: first the normal way; if YouTube ignores it, Luma opens YouTube's speed menu and taps the option. */
    void setSpeed(MediaController mc, float v) {
        String pkg = mc.getPackageName();
        chosenSpeed.put(pkg, v);
        try { if (Build.VERSION.SDK_INT >= 29) mc.getTransportControls().setPlaybackSpeed(v); } catch (Exception ignored) {}
        h.postDelayed(() -> {
            PlaybackState st = mc.getPlaybackState();
            boolean worked = st != null && Math.abs(st.getPlaybackSpeed() - v) < 0.01f;
            if (!worked && pkg.toLowerCase(Locale.ROOT).contains("youtube") && prefs().getBoolean("ytTap", true)) ytSpeedUI(mc, v);
            islandChanged();
        }, 600);
    }
    private int ytStep, ytTries;
    private final StringBuilder ytLog = new StringBuilder();
    private void ytSpeedUI(MediaController mc, float v) {
        String pkg = mc.getPackageName();
        ownActionAt = SystemClock.uptimeMillis();
        if (panel != null) { removePanel(); }
        boolean ytFront = ytRoots(pkg).size() > 0 && pkg.contentEquals(String.valueOf(getRootInActiveWindow() == null ? "" : getRootInActiveWindow().getPackageName()));
        if (!ytFront) { PendingIntent pi = mc.getSessionActivity(); if (pi != null) send(pi); }
        ytStep = 0; ytTries = 0; ytLog.setLength(0);
        ytLog.append("Luma · velocidad ").append(v).append(" en ").append(pkg).append(" (al frente: ").append(ytFront).append(")\n");
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        if (dm.heightPixels > dm.widthPixels) {
            // Portrait: YouTube hides its player controls from accessibility, so use Morphe's own speed button.
            mbTaps = 0; mbSeen.clear(); mbLast = -1f; mbWasFront = ytFront;
            h.postDelayed(() -> morpheTick(mc, v), ytFront ? 400 : 1600);
        } else h.postDelayed(() -> ytTick(pkg, v), ytFront ? 350 : 1500);
    }

    // ---------- Morphe speed button (portrait only) ----------
    private int mbTaps; private float mbLast; private boolean mbWasFront;
    private final List<Float> mbSeen = new ArrayList<>();
    /** The portrait player (full width, upper part of the screen), or null if YouTube isn't showing it. */
    private Rect morphePlayer(String pkg) {
        AccessibilityNodeInfo act = getRootInActiveWindow();
        if (act == null || !pkg.contentEquals(String.valueOf(act.getPackageName()))) return null;
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        if (dm.heightPixels <= dm.widthPixels) return null;
        AccessibilityNodeInfo pl = findIn(ytRoots(pkg), n -> String.valueOf(n.getViewIdResourceName()).endsWith("/watch_player") && n.isVisibleToUser());
        if (pl == null) return null;
        Rect r = new Rect(); pl.getBoundsInScreen(r);
        boolean ok = r.width() >= dm.widthPixels * 0.95f && r.height() > dp(120) && r.bottom < dm.heightPixels * 0.5f;
        return ok ? r : null;
    }
    /** Tap Morphe's speed button (bottom-right of the player), read the real speed, repeat until it matches. */
    private void morpheTick(MediaController mc, float v) {
        String pkg = mc.getPackageName();
        ownActionAt = SystemClock.uptimeMillis();
        PlaybackState st = mc.getPlaybackState();
        float now = st == null ? -1f : st.getPlaybackSpeed();
        if (now > 0 && Math.abs(now - v) < 0.01f) {
            // No ytDone(): there is no sheet to close, and its Back check would match the video's time bar.
            Toast.makeText(this, "Velocidad " + speedLabels(v)[0] + " en YouTube", Toast.LENGTH_SHORT).show();
            // Luma brought YouTube to the front only to tap its button: go back to the home screen (playback goes on).
            if (!mbWasFront) h.postDelayed(() -> { ownActionAt = SystemClock.uptimeMillis(); performGlobalAction(GLOBAL_ACTION_HOME); }, 350);
            h.postDelayed(PanelService::islandChanged, 500);
            return;
        }
        boolean changed = mbLast > 0 && now > 0 && Math.abs(now - mbLast) > 0.01f;
        if (changed) {
            for (float f : mbSeen) if (Math.abs(f - now) < 0.01f) {
                ytLog.append("Morphe: la lista volvió a ").append(now).append('\n');
                Toast.makeText(this, "El botón de Morphe no tiene " + speedLabels(v)[0] + "; quedó en " + now + "×", Toast.LENGTH_LONG).show();
                saveDiag(ytLog.toString(), false);
                h.postDelayed(PanelService::islandChanged, 500);
                return;
            }
        }
        if (now > 0 && (mbSeen.isEmpty() || changed)) mbSeen.add(now);
        Rect r = morphePlayer(pkg);
        if (r == null || ++mbTaps > 14) {
            ytLog.append("Morphe: ").append(r == null ? "reproductor vertical no visible" : "demasiados toques").append(" (velocidad ").append(now).append(")\n");
            Toast.makeText(this, r == null ? "Abre el video en vertical para cambiar la velocidad" : "No pude cambiar la velocidad en YouTube", Toast.LENGTH_LONG).show();
            saveDiag(ytLog.toString(), false);
            return;
        }
        mbLast = now;
        float x = r.left + r.width() * 0.794f, y = r.top + r.height() * 0.868f;
        ytLog.append("Morphe ").append(mbTaps).append(": toco (").append((int) x).append(',').append((int) y).append(") a ").append(now).append("×\n");
        tapAt(x, y);
        h.postDelayed(() -> morpheTick(mc, v), 800);
    }
    /** Every on-screen window of that app (player + any bottom sheet/dialog), topmost first. */
    private List<AccessibilityNodeInfo> ytRoots(String pkg) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        try {
            List<android.view.accessibility.AccessibilityWindowInfo> ws = new ArrayList<>(getWindows());
            ws.sort((x, y) -> Integer.compare(y.getLayer(), x.getLayer()));
            for (android.view.accessibility.AccessibilityWindowInfo w : ws) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && r.getPackageName() != null && pkg.contentEquals(r.getPackageName())) out.add(r);
            }
        } catch (Exception ignored) {}
        return out;
    }
    private static String[] speedLabels(float v) {
        if (Math.abs(v - 1f) < 0.01f) return new String[]{"normal", "1x", "1.0x", "1,0x", "1×", "1.0×", "1,0×", "1.00x", "1,00x", "1.0", "1,0"};
        String a = v == (int) v ? String.valueOf((int) v) : String.valueOf(v);
        String b = String.format(Locale.US, "%.1f", v), c = String.format(Locale.US, "%.2f", v);
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String x : new String[]{a, b, c}) { out.add(x + "x"); out.add(x + "×"); out.add(x.replace('.', ',') + "x"); out.add(x.replace('.', ',') + "×"); }
        for (String x : new String[]{a, b, c}) { if (x.contains(".")) { out.add(x); out.add(x.replace('.', ',')); } }
        return out.toArray(new String[0]);
    }
    private static String label(AccessibilityNodeInfo n) {
        CharSequence t = n.getText(), d = n.getContentDescription();
        return ((t == null ? "" : t) + " " + (d == null ? "" : d)).trim().toLowerCase(Locale.ROOT);
    }
    private AccessibilityNodeInfo find(AccessibilityNodeInfo n, java.util.function.Predicate<AccessibilityNodeInfo> p, int depth) {
        if (n == null || depth > 40) return null;
        if (p.test(n)) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo r = find(n.getChild(i), p, depth + 1); if (r != null) return r; }
        return null;
    }
    private AccessibilityNodeInfo findIn(List<AccessibilityNodeInfo> roots, java.util.function.Predicate<AccessibilityNodeInfo> p) {
        for (AccessibilityNodeInfo r : roots) { AccessibilityNodeInfo x = find(r, p, 0); if (x != null) return x; }
        return null;
    }
    private boolean click(AccessibilityNodeInfo n) {
        for (AccessibilityNodeInfo x = n; x != null; x = x.getParent()) if (x.isClickable()) return x.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        // Not clickable in the tree: tap its centre instead.
        Rect r = new Rect(); n.getBoundsInScreen(r);
        tapAt(r.exactCenterX(), r.exactCenterY());
        return true;
    }
    private void tapAt(float x, float y) {
        Path path = new Path(); path.moveTo(x, y);
        try { dispatchGesture(new android.accessibilityservice.GestureDescription.Builder().addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 60)).build(), null, null); } catch (Exception ignored) {}
    }
    /** Taps the middle of the video (portrait player under the status bar, or full screen) to show its controls. */
    private void tapPlayer(List<AccessibilityNodeInfo> roots) {
        AccessibilityNodeInfo pl = findIn(roots, n -> { String id = String.valueOf(n.getViewIdResourceName()); return (id.endsWith("/player_view") || id.endsWith("/watch_player") || id.endsWith("/player_fragment_container") || id.endsWith("/youtube_controls_overlay")) && n.isVisibleToUser(); });
        if (pl != null) { Rect r = new Rect(); pl.getBoundsInScreen(r); if (r.height() > dp(80)) { tapAt(r.exactCenterX(), r.top + r.height() * 0.35f); return; } }
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        tapAt(dm.widthPixels / 2f, dm.widthPixels > dm.heightPixels ? dm.heightPixels * 0.35f : dm.heightPixels * 0.13f);
    }
    /** Small state machine: player controls → ⚙ → "Velocidad de reproducción" → the value (button or slider). ~9 s max. */
    private void ytTick(String pkg, float v) {
        List<AccessibilityNodeInfo> roots = ytRoots(pkg);
        if (++ytTries > 18) {
            Toast.makeText(this, "No pude cambiar la velocidad en YouTube. Guardé luma-diagnostico.txt en Descargas: mándamelo", Toast.LENGTH_LONG).show();
            StringBuilder b = new StringBuilder(ytLog).append("\n--- pantalla al rendirse ---\n");
            for (AccessibilityNodeInfo r : roots) { b.append("== ventana ==\n"); dump(r, 0, b); }
            saveDiag(b.toString(), false);
            return;
        }
        if (roots.isEmpty()) { ytLog.append(ytTries).append(": YouTube no visible\n"); h.postDelayed(() -> ytTick(pkg, v), 400); return; }
        String[] want = speedLabels(v);
        // 1) A speed sheet is open: tap the value…
        if (ytStep >= 2) {
            AccessibilityNodeInfo val = findIn(roots, n -> { if (!n.isVisibleToUser()) return false; String l = label(n).replace(" ", ""); for (String w : want) if (l.equals(w) || l.startsWith(w + ",") || l.equals(w + "(normal)") || l.equals(w + "(predeterminada)")) return true; return false; });
            if (val != null) {
                ytLog.append(ytTries).append(": toco valor ").append(label(val)).append('\n');
                click(val);
                ytDone(pkg, want[0]);
                return;
            }
            // …or move the slider of the newer sheet.
            // (Never the video's own time bar: the speed sheet must be showing an "1.25x"-style value.)
            java.util.regex.Pattern spd = java.util.regex.Pattern.compile("\\d[.,]\\d+\\s?[x×]");
            boolean sheet = findIn(roots, n -> n.isVisibleToUser() && spd.matcher(label(n)).find()) != null;
            AccessibilityNodeInfo sl = !sheet ? null : findIn(roots, n -> {
                if (n.getRangeInfo() == null || !n.isVisibleToUser()) return false;
                String id = String.valueOf(n.getViewIdResourceName()).toLowerCase(Locale.ROOT);
                return !id.contains("time_bar") && !id.contains("seek") && !id.contains("timebar") && n.getRangeInfo().getMax() <= 400.5f;
            });
            if (sl != null) {
                AccessibilityNodeInfo.RangeInfo ri = sl.getRangeInfo();
                float target = ri.getMax() <= 4.01f ? v : ri.getMax() <= 400.5f && ri.getMax() > 50 ? v * 100f : (v - 0.25f) / 0.05f;
                target = Math.max(ri.getMin(), Math.min(ri.getMax(), target));
                Bundle args = new Bundle(); args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, target);
                boolean ok = sl.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), args);
                ytLog.append(ytTries).append(": deslizador ").append(ri.getMin()).append("–").append(ri.getMax()).append(" → ").append(target).append(ok ? " ok" : " falló").append('\n');
                if (ok) { ytDone(pkg, want[0]); return; }
            }
        }
        // 2) The settings list is open: "Velocidad de reproducción".
        AccessibilityNodeInfo speedItem = findIn(roots, n -> { String l = label(n); return n.isVisibleToUser() && (l.startsWith("velocidad") || l.contains("velocidad de reproducción") || l.contains("playback speed") || l.equals("speed") || l.startsWith("speed ")); });
        if (speedItem != null && ytStep < 2) {
            ytLog.append(ytTries).append(": toco ").append(label(speedItem)).append('\n');
            click(speedItem); ytStep = 2; h.postDelayed(() -> ytTick(pkg, v), 800); return;
        }
        // 3) Player controls are showing: the gear.
        if (ytStep < 2) {
            AccessibilityNodeInfo gear = findIn(roots, n -> {
                if (!n.isVisibleToUser()) return false;
                String id = String.valueOf(n.getViewIdResourceName()), l = label(n);
                return id.endsWith("/player_overflow_button") || id.endsWith("/player_settings_button") || id.endsWith("/settings_button")
                    || l.equals("configuración") || l.equals("settings") || l.startsWith("configuración del video") || l.startsWith("video settings")
                    || l.equals("más opciones") || l.equals("more options") || l.equals("ajustes");
            });
            if (gear != null && ytStep == 0) {
                ytLog.append(ytTries).append(": toco engrane ").append(gear.getViewIdResourceName()).append(' ').append(label(gear)).append('\n');
                click(gear); ytStep = 1; h.postDelayed(() -> ytTick(pkg, v), 800); return;
            }
            // The menu didn't show "speed" after the gear: maybe that wasn't the right button; try again from scratch.
            if (ytStep == 1 && ytTries % 4 == 0) { performGlobalAction(GLOBAL_ACTION_BACK); ytStep = 0; }
            // Reveal the controls — not on every tick, or we'd hide them again.
            if (ytStep == 0 && ytTries % 3 == 1) { ytLog.append(ytTries).append(": toco el video\n"); tapPlayer(roots); }
        }
        h.postDelayed(() -> ytTick(pkg, v), 500);
    }
    private void ytDone(String pkg, String what) {
        // Close the sheet only if it is still open (a stray Back would leave the video).
        h.postDelayed(() -> {
            AccessibilityNodeInfo still = findIn(ytRoots(pkg), n -> n.isVisibleToUser() && (n.getRangeInfo() != null || label(n).contains("velocidad de reproducción") || label(n).contains("playback speed")));
            if (still != null) performGlobalAction(GLOBAL_ACTION_BACK);
        }, 700);
        Toast.makeText(this, "Velocidad " + what + " en YouTube", Toast.LENGTH_SHORT).show();
        h.postDelayed(PanelService::islandChanged, 900);
    }

    /** Diagnostic: in 5 s, saves the visible screen structure (texts/labels only) to Downloads so it can be shared. */
    void dumpScreenSoon() {
        Toast.makeText(this, "Abre YouTube con el menú de velocidad en 5 segundos…", Toast.LENGTH_LONG).show();
        h.postDelayed(() -> {
            StringBuilder b = new StringBuilder("Luma · diagnóstico de pantalla\n");
            try { for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) { b.append("== ventana ").append(w.getTitle()).append(" ==\n"); dump(w.getRoot(), 0, b); } }
            catch (Exception e) { dump(getRootInActiveWindow(), 0, b); }
            saveDiag(b.toString(), true);
        }, 5000);
    }
    private void saveDiag(String text, boolean say) {
        try {
            ContentValues cv = new ContentValues();
            cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "luma-diagnostico.txt");
            cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            android.net.Uri u = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            try (java.io.OutputStream o = getContentResolver().openOutputStream(u)) { o.write(text.getBytes("UTF-8")); }
            if (say) Toast.makeText(this, "Guardado en Descargas: luma-diagnostico.txt", Toast.LENGTH_LONG).show();
        } catch (Exception e) { Toast.makeText(this, "No se pudo guardar: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
    }
    private void dump(AccessibilityNodeInfo n, int d, StringBuilder b) {
        if (n == null || d > 40 || b.length() > 200_000) return;
        for (int i = 0; i < d; i++) b.append("  ");
        b.append(n.getClassName()).append(" id=").append(n.getViewIdResourceName())
         .append(" text=").append(n.getText()).append(" desc=").append(n.getContentDescription())
         .append(n.isClickable() ? " [click]" : "").append(n.isVisibleToUser() ? "" : " [oculto]").append('\n');
        for (int i = 0; i < n.getChildCount(); i++) dump(n.getChild(i), d + 1, b);
    }

    private Bitmap artOf(MediaMetadata md) {
        Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        return art != null ? art : md.getBitmap(MediaMetadata.METADATA_KEY_ART);
    }
    /** One glass card in the stack; animates in the first time its event appears. Hold = open Luma Panel. */
    private LinearLayout popCard(String id) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(glassCard()); c.setPadding(dp(14), dp(12), dp(12), dp(12));
        c.setElevation(dp(4));
        c.setOnLongClickListener(v -> { show(false); return true; });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); if (islandStack.getChildCount() > 0) lp.topMargin = dp(8);
        islandStack.addView(c, lp);
        if (!islandShown.contains(id)) { c.setAlpha(0f); c.setTranslationY(-dp(12)); c.animate().alpha(1f).translationY(0).setDuration(240).start(); }
        return c;
    }

    /** Called when notifications, media or toggles change. */
    static void changed() {
        PanelService s = instance;
        if (s == null || s.replyKey != null || s.preview != null) return;
        s.h.removeCallbacks(s.rebuild);
        // While you're touching/scrolling the panel, wait: updating under your finger feels jumpy.
        long idle = SystemClock.uptimeMillis() - s.lastTouchAt;
        s.h.postDelayed(s.rebuild, s.fingerDown ? 700 : Math.max(150, 900 - idle));
    }

    // ---------- top-edge trigger (follows the finger) ----------
    private void addEdge() {
        edge = new View(this);
        SharedPreferences p = prefs();
        if (!p.getBoolean("edgeV2", false)) p.edit().putInt("edgeZone", 0).putBoolean("edgeLeftHalf", false).putBoolean("replaceShade", true).putBoolean("edgeV2", true).apply();
        int zone = p.getInt("edgeZone", 0); // 0 all, 1 left half, 2 right half
        int sbH = 0; int rid = getResources().getIdentifier("status_bar_height", "dimen", "android"); if (rid > 0) sbH = getResources().getDimensionPixelSize(rid);
        int w = zone == 0 ? ViewGroup.LayoutParams.MATCH_PARENT : getResources().getDisplayMetrics().widthPixels / 2;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, Math.max(sbH + dp(6), dp(p.getInt("edgeHeight", 26))),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | (zone == 2 ? Gravity.END : Gravity.START);
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        edge.setOnTouchListener((v, ev) -> {
            float dy = ev.getRawY() - downY;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: downY = ev.getRawY(); downT = SystemClock.uptimeMillis(); dragging = false; break;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging && panel == null && dy > dp(8)) {
                        dragging = true;
                        if (prefs().getBoolean("openHaptic", true)) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                        show(true);
                    }
                    if (dragging) dragTo(dy);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        dragging = false;
                        boolean flick = dy > dp(36) && SystemClock.uptimeMillis() - downT < 260;
                        if (dy > dp(90) || flick) settle(); else hide();
                    } else if (dy > dp(12) && panel == null) show(false);
                    break;
            }
            return true;
        });
        wm.addView(edge, lp);
    }
    private void dragTo(float dy) {
        if (panel == null || col == null) return;
        float p = Math.max(0f, Math.min(1f, dy / dp(200)));
        panel.setAlpha(p);
        col.setTranslationY(-(1f - p) * dp(160));
        col.setScaleX(0.96f + 0.04f * p); col.setScaleY(0.96f + 0.04f * p);
    }
    private void settle() {
        if (panel == null) return;
        panel.animate().alpha(1f).setDuration(200).setInterpolator(EMPH_IN).start();
        col.animate().translationY(0).scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(EMPH_IN).start();
    }

    /** Re-creates the top strip after the opening-zone settings change. */
    void refreshEdge() {
        if (edge != null) { try { wm.removeView(edge); } catch (Exception ignored) {} edge = null; }
        addEdge();
    }

    /** Opened from the Quick Settings tile: close the system shade first. */
    void openFromTile() {
        ownActionAt = SystemClock.uptimeMillis();
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        h.postDelayed(() -> show(false), 320);
    }

    // ---------- panel window ----------
    void show() { show(false); }
    // Material 3 motion: "emphasized" curves — quick start, long soft landing (enter); fast, decisive exit.
    static final android.view.animation.Interpolator EMPH_IN = new android.view.animation.PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    static final android.view.animation.Interpolator EMPH_OUT = new android.view.animation.PathInterpolator(0.3f, 0f, 0.8f, 0.15f);
    /** Blocks of the panel slide in one after another (cascade), like One UI / iOS Control Center. */
    private void entrance() {
        if (col == null) return;
        for (int i = 0; i < col.getChildCount(); i++) {
            View c = col.getChildAt(i);
            c.setAlpha(0f); c.setTranslationY(-dp(22)); c.setScaleX(0.97f); c.setScaleY(0.97f);
            c.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f).setStartDelay(Math.min(i, 8) * 35L).setDuration(380).setInterpolator(EMPH_IN).start();
        }
    }
    /** Press = sink, release = small bounce. Doesn't consume the touch, so clicks still work. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void pressable(View v, float to) {
        v.setOnTouchListener((x, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x.animate().scaleX(to).scaleY(to).setDuration(90).setInterpolator(EMPH_IN).start(); break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: x.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator(2.6f)).start(); break;
            }
            return false;
        });
    }
    void show(boolean drag) {
        if (panel != null) { build(); return; }
        removeIsland();
        openedWall = System.currentTimeMillis(); interacted = false; runningOpen = false; tilesOpen = false; tilePage = 0; revealed.clear(); filterPkg = null;
        loadWeather();
        if (NotifListener.instance != null) NotifListener.autoClean(NotifListener.instance); // 3-hour clean-up also when you look
        panel = new FrameLayout(this) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (e.getAction() == KeyEvent.ACTION_UP) { if (preview != null) closePreview(); else hide(); }
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
            @Override public boolean dispatchTouchEvent(MotionEvent e) {
                int am = e.getActionMasked();
                if (am == MotionEvent.ACTION_DOWN) fingerDown = true;
                if (am == MotionEvent.ACTION_UP || am == MotionEvent.ACTION_CANCEL) { fingerDown = false; lastTouchAt = SystemClock.uptimeMillis(); }
                if (preview != null || replyKey != null) return super.dispatchTouchEvent(e);
                // Swipe down / up over the quick buttons: show / fold the extra rows.
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    tileGesture = false;
                    if (tilesWrap != null && tilesMore) {
                        Rect r = new Rect();
                        if (tilesWrap.getGlobalVisibleRect(r) && r.contains((int) e.getRawX(), (int) e.getRawY())) { tileGesture = true; tileY = e.getRawY(); }
                    }
                }
                if (tileGesture && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float d = e.getRawY() - tileY;
                    if ((d > dp(36) && !tilesOpen) || (d < -dp(36) && tilesOpen)) {
                        tileGesture = false; interacted = true;
                        MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
                        tilesOpen = !tilesOpen;
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        build();
                        return true;
                    }
                    return super.dispatchTouchEvent(e);
                }
                if (tileGesture) { if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) tileGesture = false; return super.dispatchTouchEvent(e); }
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        interacted = true; closeY = e.getRawY(); closing = false; childGesture = false;
                        // Only a swipe that *starts* with the list already at the end may close the panel.
                        closeAllowed = scroll == null || !scroll.canScrollVertically(1);
                        break;
                    case MotionEvent.ACTION_MOVE: {
                        float dy = e.getRawY() - closeY;
                        // Swipe up to close, once the list can't scroll further down (or is short).
                        if (!closing && closeAllowed && !childGesture && dy < -dp(60) && scroll != null && !scroll.canScrollVertically(1)) {
                            closing = true;
                            MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
                        }
                        if (closing && col != null) {
                            float t = Math.min(0, dy + dp(60));
                            col.setTranslationY(t);
                            setAlpha(Math.max(0.2f, 1f + t / dp(420)));
                            return true;
                        }
                        break;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (closing) {
                            closing = false;
                            if (e.getRawY() - closeY < -dp(170)) hide();
                            else { animate().alpha(1f).setDuration(150).start(); if (col != null) col.animate().translationY(0).setDuration(180).start(); }
                            return true;
                        }
                        break;
                }
                return super.dispatchTouchEvent(e);
            }
        };
        int bg = prefs().getInt("panelBg", 0);
        light = isLight();
        panel.setBackgroundColor(light ? (bg == 0 ? 0xd9eef2f6 : 0xfaeef2f6) : bg == 2 ? 0xff000000 : bg == 1 ? 0xf20d131a : 0xcc0b1118);
        panel.setOnClickListener(v -> hide());
        scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(8), dp(14), dp(24));
        col.setClickable(true);
        scroll.addView(col);
        panel.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        int winH = ViewGroup.LayoutParams.MATCH_PARENT;
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowMetrics wmx = wm.getCurrentWindowMetrics();
            // Cover the status bar too (no empty strip on top); the content starts just below it.
            int sb = wmx.getWindowInsets().getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars()).top;
            android.graphics.Insets nav = wmx.getWindowInsets().getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars());
            col.setPadding(dp(14), sb + dp(6), dp(14), nav.bottom + dp(4));
            // Full height (behind the navigation bar too); the content just keeps clear of it.
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, winH,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT);
        lp.dimAmount = bg == 0 ? 0.25f : 0.1f;
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
        lp.gravity = Gravity.TOP; lp.y = 0;
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (Build.VERSION.SDK_INT >= 31 && bg == 0 && prefs().getBoolean("blur", true)) { lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND; lp.setBlurBehindRadius(dp(28)); }
        build();
        panel.setAlpha(0f);
        col.setTranslationY(-dp(drag ? 160 : 48));
        col.setPivotY(0); col.setScaleX(0.96f); col.setScaleY(0.96f);
        wm.addView(panel, lp);
        entrance();
        if (!drag) {
            panel.animate().alpha(1f).setDuration(220).setInterpolator(EMPH_IN).start();
            col.animate().translationY(0).scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(EMPH_IN).start();
        }
        shownAt = SystemClock.uptimeMillis();
        h.postDelayed(seekTick, 1000);
    }

    /** Reads Luma Clima's shared weather (same signing key) off the main thread. */
    private void loadWeather() {
        if (!prefs().getBoolean("showWeather", true)) { weatherLine = null; return; }
        new Thread(() -> {
            String line = null;
            try (android.database.Cursor c = getContentResolver().query(android.net.Uri.parse("content://com.lumacontrol.clima.weather/now"), null, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    StringBuilder b = new StringBuilder(c.getString(c.getColumnIndexOrThrow("icon"))).append(' ')
                        .append(c.getLong(c.getColumnIndexOrThrow("temp"))).append("° ").append(c.getString(c.getColumnIndexOrThrow("text")));
                    String now = c.getString(c.getColumnIndexOrThrow("nowcast")), tip = c.getString(c.getColumnIndexOrThrow("tip"));
                    String extra = now != null && !now.startsWith("Sin lluvia") ? now : tip;
                    if (extra != null) b.append("  ·  ").append(extra);
                    line = b.toString();
                }
            } catch (Exception ignored) {}
            String l = line;
            h.post(() -> { boolean diff = !Objects.equals(l, weatherLine); weatherLine = l; if (diff) changed(); });
        }).start();
    }

    void hide() {
        editTiles = false; editSel = null;
        if (panel == null) return;
        FrameLayout p = panel;
        col.setPivotY(0);
        col.animate().translationY(-dp(90)).scaleX(0.95f).scaleY(0.95f).setDuration(200).setInterpolator(EMPH_OUT).start();
        p.animate().alpha(0f).setDuration(200).setInterpolator(EMPH_OUT).withEndAction(this::removePanel).start();
    }
    private void removePanel() {
        commitPending();
        if (panel != null) {
            // Everything visible now counts as seen: it moves to "Anteriores" next time.
            if (interacted || System.currentTimeMillis() - openedWall >= 1500) prefs().edit().putLong("lastCheck", System.currentTimeMillis()).apply();
            try { wm.removeView(panel); } catch (Exception ignored) {}
        }
        h.removeCallbacks(seekTick);
        h.postDelayed(this::refreshIsland, 300);
        seenCards.clear(); fingerDown = false;
        panel = null; col = null; scroll = null; replyKey = null; preview = null; seek = null; seekMc = null; snack = null;
    }

    // ---------- helpers ----------
    // ---------- light / dark theme ----------
    private boolean light;
    private boolean isLight() {
        int th = prefs().getInt("panelTheme", 0); // 0 dark, 1 light, 2 follow the system
        if (th == 2) return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES;
        return th == 1;
    }
    /** Text/icon colour for the current theme: in light mode whites become dark greys. */
    private int T(int c) {
        if (!light) return c;
        if (c == FG || c == 0xffffffff || c == 0xfff1f5f6) return 0xff16202a;
        if (c == MUTED || c == 0xffb8c7d3 || c == 0xff9fb0bd) return 0xff5b6976;
        if (c == 0xffc9d5de || c == 0xffd5dee5 || c == 0xffdde6ec || c == 0xb3ffffff) return 0xff34414c;
        if ((c & 0xffffff) == 0xffffff && (c >>> 24) < 0xff) return ((int) ((c >>> 24) * 0.6f) << 24) | 0x16202a;
        return c;
    }
    /** Background colour for the current theme: in light mode white veils become soft grey ones. */
    private int B(int c) {
        if (!light) return c;
        int a = c >>> 24;
        if ((c & 0xffffff) == 0xffffff && a < 0xff) return (Math.min(255, (int) (a * 0.45f)) << 24) | 0x16202a;
        return c;
    }
    private TextView text(CharSequence s, float size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(T(color));
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
    private GradientDrawable glass(int radius) {
        if (light) {
            GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xfaffffff, 0xf0ffffff});
            d.setCornerRadius(dp(radius)); d.setStroke(dp(1), 0x14000000); return d;
        }
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x2bffffff, 0x14ffffff});
        d.setCornerRadius(dp(radius)); d.setStroke(dp(1), B(0x33ffffff)); return d;
    }
    private GradientDrawable solid(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(B(color)); d.setCornerRadius(dp(radius)); return d;
    }
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setBackground(glass(24));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10); col.addView(c, lp);
        return c;
    }
    private void open(Intent i) {
        try { startActivity(settingsFlags(i)); } catch (Exception ignored) {}
        hide();
    }
    /** System settings screens start in a fresh task: one Back goes home instead of through old Settings pages. */
    private static Intent settingsFlags(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        String a = i.getAction();
        boolean sys = (a != null && a.startsWith("android.settings.")) || (i.getComponent() != null && "com.android.settings".equals(i.getComponent().getPackageName()));
        if (sys) i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return i;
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
    private ImageView icon(int res, int color, int size) {
        ImageView iv = new ImageView(this); iv.setImageResource(res); iv.setColorFilter(T(color)); iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return iv;
    }
    private void round(View v, int radius) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View x, Outline o) {
            if (radius < 0) o.setOval(0, 0, x.getWidth(), x.getHeight()); else o.setRoundRect(0, 0, x.getWidth(), x.getHeight(), dp(radius)); } });
    }
    // Caches: labels and icons are looked up once per app/notification, so rebuilds stay fast.
    private final HashMap<String, String> names = new HashMap<>();
    private final HashMap<String, Drawable.ConstantState> icons = new HashMap<>();
    private String appName(String pkg) {
        String n = names.get(pkg);
        if (n != null) return n;
        try { PackageManager pm = getPackageManager(); n = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); }
        catch (PackageManager.NameNotFoundException e) { n = pkg; }
        names.put(pkg, n);
        return n;
    }
    private Drawable appIcon(String pkg) {
        Drawable.ConstantState cs = icons.get("app:" + pkg);
        if (cs != null) return cs.newDrawable(getResources());
        try { Drawable d = getPackageManager().getApplicationIcon(pkg); if (d.getConstantState() != null) icons.put("app:" + pkg, d.getConstantState()); return d; }
        catch (Exception e) { return null; }
    }
    /** Notification icon, cached per notification update; always a fresh mutable copy. */
    private Drawable cachedIcon(String key, Icon ic) {
        if (ic == null) return null;
        Drawable.ConstantState cs = icons.get(key);
        if (cs != null) return cs.newDrawable(getResources()).mutate();
        Drawable d = ic.loadDrawable(this);
        if (d == null) return null;
        if (d.getConstantState() != null) { if (icons.size() > 300) icons.clear(); icons.put(key, d.getConstantState()); return d.getConstantState().newDrawable(getResources()).mutate(); }
        return d;
    }
    /** Short relative time like Chronotif: ahora, 5m, 2h, 3d. */
    private static String ago(long t) {
        long m = Math.max(0, (System.currentTimeMillis() - t) / 60000);
        if (m < 1) return "ahora";
        if (m < 60) return m + "m";
        if (m < 60 * 24) return (m / 60) + "h";
        return (m / 1440) + "d";
    }
    private static final int[] APP_COLORS = {0xff2e9e6a, 0xffe8833a, 0xff4a7bd8, 0xff8e5ad6, 0xffd5507a, 0xff2aa3b8, 0xffc9a227, 0xff5c8f3a};
    /** The app's notification colour, or a stable pleasant colour per app. */
    private static int appColor(Notification n, String pkg) {
        int c = n == null ? 0 : n.color;
        if (c != 0 && c != Notification.COLOR_DEFAULT) {
            c |= 0xff000000;
            float l = Color.luminance(c);
            if (l > 0.06f && l < 0.75f) return c;
        }
        return APP_COLORS[Math.abs(pkg.hashCode()) % APP_COLORS.length];
    }

    // ---------- content ----------
    private void build() {
        if (col == null) return;
        SharedPreferences p = prefs();
        acc = accent(this);
        onAcc = Color.luminance(acc) > 0.45f ? 0xff0e1a14 : 0xffffffff;
        int bg = p.getInt("panelBg", 0);
        light = isLight();
        cardBg = light ? 0xffffffff : bg == 2 ? 0xff151a1f : bg == 1 ? 0x1affffff : 0x24ffffff;
        int y = scroll == null ? 0 : scroll.getScrollY();
        // Anchor: the first notification card you can see, and how far it is from the top of the screen.
        String anchor = null; int anchorOff = 0;
        if (scroll != null && y > 0) {
            View a = firstVisibleCard(col, y);
            if (a != null) { anchor = (String) a.getTag(); anchorOff = topIn(a) - y; }
        }
        boolean first = seenCards.isEmpty();
        col.removeAllViews();
        if (p.getBoolean("showHeader", true)) header();
        toggles();
        if (p.getBoolean("showBrightness", true)) brightness();
        notifications();

        String an = anchor; int ao = anchorOff;
        if (scroll != null) scroll.post(() -> {
            if (scroll == null || col == null) return;
            View a = an == null ? null : findTag(col, an);
            scroll.scrollTo(0, a != null ? Math.max(0, topIn(a) - ao) : y);
        });
        // New notifications slide in softly instead of popping.
        List<View> cards = new ArrayList<>(); collectCards(col, cards);
        for (View c : cards) {
            String k = (String) c.getTag();
            if (seenCards.add(k) && !first) {
                c.setAlpha(0f); c.setTranslationY(-dp(14)); c.setScaleX(0.97f); c.setScaleY(0.97f);
                c.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f).setDuration(360).setInterpolator(EMPH_IN).start();
            }
        }
    }
    private void collectCards(View v, List<View> out) {
        if (v.getTag() instanceof String && ((String) v.getTag()).startsWith("n:")) { out.add(v); return; }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collectCards(((ViewGroup) v).getChildAt(i), out);
    }
    private View firstVisibleCard(View root, int y) {
        List<View> cards = new ArrayList<>(); collectCards(root, cards);
        for (View c : cards) if (topIn(c) + c.getHeight() > y) return c;
        return null;
    }
    private View findTag(View root, String tag) {
        List<View> cards = new ArrayList<>(); collectCards(root, cards);
        for (View c : cards) if (tag.equals(c.getTag())) return c;
        return null;
    }
    /** Top of a view inside the panel column. */
    private int topIn(View v) {
        int t = 0;
        for (View x = v; x != null && x != col; x = (View) x.getParent()) { t += x.getTop(); if (!(x.getParent() instanceof View)) break; }
        return t;
    }

    private void header() {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(8), 0, dp(4), dp(6));
        boolean h24 = android.text.format.DateFormat.is24HourFormat(this);
        Date now = new Date();
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL);
        // Big time with "LUN 7 DIC" beside it — one line (battery and headphones already show in the status bar / BT tile).
        LinearLayout tl = new LinearLayout(this); tl.setGravity(Gravity.BOTTOM);
        tl.addView(text(new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(now), 32, FG, false));
        String d = new SimpleDateFormat("EEE d MMM", new Locale("es")).format(now).replace(".", "").toUpperCase(new Locale("es"));
        TextView dv = text(d, 14, MUTED, true); dv.setPadding(dp(10), 0, 0, dp(7)); dv.setLetterSpacing(0.06f);
        tl.addView(dv);
        t.addView(tl);
        if (weatherLine != null) {
            TextView w = text(weatherLine, 14, FG, false); w.setSingleLine(true); w.setEllipsize(TextUtils.TruncateAt.END); w.setPadding(0, dp(3), 0, 0);
            w.setOnClickListener(v -> { Intent li = getPackageManager().getLaunchIntentForPackage("com.lumacontrol.clima"); if (li != null) open(li); });
            t.addView(w);
        }
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout gear = new FrameLayout(this);
        gear.addView(icon(R.drawable.qs_settings, FG, 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        gear.setBackground(solid(0x1affffff, 20));
        // Gear = edit the toggles (hold = panel settings); pencil = new note.
        if (editTiles) gear.setBackground(solid(acc, 20));
        gear.setOnClickListener(v -> { editTiles = !editTiles; editSel = null; build(); });
        gear.setOnLongClickListener(v -> { open(new Intent(this, PanelSettingsActivity.class)); return true; });
        FrameLayout pen = new FrameLayout(this);
        pen.addView(icon(R.drawable.qs_edit, FG, 20), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        pen.setBackground(solid(0x1affffff, 20));
        pen.setOnClickListener(v -> { replyKey = NOTE_KEY; build(); });
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(40), dp(40)); pl.rightMargin = dp(8);
        r.addView(pen, pl);
        r.addView(gear, new LinearLayout.LayoutParams(dp(40), dp(40)));
        col.addView(r);
    }

    // ---------- quick toggles ----------
    private boolean editTiles; private String editSel;
    private void saveTiles(List<String> ids) { prefs().edit().putString("tiles", TextUtils.join(",", ids)).apply(); build(); }
    /** One UI-style editing: hold and drag (or tap one, then another) to reorder; − removes; «Añadir» adds. */
    private void editTilesUI(List<String> ids, int cols) {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(8), dp(10), dp(8), dp(10)); box.setBackground(glass(20));
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(dp(6), 0, 0, dp(6));
        top.addView(text(editSel == null ? "Mantén y arrastra, o toca uno y luego su nuevo sitio" : "Toca dónde ponerlo", 13, MUTED, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView done = pill("Listo", onAcc); done.setBackground(solid(acc, 16));
        done.setOnClickListener(v -> { editTiles = false; editSel = null; build(); });
        TextView set = pill("Ajustes", FG);
        set.setOnClickListener(v -> { editTiles = false; open(new Intent(this, PanelSettingsActivity.class)); });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2); sl.rightMargin = dp(6);
        top.addView(set, sl);
        top.addView(done);
        box.addView(top);
        LinearLayout row = null;
        for (int i = 0; i < ids.size(); i++) {
            if (i % cols == 0) { row = new LinearLayout(this); box.addView(row); }
            String id = ids.get(i);
            row.addView(editCell(id, true, ids), new LinearLayout.LayoutParams(0, -2, 1));
        }
        if (row != null) for (int k = ids.size() % cols; k > 0 && k < cols; k++) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        List<String> rest = new ArrayList<>();
        for (String id : TILE_IDS) if (!ids.contains(id)) rest.add(id);
        if (!rest.isEmpty()) {
            TextView add = text("Añadir", 13, MUTED, false); add.setPadding(dp(6), dp(12), 0, dp(4)); box.addView(add);
            row = null;
            for (int i = 0; i < rest.size(); i++) {
                if (i % cols == 0) { row = new LinearLayout(this); box.addView(row); }
                row.addView(editCell(rest.get(i), false, ids), new LinearLayout.LayoutParams(0, -2, 1));
            }
            for (int k = rest.size() % cols; k > 0 && k < cols; k++) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(6);
        col.addView(box, lp); tilesWrap = box;
    }
    private View editCell(String id, boolean inUse, List<String> ids) {
        int idx = indexOf(id);
        LinearLayout cell = new LinearLayout(this); cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(0, dp(4), 0, dp(4));
        FrameLayout f = new FrameLayout(this);
        FrameLayout circle = new FrameLayout(this);
        GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL);
        boolean sel = id.equals(editSel);
        if (sel) d.setColor(acc); else { d.setColor(B(0x26ffffff)); d.setStroke(dp(1), inUse ? 0x55ffffff : 0x22ffffff); }
        circle.setBackground(d);
        circle.addView(icon(TILE_ICONS[idx], sel ? onAcc : inUse ? FG : MUTED, 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        f.addView(circle, new FrameLayout.LayoutParams(dp(50), dp(50), Gravity.CENTER));
        TextView badge = text(inUse ? "−" : "+", 15, inUse ? 0xff111111 : onAcc, true); badge.setGravity(Gravity.CENTER);
        GradientDrawable bd = new GradientDrawable(); bd.setShape(GradientDrawable.OVAL); bd.setColor(inUse ? 0xffffb4ab : acc); badge.setBackground(bd);
        f.addView(badge, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP | Gravity.END));
        badge.setOnClickListener(v -> {
            List<String> n = new ArrayList<>(ids);
            if (inUse) { if (n.size() > 1) n.remove(id); } else n.add(id);
            editSel = null; saveTiles(n);
        });
        cell.addView(f, new LinearLayout.LayoutParams(dp(60), dp(56)));
        TextView t = text(TILE_NAMES[idx], 10.5f, inUse ? FG : MUTED, false); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); t.setGravity(Gravity.CENTER);
        cell.addView(t, new LinearLayout.LayoutParams(-1, -2));
        if (!inUse) { cell.setOnClickListener(v -> { List<String> n = new ArrayList<>(ids); n.add(id); editSel = null; saveTiles(n); }); return cell; }
        // Tap: pick it up / drop the picked one here.
        cell.setOnClickListener(v -> {
            if (editSel == null) { editSel = id; build(); return; }
            if (!editSel.equals(id)) { List<String> n = new ArrayList<>(ids); n.remove(editSel); n.add(n.indexOf(id) + (ids.indexOf(editSel) < ids.indexOf(id) ? 1 : 0), editSel); editSel = null; saveTiles(n); }
            else { editSel = null; build(); }
        });
        // Hold and drag.
        cell.setOnLongClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); v.startDragAndDrop(null, new View.DragShadowBuilder(circle), id, 0); v.setAlpha(0.35f); return true; });
        cell.setOnDragListener((v, ev) -> {
            switch (ev.getAction()) {
                case DragEvent.ACTION_DRAG_ENTERED: v.setScaleX(1.12f); v.setScaleY(1.12f); break;
                case DragEvent.ACTION_DRAG_EXITED: v.setScaleX(1f); v.setScaleY(1f); break;
                case DragEvent.ACTION_DROP: {
                    String from = (String) ev.getLocalState();
                    if (from != null && !from.equals(id)) {
                        List<String> n = new ArrayList<>(ids); n.remove(from);
                        n.add(n.indexOf(id) + (ids.indexOf(from) < ids.indexOf(id) ? 1 : 0), from);
                        h.post(() -> saveTiles(n));
                    }
                    break;
                }
                case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1f); v.setScaleX(1f); v.setScaleY(1f); break;
            }
            return true;
        });
        return cell;
    }
    private void toggles() {
        SharedPreferences p = prefs();
        List<String> ids = new ArrayList<>();
        for (String s : p.getString("tiles", DEFAULT_TILES).split(",")) if (indexOf(s) >= 0) ids.add(s);
        if (editTiles) { editTilesUI(ids, Math.max(3, Math.min(6, p.getInt("tileCols", 5)))); return; }
        if (ids.isEmpty()) return;
        int cols = Math.max(3, Math.min(6, p.getInt("tileCols", 5)));
        int rows = Math.max(1, Math.min(4, p.getInt("tileRows", 2)));
        // Pages of rows×cols buttons, swiped sideways (Samsung style), with dots under them.
        int per = rows * cols, pages = (ids.size() + per - 1) / per;
        tilesMore = false;
        int pageW = getResources().getDisplayMetrics().widthPixels - dp(28);
        LinearLayout strip = new LinearLayout(this);
        for (int pg = 0; pg < pages; pg++) {
            LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL);
            int from = pg * per, to = Math.min(ids.size(), from + per);
            for (int r = 0; r < rows; r++) {
                int a = from + r * cols;
                if (a >= to && r > 0) { // keep every page the same height
                    View filler = new View(this); page.addView(filler, new LinearLayout.LayoutParams(-1, 0, 1)); continue;
                }
                LinearLayout row = new LinearLayout(this); row.setPadding(0, dp(r == 0 ? 6 : 2), 0, 0);
                for (int k = 0; k < cols; k++) {
                    if (a + k < to) addTile(row, ids.get(a + k), cols);
                    else row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
                }
                page.addView(row);
            }
            strip.addView(page, new LinearLayout.LayoutParams(pageW, -1));
        }
        if (pages <= 1) { col.addView(strip); tilesWrap = strip; return; }
        LinearLayout dots = new LinearLayout(this); dots.setGravity(Gravity.CENTER); dots.setPadding(0, dp(2), 0, dp(2));
        Runnable paint = () -> {
            for (int d = 0; d < dots.getChildCount(); d++) {
                View dot = dots.getChildAt(d);
                dot.setBackground(solid(d == tilePage ? acc : 0x55ffffff, 3));
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) dot.getLayoutParams(); lp.width = dp(d == tilePage ? 16 : 6); dot.setLayoutParams(lp);
            }
        };
        for (int d = 0; d < pages; d++) { View dot = new View(this); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(6), dp(6)); lp.leftMargin = lp.rightMargin = dp(3); dots.addView(dot, lp); }
        tilePage = Math.min(tilePage, pages - 1);
        HorizontalScrollView hs = new HorizontalScrollView(this) {
            float startX;
            @Override public boolean onTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) startX = getScrollX();
                boolean r = super.onTouchEvent(e);
                if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    // Snap to a page; a short swipe is enough to move one page.
                    int moved = Math.round(getScrollX() - startX);
                    int target = tilePage;
                    if (moved > pageW / 6) target = tilePage + 1; else if (moved < -pageW / 6) target = tilePage - 1;
                    tilePage = Math.max(0, Math.min(pages - 1, target));
                    smoothScrollTo(tilePage * pageW, 0);
                    paint.run();
                    return true;
                }
                return r;
            }
            @Override public void fling(int v) { /* snapping handles it */ }
        };
        hs.setHorizontalScrollBarEnabled(false); hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.addView(strip);
        col.addView(hs);
        paint.run();
        int startPage = tilePage;
        hs.post(() -> hs.scrollTo(startPage * pageW, 0));
        tilesWrap = hs;
    }
    /** Chosen accent, or the wallpaper's (Material You) on Android 12+ when "Auto" is on. */
    static int accent(Context c) {
        SharedPreferences p = c.getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
        if (p.getBoolean("accentAuto", false) && Build.VERSION.SDK_INT >= 31) return c.getColor(android.R.color.system_accent1_200);
        return p.getInt("accent", ACCENTS[0]);
    }
    static int indexOf(String id) { for (int i = 0; i < TILE_IDS.length; i++) if (TILE_IDS[i].equals(id)) return i; return -1; }

    private void addTile(LinearLayout row, String id, int cols) {
        int i = indexOf(id);
        String label = TILE_NAMES[i]; int res = TILE_ICONS[i];
        boolean on = false; Runnable act; Intent settings = null;
        NotifListener nl = NotifListener.instance;
        switch (id) {
            case "wifi": {
                WifiManager wifi = getApplicationContext().getSystemService(WifiManager.class);
                on = wifi != null && wifi.isWifiEnabled();
                boolean wOn = on;
                act = () -> {
                    if (Build.VERSION.SDK_INT < 29) { try { wifi.setWifiEnabled(!wOn); h.postDelayed(this::build, 500); return; } catch (Exception ignored) {} }
                    viaShell("svc wifi " + (wOn ? "disable" : "enable"), () -> autoToggle(Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.Panel.ACTION_WIFI) : new Intent(Settings.ACTION_WIFI_SETTINGS), "wi-fi", "wifi", "wlan"));
                };
                settings = new Intent(Settings.ACTION_WIFI_SETTINGS); break;
            }
            case "data": {
                try {
                    android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
                    android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
                    on = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR);
                } catch (Exception ignored) {}
                // The data *switch* (not whether data is in use right now, which is off while on Wi‑Fi).
                int md = Settings.Global.getInt(getContentResolver(), "mobile_data", -1);
                if (md >= 0) on = md == 1;
                boolean dOn = on;
                act = () -> viaShell("svc data " + (dOn ? "disable" : "enable"), () -> autoToggle(Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) : new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS), "datos móviles", "datos", "mobile data", "móvil", "mobile"));
                settings = new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS); break;
            }
            case "bluetooth": {
                BluetoothManager bm = getSystemService(BluetoothManager.class);
                BluetoothAdapter ba = bm == null ? null : bm.getAdapter();
                try { on = ba != null && ba.isEnabled(); } catch (SecurityException ignored) {}
                // Connected device: its name replaces «Bluetooth»; the ring around the button shows its battery (full when it doesn't report one, e.g. the car).
                Object[] cd = on ? connectedBt() : null;
                if (cd != null) { label = (String) cd[0]; tileRing = (Integer) cd[1]; }
                // Android 14 (Motorola): Bluetooth settings open «Dispositivos conectados», which has no switch;
                // the real one is under Preferencias de conexión › Bluetooth.
                boolean bOn = on;
                act = () -> viaShell("svc bluetooth " + (bOn ? "disable" : "enable"), () -> autoToggleVia(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
                    new String[]{"Preferencias de conexión|Connection preferences", "Bluetooth"}, "usar bluetooth", "use bluetooth", "bluetooth"));
                settings = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS); break;
            }
            case "torch":
                on = torchOn;
                act = () -> {
                    List<String> ids = flashCams();
                    if (torchId != null && ids.remove(torchId)) ids.add(0, torchId);
                    Exception last = null; boolean ok = false;
                    for (String cid : ids) {
                        try { cams.setTorchMode(cid, !torchOn); torchId = cid; torchOn = !torchOn; ok = true; break; }
                        catch (Exception e) { last = e; }
                    }
                    if (ok) h.postDelayed(this::build, 200);
                    else if (ids.isEmpty()) Toast.makeText(this, "Este teléfono no muestra ningún flash a las apps", Toast.LENGTH_LONG).show();
                    else if (last instanceof CameraAccessException) Toast.makeText(this, "La cámara está en uso; cierra la app de cámara", Toast.LENGTH_SHORT).show();
                    else Toast.makeText(this, "Linterna: " + last.getClass().getSimpleName() + (last.getMessage() == null ? "" : " · " + last.getMessage()), Toast.LENGTH_LONG).show();
                };
                break;
            case "dim": {
                // Night dimmer: a dark (optionally warm) layer over the whole screen, below the minimum brightness.
                on = prefs().getBoolean("dimOn", false);
                act = () -> { Extras.toggleDim(this); h.postDelayed(this::build, 120); };
                settings = null; break;
            }
            case "rotate": {
                boolean rot = Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
                on = rot;
                act = () -> {
                    if (!Settings.System.canWrite(this)) { open(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))); return; }
                    Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, rot ? 0 : 1); build();
                };
                settings = new Intent(Settings.ACTION_DISPLAY_SETTINGS); break;
            }
            case "sound": {
                AudioManager am = getSystemService(AudioManager.class);
                boolean ring = am.getRingerMode() == AudioManager.RINGER_MODE_NORMAL;
                on = ring; label = ring ? "Sonido" : "Vibrar"; res = ring ? R.drawable.qs_bell : R.drawable.qs_vibrate;
                act = () -> { try { am.setRingerMode(ring ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_NORMAL); } catch (SecurityException ignored) {} build(); };
                settings = new Intent(Settings.ACTION_SOUND_SETTINGS); break;
            }
            case "dnd": {
                boolean dnd = nl != null && nl.getCurrentInterruptionFilter() > android.service.notification.NotificationListenerService.INTERRUPTION_FILTER_ALL;
                on = dnd;
                act = () -> {
                    if (nl == null) { open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); return; }
                    nl.requestInterruptionFilter(dnd ? android.service.notification.NotificationListenerService.INTERRUPTION_FILTER_ALL
                                                     : android.service.notification.NotificationListenerService.INTERRUPTION_FILTER_PRIORITY);
                    h.postDelayed(this::build, 300);
                };
                settings = new Intent("android.settings.ZEN_MODE_SETTINGS"); break;
            }
            case "location":
                on = Build.VERSION.SDK_INT >= 28 && getSystemService(android.location.LocationManager.class).isLocationEnabled();
                { boolean lOn = on; act = () -> viaShell("cmd location set-location-enabled " + !lOn, () -> autoToggle(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS), "ubicación", "location", "usar ubicación")); }
                settings = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS); break;
            case "screenshot":
                act = () -> { ownActionAt = SystemClock.uptimeMillis(); hide(); Extras.screenshot(this, 450); };
                break;
            case "settings":
                act = () -> open(new Intent(Settings.ACTION_SETTINGS)); break;
            case "airplane":
                on = Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
                { boolean aOn = on; act = () -> viaShell("cmd connectivity airplane-mode " + (aOn ? "disable" : "enable"), () -> autoToggle(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), "modo avión", "airplane", "avión")); }
                settings = new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS); break;
            case "hotspot": {
                Intent t = new Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings");
                act = () -> { try { startActivity(settingsFlags(new Intent(t))); hide(); } catch (Exception e) { open(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); } };
                break;
            }
            case "battery": {
                PowerManager pm = getSystemService(PowerManager.class);
                on = pm != null && pm.isPowerSaveMode();
                boolean bsOn = on;
                act = () -> viaShell("cmd power set-mode " + (bsOn ? 0 : 1), () -> open(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)));
                settings = new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS);
                break;
            }
            case "lock":
                act = () -> { hide(); h.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN), 300); };
                break;
            case "power":
                act = () -> { ownActionAt = SystemClock.uptimeMillis(); hide(); h.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG), 300); };
                break;
            case "luma":
                on = BrightnessService.running;
                act = () -> {
                    if (!Settings.System.canWrite(this)) { open(new Intent(this, MainActivity.class)); return; }
                    try { BrightnessService.setEnabled(this, !BrightnessService.running); } catch (RuntimeException ignored) {}
                    h.postDelayed(this::build, 400);
                };
                settings = new Intent(this, MainActivity.class); break;
            case "clima":
                act = () -> {
                    Intent li = getPackageManager().getLaunchIntentForPackage("com.lumacontrol.clima");
                    if (li == null) Toast.makeText(this, "Luma Clima no está instalada", Toast.LENGTH_SHORT).show(); else open(li);
                };
                break;
            case "wallet":
                act = () -> {
                    // Google Wallet, then other wallets, then Android's tap-to-pay settings.
                    for (String pk : new String[]{"com.google.android.apps.walletnfcrel", "com.samsung.android.spay", "com.google.android.apps.nbu.paisa.user", "com.mercadopago.wallet", "com.paypal.android.p2pmobile"}) {
                        Intent li = getPackageManager().getLaunchIntentForPackage(pk);
                        if (li != null) { open(li); return; }
                    }
                    try { open(new Intent(Settings.ACTION_NFC_PAYMENT_SETTINGS)); } catch (Exception e) { Toast.makeText(this, "No encontré una app de billetera", Toast.LENGTH_SHORT).show(); }
                };
                break;
            case "sleep":
            case "cinema":
                on = id.equals(prefs().getString("profile", ""));
                act = () -> { applyProfile(id); h.postDelayed(this::build, 350); };
                break;
            default: return;
        }
        tile(row, res, label, on, act, settings, cols);
        tileRing = -2;
    }
    /** Battery ring for the next tile: -2 = none, -1 = connected without battery info (full ring), 0–100 = level. */
    private int tileRing = -2;
    /** {name, battery (-1 unknown)} of the connected Bluetooth device (audio first), or null. */
    private Object[] connectedBt() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != PackageManager.PERMISSION_GRANTED) return null;
        try {
            BluetoothAdapter ba = getSystemService(BluetoothManager.class).getAdapter();
            Object[] best = null;
            for (android.bluetooth.BluetoothDevice d : ba.getBondedDevices()) {
                if (!(Boolean) d.getClass().getMethod("isConnected").invoke(d)) continue;
                int lvl = (Integer) d.getClass().getMethod("getBatteryLevel").invoke(d);
                String n = d.getAlias() != null ? d.getAlias() : d.getName();
                boolean audio = d.getBluetoothClass() != null && d.getBluetoothClass().getMajorDeviceClass() == android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO;
                Object[] o = {n == null ? "Bluetooth" : n, lvl < 0 ? -1 : lvl};
                if (best == null || audio) best = o;
                if (audio) break;
            }
            return best;
        } catch (Throwable t) { return null; }
    }

    // ---------- one-tap profiles ----------
    /**
     * "Dormir": No molestar + brillo 5 %. "Cine": vibrar + brillo 9 %.
     * Tapping the active profile again restores what you had before.
     */
    void applyProfile(String id) {
        SharedPreferences p = prefs();
        String cur = p.getString("profile", "");
        NotifListener nl = NotifListener.instance;
        AudioManager am = getSystemService(AudioManager.class);
        if (cur.equals(id)) { restoreProfile(); return; }
        if (cur.isEmpty()) {
            p.edit().putInt("profPrevMode", p.getInt("mode", 0)).putInt("profPrevFixed", p.getInt("fixed", 35))
                .putInt("profPrevRinger", am.getRingerMode())
                .putInt("profPrevFilter", nl == null ? 0 : nl.getCurrentInterruptionFilter()).apply();
        } else restoreProfile();
        boolean sleep = id.equals("sleep");
        if (sleep) {
            if (nl != null) nl.requestInterruptionFilter(android.service.notification.NotificationListenerService.INTERRUPTION_FILTER_PRIORITY);
            else Toast.makeText(this, "Sin acceso a notificaciones: No molestar no se activó", Toast.LENGTH_SHORT).show();
        } else {
            try { am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE); } catch (SecurityException ignored) {}
        }
        setBrightnessPct(sleep ? 5 : 9);
        p.edit().putString("profile", id).apply();
        Toast.makeText(this, sleep ? "🌙 Dormir activado" : "🎬 Cine activado", Toast.LENGTH_SHORT).show();
    }
    private void restoreProfile() {
        SharedPreferences p = prefs();
        String cur = p.getString("profile", "");
        if (cur.isEmpty()) return;
        NotifListener nl = NotifListener.instance;
        if (cur.equals("sleep") && nl != null) {
            int f = p.getInt("profPrevFilter", 0);
            nl.requestInterruptionFilter(f > 0 ? f : android.service.notification.NotificationListenerService.INTERRUPTION_FILTER_ALL);
        }
        if (cur.equals("cinema")) { try { getSystemService(AudioManager.class).setRingerMode(p.getInt("profPrevRinger", AudioManager.RINGER_MODE_NORMAL)); } catch (SecurityException ignored) {} }
        int mode = p.getInt("profPrevMode", 0), fixed = p.getInt("profPrevFixed", 35);
        p.edit().putInt("mode", mode).putInt("fixed", fixed).putString("profile", "").apply();
        if (mode == 1) setBrightnessPct(fixed);
        Toast.makeText(this, "Perfil desactivado", Toast.LENGTH_SHORT).show();
    }
    private void setBrightnessPct(int v) {
        prefs().edit().putInt("mode", 1).putInt("fixed", v).apply();
        BrightnessService.jump = v;
        if (Settings.System.canWrite(this)) {
            try {
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Curve.toSystem(v));
            } catch (SecurityException ignored) {}
        }
        LumaWidget.update(this);
    }

    /** Round (or rounded-square) tile with a label; long press opens the related settings. */
    private void tile(LinearLayout row, int res, String label, boolean on, Runnable act, Intent settings, int cols) {
        boolean square = prefs().getInt("tileShape", 0) == 1;
        boolean labels = prefs().getBoolean("tileLabels", true);
        int size = cols >= 6 ? 46 : 52;
        LinearLayout cell = new LinearLayout(this); cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout circle = new FrameLayout(this);
        GradientDrawable d = new GradientDrawable();
        if (square) d.setCornerRadius(dp(16)); else d.setShape(GradientDrawable.OVAL);
        if (on) d.setColor(acc); else { d.setColor(B(0x26ffffff)); d.setStroke(dp(1), B(0x33ffffff)); }
        circle.setBackground(d);
        circle.addView(icon(res, on ? onAcc : FG, 24), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        if (tileRing != -2) {
            final int lvl = tileRing; final boolean sq = square;
            float[] hsv = new float[3]; android.graphics.Color.colorToHSV(acc, hsv);
            hsv[1] = Math.min(1f, hsv[1] * 1.6f + 0.25f); hsv[2] = 1f;          // theme color pushed to fluorescent
            final int neon = android.graphics.Color.HSVToColor(hsv);
            View ringV = new View(this) {
                final android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(android.graphics.Canvas c) {
                    float sw = dp(4f), inset = sw / 2 + dp(3);
                    android.graphics.RectF r = new android.graphics.RectF(inset, inset, getWidth() - inset, getHeight() - inset);
                    pt.setStyle(android.graphics.Paint.Style.STROKE); pt.setStrokeWidth(sw); pt.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                    pt.clearShadowLayer(); pt.setColor(0x66000000); c.drawOval(r, pt);
                    int pc = lvl < 0 ? 100 : lvl;
                    int col = lvl >= 0 && lvl <= 20 ? 0xffff4d4d : neon;
                    pt.setColor(col); pt.setShadowLayer(dp(4), 0, 0, col);   // glow
                    c.drawArc(r, -90, 360f * pc / 100f, false, pt);
                }
            };
            ringV.setLayerType(View.LAYER_TYPE_SOFTWARE, null);   // needed for the glow
            circle.addView(ringV, new FrameLayout.LayoutParams(-1, -1));
            if (lvl >= 0) label = label + " · " + lvl + "%";
        }
        circle.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); act.run(); });
        pressable(circle, 0.86f);
        if (settings != null) circle.setOnLongClickListener(v -> { open(settings); return true; });
        cell.addView(circle, new LinearLayout.LayoutParams(dp(size), dp(size)));
        if (labels) {
            TextView t = text(label, 11, on ? FG : MUTED, false); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER); t.setPadding(dp(2), dp(4), dp(2), dp(6));
            cell.addView(t, new LinearLayout.LayoutParams(-1, -2));
        } else cell.setPadding(0, 0, 0, dp(8));
        row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void brightness() {
        SharedPreferences p = prefs();
        LinearLayout c = card(); c.setOrientation(LinearLayout.HORIZONTAL); c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(12), dp(4), dp(6), dp(4));
        c.setBackground(glass(20));
        c.addView(icon(R.drawable.qs_sun, acc, 18));
        SeekBar bar = new SeekBar(this); bar.setMax(100);
        int pct = Curve.toPercent(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128));
        bar.setProgress(pct);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(acc));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffffffff));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(B(0x55ffffff)));
        TextView pctT = text(pct + "%", 13, MUTED, false); pctT.setGravity(Gravity.CENTER);
        boolean auto = p.getInt("mode", 0) == 0 && BrightnessService.running;
        TextView a = text("A", 15, auto ? onAcc : FG, true); a.setGravity(Gravity.CENTER);
        GradientDrawable ad = new GradientDrawable(); ad.setShape(GradientDrawable.OVAL);
        if (auto) ad.setColor(acc); else { ad.setColor(B(0x26ffffff)); ad.setStroke(dp(1), B(0x33ffffff)); }
        a.setBackground(ad);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            int startPct, startBias; String bk = "bias";
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (!user) return;
                pctT.setText(v + "%");
                // Auto stays on (like Android/iPhone): the bar only makes the automatic level brighter/darker.
                if (auto) { int b = Math.max(-40, Math.min(40, startBias + (v - startPct))); p.edit().putInt(bk, b).apply(); }
                else p.edit().putInt("mode", 1).putInt("fixed", v).apply();
                BrightnessService.jump = v;
                if (Settings.System.canWrite(PanelService.this)) {
                    try {
                        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
                        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Curve.toSystem(v));
                    } catch (SecurityException ignored) {}
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) { startPct = s.getProgress(); bk = BrightnessService.biasKey(BrightnessService.lux); startBias = BrightnessService.bias(p, BrightnessService.lux); }
            @Override public void onStopTrackingTouch(SeekBar s) { build(); LumaWidget.update(PanelService.this); }
        });
        c.addView(bar, new LinearLayout.LayoutParams(0, dp(41), 1));
        c.addView(pctT, new LinearLayout.LayoutParams(dp(40), -2));
        a.setOnClickListener(v -> {
            boolean nowAuto = !(p.getInt("mode", 0) == 0 && BrightnessService.running);
            p.edit().putInt("mode", nowAuto ? 0 : 1).putInt("fixed", Curve.toPercent(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128))).apply();
            if (nowAuto && !BrightnessService.running && Settings.System.canWrite(this)) {
                try { BrightnessService.setEnabled(this, true); } catch (RuntimeException ignored) {}
            }
            h.postDelayed(this::build, 300);
        });
        c.addView(a, new LinearLayout.LayoutParams(dp(37), dp(37)));
        a.setTextSize(12);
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
        String mediaId = mc.getPackageName() + "|" + md.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (mediaId.equals(hiddenMedia)) return;
        SwipeCard swipe = new SwipeCard(() -> { hiddenMedia = mediaId; build(); });
        swipe.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, -2); olp.topMargin = dp(10); col.addView(swipe, olp);
        Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        // iPhone-style: the cover, blurred and darkened, fills the whole card behind the controls.
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(solid(cardBg, 24)); round(frame, 24);
        swipe.addView(frame, new LinearLayout.LayoutParams(-1, -2));
        if (art != null) {
            ImageView bgv = new ImageView(this); bgv.setImageBitmap(softBlur(art)); bgv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            frame.addView(bgv, new FrameLayout.LayoutParams(-1, -1));
            View scrim = new View(this); scrim.setBackgroundColor(0x8c000000);
            frame.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        }
        LinearLayout outer = new LinearLayout(this); outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(12), dp(10), dp(10), dp(6));
        frame.addView(outer, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout c = new LinearLayout(this); c.setGravity(Gravity.CENTER_VERTICAL); outer.addView(c);
        if (art != null) {
            ImageView iv = new ImageView(this); iv.setImageBitmap(art); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            round(iv, 12); iv.setElevation(dp(3));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(46), dp(46)); lp.rightMargin = dp(12); c.addView(iv, lp);
        }
        LinearLayout info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(String.valueOf(md.getString(MediaMetadata.METADATA_KEY_TITLE)), 15, FG, true); title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END);
        String artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        TextView sub = text(artist == null ? appName(mc.getPackageName()) : artist, 13, 0xffd5dee5, false); sub.setSingleLine(true); sub.setEllipsize(TextUtils.TruncateAt.END);
        // Compact: the source app goes after the artist on the same line.
        if (artist != null) sub.setText(artist + " · " + appName(mc.getPackageName()));
        info.addView(title); info.addView(sub);
        info.setOnClickListener(v -> { PendingIntent pi = mc.getSessionActivity(); if (pi != null) { send(pi); hide(); } });
        c.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        MediaController.TransportControls tc = mc.getTransportControls();
        // Big controls row, centred, play in a filled circle.
        LinearLayout ctl = new LinearLayout(this); ctl.setGravity(Gravity.CENTER); ctl.setPadding(0, dp(2), 0, 0);
        bigMediaBtn(ctl, R.drawable.qs_prev, false, tc::skipToPrevious);
        bigMediaBtn(ctl, playing ? R.drawable.qs_pause : R.drawable.qs_play, true, playing ? tc::pause : tc::play);
        bigMediaBtn(ctl, R.drawable.qs_next, false, tc::skipToNext);
        outer.addView(ctl);
        long dur = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
        seek = null; seekMc = null;
        if (dur > 0) {
            LinearLayout sr = new LinearLayout(this); sr.setGravity(Gravity.CENTER_VERTICAL); sr.setPadding(0, dp(2), dp(6), 0);
            SeekBar sb = new SeekBar(this); sb.setMax((int) (dur / 1000));
            sb.setProgressTintList(android.content.res.ColorStateList.valueOf(acc));
            sb.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffffffff));
            sb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(B(0x55ffffff)));
            TextView tt = text("", 11, MUTED, false);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar b, int v, boolean user) { if (user) tt.setText(clock(v) + " / " + clock(b.getMax())); }
                @Override public void onStartTrackingTouch(SeekBar b) { seeking = true; }
                @Override public void onStopTrackingTouch(SeekBar b) { seeking = false; tc.seekTo(b.getProgress() * 1000L); }
            });
            sr.addView(sb, new LinearLayout.LayoutParams(0, dp(26), 1));
            sr.addView(tt);
            outer.addView(sr, outer.getChildCount() - 1); // progress above the buttons
            swipe.noSwipe = sb; // dragging the progress bar must not swipe the card away
            seek = sb; seekTime = tt; seekMc = mc;
            updateSeek();
        }
        View sp = speedRow(mc, false);
        if (sp != null) outer.addView(sp);
    }
    /** Speed chosen per app; YouTube often doesn't report it back, so we remember the last one tapped. */
    private final HashMap<String, Float> chosenSpeed = new HashMap<>();
    /** 0.5×–2× chips for YouTube (incl. ReVanced). Marks at once, then checks if the app really changed speed. */
    private View speedRow(MediaController mc, boolean popup) {
        String pkg = mc.getPackageName();
        if (Build.VERSION.SDK_INT < 29 || !pkg.toLowerCase(Locale.ROOT).contains("youtube")) return null;
        PlaybackState st = mc.getPlaybackState();
        float real = st == null ? 1f : st.getPlaybackSpeed();
        Float mine = chosenSpeed.get(pkg);
        float cur = mine != null ? mine : real;
        LinearLayout sp = new LinearLayout(this); sp.setGravity(Gravity.CENTER_VERTICAL); sp.setPadding(dp(2), popup ? dp(6) : dp(4), 0, 0);
        TextView lbl = text("Velocidad", 12, popup ? 0xffdde6ec : MUTED, false); if (popup) lbl.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
        sp.addView(lbl);
        float[] speeds = {0.5f, 1f, 1.25f, 1.5f, 2f};
        List<TextView> chips = new ArrayList<>();
        for (float v : speeds) {
            String lab = (v == (int) v ? String.valueOf((int) v) : String.valueOf(v)) + "×";
            TextView chip = text(lab, 12, FG, true); chip.setPadding(dp(9), dp(4), dp(9), dp(4));
            chips.add(chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.leftMargin = dp(6); sp.addView(chip, lp);
        }
        Runnable paint = () -> {
            Float m = chosenSpeed.get(pkg); float c = m != null ? m : real;
            for (int i = 0; i < speeds.length; i++) {
                boolean on = Math.abs(c - speeds[i]) < 0.01f;
                chips.get(i).setTextColor(on ? onAcc : FG);
                chips.get(i).setBackground(solid(on ? acc : popup ? 0x33ffffff : 0x1affffff, 12));
            }
        };
        for (int i = 0; i < speeds.length; i++) {
            float v = speeds[i];
            chips.get(i).setOnClickListener(x -> {
                x.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                chosenSpeed.put(pkg, v); paint.run();
                setSpeed(mc, v);
            });
        }
        paint.run();
        return sp;
    }
    private static String clock(int sec) { return (sec / 60) + ":" + String.format(Locale.US, "%02d", sec % 60); }
    private void updateSeek() {
        if (seek == null || seekMc == null || seeking) return;
        PlaybackState st = seekMc.getPlaybackState();
        if (st == null) return;
        long pos = st.getPosition();
        if (st.getState() == PlaybackState.STATE_PLAYING)
            pos += (long) ((SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
        int sec = (int) Math.max(0, Math.min(seek.getMax(), pos / 1000));
        seek.setProgress(sec);
        seekTime.setText(clock(sec) + " / " + clock(seek.getMax()));
    }
    /** Cheap, smooth blur: shrink a lot, then scale back up with filtering (twice). */
    static Bitmap softBlur(Bitmap b) {
        try {
            int w = 20, hh = Math.max(1, Math.round(20f * b.getHeight() / b.getWidth()));
            Bitmap s1 = Bitmap.createScaledBitmap(b, w, hh, true);
            Bitmap s2 = Bitmap.createScaledBitmap(s1, w * 4, hh * 4, true);
            Bitmap s3 = Bitmap.createScaledBitmap(s2, w * 2, hh * 2, true);
            return Bitmap.createScaledBitmap(s3, w * 12, hh * 12, true);
        } catch (Exception e) { return b; }
    }
    private void bigMediaBtn(LinearLayout row, int res, boolean main, Runnable r) {
        FrameLayout b = new FrameLayout(this);
        if (main) { GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(B(0xffffffff)); b.setBackground(d); }
        b.addView(icon(res, main ? 0xff111111 : 0xffffffff, main ? 24 : 26), new FrameLayout.LayoutParams(dp(main ? 24 : 26), dp(main ? 24 : 26), Gravity.CENTER));
        b.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); r.run(); h.postDelayed(this::build, 400); });
        pressable(b, 0.86f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(main ? 44 : 40), dp(main ? 44 : 40)); lp.leftMargin = lp.rightMargin = dp(16);
        row.addView(b, lp);
    }
    private void mediaBtn(LinearLayout c, int res, Runnable r) {
        FrameLayout b = new FrameLayout(this);
        b.addView(icon(res, acc, 28), new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
        b.setOnClickListener(v -> { r.run(); h.postDelayed(this::build, 400); });
        c.addView(b, new LinearLayout.LayoutParams(dp(44), dp(44)));
    }

    // ---------- notifications ----------
    private final Set<String> expanded = new HashSet<>(), openGroups = new HashSet<>();

    private void notifications() {
        NotifListener nl = NotifListener.instance;
        SharedPreferences p = prefs();
        if (nl == null) {
            LinearLayout c = card(); c.setPadding(dp(16), dp(14), dp(16), dp(14));
            c.addView(text("Activa el acceso a notificaciones de Luma para verlas aquí.", 14, FG, false));
            c.setOnClickListener(v -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
            return;
        }
        StatusBarNotification[] all;
        try { all = nl.getActiveNotifications(); } catch (Exception e) { all = null; }
        long last = p.getBoolean("newEarlier", true) ? p.getLong("lastCheck", 0) : 0;
        Set<String> muted = p.getStringSet("mutedApps", Collections.emptySet());
        Set<String> summaryApps = p.getStringSet("summaryApps", Collections.emptySet());
        Set<String> unseen = new HashSet<>(p.getStringSet("unseenKeys", Collections.emptySet()));
        JSONObject mutedConvos = mutedConvos();
        long[] slot = summarySlots(p);
        List<StatusBarNotification> calls = new ArrayList<>(), running = new ArrayList<>(), fresh = new ArrayList<>(), old = new ArrayList<>(),
            live = new ArrayList<>(), held = new ArrayList<>(), digest = new ArrayList<>();
        Set<String> activeKeys = new HashSet<>();
        Set<String> hiddenNotifs = p.getStringSet("hiddenNotifs", Collections.emptySet());
        if (all != null) for (StatusBarNotification s : all) {
            activeKeys.add(s.getKey());
            if (pendingGone.contains(s.getKey()) || hiddenNotifs.contains(s.getKey())) continue;
            Notification n = s.getNotification();
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue; // shown by the media card
            boolean ongoing = (n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE)) != 0 || !s.isClearable();
            if (Notification.CATEGORY_CALL.equals(n.category) && ongoing) { calls.add(s); continue; }
            if (muted.contains(s.getPackageName())) continue;
            if ((isLive(n) || isSport(s) || isTrip(s)) && p.getBoolean("liveCards", true)) { live.add(s); continue; }
            if (ongoing) { running.add(s); continue; }
            if (s.getPackageName().equals(getPackageName()) && !"reminder".equals(n.getChannelId())) continue;
            if (n.extras.getCharSequence(Notification.EXTRA_TITLE) == null && n.extras.getCharSequence(Notification.EXTRA_TEXT) == null) continue;
            if (mutedConvos.optLong(convoKey(s), 0) > System.currentTimeMillis()) continue;
            if (summaryApps.contains(s.getPackageName()) && !unseen.contains(s.getKey())) { (s.getPostTime() > slot[0] ? held : digest).add(s); continue; }
            (s.getPostTime() > last || unseen.contains(s.getKey()) ? fresh : old).add(s);
        }
        // Forget "No lo vi" marks of notifications that are gone.
        if (all != null && unseen.retainAll(activeKeys)) p.edit().putStringSet("unseenKeys", unseen).apply();
        Comparator<StatusBarNotification> newest = (x, y) -> Long.compare(y.getPostTime(), x.getPostTime());
        calls.sort(newest); running.sort(newest);
        // Important apps first, then newest.
        Set<String> imp = p.getStringSet("importantApps", Collections.emptySet());
        Comparator<StatusBarNotification> byImp = (x, y) -> Boolean.compare(imp.contains(y.getPackageName()), imp.contains(x.getPackageName()));
        fresh.sort(byImp.thenComparing(newest)); old.sort(byImp.thenComparing(newest));
        digest.sort(newest); held.sort(newest);

        for (StatusBarNotification c : calls) callCard(c);
        // Newest first; one scoreboard per match (Sofascore posts one notification per event).
        live.sort((x, y) -> Long.compare(y.getPostTime(), x.getPostTime()));
        Set<String> matches = new HashSet<>();
        for (StatusBarNotification l : live) {
            if (isSport(l)) { if (matches.add(String.valueOf(l.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE)))) scoreCard(l, nl); continue; }
            if (isTrip(l)) { tripCard(l, nl); continue; }
            liveCard(l, nl);
        }
        if (p.getBoolean("showMedia", false)) media(); // off by default: music lives in the home widget
        notes();
        screenshots();
        if (!digest.isEmpty()) summaryCard(digest, nl, slot);
        if (!held.isEmpty()) heldPill(held, nl, slot);

        // Empty: say nothing if the panel already shows something (music, notes, calls…); otherwise one quiet line.
        if (fresh.isEmpty() && old.isEmpty() && digest.isEmpty() && held.isEmpty() && live.isEmpty() && calls.isEmpty()
            && running.isEmpty() && notesList().length() == 0 && seek == null) {
            TextView t = text("Sin notificaciones", 13, 0x99b3c2ce, false); t.setGravity(Gravity.CENTER); t.setPadding(0, dp(18), 0, dp(4));
            col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        }
        appFilter(fresh, old);
        if (filterPkg != null) { fresh.removeIf(z -> !z.getPackageName().equals(filterPkg)); old.removeIf(z -> !z.getPackageName().equals(filterPkg)); }
        boolean split = p.getBoolean("newEarlier", true) && last > 0;
        if (!fresh.isEmpty()) { section(split ? "NUEVAS · " + fresh.size() : "NOTIFICACIONES", fresh, nl); stacks(fresh, nl, false); }
        if (!old.isEmpty()) { section(fresh.isEmpty() && !split ? "NOTIFICACIONES" : "ANTERIORES", old, nl); stacks(old, nl, split); }
        if (!running.isEmpty() && p.getInt("runningMode", 0) == 0) runningPill(running, nl);

        LinearLayout foot = new LinearLayout(this); foot.setGravity(Gravity.CENTER_VERTICAL); foot.setPadding(dp(4), dp(10), dp(4), 0);
        foot.addView(roundBtn(R.drawable.qs_history, FG, 0x1affffff, v -> history()), new LinearLayout.LayoutParams(dp(44), dp(44)));
        // The whole strip between the two buttons closes the panel.
        TextView close = text("︿", 22, MUTED, false); close.setGravity(Gravity.CENTER); close.setMinHeight(dp(56));
        close.setOnClickListener(v -> hide());
        foot.addView(close, new LinearLayout.LayoutParams(0, -2, 1));
        if (!fresh.isEmpty() || !old.isEmpty()) {
            List<StatusBarNotification> everything = new ArrayList<>(fresh); everything.addAll(old);
            foot.addView(roundBtn(R.drawable.ic_trash, onAcc, acc, v -> dismissAll(everything)), new LinearLayout.LayoutParams(dp(44), dp(44)));
        } else foot.addView(new View(this), new LinearLayout.LayoutParams(dp(44), dp(44)));
        col.addView(foot);
    }

    private View roundBtn(int res, int fg, int bg, View.OnClickListener l) {
        FrameLayout b = new FrameLayout(this);
        b.addView(icon(res, fg, 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        b.setBackground(solid(bg, 22)); b.setOnClickListener(l); pressable(b, 0.9f);
        return b;
    }
    /** Row of app icons (with counts) to show only one app's notifications. */
    private void appFilter(List<StatusBarNotification> a, List<StatusBarNotification> b) {
        LinkedHashMap<String, Integer> apps = new LinkedHashMap<>();
        for (StatusBarNotification s : a) apps.merge(s.getPackageName(), 1, Integer::sum);
        for (StatusBarNotification s : b) apps.merge(s.getPackageName(), 1, Integer::sum);
        if (filterPkg != null && !apps.containsKey(filterPkg)) filterPkg = null;
        if (apps.size() < 2 || !prefs().getBoolean("appFilter", false)) return;
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(2), dp(12), dp(2), 0);
        TextView all = text("Todas", 13, filterPkg == null ? onAcc : FG, true); all.setPadding(dp(14), dp(8), dp(14), dp(8));
        all.setBackground(solid(filterPkg == null ? acc : 0x1fffffff, 18));
        all.setOnClickListener(v -> { filterPkg = null; build(); });
        row.addView(all);
        PackageManager pm = getPackageManager();
        for (Map.Entry<String, Integer> e : apps.entrySet()) {
            String pkg = e.getKey();
            boolean sel = pkg.equals(filterPkg);
            FrameLayout f = new FrameLayout(this);
            f.setBackground(solid(sel ? acc : 0x1fffffff, 18));
            ImageView iv = new ImageView(this);
            Drawable ai = appIcon(pkg);
            if (ai != null) iv.setImageDrawable(ai); else iv.setImageResource(R.drawable.qs_bell);
            f.addView(iv, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
            if (e.getValue() > 1) {
                TextView c = text(String.valueOf(e.getValue()), 9, 0xffffffff, true); c.setGravity(Gravity.CENTER); c.setMinWidth(dp(15)); c.setPadding(dp(3), 0, dp(3), 0);
                c.setBackground(solid(0xff3b82f6, 8));
                f.addView(c, new FrameLayout.LayoutParams(-2, dp(15), Gravity.TOP | Gravity.END));
            }
            f.setOnClickListener(v -> { filterPkg = sel ? null : pkg; build(); });
            f.setOnLongClickListener(v -> { Toast.makeText(this, appName(pkg), Toast.LENGTH_SHORT).show(); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(36)); lp.leftMargin = dp(6);
            row.addView(f, lp);
        }
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(row);
        col.addView(hs);
    }
    private boolean isImportant(String pkg) { return prefs().getStringSet("importantApps", Collections.emptySet()).contains(pkg); }
    private void toggleImportant(String pkg) {
        Set<String> m = new HashSet<>(prefs().getStringSet("importantApps", Collections.emptySet()));
        boolean on = !m.remove(pkg); if (on) m.add(pkg);
        prefs().edit().putStringSet("importantApps", m).apply();
        Toast.makeText(this, on ? "⭐ " + appName(pkg) + " saldrá siempre arriba" : appName(pkg) + " ya no es importante", Toast.LENGTH_SHORT).show();
    }

    // ---------- live activities ----------
    /** Progress, navigation, rides, timers: shown big on top (iOS Live Activities style). */
    static boolean isLive(Notification n) {
        Bundle x = n.extras;
        if (x.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0 || x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)) return true;
        if (x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) return true;
        return Notification.CATEGORY_NAVIGATION.equals(n.category) || Notification.CATEGORY_PROGRESS.equals(n.category)
            || Notification.CATEGORY_TRANSPORT.equals(n.category) && !x.containsKey(Notification.EXTRA_MEDIA_SESSION)
            || Notification.CATEGORY_STOPWATCH.equals(n.category) || Notification.CATEGORY_WORKOUT.equals(n.category);
    }
    // ---------- richer live activities: match scoreboard, delivery / ride with stages ----------
    static final Set<String> SPORT_APPS = new HashSet<>(Arrays.asList("com.sofascore.results", "com.fotmob.android", "com.espn.score_center", "com.onefootball.android.core"));
    static final Set<String> TRIP_APPS = new HashSet<>(Arrays.asList("com.grability.rappi", "com.ubercab", "com.ubercab.eats", "com.didiglobal.passenger",
        "sinet.startup.inDriver", "co.picap.passenger", "com.cabify.rider", "br.com.brainweb.ifood", "com.mercadolibre", "com.dlocal.picap"));
    private static final java.util.regex.Pattern SCORE = java.util.regex.Pattern.compile("\\[?(\\d{1,2})\\]?\\s*[-–:]\\s*\\[?(\\d{1,2})\\]?");
    static boolean isSport(StatusBarNotification s) {
        if (!SPORT_APPS.contains(s.getPackageName())) return false;
        Bundle x = s.getNotification().extras;
        CharSequence t = x.getCharSequence(Notification.EXTRA_TITLE), b = x.getCharSequence(Notification.EXTRA_TEXT);
        return t != null && b != null && t.toString().contains(" - ") && SCORE.matcher(b).find()
            && System.currentTimeMillis() - s.getPostTime() < 3 * 3600_000L;
    }
    static boolean isTrip(StatusBarNotification s) {
        if (!TRIP_APPS.contains(s.getPackageName())) return false;
        Notification n = s.getNotification();
        return (n.flags & Notification.FLAG_ONGOING_EVENT) != 0 || !s.isClearable() || "order_tracking".equals(n.getChannelId());
    }
    /** Texts (and a progress bar, if any) out of an app's custom notification layout (Rappi draws everything itself). */
    private List<String> customTexts(Notification n, int[] progress) {
        List<String> out = new ArrayList<>();
        android.widget.RemoteViews rv = n.bigContentView != null ? n.bigContentView : n.contentView;
        if (rv == null) return out;
        try {
            View v = rv.apply(this, new FrameLayout(this));
            collectTexts(v, out, progress);
        } catch (Throwable ignored) {}
        return out;
    }
    private void collectTexts(View v, List<String> out, int[] progress) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof ProgressBar && !((ProgressBar) v).isIndeterminate() && ((ProgressBar) v).getMax() > 0) { progress[0] = ((ProgressBar) v).getProgress(); progress[1] = ((ProgressBar) v).getMax(); }
        if (v instanceof TextView) { CharSequence t = ((TextView) v).getText(); if (t != null && t.toString().trim().length() > 0 && !out.contains(t.toString().trim())) out.add(t.toString().trim()); }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collectTexts(((ViewGroup) v).getChildAt(i), out, progress);
    }
    private static final String[][] STAGES = {
        {"confirm", "recib", "acept", "buscando", "asign"},
        {"prepar", "cocina", "shopper", "seleccion", "compr", "en camino a recoger", "va hacia ti", "llegando por ti"},
        {"recog", "listo", "empac", "a bordo", "en viaje", "en curso", "viaje iniciado"},
        {"camino", "en ruta", "rumbo", "va hacia", "cerca", "minutos"},
        {"lleg", "entreg", "finaliz", "complet", "en la puerta", "afuera"}};
    private static final String[] STAGE_NAMES = {"Confirmado", "Preparando", "Recogido", "En camino", "Llegó"};
    private void tripCard(StatusBarNotification s, NotifListener nl) {
        Notification n = s.getNotification(); Bundle x = n.extras;
        int[] pr = {0, 0};
        List<String> texts = new ArrayList<>();
        CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE), txt = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (txt == null) txt = x.getCharSequence(Notification.EXTRA_TEXT);
        if (title != null) texts.add(title.toString());
        if (txt != null) texts.add(txt.toString());
        if (texts.isEmpty() || x.getBoolean("android.contains.customView", false)) for (String t : customTexts(n, pr)) if (!texts.contains(t)) texts.add(t);
        if (x.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0) { pr[0] = x.getInt(Notification.EXTRA_PROGRESS, 0); pr[1] = x.getInt(Notification.EXTRA_PROGRESS_MAX, 0); }
        String all = TextUtils.join(" ", texts).toLowerCase(new Locale("es"));
        int stage = -1;
        for (int i = STAGES.length - 1; i >= 0 && stage < 0; i--) for (String w : STAGES[i]) if (all.contains(w)) { stage = i; break; }
        java.util.regex.Matcher eta = java.util.regex.Pattern.compile("(\\d{1,3})\\s*(min|minutos)").matcher(all);
        String etaTxt = eta.find() ? eta.group(1) + " min" : null;
        java.util.regex.Matcher clock = java.util.regex.Pattern.compile("(\\d{1,2}:\\d{2}\\s*(a\\.?\\s*m\\.?|p\\.?\\s*m\\.?|am|pm)?)").matcher(all);
        if (etaTxt == null && clock.find()) etaTxt = clock.group(1);

        int col1 = appColor(n, s.getPackageName());
        if (s.getPackageName().contains("rappi")) col1 = 0xffff441f; else if (s.getPackageName().contains("uber")) col1 = 0xff3a3a3a; else if (s.getPackageName().contains("didi")) col1 = 0xffff7d41;
        LinearLayout c = card(); c.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{(col1 & 0x00ffffff) | 0x66000000, (col1 & 0x00ffffff) | 0x22000000});
        g.setCornerRadius(dp(24)); c.setBackground(g);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(appBadge(s, 40));
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(dp(12), 0, dp(8), 0);
        TextView an = text(appName(s.getPackageName()).toUpperCase(new Locale("es")) + (stage >= 0 ? "  ·  " + STAGE_NAMES[stage].toUpperCase(new Locale("es")) : ""), 11, 0xccffffff, true); an.setLetterSpacing(0.06f);
        b.addView(an);
        String head = texts.isEmpty() ? appName(s.getPackageName()) : texts.get(0);
        TextView tt = text(head, 17, FG, true); tt.setMaxLines(2); tt.setEllipsize(TextUtils.TruncateAt.END); b.addView(tt);
        if (texts.size() > 1) { TextView t2 = text(texts.get(1), 13.5f, 0xffdde6ec, false); t2.setMaxLines(2); t2.setEllipsize(TextUtils.TruncateAt.END); b.addView(t2); }
        top.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        if (etaTxt != null) {
            LinearLayout e = new LinearLayout(this); e.setOrientation(LinearLayout.VERTICAL); e.setGravity(Gravity.CENTER);
            e.addView(text(etaTxt, 22, FG, true));
            e.addView(text("llega", 11, 0xccffffff, false));
            top.addView(e);
        }
        c.addView(top);
        // Stages: 5 dots joined by a line (like iOS delivery live activities); or the app's own progress bar.
        if (pr[1] > 0 || stage >= 0) {
            float frac = pr[1] > 0 ? (float) pr[0] / pr[1] : (stage + 0.5f) / STAGES.length;
            final float f = Math.max(0.04f, Math.min(1f, frac)); final int stg = stage; final int accent = 0xffffffff;
            View bar = new View(this) {
                @Override protected void onDraw(android.graphics.Canvas cv) {
                    android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    float w = getWidth(), h = getHeight(), y = h / 2f, r = dp(3);
                    p.setColor(0x40ffffff); cv.drawRoundRect(0, y - r, w, y + r, r, r, p);
                    p.setColor(accent); cv.drawRoundRect(0, y - r, w * f, y + r, r, r, p);
                    if (stg >= 0) for (int i = 0; i < STAGES.length; i++) {
                        float cx = dp(6) + (w - dp(12)) * i / (STAGES.length - 1);
                        p.setColor(i <= stg ? accent : 0x66ffffff); cv.drawCircle(cx, y, i == stg ? dp(7) : dp(4.5f), p);
                    }
                }
            };
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(18)); bl.topMargin = dp(12);
            c.addView(bar, bl);
            if (stage >= 0) {
                LinearLayout labels = new LinearLayout(this);
                for (int i = 0; i < STAGE_NAMES.length; i++) {
                    TextView l = text(STAGE_NAMES[i], 10, i <= stage ? FG : 0x99ffffff, i == stage);
                    l.setGravity(i == 0 ? Gravity.START : i == STAGE_NAMES.length - 1 ? Gravity.END : Gravity.CENTER);
                    labels.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
                }
                c.addView(labels);
            }
        }
        if (n.actions != null && n.actions.length > 0) {
            LinearLayout acts = new LinearLayout(this); acts.setPadding(0, dp(6), 0, 0);
            for (Notification.Action a : n.actions) if (a.title != null) actionChip(acts, a.title.toString(), FG, () -> { send(a.actionIntent); h.postDelayed(this::build, 300); });
            HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(acts); c.addView(hs);
        }
        PendingIntent open = n.contentIntent != null ? n.contentIntent : n.fullScreenIntent;
        c.setOnClickListener(v -> { if (open != null) send(open); else { Intent li = getPackageManager().getLaunchIntentForPackage(s.getPackageName()); if (li != null) open(li); } hide(); });
        c.setOnLongClickListener(v -> { preview(s, nl); return true; });
    }
    /** Match scoreboard: crests, both teams, big score, minute with a 90' bar; «Finalizado» at the end. */
    private void scoreCard(StatusBarNotification s, NotifListener nl) {
        Notification n = s.getNotification(); Bundle x = n.extras;
        String title = String.valueOf(x.getCharSequence(Notification.EXTRA_TITLE)), body = String.valueOf(x.getCharSequence(Notification.EXTRA_TEXT));
        String[] teams = title.split(" - ", 2);
        java.util.regex.Matcher m = SCORE.matcher(body); m.find();
        String g1 = m.group(1), g2 = m.group(2);
        boolean scored1 = m.group().startsWith("["), scored2 = m.group().trim().endsWith("]");
        java.util.regex.Matcher mm = java.util.regex.Pattern.compile("(\\d{1,3})(\\+\\d+)?'").matcher(body);
        String minute = mm.find() ? mm.group() : null;
        String low = body.toLowerCase(new Locale("es"));
        boolean over = low.contains("finaliz") || low.contains("terminad") || low.contains("final del partido");
        boolean half = low.contains("descanso") || low.contains("medio tiempo") || low.contains("entretiempo");
        String event = body.replace(m.group(), "").replaceAll("\\d{1,3}(\\+\\d+)?'", "").replaceAll("[:.…\\s]+$", "").replaceAll("^[\\s:]+", "").trim();

        LinearLayout c = card(); c.setPadding(dp(16), dp(12), dp(16), dp(14));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x552c6bed, 0x22101820}); g.setCornerRadius(dp(24)); c.setBackground(g);
        LinearLayout hd = new LinearLayout(this); hd.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ai = new ImageView(this); Drawable aic = appIcon(s.getPackageName()); if (aic != null) ai.setImageDrawable(aic);
        hd.addView(ai, new LinearLayout.LayoutParams(dp(16), dp(16)));
        TextView an = text("  " + appName(s.getPackageName()), 12, MUTED, false); hd.addView(an, new LinearLayout.LayoutParams(0, -2, 1));
        TextView st = text(over ? "FINALIZADO" : half ? "DESCANSO" : "● EN VIVO", 11, over ? MUTED : 0xffff5a5a, true); st.setLetterSpacing(0.06f); hd.addView(st);
        c.addView(hd);
        Icon li = n.getLargeIcon();
        if (li != null) {
            ImageView crest = new ImageView(this); crest.setImageIcon(li); crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, dp(40)); cl.topMargin = dp(8); c.addView(crest, cl);
        }
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(6), 0, 0);
        TextView t1 = text(teams[0].trim(), 15, FG, true); t1.setGravity(Gravity.END); t1.setMaxLines(2);
        row.addView(t1, new LinearLayout.LayoutParams(0, -2, 1));
        android.text.SpannableStringBuilder sc = new android.text.SpannableStringBuilder();
        sc.append(g1); if (scored1 && !over) sc.setSpan(new android.text.style.ForegroundColorSpan(acc), 0, sc.length(), 0);
        sc.append("  -  "); int k = sc.length(); sc.append(g2); if (scored2 && !over) sc.setSpan(new android.text.style.ForegroundColorSpan(acc), k, sc.length(), 0);
        TextView score = text(sc, 34, FG, true); score.setGravity(Gravity.CENTER); score.setPadding(dp(14), 0, dp(14), 0);
        row.addView(score);
        TextView t2 = text(teams.length > 1 ? teams[1].trim() : "", 15, FG, true); t2.setMaxLines(2);
        row.addView(t2, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(row);
        if (!over && minute != null) {
            int mins = 0; try { mins = Integer.parseInt(minute.replaceAll("[^0-9+].*", "").replace("'", "")); } catch (Exception ignored) {}
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(90); pb.setProgress(Math.min(90, mins));
            pb.setProgressTintList(android.content.res.ColorStateList.valueOf(acc));
            pb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x40ffffff));
            LinearLayout pr = new LinearLayout(this); pr.setGravity(Gravity.CENTER_VERTICAL); pr.setPadding(0, dp(8), 0, 0);
            pr.addView(pb, new LinearLayout.LayoutParams(0, dp(6), 1));
            pr.addView(text("  " + minute, 13, FG, true));
            c.addView(pr);
        }
        if (!event.isEmpty() && !over) { TextView ev = text(event, 13, 0xffdde6ec, false); ev.setGravity(Gravity.CENTER); ev.setPadding(0, dp(6), 0, 0); ev.setMaxLines(1); ev.setEllipsize(TextUtils.TruncateAt.END); c.addView(ev, new LinearLayout.LayoutParams(-1, -2)); }
        c.setOnClickListener(v -> { if (n.contentIntent != null) send(n.contentIntent); hide(); });
        c.setOnLongClickListener(v -> {
            // Hold = done with this match: clears every notification of it.
            List<StatusBarNotification> same = new ArrayList<>();
            try { for (StatusBarNotification y : nl.getActiveNotifications()) if (y.getPackageName().equals(s.getPackageName()) && title.equals(String.valueOf(y.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE)))) same.add(y); } catch (Exception ignored) {}
            dismissAll(same); return true;
        });
    }

    private void liveCard(StatusBarNotification s, NotifListener nl) {
        Notification n = s.getNotification(); Bundle x = n.extras;
        LinearLayout c = card(); c.setPadding(dp(14), dp(12), dp(14), dp(12));
        int col1 = appColor(n, s.getPackageName());
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{(col1 & 0x00ffffff) | 0x55000000, (col1 & 0x00ffffff) | 0x22000000});
        g.setCornerRadius(dp(22)); c.setBackground(g);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(appBadge(s, 34));
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(dp(12), 0, 0, 0);
        CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE), txt = x.getCharSequence(Notification.EXTRA_TEXT);
        TextView tt = text(title != null ? title : appName(s.getPackageName()), 16, FG, true); tt.setSingleLine(true); tt.setEllipsize(TextUtils.TruncateAt.END);
        b.addView(tt);
        if (txt != null) { TextView t2 = text(txt, 13, 0xffdde6ec, false); t2.setMaxLines(2); t2.setEllipsize(TextUtils.TruncateAt.END); b.addView(t2); }
        top.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        if (x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) {
            Chronometer ch = new Chronometer(this); ch.setTextColor(T(FG)); ch.setTextSize(18);
            ch.setBase(SystemClock.elapsedRealtime() - (System.currentTimeMillis() - n.when));
            if (Build.VERSION.SDK_INT >= 24 && x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)) { ch.setCountDown(true); ch.setBase(SystemClock.elapsedRealtime() + (n.when - System.currentTimeMillis())); }
            ch.start(); top.addView(ch);
        }
        c.addView(top);
        int max = x.getInt(Notification.EXTRA_PROGRESS_MAX, 0), prog = x.getInt(Notification.EXTRA_PROGRESS, 0);
        boolean ind = x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false);
        if (max > 0 || ind) {
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setIndeterminate(ind); pb.setMax(Math.max(1, max)); pb.setProgress(prog);
            pb.setProgressTintList(android.content.res.ColorStateList.valueOf(acc));
            pb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x40ffffff));
            pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(acc));
            LinearLayout pr = new LinearLayout(this); pr.setGravity(Gravity.CENTER_VERTICAL); pr.setPadding(0, dp(8), 0, 0);
            pr.addView(pb, new LinearLayout.LayoutParams(0, dp(10), 1));
            if (!ind) { TextView pct = text("  " + Math.round(100f * prog / max) + "%", 13, FG, true); pr.addView(pct); }
            c.addView(pr);
        }
        if (n.actions != null && n.actions.length > 0) {
            LinearLayout acts = new LinearLayout(this);
            for (Notification.Action a : n.actions) if (a.title != null) actionChip(acts, a.title.toString(), FG, () -> { send(a.actionIntent); h.postDelayed(this::build, 300); });
            HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(acts); c.addView(hs);
        }
        c.setOnClickListener(v -> { send(n.contentIntent); hide(); });
        c.setOnLongClickListener(v -> { preview(s, nl); return true; });
    }

    // ---------- scheduled summary ----------
    /** [last delivery, next delivery] from the chosen hours (default 8:00 and 18:00). */
    static long[] summarySlots(SharedPreferences p) {
        List<Integer> hours = new ArrayList<>();
        for (String x : p.getString("summaryTimes", "8,18").split(",")) { try { int v = Integer.parseInt(x.trim()); if (v >= 0 && v < 24) hours.add(v); } catch (Exception ignored) {} }
        if (hours.isEmpty()) hours.add(18);
        Collections.sort(hours);
        long now = System.currentTimeMillis(), lastT = 0, nextT = Long.MAX_VALUE;
        for (int d = -1; d <= 1; d++) for (int hr : hours) {
            Calendar c = Calendar.getInstance(); c.add(Calendar.DAY_OF_YEAR, d);
            c.set(Calendar.HOUR_OF_DAY, hr); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
            long t = c.getTimeInMillis();
            if (t <= now && t > lastT) lastT = t;
            if (t > now && t < nextT) nextT = t;
        }
        return new long[]{lastT, nextT};
    }
    private String hourLabel(long t) {
        return new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a", Locale.getDefault()).format(new Date(t));
    }
    private void summaryCard(List<StatusBarNotification> items, NotifListener nl, long[] slot) {
        boolean open = openGroups.contains("__digest__");
        LinearLayout c = card(); c.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x403b82f6, 0x208e5ad6}); g.setCornerRadius(dp(22)); c.setBackground(g);
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL);
        b.addView(text("Resumen de las " + hourLabel(slot[0]), 16, FG, true));
        LinkedHashMap<String, Integer> apps = new LinkedHashMap<>();
        for (StatusBarNotification s : items) apps.merge(s.getPackageName(), 1, Integer::sum);
        StringBuilder sub = new StringBuilder(items.size() + (items.size() == 1 ? " notificación · " : " notificaciones · "));
        int k = 0; for (String pkg : apps.keySet()) { if (k++ > 0) sub.append(", "); if (k > 3) { sub.append("…"); break; } sub.append(appName(pkg)); }
        TextView st = text(sub, 13, MUTED, false); st.setSingleLine(true); st.setEllipsize(TextUtils.TruncateAt.END);
        b.addView(st);
        r.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout icons = new LinearLayout(this);
        int shown = 0;
        for (String pkg : apps.keySet()) {
            if (shown++ >= 4) break;
            ImageView iv = new ImageView(this); Drawable d = appIcon(pkg); if (d != null) iv.setImageDrawable(d);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(24), dp(24)); lp.leftMargin = dp(-6); icons.addView(iv, lp);
        }
        r.addView(icons);
        c.addView(r);
        c.setOnClickListener(v -> { if (open) openGroups.remove("__digest__"); else openGroups.add("__digest__"); build(); });
        if (open) {
            LinearLayout tools = new LinearLayout(this); tools.setPadding(0, dp(6), 0, 0);
            actionChip(tools, "Borrar resumen", acc, () -> dismissAll(items));
            c.addView(tools);
            stacks(items, nl, false);
        }
    }
    private void heldPill(List<StatusBarNotification> items, NotifListener nl, long[] slot) {
        boolean open = openGroups.contains("__held__");
        TextView t = text("⏳  " + items.size() + " esperan al resumen de las " + hourLabel(slot[1]) + (open ? "  ▴" : "  ▾"), 13, MUTED, true);
        t.setPadding(dp(14), dp(8), dp(14), dp(8)); t.setBackground(solid(0x14ffffff, 16));
        t.setOnClickListener(v -> { if (open) openGroups.remove("__held__"); else openGroups.add("__held__"); build(); });
        LinearLayout w = new LinearLayout(this); w.setPadding(0, dp(10), 0, 0); w.addView(t);
        col.addView(w);
        if (open) stacks(items, nl, true);
    }

    // ---------- conversations: mute, "no lo vi" ----------
    static String convoKey(StatusBarNotification s) {
        Notification n = s.getNotification();
        String id = Build.VERSION.SDK_INT >= 26 ? n.getShortcutId() : null;
        if (id == null) { CharSequence ct = n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE); if (ct != null) id = ct.toString(); }
        if (id == null) { CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE); id = t == null ? s.getKey() : t.toString(); }
        return s.getPackageName() + "|" + id;
    }
    private JSONObject mutedConvos() {
        try { return new JSONObject(prefs().getString("mutedConvos", "{}")); } catch (Exception e) { return new JSONObject(); }
    }
    private void muteConvo(StatusBarNotification s, long ms, String label) {
        try {
            JSONObject o = mutedConvos(), out = new JSONObject();
            long now = System.currentTimeMillis();
            for (Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); if (o.optLong(k) > now) out.put(k, o.optLong(k)); }
            out.put(convoKey(s), now + ms);
            prefs().edit().putString("mutedConvos", out.toString()).apply();
            Toast.makeText(this, "Chat silenciado en el panel " + label, Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) {}
    }
    private void markUnseen(StatusBarNotification s) {
        Set<String> u = new HashSet<>(prefs().getStringSet("unseenKeys", Collections.emptySet()));
        u.add(s.getKey());
        prefs().edit().putStringSet("unseenKeys", u).apply();
        Toast.makeText(this, "Se queda en «Nuevas» hasta que la abras o la borres", Toast.LENGTH_SHORT).show();
    }

    // ---------- quick notes ----------
    static final String NOTE_KEY = "__note__";
    // ---------- screenshot drawer ----------
    private final HashMap<Long, Bitmap> shotThumbs = new HashMap<>();
    private final Set<Long> shotLoading = new HashSet<>();
    /** Swiped down (on its way to the trash): hidden at once, before MediaStore catches up. */
    private final Set<Long> shotGone = new HashSet<>();
    /** A thumbnail is being dragged: the panel must not treat it as "swipe up to close". */
    private boolean childGesture;
    /** Drag a screenshot down = trash (recoverable 30 days), up = keep it (leaves the drawer), tap = view. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void shotGesture(View item, View iv, long id, android.net.Uri u) {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        iv.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; boolean drag, moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX(); sy = e.getRawY(); drag = moved = false; childGesture = true;
                        item.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).setInterpolator(EMPH_IN).start();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!drag && (Math.abs(dx) > slop || Math.abs(dy) > slop)) moved = true;
                        if (!drag && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx)) { drag = true; v.getParent().requestDisallowInterceptTouchEvent(true); }
                        if (!drag && moved) { item.animate().scaleX(1f).scaleY(1f).setDuration(120).start(); return false; } // sideways: let the row scroll
                        if (drag) {
                            item.setTranslationY(dy);
                            item.setAlpha(1f - Math.min(0.7f, Math.abs(dy) / dp(220)));
                            float k = 1f - Math.min(0.15f, Math.abs(dy) / dp(900)); item.setScaleX(k); item.setScaleY(k);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (drag && dy > dp(70)) { // ↓ borrar
                            performHapticFeedbackSafe();
                            shotGone.add(id); shotThumbs.remove(id);
                            item.animate().translationY(dp(260)).alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(260).setInterpolator(EMPH_OUT)
                                .withEndAction(() -> {
                                    // With «manage media» Android trashes it without asking, so the panel can stay open;
                                    // otherwise its confirmation would be hidden under the panel.
                                    boolean silent = Build.VERSION.SDK_INT >= 31 && android.provider.MediaStore.canManageMedia(PanelService.this);
                                    quietUntil = SystemClock.uptimeMillis() + 2500;
                                    if (!silent) hide();
                                    startActivity(new Intent(PanelService.this, ShotTrashActivity.class).setData(u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                                    if (silent) build();
                                }).start();
                        } else if (drag && dy < -dp(70)) { // ↑ guardar
                            performHapticFeedbackSafe();
                            Set<String> k = new HashSet<>(prefs().getStringSet("shotsKept", Collections.emptySet())); k.add(String.valueOf(id));
                            prefs().edit().putStringSet("shotsKept", k).apply();
                            item.animate().translationY(-dp(220)).alpha(0f).setDuration(240).setInterpolator(EMPH_OUT).withEndAction(PanelService.this::build).start();
                            Toast.makeText(PanelService.this, "Guardada", Toast.LENGTH_SHORT).show();
                        } else {
                            item.animate().translationY(0).alpha(1f).scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
                            if (!moved && e.getActionMasked() == MotionEvent.ACTION_UP)
                                open(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                        }
                        return true;
                }
                return false;
            }
        });
    }
    private android.database.ContentObserver shotObs;
    static boolean canReadImages(Context c) {
        return c.checkSelfPermission(Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE") == PackageManager.PERMISSION_GRANTED;
    }
    /** Screenshots from the last 24 h (newer than the last ✕), newest first, at most 6. */
    private List<Long> recentShots() {
        List<Long> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT < 29 || !canReadImages(this)) return out;
        long since = Math.max(System.currentTimeMillis() / 1000 - 24 * 3600, prefs().getLong("shotsClearedAt", 0));
        String sel = android.provider.MediaStore.Images.Media.DATE_ADDED + ">? AND (" + android.provider.MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? OR "
            + android.provider.MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?)";
        try (android.database.Cursor c = getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{android.provider.MediaStore.Images.Media._ID}, sel, new String[]{String.valueOf(since), "%Screenshot%", "Screenshot%"},
                android.provider.MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            Set<String> kept = prefs().getStringSet("shotsKept", Collections.emptySet());
            while (c != null && c.moveToNext() && out.size() < 6) { long id = c.getLong(0); if (!shotGone.contains(id) && !kept.contains(String.valueOf(id))) out.add(id); }
        } catch (Exception ignored) {}
        return out;
    }
    private static android.net.Uri shotUri(long id) { return android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id); }
    /** «📸 Capturas»: recent screenshots — tap to view, share, or send to the trash (recoverable for 30 days). */
    private void screenshots() {
        if (!prefs().getBoolean("showShots", false)) return; // off by default
        List<Long> ids = recentShots();
        if (ids.isEmpty()) return;
        LinearLayout c = card(); c.setPadding(dp(12), dp(8), dp(6), dp(10));
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("📸  Capturas", 14, FG, true));
        titles.addView(text("Arrastra ↓ para borrar · ↑ para guardar", 11.5f, MUTED, false));
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = text("✕", 15, MUTED, false); x.setGravity(Gravity.CENTER);
        x.setOnClickListener(v -> { prefs().edit().putLong("shotsClearedAt", System.currentTimeMillis() / 1000).apply(); build(); });
        top.addView(x, new LinearLayout.LayoutParams(dp(36), dp(32)));
        c.addView(top);
        LinearLayout row = new LinearLayout(this); row.setPadding(0, dp(6), 0, 0);
        for (long id : ids) {
            android.net.Uri u = shotUri(id);
            LinearLayout it = new LinearLayout(this); it.setOrientation(LinearLayout.VERTICAL); it.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(solid(0x22ffffff, 12)); round(iv, 12);
            Bitmap b = shotThumbs.get(id);
            if (b != null) iv.setImageBitmap(b);
            else if (shotLoading.add(id)) new Thread(() -> {
                Bitmap t = null;
                try { t = getContentResolver().loadThumbnail(u, new android.util.Size(270, 600), null); } catch (Exception ignored) {}
                Bitmap tt = t;
                h.post(() -> { shotLoading.remove(id); if (tt != null) { shotThumbs.put(id, tt); changed(); } });
            }).start();
            shotGesture(it, iv, id, u);
            it.addView(iv, new LinearLayout.LayoutParams(dp(78), dp(150)));
            LinearLayout acts = new LinearLayout(this); acts.setGravity(Gravity.CENTER); acts.setPadding(0, dp(6), 0, 0);
            TextView sh = text("↗ Compartir", 11.5f, FG, true); sh.setGravity(Gravity.CENTER); sh.setBackground(solid(0x1fffffff, 14));
            sh.setOnClickListener(v -> {
                Intent send = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                open(Intent.createChooser(send, "Compartir captura").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            });
            pressable(sh, 0.9f);
            acts.addView(sh, new LinearLayout.LayoutParams(dp(78), dp(30)));
            it.addView(acts);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(-2, -2); il.rightMargin = dp(10);
            row.addView(it, il);
        }
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(row);
        c.addView(hs);
    }
    /** After the trash dialog: reopen the panel where you were. */
    static void reopenSoon() { PanelService s = instance; if (s != null) s.h.postDelayed(() -> s.show(false), 350); }

    /** Adds a pinned note (from «📌 Fijar» in any app) and refreshes the panel and home widget. */
    static void addNote(Context c, String text) {
        SharedPreferences p = c.getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
        JSONArray a; try { a = new JSONArray(p.getString("notes", "[]")); } catch (Exception e) { a = new JSONArray(); }
        a.put(text); p.edit().putString("notes", a.toString()).apply();
        changed(); islandChanged();
    }
    static void removeNote(Context c, String text) {
        SharedPreferences p = c.getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
        JSONArray a, out = new JSONArray(); try { a = new JSONArray(p.getString("notes", "[]")); } catch (Exception e) { return; }
        boolean done = false;
        for (int k = 0; k < a.length(); k++) { String x = a.optString(k); if (!done && x.equals(text)) { done = true; continue; } out.put(x); }
        p.edit().putString("notes", out.toString()).apply();
        changed(); islandChanged();
    }
    private JSONArray notesList() { try { return new JSONArray(prefs().getString("notes", "[]")); } catch (Exception e) { return new JSONArray(); } }
    private void notes() {
        JSONArray a = notesList();
        for (int i = 0; i < a.length(); i++) {
            final int idx = i;
            LinearLayout c = card(); c.setOrientation(LinearLayout.HORIZONTAL); c.setGravity(Gravity.CENTER_VERTICAL);
            c.setPadding(dp(14), dp(10), dp(6), dp(10));
            GradientDrawable g = solid(0x33f6e27f, 18); c.setBackground(g);
            c.addView(text("📌", 16, FG, false));
            TextView t = text(a.optString(i), 14.5f, FG, false); t.setPadding(dp(10), 0, dp(6), 0);
            c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            TextView x = text("✕", 15, MUTED, false); x.setGravity(Gravity.CENTER);
            x.setOnClickListener(v -> {
                JSONArray b = notesList(), out = new JSONArray();
                for (int k = 0; k < b.length(); k++) if (k != idx) out.put(b.optString(k));
                prefs().edit().putString("notes", out.toString()).apply(); build();
            });
            c.addView(x, new LinearLayout.LayoutParams(dp(36), dp(36)));
            c.setOnLongClickListener(v -> {
                ClipboardManager cm = getSystemService(ClipboardManager.class);
                cm.setPrimaryClip(ClipData.newPlainText("Nota", a.optString(idx)));
                Toast.makeText(this, "Nota copiada", Toast.LENGTH_SHORT).show(); return true;
            });
        }
        if (NOTE_KEY.equals(replyKey)) {
            LinearLayout c = card(); c.setOrientation(LinearLayout.HORIZONTAL); c.setGravity(Gravity.CENTER_VERTICAL); c.setPadding(dp(10), dp(8), dp(6), dp(8));
            c.setBackground(solid(0x33f6e27f, 18));
            EditText et = new EditText(this); et.setHint("Escribe una nota…"); et.setHintTextColor(T(MUTED)); et.setTextColor(T(FG)); et.setTextSize(15);
            et.setBackground(null); et.setMaxLines(4);
            c.addView(et, new LinearLayout.LayoutParams(0, -2, 1));
            TextView ok = text("✓", 20, onAcc, true); ok.setGravity(Gravity.CENTER);
            GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(acc); ok.setBackground(d);
            ok.setOnClickListener(v -> {
                String msg = et.getText().toString().trim();
                if (!msg.isEmpty()) { JSONArray b = notesList(); b.put(msg); prefs().edit().putString("notes", b.toString()).apply(); }
                replyKey = null; build();
            });
            c.addView(ok, new LinearLayout.LayoutParams(dp(40), dp(40)));
            TextView cancel = text("✕", 16, MUTED, false); cancel.setGravity(Gravity.CENTER);
            cancel.setOnClickListener(v -> { replyKey = null; build(); });
            c.addView(cancel, new LinearLayout.LayoutParams(dp(34), dp(40)));
            et.requestFocus();
            h.postDelayed(() -> {
                android.view.inputmethod.InputMethodManager im = getSystemService(android.view.inputmethod.InputMethodManager.class);
                if (im != null) im.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }, 150);
        }
    }

    // ---------- Bluetooth accessories battery ----------
    /** "🎧 Buds 80%" for connected devices that report battery (needs Nearby devices permission on Android 12+). */
    private String btBatteries() {
        if (!prefs().getBoolean("btBattery", true)) return null;
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != PackageManager.PERMISSION_GRANTED) return null;
        try {
            BluetoothManager bm = getSystemService(BluetoothManager.class);
            BluetoothAdapter ba = bm == null ? null : bm.getAdapter();
            if (ba == null || !ba.isEnabled()) return null;
            StringBuilder b = new StringBuilder();
            for (android.bluetooth.BluetoothDevice d : ba.getBondedDevices()) {
                boolean conn = (Boolean) d.getClass().getMethod("isConnected").invoke(d);
                if (!conn) continue;
                int lvl = (Integer) d.getClass().getMethod("getBatteryLevel").invoke(d);
                if (lvl < 0) continue;
                int cls = d.getBluetoothClass() == null ? 0 : d.getBluetoothClass().getMajorDeviceClass();
                String ic = cls == android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO ? "🎧" : cls == android.bluetooth.BluetoothClass.Device.Major.WEARABLE ? "⌚" : "🔵";
                String name = d.getName() == null ? "Bluetooth" : d.getName();
                if (name.length() > 14) name = name.substring(0, 13) + "…";
                if (b.length() > 0) b.append("   ");
                b.append(ic).append(' ').append(name).append(' ').append(lvl).append('%');
            }
            return b.length() == 0 ? null : b.toString();
        } catch (Throwable t) { return null; }
    }

    private TextView pill(String label, int color) {
        TextView t = text(label, 13, color, true); t.setPadding(dp(14), dp(7), dp(14), dp(7));
        t.setBackground(solid(0x1fffffff, 16));
        pressable(t, 0.92f);
        return t;
    }

    /** Uppercase section title with its own "Borrar" pill on the right (Chronotif style). */
    private void section(String title, List<StatusBarNotification> items, NotifListener nl) {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(6), dp(16), 0, dp(2));
        TextView t = text(title, 12, MUTED, true); t.setLetterSpacing(0.08f);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        boolean any = false; for (StatusBarNotification s : items) if (s.isClearable()) { any = true; break; }
        if (any) {
            TextView c = pill("Borrar", FG); c.setTextSize(12); c.setPadding(dp(12), dp(4), dp(12), dp(4));
            c.setOnClickListener(v -> dismissAll(items));
            r.addView(c);
        }
        col.addView(r);
    }

    /**
     * Newest first. Neighbouring cards from one app within the grouping window fold into a stack,
     * so an older one never sits above a newer one from another app.
     */
    /** Grouping you decide: general rule (off / bursts / all of an app together) + per-app exceptions. */
    private boolean groups(String pkg) {
        if (prefs().getStringSet("noGroupApps", Collections.emptySet()).contains(pkg)) return false;
        return prefs().getInt("groupMode", 2) != 0 || prefs().getStringSet("groupApps", Collections.emptySet()).contains(pkg);
    }
    private boolean groupsAll(String pkg) {
        return groups(pkg) && (prefs().getInt("groupMode", 2) == 2 || prefs().getStringSet("groupApps", Collections.emptySet()).contains(pkg));
    }
    private void setGroup(String pkg, boolean on) {
        Set<String> no = new HashSet<>(prefs().getStringSet("noGroupApps", Collections.emptySet()));
        Set<String> yes = new HashSet<>(prefs().getStringSet("groupApps", Collections.emptySet()));
        no.remove(pkg); yes.remove(pkg); (on ? yes : no).add(pkg);
        prefs().edit().putStringSet("noGroupApps", no).putStringSet("groupApps", yes).apply();
    }
    private void stacks(List<StatusBarNotification> items, NotifListener nl, boolean dim) {
        long window = prefs().getInt("stackMin", 30) * 60_000L;
        // "All together" apps: pull every notification of that app up next to its newest one.
        List<StatusBarNotification> ordered = new ArrayList<>();
        Set<String> placed = new HashSet<>();
        for (StatusBarNotification x : items) {
            String pk = x.getPackageName();
            if (!groupsAll(pk)) { ordered.add(x); continue; }
            if (!placed.add(pk)) continue;
            for (StatusBarNotification y : items) if (y.getPackageName().equals(pk)) ordered.add(y);
        }
        items = ordered;
        for (int i = 0; i < items.size(); ) {
            StatusBarNotification top = items.get(i);
            String tp = top.getPackageName();
            int j = i + 1;
            while (j < items.size() && items.get(j).getPackageName().equals(tp) && groups(tp)
                && (groupsAll(tp) || top.getPostTime() - items.get(j).getPostTime() <= window)) j++;
            List<StatusBarNotification> stack = new ArrayList<>(items.subList(i, j));
            String key = top.getKey();
            boolean open = stack.size() == 1 || openGroups.contains(key) || prefs().getInt("listMode", 0) == 1;
            LinearLayout group = new LinearLayout(this); group.setOrientation(LinearLayout.VERTICAL);
            if (dim) group.setAlpha(0.72f);
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2); glp.topMargin = dp(8);
            group.setTag(key);
            col.addView(group, glp);
            boolean huawei = !open && prefs().getInt("stackStyle", 1) == 1;
            if (huawei) { group.addView(stackCard(stack, key, nl)); i = j; continue; }
            if (open && stack.size() > 1 && prefs().getInt("listMode", 0) == 0) {
                LinearLayout gh = new LinearLayout(this); gh.setGravity(Gravity.CENTER_VERTICAL); gh.setPadding(dp(12), 0, 0, dp(4));
                gh.addView(text(appName(tp) + "  ·  " + stack.size(), 13, MUTED, true), new LinearLayout.LayoutParams(0, -2, 1));
                TextView del = text("Borrar", 12, MUTED, true); del.setPadding(dp(12), dp(6), dp(12), dp(6));
                del.setOnClickListener(v -> dismissAll(stack)); gh.addView(del);
                FrameLayout cb = new FrameLayout(this); cb.setBackground(solid(0x1fffffff, 16));
                cb.addView(icon(R.drawable.qs_collapse, FG, 20), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
                cb.setOnClickListener(v -> { openGroups.remove(key); build(); });
                gh.addView(cb, new LinearLayout.LayoutParams(dp(32), dp(32)));
                group.addView(gh);
            }
            for (int k = 0; k < (open ? stack.size() : 1); k++) {
                View card = item(stack.get(k), nl, dim, open ? 0 : stack.size() - 1);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); if (k > 0) lp.topMargin = dp(4);
                group.addView(card, lp);
            }
            if (stack.size() > 1 && prefs().getInt("listMode", 0) == 0) {
                if (!open) {
                    // Two thin "cards behind" so it reads as a pile.
                    for (int g = 1; g <= Math.min(2, stack.size() - 1); g++) {
                        View ghost = new View(this);
                        GradientDrawable gd = new GradientDrawable(); gd.setColor(g == 1 ? 0x17ffffff : 0x0dffffff);
                        float r = dp(14); gd.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r}); ghost.setBackground(gd);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(6)); lp.leftMargin = lp.rightMargin = dp(10 * g);
                        group.addView(ghost, lp);
                    }
                }
                TextView more = text(open ? "Mostrar menos" : "+" + (stack.size() - 1) + " más de " + appName(top.getPackageName()), 12, acc, true);
                more.setPadding(dp(14), dp(6), dp(14), dp(2));
                more.setOnClickListener(v -> { if (openGroups.contains(key)) openGroups.remove(key); else openGroups.add(key); build(); });
                if (!open) group.addView(more);
            }
            i = j;
        }
    }

    /** Huawei/EMUI-style pile: one card «WhatsApp · 4 mensajes de 2 chats · hace 1 min ⌄» with one line per notification. Tap = open the pile. */
    private View stackCard(List<StatusBarNotification> stack, String key, NotifListener nl) {
        StatusBarNotification top = stack.get(0);
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(solid(cardBg, 20)); card.setPadding(dp(14), dp(11), dp(14), dp(12));
        LinearLayout hd = new LinearLayout(this); hd.setGravity(Gravity.CENTER_VERTICAL); hd.setPadding(0, 0, 0, dp(6));
        ImageView ai = new ImageView(this); Drawable aic = appIcon(top.getPackageName()); if (aic != null) ai.setImageDrawable(aic);
        hd.addView(ai, new LinearLayout.LayoutParams(dp(18), dp(18)));
        Set<String> chats = new LinkedHashSet<>();
        for (StatusBarNotification x : stack) { CharSequence t = x.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE); chats.add(t == null ? "" : t.toString()); }
        String count = stack.size() + " " + (stack.size() == 1 ? "notificación" : "notificaciones");
        if (chats.size() > 1 && chats.size() < stack.size()) count = stack.size() + " mensajes de " + chats.size() + " chats";
        TextView an = text(appName(top.getPackageName()) + "  ·  " + count + "  ·  " + ago(top.getPostTime()), 12.5f, MUTED, false);
        an.setPadding(dp(8), 0, 0, 0); an.setSingleLine(true); an.setEllipsize(TextUtils.TruncateAt.END);
        hd.addView(an, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout ex = new FrameLayout(this); ex.setBackground(solid(0x14ffffff, 14));
        ex.addView(icon(R.drawable.qs_expand, MUTED, 20), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        LinearLayout.LayoutParams exl = new LinearLayout.LayoutParams(dp(28), dp(28)); exl.topMargin = -dp(4); exl.bottomMargin = -dp(4);
        hd.addView(ex, exl);
        card.addView(hd);
        int shown = 0;
        for (StatusBarNotification x : stack) {
            if (shown == 4) break;
            Bundle e = x.getNotification().extras;
            CharSequence t = e.getCharSequence(Notification.EXTRA_TITLE), b = e.getCharSequence(Notification.EXTRA_TEXT);
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
            if (t != null) { sb.append(t); sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, sb.length(), 0); sb.append("  "); }
            if (b != null) sb.append(b.toString().replace('\n', ' '));
            TextView line = text(sb, 14, FG, false); line.setSingleLine(true); line.setEllipsize(TextUtils.TruncateAt.END); line.setPadding(dp(2), dp(3), 0, dp(3));
            card.addView(line);
            shown++;
        }
        if (stack.size() > shown) { TextView m = text("+" + (stack.size() - shown) + " más", 12, MUTED, false); m.setPadding(dp(2), dp(3), 0, 0); card.addView(m); }
        boolean any = false; for (StatusBarNotification x : stack) if (x.isClearable()) { any = true; break; }
        // Swipe sideways = dismiss the whole pile (with Deshacer), tap = open it, hold = preview the newest.
        swipeable(card, () -> { openGroups.add(key); build(); }, () -> preview(top, nl), dir -> dismissAll(stack), any);
        return card;
    }

    /** Downloads, navigation, services, connected devices: folded behind an "N en curso" pill. */
    private void runningPill(List<StatusBarNotification> running, NotifListener nl) {
        TextView pill = text((runningOpen ? "▴  " : "▾  ") + running.size() + " en curso", 13, FG, true);
        pill.setPadding(dp(16), dp(8), dp(16), dp(8)); pill.setBackground(solid(0x1fffffff, 18));
        pill.setOnClickListener(v -> { runningOpen = !runningOpen; build(); });
        LinearLayout wrap = new LinearLayout(this); wrap.setGravity(Gravity.CENTER); wrap.setPadding(0, dp(14), 0, 0);
        wrap.addView(pill); col.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
        if (runningOpen) for (StatusBarNotification s : running) {
            View v = item(s, nl, true, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(6);
            v.setAlpha(0.85f); col.addView(v, lp);
        }
    }

    /** Ongoing call on top, with its own buttons (answer / hang up / speaker…). */
    private void callCard(StatusBarNotification s) {
        Notification n = s.getNotification();
        LinearLayout c = card(); c.setPadding(dp(16), dp(12), dp(12), dp(12));
        GradientDrawable g = glass(24); g.setColors(new int[]{0x4d4caf7a, 0x264caf7a}); c.setBackground(g);
        c.addView(text("📞  " + appName(s.getPackageName()), 12, acc, true));
        CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE), x = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        if (t != null) c.addView(text(t, 17, FG, true));
        if (x != null) c.addView(text(x, 13, MUTED, false));
        if (n.actions != null) {
            LinearLayout acts = new LinearLayout(this);
            for (Notification.Action a : n.actions) if (a.title != null) actionChip(acts, a.title.toString(), FG, () -> send(a.actionIntent));
            c.addView(acts);
        }
        c.setOnClickListener(v -> { send(n.contentIntent); hide(); });
    }

    // ---------- dismiss with undo ----------
    private void dismiss(StatusBarNotification s) {
        pendingGone.add(s.getKey());
        if (!s.isClearable()) pendingHide.add(s.getKey());
        showUndo(pendingGone.size() == 1 ? "Notificación descartada" : pendingGone.size() + " descartadas");
        build();
    }
    private void dismissAll(List<StatusBarNotification> items) {
        int n = 0;
        for (StatusBarNotification s : items) { pendingGone.add(s.getKey()); if (!s.isClearable()) pendingHide.add(s.getKey()); n++; }
        if (n == 0) return;
        // Cascade out the visible cards, then rebuild.
        int delay = 0;
        for (int i = 0; i < col.getChildCount(); i++) {
            View v = col.getChildAt(i);
            if (v.getTag() instanceof String && pendingGone.contains((String) v.getTag())) {
                v.animate().translationX(v.getWidth()).alpha(0f).setStartDelay(delay).setDuration(160).start();
                delay += 30;
            }
        }
        showUndo(pendingGone.size() + (pendingGone.size() == 1 ? " descartada" : " descartadas"));
        h.postDelayed(this::build, Math.min(500, delay + 180));
    }
    private void showUndo(String msg) {
        if (panel == null) { commitPending(); return; }
        if (snack != null) panel.removeView(snack);
        LinearLayout bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(18), dp(4), dp(6), dp(4)); bar.setBackground(solid(0xf2263241, 18)); bar.setClickable(true);
        bar.addView(text(msg, 14, FG, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView undo = text("Deshacer", 14, acc, true); undo.setPadding(dp(14), dp(12), dp(14), dp(12));
        undo.setOnClickListener(v -> { h.removeCallbacks(commit); pendingGone.clear(); pendingHide.clear(); hideSnack(); build(); });
        bar.addView(undo);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM); lp.leftMargin = lp.rightMargin = dp(16); lp.bottomMargin = dp(28);
        panel.addView(bar, lp);
        bar.setTranslationY(dp(80)); bar.animate().translationY(0).setDuration(180).start();
        snack = bar;
        h.removeCallbacks(commit); h.postDelayed(commit, 4000);
    }
    private void hideSnack() {
        View s = snack; snack = null;
        if (s != null && panel != null) { FrameLayout p = panel; s.animate().alpha(0f).setDuration(150).withEndAction(() -> p.removeView(s)).start(); }
    }
    private void commitPending() {
        h.removeCallbacks(commit);
        NotifListener nl = NotifListener.instance;
        Set<String> hid = new HashSet<>(prefs().getStringSet("hiddenNotifs", Collections.emptySet()));
        int before = hid.size();
        for (String k : pendingGone) {
            if (pendingHide.contains(k)) { hid.add(k); continue; } // the system won't let it go: hide it in Luma
            if (nl != null) try { nl.cancelNotification(k); } catch (Exception ignored) {}
        }
        if (hid.size() != before) prefs().edit().putStringSet("hiddenNotifs", hid).apply();
        pendingGone.clear(); pendingHide.clear();
        hideSnack();
    }
    private void snooze(StatusBarNotification s, long ms, String label) {
        NotifListener nl = NotifListener.instance;
        if (nl == null) return;
        try { nl.snoozeNotification(s.getKey(), ms); Toast.makeText(this, "Pospuesta " + label, Toast.LENGTH_SHORT).show(); }
        catch (Exception e) { Toast.makeText(this, "No se pudo posponer", Toast.LENGTH_SHORT).show(); }
        h.postDelayed(this::build, 250);
    }
    private void muteApp(String pkg) {
        Set<String> m = new HashSet<>(prefs().getStringSet("mutedApps", Collections.emptySet()));
        m.add(pkg);
        prefs().edit().putStringSet("mutedApps", m).apply();
        Toast.makeText(this, appName(pkg) + " oculta del panel · puedes mostrarla en Personalizar", Toast.LENGTH_LONG).show();
    }

    // ---------- overlays (preview, history) ----------
    private LinearLayout sheet() {
        FrameLayout ov = new FrameLayout(this); ov.setBackgroundColor(0xa6000000);
        ov.setOnClickListener(v -> closePreview());
        ScrollView sv = new ScrollView(this);
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setClickable(true);
        GradientDrawable g = glass(26); g.setColors(new int[]{0xf51d2a37, 0xf5141d27}); c.setBackground(g);
        c.setPadding(dp(18), dp(16), dp(18), dp(14));
        sv.addView(c);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER); lp.leftMargin = lp.rightMargin = dp(16); lp.topMargin = lp.bottomMargin = dp(40);
        ov.addView(sv, lp);
        panel.addView(ov, new FrameLayout.LayoutParams(-1, -1));
        preview = ov;
        ov.setAlpha(0f); sv.setScaleX(0.94f); sv.setScaleY(0.94f);
        ov.animate().alpha(1f).setDuration(150).start();
        sv.animate().scaleX(1f).scaleY(1f).setDuration(180).start();
        return c;
    }

    private void preview(StatusBarNotification s, NotifListener nl) {
        if (panel == null) return;
        Notification n = s.getNotification(); Bundle x = n.extras;
        LinearLayout c = sheet();
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(appBadge(s, 28));
        TextView an = text("  " + appName(s.getPackageName()) + "  ·  " + ago(s.getPostTime()), 13, acc, true);
        head.addView(an);
        c.addView(head);
        CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
        if (title != null) { TextView t = text(title, 19, FG, true); t.setPadding(0, dp(8), 0, dp(4)); c.addView(t); }
        android.os.Parcelable[] msgs = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0) {
            for (int k = Math.max(0, msgs.length - 10); k < msgs.length; k++) {
                if (!(msgs[k] instanceof Bundle)) continue;
                Bundle m = (Bundle) msgs[k];
                CharSequence who = m.getCharSequence("sender");
                if (who == null && Build.VERSION.SDK_INT >= 28) {
                    android.app.Person per = m.getParcelable("sender_person");
                    if (per != null) who = per.getName();
                }
                LinearLayout bubble = new LinearLayout(this); bubble.setOrientation(LinearLayout.VERTICAL);
                bubble.setPadding(dp(12), dp(8), dp(12), dp(8));
                bubble.setBackground(solid(0x1fffffff, 14));
                if (who != null) bubble.addView(text(who, 12, acc, true));
                CharSequence body = m.getCharSequence("text");
                if (body != null) bubble.addView(text(body, 15, FG, false));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.topMargin = dp(6); c.addView(bubble, lp);
            }
        } else {
            CharSequence body = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
            if (body == null) body = x.getCharSequence(Notification.EXTRA_TEXT);
            if (body != null) c.addView(text(body, 15, 0xffdde6ec, false));
        }
        Object o = x.get(Notification.EXTRA_PICTURE);
        if (o instanceof Bitmap) {
            ImageView iv = new ImageView(this); iv.setImageBitmap((Bitmap) o); iv.setAdjustViewBounds(true);
            round(iv, 14);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10); c.addView(iv, lp);
        }
        LinearLayout acts = new LinearLayout(this); acts.setPadding(0, dp(8), 0, 0);
        Notification.Action reply = replyAction(n);
        if (reply != null) actionChip(acts, "↩ Responder", acc, () -> { closePreview(); replyKey = s.getKey(); build(); });
        if (n.actions != null) for (Notification.Action a : n.actions) {
            if (a == reply || a.title == null) continue;
            actionChip(acts, a.title.toString(), acc, () -> { send(a.actionIntent); closePreview(); });
        }
        if (acts.getChildCount() > 0) { HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(acts); c.addView(hs); }

        // Snooze + hide app (Chronotif-style extras).
        LinearLayout more = new LinearLayout(this); more.setPadding(0, dp(6), 0, 0);
        if (s.isClearable()) {
            actionChip(more, "⏰ 15 min", FG, () -> { closePreview(); snooze(s, 15 * 60_000L, "15 min"); });
            actionChip(more, "⏰ 1 h", FG, () -> { closePreview(); snooze(s, 60 * 60_000L, "1 h"); });
            actionChip(more, "⏰ 3 h", FG, () -> { closePreview(); snooze(s, 3 * 60 * 60_000L, "3 h"); });
        }
        String pcode = findCode(title, x.getCharSequence(Notification.EXTRA_BIG_TEXT) != null ? x.getCharSequence(Notification.EXTRA_BIG_TEXT) : x.getCharSequence(Notification.EXTRA_TEXT));
        if (pcode != null) actionChip(more, "📋 Copiar " + pcode, acc, () -> copy(pcode));
        actionChip(more, "⏰ Recordar…", FG, () -> remindMenu(s));
        actionChip(more, "👁 No lo vi", FG, () -> { markUnseen(s); closePreview(); });
        boolean inSum = prefs().getStringSet("summaryApps", Collections.emptySet()).contains(s.getPackageName());
        actionChip(more, inSum ? "🗂 Quitar del resumen" : "🗂 Al resumen", FG, () -> {
            Set<String> m = new HashSet<>(prefs().getStringSet("summaryApps", Collections.emptySet()));
            if (inSum) m.remove(s.getPackageName()); else m.add(s.getPackageName());
            prefs().edit().putStringSet("summaryApps", m).apply();
            Toast.makeText(this, inSum ? appName(s.getPackageName()) + " vuelve a salir al momento" : appName(s.getPackageName()) + " irá al resumen programado", Toast.LENGTH_SHORT).show();
            closePreview();
        });
        if (x.getParcelableArray(Notification.EXTRA_MESSAGES) != null || Notification.CATEGORY_MESSAGE.equals(n.category))
            actionChip(more, "🔕 Silenciar chat 1 h", FG, () -> { muteConvo(s, 3600_000L, "1 h"); closePreview(); });
        actionChip(more, isImportant(s.getPackageName()) ? "☆ Quitar importante" : "⭐ Importante", FG, () -> { toggleImportant(s.getPackageName()); closePreview(); });
        actionChip(more, isPrivate(s.getPackageName()) ? "🔓 Quitar privado" : "🔒 Privado", FG, () -> { togglePrivate(s.getPackageName()); closePreview(); });
        actionChip(more, "🙈 Ocultar esta notificación", FG, () -> {
            Set<String> m = new HashSet<>(prefs().getStringSet("hiddenNotifs", Collections.emptySet()));
            m.add(s.getKey()); prefs().edit().putStringSet("hiddenNotifs", m).apply();
            Toast.makeText(this, "No volverá a salir en Luma Panel (Ajustes › Privacidad para restaurar)", Toast.LENGTH_LONG).show();
            closePreview(); islandChanged();
        });
        actionChip(more, "🙈 Ocultar app", FG, () -> { muteApp(s.getPackageName()); closePreview(); });
        HorizontalScrollView hs2 = new HorizontalScrollView(this); hs2.setHorizontalScrollBarEnabled(false); hs2.addView(more); c.addView(hs2);

        LinearLayout btns = new LinearLayout(this); btns.setGravity(Gravity.END); btns.setPadding(0, dp(12), 0, 0);
        if (s.isClearable()) {
            TextView d = text("Descartar", 15, FG, false); d.setPadding(dp(14), dp(8), dp(14), dp(8));
            d.setOnClickListener(v -> { closePreviewNow(); dismiss(s); });
            btns.addView(d);
        }
        TextView op = text("Abrir", 15, onAcc, true); op.setPadding(dp(18), dp(8), dp(18), dp(8));
        op.setBackground(solid(acc, 18));
        op.setOnClickListener(v -> {
            send(n.contentIntent);
            if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) { try { nl.cancelNotification(s.getKey()); } catch (Exception ignored) {} }
            hide();
        });
        btns.addView(op);
        c.addView(btns);
    }

    /** "Recordar después": the notification comes back as a reminder at the chosen time. */
    private void remindMenu(StatusBarNotification s) {
        closePreviewNow();
        LinearLayout c = sheet();
        c.addView(text("⏰ Recordarme esto…", 19, FG, true));
        CharSequence t = s.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
        if (t != null) { TextView tt = text(t, 14, MUTED, false); tt.setPadding(0, dp(4), 0, dp(8)); c.addView(tt); }
        Calendar ev = Calendar.getInstance(); ev.set(Calendar.HOUR_OF_DAY, 18); ev.set(Calendar.MINUTE, 0); ev.set(Calendar.SECOND, 0);
        if (ev.getTimeInMillis() < System.currentTimeMillis() + 30 * 60_000L) ev.add(Calendar.DAY_OF_YEAR, 1);
        Calendar mo = Calendar.getInstance(); mo.add(Calendar.DAY_OF_YEAR, 1); mo.set(Calendar.HOUR_OF_DAY, 9); mo.set(Calendar.MINUTE, 0); mo.set(Calendar.SECOND, 0);
        String[] labels = {"En 30 minutos", "En 1 hora", "En 3 horas", (ev.get(Calendar.DAY_OF_YEAR) == Calendar.getInstance().get(Calendar.DAY_OF_YEAR) ? "Esta tarde" : "Mañana") + " a las " + hourLabel(ev.getTimeInMillis()), "Mañana a las " + hourLabel(mo.getTimeInMillis())};
        long now = System.currentTimeMillis();
        long[] at = {now + 30 * 60_000L, now + 3600_000L, now + 3 * 3600_000L, ev.getTimeInMillis(), mo.getTimeInMillis()};
        for (int i = 0; i < labels.length; i++) {
            final long when = at[i]; final String lab = labels[i];
            TextView b = text(lab, 16, FG, false); b.setPadding(dp(14), dp(13), dp(14), dp(13)); b.setBackground(solid(0x14ffffff, 14));
            b.setOnClickListener(v -> {
                ReminderReceiver.schedule(this, s, when);
                NotifListener nl = NotifListener.instance;
                if (nl != null && s.isClearable()) { try { nl.cancelNotification(s.getKey()); } catch (Exception ignored) {} }
                Toast.makeText(this, "Te lo recordaré: " + lab.toLowerCase(new Locale("es")), Toast.LENGTH_SHORT).show();
                closePreview();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(6); c.addView(b, lp);
        }
    }

    /** Local history of what arrived, even if already cleared. */
    private void history() {
        if (panel == null) return;
        LinearLayout c = sheet();
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(icon(R.drawable.qs_history, acc, 22));
        TextView t = text("  Historial", 19, FG, true); head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView clear = pill("Vaciar", FG);
        clear.setOnClickListener(v -> { NotifListener.hist(this).edit().remove("h").apply(); closePreview(); });
        head.addView(clear);
        c.addView(head);
        JSONArray a;
        try { a = new JSONArray(NotifListener.hist(this).getString("h", "[]")); } catch (Exception e) { a = new JSONArray(); }
        if (!prefs().getBoolean("history", true)) {
            TextView off = text("El historial está desactivado en Personalizar panel.", 14, MUTED, false); off.setPadding(0, dp(12), 0, 0); c.addView(off);
        } else if (a.length() == 0) {
            TextView none = text("Aún no hay nada. Aquí verás lo que llegue, aunque lo borres.", 14, MUTED, false); none.setPadding(0, dp(12), 0, 0); c.addView(none);
        }
        String lastDay = "";
        SimpleDateFormat day = new SimpleDateFormat("EEEE d 'de' MMMM", new Locale("es"));
        SimpleDateFormat hm = new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a", Locale.getDefault());
        for (int i = 0; i < Math.min(a.length(), 120); i++) {
            JSONObject e = a.optJSONObject(i);
            if (e == null) continue;
            long w = e.optLong("w");
            String d = day.format(new Date(w));
            if (!d.equals(lastDay)) {
                lastDay = d;
                TextView dt = text(d.toUpperCase(new Locale("es")), 11, MUTED, true); dt.setLetterSpacing(0.08f); dt.setPadding(dp(2), dp(14), 0, dp(4));
                c.addView(dt);
            }
            String pkg = e.optString("p");
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(8), dp(8), dp(8), dp(8));
            r.setBackground(solid(0x14ffffff, 14));
            r.addView(letterBox(appName(pkg), appColor(null, pkg), 34));
            LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(dp(10), 0, 0, 0);
            LinearLayout top = new LinearLayout(this);
            TextView tt = text(e.optString("t").isEmpty() ? appName(pkg) : e.optString("t"), 14, FG, true); tt.setSingleLine(true); tt.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
            top.addView(text(hm.format(new Date(w)), 12, MUTED, false));
            b.addView(top);
            boolean priv = isPrivate(pkg);
            if (priv) tt.setText(appName(pkg));
            TextView xx = text(priv ? "🔒 Contenido oculto" : appName(pkg) + (e.optString("x").isEmpty() ? "" : " · " + e.optString("x")), 12, MUTED, false); xx.setMaxLines(2); xx.setEllipsize(TextUtils.TruncateAt.END);
            b.addView(xx);
            r.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
            r.setOnClickListener(v -> { Intent li = getPackageManager().getLaunchIntentForPackage(pkg); if (li != null) open(li); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(4); c.addView(r, lp);
        }
    }

    private void closePreview() {
        if (preview == null || panel == null) { preview = null; return; }
        View v = preview; preview = null;
        v.animate().alpha(0f).setDuration(120).withEndAction(() -> { if (panel != null) panel.removeView(v); build(); }).start();
    }
    private void closePreviewNow() {
        if (preview != null && panel != null) panel.removeView(preview);
        preview = null;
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

    static final String DEFAULT_REPLIES = "👍\nYa voy\nTe llamo luego\nGracias\nOk, perfecto";
    private List<String> quickReplies() {
        List<String> out = new ArrayList<>();
        for (String r : prefs().getString("quickReplies", DEFAULT_REPLIES).split("\n")) if (!r.trim().isEmpty()) out.add(r.trim());
        return out;
    }
    private void sendReply(Notification.Action a, String msg) {
        Intent fill = new Intent();
        Bundle res = new Bundle();
        for (android.app.RemoteInput ri : a.getRemoteInputs()) res.putCharSequence(ri.getResultKey(), msg);
        android.app.RemoteInput.addResultsToIntent(a.getRemoteInputs(), fill, res);
        try { a.actionIntent.send(this, 0, fill); Toast.makeText(this, "Enviado: " + msg, Toast.LENGTH_SHORT).show(); }
        catch (PendingIntent.CanceledException e) { Toast.makeText(this, "No se pudo enviar", Toast.LENGTH_SHORT).show(); }
        replyKey = null;
        h.postDelayed(this::build, 300);
    }
    /**
     * Up to 3 replies that fit the last message: Android's own suggestions (Smart Reply) when the system
     * offers them, the app's suggested choices, else a few Spanish rules (question, greeting, thanks…).
     */
    private List<String> smartReplies(StatusBarNotification s, Notification.Action a) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        try {
            NotifListener nl = NotifListener.instance;
            if (nl != null && Build.VERSION.SDK_INT >= 29) {
                android.service.notification.NotificationListenerService.Ranking rk = new android.service.notification.NotificationListenerService.Ranking();
                if (nl.getCurrentRanking().getRanking(s.getKey(), rk) && rk.getSmartReplies() != null)
                    for (CharSequence q : rk.getSmartReplies()) if (q != null && out.size() < 3) out.add(q.toString());
            }
        } catch (Exception ignored) {}
        if (a.getRemoteInputs() != null) for (android.app.RemoteInput ri : a.getRemoteInputs())
            if (ri.getChoices() != null) for (CharSequence q : ri.getChoices()) if (q != null && out.size() < 3) out.add(q.toString());
        if (out.isEmpty()) {
            Bundle x = s.getNotification().extras;
            CharSequence last = x.getCharSequence(Notification.EXTRA_TEXT);
            android.os.Parcelable[] msgs = x.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) last = ((Bundle) msgs[msgs.length - 1]).getCharSequence("text");
            String m = last == null ? "" : java.text.Normalizer.normalize(last.toString().toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
            if (m.matches("(?s).*\\b(gracias|grax|thank)\\b.*")) { out.add("¡De nada! 😊"); out.add("Con gusto 🙌"); }
            else if (m.matches("(?s).*\\b(feliz cumple|felicidades|felicitaciones)\\b.*")) { out.add("¡Muchas gracias! 🎉"); out.add("¡Gracias! 🥰"); }
            else if (m.matches("(?s).*\\b(donde (estas|andas)|ya vienes|ya llegas|cuanto (te )?falta)\\b.*")) { out.add("Ya voy en camino 🚗"); out.add("Llego en 10 min"); out.add("Ya casi"); }
            else if (m.matches("(?s).*\\b(llamame|me llamas|te llamo|llamada|puedes hablar)\\b.*")) { out.add("Ahora no puedo, te llamo luego"); out.add("Dale, llámame"); }
            else if (m.matches("(?s).*\\b(nos vemos|vamos|quedamos|te parece|puedes)\\b.*\\?.*") || m.contains("?") && m.matches("(?s).*\\b(manana|hoy|luego|a las)\\b.*")) { out.add("Sí, dale 👍"); out.add("No puedo, lo siento"); out.add("¿A qué hora?"); }
            else if (m.contains("?")) { out.add("Sí"); out.add("No"); out.add("Ahora te confirmo"); }
            else if (m.matches("(?s)^\\s*(hola|holi|buenas|buen dia|buenos dias|buenas tardes|buenas noches|que tal|hey)\\b.*")) { out.add("¡Hola! 👋"); out.add("¿Qué tal?"); }
            else if (m.matches("(?s).*\\b(te quiero|te amo|besos)\\b.*")) { out.add("Yo también ❤️"); out.add("😘"); }
        }
        List<String> l = new ArrayList<>(out);
        return l.size() > 3 ? l.subList(0, 3) : l;
    }
    private View replyBox(Notification.Action a, StatusBarNotification sn) {
        LinearLayout outer = new LinearLayout(this); outer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout chips = new LinearLayout(this);
        List<String> smart = smartReplies(sn, a);
        for (String q : smart) actionChip(chips, "✨ " + q, acc, () -> sendReply(a, q));
        for (String q : quickReplies()) if (!smart.contains(q)) actionChip(chips, q, acc, () -> sendReply(a, q));
        if (chips.getChildCount() > 0) { HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(chips); outer.addView(hs); }
        LinearLayout box = new LinearLayout(this); box.setGravity(Gravity.CENTER_VERTICAL); box.setPadding(0, dp(8), 0, dp(2));
        outer.addView(box);
        EditText et = new EditText(this);
        et.setHint("Escribe una respuesta…"); et.setHintTextColor(T(MUTED)); et.setTextColor(T(FG)); et.setTextSize(14);
        et.setBackground(solid(0x1fffffff, 18)); et.setPadding(dp(12), dp(8), dp(12), dp(8)); et.setMaxLines(4);
        box.addView(et, new LinearLayout.LayoutParams(0, -2, 1));
        TextView send = text("➤", 20, onAcc, false); send.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(acc); send.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40)); lp.leftMargin = dp(8); box.addView(send, lp);
        TextView cancel = text("✕", 16, MUTED, false); cancel.setGravity(Gravity.CENTER);
        cancel.setOnClickListener(v -> { replyKey = null; build(); });
        box.addView(cancel, new LinearLayout.LayoutParams(dp(34), dp(40)));
        send.setOnClickListener(v -> {
            String msg = et.getText().toString().trim();
            if (!msg.isEmpty()) sendReply(a, msg);
        });
        et.requestFocus();
        h.postDelayed(() -> {
            android.view.inputmethod.InputMethodManager im = getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (im != null) im.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        }, 150);
        return outer;
    }

    // ---------- card visuals ----------
    /** Rounded coloured square with a letter (history, apps without icon). */
    private View letterBox(String name, int color, int size) {
        TextView t = text(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT), size * 0.42f, 0xffffffff, true);
        t.setGravity(Gravity.CENTER); t.setBackground(solid(color, Math.round(size * 0.3f)));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return t;
    }
    /** App's small icon in white on a rounded square of the app's colour. */
    private View appBadge(StatusBarNotification s, int size) {
        Notification n = s.getNotification();
        FrameLayout f = new FrameLayout(this);
        f.setBackground(solid(appColor(n, s.getPackageName()), Math.round(size * 0.3f)));
        Drawable d = cachedIcon("s:" + s.getKey() + "#" + s.getPostTime(), n.getSmallIcon());
        if (d != null) {
            d.mutate().setTint(0xffffffff);
            ImageView iv = new ImageView(this); iv.setImageDrawable(d);
            int in = Math.round(size * 0.55f);
            f.addView(iv, new FrameLayout.LayoutParams(dp(in), dp(in), Gravity.CENTER));
        } else {
            TextView t = text(appName(s.getPackageName()).substring(0, 1), size * 0.42f, 0xffffffff, true); t.setGravity(Gravity.CENTER);
            f.addView(t, new FrameLayout.LayoutParams(-1, -1));
        }
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return f;
    }
    /**
     * Leading visual: person avatar (large icon) with a small app badge, or the app's coloured square.
     * A count bubble shows stacked/unread messages, like Chronotif's "2" on the avatar.
     */
    private View leading(StatusBarNotification s, int count) {
        Notification n = s.getNotification();
        int size = 42;
        FrameLayout f = new FrameLayout(this);
        Icon large = n.getLargeIcon();
        Drawable ld = cachedIcon("l:" + s.getKey() + "#" + s.getPostTime(), large);
        if (ld != null) {
            ImageView iv = new ImageView(this); iv.setImageDrawable(ld); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            round(iv, -1);
            f.addView(iv, new FrameLayout.LayoutParams(dp(size), dp(size)));
            View badge = appBadge(s, 18);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.BOTTOM | Gravity.END);
            badge.setLayoutParams(blp);
            f.addView(badge);
        } else {
            View b = appBadge(s, size);
            f.addView(b, new FrameLayout.LayoutParams(dp(size), dp(size)));
        }
        if (count < 2) {
            android.os.Parcelable[] msgs = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES);
            count = Math.max(n.number, msgs == null ? 0 : msgs.length);
        }
        if (count >= 2) {
            TextView c = text(count > 99 ? "99+" : String.valueOf(count), 10, 0xffffffff, true);
            c.setGravity(Gravity.CENTER); c.setPadding(dp(4), 0, dp(4), 0); c.setMinWidth(dp(18));
            GradientDrawable cd = solid(0xff3b82f6, 9); cd.setStroke(dp(2), 0xff111820); c.setBackground(cd);
            f.addView(c, new FrameLayout.LayoutParams(-2, dp(18), Gravity.TOP | Gravity.START));
        }
        f.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(size + 4), dp(size + 4));
        f.setLayoutParams(lp);
        return f;
    }

    private View item(StatusBarNotification s, NotifListener nl, boolean dim, int hiddenInStack) {
        Notification n = s.getNotification();
        Bundle x = n.extras;
        boolean big = expanded.contains(s.getKey());
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setTag("n:" + s.getKey());
        GradientDrawable cbg = solid(cardBg, 20);
        if (isImportant(s.getPackageName())) cbg.setStroke(dp(1.5f), acc);
        card.setBackground(cbg);
        card.setPadding(dp(12), dp(11), dp(12), dp(11));
        // Header like One UI / HyperOS: small app icon + app name · time, above the content.
        boolean appHeader = prefs().getBoolean("appHeader", true);
        LinearLayout hd = null;
        if (appHeader) {
            hd = new LinearLayout(this); hd.setGravity(Gravity.CENTER_VERTICAL); hd.setPadding(dp(2), 0, 0, dp(7));
            ImageView ai = new ImageView(this); Drawable aic = appIcon(s.getPackageName()); if (aic != null) ai.setImageDrawable(aic);
            hd.addView(ai, new LinearLayout.LayoutParams(dp(16), dp(16)));
            TextView an = text(appName(s.getPackageName()) + "  ·  " + ago(s.getPostTime()), 12.5f, MUTED, false);
            an.setPadding(dp(7), 0, 0, 0); an.setSingleLine(true); an.setEllipsize(TextUtils.TruncateAt.END);
            hd.addView(an, new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(hd);
        }
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(r);


        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(12), 0, 0, 0);
        CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence txt = x.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence bigTxt = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (big && bigTxt != null) txt = bigTxt;
        if (title == null) { title = appName(s.getPackageName()); }
        boolean hidden = isPrivate(s.getPackageName()) && !revealed.contains(s.getKey());
        String code = hidden ? null : findCode(title, bigTxt != null ? bigTxt : txt);
        if (hidden) { title = appName(s.getPackageName()); txt = "🔒 Contenido oculto · toca ⌄ para ver"; }
        if (hidden || leftIconFor(s)) r.addView(hidden ? appBadge(s, 42) : leading(s, hiddenInStack > 0 ? hiddenInStack + 1 : 0), 0);
        else body.setPadding(dp(2), 0, 0, 0);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView tt = text(title, dim ? 14 : 15, FG, true); tt.setSingleLine(!big); tt.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        if (!appHeader) { TextView when = text(ago(s.getPostTime()), 12, MUTED, false); when.setPadding(dp(8), 0, 0, 0); top.addView(when); }
        body.addView(top);
        android.os.Parcelable[] convo = hidden || big ? null : x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (convo != null && convo.length >= 2 && prefs().getBoolean("convoLines", true)) {
            // Chat: the last few lines of the conversation in one card.
            boolean group = x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false) || x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null;
            int from = Math.max(0, convo.length - 3);
            if (convo.length > 3) { TextView more = text("… " + (convo.length - 3) + " mensajes antes", 11.5f, MUTED, false); more.setPadding(0, dp(2), 0, 0); body.addView(more); }
            for (int k = from; k < convo.length; k++) {
                if (!(convo[k] instanceof Bundle)) continue;
                Bundle m = (Bundle) convo[k];
                CharSequence who = m.getCharSequence("sender");
                if (who == null && Build.VERSION.SDK_INT >= 28) { android.app.Person per = m.getParcelable("sender_person"); if (per != null) who = per.getName(); }
                CharSequence body1 = m.getCharSequence("text");
                if (body1 == null) continue;
                android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder();
                if (group && who != null) {
                    line.append(who).append(": ");
                    line.setSpan(new android.text.style.ForegroundColorSpan(acc), 0, line.length(), 0);
                } else if (who == null) line.append("Tú: ");
                line.append(body1);
                TextView t = text(line, dim ? 12.5f : 13.5f, 0xffc9d5de, false);
                t.setMaxLines(1); t.setEllipsize(TextUtils.TruncateAt.END); t.setPadding(0, dp(2), 0, 0);
                body.addView(t);
            }
            txt = null;
        }
        if (txt != null) {
            TextView t = text(txt, dim ? 12.5f : 13.5f, 0xffc9d5de, false);
            t.setMaxLines(big ? 16 : 1); t.setEllipsize(TextUtils.TruncateAt.END); t.setPadding(0, dp(2), 0, 0);
            body.addView(t);
        }
        r.addView(body, new LinearLayout.LayoutParams(0, -2, 1));

        Notification.Action reply = replyAction(n);
        boolean canExpand = hidden || bigTxt != null || x.get(Notification.EXTRA_PICTURE) != null || (n.actions != null && n.actions.length > 0)
            || (txt != null && txt.length() > 40);
        if (canExpand) {
            FrameLayout chev = new FrameLayout(this);
            FrameLayout dot = new FrameLayout(this); dot.setBackground(solid(0x14ffffff, 14));
            dot.addView(icon(big ? R.drawable.qs_collapse : R.drawable.qs_expand, MUTED, 20), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
            chev.addView(dot, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
            chev.setOnClickListener(v -> {
                if (hidden) { revealed.add(s.getKey()); build(); return; }
                if (big) expanded.remove(s.getKey()); else expanded.add(s.getKey()); build();
            });
            if (hd != null) { // top right, on the app name line
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(40)); lp.topMargin = -dp(10); lp.bottomMargin = -dp(8); lp.rightMargin = -dp(10); hd.addView(chev, lp);
            } else {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(52), dp(56)); lp.leftMargin = -dp(6); lp.rightMargin = -dp(12); r.addView(chev, lp);
            }
        }

        if (big && !hidden) {
            Object o = x.get(Notification.EXTRA_PICTURE);
            if (o instanceof Bitmap) {
                ImageView iv = new ImageView(this); iv.setImageBitmap((Bitmap) o); iv.setAdjustViewBounds(true); iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                round(iv, 12);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(8); card.addView(iv, lp);
            }
            if (!prefs().getBoolean("appHeader", true)) { TextView an = text(appName(s.getPackageName()), 11, MUTED, false); an.setPadding(dp(58), dp(4), 0, 0); card.addView(an); }
        }
        LinearLayout acts = new LinearLayout(this); acts.setPadding(0, dp(8), 0, 0); // buttons start at the card's edge
        if (code != null) actionChip(acts, "📋 Copiar " + code, acc, () -> copy(code));
        if (reply != null && !hidden && !s.getKey().equals(replyKey) && (big || !dim)) {
            actionChip(acts, "↩ Responder", acc, () -> { replyKey = s.getKey(); build(); });
            for (String q : smartReplies(s, reply)) actionChip(acts, q, acc, () -> sendReply(reply, q));
        }
        if (big && !hidden && n.actions != null) for (Notification.Action a : n.actions) {
            if (a == reply || a.title == null) continue;
            actionChip(acts, a.title.toString(), acc, () -> { send(a.actionIntent); h.postDelayed(this::build, 300); });
        }
        if (acts.getChildCount() > 0) {
            HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(acts);
            card.addView(hs);
        }
        if (reply != null && s.getKey().equals(replyKey)) card.addView(replyBox(reply, s));

        Runnable toggleBig = () -> { if (hidden) revealed.add(s.getKey()); else if (big) expanded.remove(s.getKey()); else expanded.add(s.getKey()); build(); };
        Runnable openIt = () -> {
            // Tolerance: a tap anywhere on the right strip (≈ a thumb's width) counts as the ⌄ arrow, never as "open".
            if (canExpand) {
                Rect cr = new Rect(); card.getGlobalVisibleRect(cr);
                if (lastCardDownX > cr.right - dp(100)) { performHapticFeedbackSafe(); toggleBig.run(); return; }
            }
            send(n.contentIntent);
            if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) { try { nl.cancelNotification(s.getKey()); } catch (Exception ignored) {} }
            hide();
        };
        if (s.getKey().equals(optsKey)) card.addView(optionsRow(s));
        int swipeRight = prefs().getInt("swipeRight", 0);
        swipeable(card, openIt, () -> notifSettings(s), dir -> {
            if (dir > 0 && swipeRight == 1 && s.isClearable()) snooze(s, 60 * 60_000L, "1 h");
            else dismiss(s);
        }, true, () -> { optsKey = s.getKey().equals(optsKey) ? null : s.getKey(); build(); });
        return card;
    }

    /** System screen for this notification's channel (or the app), where it can be turned on/off — like holding one in the system shade. */
    private void notifSettings(StatusBarNotification s) {
        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, s.getPackageName());
        if (Build.VERSION.SDK_INT >= 26 && s.getNotification().getChannelId() != null) i = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, s.getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID, s.getNotification().getChannelId());
        open(i);
    }
    private float lastCardDownX;
    /**
     * Left circle (photo / app icon) on a notification: general rule from Ajustes (always / only with a photo / never)
     * plus per-app exceptions chosen from the options row (short swipe right).
     */
    private boolean leftIconFor(StatusBarNotification s) {
        String pkg = s.getPackageName();
        if (prefs().getStringSet("noIconApps", Collections.emptySet()).contains(pkg)) return false;
        if (prefs().getStringSet("iconApps", Collections.emptySet()).contains(pkg)) return true;
        int mode = prefs().getInt("leftIcon", 0); // 0 always, 1 only when it has a photo (chats, contacts), 2 never
        if (mode == 2) return false;
        if (mode == 1) { Notification n = s.getNotification(); return n.getLargeIcon() != null || n.extras.getParcelableArray(Notification.EXTRA_MESSAGES) != null; }
        return true;
    }
    private void setLeftIcon(String pkg, boolean on) {
        Set<String> no = new HashSet<>(prefs().getStringSet("noIconApps", Collections.emptySet()));
        Set<String> yes = new HashSet<>(prefs().getStringSet("iconApps", Collections.emptySet()));
        no.remove(pkg); yes.remove(pkg);
        (on ? yes : no).add(pkg);
        prefs().edit().putStringSet("noIconApps", no).putStringSet("iconApps", yes).apply();
    }
    private String optsKey;
    /** Tray shown after a short swipe to the right: snooze, mute, hide, app settings. */
    private View optionsRow(StatusBarNotification s) {
        LinearLayout row = new LinearLayout(this); row.setPadding(0, dp(4), 0, 0);
        Runnable close = () -> { optsKey = null; };
        if (s.isClearable()) {
            actionChip(row, "⏰ 15 min", FG, () -> { close.run(); snooze(s, 15 * 60_000L, "15 min"); });
            actionChip(row, "⏰ 1 h", FG, () -> { close.run(); snooze(s, 60 * 60_000L, "1 h"); });
            actionChip(row, "⏰ 3 h", FG, () -> { close.run(); snooze(s, 3 * 60 * 60_000L, "3 h"); });
        }
        actionChip(row, "🔕 Silenciar 1 h", FG, () -> { close.run(); muteConvo(s, 3600_000L, "1 h"); build(); });
        actionChip(row, "🙈 Ocultar", FG, () -> {
            close.run();
            Set<String> m = new HashSet<>(prefs().getStringSet("hiddenNotifs", Collections.emptySet()));
            m.add(s.getKey()); prefs().edit().putStringSet("hiddenNotifs", m).apply(); build();
        });
        boolean gr = groups(s.getPackageName());
        actionChip(row, gr ? "▦ No agrupar " + appName(s.getPackageName()) : "▦ Agrupar " + appName(s.getPackageName()), FG, () -> {
            close.run(); setGroup(s.getPackageName(), !gr); build();
        });
        boolean ic = leftIconFor(s);
        actionChip(row, ic ? "◯ Quitar icono en " + appName(s.getPackageName()) : "◯ Poner icono en " + appName(s.getPackageName()), FG, () -> {
            close.run(); setLeftIcon(s.getPackageName(), !ic); build();
        });
        actionChip(row, "👁 Vista previa", FG, () -> { close.run(); preview(s, NotifListener.instance); });
        actionChip(row, "⚙ Ajustes", FG, () -> { close.run(); notifSettings(s); });
        actionChip(row, "✕", MUTED, () -> { close.run(); build(); });
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(row);
        hs.setAlpha(0f); hs.setTranslationX(-dp(24)); hs.animate().alpha(1f).translationX(0).setDuration(180).start();
        return hs;
    }

    private boolean isPrivate(String pkg) { return prefs().getStringSet("privateApps", Collections.emptySet()).contains(pkg); }
    private void togglePrivate(String pkg) {
        Set<String> m = new HashSet<>(prefs().getStringSet("privateApps", Collections.emptySet()));
        boolean on = !m.remove(pkg); if (on) m.add(pkg);
        prefs().edit().putStringSet("privateApps", m).apply();
        Toast.makeText(this, on ? appName(pkg) + ": contenido oculto hasta tocar ⌄" : appName(pkg) + ": ya no es privada", Toast.LENGTH_SHORT).show();
    }
    /** A verification code (4–8 digits, or 123-456) when the text looks like a code message. */
    static String findCode(CharSequence title, CharSequence body) {
        String all = (title == null ? "" : title) + " " + (body == null ? "" : body);
        if (!CODE_HINT.matcher(all).find()) return null;
        java.util.regex.Matcher m = CODE.matcher(all);
        while (m.find()) {
            String c = m.group(1).replaceAll("[- ]", "");
            if (c.length() == 4 && c.startsWith("20") && Integer.parseInt(c) >= 2000 && Integer.parseInt(c) <= 2099) continue; // a year
            return c;
        }
        return null;
    }
    private void copy(String code) {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        ClipData d = ClipData.newPlainText("Código", code);
        if (Build.VERSION.SDK_INT >= 33) { PersistableBundle e = new PersistableBundle(); e.putBoolean("android.content.extra.IS_SENSITIVE", true); d.getDescription().setExtras(e); }
        cm.setPrimaryClip(d);
        Toast.makeText(this, "Código " + code + " copiado", Toast.LENGTH_SHORT).show();
    }

    private void actionChip(LinearLayout row, String label, int color, Runnable r) {
        TextView t = text(label, 13, color, true); t.setPadding(dp(11), dp(6), dp(11), dp(6)); t.setSingleLine(true);
        t.setBackground(solid(0x1affffff, 14));
        t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = dp(6); lp.topMargin = dp(6); row.addView(t, lp);
    }

    interface Swipe { void done(int dir); }

    /** After a card flies off: shrink its space smoothly so the cards below glide up, then run {@code end}. */
    private void collapse(View v, Runnable end) {
        int h0 = v.getHeight();
        if (h0 <= 0) { end.run(); return; }
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        int m0 = lp instanceof ViewGroup.MarginLayoutParams ? ((ViewGroup.MarginLayoutParams) lp).topMargin : 0;
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(1f, 0f);
        va.setDuration(220);
        va.setInterpolator(new android.view.animation.DecelerateInterpolator());
        va.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            lp.height = Math.max(1, Math.round(h0 * f));
            if (lp instanceof ViewGroup.MarginLayoutParams) ((ViewGroup.MarginLayoutParams) lp).topMargin = Math.round(m0 * f);
            v.setLayoutParams(lp);
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() { @Override public void onAnimationEnd(android.animation.Animator a) { end.run(); } });
        va.start();
    }

    /** Card that can be swiped away from anywhere on it (even over buttons), except over {@link #noSwipe}. */
    class SwipeCard extends LinearLayout {
        View noSwipe;
        private final Runnable gone;
        private float sx, sy; private boolean drag, blocked;
        private final int slop = ViewConfiguration.get(PanelService.this).getScaledTouchSlop();
        SwipeCard(Runnable gone) { super(PanelService.this); this.gone = gone; }
        private boolean over(View v, MotionEvent e) {
            if (v == null) return false;
            Rect r = new Rect(); return v.getGlobalVisibleRect(r) && r.contains((int) e.getRawX(), (int) e.getRawY());
        }
        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); drag = false; blocked = over(noSwipe, e); break;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                    if (!blocked && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.2f) { drag = true; getParent().requestDisallowInterceptTouchEvent(true); return true; }
                    break;
                }
            }
            return false;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            float dx = e.getRawX() - sx;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); drag = false; return true;
                case MotionEvent.ACTION_MOVE:
                    if (!drag && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(e.getRawY() - sy) * 1.2f) { drag = true; getParent().requestDisallowInterceptTouchEvent(true); }
                    if (drag) { setTranslationX(dx); setAlpha(1f - Math.min(1f, Math.abs(dx) / getWidth())); }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (drag && Math.abs(dx) > getWidth() * 0.3f) animate().translationX(Math.signum(dx) * getWidth()).alpha(0f).rotation(Math.signum(dx) * 4f).setDuration(170)
                        .withEndAction(() -> collapse(this, gone)).start();
                    else animate().translationX(0).alpha(1f).setDuration(150).start();
                    drag = false;
                    return true;
            }
            return true;
        }
    }

    /** Tap = open, press and hold = preview, horizontal swipe past 35% = dismiss/snooze (springs back otherwise). */
    private void swipeable(View v, Runnable tap, Runnable hold, Swipe swiped, boolean clearable) { swipeable(v, tap, hold, swiped, clearable, null); }
    /** {@code peek}: a short swipe to the right (not far enough to dismiss) springs back and runs it. */
    private void swipeable(View v, Runnable tap, Runnable hold, Swipe swiped, boolean clearable, Runnable peek) {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        v.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; boolean drag, longFired, moved;
            final Runnable longPress = () -> { longFired = true; v.setPressed(false); v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); hold.run(); };
            @Override public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX(); sy = e.getRawY(); drag = longFired = moved = false; lastCardDownX = sx;
                        view.animate().scaleX(0.965f).scaleY(0.965f).setDuration(110).setInterpolator(EMPH_IN).start();
                        h.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                        if (!drag && (Math.abs(dx) > slop || Math.abs(dy) > slop)) { moved = true; h.removeCallbacks(longPress); view.animate().scaleX(1f).scaleY(1f).setDuration(90).start(); }
                        if (!drag && clearable && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                            drag = true; view.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (drag) { view.setTranslationX(dx); view.setAlpha(1f - Math.min(1f, Math.abs(dx) / view.getWidth())); }
                        return true;
                    }
                    case MotionEvent.ACTION_UP: {
                        h.removeCallbacks(longPress);
                        view.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
                        float dx = e.getRawX() - sx;
                        if (drag && peek != null && dx > view.getWidth() * 0.12f && dx < view.getWidth() * 0.55f) {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                            view.animate().translationX(0).alpha(1f).setDuration(160).withEndAction(peek).start();
                        } else if (drag) {
                            if (Math.abs(dx) > view.getWidth() * (dx > 0 && peek != null ? 0.55f : 0.35f)) {
                                int dir = dx > 0 ? 1 : -1;
                                view.animate().translationX(dir * view.getWidth()).alpha(0f).rotation(dir * 4f).setDuration(170)
                                    .withEndAction(() -> collapse(view, () -> swiped.done(dir))).start();
                            } else view.animate().translationX(0).alpha(1f).setDuration(150).start();
                        } else if (!longFired && !moved) tap.run();
                        return true;
                    }
                    case MotionEvent.ACTION_CANCEL:
                        h.removeCallbacks(longPress);
                        view.animate().translationX(0).alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start();
                        return true;
                }
                return false;
            }
        });
    }
}
