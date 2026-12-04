package com.lumacontrol.clima;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.*;
import java.util.Locale;

/** Animated rain radar: Leaflet map + RainViewer frames, pinch-zoom and timeline. */
public class RadarActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        WebView w = new WebView(this);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        w.setWebViewClient(new WebViewClient());
        w.setBackgroundColor(0xff10151c);
        setContentView(w);
        String html;
        try (InputStream in = getAssets().open("radar.html"); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            html = out.toString("UTF-8");
        } catch (IOException e) { finish(); return; }
        html = html.replace("__LAT__", String.format(Locale.US, "%.2f", Weather.lat(this)))
                   .replace("__LON__", String.format(Locale.US, "%.2f", Weather.lon(this)));
        w.loadDataWithBaseURL("https://localhost/", html, "text/html", "UTF-8", null);
    }
}
