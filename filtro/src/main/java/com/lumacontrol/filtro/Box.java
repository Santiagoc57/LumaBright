package com.lumacontrol.filtro;

import java.io.*;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.*;

/**
 * A file locked with a password: PBKDF2-HMAC-SHA256 → AES-256-GCM in 1 MB pieces, so it never needs the whole file in memory.
 * Each piece carries its number (in the nonce) and whether it is the last one (authenticated): reordering, editing or cutting the file is detected.
 * Plain Java, no Android: covered by unit tests.
 */
final class Box {
    static final int PIECE = 1 << 20, ROUNDS = 310_000;
    private static final byte[] MAGIC = {'L', 'U', 'M', 'A', 'B', '1'};
    /** Wrong password, or the file was changed or is incomplete. */
    static class Bad extends IOException { Bad(String m) { super(m); } }

    private static SecretKeySpec key(char[] pass, byte[] salt) throws IOException {
        try { PBEKeySpec s = new PBEKeySpec(pass, salt, ROUNDS, 256); byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(s).getEncoded(); s.clearPassword(); return new SecretKeySpec(k, "AES"); }
        catch (java.security.GeneralSecurityException e) { throw new IOException(e); }
    }
    private static byte[] run(int mode, SecretKeySpec k, byte[] nonce, int n, boolean last, byte[] in, int len) throws java.security.GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(mode, k, new GCMParameterSpec(128, ByteBuffer.allocate(12).put(nonce).putInt(n).array())); c.updateAAD(new byte[]{(byte) (last ? 1 : 0)}); return c.doFinal(in, 0, len);
    }
    static class Out extends OutputStream {
        private final DataOutputStream out; private final SecretKeySpec key; private final byte[] nonce = new byte[8], buf = new byte[PIECE]; private int at, n; private boolean closed;
        Out(OutputStream o, char[] pass) throws IOException { out = new DataOutputStream(new BufferedOutputStream(o)); byte[] salt = new byte[16]; SecureRandom r = new SecureRandom(); r.nextBytes(salt); r.nextBytes(nonce); key = key(pass, salt); out.write(MAGIC); out.write(salt); out.write(nonce); }
        private void flushPiece(boolean last) throws IOException { try { byte[] e = run(Cipher.ENCRYPT_MODE, key, nonce, n++, last, buf, at); out.writeBoolean(last); out.writeInt(e.length); out.write(e); at = 0; } catch (java.security.GeneralSecurityException x) { throw new IOException(x); } }
        @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }
        @Override public void write(byte[] b, int off, int len) throws IOException { while (len > 0) { if (at == PIECE) flushPiece(false); int k = Math.min(len, PIECE - at); System.arraycopy(b, off, buf, at, k); at += k; off += k; len -= k; } }
        @Override public void close() throws IOException { if (closed) return; closed = true; flushPiece(true); out.flush(); out.close(); Arrays.fill(buf, (byte) 0); }
    }
    static class In extends InputStream {
        private final DataInputStream in; private final SecretKeySpec key; private final byte[] nonce = new byte[8]; private byte[] buf = new byte[0]; private int at, n; private boolean last;
        In(InputStream i, char[] pass) throws IOException {
            in = new DataInputStream(new BufferedInputStream(i)); byte[] m = new byte[MAGIC.length], salt = new byte[16];
            try { in.readFully(m); if (!Arrays.equals(m, MAGIC)) throw new Bad("No es una copia de Luma Filtro"); in.readFully(salt); in.readFully(nonce); } catch (EOFException e) { throw new Bad("No es una copia de Luma Filtro"); }
            key = key(pass, salt); next();
        }
        private void next() throws IOException {
            try { boolean l = in.readBoolean(); int len = in.readInt(); if (len < 16 || len > PIECE + 16) throw new Bad("La copia está dañada"); byte[] e = new byte[len]; in.readFully(e); buf = run(Cipher.DECRYPT_MODE, key, nonce, n, l, e, len); at = 0; n++; last = l; }
            catch (EOFException e) { throw new Bad("La copia está incompleta"); } catch (java.security.GeneralSecurityException e) { throw new Bad(n == 0 ? "La contraseña no es correcta" : "La copia está dañada"); }
        }
        @Override public int read() throws IOException { byte[] b = new byte[1]; return read(b, 0, 1) < 0 ? -1 : b[0] & 255; }
        @Override public int read(byte[] b, int off, int len) throws IOException { if (len == 0) return 0; while (at == buf.length) { if (last) return -1; next(); } int k = Math.min(len, buf.length - at); System.arraycopy(buf, at, b, off, k); at += k; return k; }
        /** Reads to the very end: proves nothing is missing. */
        void finish() throws IOException { byte[] b = new byte[65536]; while (read(b, 0, b.length) >= 0) { } }
        @Override public void close() throws IOException { in.close(); }
    }
    private Box() {}
}
