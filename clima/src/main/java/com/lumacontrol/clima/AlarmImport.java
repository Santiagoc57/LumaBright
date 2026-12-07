package com.lumacontrol.clima;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * One-time hand-over: the YouTube alarm used to live in Luma Control. When Control updates it sends its
 * settings here (signature-protected), and Luma Clima keeps ringing at the same time.
 */
public class AlarmImport extends BroadcastReceiver {
    static final String ACTION = "com.lumacontrol.clima.IMPORT_ALARM";
    @Override public void onReceive(Context c, Intent i) {
        if (!ACTION.equals(i.getAction())) return;
        SharedPreferences.Editor e = LumaAlarm.prefs(c).edit();
        e.putBoolean("alarmOn", i.getBooleanExtra("alarmOn", false));
        e.putInt("alarmH", i.getIntExtra("alarmH", 6)).putInt("alarmM", i.getIntExtra("alarmM", 0));
        e.putString("alarmDays", i.hasExtra("alarmDays") ? i.getStringExtra("alarmDays") : "1111100");
        if (i.hasExtra("alarmUrl")) e.putString("alarmUrl", i.getStringExtra("alarmUrl"));
        e.putInt("alarmVol", i.getIntExtra("alarmVol", 70));
        e.putInt("alarmStart", i.getIntExtra("alarmStart", 20)).putInt("alarmFadeSec", i.getIntExtra("alarmFadeSec", 60));
        e.apply();
        e.remove("alarms"); e.commit();
        LumaAlarm.schedule(c);
        ClockWidget.update(c);
    }
}
