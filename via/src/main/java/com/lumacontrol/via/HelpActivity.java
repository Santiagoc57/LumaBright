package com.lumacontrol.via;

/** Help of Luma Vía. */
public class HelpActivity extends Help {
    @Override String name() { return "Luma Vía"; }
    @Override int accent() { return 0xFFFFC857; }
    @Override String credits() { return "Cámaras: Alcaldía de Medellín y Agencia Nacional de Seguridad Vial"; }

    @Override String[][] how() {
        return new String[][]{
                {"🚗", "Empezar", "Sola cuando navegas, por movimiento o con el Bluetooth del carro. O toca «Empezar a manejar»."},
                {"🔊", "Avisos", "Te dice dónde está la cámara y el límite. Eliges a qué distancia."},
                {"🫧", "Burbuja", "Tu velocidad encima del mapa. Arrástrala donde quieras."},
                {"📷", "Falta una cámara", "Agrégala desde la notificación al pasar por ahí."},
                {"🔕", "Una que sobra", "Deja hundida la cámara en la lista para quitarla."}};
    }

    @Override String[][] privacy() {
        return new String[][]{
                {"📱", "Se queda en tu teléfono", "Tus viajes, velocidades y cámaras agregadas. No hay cuenta ni servidor."},
                {"🗺️", "Notificaciones", "Solo mira si Maps, Waze o Zaxor te está guiando."},
                {"🌎", "Internet", "Baja las listas oficiales y la imagen del punto de cada cámara."},
                {"⚠️", "Una ayuda, no un permiso", "Las listas pueden tener errores. Manda lo que digan las señales de la vía."},
                {"⬆️", "Versiones nuevas", "Una vez al día la app mira en GitHub si hay versión nueva. No manda datos tuyos."}};
    }

    @Override String wipe() { return "Se borran tus viajes, las cámaras que agregaste o silenciaste y tus opciones."; }

    // ---------- backup ----------
    /** «by» and «updated» are of this moment; the bubble's place depends on the screen. */
    static final java.util.Set<String> NOT = new java.util.HashSet<>(java.util.Arrays.asList("by", "updated", "bx", "by_"));
    @Override android.content.SharedPreferences data() { return Cams.prefs(this); }
    @Override String id() { return "via"; }
    @Override boolean keeps(String k) { return !NOT.contains(k); }
    @Override String saves() { return "Guarda tus viajes, las cámaras que agregaste, quitaste o silenciaste, tu carro y tus opciones."; }
    @Override String inside(java.util.Map<String, ?> m) {
        java.util.List<String> l = new java.util.ArrayList<>();
        Copia.say(l, Copia.count(m.get("trips")), "viaje", "viajes");
        Copia.say(l, Copia.count(m.get("mine")), "cámara agregada por ti", "cámaras agregadas por ti");
        return Copia.join(l);
    }
    /** Trips and your cameras add up: recovering never deletes one. */
    @Override Object merge(String k, Object now, Object then) { return k.equals("trips") || k.equals("mine") ? now == null ? then : Copia.union(now, then, "t") : then; }
    @Override String busy() { return DriveService.running ? "Termina el viaje primero: se está guardando." : null; }
    @Override String restored() { Cams.invalidate(); MotionReceiver.register(this); return "Tus viajes y cámaras se sumaron a los que ya había aquí."; }
    @Override Class<?> home() { return MainActivity.class; }
}
