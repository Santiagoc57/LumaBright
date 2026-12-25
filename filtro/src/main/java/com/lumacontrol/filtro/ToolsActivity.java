package com.lumacontrol.filtro;

import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/** «Más»: every tool and setting that is not on the home. */
public class ToolsActivity extends Ui {
    private LinearLayout col; private final Runnable again = () -> { if (!isFinishing()) build(); };
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(48));
        sv.addView(col); setContentView(sv);
    }
    @Override protected void onResume() { super.onResume(); build(); }
    private void go(Class<?> c) { startActivity(new Intent(this, c)); }
    /** WhatsApp · Cámara · Todo el teléfono. */
    static void pickSource(Ui a, Runnable after) {
        String[] o = {"WhatsApp · fotos y videos de los chats", "Cámara · fotos, capturas y descargas del teléfono", "Todo el teléfono · las dos"};
        new android.app.AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Qué revisar")
            .setSingleChoiceItems(o, Media.source(a), (d, w) -> { Media.prefs(a).edit().putInt("source", w).apply(); d.dismiss();
                if (w > 0) android.widget.Toast.makeText(a, "Las de la cámara ya están en Google Fotos: «Guardar» solo las marca como revisadas. Borrar aquí no borra la copia de Google Fotos.", android.widget.Toast.LENGTH_LONG).show();
                Jobs.enqueueAll(a); after.run(); }).show();
    }
    private void build() {
        col.removeAllViews();
        SharedPreferences p = Media.prefs(this);
        col.addView(largeTitle("Más"));

        col.addView(caption("Herramientas"));
        LinearLayout g0 = group(); col.addView(g0);
        row(g0, "✨", 0xffff9f0a, "Analizar", Jobs.busy() ? "Trabajando" : null, () -> go(AnalyzeActivity.class));
        row(g0, "👤", 0xff2a7bff, "Personas y mascotas", null, () -> go(PeopleActivity.class));
        row(g0, "🗓", 0xff1795ad, "Por mes", null, () -> go(MonthsActivity.class));
        row(g0, "🎨", 0xff9b4dff, "Referentes de diseño", null, () -> startActivity(new Intent(this, AllActivity.class).putExtra("filter", Jobs.F_DESIGN)));

        col.addView(caption("Qué revisar"));
        LinearLayout g1 = group(); col.addView(g1); int sel = Media.albums(this).size();
        row(g1, "📱", 0xff30b0c7, "Dónde buscar", Media.SOURCES[Media.source(this)], () -> pickSource(this, this::build));
        row(g1, "💬", 0xff30d158, "Chats", sel == 0 ? "Todos" : sel + (sel == 1 ? " elegido" : " elegidos"), () -> go(ChatsActivity.class));
        row(g1, "↕", ACC, "Orden de «Una por una»", ReviewActivity.order(this), () -> { String[] o = {"Recientes", "Antiguas", "Aleatorio"}; int at = Arrays.asList(o).indexOf(ReviewActivity.order(this)); p.edit().putString("reviewOrder", o[(at + 1) % o.length]).apply(); build(); });

        col.addView(caption("Ajustes"));
        LinearLayout g3 = group(); col.addView(g3);
        boolean daily = p.getBoolean("daily", true), comp = p.getBoolean("compress", true);
        long lb = p.getLong("lastBackup", 0); row(g3, "💾", 0xff10a36a, "Copia de seguridad", lb == 0 ? "Sin hacer" : new java.text.SimpleDateFormat("d MMM", new Locale("es")).format(new Date(lb)), () -> go(BackupActivity.class));
        row(g3, "🎬", 0xffff375f, "Comprimir videos al guardar", comp ? "720p" : "Original", () -> { p.edit().putBoolean("compress", !comp).apply(); build(); });
        boolean wk = p.getBoolean("weekly", true);
        row(g3, "⚙", 0xff5b4cf0, "Reglas automáticas", Auto.rules(this).length() + (Auto.rules(this).length() == 1 ? " regla" : " reglas"), () -> Auto.edit(this));
        row(g3, "🎯", 0xffaf52de, "Criterios de la IA", null, () -> go(CriteriaActivity.class));
        row(g3, "🧹", 0xff10a36a, "Limpieza semanal sugerida", wk ? "Encendida" : "Apagada", () -> { p.edit().putBoolean("weekly", !wk).apply(); build(); });
        row(g3, "🗓", 0xff10a36a, "Ver la limpieza de esta semana", null, () -> POOL.execute(() -> { Object[] w = Auto.week(this);
            runOnUiThread(() -> { if (w == null) { Toast.makeText(this, "Nada para limpiar de esta semana ✓", Toast.LENGTH_SHORT).show(); return; }
                @SuppressWarnings("unchecked") List<Media.Item> go = (List<Media.Item>) w[2]; long[] ids = new long[go.size()]; for (int i = 0; i < ids.length; i++) ids[i] = go.get(i).id;
                startActivity(new Intent(this, AllActivity.class).putExtra("ids", ids).putExtra("title", "Limpieza de la semana").putExtra("selectAll", true)); }); }));
        row(g3, "🔔", 0xffff9f0a, "Aviso cada noche", daily ? "9:00 p. m." : "Apagado", () -> { p.edit().putBoolean("daily", !daily).apply(); Daily.schedule(this); build(); });

        col.addView(caption("Google Fotos"));
        LinearLayout g4 = group(); col.addView(g4);
        row(g4, "☁", 0xff0a84ff, "Abrir Google Fotos", null, () -> { Intent i = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.photos"); if (i != null) startActivity(i); });
        TextView f3 = text("Una sola vez: Biblioteca › Fotos del dispositivo › «WhatsApp guardadas» › activa Copia de seguridad. Deja apagada la de «WhatsApp Images». Lo que mandas a la papelera se recupera durante 30 días.", 13, MUTED, false);
        f3.setPadding(dp(16), dp(7), dp(16), 0); col.addView(f3);
        col.addView(caption("Luma Clean"));
        LinearLayout g5 = group(); col.addView(g5);
        row(g5, "?", ACC, "Ayuda, privacidad e invitar", null, () -> go(HelpActivity.class));
        if (Meaning.downloading || Jobs.busy()) { col.removeCallbacks(again); col.postDelayed(again, 3000); }
    }
}
