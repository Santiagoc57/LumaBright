package com.lumacontrol.filtro;

import static org.junit.Assert.*;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** Finding the same photos again after the phone gave them other numbers. */
public class KeysTest {
    private static Map<String, String> map(String... kv) { Map<String, String> m = new HashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]); return m; }
    private static Set<String> set(String... s) { return new HashSet<>(Arrays.asList(s)); }

    @Test public void samePhoneKeepsNumbers() { Map<String, String> m = map("1", "a.jpg|10", "2", "b.jpg|20"); Keys k = new Keys(m, m, set(), set()); assertEquals("1", k.apply("1")); assertEquals("2", k.apply("2")); }
    @Test public void otherPhoneByNameAndSize() { Keys k = new Keys(map("1", "a.jpg|10", "2", "b.jpg|20"), map("2", "a.jpg|10", "9", "b.jpg|20"), set(), set()); assertEquals("2", k.apply("1")); assertEquals("9", k.apply("2")); }
    @Test public void anotherPhotoWithTheOldNumberIsNeverTaken() { Keys k = new Keys(map("1", "a.jpg|10"), map("1", "otra.jpg|99"), set(), set()); assertNull(k.apply("1")); }
    @Test public void sameNameOtherSizeIsAnotherPhoto() { assertNull(new Keys(map("1", "a.jpg|10"), map("5", "a.jpg|11"), set(), set()).apply("1")); }
    @Test public void twoEqualFilesGetOneEach() { Keys k = new Keys(map("1", "a.jpg|10", "2", "a.jpg|10"), map("7", "a.jpg|10", "8", "a.jpg|10"), set(), set()); assertEquals(set("7", "8"), set(k.apply("1"), k.apply("2"))); }
    @Test public void trashAndExamplesSurvive() { Keys k = new Keys(map(), map(), set("5"), set("6", "b7")); assertEquals("5", k.apply("5")); assertEquals("b6", k.apply("6")); assertEquals("b7", k.apply("b7")); assertNull(k.apply("8")); }
    @Test public void setsKeepTheRulePart() { Keys k = new Keys(map("1", "a|1"), map("3", "a|1"), set(), set()); assertEquals(set("3|🐾 Michi", "3"), k.set(Arrays.asList("1|🐾 Michi", "1", "44"))); }
    @Test public void textFiles() throws Exception { Keys k = new Keys(map("1", "a|1"), map("3", "a|1"), set(), set()); ByteArrayOutputStream o = new ByteArrayOutputStream(); k.lines(new ByteArrayInputStream("1 -55\n2 66\n".getBytes()), o); assertEquals("3 -55\n", o.toString()); }
    @Test public void binaryFiles() throws Exception {
        Keys k = new Keys(map("1", "a|1", "2", "b|2"), map("3", "a|1"), set(), set()); ByteArrayOutputStream raw = new ByteArrayOutputStream(); DataOutputStream d = new DataOutputStream(raw);
        d.writeUTF("2"); d.writeByte(1); d.writeInt(8); d.writeUTF("1"); d.writeByte(2); d.writeInt(5); d.writeInt(6); d.writeUTF("1"); d.writeByte(2); d.writeInt(5); // the last one was cut
        ByteArrayOutputStream o = new ByteArrayOutputStream(); k.records(new ByteArrayInputStream(raw.toByteArray()), o, -4); DataInputStream i = new DataInputStream(new ByteArrayInputStream(o.toByteArray()));
        assertEquals("3", i.readUTF()); assertEquals(2, i.readByte()); assertEquals(5, i.readInt()); assertEquals(6, i.readInt()); assertEquals(0, i.available());
    }
}
