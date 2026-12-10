package com.lumacontrol.via;

import android.app.Activity;
import android.os.Bundle;

/** From the alert: opens Street View at that camera and closes itself. */
public class StreetViewActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Cams.Cam k = new Cams.Cam();
        k.lat = getIntent().getDoubleExtra("lat", 0); k.lon = getIntent().getDoubleExtra("lon", 0); k.heading = getIntent().getFloatExtra("h", -1);
        try { MapShot.streetView(this, k); } catch (Exception ignored) {}
        finish();
    }
}
