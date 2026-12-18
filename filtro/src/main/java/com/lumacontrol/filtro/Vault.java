package com.lumacontrol.filtro;

import android.content.*;
import android.graphics.Bitmap;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.security.keystore.*;
import org.json.*;
import java.io.*;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Hidden vault: files encrypted (AES-256-GCM) inside the app's private storage with a key in the phone's secure chip.
 * The key only works for 2 minutes after your fingerprint/face/PIN. The originals are deleted from WhatsApp.
 */
class Vault {
    static final String ALIAS = "luma_vault";
    static final int AUTH = BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    static File dir(Context c) { File d = new File(c.getFilesDir(), "vault"); d.mkdirs(); return d; }

    static void unlock(android.app.Activity a, String why, Runnable ok) { unlock(a, why, ok, null); }
    static void unlock(android.app.Activity a, String why, Runnable ok, Runnable no) {
        new BiometricPrompt.Builder(a).setTitle("Bóveda").setSubtitle(why).setAllowedAuthenticators(AUTH).build()
            .authenticate(new CancellationSignal(), a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { ok.run(); }
                @Override public void onAuthenticationError(int code, CharSequence m) { if (no != null) no.run(); }
            });
    }
    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if (!ks.containsAlias(ALIAS)) {
            KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
                .setUserAuthenticationRequired(true).setUserAuthenticationParameters(120, KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL).build());
            g.generateKey();
        }
        return (SecretKey) ks.getKey(ALIAS, null);
    }
    static void encrypt(InputStream in, File out) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key());
        try (FileOutputStream fo = new FileOutputStream(out)) {
            fo.write(c.getIV());
            long sum = 0; try (CipherOutputStream co = new CipherOutputStream(fo, c)) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) { co.write(b, 0, n); sum += n; } }
            if (out.length() != 12 + sum + 16) throw new IOException("incomplete"); // the stream can swallow the error: an original is never deleted over this
        }
    }
    static byte[] decrypt(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] iv = new byte[12]; if (in.read(iv) != 12) throw new IOException();
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return c.doFinal(in.readAllBytes());
        }
    }
    /** Encrypts the item + a thumbnail into the vault. Returns the vault id or null. */
    static String add(Context ctx, Media.Item it) {
        String id = UUID.randomUUID().toString();
        File data = new File(dir(ctx), id + ".bin"), th = new File(dir(ctx), id + ".th");
        try (InputStream in = ctx.getContentResolver().openInputStream(it.uri)) {
            encrypt(in, data);
            Bitmap b = Media.thumb(ctx, it, 360);
            if (b != null) { ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 80, o); encrypt(new ByteArrayInputStream(o.toByteArray()), th); }
            JSONObject m = new JSONObject().put("name", it.name).put("video", it.video).put("date", it.date).put("size", it.size);
            try (FileWriter w = new FileWriter(new File(dir(ctx), id + ".json"))) { w.write(m.toString()); }
            return id;
        } catch (Exception e) { data.delete(); th.delete(); return null; }
    }
    static void remove(Context c, String id) { for (String ext : new String[]{".bin", ".th", ".json"}) new File(dir(c), id + ext).delete(); }
    static class Entry { String id, name; boolean video; long date, size; }
    static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        File[] fs = dir(c).listFiles((d, n) -> n.endsWith(".json"));
        if (fs != null) for (File f : fs) try (FileInputStream in = new FileInputStream(f)) {
            JSONObject o = new JSONObject(new String(in.readAllBytes(), "UTF-8"));
            Entry e = new Entry(); e.id = f.getName().replace(".json", ""); e.name = o.optString("name"); e.video = o.optBoolean("video"); e.date = o.optLong("date"); e.size = o.optLong("size"); out.add(e);
        } catch (Exception ignored) {}
        out.sort((a, b) -> Long.compare(b.date, a.date));
        return out;
    }
    /** Moves out of the vault into Pictures/WhatsApp guardadas. */
    static boolean export(Context c, Entry e) {
        try {
            byte[] data = decrypt(new File(dir(c), e.id + ".bin"));
            ContentValues v = new ContentValues();
            v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, e.name); v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, Media.KEEP_DIR);
            android.net.Uri col = e.video ? android.provider.MediaStore.Video.Media.getContentUri("external_primary") : android.provider.MediaStore.Images.Media.getContentUri("external_primary");
            android.net.Uri dst = c.getContentResolver().insert(col, v);
            try (OutputStream o = c.getContentResolver().openOutputStream(dst)) { o.write(data); }
            remove(c, e.id); return true;
        } catch (Throwable ex) { return false; }
    }
}
