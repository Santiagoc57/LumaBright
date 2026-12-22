package com.lumacontrol.aspiradora;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Xiaomi miIO protocol over UDP 54321, on the home Wi-Fi only.
 * Packet: 32-byte header (0x2131, length, 0, device id, stamp, MD5 checksum) + AES-128-CBC JSON.
 * key = MD5(token), iv = MD5(key + token), checksum = MD5(header[0..16] + token + payload).
 */
public class Miio implements Robot.Link {
    public volatile int attempts = 4;
    public static final int PORT = 54321;
    private final byte[] token, key, iv;
    private String ip;
    private int deviceId = -1, stamp; private long stampAt;
    private int msgId = (int) (System.currentTimeMillis() / 1000 % 100000) * 10;

    public Miio(String ip, String tokenHex) {
        this.ip = ip; this.token = hex(tokenHex);
        if (token.length != 16) throw new IllegalArgumentException("El token debe tener 32 caracteres");
        key = md5(token); iv = md5(cat(key, token));
    }

    /** Lets the app pin our sockets to the Wi-Fi, so a weak Wi-Fi doesn't send them out over mobile data. */
    public interface Binder { void bind(DatagramSocket s) throws Exception; }
    public static volatile Binder binder;
    static DatagramSocket socket() throws Exception {
        DatagramSocket s = new DatagramSocket();
        Binder b = binder; if (b != null) try { b.bind(s); } catch (Exception ignored) { }
        return s;
    }

    public void setIp(String ip) { if (!ip.equals(this.ip)) { this.ip = ip; deviceId = -1; } }
    public String ip() { return ip; }

    /** Sends one command and returns its "result" (usually a JSONArray). Throws on timeout or device error. */
    @Override public synchronized Object call(String method, Object params) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < attempts; attempt++) {
            try {
                if (deviceId == -1 || attempt == 2) hello();
                int id = ++msgId;
                JSONObject req = new JSONObject().put("id", id).put("method", method).put("params", params == null ? new JSONArray() : params);
                int st = stamp + (int) ((System.currentTimeMillis() - stampAt) / 1000);
                byte[] pkt = encode(req.toString(), deviceId, st);
                try (DatagramSocket s = socket()) {
                    s.setSoTimeout(2500);
                    s.send(new DatagramPacket(pkt, pkt.length, InetAddress.getByName(ip), PORT));
                    byte[] buf = new byte[65535];
                    while (true) {
                        DatagramPacket r = new DatagramPacket(buf, buf.length); s.receive(r);
                        String json = decode(Arrays.copyOf(buf, r.getLength()));
                        if (json == null) continue;
                        JSONObject o = new JSONObject(json);
                        if (o.optInt("id", id) != id) continue; // late reply to an older call
                        if (o.has("error")) throw new DeviceError(o.get("error").toString());
                        return o.opt("result");
                    }
                }
            } catch (DeviceError e) { throw e; }
            catch (SocketTimeoutException e) { last = e; msgId += 100; }
        }
        throw last != null ? last : new Exception("Sin respuesta");
    }

    public static class DeviceError extends Exception { DeviceError(String m) { super(m); } }

    private void hello() throws Exception {
        byte[] h = helloPacket();
        try (DatagramSocket s = socket()) {
            s.setSoTimeout(2000);
            s.send(new DatagramPacket(h, h.length, InetAddress.getByName(ip), PORT));
            byte[] buf = new byte[64]; DatagramPacket r = new DatagramPacket(buf, buf.length); s.receive(r);
            ByteBuffer b = ByteBuffer.wrap(buf);
            deviceId = b.getInt(8); stamp = b.getInt(12); stampAt = System.currentTimeMillis();
        }
    }

    /** Broadcasts a hello on the Wi-Fi and returns the IPs that answered (with their device id). */
    public static java.util.List<String[]> discover(int waitMs) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        try (DatagramSocket s = socket()) {
            s.setBroadcast(true); s.setSoTimeout(400);
            byte[] h = helloPacket();
            s.send(new DatagramPacket(h, h.length, InetAddress.getByName("255.255.255.255"), PORT));
            long end = System.currentTimeMillis() + waitMs;
            byte[] buf = new byte[64];
            while (System.currentTimeMillis() < end) {
                try {
                    DatagramPacket r = new DatagramPacket(buf, buf.length); s.receive(r);
                    if (r.getLength() == 32 && (buf[0] & 0xff) == 0x21 && (buf[1] & 0xff) == 0x31) {
                        String a = r.getAddress().getHostAddress();
                        boolean dup = false; for (String[] x : out) dup |= x[0].equals(a);
                        if (!dup) out.add(new String[]{a, Integer.toUnsignedString(ByteBuffer.wrap(buf).getInt(8))});
                    }
                } catch (SocketTimeoutException ignored) { }
            }
        } catch (Exception ignored) { }
        return out;
    }

    static byte[] helloPacket() {
        byte[] h = new byte[32]; Arrays.fill(h, (byte) 0xff);
        h[0] = 0x21; h[1] = 0x31; h[2] = 0; h[3] = 0x20;
        return h;
    }

    byte[] encode(String json, int devId, int st) throws Exception {
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        byte[] enc = c.doFinal(json.getBytes(StandardCharsets.UTF_8));
        ByteBuffer b = ByteBuffer.allocate(32 + enc.length);
        b.putShort((short) 0x2131).putShort((short) (32 + enc.length)).putInt(0).putInt(devId).putInt(st);
        b.put(token); b.put(enc);
        byte[] pkt = b.array();
        byte[] sum = md5(pkt); // checksum over the packet with the token in the checksum slot
        System.arraycopy(sum, 0, pkt, 16, 16);
        return pkt;
    }

    /** Returns the decrypted JSON, or null if the packet is not a valid reply for this token. */
    String decode(byte[] pkt) throws Exception {
        if (pkt.length <= 32) return null;
        byte[] check = pkt.clone(); System.arraycopy(token, 0, check, 16, 16);
        if (!Arrays.equals(md5(check), Arrays.copyOfRange(pkt, 16, 32))) return null;
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        byte[] plain = c.doFinal(pkt, 32, pkt.length - 32);
        int n = plain.length; while (n > 0 && plain[n - 1] == 0) n--; // some firmwares end with \0
        return new String(plain, 0, n, StandardCharsets.UTF_8);
    }

    static byte[] md5(byte[] d) { try { return MessageDigest.getInstance("MD5").digest(d); } catch (Exception e) { throw new RuntimeException(e); } }
    static byte[] cat(byte[] a, byte[] b) { ByteArrayOutputStream o = new ByteArrayOutputStream(); o.write(a, 0, a.length); o.write(b, 0, b.length); return o.toByteArray(); }
    static byte[] hex(String s) {
        s = s == null ? "" : s.trim().toLowerCase().replaceAll("[^0-9a-f]", "");
        byte[] r = new byte[s.length() / 2];
        for (int i = 0; i < r.length; i++) r[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return r;
    }
    public static boolean validToken(String s) { return s != null && s.trim().matches("(?i)[0-9a-f]{32}"); }
}
