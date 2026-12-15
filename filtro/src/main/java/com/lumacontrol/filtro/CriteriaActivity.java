package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Turn each AI criterion on/off, add your own words, see chat rules and what it learned. */
public class CriteriaActivity extends Ui {
    private LinearLayout col;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(40));
        sv.addView(col); setContentView(sv); build();
    }
    private void build() {
        col.removeAllViews();
        col.addView(largeTitle("Criterios"));
        col.addView(text("Se aplican en este orden. Los cambios se ven al instante (no hay que volver a analizar).", 14, MUTED, false));
        col.addView(caption("Tus palabras (en el texto de la foto o lo que contiene)"));
        LinearLayout g0 = group(); col.addView(g0);
        words(g0, "♥", GREEN, "Siempre guardar", "keepWords", "ej: cédula, factura, perro, luis");
        words(g0, "🗑", RED, "Siempre basura", "junkWords", "ej: promo, 20k, descuento, oferta");
        col.addView(caption("Criterios de la IA"));
        LinearLayout g = group(); col.addView(g);
        for (String[] a : Crit.ALL) {
            boolean on = Crit.on(this, a[0]);
            View r = row(g, on ? "✓" : " ", on ? ACC : 0xffd9d8e3, a[1], on ? "Activo" : "Apagado", () -> { Media.prefs(this).edit().putBoolean("crit_" + a[0], !on).apply(); build(); });
            TextView d = text(a[2], 12.5f, MUTED, false); d.setPadding(dp(61), 0, dp(14), dp(10)); g.addView(d);
        }
        col.addView(caption("Reglas por chat"));
        LinearLayout g2 = group(); col.addView(g2);
        boolean any = false;
        for (Map.Entry<String, ?> e : Media.prefs(this).getAll().entrySet()) {
            if (!e.getKey().startsWith("rule|") || String.valueOf(e.getValue()).isEmpty()) continue; any = true;
            String chat = e.getKey().substring(5);
            row(g2, "💬", 0xff30b0c7, chat, Learn.ruleName(String.valueOf(e.getValue())), () -> pickRule(this, chat, this::build));
        }
        if (!any) { TextView t = text("Ninguna. En el inicio, mantén presionado un chat en «Álbumes por chat» para ponerle regla.", 14, MUTED, false); t.setPadding(dp(16), dp(14), dp(16), dp(14)); g2.addView(t); }
        col.addView(caption("Lo que aprendió de ti"));
        LinearLayout g3 = group(); col.addView(g3);
        List<String> l = Learn.summary(this);
        TextView t3 = text(l.isEmpty() ? "Todavía nada. Cada vez que guardas o borras, aprende qué haces con cada tipo de foto (después de 3 veces)." : String.join("\n\n", l), 14, l.isEmpty() ? MUTED : FG, false);
        t3.setPadding(dp(16), dp(14), dp(16), dp(14)); g3.addView(t3);
        if (!l.isEmpty()) row(g3, "↺", RED, "Olvidar lo aprendido", null, () -> { Learn.reset(this); build(); });
    }
    private void words(LinearLayout g, String icon, int color, String title, String key, String hint) {
        String cur = Media.prefs(this).getString(key, "");
        row(g, icon, color, title, cur.isEmpty() ? "Agregar" : cur, () -> {
            EditText e = new EditText(this); e.setText(cur); e.setHint(hint); e.setInputType(InputType.TYPE_CLASS_TEXT);
            FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle(title).setMessage("Separadas por comas.").setView(f)
                .setPositiveButton("Guardar", (d, w) -> { Media.prefs(this).edit().putString(key, e.getText().toString()).apply(); Meaning.resetLabels(); Meaning.warm(this); build(); }).setNegativeButton("Cancelar", null).show();
        });
    }
    static void pickRule(android.app.Activity a, String chat, Runnable done) {
        String cur = Learn.rule(a, chat); int sel = 0; for (int i = 0; i < Learn.RULES.length; i++) if (Learn.RULES[i].equals(cur)) sel = i;
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Regla para «" + chat + "»")
            .setSingleChoiceItems(Learn.RULE_NAMES, sel, (d, w) -> { Learn.setRule(a, chat, Learn.RULES[w]); d.dismiss(); done.run(); }).show();
    }
}
