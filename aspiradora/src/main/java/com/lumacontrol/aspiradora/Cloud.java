package com.lumacontrol.aspiradora;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Xiaomi cloud, for when the phone is away from the home Wi-Fi.
 * Login happens in Xiaomi's own page (LoginActivity); we keep only its passToken and turn it into
 * the session (ssecurity + serviceToken) the Mi Home app uses. Requests are signed and RC4-encrypted like Mi Home does.
 * The password never passes through this code.
 */
public class Cloud implements Robot.Link {
    static final String[] SERVERS = {"us", "de", "sg", "cn", "i2", "ru", "tw"};
    private final Context c;
    private String userId, passToken, deviceId, ssecurity, serviceToken, server, did, uid;

    private Cloud(Context c) { this.c = c.getApplicationContext(); load(); }
    private static Cloud one;
    public static synchronized Cloud of(Context c) { if (one == null) one = new Cloud(c); return one; }

    private SharedPreferences p() { return c.getSharedPreferences("nube", Context.MODE_PRIVATE); }
    private void load() {
        SharedPreferences p = p();
        userId = p.getString("userId", null); passToken = p.getString("passToken", null); deviceId = p.getString("deviceId", null);
        ssecurity = p.getString("ssecurity", null); serviceToken = p.getString("serviceToken", null); server = p.getString("server", null); did = p.getString("did", null); uid = p.getString("uid", null);
    }
    private void store() {
        p().edit().putString("userId", userId).putString("passToken", passToken).putString("deviceId", deviceId).putString("ssecurity", ssecurity)
            .putString("serviceToken", serviceToken).putString("server", server).putString("did", did).putString("uid", uid).apply();
    }
    public boolean ready() { return passToken != null && did != null; }
    public String who() { return userId; }
    public void logout() { p().edit().clear().apply(); load(); }

    // ───────────── login ─────────────

    /** Called with the cookies of account.xiaomi.com after the person logged in on Xiaomi's page. Returns a line for the person. */
    public synchronized String finishLogin(String cookies) throws Exception {
        Map<String, String> ck = parseCookies(cookies);
        userId = ck.get("userId"); passToken = ck.get("passToken");
        deviceId = ck.containsKey("deviceId") ? ck.get("deviceId") : randomId();
        if (userId == null || passToken == null) throw new Exception("Xiaomi no terminó el inicio de sesión");
        session();
        String found = findDevice();
        store();
        return found;
    }

    /** passToken → ssecurity + serviceToken. */
    private void session() throws Exception {
        String cookie = "userId=" + userId + "; passToken=" + passToken + "; deviceId=" + deviceId + "; sdkVersion=accountsdk-18.8.15";
        Http r = Http.get("https://account.xiaomi.com/pass/serviceLogin?sid=xiaomiio&_json=true", cookie, true);
        JSONObject o = new JSONObject(r.body.replace("&&&START&&&", ""));
        if (o.optInt("code", -1) != 0 || !o.has("location")) throw new Exception("Tu sesión de Xiaomi caducó: vuelve a iniciarla");
        ssecurity = o.optString("ssecurity", null);
        String loc = o.getString("location");
        Http s = Http.get(loc, cookie, false);
        for (int hop = 0; hop < 4 && s.cookie("serviceToken") == null && s.location != null; hop++) s = Http.get(s.location, cookie, false);
        serviceToken = s.cookie("serviceToken");
        if (ssecurity == null && s.pragma != null) ssecurity = new JSONObject(s.pragma).optString("ssecurity", null);
        if (serviceToken == null || ssecurity == null) throw new Exception("Xiaomi no entregó la sesión");
    }

    /** Looks for the vacuum (same device id as on the Wi-Fi, else any viomi.vacuum) on every region. */
    private String findDevice() throws Exception {
        String want = Home.prefs(c).getString("did", null);
        for (String sv : SERVERS) {
            server = sv;
            try {
                JSONObject r = api("/home/device_list", new JSONObject().put("getVirtualModel", true).put("getHuamiDevices", 1).put("get_split_device", false).put("support_smart_home", true));
                JSONArray list = r.optJSONObject("result") != null ? r.getJSONObject("result").optJSONArray("list") : null;
                for (int i = 0; list != null && i < list.length(); i++) {
                    JSONObject d = list.getJSONObject(i);
                    if ((want != null && want.equals(d.optString("did"))) || (want == null && d.optString("model").startsWith("viomi.vacuum"))) {
                        did = d.optString("did"); uid = d.optString("uid", userId);
                        // bonus: the cloud also knows the token and the address on the Wi-Fi
                        SharedPreferences.Editor e = Home.prefs(c).edit().putString("did", did);
                        if (Miio.validToken(d.optString("token")) && !Miio.validToken(Home.prefs(c).getString("token", null))) e.putString("token", d.optString("token"));
                        if (!d.optString("localip").isEmpty()) e.putString("ip", d.optString("localip"));
                        e.apply();
                        return d.optString("name", "Aspiradora") + " (servidor " + sv + ")";
                    }
                }
            } catch (Exception ignored) { }
        }
        server = null; did = null;
        throw new Exception("Entraste, pero no encontré la aspiradora en tu cuenta");
    }

