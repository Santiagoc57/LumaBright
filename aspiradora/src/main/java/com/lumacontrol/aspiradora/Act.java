package com.lumacontrol.aspiradora;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.widget.Toast;
import org.json.JSONObject;

/**
 * Invisible: does one thing and closes. Used by the launcher shortcuts, the notification, Luma Panel and Google.
 * Actions: toggle, start, pause, home, find, zone and routine (extra "zone" = its id).
 */
public class Act extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String a = getIntent().getAction();
        long zone = getIntent().getLongExtra("zone", getIntent().getData() != null ? parse(getIntent().getData().getLastPathSegment()) : 0);
        Context app = getApplicationContext();
        run(app, a == null ? "toggle" : a, zone);
        finish();
    }

    private static long parse(String s) { try { return Long.parseLong(s); } catch (Exception e) { return 0; } }

    /** Runs the action in the background and tells the result with a short toast. */
    static void run(Context app, String a, long zone) {
        android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
        if (!"home".equals(a) && !"pause".equals(a)) Watch.start(app);
        new Thread(() -> {
            String msg;
            try {
                msg = act(app, a, zone);
            } catch (Exception e) { msg = Home.robot(app) == null ? "Primero conecta la aspiradora en la app" : "La aspiradora no contesta. ¿Estás en el Wi-Fi de la casa?"; }
            String m = msg; ui.post(() -> Toast.makeText(app, m, Toast.LENGTH_SHORT).show());
        }).start();
    }

    private static void pause(Context app, Robot r, Robot.Status s) throws Exception { if (Jobs.zone(app)) r.pauseZone(); else r.pause(s.edge); }

    static String act(Context app, String a, long zone) throws Exception {
        Robot r = Home.robot(app);
        if (r == null) throw new IllegalStateException();
        Robot.Status s = r.status();
        switch (a) {
            case "home": Jobs.home(app, r); return "Vuelve a la base";
            case "find": r.find(); return "Haciéndola sonar";
            case "pause": if (s.cleaning()) { pause(app, r, s); return "En pausa"; } return Robot.stateText(s);
            case "start": Jobs.house(app, r); return "Empieza a limpiar";
            case "zone": {
                JSONObject z = Home.zone(app, zone);
                if (z == null) return "Esa zona ya no existe";
                Jobs.start(app, r, Jobs.one(Jobs.step("zone:" + zone))); return "Limpiando " + z.optString("name");
            }
            case "routine": {
                JSONObject z = Jobs.routine(app, zone);
                if (z == null) return "Esa rutina ya no existe";
                Jobs.start(app, r, Jobs.one(Jobs.step("routine:" + zone))); return "Empieza la rutina " + z.optString("name");
            }
            default: // toggle
                if (s.cleaning()) { pause(app, r, s); return "En pausa"; }
                if (!s.paused()) Jobs.house(app, r); else if (Jobs.zone(app)) r.resumeZone(); else r.start(s.edge);
                return s.paused() ? "Sigue limpiando" : "Empieza a limpiar";
        }
    }
}
