package com.lumacontrol.filtro;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;

/**
 * OpenAI (your own key, kept on the phone): Responses API, 512 px JPEG 75 %, detail low, reasoning none, strict JSON.
 * Main model classifies; doubtful ones get a second look with a stronger model. Conservative: when unsure it never says «basura».
 */
class Cloud {
    static final String DEF_MODEL = "gpt-6-luna", DEF_MODEL2 = "gpt-5.4-mini";
    static final String DEF_RULES = "Guardar: fotos de mi familia, mi novia, amigos, mis perros y gatos, viajes, paseos, momentos especiales, comprobantes de pago, facturas y documentos importantes.\n"
        + "Basura: memes, cadenas, saludos de buenos días, stickers, promociones, publicidad, capturas de chats sin importancia, fotos de productos que me ofrecen, noticias reenviadas.";
    static final String PROMPT = "Clasifica esta imagen recibida por WhatsApp según su valor personal.\n"
        + "GUARDAR: fotografías personales, familiares, personas reales, mascotas, viajes, recuerdos, documentos, facturas, recibos, comprobantes e información importante.\n"
        + "BASURA: memes, stickers, cadenas de saludos, buenos días, buenas noches, publicidad genérica, promociones, frases motivacionales y contenido viral claramente descartable.\n"
        + "DUDOSA: capturas ambiguas, imágenes con posible valor personal o contenido difícil de identificar.\n"
        + "Prioriza conservar recuerdos e información importante. Una fotografía con texto no es necesariamente basura. Una captura de pantalla puede contener información importante. "
        + "No clasifiques como basura si existe incertidumbre.\n";
    static boolean on(Context c) { SharedPreferences p = Media.prefs(c); return p.getBoolean("cloud", false) && !p.getString("apiKey", "").isEmpty(); }
    static boolean all(Context c) { return on(c) && Media.prefs(c).getBoolean("cloudAll", false); }
    static String model(Context c) { return Media.prefs(c).getString("model", DEF_MODEL); }
    static String model2(Context c) { return Media.prefs(c).getString("model2", DEF_MODEL2); }

    static String image(Context c, Media.Item it) {
        Bitmap b = Media.thumb(c, it, 512); if (b == null) return null;
        ByteArrayOutputStream jpg = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 75, jpg); b.recycle(); // re-encode = no EXIF
        return "data:image/jpeg;base64," + Base64.encodeToString(jpg.toByteArray(), Base64.NO_WRAP);
    }
    static JSONObject body(Context c, String model, String img) throws JSONException {
        String sys = PROMPT + "\nReglas propias del usuario (tienen prioridad):\n" + Media.prefs(c).getString("rules", DEF_RULES)
            + "\nResponde exclusivamente con JSON: {\"decision\":\"guardar|basura|dudosa\",\"motivo\":\"máximo 6 palabras\",\"descripcion\":\"qué se ve, en español, máximo 20 palabras clave útiles para buscar (objetos, lugar, colores, texto visible)\"}";
        return new JSONObject().put("model", model).put("store", false).put("max_output_tokens", 160)
            .put("reasoning", new JSONObject().put("effort", "none"))
            .put("input", new JSONArray()
                .put(new JSONObject().put("role", "system").put("content", sys))
                .put(new JSONObject().put("role", "user").put("content", new JSONArray()
                    .put(new JSONObject().put("type", "input_image").put("image_url", img).put("detail", "low")))))
            .put("text", new JSONObject().put("format", new JSONObject().put("type", "json_schema").put("name", "clasificacion_foto").put("strict", true)
                .put("schema", new JSONObject().put("type", "object").put("additionalProperties", false)
                    .put("required", new JSONArray().put("decision").put("motivo").put("descripcion"))
                    .put("properties", new JSONObject()
                        .put("decision", new JSONObject().put("type", "string").put("enum", new JSONArray().put("guardar").put("basura").put("dudosa")))
                        .put("motivo", new JSONObject().put("type", "string"))
                        .put("descripcion", new JSONObject().put("type", "string"))))));
    }
    /** Reads {"decision","motivo"} out of a Responses API result. */
    static Ai.Verdict parse(JSONObject resp, String tag) {
        try {
            JSONArray out = resp.getJSONArray("output");
            for (int i = 0; i < out.length(); i++) {
                JSONArray content = out.getJSONObject(i).optJSONArray("content"); if (content == null) continue;
                for (int j = 0; j < content.length(); j++) {
                    JSONObject ct = content.getJSONObject(j);
                    if (!"output_text".equals(ct.optString("type"))) continue;
                    JSONObject ans = new JSONObject(ct.getString("text"));
                    String d = ans.optString("decision");
                    Ai.Verdict v = new Ai.Verdict(d.startsWith("guard") ? Ai.KEEP : d.startsWith("basu") ? Ai.TRASH : Ai.ASK, tag + ans.optString("motivo", ""));
                    v.desc = ans.optString("descripcion", ""); return v;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }
    static String http(Context c, String method, String path, String json) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL("https://api.openai.com/v1" + path).openConnection();
        con.setRequestMethod(method); con.setConnectTimeout(15000); con.setReadTimeout(60000);
        con.setRequestProperty("Authorization", "Bearer " + Media.prefs(c).getString("apiKey", ""));
        if (json != null) { con.setDoOutput(true); con.setRequestProperty("Content-Type", "application/json"); try (OutputStream o = con.getOutputStream()) { o.write(json.getBytes("UTF-8")); } }
        return read(c, con);
    }
    static String read(Context c, HttpURLConnection con) throws IOException {
        int code = con.getResponseCode();
        InputStream in = code < 300 ? con.getInputStream() : con.getErrorStream();
        String resp = in == null ? "" : new String(in.readAllBytes(), "UTF-8");
        if (code >= 300) {
            String msg = code == 401 ? "Clave de API inválida" : code == 429 ? "Sin saldo o demasiadas consultas" : code == 404 ? "Modelo no encontrado (revisa el nombre)" : "Error " + code;
            try { msg += ": " + new JSONObject(resp).getJSONObject("error").optString("message"); } catch (Exception ignored) {}
            Media.prefs(c).edit().putString("cloudError", msg.length() > 160 ? msg.substring(0, 160) : msg).apply();
            throw new IOException(msg);
        }
        Media.prefs(c).edit().remove("cloudError").apply();
        return resp;
    }
    /** One photo, right now: main model, and the stronger one if it's doubtful. */
    static Ai.Verdict judge(Context c, Media.Item it) {
        String img = image(c, it); if (img == null) return null;
        try {
            Ai.Verdict v = parse(new JSONObject(http(c, "POST", "/responses", body(c, model(c), img).toString())), "☁️ ");
            count(c);
            if (v != null && v.kind == Ai.ASK && Media.prefs(c).getBoolean("review2", true)) {
                Ai.Verdict v2 = parse(new JSONObject(http(c, "POST", "/responses", body(c, model2(c), img).toString())), "☁️☁️ ");
                count(c); if (v2 != null) v = v2;
            }
            return v;
        } catch (Exception e) { return null; }
    }
    static void count(Context c) { SharedPreferences p = Media.prefs(c); p.edit().putInt("cloudCount", p.getInt("cloudCount", 0) + 1).apply(); }
}
