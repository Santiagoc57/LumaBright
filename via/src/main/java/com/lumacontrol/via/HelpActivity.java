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
}
