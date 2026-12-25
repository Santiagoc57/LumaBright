package com.lumacontrol.filtro;

import android.accessibilityservice.AccessibilityService;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.accessibility.*;
import java.util.*;

/**
 * Walks WhatsApp's chat list and, for each chat: ⋮ › Más › Exportar chat › Incluir archivos › Álbum en Luma Clean.
 * If WhatsApp can't build the zip (chat too big), it exports the same chat again «Sin archivos»: ImportActivity then
 * matches each «<Multimedia omitido>» to the WhatsApp file saved at that minute.
 * It only ever taps those items (never «Vaciar», «Bloquear», send…). Stops by itself or with «Detener».
 */
public class ExportService extends AccessibilityService {
    static final String WA = "com.whatsapp";
    private final Handler h = new Handler(Looper.getMainLooper());
    private String step = "idle", current; private final Set<String> done = new HashSet<>();
    private long since; private int count, max, scrolls, skipped, byTime; private boolean noMedia; private final Set<String> seen = new HashSet<>(); private final List<String> order = new ArrayList<>();

    /** Reads the chat list first so you can pick. */
    static void collect(Context c) {
        Media.prefs(c).edit().putBoolean("autoRun", true).putString("autoMode", "collect").putInt("autoMax", 80).putLong("autoAt", System.currentTimeMillis()).remove("waChats").apply();
        Intent i = c.getPackageManager().getLaunchIntentForPackage(WA); if (i != null) c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }
    static void start(Context c, int max, Set<String> only) {
        Media.prefs(c).edit().putBoolean("autoRun", true).putString("autoMode", "export").putStringSet("autoOnly", only == null ? new HashSet<>() : only).putInt("autoMax", max).putLong("lastImport", 0).putLong("autoAt", System.currentTimeMillis()).apply();
        if (!enabled(c)) { ask(c); return; } // it starts as soon as you switch it on
        Intent i = c.getPackageManager().getLaunchIntentForPackage(WA); if (i != null) c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }
    static void ask(Context c) {
        android.widget.Toast.makeText(c, "Activa «Luma Clean · exportar chats». Se apaga sola al terminar", android.widget.Toast.LENGTH_LONG).show();
        c.startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    static boolean enabled(Context c) {
        String s = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_accessibility_services");
        return s != null && s.contains(c.getPackageName() + "/");
    }
    /** Accessibility stays on only while exporting: off when done, or after 10 minutes without anything to do. */
    private static final long IDLE = 10 * 60_000L;
    private long idleSince;
    @Override protected void onServiceConnected() {
        SharedPreferences p = Media.prefs(this); idleSince = SystemClock.uptimeMillis();
        if (p.getBoolean("autoRun", false) && System.currentTimeMillis() - p.getLong("autoAt", 0) > IDLE) p.edit().putBoolean("autoRun", false).apply(); // an old order: don't open WhatsApp by surprise
        h.removeCallbacks(tick); h.post(tick);
    }
    private void off() { h.removeCallbacksAndMessages(null); getSystemService(NotificationManager.class).cancel(7); disableSelf(); }
    @Override public void onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}
    @Override public int onStartCommand(Intent i, int f, int id) { if (i != null && "STOP".equals(i.getAction())) stop("Detenido"); return START_NOT_STICKY; }

    private final Runnable tick = new Runnable() { @Override public void run() { try { step(); } catch (Exception ignored) {} h.postDelayed(this, 900); } };
    private void go(String s) { step = s; since = SystemClock.uptimeMillis(); }
    private long waited() { return SystemClock.uptimeMillis() - since; }

