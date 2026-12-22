package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import java.util.Map;
import org.junit.Test;

/** Reference values made with an independent Python version of Mi Home's signing (hashlib + RC4-drop1024). */
public class CloudTest {
    static final String SSEC = "AAECAwQFBgcICQoLDA0ODw==", NONCE = "ZGVmZ2hpamtsbW5v";

    @Test public void signedNonce() throws Exception {
        assertEquals("+JfC+ScjV+jXa9PgCRtBpAfTWAAwPFTV0LabBt47GcA=", Cloud.signedNonce(SSEC, NONCE));
    }

    @Test public void encryptedForm() throws Exception {
        String sn = Cloud.signedNonce(SSEC, NONCE);
        Map<String, String> p = Cloud.encParams("https://us.api.io.mi.com/app/home/rpc/123", sn, NONCE, SSEC, "{\"method\":\"get_prop\",\"params\":[\"battary_life\"]}");
        assertEquals("cBCAspLPmiEVG3ExVKElTa7h5qteFyKqIxOLNImTEWMO1CafAxfc/gJhrAA3mKw=", p.get("data"));
        assertEquals("QgPco7Sfpwl+dgIFf7s0RJbYxsUhRhOsBASVeg==", p.get("rc4_hash__"));
        assertEquals("dks+iXLqHdaIVqk4hD/MpQcBc4U=", p.get("signature"));
        assertEquals(SSEC, p.get("ssecurity")); assertEquals(NONCE, p.get("_nonce"));
    }

    @Test public void rc4RoundTrip() {
        String sn = "+JfC+ScjV+jXa9PgCRtBpAfTWAAwPFTV0LabBt47GcA=";
        assertEquals("{\"code\":0,\"result\":[87]}", Cloud.rc4(sn, Cloud.rc4(sn, "{\"code\":0,\"result\":[87]}", true), false));
    }

    @Test public void cookies() {
        Map<String, String> m = Cloud.parseCookies("deviceId=abc; userId=123; passToken=V1:x=y==");
        assertEquals("123", m.get("userId")); assertEquals("V1:x=y==", m.get("passToken"));
    }
}
