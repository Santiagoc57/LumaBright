package com.lumacontrol.android;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.Toast;
import java.util.Collections;

/** Sends a screenshot to the gallery trash (recoverable for 30 days). Invisible: Luma Panel stays open on top. */
public class ShotTrashActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uri u = getIntent().getData();
        if (u != null && Build.VERSION.SDK_INT >= 30) {
            try {
                PendingIntent pi = MediaStore.createTrashRequest(getContentResolver(), Collections.singletonList(u), true);
                startIntentSenderForResult(pi.getIntentSender(), 1, null, 0, 0, 0);
                return;
            } catch (Exception ignored) {}
        }
        Toast.makeText(this, "No se pudo borrar la captura", Toast.LENGTH_SHORT).show();
        finish();
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        boolean q = getIntent().getBooleanExtra("quiet", false);
        Toast.makeText(this, res == RESULT_OK ? (q ? "✓ Enviada · captura a la papelera" : "🗑 Captura borrada (está 30 días en la papelera)") : "No se borró la captura", Toast.LENGTH_SHORT).show();
        PanelService.changed();
        finish();
    }
}
