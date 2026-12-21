package com.lumacontrol.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.text.Normalizer;
import java.util.*;
import java.util.function.Consumer;

/**
 * Luma settings, ReVanced-style: a search bar on top, categories with icons,
 * and every option as a row (title + summary + switch/value). Search finds any option in any category.
 */
public class PanelSettingsActivity extends Activity {
    private static final int BG = 0xff0f141a, ROW = 0xff19222c, FG = 0xfff1f5f6, MUTED = 0xff9fb0bd;
    private static final int REQ_EXPORT = 31, REQ_IMPORT = 32;
    private SharedPreferences p;
    private LinearLayout list;
    private EditText search;
    /** null = home (categories); otherwise the open category. */
    private Cat current;

    // ---------- model ----------
    static final int SWITCH = 0, CHOICE = 1, ACTION = 2, PAGE = 3, CHOICE_S = 4, INFO = 5;
    static class Opt {
        int type; String title, summary, key, section; boolean defB; int defI; String defS;
        String[] names; int[] vals; String[] svals; Runnable action; Consumer<LinearLayout> page; Runnable after;
        /** For permission rows: is it granted? */
        java.util.function.BooleanSupplier ok; boolean optional;
        Cat cat;
    }
    static class Cat { String title, summary; int icon; List<Opt> opts = new ArrayList<>(); }
    private final List<Cat> cats = new ArrayList<>();

    private Cat cat(String title, String summary, int icon) { Cat c = new Cat(); c.title = title; c.summary = summary; c.icon = icon; cats.add(c); return c; }
    private String sec;
    private Opt opt(Cat c, int type, String title, String summary) { Opt o = new Opt(); o.type = type; o.title = title; o.summary = summary; o.cat = c; o.section = sec; c.opts.add(o); return o; }
    private Opt sw(Cat c, String title, String summary, String key, boolean def) { Opt o = opt(c, SWITCH, title, summary); o.key = key; o.defB = def; return o; }
    private Opt ch(Cat c, String title, String summary, String key, int def, String[] names, int[] vals) { Opt o = opt(c, CHOICE, title, summary); o.key = key; o.defI = def; o.names = names; o.vals = vals; return o; }
    private Opt chS(Cat c, String title, String summary, String key, String def, String[] names, String[] vals) { Opt o = opt(c, CHOICE_S, title, summary); o.key = key; o.defS = def; o.names = names; o.svals = vals; return o; }
    private Opt act(Cat c, String title, String summary, Runnable r) { Opt o = opt(c, ACTION, title, summary); o.action = r; return o; }
    private Opt page(Cat c, String title, String summary, Consumer<LinearLayout> pg) { Opt o = opt(c, PAGE, title, summary); o.page = pg; return o; }
    private Opt info(Cat c, String text) { return opt(c, INFO, text, null); }
    private Opt perm(Cat c, String title, String summary, boolean optional, java.util.function.BooleanSupplier ok, Runnable fix) {
        Opt o = act(c, title, summary, fix); o.ok = ok; o.optional = optional; return o;
    }
    private int missing() {
        int n = 0;
        for (Cat c : cats) for (Opt o : c.opts) if (o.ok != null && !o.optional && !o.ok.getAsBoolean()) n++;
        return n;
    }
    private void previewIsland() { if (PanelService.instance != null) { PanelService.instance.previewIsland(); toast("Mira el widget de ejemplo"); } else toast("Activa Luma Panel en Accesibilidad"); }

