package com.lumacontrol.android;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
 * "📌 Fijar en Luma": shows up in the text-selection menu of any app (PROCESS_TEXT) and in Share (SEND text).
 * Saves the text as a Luma note, which appears in the panel and on the home widget until you tap ✕.
 */
public class PinActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        CharSequence t = null;
        if (Intent.ACTION_PROCESS_TEXT.equals(i.getAction())) t = i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        else if (Intent.ACTION_SEND.equals(i.getAction())) t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        String s = t == null ? "" : t.toString().trim();
        if (s.isEmpty()) Toast.makeText(this, "No hay texto para fijar", Toast.LENGTH_SHORT).show();
        else { PanelService.addNote(this, s.length() > 280 ? s.substring(0, 280) + "…" : s); Toast.makeText(this, "📌 Fijado en Luma", Toast.LENGTH_SHORT).show(); }
        finish();
    }
}
