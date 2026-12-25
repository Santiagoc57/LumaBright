package com.lumacontrol.filtro;

/**
 * What the app keeps (rules, orders, findings) and compares is written in Spanish whatever the language; this is how it reads.
 * It looks like it does nothing: i18n.gradle puts the English on the right and makes each case understand both.
 */
class Say {
    /** A tag or a filter: «Capturas» → «Screenshots». Anything else (a name) stays as it is. */
    static String of(String k) {
        if (k == null) return "";
        switch (k) {
            case "Todas": return "Todas";
            case "Capturas": return "Capturas";
            case "Memes y cadenas": return "Memes y cadenas";
            case "Duplicados": return "Duplicados";
            case "Documentos": return "Documentos";
            case "Con personas": return "Con personas";
            case "Borrosas": return "Borrosas";
            case "Oscuras": return "Oscuras";
            case "Quemadas": return "Quemadas";
            case "Animales": return "Animales";
            case "Ojos cerrados": return "Ojos cerrados";
            case "Cadenas y saludos": return "Cadenas y saludos";
            case "Capturas que caducan": return "Capturas que caducan";
            case "Documentos importantes": return "Documentos importantes";
            case "Ráfagas: sobran": return "Ráfagas: sobran";
            case "Videos pesados": return "Videos pesados";
            case "Para la bóveda": return "Para la bóveda";
            case "Referentes de diseño": return "Referentes de diseño";
            case "IA: guardar": return "IA: guardar";
            case "IA: basura": return "IA: basura";
            case "IA: dudosas": return "IA: dudosas";
            case "Con copia guardada": return "Con copia guardada";
            case "Enviadas a Google Fotos": return "Enviadas a Google Fotos";
            case "Sin copia": return "Sin copia";
            case "Documentos y otros": return "Documentos y otros";
            case "Audios": return "Audios";
            case "Basura sugerida": return "Basura sugerida";
            case "Copias repetidas": return "Copias repetidas";
            case "Enviados": return "Enviados";
            case "Recibidos": return "Recibidos";
            case "Más de 10 MB": return "Más de 10 MB";
            case "Más de 1 MB": return "Más de 1 MB";
            case "Último mes": return "Último mes";
            case "Más de 3 meses": return "Más de 3 meses";
            case "Más de un año": return "Más de un año";
            default: return k;
        }
    }
    /** The order you chose, even if you chose it in the other language. */
    static String order(String k) {
        switch (k) {
            case "Recientes": return "Recientes";
            case "Antiguas": return "Antiguas";
            case "Aleatorio": return "Aleatorio";
            case "Pesadas": return "Pesadas";
            case "Relevancia": return "Relevancia";
            default: return k;
        }
    }
    static String fileOrder(String k) {
        switch (k) {
            case "Recientes": return "Recientes";
            case "Antiguos": return "Antiguos";
            case "Pesados": return "Pesados";
            case "Nombre": return "Nombre";
            case "Tipo": return "Tipo";
            case "Aleatorio": return "Aleatorio";
            default: return k;
        }
    }
}
