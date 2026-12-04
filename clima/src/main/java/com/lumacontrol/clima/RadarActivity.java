package com.lumacontrol.clima;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.Locale;

/** Animated rain radar (RainViewer) centred on the last known coarse location. */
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
        double lat = Weather.lat(this), lon = Weather.lon(this);
        w.loadUrl(String.format(Locale.US,
            "https://www.rainviewer.com/map.html?loc=%.2f,%.2f,8&oFa=0&oC=1&oU=0&oCS=1&oF=0&oAP=1&c=3&o=83&lm=1&layer=radar&sm=1&sn=1", lat, lon));
    }
}
