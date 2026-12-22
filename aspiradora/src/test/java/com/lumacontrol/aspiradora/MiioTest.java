package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import org.junit.Test;

public class MiioTest {
    static final String TOKEN = "00112233445566778899aabbccddeeff";
    static final String JSON = "{\"id\":7,\"method\":\"get_prop\",\"params\":[\"battary_life\"]}";
    // Made with Python hashlib + openssl enc -aes-128-cbc, following the miIO spec.
    static final String PACKET = "21310060000000000123abcd000003e8702a3eae41568483fac50c23c22be3877fe3a69e29c435227b660672ab46b6d98a6a6a46fe36ad11cb5afd37a8185d7a110d4c5888d5013fcb449c68f0017eeb825abf38d1f1b32a33d3135bf98a4b8c";

    @Test public void encodesLikeReference() throws Exception {
        byte[] p = new Miio("127.0.0.1", TOKEN).encode(JSON, 0x0123abcd, 1000);
        StringBuilder sb = new StringBuilder(); for (byte b : p) sb.append(String.format("%02x", b));
        assertEquals(PACKET, sb.toString());
    }

    @Test public void decodesReference() throws Exception {
        assertEquals(JSON, new Miio("127.0.0.1", TOKEN).decode(Miio.hex(PACKET)));
    }

    @Test public void rejectsOtherToken() throws Exception {
        assertNull(new Miio("127.0.0.1", "ffeeddccbbaa99887766554433221100").decode(Miio.hex(PACKET)));
    }

    @Test public void tokenCheck() {
        assertTrue(Miio.validToken(" 00112233445566778899AABBCCDDEEFF "));
        assertFalse(Miio.validToken("0011"));
    }

    @Test public void positionsBothFormats() throws Exception {
        java.util.List<double[]> a = Robot.parsePositions(new org.json.JSONArray("[1.5,-0.25,90,1, 2.0,0.5,0,1]"));
        assertEquals(2, a.size()); assertEquals(-0.25, a.get(0)[1], 1e-9);
        java.util.List<double[]> b = Robot.parsePositions(new org.json.JSONArray("[\"0|1|1.25|2.5|0|45|0\"]"));
        assertEquals(1, b.size()); assertEquals(2.5, b.get(0)[1], 1e-9); assertEquals(45, b.get(0)[2], 1e-9);
    }

    @Test public void errorText() {
        assertEquals("Ruedas atascadas", Robot.errorText(501));
        assertNull(Robot.errorText(2105));
    }
}