    private void define() {
        cats.clear();
        Cat q = cat("Botones rápidos", "Cuáles salen, orden, filas y forma", R.drawable.qs_settings);
        sec = "Distribución";
        ch(q, "Filas visibles", "Si hay más botones, desliza de lado para ver la siguiente página", "tileRows", 2, new String[]{"1 fila", "2 filas", "3 filas"}, new int[]{1, 2, 3});
        ch(q, "Botones por fila", null, "tileCols", 5, new String[]{"4", "5", "6"}, new int[]{4, 5, 6});
        ch(q, "Forma", null, "tileShape", 0, new String[]{"Círculo", "Cuadrado redondeado"}, new int[]{0, 1});
        sw(q, "Mostrar nombres", "Texto debajo de cada botón", "tileLabels", true);
        sec = "Botones";
        page(q, "Elegir y ordenar botones", "Wi‑Fi, linterna, Dormir, Cine, Luma, Clima…", this::tilesPage);
        act(q, "Restablecer botones", "Vuelve a los 10 de siempre", () -> { p.edit().putString("tiles", PanelService.DEFAULT_TILES).apply(); changed(); toast("Botones restablecidos"); });
        info(q, "«Dormir» activa No molestar y brillo 5 %. «Cine» pone vibrar y brillo 9 %. Tócalo otra vez para volver a como estabas. Mantén pulsado un botón del panel para abrir sus ajustes.");

        Cat a = cat("Apariencia", "Color, fondo, bloques visibles", R.drawable.qs_sun);
        sec = "Color";
        page(a, "Color de acento", "8 colores o el de tu fondo de pantalla", this::accentPage);
        sec = "Fondo";
        ch(a, "Tema", "Claro: fondo blanco y texto oscuro", "panelTheme", 0, new String[]{"Oscuro", "Claro", "Según el sistema", "Tarjetas blancas (Xiaomi)"}, new int[]{0, 1, 2, 3});
        ch(a, "Fondo del panel", "«Negro» ahorra batería en AMOLED", "panelBg", 0, new String[]{"Vidrio", "Oscuro", "Negro"}, new int[]{0, 1, 2});
        sw(a, "Desenfocar lo de detrás", "Efecto vidrio (Android 12+)", "blur", true);
        sec = "Bloques";
        sw(a, "Hora, fecha y batería", "Cabecera del panel", "showHeader", true);
        sw(a, "Clima de Luma Clima", "En la cabecera; tócalo para abrir la app", "showWeather", true);
        sw(a, "Batería de audífonos y reloj", "Dispositivos Bluetooth conectados que la informan", "btBattery", true).after = this::askBt;
        sw(a, "Barra de brillo de Luma", null, "showBrightness", true);
        sw(a, "Volumen suave en audífonos Bluetooth", "Al conectarlos, baja (o sube) todo el audio para que el volumen sea cómodo; ajústalo desde la notificación", "btSoft", true);
        ch(a, "Ajuste para audífonos", null, "btGain", -12, new String[]{"Mucho más bajo (−24 dB)", "Más bajo (−18 dB)", "Bajo (−12 dB)", "Un poco bajo (−6 dB)", "Sin cambio", "Más alto (+6 dB)", "Mucho más alto (+12 dB)"}, new int[]{-24, -18, -12, -6, 0, 6, 12});
        sw(a, "Modo noche automático", "El atenuador (oscuro y cálido) se enciende solo de noche y se apaga al detener la alarma de Luma Clima", "nightAuto", true);
        ch(a, "Se enciende a las", null, "nightAt", 22 * 60, new String[]{"8:00 p. m.", "9:00 p. m.", "10:00 p. m.", "10:30 p. m.", "11:00 p. m.", "12:00 a. m."}, new int[]{20 * 60, 21 * 60, 22 * 60, 22 * 60 + 30, 23 * 60, 0});
        ch(a, "Se apaga a más tardar", "Si no suena ninguna alarma", "dayAt", 8 * 60, new String[]{"6:00 a. m.", "7:00 a. m.", "8:00 a. m.", "9:00 a. m."}, new int[]{6 * 60, 7 * 60, 8 * 60, 9 * 60});
        sw(a, "Captura rápida (estilo Xiaomi)", "Al tomar una captura aparece arriba: recortar, compartir o borrar", "quickShot", true);
        sw(a, "Captura con 3 dedos", "Desliza 3 dedos hacia abajo (necesita Shizuku)", "threeShot", true);
        sw(a, "Compartir videos de TikTok", "Al descargar un video de TikTok te ofrece mandarlo por WhatsApp", "tiktokShare", true);
        sw(a, "Capturas recientes", "Miniaturas de las capturas de las últimas 24 h, para ver, compartir o borrar", "showShots", false);
        sw(a, "Reproductor de música", "Si está apagado, la música se ve solo en el widget de inicio", "showMedia", false);

        Cat n = cat("Notificaciones", "Nuevas/Anteriores, pilas, gestos", R.drawable.qs_bell);
        sec = "Orden";
        sw(n, "Separar Nuevas y Anteriores", "Lo ya visto (panel abierto 1,5 s o tocado) pasa a Anteriores", "newEarlier", true);
        ch(n, "Vista", "Pila agrupa por app; Lista muestra todo abierto", "listMode", 0, new String[]{"Pila", "Lista"}, new int[]{0, 1});
        ch(n, "Estilo de la pila", "Huawei: una tarjeta con una línea por mensaje", "stackStyle", 1, new String[]{"Tarjeta de arriba", "Estilo Huawei"}, new int[]{0, 1});
        ch(n, "Agrupar por app", "Cada app se puede cambiar aparte: desliza corto a la derecha › ▦", "groupMode", 2,
            new String[]{"No agrupar", "Ráfagas (seguidas en poco tiempo)", "Todas de cada app juntas"}, new int[]{0, 1, 2});
        ch(n, "Agrupar ráfagas de una app", "Tiempo máximo entre notificaciones de una pila", "stackMin", 30, new String[]{"15 min", "30 min", "1 hora"}, new int[]{15, 30, 60});
        ch(n, "Icono a la izquierda", "Cada app se puede cambiar aparte: desliza corto a la derecha › ◯", "leftIcon", 0,
            new String[]{"Siempre", "Solo con foto (chats, contactos)", "Nunca"}, new int[]{0, 1, 2});
        sw(n, "Nombre de la app arriba", "Icono pequeño, app y hora encima de cada notificación", "appHeader", true);
        sw(n, "Fila para filtrar por app", "Iconos arriba de la lista", "appFilter", true);
        sec = "En curso";
        ch(n, "Descargas, GPS y servicios", null, "runningMode", 0, new String[]{"Píldora «en curso»", "Ocultar"}, new int[]{0, 1});
        sec = "Gestos";
        ch(n, "Deslizar a la derecha", "A la izquierda siempre descarta (con Deshacer)", "swipeRight", 0, new String[]{"Descartar", "Posponer 1 h"}, new int[]{0, 1});
        info(n, "Mantén pulsada una notificación para el menú: posponer, silenciar y más opciones.");

        Cat r = cat("Resumen y limpieza", "Resumen programado, borrar viejas", R.drawable.qs_history);
        sec = "Resumen programado";
        info(r, "Las apps del resumen no salen al momento: se guardan y las ves con el botón 🗂 de abajo del panel (junto al historial).");
        sw(r, "Guardar hasta la hora del resumen", "Las notificaciones de estas apps no interrumpen: desaparecen y vuelven juntas a la hora del resumen", "summaryHold", true);
        page(r, "Apps del resumen", "Tiendas, redes, promociones…", pg -> appsPage(pg, "summaryApps", "Apps del resumen"));
        chS(r, "Horas del resumen", null, "summaryTimes", "8,18",
            new String[]{"8:00 y 18:00", "7:00, 12:00 y 19:00", "9:00", "13:00", "20:00", "9:00 y 21:00"},
            new String[]{"8,18", "7,12,19", "9", "13", "20", "9,21"});
        sec = "Limpieza automática";
        ch(r, "Borrar notificaciones viejas", "Nunca toca chats, llamadas, alarmas ni apps importantes", "autoCleanHours", 3,
            new String[]{"Nunca", "Tras 3 horas", "Tras 6 horas", "Tras 12 horas", "Tras 1 día", "Tras 3 días"}, new int[]{0, 3, 6, 12, 24, 72});
        sec = "Historial";
        sw(r, "Guardar historial", "Solo en el teléfono", "history", true);
        act(r, "Vaciar historial", null, () -> { NotifListener.hist(this).edit().remove("h").apply(); toast("Historial vacío"); });

        Cat c = cat("Chats y respuestas", "Conversaciones, frases rápidas", R.drawable.qs_data);
        sec = "Conversaciones";
        sw(c, "Últimas 3 líneas del chat", "Varios mensajes en una sola tarjeta", "convoLines", true);
        sec = "Respuestas rápidas";
        page(c, "Editar frases", "Botones al tocar «↩ Responder»", this::repliesPage);
        sec = "YouTube";
        sw(c, "Cambiar velocidad tocando los menús de YouTube", "YouTube ignora la velocidad desde fuera; Luma abre su menú y toca la opción por ti (experimental)", "ytTap", true);
        act(c, "Diagnóstico YouTube", "Tras 5 s guarda en Descargas lo que hay en pantalla; abre el menú de velocidad y mándame el archivo", () -> {
            if (PanelService.instance != null) PanelService.instance.dumpScreenSoon(); else toast("Activa Luma Panel en Accesibilidad"); });
        sec = "Notas";
        act(c, "Borrar todas las notas", "Las notas 📌 fijadas en el panel", () -> { p.edit().putString("notes", "[]").apply(); changed(); toast("Notas borradas"); });

        Cat l = cat("Widgets emergentes", "Tarjetas de vidrio bajo el reloj mientras pasa algo", R.drawable.qs_play);
        sec = "Pantalla de inicio";
        info(l, "Recomendado: añade el widget «Luma Eventos» (Widgets › Luma Control) debajo de tu reloj. Queda fijo y se llena solo con música, llamadas, pedidos, viajes y descargas.");
        ch(l, "Estilo", "Fijo = widget de Android; Flotante = capa encima de la pantalla", "popupStyle", 0, new String[]{"Fijo (widget «Luma Eventos»)", "Flotante"}, new int[]{0, 1}).after = PanelService::islandChanged;
        sw(l, "Widgets emergentes", "Música, llamadas, pedidos (Rappi…), viajes, descargas y temporizadores aparecen bajo el reloj y se van al terminar. Varios se apilan", "island", true).after = PanelService::islandChanged;
        ch(l, "Altura", "Ajústala para que quede justo debajo de tu reloj", "islandY", 30,
            new String[]{"Muy arriba · 18 %", "Arriba · 24 %", "Media · 30 %", "Media baja · 36 %", "Baja · 42 %", "Más baja · 50 %"}, new int[]{18, 24, 30, 36, 42, 50}).after = this::previewIsland;
        act(l, "Probar posición", "Muestra un widget de ejemplo 6 segundos", this::previewIsland);
        sec = "Dentro de otras apps";
        ch(l, "Mientras usas otras apps", null, "islandElsewhere", 0, new String[]{"No mostrar nada", "Pastilla pequeña arriba"}, new int[]{0, 1}).after = PanelService::islandChanged;
        sec = "En el panel";
        sw(l, "Tarjetas en vivo en el panel", "Descargas, navegación, viajes y cronómetros grandes arriba con barra de progreso", "liveCards", true);
        info(l, "Toca un widget para abrir su app; mantenlo pulsado para abrir Luma Panel.");

        Cat o = cat("Apertura y gestos", "Zona del borde, alto, vibración", R.drawable.qs_expand);
        sec = "Borde superior";
        sw(o, "Siempre Luma Panel", "Si se abre el panel de Android, Luma lo cierra y abre el suyo", "replaceShade", true);
        ch(o, "Zona", "Con una mitad, la otra abre el panel de Android", "edgeZone", 0, new String[]{"Toda", "Mitad izquierda", "Mitad derecha"}, new int[]{0, 1, 2}).after = this::edgeChanged;
        ch(o, "Alto de la zona", null, "edgeHeight", 26, new String[]{"Fino · 18 dp", "Normal · 26 dp", "Alto · 36 dp", "Muy alto · 44 dp"}, new int[]{18, 26, 36, 44}).after = this::edgeChanged;
        sw(o, "Vibrar al abrir", null, "openHaptic", true);
        info(o, "El panel sigue tu dedo. Para cerrarlo, desliza hacia arriba al final de la lista, toca fuera o usa atrás. También: mosaico «Luma Panel» en Ajustes rápidos y widget «Abrir Luma Panel».");

        Cat pr = cat("Privacidad y apps", "Ocultas, privadas, importantes", R.drawable.qs_lock);
        sec = "Banco";
        act(pr, "Modo banco", "Apaga Luma Panel para abrir la app de tu banco. Lo vuelves a activar desde la notificación", () -> { if (PanelService.instance != null) BankMode.on(PanelService.instance); else if (BankMode.active(this)) BankMode.off(this); else toast("Luma Panel ya está apagado"); });
        sec = "Listas";
        page(pr, "Apps importantes", "Siempre arriba y con borde de color", pg -> appsPage(pg, "importantApps", "Apps importantes"));
        page(pr, "Apps privadas", "Contenido oculto hasta tocar ⌄", pg -> appsPage(pg, "privateApps", "Apps privadas"));
        page(pr, "Apps ocultas", "No salen en el panel", pg -> appsPage(pg, "mutedApps", "Apps ocultas"));
        act(pr, "Restaurar notificaciones ocultas", "Las que ocultaste con «Ocultar esta notificación»", () -> { p.edit().remove("hiddenNotifs").apply(); changed(); PanelService.islandChanged(); toast("Restauradas"); });
        act(pr, "Reactivar chats silenciados", null, () -> { p.edit().remove("mutedConvos").apply(); changed(); toast("Chats reactivados"); });

        Cat b = cat("Copia y permisos", "Exportar, importar y qué permisos faltan", R.drawable.qs_cloud);
        sec = "Copia de ajustes";
        act(b, "Exportar ajustes", "Guarda todo en un archivo .json", () -> startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, "luma-ajustes.json"), REQ_EXPORT));
        act(b, "Importar ajustes", "Restaura desde un archivo", () -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT));
        sec = "Permisos";
        perm(b, "Accesibilidad (Luma Panel)", "Para el panel y los widgets emergentes", false, () -> PanelService.instance != null,
            () -> startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        perm(b, "Acceso a notificaciones", "Para ver notificaciones y música", false, () -> NotifListener.instance != null,
            () -> startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        perm(b, "Modificar ajustes del sistema", "Para controlar el brillo y la rotación", false, () -> android.provider.Settings.System.canWrite(this),
            () -> startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))));
        if (Build.VERSION.SDK_INT >= 33) perm(b, "Mostrar notificaciones", "Para la notificación de brillo y los recordatorios", false,
            () -> checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED,
            () -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 10));
        if (Build.VERSION.SDK_INT >= 31) perm(b, "Dispositivos cercanos", "Para la batería de audífonos y relojes", true,
            () -> checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED, this::askBtNow);
        perm(b, "Fotos y videos", "Para la captura rápida, los videos de TikTok y las capturas del panel", true, () -> PanelService.canReadImages(this) && (Build.VERSION.SDK_INT < 33 || checkSelfPermission("android.permission.READ_MEDIA_VIDEO") == PackageManager.PERMISSION_GRANTED),
            () -> requestPermissions(Build.VERSION.SDK_INT >= 33 ? new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO"} : new String[]{"android.permission.READ_EXTERNAL_STORAGE"}, 12));
        perm(b, "Luma Clima instalada", "Para el clima en la cabecera", true, () -> getPackageManager().getLaunchIntentForPackage("com.lumacontrol.clima") != null,
            () -> toast("Instala LumaClima.apk"));
        info(b, "Si Android dice «ajuste restringido» al activar Accesibilidad o Notificaciones: Ajustes › Apps › Luma Control › ⋮ › Permitir ajustes restringidos.");
        act(b, "Abrir Luma Control (brillo)", null, () -> startActivity(new Intent(this, MainActivity.class)));
    }

    // ---------- helpers ----------
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private int acc() { return PanelService.accent(this); }
    private TextView text(CharSequence s, float size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
    private GradientDrawable shape(int color, int r) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(r)); return d; }
    private void changed() { if (PanelService.instance != null) PanelService.changed(); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
    private static String norm(String s) { return s == null ? "" : Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", ""); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        define();
        LinearLayout outer = new LinearLayout(this); outer.setOrientation(LinearLayout.VERTICAL); outer.setBackgroundColor(BG);
        // Search bar (always visible, like ReVanced).
        LinearLayout bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setPadding(dp(14), dp(14), dp(14), dp(8));
        LinearLayout box = new LinearLayout(this); box.setGravity(Gravity.CENTER_VERTICAL); box.setBackground(shape(ROW, 26)); box.setPadding(dp(16), 0, dp(6), 0);
        box.addView(text("🔍", 16, MUTED, false));
        search = new EditText(this); search.setHint("Buscar ajustes"); search.setHintTextColor(MUTED); search.setTextColor(FG); search.setTextSize(16);
        search.setBackground(null); search.setSingleLine(true); search.setPadding(dp(10), dp(12), dp(4), dp(12));
        box.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
        TextView clear = text("✕", 16, MUTED, false); clear.setPadding(dp(10), dp(10), dp(10), dp(10)); clear.setVisibility(View.GONE);
        clear.setOnClickListener(v -> search.setText(""));
        box.addView(clear);
        bar.addView(box, new LinearLayout.LayoutParams(-1, -2));
        outer.addView(bar);
        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(14), dp(4), dp(14), dp(40));
        sv.addView(list);
        outer.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(outer);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable e) { clear.setVisibility(e.length() > 0 ? View.VISIBLE : View.GONE); render(); }
        });
        render();
    }

    @Override protected void onResume() { super.onResume(); if (list != null && (search == null || search.length() == 0)) render(); }
    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) { super.onRequestPermissionsResult(req, perms, res); render(); }

    @Override public void onBackPressed() {
        if (search.length() > 0) { search.setText(""); return; }
        if (current != null) { current = null; render(); return; }
        super.onBackPressed();
    }

    private void render() {
        list.removeAllViews();
        String q = norm(search.getText().toString().trim());
        if (!q.isEmpty()) { results(q); return; }
        if (current == null) home(); else category(current);
    }

    private void home() {
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.VERTICAL); head.setPadding(dp(6), dp(10), 0, dp(14));
        head.addView(text("LUMA", 12, acc(), true));
        head.addView(text("Ajustes", 30, FG, true));
        head.addView(text("Los cambios se ven la próxima vez que bajes el panel.", 13, MUTED, false));
        list.addView(head);
        int miss = missing();
        if (miss > 0) {
            LinearLayout w = row(); w.setBackground(shape(0x33ff5252, 18));
            w.addView(text("⚠", 20, 0xffff8a80, false));
            w.addView(titles(miss == 1 ? "Te falta 1 permiso" : "Te faltan " + miss + " permisos", "Toca para ver cuáles y aprobarlos"), new LinearLayout.LayoutParams(0, -2, 1));
            w.addView(text("›", 22, MUTED, false));
            w.setOnClickListener(v -> { for (Cat c : cats) if (c.title.startsWith("Copia")) current = c; render(); });
        }
        for (Cat c : cats) {
            LinearLayout r = row();
            FrameLayout ic = new FrameLayout(this); ic.setBackground(shape((acc() & 0x00ffffff) | 0x33000000, 14));
            ImageView iv = new ImageView(this); iv.setImageResource(c.icon); iv.setColorFilter(acc());
            ic.addView(iv, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
            r.addView(ic, new LinearLayout.LayoutParams(dp(42), dp(42)));
            r.addView(titles(c.title, c.summary), new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(text("›", 22, MUTED, false));
            r.setOnClickListener(v -> { current = c; render(); });
        }
        TextView ver = text("Luma Control · Ideas de Chronotif (GPL-3.0), código propio", 11, 0x66ffffff, false);
        ver.setGravity(Gravity.CENTER); ver.setPadding(0, dp(20), 0, 0); list.addView(ver, new LinearLayout.LayoutParams(-1, -2));
    }

    private void category(Cat c) {
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(0, dp(6), 0, dp(6));
        TextView back = text("←", 24, FG, false); back.setPadding(dp(8), dp(4), dp(14), dp(4));
        back.setOnClickListener(v -> { current = null; render(); });
        head.addView(back);
        head.addView(text(c.title, 24, FG, true));
        list.addView(head);
        String last = null;
        for (Opt o : c.opts) {
            if (o.section != null && !o.section.equals(last)) { sectionTitle(o.section); last = o.section; }
            optRow(o, false);
        }
    }

    private void results(String q) {
        int n = 0;
        for (Cat c : cats) for (Opt o : c.opts) {
            if (o.type == INFO) continue;
            String hay = norm(o.title + " " + (o.summary == null ? "" : o.summary) + " " + c.title + " " + (o.section == null ? "" : o.section));
            boolean ok = true;
            for (String w : q.split("\\s+")) if (!hay.contains(w)) { ok = false; break; }
            if (!ok) continue;
            optRow(o, true); n++;
        }
        if (n == 0) { TextView t = text("Sin resultados para «" + search.getText() + "»", 14, MUTED, false); t.setPadding(dp(8), dp(24), 0, 0); list.addView(t); }
    }

    private void sectionTitle(String s) {
        TextView t = text(s.toUpperCase(new Locale("es")), 12, acc(), true); t.setLetterSpacing(0.08f); t.setPadding(dp(8), dp(18), 0, dp(4));
        list.addView(t);
    }
    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(14), dp(12), dp(14), dp(12));
        r.setBackground(shape(ROW, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(6); list.addView(r, lp);
        return r;
    }
    private LinearLayout titles(String title, String summary) {
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(14), 0, dp(8), 0);
        t.addView(text(title, 16, FG, false));
        if (summary != null) { TextView s = text(summary, 13, MUTED, false); s.setPadding(0, dp(2), 0, 0); t.addView(s); }
        return t;
    }

    private void optRow(Opt o, boolean showCat) {
        if (o.type == INFO) {
            TextView t = text(o.title, 12.5f, MUTED, false); t.setPadding(dp(10), dp(10), dp(10), dp(4)); list.addView(t);
            return;
        }
        LinearLayout r = row();
        r.setPadding(dp(4), dp(12), dp(14), dp(12));
        String sum = o.summary;
        if (o.type == CHOICE) sum = o.names[indexOf(o.vals, p.getInt(o.key, o.defI))] + (o.summary == null ? "" : " · " + o.summary);
        if (o.type == CHOICE_S) { String v = p.getString(o.key, o.defS); int k = Arrays.asList(o.svals).indexOf(v); sum = (k >= 0 ? o.names[k] : v) + (o.summary == null ? "" : " · " + o.summary); }
        if (showCat) sum = o.cat.title + " › " + (sum == null ? "" : sum);
        r.addView(titles(o.title, sum), new LinearLayout.LayoutParams(0, -2, 1));
        if (o.ok != null) {
            boolean g = o.ok.getAsBoolean();
            TextView st = text(g ? "✓ Listo" : o.optional ? "Opcional" : "✗ Falta", 13, g ? acc() : o.optional ? MUTED : 0xffff8a80, true);
            st.setPadding(dp(10), dp(5), dp(10), dp(5)); st.setBackground(shape(g ? 0x1affffff : o.optional ? 0x14ffffff : 0x33ff5252, 12));
            r.addView(st);
        }
        switch (o.type) {
            case SWITCH: {
                Switch s = new Switch(this); s.setChecked(p.getBoolean(o.key, o.defB));
                s.setOnCheckedChangeListener((v, on) -> { p.edit().putBoolean(o.key, on).apply(); changed(); if (o.after != null) o.after.run(); });
                r.addView(s);
                r.setOnClickListener(v -> s.toggle());
                break;
            }
            case CHOICE:
            case CHOICE_S:
                r.addView(text("›", 22, MUTED, false));
                r.setOnClickListener(v -> pick(o));
                break;
            case ACTION:
                r.setOnClickListener(v -> o.action.run());
                break;
            case PAGE:
                r.addView(text("›", 22, MUTED, false));
                r.setOnClickListener(v -> openPage(o));
                break;
        }
    }
    private static int indexOf(int[] a, int v) { for (int i = 0; i < a.length; i++) if (a[i] == v) return i; return 0; }

    private void pick(Opt o) {
        int sel = o.type == CHOICE ? indexOf(o.vals, p.getInt(o.key, o.defI)) : Math.max(0, Arrays.asList(o.svals).indexOf(p.getString(o.key, o.defS)));
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(o.title)
            .setSingleChoiceItems(o.names, sel, (d, w) -> {
                if (o.type == CHOICE) p.edit().putInt(o.key, o.vals[w]).apply(); else p.edit().putString(o.key, o.svals[w]).apply();
                changed(); if (o.after != null) o.after.run();
                d.dismiss(); render();
            }).setNegativeButton("Cancelar", null).show();
    }

    /** Sub page (full screen list) for complex options. */
    private void openPage(Opt o) {
        hideKeyboard();
        list.removeAllViews();
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(0, dp(6), 0, dp(6));
        TextView back = text("←", 24, FG, false); back.setPadding(dp(8), dp(4), dp(14), dp(4));
        back.setOnClickListener(v -> { current = o.cat; render(); });
        head.addView(back);
        head.addView(text(o.title, 22, FG, true));
        list.addView(head);
        current = o.cat;
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        list.addView(body);
        o.page.accept(body);
    }
    private void hideKeyboard() {
        InputMethodManager im = getSystemService(InputMethodManager.class);
        if (im != null && search != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
        if (search != null) search.clearFocus();
    }

    // ---------- pages ----------
    private List<String> enabledTiles() {
        List<String> out = new ArrayList<>();
        for (String s : p.getString("tiles", PanelService.DEFAULT_TILES).split(",")) if (PanelService.indexOf(s) >= 0 && !out.contains(s)) out.add(s);
        return out;
    }
    private void saveTiles(List<String> ids) { StringBuilder b = new StringBuilder(); for (String s : ids) { if (b.length() > 0) b.append(','); b.append(s); } p.edit().putString("tiles", b.toString()).apply(); changed(); }

    private void tilesPage(LinearLayout pg) {
        pg.removeAllViews();
        pg.addView(text("Marca los que quieres y ordénalos con ▲ ▼.", 13, MUTED, false));
        List<String> on = enabledTiles();
        List<String> order = new ArrayList<>(on);
        for (String id : PanelService.TILE_IDS) if (!order.contains(id)) order.add(id);
        for (String id : order) {
            int i = PanelService.indexOf(id);
            boolean checked = on.contains(id);
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(12), dp(4), dp(4), dp(4));
            r.setBackground(shape(checked ? ROW : 0x0dffffff, 14));
            ImageView iv = new ImageView(this); iv.setImageResource(PanelService.TILE_ICONS[i]); iv.setColorFilter(checked ? acc() : MUTED);
            r.addView(iv, new LinearLayout.LayoutParams(dp(22), dp(22)));
            CheckBox cb = new CheckBox(this); cb.setText(PanelService.TILE_NAMES[i]); cb.setTextColor(checked ? FG : MUTED); cb.setTextSize(15); cb.setChecked(checked);
            cb.setOnCheckedChangeListener((v, c) -> { List<String> e = enabledTiles(); if (c) { if (!e.contains(id)) e.add(id); } else e.remove(id); saveTiles(e); tilesPage(pg); });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1); clp.leftMargin = dp(8); r.addView(cb, clp);
            if (checked) {
                int pos = on.indexOf(id);
                r.addView(arrow("▲", pos > 0, () -> { List<String> e = enabledTiles(); Collections.swap(e, pos, pos - 1); saveTiles(e); tilesPage(pg); }));
                r.addView(arrow("▼", pos < on.size() - 1, () -> { List<String> e = enabledTiles(); Collections.swap(e, pos, pos + 1); saveTiles(e); tilesPage(pg); }));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(5); pg.addView(r, lp);
        }
    }
    private TextView arrow(String s, boolean enabled, Runnable r) {
        TextView t = text(s, 16, enabled ? FG : 0x33ffffff, false); t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        if (enabled) t.setOnClickListener(v -> r.run());
        return t;
    }

    private void accentPage(LinearLayout pg) {
        pg.removeAllViews();
        boolean auto = p.getBoolean("accentAuto", false);
        if (Build.VERSION.SDK_INT >= 31) {
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(14), dp(12), dp(14), dp(12)); r.setBackground(shape(ROW, 18));
            r.addView(titles("Auto (Material You)", "Toma el color de tu fondo de pantalla"), new LinearLayout.LayoutParams(0, -2, 1));
            Switch s = new Switch(this); s.setChecked(auto);
            s.setOnCheckedChangeListener((v, on) -> { p.edit().putBoolean("accentAuto", on).apply(); changed(); accentPage(pg); });
            r.addView(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(6); pg.addView(r, lp);
        }
        TextView t = text("Colores", 13, MUTED, false); t.setPadding(dp(8), dp(16), 0, dp(6)); pg.addView(t);
        LinearLayout grid = new LinearLayout(this);
        for (int c : PanelService.ACCENTS) {
            View dot = new View(this);
            GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(c);
            if (!auto && c == p.getInt("accent", PanelService.ACCENTS[0])) d.setStroke(dp(3), 0xffffffff);
            dot.setBackground(d);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1); lp.rightMargin = dp(8);
            grid.addView(dot, lp);
            dot.setOnClickListener(v -> { p.edit().putInt("accent", c).putBoolean("accentAuto", false).apply(); changed(); accentPage(pg); });
        }
        pg.addView(grid);
        View preview = new View(this); preview.setBackground(shape(acc(), 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(10)); lp.topMargin = dp(18); pg.addView(preview, lp);
    }

    private void repliesPage(LinearLayout pg) {
        pg.addView(text("Una frase por línea. Se envían al tocarlas.", 13, MUTED, false));
        EditText qr = new EditText(this);
        qr.setText(p.getString("quickReplies", PanelService.DEFAULT_REPLIES)); qr.setTextColor(FG); qr.setTextSize(16);
        qr.setBackground(shape(ROW, 14)); qr.setPadding(dp(14), dp(12), dp(14), dp(12)); qr.setMinLines(5); qr.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10); pg.addView(qr, lp);
        Button save = new Button(this); save.setText("Guardar frases"); save.setAllCaps(false); save.setTextColor(0xff0e1a14); save.setBackground(shape(acc(), 14));
        save.setOnClickListener(v -> { p.edit().putString("quickReplies", qr.getText().toString().trim()).apply(); toast("Frases guardadas"); });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(48)); bl.topMargin = dp(12); pg.addView(save, bl);
        TextView reset = text("Restablecer frases", 14, acc(), true); reset.setPadding(dp(4), dp(14), 0, 0);
        reset.setOnClickListener(v -> { p.edit().remove("quickReplies").apply(); qr.setText(PanelService.DEFAULT_REPLIES); });
        pg.addView(reset);
    }

    /** App picker for a set pref (summary, important, private, hidden): installed apps with a checkbox, marked ones first, with its own search. */
    private void appsPage(LinearLayout pg, String key, String title) {
        pg.removeAllViews();
        EditText f = new EditText(this); f.setHint("Buscar app"); f.setHintTextColor(MUTED); f.setTextColor(FG); f.setSingleLine(true);
        f.setBackground(shape(ROW, 14)); f.setPadding(dp(14), dp(10), dp(14), dp(10));
        pg.addView(f);
        LinearLayout items = new LinearLayout(this); items.setOrientation(LinearLayout.VERTICAL);
        pg.addView(items);
        PackageManager pm = getPackageManager();
        Map<String, String> apps = new TreeMap<>();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) apps.put(ri.activityInfo.packageName, ri.loadLabel(pm).toString());
        for (String pkg : p.getStringSet(key, Collections.emptySet())) if (!apps.containsKey(pkg)) apps.put(pkg, pkg);
        apps.remove(getPackageName());
        List<Map.Entry<String, String>> sorted = new ArrayList<>(apps.entrySet());
        Set<String> marked = p.getStringSet(key, Collections.emptySet());
        sorted.sort((x, y) -> {
            boolean a = marked.contains(x.getKey()), b = marked.contains(y.getKey());
            if (a != b) return a ? -1 : 1;
            return x.getValue().compareToIgnoreCase(y.getValue());
        });
        Runnable fill = () -> {
            items.removeAllViews();
            String q = norm(f.getText().toString().trim());
            Set<String> cur = p.getStringSet(key, Collections.emptySet());
            int shown = 0;
            for (Map.Entry<String, String> e : sorted) {
                if (!q.isEmpty() && !norm(e.getValue()).contains(q)) continue;
                if (shown++ > 150) break;
                String pkg = e.getKey();
                LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(12), dp(4), dp(8), dp(4));
                r.setBackground(shape(ROW, 14));
                ImageView iv = new ImageView(this);
                try { iv.setImageDrawable(pm.getApplicationIcon(pkg)); } catch (Exception ignored) {}
                r.addView(iv, new LinearLayout.LayoutParams(dp(30), dp(30)));
                CheckBox cb = new CheckBox(this); cb.setText(e.getValue()); cb.setTextColor(FG); cb.setTextSize(15); cb.setChecked(cur.contains(pkg));
                cb.setOnCheckedChangeListener((v, c) -> {
                    Set<String> s = new HashSet<>(p.getStringSet(key, Collections.emptySet()));
                    if (c) s.add(pkg); else s.remove(pkg);
                    p.edit().putStringSet(key, s).apply(); changed();
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1); clp.leftMargin = dp(8); r.addView(cb, clp);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(5); items.addView(r, lp);
            }
        };
        f.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { fill.run(); }
        });
        fill.run();
    }

    // ---------- misc actions ----------
    private void edgeChanged() {
        p.edit().putBoolean("edgeLeftHalf", p.getInt("edgeZone", 0) == 1).apply();
        if (PanelService.instance != null) PanelService.instance.refreshEdge();
    }
    private void askBt() { if (p.getBoolean("btBattery", true)) askBtNow(); }
    private void askBtNow() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 9);
        else toast("Permiso ya concedido");
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (req == REQ_EXPORT) {
                org.json.JSONObject o = new org.json.JSONObject();
                for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
                    Object v = e.getValue();
                    if (e.getKey().equals("lastCheck") || e.getKey().startsWith("previous") || e.getKey().startsWith("prof") || e.getKey().equals("unseenKeys")) continue;
                    org.json.JSONObject t = new org.json.JSONObject();
                    if (v instanceof Boolean) t.put("b", v);
                    else if (v instanceof Integer) t.put("i", v);
                    else if (v instanceof Long) t.put("l", v);
                    else if (v instanceof Float) t.put("f", ((Float) v).doubleValue());
                    else if (v instanceof String) t.put("s", v);
                    else if (v instanceof Set) { org.json.JSONArray a = new org.json.JSONArray(); for (Object x : (Set<?>) v) a.put(String.valueOf(x)); t.put("set", a); }
                    else continue;
                    o.put(e.getKey(), t);
                }
                org.json.JSONObject root = new org.json.JSONObject().put("luma", 1).put("prefs", o);
                try (java.io.OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) { out.write(root.toString(2).getBytes("UTF-8")); }
                toast("Ajustes exportados");
            } else if (req == REQ_IMPORT) {
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = getContentResolver().openInputStream(data.getData())) {
                    byte[] b = new byte[8192]; int n; long total = 0;
                    while ((n = in.read(b)) > 0) { buf.write(b, 0, n); total += n; if (total > 512 * 1024) throw new java.io.IOException("too big"); }
                }
                org.json.JSONObject root = new org.json.JSONObject(buf.toString("UTF-8"));
                if (root.optInt("luma") != 1) throw new org.json.JSONException("not luma");
                org.json.JSONObject o = root.getJSONObject("prefs");
                SharedPreferences.Editor ed = p.edit();
                for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                    String k = it.next(); org.json.JSONObject t = o.getJSONObject(k);
                    if (t.has("b")) ed.putBoolean(k, t.getBoolean("b"));
                    else if (t.has("i")) ed.putInt(k, t.getInt("i"));
                    else if (t.has("l")) ed.putLong(k, t.getLong("l"));
                    else if (t.has("f")) ed.putFloat(k, (float) t.getDouble("f"));
                    else if (t.has("s")) ed.putString(k, t.getString("s"));
                    else if (t.has("set")) { Set<String> set = new HashSet<>(); org.json.JSONArray a = t.getJSONArray("set"); for (int i = 0; i < a.length(); i++) set.add(a.getString(i)); ed.putStringSet(k, set); }
                }
                ed.apply();
                edgeChanged(); changed();
                toast("Ajustes importados");
                render();
            }
        } catch (Exception e) {
            Toast.makeText(this, req == REQ_IMPORT ? "Ese archivo no es una copia de Luma" : "No se pudo exportar", Toast.LENGTH_LONG).show();
        }
    }
}
