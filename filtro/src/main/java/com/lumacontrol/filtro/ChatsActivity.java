package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Which chats you want to review, bringing them in from WhatsApp and a rule for each one. */
public class ChatsActivity extends Ui {
    private LinearLayout col;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(48)); sv.addView(col); setContentView(sv);
    }
    @Override protected void onResume() { super.onResume(); build(); }
    /** Albums by chat: pick today's (your girlfriend, a friend, a group…); the cleanup and review only show those. */
    private void build() {
        SharedPreferences p = Media.prefs(this); Set<String> sel = Media.albums(this); col.removeAllViews(); col.addView(largeTitle("Chats"));
        col.addView(text(sel.isEmpty() ? "Se revisan todos" : sel.size() == 1 ? "1 elegido" : sel.size() + " elegidos", 14, MUTED, false), lp(-1, -2, 6)); View space = new View(this); col.addView(space, lp(-1, 1, 14));
        LinearLayout g = group(); col.addView(g);
        if (!Senders.enabled(this)) {
            row(g, "💬", 0xff30d158, "Activar álbumes", "Permiso", () -> startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
            TextView t = text("Luma Clean lee las notificaciones de WhatsApp para saber quién mandó cada foto y en qué chat. Solo WhatsApp, y queda en el teléfono. Sirve para lo que llegue desde que lo actives.", 13, MUTED, false);
            t.setPadding(dp(16), dp(7), dp(16), 0); col.addView(t); return;
        }
        row(g, "⇪", ACC, "Exportar mis chats", "Automático", () -> {
            if (!ExportService.enabled(this)) { ExportService.ask(this); return; }
            String[] o = {"Elegir cuáles…", "Los 10 más recientes", "Los 25 más recientes", "Los 60 más recientes", "Todos"}; int[] n = {0, 10, 25, 60, 999};
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Exportar chats a Luma Clean")
                .setItems(o, (d, w) -> { if (w == 0) { ExportService.collect(this); return; } new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Antes de empezar")
                    .setMessage("Se abre WhatsApp y Luma Clean va chat por chat: ⋮ › Más › Exportar chat › Incluir archivos. Cada chat tarda de segundos a un par de minutos. No toques WhatsApp mientras tanto; puedes detenerlo desde la notificación.")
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
        TextView t = text("Elige uno o varios: todo (limpieza, similares, buscar…) trabaja solo con esos. Mantén presionado un chat para ponerle una regla (guardar todo, todo basura…).\n\nPara las fotos que ya tenías: en WhatsApp abre el chat (tu novia, un amigo, un grupo) › ⋮ › Más › Exportar chat › Incluir archivos › Luma Clean. Se crea su álbum al instante.", 13, MUTED, false);
        t.setPadding(dp(16), dp(7), dp(16), 0); col.addView(t);
    }
}
