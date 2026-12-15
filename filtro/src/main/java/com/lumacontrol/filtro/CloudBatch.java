package com.lumacontrol.filtro;

import android.app.*;
import android.content.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;

/**
 * Batch API (−50 %): sends up to 500 photos per batch as a JSONL file, OpenAI answers within 24 h.
 * Results are saved as each photo's cloud verdict. Checked every time you open the app.
 */
class CloudBatch {
    static final int SIZE = 500;
    static volatile String status = "";

    /** Sends the photos in the current albums that don't have a cloud verdict yet. */
    static void send(Context ctx) {
        Context c = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                List<Media.Item> todo = new ArrayList<>();
                for (Media.Item it : Media.pending(c, false)) if (!Ai.hasCloud(c, it)) todo.add(it);
                int sent = 0;
                for (int from = 0; from < todo.size(); from += SIZE) {
                    List<Media.Item> part = todo.subList(from, Math.min(todo.size(), from + SIZE));
                    File f = new File(c.getCacheDir(), "batch.jsonl");
                    int n = 0;
                    try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f), "UTF-8"))) {
                        for (Media.Item it : part) {
                            String img = Cloud.image(c, it); if (img == null) continue;
                            w.write(new JSONObject().put("custom_id", it.key()).put("method", "POST").put("url", "/v1/responses")
                                .put("body", Cloud.body(c, Cloud.model(c), img)).toString()); w.write("\n"); n++;
                            if (n % 25 == 0) { status = "Preparando lote: " + (sent + n) + " de " + todo.size(); }
                        }
                    }
                    if (n == 0) continue;
                    status = "Subiendo lote de " + n + "…";
                    String fileId = new JSONObject(upload(c, f)).getString("id");
                    JSONObject b = new JSONObject(Cloud.http(c, "POST", "/batches", new JSONObject().put("input_file_id", fileId).put("endpoint", "/v1/responses").put("completion_window", "24h").toString()));
                    addId(c, b.getString("id")); sent += n; f.delete();
                }
                status = sent == 0 ? "Nada nuevo para enviar" : sent + " fotos enviadas. OpenAI responde en menos de 24 h; abre la app para traer los resultados.";
            } catch (Exception e) { status = "No se pudo enviar: " + e.getMessage(); }
        }).start();
    }
    /** Downloads results of finished batches. */
    static void poll(Context ctx) {
        Context c = ctx.getApplicationContext();
        Set<String> ids = new HashSet<>(Media.prefs(c).getStringSet("batches", new HashSet<>()));
        if (ids.isEmpty()) return;
        new Thread(() -> {
            int got = 0, waiting = 0;
            for (String id : ids) {
                try {
                    JSONObject b = new JSONObject(Cloud.http(c, "GET", "/batches/" + id, null));
                    String st = b.optString("status");
                    if (st.equals("completed")) {
                        String out = b.optString("output_file_id", "");
                        if (!out.isEmpty()) for (String line : Cloud.http(c, "GET", "/files/" + out + "/content", null).split("\n")) {
                            if (line.trim().isEmpty()) continue;
                            JSONObject l = new JSONObject(line);
                            JSONObject body = l.optJSONObject("response") == null ? null : l.getJSONObject("response").optJSONObject("body");
                            Ai.Verdict v = body == null ? null : Cloud.parse(body, "☁️ ");
                            if (v != null) { Ai.setCloud(c, l.getString("custom_id"), v); got++; }
                        }
                        removeId(c, id);
                    } else if (st.equals("failed") || st.equals("expired") || st.equals("cancelled")) removeId(c, id);
                    else waiting++;
                } catch (Exception ignored) { waiting++; }
            }
            Ai.save(c);
            if (got > 0) {
                NotificationManager nm = c.getSystemService(NotificationManager.class);
                nm.createNotificationChannel(new NotificationChannel("index", "Análisis", NotificationManager.IMPORTANCE_LOW));
                nm.notify(11, new Notification.Builder(c, "index").setSmallIcon(R.drawable.ic_filtro).setContentTitle("OpenAI clasificó " + got + " fotos")
                    .setContentText("Ya están en la limpieza").setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, 4, new Intent(c, GridActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
            }
            status = (got > 0 ? got + " resultados recibidos. " : "") + (waiting > 0 ? waiting + " lote(s) todavía procesando." : "");
        }).start();
    }
    static int pending(Context c) { return Media.prefs(c).getStringSet("batches", new HashSet<>()).size(); }
    private static synchronized void addId(Context c, String id) { Set<String> s = new HashSet<>(Media.prefs(c).getStringSet("batches", new HashSet<>())); s.add(id); Media.prefs(c).edit().putStringSet("batches", s).apply(); }
    private static synchronized void removeId(Context c, String id) { Set<String> s = new HashSet<>(Media.prefs(c).getStringSet("batches", new HashSet<>())); s.remove(id); Media.prefs(c).edit().putStringSet("batches", s).apply(); }
    private static String upload(Context c, File f) throws IOException {
        String bd = "----luma" + System.nanoTime();
        HttpURLConnection con = (HttpURLConnection) new URL("https://api.openai.com/v1/files").openConnection();
        con.setRequestMethod("POST"); con.setDoOutput(true); con.setConnectTimeout(15000); con.setReadTimeout(300000); con.setChunkedStreamingMode(64 * 1024);
        con.setRequestProperty("Authorization", "Bearer " + Media.prefs(c).getString("apiKey", ""));
        con.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + bd);
        try (OutputStream o = con.getOutputStream(); FileInputStream in = new FileInputStream(f)) {
            o.write(("--" + bd + "\r\nContent-Disposition: form-data; name=\"purpose\"\r\n\r\nbatch\r\n--" + bd
                + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"batch.jsonl\"\r\nContent-Type: application/jsonl\r\n\r\n").getBytes("UTF-8"));
            byte[] buf = new byte[65536]; int n; while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            o.write(("\r\n--" + bd + "--\r\n").getBytes("UTF-8"));
        }
        return Cloud.read(c, con);
    }
}
