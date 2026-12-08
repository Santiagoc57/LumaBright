package com.lumacontrol.android;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** Invisible: once it has focus (Android only lets the focused app read the clipboard) it turns the copied
 *  TikTok link/ID into a link and shares it to Lumina. */
public class ClipShareActivity extends Activity {
    private boolean done;
    @Override protected void onCreate(Bundle b) { super.onCreate(b); }
    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (!has || done) return;
        done = true;
        String txt = "";
        try {
            ClipData c = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
            if (c != null && c.getItemCount() > 0) txt = String.valueOf(c.getItemAt(0).coerceToText(this)).trim();
        } catch (Exception ignored) {}
        String link = null;
        if (txt.startsWith("http")) link = txt;
        else { String id = txt.replaceAll("[^0-9]", ""); if (id.length() >= 10) link = "https://m.tiktok.com/v/" + id + ".html"; }
        String lum = Extras.lumina(this, "text/plain");
        if (link == null || lum == null) { Toast.makeText(this, link == null ? "No pude leer el enlace del video" : "Lumina no está instalada", Toast.LENGTH_SHORT).show(); finish(); return; }
        try {
            startActivity(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link).putExtra(Intent.EXTRA_TITLE, "TikTok")
                .setPackage(lum).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) { Toast.makeText(this, "No se pudo abrir Lumina", Toast.LENGTH_SHORT).show(); }
        finish();
    }
}