    private void step() {
        SharedPreferences p = Media.prefs(this);
        if (!p.getBoolean("autoRun", false)) { if (!step.equals("idle")) { step = "idle"; done.clear(); count = 0; } if (SystemClock.uptimeMillis() - idleSince > IDLE) off(); return; }
        idleSince = SystemClock.uptimeMillis();
        if (step.equals("idle")) { max = p.getInt("autoMax", 20); done.clear(); count = 0; skipped = 0; byTime = 0; noMedia = false; scrolls = 0; go("list"); notifyProgress(); }
        AccessibilityNodeInfo r = getRootInActiveWindow(); if (r == null) return;
        String pkg = String.valueOf(r.getPackageName());
        switch (step) {
            case "list": {
                if (!pkg.equals(WA)) { if (waited() > 4000) relaunch(); return; }
                List<AccessibilityNodeInfo> names = r.findAccessibilityNodeInfosByViewId(WA + ":id/conversations_row_contact_name");
                if (names.isEmpty()) { if (has(r, WA + ":id/conversation_contact_name")) performGlobalAction(GLOBAL_ACTION_BACK); else if (waited() > 6000) relaunch(); return; }
                if ("collect".equals(p.getString("autoMode", ""))) {
                    for (AccessibilityNodeInfo n : names) { String nm = String.valueOf(n.getText()); if (!seen.contains(nm)) { seen.add(nm); order.add(nm); } }
                    if (order.size() >= 80 || scrolls++ > 25 || !scroll(r)) {
                        p.edit().putBoolean("autoRun", false).putString("waChats", String.join("\n", order)).apply(); step = "idle"; order.clear(); seen.clear();
                        getSystemService(NotificationManager.class).cancel(7);
                        startActivity(new Intent(this, MainActivity.class).putExtra("pickChats", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
                    }
                    return;
                }
                Set<String> only = p.getStringSet("autoOnly", new HashSet<>());
                if (count >= max || (!only.isEmpty() && done.containsAll(only))) { stop("Listo: " + count + " chats exportados" + (byTime > 0 ? " · " + byTime + " sin archivos (fotos por hora)" : "") + (skipped > 0 ? " · " + skipped + " muy grandes (sus fotos igual se analizan)" : "")); return; }
                for (AccessibilityNodeInfo n : names) {
                    String name = String.valueOf(n.getText());
                    if (done.contains(name)) continue;
                    if (!only.isEmpty() && !only.contains(name)) continue;
                    done.add(name); current = name; noMedia = false; click(n); go("open"); return;
                }
                if (scrolls++ > 40 || !scroll(r)) stop("Listo: " + count + " chats exportados" + (byTime > 0 ? " · " + byTime + " sin archivos (fotos por hora)" : "") + (skipped > 0 ? " · " + skipped + " muy grandes (sus fotos igual se analizan)" : ""));
                return;
            }
            case "open":
                if (has(r, WA + ":id/conversation_contact_name")) { AccessibilityNodeInfo m = id(r, WA + ":id/menuitem_overflow"); if (m != null) { click(m); go("menu"); } }
                else if (waited() > 6000) go("list");
                return;
            case "menu": if (clickText(r, "Más", true)) go("mas"); else if (waited() > 4000) back("list"); return;
            case "mas": if (clickText(r, "Exportar chat", true)) go("dialog"); else if (waited() > 4000) back("list"); return;
            case "dialog": {
                // «Incluir archivos» normally; «Sin archivos» when the chat was too big with them
                for (String bid : new String[]{"android:id/button1", "android:id/button2", "android:id/button3"}) {
                    AccessibilityNodeInfo b = id(r, bid); if (b == null) continue;
                    String t = String.valueOf(b.getText()).toLowerCase(Locale.ROOT);
                    if (noMedia ? (t.startsWith("sin") || t.contains("without")) : (t.contains("incluir") || t.contains("include"))) { click(b); go("wait"); return; }
                }
                if (waited() > 5000) back("list");
                return;
            }
            case "wait": // WhatsApp builds the zip (can take minutes in big chats)
                if (!r.findAccessibilityNodeInfosByText("No se pudo exportar").isEmpty() || !r.findAccessibilityNodeInfosByText("Couldn't export").isEmpty()) {
                    // Chat too big with media: try again without media (matched by time); if that fails too, skip it
                    // (its photos are still analyzed from the WhatsApp folder)
                    AccessibilityNodeInfo ok = id(r, "android:id/button1"); if (ok != null) click(ok); else clickText(r, "Aceptar", true);
                    if (!noMedia) { noMedia = true; go("open"); } else { noMedia = false; skipped++; go("back"); }
                    return;
                }
                if ((clickText(r, "Álbum en Luma Clean", false) || clickText(r, "Album in Luma Clean", false))) { p.edit().putLong("lastImport", 0).apply(); go("import"); return; }
                if (!pkg.equals(WA)) { AccessibilityNodeInfo s = scrollable(r); if (s != null) s.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD); }
                if (waited() > 15 * 60_000) back("list");
                return;
            case "import":
                if (p.getLong("lastImport", 0) > 0 || waited() > 10 * 60_000) { count++; if (noMedia) byTime++; noMedia = false; notifyProgress(); go("back"); }
                return;
            case "back":
                if (pkg.equals(WA) && has(r, WA + ":id/conversations_row_contact_name")) { go("list"); return; }
                if (waited() > 1200) { performGlobalAction(GLOBAL_ACTION_BACK); since = SystemClock.uptimeMillis(); }
                if (waited() > 12000) relaunch();
        }
    }
    private void back(String next) { performGlobalAction(GLOBAL_ACTION_BACK); go("back"); }
    private void relaunch() { Intent i = getPackageManager().getLaunchIntentForPackage(WA); if (i != null) startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); since = SystemClock.uptimeMillis(); }
    private void stop(String msg) {
        Media.prefs(this).edit().putBoolean("autoRun", false).apply(); step = "idle";
        NotificationManager nm = getSystemService(NotificationManager.class); nm.cancel(7);
        nm.notify(8, new Notification.Builder(this, "export").setSmallIcon(R.drawable.ic_filtro).setContentTitle("Álbumes por chat").setContentText(msg)
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).build());
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP); startActivity(i);
        h.postDelayed(this::off, 1500);
    }
    private void notifyProgress() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("export", "Exportar chats", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, ExportService.class).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE);
        nm.notify(7, new Notification.Builder(this, "export").setSmallIcon(R.drawable.ic_filtro).setOngoing(true)
            .setContentTitle("Exportando chats a Luma Clean").setContentText(count + " de " + max + (current != null ? " · " + current : "") + " · no toques WhatsApp")
            .setProgress(max, count, false).addAction(new Notification.Action.Builder(null, "Detener", stop).build()).build());
    }
    // --- node helpers ---
    private static boolean has(AccessibilityNodeInfo r, String id) { return !r.findAccessibilityNodeInfosByViewId(id).isEmpty(); }
    private static AccessibilityNodeInfo id(AccessibilityNodeInfo r, String id) { List<AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByViewId(id); return l.isEmpty() ? null : l.get(0); }
    private boolean clickText(AccessibilityNodeInfo r, String t, boolean exact) {
        for (AccessibilityWindowInfo w : getWindows()) { AccessibilityNodeInfo root = w.getRoot(); if (root == null) continue;
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(t)) { String s = String.valueOf(n.getText()); if (exact ? s.equals(t) : s.contains(t)) { click(n); return true; } } }
        return false;
    }
    private static void click(AccessibilityNodeInfo n) { AccessibilityNodeInfo c = n; while (c != null && !c.isClickable()) c = c.getParent(); (c != null ? c : n).performAction(AccessibilityNodeInfo.ACTION_CLICK); }
    private static boolean scroll(AccessibilityNodeInfo r) { AccessibilityNodeInfo s = scrollable(r); return s != null && s.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD); }
    private static AccessibilityNodeInfo scrollable(AccessibilityNodeInfo n) {
        if (n == null) return null; if (n.isScrollable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo s = scrollable(n.getChild(i)); if (s != null) return s; } return null;
    }
}
