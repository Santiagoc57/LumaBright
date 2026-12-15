package com.lumacontrol.filtro;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Home, iOS Settings style: large title, summary, actions and grouped options. */
public class MainActivity extends Ui {
    private LinearLayout col;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(44), dp(16), dp(48));
        sv.addView(col); setContentView(sv);
        List<String> need = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS})
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
        Daily.schedule(this);
    }
    @Override protected void onResume() { super.onResume(); build(); }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { build(); }

    private void build() {
        col.removeAllViews();
        SharedPreferences p = Media.prefs(this);
        col.addView(largeTitle("Filtro"));
        TextView sub = text("Contando lo que llegó por WhatsApp…", 15, MUTED, false); sub.setPadding(0, dp(2), 0, 0); col.addView(sub);
        // Summary card
        LinearLayout hero = new LinearLayout(this); hero.setOrientation(LinearLayout.VERTICAL); hero.setBackground(round(CARD, 16)); hero.setPadding(dp(18), dp(16), dp(18), dp(18));
        TextView big = text("–", 44, FG, true); hero.addView(big);
        TextView what = text("por revisar", 15, MUTED, false); hero.addView(what);
        LinearLayout st = new LinearLayout(this); st.setPadding(0, dp(14), 0, 0);
        stat(st, String.valueOf(p.getInt("kept", 0)), "guardadas", GREEN); stat(st, String.valueOf(p.getInt("trashed", 0)), "a la papelera", RED); stat(st, Media.mb(p.getLong("freed", 0)), "liberados", ACC);
        hero.addView(st);
        col.addView(hero, lp(-1, -2, 18));
        new Thread(() -> {
            List<Media.Item> pend = Media.pending(this, false);
            long bytes = 0; int vids = 0; for (Media.Item it : pend) { bytes += it.size; if (it.video) vids++; }
            int n = pend.size(), v = vids; long by = bytes;
            runOnUiThread(() -> {
                big.setText(String.format(Locale.getDefault(), "%,d", n).replace(',', '.'));
                what.setText(n == 0 ? "Todo revisado ✓" : "por revisar · " + (n - v) + " fotos" + (v > 0 ? ", " + v + " videos" : "") + " · " + Media.mb(by));
                sub.setText("Lo que llegó por WhatsApp");
            });
        }).start();

        TextView ai = button("✨  Limpieza rápida con IA", ACC, 0xffffffff);
        ai.setOnClickListener(v -> startActivity(new Intent(this, GridActivity.class)));
        col.addView(ai, lp(-1, -2, 16));
        TextView one = button("Revisar una por una", CARD, ACC);
        one.setOnClickListener(v -> startActivity(new Intent(this, ReviewActivity.class)));
        col.addView(one, lp(-1, -2, 10));

        albums(p);
        col.addView(caption("Revisión"));
        LinearLayout g1 = group();
        boolean old = p.getBoolean("oldest", false);
        row(g1, "↕", 0xff5e5ce6, "Orden", old ? "Más viejas primero" : "Más nuevas primero", () -> { p.edit().putBoolean("oldest", !old).apply(); build(); });
        boolean daily = p.getBoolean("daily", true);
        row(g1, "🔔", 0xffff9f0a, "Aviso cada noche", daily ? "9:00 p. m." : "Apagado", () -> { p.edit().putBoolean("daily", !daily).apply(); Daily.schedule(this); build(); });
        col.addView(g1);

        col.addView(caption("IA en la nube · OpenAI"));
        LinearLayout g2 = group();
        boolean cloud = p.getBoolean("cloud", false);
        String key = p.getString("apiKey", "");
        row(g2, "☁️", 0xff32ade6, "Modo híbrido", cloud ? (key.isEmpty() ? "Falta la clave" : "Activo") : "Apagado", () -> {
            if (!cloud && key.isEmpty()) { askKey(); return; }
            p.edit().putBoolean("cloud", !cloud).apply(); build(); });
        row(g2, "🔑", 0xff8e8e93, "Clave de API", key.isEmpty() ? "Agregar" : "••••" + key.substring(Math.max(0, key.length() - 4)), this::askKey);
        row(g2, "📝", 0xff30d158, "Tus reglas", "Editar", this::askRules);
        row(g2, "⚙", 0xff636366, "Modelo", p.getString("model", Cloud.DEF_MODEL), this::askModel);
        col.addView(g2);
        String err = p.getString("cloudError", null);
        TextView foot = text(err != null ? "⚠️ " + err : "Solo las fotos en las que la IA del teléfono duda se envían a OpenAI, pequeñas (512 px). Consultas hechas: " + p.getInt("cloudCount", 0) + ".", 13, err != null ? RED : MUTED, false);
        foot.setPadding(dp(16), dp(7), dp(16), 0); col.addView(foot);

        col.addView(caption("Google Fotos"));
        LinearLayout g3 = group();
        row(g3, "☁", 0xff0a84ff, "Abrir Google Fotos", null, () -> { Intent i = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.photos"); if (i != null) startActivity(i); });
        col.addView(g3);
        TextView f3 = text("Una sola vez: Biblioteca › Fotos del dispositivo › «WhatsApp guardadas» › activa Copia de seguridad. Deja apagada la de «WhatsApp Images». Lo que mandas a la papelera se recupera durante 30 días.", 13, MUTED, false);
        f3.setPadding(dp(16), dp(7), dp(16), 0); col.addView(f3);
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
        TextView loading = text("Cargando chats…", 15, MUTED, false); loading.setPadding(dp(16), dp(14), dp(16), dp(14)); g.addView(loading);
        new Thread(() -> {
            Map<String, Integer> n = new LinkedHashMap<>();
            for (Media.Item it : Media.pendingAll(this, false)) n.merge(it.chat, 1, Integer::sum);
            List<Map.Entry<String, Integer>> l = new ArrayList<>(n.entrySet());
            l.sort((a, b) -> a.getKey().equals(Media.NO_CHAT) ? 1 : b.getKey().equals(Media.NO_CHAT) ? -1 : b.getValue() - a.getValue());
            runOnUiThread(() -> {
                g.removeAllViews();
                row(g, sel.isEmpty() ? "✓" : " ", sel.isEmpty() ? ACC : 0xff3a3a3c, "Todos los chats", null, () -> { p.edit().remove("albums").apply(); build(); });
                for (Map.Entry<String, Integer> e : l) {
                    String chat = e.getKey(); boolean on = sel.contains(chat);
                    row(g, on ? "✓" : " ", on ? ACC : 0xff3a3a3c, chat, String.valueOf(e.getValue()), () -> {
                        Set<String> s2 = Media.albums(this); if (!s2.remove(chat)) s2.add(chat); p.edit().putStringSet("albums", s2).apply(); build(); });
                }
            });
        }).start();
        TextView t = text("Elige uno o varios (tu novia, un amigo, un grupo…): la limpieza y la revisión mostrarán solo esos.", 13, MUTED, false);
        t.setPadding(dp(16), dp(7), dp(16), 0); col.addView(t);
    }
    private void stat(LinearLayout row, String big, String small, int color) {
        LinearLayout s = new LinearLayout(this); s.setOrientation(LinearLayout.VERTICAL);
        s.addView(text(big, 20, color, true)); s.addView(text(small, 12.5f, MUTED, false));
        row.addView(s, new LinearLayout.LayoutParams(0, -2, 1));
    }
    private void edit(String title, String msg, String value, boolean secret, boolean multi, java.util.function.Consumer<String> done) {
        EditText e = new EditText(this); e.setText(value); e.setTextColor(FG);
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (multi) { e.setMinLines(5); e.setGravity(Gravity.TOP); }
        FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title).setMessage(msg).setView(f)
            .setPositiveButton("Guardar", (d, w) -> { done.accept(e.getText().toString().trim()); build(); }).setNegativeButton("Cancelar", null).show();
    }
    private void askKey() {
        edit("Clave de API de OpenAI", "Créala en platform.openai.com › API keys. Se guarda solo en este teléfono.", Media.prefs(this).getString("apiKey", ""), true, false,
            k -> Media.prefs(this).edit().putString("apiKey", k).putBoolean("cloud", !k.isEmpty()).remove("cloudError").apply());
    }
    private void askRules() {
        edit("Tus reglas", "Dile a la IA qué guardar y qué es basura, con tus palabras.", Media.prefs(this).getString("rules", Cloud.DEF_RULES), false, true,
            r -> Media.prefs(this).edit().putString("rules", r.isEmpty() ? Cloud.DEF_RULES : r).apply());
    }
    private void askModel() {
        edit("Modelo", "Un modelo de OpenAI con visión.", Media.prefs(this).getString("model", Cloud.DEF_MODEL), false, false,
            m -> Media.prefs(this).edit().putString("model", m.isEmpty() ? Cloud.DEF_MODEL : m).apply());
    }
}
