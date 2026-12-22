package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/** «Más herramientas»: every screen and setting that is not on the home. */
public class ToolsActivity extends Ui {
    private LinearLayout col;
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
            .setSingleChoiceItems(o, Media.source(a), (d, w) -> { Media.prefs(a).edit().putInt("source", w).apply(); new java.io.File(a.getFilesDir(), "found.json").delete(); d.dismiss();
                if (w > 0) android.widget.Toast.makeText(a, "Las de la cámara ya están en Google Fotos: «Guardar» solo las marca como revisadas. Borrar aquí no borra la copia de Google Fotos.", android.widget.Toast.LENGTH_LONG).show();
                Jobs.enqueueAll(a); after.run(); }).show();
    }
    private void build() {
        col.removeAllViews();
        SharedPreferences p = Media.prefs(this);
        col.addView(largeTitle("Ajustes"));
        if (getIntent().getBooleanExtra("albums", false)) { getIntent().removeExtra("albums"); col.post(() -> { View v = col.findViewWithTag("albums"); if (v != null) ((ScrollView) col.getParent()).smoothScrollTo(0, v.getTop()); }); }

        col.addView(caption("Organizar"));
        LinearLayout g1 = group(); col.addView(g1);
        row(g1, "📱", 0xff30b0c7, "Qué revisar", Media.SOURCES[Media.source(this)], () -> pickSource(this, this::build));
        row(g1, "🔒", FG, "Bóveda", "Con tu huella", () -> go(VaultActivity.class));
        long lb = p.getLong("lastBackup", 0); row(g1, "💾", 0xff10a36a, "Copia de seguridad", lb == 0 ? "Sin hacer" : new java.text.SimpleDateFormat("d MMM", new Locale("es")).format(new Date(lb)), () -> go(BackupActivity.class));
        row(g1, "📁", 0xffaf52de, "Otros archivos", "Stickers, audios, docs", () -> go(OtherActivity.class));


        View anchor = new View(this); anchor.setTag("albums"); col.addView(anchor);
        albums(p);

        col.addView(caption("Ajustes"));
        LinearLayout g3 = group(); col.addView(g3);
        boolean old = p.getBoolean("oldest", false), daily = p.getBoolean("daily", true), comp = p.getBoolean("compress", true);
        row(g3, "↕", ACC, "Orden", old ? "Más viejas primero" : "Más nuevas primero", () -> { p.edit().putBoolean("oldest", !old).apply(); build(); });
        row(g3, "🎬", 0xffff375f, "Comprimir videos al guardar", comp ? "720p" : "Original", () -> { p.edit().putBoolean("compress", !comp).apply(); build(); });
        boolean wk = p.getBoolean("weekly", true);
        row(g3, "⚙", 0xff5b4cf0, "Reglas automáticas", Auto.rules(this).length() + (Auto.rules(this).length() == 1 ? " regla" : " reglas"), () -> Auto.edit(this));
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
        col.addView(caption("Luma Filtro"));
        LinearLayout g5 = group(); col.addView(g5);
        row(g5, "?", ACC, "Ayuda, privacidad e invitar", null, () -> go(HelpActivity.class));
        if (Meaning.downloading || Jobs.busy()) col.postDelayed(() -> { if (!isFinishing()) build(); }, 3000);
    }
    /** Albums by chat: pick today's (your girlfriend, a friend, a group…); the cleanup and review only show those. */
    private void albums(SharedPreferences p) {
        Set<String> sel = Media.albums(this);
        col.addView(caption("Álbumes por chat" + (sel.isEmpty() ? "" : " · " + sel.size() + " elegidos")));
        LinearLayout g = group(); col.addView(g);
        if (!Senders.enabled(this)) {
            row(g, "💬", 0xff30d158, "Activar álbumes", "Permiso", () -> startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
            TextView t = text("Luma Filtro lee las notificaciones de WhatsApp para saber quién mandó cada foto y en qué chat. Solo WhatsApp, y queda en el teléfono. Sirve para lo que llegue desde que lo actives.", 13, MUTED, false);
            t.setPadding(dp(16), dp(7), dp(16), 0); col.addView(t); return;
        }
        row(g, "⇪", ACC, "Exportar mis chats", "Automático", () -> {
            if (!ExportService.enabled(this)) { ExportService.ask(this); return; }
            String[] o = {"Elegir cuáles…", "Los 10 más recientes", "Los 25 más recientes", "Los 60 más recientes", "Todos"}; int[] n = {0, 10, 25, 60, 999};
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Exportar chats a Luma Filtro")
                .setItems(o, (d, w) -> { if (w == 0) { ExportService.collect(this); return; } new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Antes de empezar")
                    .setMessage("Se abre WhatsApp y Luma Filtro va chat por chat: ⋮ › Más › Exportar chat › Incluir archivos. Cada chat tarda de segundos a un par de minutos. No toques WhatsApp mientras tanto; puedes detenerlo desde la notificación.")
                    .setPositiveButton("Empezar", (d2, w2) -> ExportService.start(this, n[w], null)).setNegativeButton("Cancelar", null).show(); }).show();
        });
        TextView loading = text("Cargando chats…", 15, MUTED, false); loading.setPadding(dp(16), dp(14), dp(16), dp(14)); g.addView(loading);
        new Thread(() -> {
            Map<String, Integer> n = new LinkedHashMap<>();
            for (Media.Item it : Media.pendingAll(this, false)) n.merge(it.chat, 1, Integer::sum);
            List<Map.Entry<String, Integer>> l = new ArrayList<>(n.entrySet());
            l.sort((a, b) -> a.getKey().equals(Media.NO_CHAT) ? 1 : b.getKey().equals(Media.NO_CHAT) ? -1 : b.getValue() - a.getValue());
            runOnUiThread(() -> {
                g.removeAllViews();
                row(g, sel.isEmpty() ? "✓" : " ", sel.isEmpty() ? ACC : 0xffd9d8e3, "Todos los chats", null, () -> { p.edit().remove("albums").apply(); build(); });
                for (Map.Entry<String, Integer> e : l) {
                    String chat = e.getKey(); if (chat.equals(Media.NO_CHAT)) continue; boolean on = sel.contains(chat);
                    String rl = Learn.rule(this, chat);
                    View rv = row(g, on ? "✓" : " ", on ? ACC : 0xffd9d8e3, chat, (rl.isEmpty() ? "" : (rl.equals("keep") ? "♥ " : "🗑 ")) + e.getValue(), () -> {
                        Set<String> s2 = Media.albums(this); if (!s2.remove(chat)) s2.add(chat); p.edit().putStringSet("albums", s2).apply(); build(); });
                    rv.setOnLongClickListener(x -> { CriteriaActivity.pickRule(this, chat, this::build); return true; });
                }
            });
        }).start();
        TextView t = text("Elige uno o varios: todo (limpieza, similares, buscar…) trabaja solo con esos. Mantén presionado un chat para ponerle una regla (guardar todo, todo basura…).\n\nPara las fotos que ya tenías: en WhatsApp abre el chat (tu novia, un amigo, un grupo) › ⋮ › Más › Exportar chat › Incluir archivos › Luma Filtro. Se crea su álbum al instante.", 13, MUTED, false);
        t.setPadding(dp(16), dp(7), dp(16), 0); col.addView(t);
    }
}
