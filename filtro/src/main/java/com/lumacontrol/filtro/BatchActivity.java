package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.*;
import android.os.*;
import android.text.InputType;
import android.widget.*;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.*;

/** OpenAI batch: what's being sent, how far each batch is, tokens/cost, and the answers so far. */
public class BatchActivity extends Ui {
    private LinearLayout col; private final Handler h = new Handler(Looper.getMainLooper());
    private boolean alive;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(50), dp(16), dp(48));
        sv.addView(col); setContentView(sv);
    }
    @Override protected void onResume() { super.onResume(); alive = true; refresh(true); }
    @Override protected void onPause() { super.onPause(); alive = false; }

    private void refresh(boolean ask) {
        new Thread(() -> {
            if (ask && Cloud.on(this)) CloudBatch.check(this);
            List<Media.Item> all = Media.pending(this, false);
            int todo = CloudBatch.todo(this).size(), inFlight = CloudBatch.sentKeys(this).size();
            int[] st = Ai.cloudStats(this, all);
            runOnUiThread(() -> { if (alive) build(todo, inFlight, st); });
        }).start();
        h.postDelayed(() -> { if (alive) refresh(false); }, CloudBatch.sending ? 1500 : 20000);
    }
    private void build(int todo, int inFlight, int[] st) {
        SharedPreferences p = Media.prefs(this);
        col.removeAllViews();
        col.addView(largeTitle("Lote OpenAI"));
        col.addView(text("Mitad de precio. OpenAI responde en menos de 24 h; las fotos ya enviadas nunca se vuelven a enviar.", 14, MUTED, false));

        col.addView(caption("Ahora"));
        LinearLayout g = group();
        if (CloudBatch.sending) {
            int pct = CloudBatch.prepTotal == 0 ? 0 : CloudBatch.prepDone * 100 / CloudBatch.prepTotal;
            line(g, "⏳ Preparando y subiendo", CloudBatch.prepDone + " de " + CloudBatch.prepTotal + " · " + pct + " %");
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); pb.setMax(100); pb.setProgress(pct);
            pb.setPadding(dp(16), 0, dp(16), dp(12)); g.addView(pb);
        }
        line(g, "Por enviar", todo + " fotos");
        line(g, "En lotes pendientes", inFlight + " fotos");
        line(g, "Ya respondidas", (st[0] + st[1] + st[2]) + "   ·   ♥ " + st[0] + "   🗑 " + st[1] + "   ? " + st[2]);
        col.addView(g);

        TextView send = button(CloudBatch.sending ? "Enviando…" : todo == 0 ? "Nada nuevo para enviar" : "📦 Enviar " + todo + " fotos", todo == 0 || CloudBatch.sending ? 0xffe9e8f2 : ACC, todo == 0 || CloudBatch.sending ? MUTED : 0xffffffff);
        send.setOnClickListener(v -> {
            if (!Cloud.on(this)) { Toast.makeText(this, "Primero agrega tu clave de API", Toast.LENGTH_SHORT).show(); return; }
            if (todo == 0 || CloudBatch.sending) return;
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Enviar " + todo + " fotos")
                .setMessage(cost(p, todo) + "\n\nVan en lotes de " + CloudBatch.SIZE + ", a 512 px y sin ubicación.")
                .setPositiveButton("Enviar", (d, w) -> { CloudBatch.send(this); refresh(false); }).setNegativeButton("Cancelar", null).show();
        });
        col.addView(send, lp(-1, -2, 14));
        if (st[0] + st[1] + st[2] > 0) {
            TextView see = button("Ver resultados en la limpieza", ACC2, ACC); see.setOnClickListener(v -> startActivity(new Intent(this, GridActivity.class)));
            col.addView(see, lp(-1, -2, 10));
        }
        if (!CloudBatch.status.isEmpty()) { TextView s = text(CloudBatch.status, 13, MUTED, false); s.setPadding(dp(8), dp(8), dp(8), 0); col.addView(s); }
        String err = p.getString("cloudError", null);
        if (err != null) { TextView e = text("⚠️ " + err, 13, RED, false); e.setPadding(dp(8), dp(8), dp(8), 0); col.addView(e); }

        col.addView(caption("Lotes"));
        LinearLayout gl = group();
        Set<String> ids = p.getStringSet("batches", new HashSet<>());
        if (ids.isEmpty()) line(gl, "Ninguno en proceso", "");
        for (String id : ids) {
            JSONObject b = CloudBatch.info.get(id);
            if (b == null) { line(gl, "Lote …" + id.substring(Math.max(0, id.length() - 6)), "consultando…"); continue; }
            JSONObject rc = b.optJSONObject("request_counts");
            int tot = rc == null ? 0 : rc.optInt("total"), ok = rc == null ? 0 : rc.optInt("completed"), bad = rc == null ? 0 : rc.optInt("failed");
            long created = b.optLong("created_at") * 1000, left = created + 24 * 3600_000L - System.currentTimeMillis();
            String state = es(b.optString("status"));
            line(gl, "Lote de " + new SimpleDateFormat("d MMM h:mm a", new Locale("es")).format(new Date(created)),
                state + (tot > 0 ? " · " + ok + "/" + tot + (bad > 0 ? " (" + bad + " fallidas)" : "") : "") + (left > 0 ? " · máx. " + (left / 3600_000) + " h" : ""));
        }
        col.addView(gl);

        col.addView(caption("Gasto"));
        LinearLayout gc = group();
        long in = p.getLong("tokIn", 0), out = p.getLong("tokOut", 0);
        line(gc, "Tokens usados", String.format(Locale.US, "%,d entrada · %,d salida", in, out));
        float pin = p.getFloat("priceIn", 0), pout = p.getFloat("priceOut", 0);
        line(gc, "Costo de los lotes", pin == 0 && pout == 0 ? "pon el precio abajo" : String.format(Locale.US, "≈ US$ %.2f", (in * pin + out * pout) / 1e6 / 2));
        row(gc, "💲", 0xff30d158, "Precio del modelo", pin == 0 && pout == 0 ? "Poner" : "US$ " + pin + " / " + pout, this::askPrice);
        col.addView(gc);
        TextView note = text("El precio por millón de tokens está en platform.openai.com › Pricing (precio normal; el lote cobra la mitad). El gasto exacto lo ves en platform.openai.com › Usage.", 12.5f, MUTED, false);
        note.setPadding(dp(8), dp(8), dp(8), 0); col.addView(note);
    }
    static String es(String s) {
        switch (s) { case "validating": return "Revisando"; case "in_progress": return "Procesando"; case "finalizing": return "Terminando";
            case "completed": return "Listo"; case "failed": return "Falló"; case "expired": return "Vencido"; case "cancelling": case "cancelled": return "Cancelado"; default: return s; }
    }
    private String cost(SharedPreferences p, int n) {
        float pin = p.getFloat("priceIn", 0), pout = p.getFloat("priceOut", 0);
        long tin = n * 550L, tout = n * 30L; // ≈ prompt + small image, short JSON answer
        if (pin == 0 && pout == 0) return "≈ " + String.format(Locale.US, "%,d", tin + tout) + " tokens. Pon el precio del modelo en «Gasto» para ver el costo aproximado.";
        return String.format(Locale.US, "Costo aproximado: US$ %.2f (≈ %,d tokens, ya con el −50 %%).", (tin * pin + tout * pout) / 1e6 / 2, tin + tout);
    }
    private void askPrice() {
        SharedPreferences p = Media.prefs(this);
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(20), dp(8), dp(20), 0);
        EditText a = new EditText(this), b = new EditText(this);
        a.setHint("Entrada, US$ por millón"); b.setHint("Salida, US$ por millón");
        for (EditText e : new EditText[]{a, b}) { e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL); l.addView(e); }
        if (p.getFloat("priceIn", 0) > 0) a.setText(String.valueOf(p.getFloat("priceIn", 0)));
        if (p.getFloat("priceOut", 0) > 0) b.setText(String.valueOf(p.getFloat("priceOut", 0)));
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Precio de " + Cloud.model(this)).setView(l)
            .setPositiveButton("Guardar", (d, w) -> { p.edit().putFloat("priceIn", num(a)).putFloat("priceOut", num(b)).apply(); refresh(false); })
            .setNegativeButton("Cancelar", null).show();
    }
    private static float num(EditText e) { try { return Float.parseFloat(e.getText().toString().replace(',', '.')); } catch (Exception x) { return 0; } }
    private void line(LinearLayout g, String a, String b) {
        LinearLayout r = new LinearLayout(this); r.setPadding(dp(16), dp(13), dp(16), dp(13));
        TextView l = text(a, 15.5f, FG, false); r.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        TextView v = text(b, 14, MUTED, false); v.setGravity(android.view.Gravity.END); r.addView(v, new LinearLayout.LayoutParams(0, -2, 1.3f));
        g.addView(r);
    }
}
