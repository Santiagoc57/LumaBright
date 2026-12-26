package com.lumacontrol.via;

import static org.junit.Assert.*;
import org.junit.Test;

public class WeeklyTest {
    @Test public void onceAWeek() {
        long now = 1_800_000_000_000L;
        assertTrue("never made", Weekly.due(0, now));
        assertFalse(Weekly.due(now - 6 * Weekly.DAY, now));
        assertTrue(Weekly.due(now - 7 * Weekly.DAY, now));
        assertTrue("the clock went back", Weekly.due(now + Weekly.DAY, now));
    }
    @Test public void onlyDrive() {
        assertTrue(Cloud.drive("com.google.android.apps.docs.storage"));
        assertFalse(Cloud.drive("com.android.externalstorage.documents"));
        assertFalse(Cloud.drive(null));
    }
    @Test public void folderName() {
        assertEquals("Luma", Weekly.folder("content://com.android.externalstorage.documents/tree/primary:Documents/Luma"));
        assertEquals("Documents", Weekly.folder("content://com.android.externalstorage.documents/tree/primary:Documents"));
    }
}
