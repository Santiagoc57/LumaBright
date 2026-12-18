package com.lumacontrol.filtro;

import static org.junit.Assert.*;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** The locked file: what goes in comes out, and anything wrong is noticed. */
public class BoxTest {
    private static byte[] lock(byte[] d, String p) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); try (Box.Out b = new Box.Out(o, p.toCharArray())) { b.write(d); } return o.toByteArray(); }
    private static byte[] open(byte[] d, String p) throws IOException { try (Box.In b = new Box.In(new ByteArrayInputStream(d), p.toCharArray())) { return b.readAllBytes(); } }
    private static byte[] data(int n) { byte[] b = new byte[n]; new Random(n).nextBytes(b); return b; }
    private static void bad(byte[] d, String p) { try { open(d, p); fail("should not open"); } catch (Box.Bad ok) { } catch (IOException e) { fail("wrong error " + e); } }

    @Test public void roundTripAtEveryEdge() throws Exception { for (int n : new int[]{0, 1, Box.PIECE - 1, Box.PIECE, Box.PIECE + 1, Box.PIECE * 2 + 7}) assertArrayEquals("size " + n, data(n), open(lock(data(n), "clave larga"), "clave larga")); }
    @Test public void wrongPassword() throws Exception { bad(lock(data(100), "clave larga"), "otra clave"); }
    @Test public void changedByte() throws Exception { byte[] d = lock(data(5000), "clave larga"); d[d.length - 30] ^= 1; bad(d, "clave larga"); }
    @Test public void cutBetweenPieces() throws Exception { byte[] d = lock(data(Box.PIECE + 50), "clave larga"); bad(Arrays.copyOf(d, 30 + 5 + Box.PIECE + 16), "clave larga"); }
    @Test public void cutPieceMarkedAsLast() throws Exception { byte[] d = Arrays.copyOf(lock(data(Box.PIECE + 50), "clave larga"), 30 + 5 + Box.PIECE + 16); d[30] = 1; bad(d, "clave larga"); }
    @Test public void notOurs() { bad("hola, soy un texto cualquiera y no una copia".getBytes(), "clave larga"); bad(new byte[0], "clave larga"); }
}
