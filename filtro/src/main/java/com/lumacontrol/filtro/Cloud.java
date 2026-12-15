package com.lumacontrol.filtro;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;

/**
 * Hybrid mode: only photos the on-device AI is unsure about go to OpenAI, small (512 px, «low» detail),
 * with your own API key and your own rules. Off unless you turn it on.
 */
class Cloud {
    static final String DEF_MODEL = "gpt-4o-mini";
    static final String DEF_RULES = "Guardar: fotos de mi familia, mi novia, amigos, mis perros y gatos, viajes, paseos, momentos especiales, comprobantes de pago, facturas y documentos importantes.\n"
        + "Basura: memes, cadenas, saludos de buenos días, stickers, promociones, publicidad, capturas de chats sin importancia, fotos de productos que me ofrecen, noticias reenviadas.";
    static boolean on(Context c) { SharedPreferences p = Media.prefs(c); return p.getBoolean("cloud", false) && !p.getString("apiKey", "").isEmpty(); }

    static Ai.Verdict judge(Context c, Media.Item it) {
        SharedPreferences p = Media.prefs(c);
        Bitmap b = Media.thumb(c, it, 512);
        if (b == null) return null;
        try {
            ByteArrayOutputStream jpg = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 75, jpg);
            String img = "data:image/jpeg;base64," + Base64.encodeToString(jpg.toByteArray(), Base64.NO_WRAP);
            String rules = p.getString("rules", DEF_RULES);
            JSONObject body = new JSONObject()
                .put("model", p.getString("model", DEF_MODEL))
                .put("response_format", new JSONObject().put("type", "json_object"))
                .put("max_tokens", 80)
                .put("messages", new JSONArray()
                    .put(new JSONObject().put("role", "system").put("content",
                        "Clasificas imágenes recibidas por WhatsApp de una persona en Colombia. Reglas del usuario:\n" + rules
                        + "\nResponde solo JSON: {\"decision\":\"guardar\"|\"basura\"|\"dudosa\",\"motivo\":\"máx 6 palabras en español\"}"))
                    .put(new JSONObject().put("role", "user").put("content", new JSONArray()
                        .put(new JSONObject().put("type", "text").put("text", it.video ? "Fotograma de un video." : "Imagen:"))
                        .put(new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", img).put("detail", "low"))))));
            HttpURLConnection con = (HttpURLConnection) new URL("https://api.openai.com/v1/chat/completions").openConnection();
            con.setRequestMethod("POST"); con.setConnectTimeout(10000); con.setReadTimeout(30000); con.setDoOutput(true);
            con.setRequestProperty("Authorization", "Bearer " + p.getString("apiKey", ""));
            con.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = con.getOutputStream()) { o.write(body.toString().getBytes("UTF-8")); }
            int code = con.getResponseCode();
            InputStream in = code < 300 ? con.getInputStream() : con.getErrorStream();
            String resp = in == null ? "" : new String(in.readAllBytes(), "UTF-8");
            if (code >= 300) { p.edit().putString("cloudError", code == 401 ? "Clave de API inválida" : code == 429 ? "Sin saldo o demasiadas consultas" : "Error " + code).apply(); return null; }
            p.edit().remove("cloudError").putInt("cloudCount", p.getInt("cloudCount", 0) + 1).apply();
            JSONObject ans = new JSONObject(new JSONObject(resp).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content"));
            String d = ans.optString("decision"), why = "☁️ " + ans.optString("motivo", "");
            return new Ai.Verdict(d.startsWith("guard") ? Ai.KEEP : d.startsWith("basu") ? Ai.TRASH : Ai.ASK, why);
        } catch (Exception e) { return null; }
        finally { b.recycle(); }
    }
}
