package com.lumacontrol.filtro;

/** Help of Luma Clean. */
public class HelpActivity extends Help {
    @Override String name() { return "Luma Clean"; }
    @Override int accent() { return 0xFF5B4CF0; }
    @Override boolean light() { return true; }
    @Override String credits() { return "Reconoce con modelos de Google que corren en el teléfono."; }

    @Override String[][] how() {
        return new String[][]{
                {"🃏", "Una por una", "Toca ▶ en el inicio. Izquierda, a la papelera. Derecha, la guardas."},
                {"✨", "Analizar", "Encuentra capturas, memes, borrosas y repetidas. Déjalo trabajando mientras carga."},
                {"🔎", "Buscar", "Escribe lo que se ve: «perro en la playa», «factura»."},
                {"💬", "Chats", "Actívalos en Más y sabrás quién te mandó cada foto."},
                {"🔒", "Bóveda", "Fotos cifradas que solo se abren con tu huella."}};
    }

    @Override String[][] privacy() {
        return new String[][]{
                {"📱", "Tus fotos no salen de aquí", "Todo el análisis se hace en el teléfono. No hay cuenta, ni servidor, ni anuncios."},
                {"🗑️", "Lo que borras", "Va a la papelera del teléfono y se recupera por 30 días."},
                {"🔒", "La bóveda", "Vive solo aquí. Si desinstalas la app o borras sus datos, se pierde."},
                {"🌎", "Internet", "Se usa para bajar el modelo que entiende las fotos."},
                {"⬆️", "Versiones nuevas", "Una vez al día la app mira en GitHub si hay versión nueva. No manda datos tuyos."}};
    }

    @Override String wipe() {
        int n = Vault.list(this).size();
        if (n == 0) return "Se borran tus reglas, personas, etiquetas y lo que ya habías revisado. Tus fotos no se tocan.";
        dialog("Primero vacía la bóveda").setMessage("Tienes " + (n == 1 ? "1 archivo" : n + " archivos") + " en la bóveda y se perdería para siempre. Sácalo primero y vuelve.")
                .setPositiveButton("Abrir la bóveda", (d, w) -> startActivity(new android.content.Intent(this, VaultActivity.class))).setNegativeButton("Cancelar", null).show();
        return null;
    }
}