    // ───────────── calls ─────────────

    @Override public synchronized Object call(String method, Object params) throws Exception {
        if (!ready()) throw new Exception("Sin sesión de Xiaomi");
        JSONObject body = new JSONObject().put("id", (int) (System.currentTimeMillis() % 1000000)).put("method", method).put("params", params == null ? new JSONArray() : params);
        JSONObject r;
        try { r = api("/home/rpc/" + did, body); }
        catch (Expired e) { session(); store(); r = api("/home/rpc/" + did, body); }
        if (r.optInt("code", 0) != 0) throw new Miio.DeviceError(r.optString("message", "error " + r.optInt("code")));
        Object res = r.opt("result");
        if (res instanceof JSONObject && ((JSONObject) res).has("result")) res = ((JSONObject) res).opt("result");
        return res;
    }

    static class Expired extends Exception { }

    /** The floor plan file the robot uploaded (zlib), as Mi Home downloads it. */
    public synchronized byte[] mapFile() throws Exception {
        if (!ready()) throw new Exception("Entra con tu cuenta de Xiaomi para ver el plano");
        if (uid == null) { uid = userId; }
        Exception last = null;
        for (String name : new String[]{"0", "1"}) {
            JSONObject data = new JSONObject().put("obj_name", uid + "/" + did + "/" + name);
            JSONObject r;
            try { r = api("/v2/home/get_interim_file_url", data); }
            catch (Expired e) { session(); store(); r = api("/v2/home/get_interim_file_url", data); }
            JSONObject res = r.optJSONObject("result");
            String url = res == null ? null : res.optString("url", null);
            if (url == null || url.isEmpty()) { last = new Exception("Xiaomi no tiene plano guardado (" + r.optString("message", "sin url") + ")"); continue; }
            Http h = Http.get(url, null, true);
            if (h.code == 200 && h.raw.length > 0) return h.raw;
            last = new Exception("No pude bajar el plano (" + h.code + ")");
        }
        throw last;
    }

