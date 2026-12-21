package com.lumacontrol.via;

import android.app.PendingIntent;
import android.content.*;
import com.google.android.gms.location.*;
import java.util.*;

/** Android's activity recognition: «in a vehicle» starts driving mode, getting out stops it (if it started it). Also re-registers after boot. */
public class MotionReceiver extends BroadcastReceiver {
    static final String ACT = "com.lumacontrol.via.MOTION";

    static void register(Context c) {
        try {
            if (!Cams.prefs(c).getBoolean("autoMotion", true)) { ActivityRecognition.getClient(c).removeActivityTransitionUpdates(pi(c)); return; }
            List<ActivityTransition> t = Arrays.asList(
                new ActivityTransition.Builder().setActivityType(DetectedActivity.IN_VEHICLE).setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER).build(),
                new ActivityTransition.Builder().setActivityType(DetectedActivity.IN_VEHICLE).setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_EXIT).build());
            ActivityRecognition.getClient(c).requestActivityTransitionUpdates(new ActivityTransitionRequest(t), pi(c));
        } catch (SecurityException ignored) {}
    }
    private static PendingIntent pi(Context c) {
        return PendingIntent.getBroadcast(c, 7, new Intent(ACT).setClass(c, MotionReceiver.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
    }
    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) { register(c); return; }
        if (!ActivityTransitionResult.hasResult(i)) return;
        ActivityTransitionResult r = ActivityTransitionResult.extractResult(i);
        if (r == null) return;
        for (ActivityTransitionEvent e : r.getTransitionEvents()) {
            if (e.getActivityType() != DetectedActivity.IN_VEHICLE) continue;
            // After an update or a restart Android repeats the last known state, even hours old: that is not a trip starting now.
            if (e.getTransitionType() == ActivityTransition.ACTIVITY_TRANSITION_ENTER && android.os.SystemClock.elapsedRealtimeNanos() - e.getElapsedRealTimeNanos() > 5 * 60_000_000_000L) continue;
            try {
                if (e.getTransitionType() == ActivityTransition.ACTIVITY_TRANSITION_ENTER) { if (!DriveService.running && Cams.prefs(c).getBoolean("autoMotion", true)) DriveService.start(c, "motion"); }
                else if ("motion".equals(DriveService.by(c))) DriveService.stop(c);
            } catch (Exception ignored) {}
        }
    }
}
