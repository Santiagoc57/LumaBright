package com.lumacontrol.filtro;

import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class) @Config(sdk = 34, application = android.app.Application.class)
public class UpdateTest {
    private static final String REL = "[{\"tag_name\":\"via-v9.0\",\"assets\":[{\"browser_download_url\":\"https://github.com/Santiagoc57/X/releases/download/a/v.apk\"}]},"
        + "{\"tag_name\":\"clima-v1.9\",\"body\":\"a\",\"assets\":[{\"browser_download_url\":\"https://github.com/Santiagoc57/X/releases/download/a/9.apk\"}]},"
        + "{\"tag_name\":\"clima-v1.10\",\"body\":\"nuevo\",\"assets\":[{\"browser_download_url\":\"https://github.com/Santiagoc57/X/releases/download/a/10.apk\"}]},"
        + "{\"tag_name\":\"clima-v3.0\",\"draft\":true,\"assets\":[{\"browser_download_url\":\"https://github.com/Santiagoc57/X/releases/download/a/3.apk\"}]},"
        + "{\"tag_name\":\"clima-v2.0\",\"assets\":[{\"browser_download_url\":\"https://example.com/otra.apk\"}]}]";
    @Test public void offersTheHighestVersionOfThisApp() throws Exception { String[] n = Update.pick(REL, "clima"); assertEquals("1.10", n[0]); assertTrue(n[1].endsWith("/10.apk")); assertEquals("nuevo", n[2]); assertNull(Update.pick(REL, "cine")); }
    @Test public void comparesVersionsAsNumbers() { assertTrue(Update.newer("1.10", "1.9")); assertTrue(Update.newer("1.2.1", "1.2")); assertFalse(Update.newer("1.2", "1.2")); assertFalse(Update.newer("1.2", "1.2.1")); assertTrue(Update.newer("2.0", "1.9.9")); }
}
