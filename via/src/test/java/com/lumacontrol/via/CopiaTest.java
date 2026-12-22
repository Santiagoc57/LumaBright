package com.lumacontrol.via;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

/** The same Copia.java goes in Luma Control and Luma Clima. */
public class CopiaTest {
    static Map<String, Object> full() {
        Map<String, Object> m = new HashMap<>();
        m.put("voice", true); m.put("cityM", 300); m.put("since", 1766400000123L); m.put("rate", 0.9f);
        m.put("trips", "[{\"t\":1766400000123,\"km\":12.5}]"); m.put("name", "Éxito «Poblado» \"10\"\n🚗"); m.put("cars", new HashSet<>(Arrays.asList("AA:BB", "CC:DD"))); m.put("none", new HashSet<String>());
        return m;
    }
    static String bad(String text) { try { Copia.read(text, "via", k -> true); return null; } catch (Copia.Bad e) { return e.getMessage(); } }

    @Test public void everythingComesBackTheSame() throws Exception {
        Copia c = Copia.read(Copia.write("via", 77, full(), k -> true), "via", k -> true);
        assertEquals(full(), c.values); assertEquals(77, c.made);
    }
    @Test public void whatDoesNotTravelStaysOutBothWays() throws Exception {
        assertFalse(Copia.write("via", 1, full(), k -> !k.equals("trips")).contains("km"));
        assertFalse(Copia.read(Copia.write("via", 1, full(), k -> true), "via", k -> !k.equals("trips")).values.containsKey("trips"));
    }
    @Test public void onlyItsOwnCopies() throws Exception {
        String s = Copia.write("clima", 1, full(), k -> true);
        assertTrue(bad(s).contains("otra app"));
        assertTrue(bad(s.replace("\"luma\": 1", "\"luma\": 2").replace("clima", "via")).contains("más nueva"));
        assertNotNull(bad("")); assertNotNull(bad("hola")); assertNotNull(bad("{}")); assertNotNull(bad("[1]")); assertNotNull(bad("{\"luma\":1,\"app\":\"via\"}")); assertNotNull(bad("{\"luma\":1,\"app\":\"via\",\"prefs\":{}}"));
        String whole = Copia.write("via", 1, full(), k -> true);
        assertNotNull(bad(whole.substring(0, whole.length() / 2)));
    }
    @Test public void oldExportsOfControlStillWork() throws Exception {
        String old = "{\"luma\":1,\"prefs\":{\"bias\":{\"i\":-10},\"night\":{\"b\":true},\"mutedApps\":{\"set\":[\"com.x\"]}}}";
        Copia c = Copia.read(old, "control", k -> true);
        assertEquals(-10, c.values.get("bias")); assertEquals(true, c.values.get("night")); assertEquals(0, c.made);
        assertNotNull(bad(old));
    }
    @Test public void tripsAddUpWithoutRepeating() throws Exception {
        String now = "[{\"t\":1,\"km\":1},{\"t\":3,\"km\":3}]", then = "[{\"t\":1,\"km\":1},{\"t\":2,\"km\":2}]";
        assertEquals("[1, 2, 3]", ids(Copia.union(now, then, "t")).toString());
        assertEquals("[1, 3]", ids(Copia.union(now, null, "t")).toString());
        assertEquals("[1, 2]", ids(Copia.union("broken", then, "t")).toString());
    }
    static List<Long> ids(String s) throws Exception { List<Long> l = new ArrayList<>(); org.json.JSONArray a = new org.json.JSONArray(s); for (int i = 0; i < a.length(); i++) l.add(a.getJSONObject(i).getLong("t")); return l; }
    @Test public void saysWhatItHas() {
        List<String> l = new ArrayList<>(); assertEquals("", Copia.join(l));
        Copia.say(l, 40, "viaje", "viajes"); Copia.say(l, 0, "nota", "notas"); Copia.say(l, 1, "cámara", "cámaras");
        assertEquals("40 viajes y 1 cámara", Copia.join(l)); l.add("más"); assertEquals("40 viajes, 1 cámara y más", Copia.join(l));
        assertEquals(1, Copia.count("[{}]")); assertEquals(0, Copia.count(null)); assertEquals(0, Copia.count("x"));
    }
}
