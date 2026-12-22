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
}
