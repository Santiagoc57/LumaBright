package com.lumacontrol.filtro;

import android.app.*;
import android.content.Context;
import android.os.*;
import android.service.notification.*;
import java.io.*;
import java.util.*;

/**
 * Reads WhatsApp notifications (only WhatsApp, kept on the phone) and writes down who sent each photo/video and in which chat.
 * A downloaded file is matched to the notification whose time is closest. Works for what arrives from now on.
 */
public class Senders extends NotificationListenerService {
    static class Rec { long t; String chat, who; }
    private static List<Rec> cache;

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (!"com.whatsapp".equals(sbn.getPackageName()) && !"com.whatsapp.w4b".equals(sbn.getPackageName())) return;
        Bundle x = sbn.getNotification().extras;
        CharSequence conv = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        boolean group = x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) || conv != null;
        Parcelable[] ms = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (ms == null) return;
        List<Rec> add = new ArrayList<>();
        for (Parcelable p : ms) {
            if (!(p instanceof Bundle)) continue;
            Bundle m = (Bundle) p;
            String text = String.valueOf(m.getCharSequence("text"));
            if (!isMedia(text)) continue;
            String who = m.getCharSequence("sender") != null ? m.getCharSequence("sender").toString() : null;
            if (who == null) { Person pe = m.getParcelable("sender_person"); if (pe != null && pe.getName() != null) who = pe.getName().toString(); }
            if (who == null) who = String.valueOf(x.getCharSequence(Notification.EXTRA_TITLE));
            Rec r = new Rec(); r.t = m.getLong("time"); r.who = who.trim();
            r.chat = group && conv != null ? conv.toString().replaceAll("\\s*\\(\\d+ mensajes?\\)$", "").trim() : r.who;
            add.add(r);
        }
        if (!add.isEmpty()) save(this, add);
    }
    static boolean isMedia(String t) {
        String s = t.toLowerCase(Locale.ROOT);
        return t.startsWith("📷") || t.startsWith("🎥") || t.startsWith("📹") || t.startsWith("👾") || s.startsWith("foto") || s.startsWith("video") || s.startsWith("gif") || s.startsWith("photo");
    }
    static synchronized List<Rec> all(Context c) {
        if (cache != null) return cache;
        cache = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new FileReader(new File(c.getFilesDir(), "senders.tsv")))) {
            String l; while ((l = r.readLine()) != null) { String[] a = l.split("\t"); if (a.length < 3) continue; Rec e = new Rec(); e.t = Long.parseLong(a[0]); e.chat = a[1]; e.who = a[2]; cache.add(e); }
        } catch (Exception ignored) {}
        return cache;
    }
    private static synchronized void save(Context c, List<Rec> add) {
        List<Rec> l = all(c);
        Set<String> seen = new HashSet<>(); for (Rec e : l) seen.add(e.t + e.chat);
        try (FileWriter w = new FileWriter(new File(c.getFilesDir(), "senders.tsv"), true)) {
            for (Rec e : add) if (seen.add(e.t + e.chat)) { l.add(e); w.write(e.t + "\t" + e.chat.replace('\t', ' ') + "\t" + e.who.replace('\t', ' ') + "\n"); }
        } catch (IOException ignored) {}
    }
    /** Chat a received file came from, or null if it arrived before Luma Filtro was listening. */
    static String chatFor(Context c, long fileTime) {
        Rec best = null; long bd = Long.MAX_VALUE;
        for (Rec e : all(c)) { long d = fileTime - e.t; if (d < -60_000 || d > 600_000) continue; if (Math.abs(d) < bd) { bd = Math.abs(d); best = e; } }
        return best == null ? null : best.chat;
    }
    static boolean enabled(Context c) {
        String s = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(c.getPackageName());
    }
}