    JSONObject api(String path, JSONObject data) throws Exception {
        if (serviceToken == null) { session(); store(); }
        String url = ("cn".equals(server) ? "https://api.io.mi.com/app" : "https://" + server + ".api.io.mi.com/app") + path;
        String nonce = nonce(new SecureRandom(), System.currentTimeMillis());
        String signed = signedNonce(ssecurity, nonce);
        Map<String, String> form = encParams(url, signed, nonce, ssecurity, data.toString());
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : form.entrySet()) b.append(b.length() > 0 ? "&" : "").append(e.getKey()).append('=').append(URLEncoder.encode(e.getValue(), "UTF-8"));
        String cookie = "userId=" + userId + "; yetAnotherServiceToken=" + serviceToken + "; serviceToken=" + serviceToken
            + "; locale=es_ES; timezone=GMT-05:00; is_daylight=0; dst_offset=0; channel=MI_APP_STORE";
        Http h = Http.post(url, cookie, b.toString());
        if (h.code == 401 || h.code == 403) { serviceToken = null; throw new Expired(); }
        if (h.code != 200) throw new Exception("La nube de Xiaomi respondió " + h.code);
        String plain = rc4(signed, h.body.trim(), false);
        return new JSONObject(plain);
    }

    // ───────────── signing (same as the Mi Home app) ─────────────

    static String nonce(SecureRandom rnd, long now) {
        byte[] r = new byte[8]; rnd.nextBytes(r);
        return b64(ByteBuffer.allocate(12).put(r).putInt((int) (now / 60000)).array());
    }
    static String signedNonce(String ssecurity, String nonce) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        d.update(Base64.getDecoder().decode(ssecurity)); d.update(Base64.getDecoder().decode(nonce));
        return b64(d.digest());
    }
    static String signature(String url, String method, String signedNonce, Map<String, String> params) throws Exception {
        List<String> parts = new ArrayList<>();
        parts.add(method.toUpperCase());
        parts.add(url.split("com", 2)[1].replace("/app/", "/"));
        for (Map.Entry<String, String> e : params.entrySet()) parts.add(e.getKey() + "=" + e.getValue());
        parts.add(signedNonce);
        return b64(MessageDigest.getInstance("SHA-1").digest(String.join("&", parts).getBytes(StandardCharsets.UTF_8)));
    }
    static Map<String, String> encParams(String url, String signedNonce, String nonce, String ssecurity, String data) throws Exception {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("data", data);
        p.put("rc4_hash__", signature(url, "POST", signedNonce, p));
        for (Map.Entry<String, String> e : p.entrySet()) e.setValue(rc4(signedNonce, e.getValue(), true));
        p.put("signature", signature(url, "POST", signedNonce, p));
        p.put("ssecurity", ssecurity);
        p.put("_nonce", nonce);
        return p;
    }

    /** RC4 keyed with the signed nonce, first 1024 bytes of keystream dropped. Encrypt: text → base64; decrypt: base64 → text. */
    static String rc4(String keyB64, String in, boolean encrypt) {
        byte[] key = Base64.getDecoder().decode(keyB64);
        int[] S = new int[256]; for (int i = 0; i < 256; i++) S[i] = i;
        for (int i = 0, j = 0; i < 256; i++) { j = (j + S[i] + (key[i % key.length] & 0xff)) & 0xff; int t = S[i]; S[i] = S[j]; S[j] = t; }
        byte[] data = encrypt ? in.getBytes(StandardCharsets.UTF_8) : Base64.getDecoder().decode(in);
        int i = 0, j = 0;
        for (int n = 0; n < 1024 + data.length; n++) {
            i = (i + 1) & 0xff; j = (j + S[i]) & 0xff; int t = S[i]; S[i] = S[j]; S[j] = t;
            int k = S[(S[i] + S[j]) & 0xff];
            if (n >= 1024) data[n - 1024] ^= (byte) k;
        }
        return encrypt ? b64(data) : new String(data, StandardCharsets.UTF_8);
    }

    static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }
    static String randomId() {
        String a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"; SecureRandom r = new SecureRandom(); StringBuilder s = new StringBuilder();
        for (int i = 0; i < 16; i++) s.append(a.charAt(r.nextInt(a.length()))); return s.toString();
    }
    static Map<String, String> parseCookies(String s) {
        Map<String, String> m = new LinkedHashMap<>();
        if (s != null) for (String part : s.split(";")) { int e = part.indexOf('='); if (e > 0) m.put(part.substring(0, e).trim(), part.substring(e + 1).trim()); }
        return m;
    }

    /** Minimal HTTP with the cookies and headers Xiaomi expects. */
    static class Http {
        int code; String body = ""; byte[] raw = new byte[0]; String location, pragma; final List<String> setCookies = new ArrayList<>();
        static final String UA = "Android-13-7.4.200-Luma-" + randomId() + " APP/xiaomi.smarthome APPV/62830";

        static Http get(String url, String cookie, boolean follow) throws Exception { return go(url, cookie, null, follow); }
        static Http post(String url, String cookie, String form) throws Exception { return go(url, cookie, form, false); }

        private static Http go(String url, String cookie, String form, boolean follow) throws Exception {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(10000); h.setReadTimeout(15000); h.setInstanceFollowRedirects(follow);
            h.setRequestProperty("User-Agent", UA); h.setRequestProperty("Accept-Encoding", "identity");
            if (cookie != null) h.setRequestProperty("Cookie", cookie);
            if (form != null) {
                h.setRequestMethod("POST"); h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                h.setRequestProperty("x-xiaomi-protocal-flag-cli", "PROTOCAL-HTTP2");
                h.setRequestProperty("MIOT-ENCRYPT-ALGORITHM", "ENCRYPT-RC4");
                try (OutputStream o = h.getOutputStream()) { o.write(form.getBytes(StandardCharsets.UTF_8)); }
            }
            Http r = new Http(); r.code = h.getResponseCode();
            r.location = h.getHeaderField("Location"); r.pragma = h.getHeaderField("extension-pragma");
            List<String> sc = h.getHeaderFields().get("Set-Cookie"); if (sc != null) r.setCookies.addAll(sc);
            InputStream in = r.code >= 400 ? h.getErrorStream() : h.getInputStream();
            if (in != null) { ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] k = new byte[8192]; for (int n; (n = in.read(k)) > 0; ) b.write(k, 0, n); r.raw = b.toByteArray(); r.body = b.toString("UTF-8"); in.close(); }
            return r;
        }
        String cookie(String name) {
            for (String s : setCookies) { String first = s.split(";")[0]; if (first.startsWith(name + "=")) return first.substring(name.length() + 1); }
            return null;
        }
    }
}
