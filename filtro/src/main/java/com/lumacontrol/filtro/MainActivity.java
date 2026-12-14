package com.lumacontrol.filtro;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Ui {
    private LinearLayout col;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(18), dp(30), dp(18), dp(40));
        sv.addView(col); setContentView(sv);
        List<String> need = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS})
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (Build.VERSION.SDK_INT < 33 && checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
        Daily.schedule(this);
    }
    @Override protected void onResume() { super.onResume(); build(); }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { build(); }

    private void build() {
        col.removeAllViews();
        col.addView(text("Luma Filtro", 32, FG, true));
        col.addView(text("Lo que te llega por WhatsApp: guarda lo que vale la pena en Google Fotos y manda el resto a la papelera.", 14, MUTED, false));
        TextView count = text("Contando…", 15, FG, false); col.addView(count, lp(-1, -2, 18));
        new Thread(() -> {
            List<Media.Item> pend = Media.pending(this, false);
            long bytes = 0; int vids = 0; for (Media.Item it : pend) { bytes += it.size; if (it.video) vids++; }
            String s = pend.isEmpty() ? "✓ Nada pendiente. Todo revisado." : (pend.size() - vids) + " fotos" + (vids > 0 ? " y " + vids + " videos" : "") + " por revisar · " + Media.mb(bytes);
            runOnUiThread(() -> count.setText(s));
        }).start();

        TextView ai = button("✨ Limpieza rápida con IA", ACC, BG);
        ai.setOnClickListener(v -> startActivity(new Intent(this, GridActivity.class)));
        col.addView(ai, lp(-1, -2, 14));
        col.addView(text("La IA revisa en tu celular (nada sale del teléfono) y separa: personas, mascotas y paseos para guardar; cadenas de «buenos días», memes, capturas y duplicados para borrar. Tú confirmas.", 12.5f, MUTED, false), lp(-1, -2, 6));
        boolean old = Media.prefs(this).getBoolean("oldest", false);
        TextView one = button("👆 Revisar una por una", CARD, FG);
        one.setOnClickListener(v -> startActivity(new Intent(this, ReviewActivity.class)));
        col.addView(one, lp(-1, -2, 14));
        col.addView(text("Desliza → para guardar en Google Fotos, ← para la papelera, ↑ para después.", 12.5f, MUTED, false), lp(-1, -2, 6));
        TextView order = button(old ? "Orden: primero las más viejas" : "Orden: primero las más nuevas", CARD, MUTED);
        order.setTextSize(13); order.setOnClickListener(v -> { Media.prefs(this).edit().putBoolean("oldest", !old).apply(); build(); });
        col.addView(order, lp(-1, -2, 10));

        SharedPreferences p = Media.prefs(this);
        LinearLayout st = new LinearLayout(this); st.setPadding(0, dp(18), 0, 0);
        stat(st, String.valueOf(p.getInt("kept", 0)), "guardadas"); stat(st, String.valueOf(p.getInt("trashed", 0)), "a la papelera"); stat(st, Media.mb(p.getLong("freed", 0)), "liberados");
        col.addView(st);

        card("☁️  Una sola vez: activa la copia en Google Fotos",
            "Lo que guardas queda en la carpeta «WhatsApp guardadas». En Google Fotos › Biblioteca › Fotos del dispositivo › WhatsApp guardadas, activa «Copia de seguridad». Y deja APAGADA la de «WhatsApp Images» para que la basura nunca suba.",
            "Abrir Google Fotos", () -> { Intent i = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.photos"); if (i != null) startActivity(i); });
        card("♻️  ¿Borraste algo por error?",
            "Lo que mandas a la papelera se puede recuperar durante 30 días desde la Papelera de Google Fotos o de la app Archivos.", null, null);
        boolean daily = p.getBoolean("daily", true);
        card("🔔  Recordatorio cada noche", daily ? "Activo: a las 9:00 p. m. te dice cuántas fotos nuevas llegaron." : "Apagado.",
            daily ? "Apagar" : "Activar", () -> { p.edit().putBoolean("daily", !daily).apply(); Daily.schedule(this); build(); });
    }
    private void stat(LinearLayout row, String big, String small) {
        LinearLayout s = new LinearLayout(this); s.setOrientation(LinearLayout.VERTICAL); s.setGravity(Gravity.CENTER); s.setBackground(round(CARD, 18)); s.setPadding(0, dp(12), 0, dp(12));
        TextView a = text(big, 20, FG, true); a.setGravity(Gravity.CENTER); s.addView(a);
        TextView b = text(small, 12, MUTED, false); b.setGravity(Gravity.CENTER); s.addView(b);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1); if (row.getChildCount() > 0) l.leftMargin = dp(8); row.addView(s, l);
    }
    private void card(String title, String body, String action, Runnable r) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setBackground(round(CARD, 20)); c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.addView(text(title, 15, FG, true));
        TextView t = text(body, 13, MUTED, false); t.setPadding(0, dp(6), 0, 0); c.addView(t);
        if (action != null) { TextView a = text(action, 14, ACC, true); a.setPadding(0, dp(10), 0, 0); a.setOnClickListener(v -> r.run()); c.addView(a); }
        col.addView(c, lp(-1, -2, 14));
    }
}
