package com.lumacontrol.filtro;

import android.content.Context;
import java.util.*;

/** Your AI criteria: each one can be turned on/off, plus your own words. */
class Crit {
    /** key, title, description, default */
    static final String[][] ALL = {
        {"dup", "Duplicadas", "La misma imagen reenviada en varios chats → basura", "1"},
        {"chain", "Cadenas y saludos", "«Buenos días», «bendiciones», «feliz viernes», «comparte»… → basura", "1"},
        {"faces", "Personas", "Fotos y videos con caras (poco texto) → guardar", "1"},
        {"textMeme", "Memes con mucho texto", "Afiches o capturas llenas de texto → basura", "1"},
        {"docs", "Documentos y recibos", "Mucho texto sin ser afiche → guardar (si está apagado, te pregunta)", "0"},
        {"flatMeme", "Afiches, caricaturas, promos", "Diseños planos con algo de texto → basura", "1"},
        {"screens", "Capturas de pantalla", "Pantallazos de celular → basura", "0"},
        {"scenes", "Momentos", "Perro, gato, bebé, playa, comida, fiesta, boda, paisajes… → guardar", "1"},
        {"small", "Imágenes pequeñas", "Menos de 40 KB (stickers, reenvíos) → basura", "1"},
        {"oldVideo", "Videos viejos sin personas", "Más de 6 meses y sin caras → basura", "0"},
    };
    static boolean on(Context c, String k) {
        for (String[] a : ALL) if (a[0].equals(k)) return Media.prefs(c).getBoolean("crit_" + k, a[3].equals("1"));
        return true;
    }
    private static final Map<String, List<String>> words = new HashMap<>();
    static List<String> words(Context c, String key) {
        String raw = Media.prefs(c).getString(key, "");
        List<String> l = new ArrayList<>();
        for (String w : raw.toLowerCase(Locale.ROOT).split(",")) { w = w.trim(); if (w.length() > 1) l.add(w); }
        return l;
    }
}
