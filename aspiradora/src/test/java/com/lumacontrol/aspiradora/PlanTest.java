package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.Deflater;
import org.junit.Test;

public class PlanTest {
    static byte[] zlib(byte[] d) { Deflater z = new Deflater(); z.setInput(d); z.finish(); ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] k = new byte[4096]; while (!z.finished()) o.write(k, 0, z.deflate(k)); return o.toByteArray(); }

    @Test public void imageDockRobotAndRooms() throws Exception {
        int id = 0x12345678, w = 3, h = 2;
        ByteBuffer b = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x2 | 0x8 | 0x80);
        b.putInt(id).put(new byte[8]).putInt(h).putInt(w).put(new byte[20]).put(new byte[]{0, 10, (byte) 255, 1, 11, 61}); // image
        b.putInt(id).putFloat(0.5f).putFloat(-0.25f).putFloat(0f);                    // dock
        b.putInt(id).put(new byte[5]).putFloat(1100f).putFloat(1100f).putFloat(0f);  // robot unknown
        byte[] raw = new byte[b.position()]; b.flip(); b.get(raw);
        Plan p = Plan.parse(zlib(raw));
        assertEquals(3, p.width); assertEquals(2, p.height);
        assertArrayEquals(new double[]{0.5, -0.25, 0}, p.dock, 1e-6);
        assertNull(p.robot);
        assertEquals(java.util.Set.of(10, 11), p.boxes.keySet()); // 61 = room 11 selected
        assertArrayEquals(new int[]{1, 1, 2, 1}, p.boxes.get(11)); assertArrayEquals(new int[]{1, 0, 1, 0}, p.boxes.get(10));
        assertEquals(-20.0, Plan.toM(0), 1e-9);
    }
}
