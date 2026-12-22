package com.lumacontrol.clima;

/** Help of Luma Clima. */
public class HelpActivity extends Help {
    @Override String name() { return "Luma Clima"; }
    @Override int accent() { return 0xFF8FD3FF; }
    @Override String credits() { return "Datos: Open-Meteo.com · Radar: SIATA y RainViewer"; }

    @Override String[][] how() {
        return new String[][]{
                {"☔", "Avisos", "Te aviso de 15 a 45 minutos antes de que llueva. Los eliges en Ajustes."},
                {"📡", "Radar", "La lluvia que viene, en el mapa. Está en la barra de abajo."},
                {"📍", "Tus lugares", "Agrega varios y compáralos. Deja uno hundido para quitarlo."},
                {"⏰", "Luma Alarmas", "Es otro ícono en tu lista de apps: despierta y te cuenta el día."},
                {"🧩", "Widget", "La hora, tu próxima alarma y el clima en la pantalla de inicio."}};
    }

    @Override String[][] privacy() {
        return new String[][]{
                {"📱", "Se queda en tu teléfono", "Tus lugares, alarmas y opciones. No hay cuenta ni servidor propio."},
                {"📍", "Tu ubicación", "Se pide aproximada. Al servicio del clima le llegan coordenadas redondeadas, sin tu nombre."},
                {"🌎", "A quién le pregunta", "Al servicio del clima, a los mapas del radar y a las listas públicas de sismos."},
                {"⬆️", "Versiones nuevas", "Una vez al día la app mira en GitHub si hay versión nueva. No manda datos tuyos."}};
    }

    @Override String wipe() { return "Se borran tus lugares, tus alarmas y tus opciones. Las alarmas que tengas puestas ya no van a sonar."; }

    // ---------- backup ----------
    /** What was downloaded, where you are now and the clocks of this moment. */
    static final java.util.Set<String> NOT = new java.util.HashSet<>(java.util.Arrays.asList("json", "time", "nowcast", "nowcastTime", "placesJson", "placesTime", "lat", "lon", "city", "quakesSeen", "lastStorm", "lastRainAlert", "alarmNextAt", "alarmNextIdx", "alarmSnooze"));
    @Override android.content.SharedPreferences data() { return Weather.prefs(this); }
    @Override String id() { return "clima"; }
    @Override boolean keeps(String k) { return !NOT.contains(k); }
    @Override String saves() { return "Guarda tus lugares, tus alarmas con su video y tus avisos. No guarda dónde estás."; }
    @Override String inside(java.util.Map<String, ?> m) {
        java.util.List<String> l = new java.util.ArrayList<>();
        Copia.say(l, Copia.count(m.get("places")), "lugar", "lugares");
        Copia.say(l, Copia.count(m.get("alarms")), "alarma", "alarmas");
        return Copia.join(l);
    }
    @Override String restored() {
        android.content.SharedPreferences p = Weather.prefs(this);
        String more = "", audio = p.getString("alarmAudio", null);
        if (audio != null) try (android.content.res.AssetFileDescriptor f = getContentResolver().openAssetFileDescriptor(android.net.Uri.parse(audio), "r")) { if (f == null) throw new java.io.IOException(); }
        catch (Exception e) { // a song of the other phone: an alarm that points at nothing would stay silent
            if (p.getInt("alarmSource", 0) == 1) more = "El audio de tu alarma no está en este teléfono: va a sonar con el video. Puedes elegir otro en Luma Alarmas.\n\n";
            p.edit().remove("alarmAudio").remove("alarmAudioName").putInt("alarmSource", 0).commit();
        }
        p.edit().remove("placesTime").commit(); // other places: look at them again
        LumaAlarm.schedule(this); Reports.schedule(this); RainAlert.schedule(this); RainAlert.ongoing(this); ClockWidget.update(this);
        return more + LumaAlarm.describe(this) + ".";
    }
    @Override Class<?> home() { return WeatherActivity.class; }
}
