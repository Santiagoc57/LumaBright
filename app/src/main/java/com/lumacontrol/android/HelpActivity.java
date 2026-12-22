package com.lumacontrol.android;

/** Help of Luma Control. */
public class HelpActivity extends Help {
    @Override String name() { return "Luma Control"; }
    @Override int accent() { return 0xFFA9E7B5; }
    @Override String credits() { return "Hecha en casa. Sin anuncios ni medición de uso."; }

    @Override String[][] how() {
        return new String[][]{
                {"☀️", "El brillo", "Se mueve solo con la luz. Si lo corriges con la barra, aprende para esa clase de luz."},
                {"🎛️", "El panel", "Desliza desde el borde de arriba. Con el ⚙ eliges botones, colores y qué apps salen."},
                {"👆", "Botones del panel", "Un toque los usa. Déjalos hundidos para abrir sus ajustes."},
                {"🎧", "Luma Audio", "Es otra app en tu lista: baja o sube el sonido de los audífonos."},
                {"🌙", "De noche", "En penumbra el brillo baja más. Lo ajustas en «Automatización»."}};
    }

    @Override String[][] privacy() {
        return new String[][]{
                {"📱", "Se queda en tu teléfono", "Las notificaciones, su historial y tus opciones. No hay cuenta ni servidor."},
                {"👁️", "Accesibilidad", "Sirve para dibujar el panel y reconocer el gesto. No guarda lo que hay en tu pantalla."},
                {"🔔", "Notificaciones", "Se leen para mostrarlas en el panel. Puedes apagar el historial en sus ajustes."},
                {"⬆️", "Versiones nuevas", "Una vez al día la app mira en GitHub si hay versión nueva. No manda datos tuyos."}};
    }

    @Override String wipe() { return "Se borran tus opciones, el diseño del panel y el historial de notificaciones. El brillo vuelve a como lo tenía Android."; }
    @Override void leaving() { BrightnessService.setEnabled(this, false); }
}
