# LumaControl — contexto para seguir en otra máquina

## Qué es
Dos apps Android (Java, interfaz hecha en código, minSdk 26, target/compile 34, AGP 8.5.2, Gradle 8.7):
- **Luma Control** (`app/`, paquete `com.lumacontrol.android`): brillo adaptativo + **Luma Panel**, un panel de notificaciones propio (al estilo Chronotif / iOS / Samsung) que sustituye a la persiana de Motorola.
- **Luma Clima** (`clima/`, paquete `com.lumacontrol.clima`): el tiempo. Comparte el tiempo con el panel mediante un ContentProvider (`content://com.lumacontrol.clima.weather/now`, solo para apps con la misma firma) y avisa de lluvia (RainAlert, Open‑Meteo cada 30 min).

Teléfono del usuario: **motorola edge plus 5G UW (2022)**, Android 14, 1080x2400, navegación de 3 botones. Usa **YouTube Morphe** (`app.morphe.android.youtube`), Shizuku, Essentials (otro servicio de accesibilidad) y Google Wallet.

Todo en **español**. Al usuario le gusta iterar rápido: entregar un APK compilado en cada cambio y explicar brevemente qué cambió.

## Compilar (siempre en GitHub Actions; no hay Android SDK en local)
Repo: `Santiagoc57/LumaBright`. El workflow `.github/workflows/apk.yml` compila las dos apps y las firma con los secrets `LUMA_KEYSTORE_B64` y `LUMA_KEYSTORE_PASSWORD` (PKCS12).

```bash
git push
gh run list -L 1 --json databaseId,headSha     # comprobar que headSha == git rev-parse HEAD
gh run watch <id> --exit-status
gh run view <id> --log-failed | grep error:     # si falla
gh run download <id> -n Luma-Control-APK -D apk/t1 && mv -f apk/t1/*.apk apk/LumaControl.apk && rmdir apk/t1
```
(Luma Clima: artefacto `Luma-Clima-APK`.) No uses `rm -rf apk/*`: usa una carpeta temporal y `mv -f`.

**Seguridad:** no imprimir nunca los secrets. La copia del keystore está en el iMac, en `~/Downloads/LumaControl-clave/`, y **no va al repo**. Si hace falta en el Mac mini, cópiala a mano. Los commits terminan con `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Conectar el teléfono (adb)
- platform-tools: `curl -L -o pt.zip https://dl.google.com/android/repository/platform-tools-latest-darwin.zip && unzip pt.zip` (en el iMac está en `~/Downloads/android-tools/platform-tools/adb`).
- **Por cable:** modo "Transferencia de archivos" y Depuración USB activada. Comprobar con `adb devices`.
- **Por Wi‑Fi:** Opciones de desarrollador › Depuración inalámbrica › "Vincular con código" → `adb pair IP:puerto código`. Luego `adb connect IP:puerto`, usando el puerto de la pantalla principal, que no es el mismo que el de vincular. Se corta cuando se apaga la pantalla: usar `adb shell svc power stayon true`.
- Con varias conexiones, usar `adb -s <serial>`.
- **Tras instalar una actualización**, Android deja PanelService habilitado pero sin enlazar. Para reactivarlo:
  ```bash
  adb shell settings put secure enabled_accessibility_services "'com.sameerasw.essentials/com.sameerasw.essentials.services.tiles.ScreenOffAccessibilityService:com.lumacontrol.android/com.lumacontrol.android.PanelService'"
  ```
  Primero ponerlo solo con Essentials y luego con los dos. Las comillas simples internas importan: en zsh, `$VAR:c` se come texto.

## Archivos clave (`app/src/main/java/com/lumacontrol/android/`)
- **PanelService.java** (~2700 líneas, AccessibilityService): todo el panel.
  - **Ventanas:** franja superior (TYPE_ACCESSIBILITY_OVERLAY, ancho completo) que abre el panel siguiendo el dedo; la ventana del panel (acaba encima de la barra de navegación para que Atrás/Inicio funcionen; Atrás la cierra).
  - **Botones rápidos:** TILE_IDS/NAMES/ICONS, compartidos con los ajustes. Páginas que se deslizan de lado, sin puntos.
  - **Wi‑Fi, Bluetooth, datos, ubicación y avión:** `autoToggle()` abre el ajuste, pulsa el interruptor por accesibilidad, vuelve atrás y reabre el panel. Mantener pulsado abre los ajustes.
  - **Linterna:** `flashCams()`, solo cámaras con flash, la trasera primero.
  - **Billetera:** abre Wallet o la app que encuentre.
  - **Perfiles:** dormir (No molestar + 5 % de brillo) y cine (vibración + 9 %).
  - **Brillo:** barra de 41 dp.
  - **Música:** `media()` es la tarjeta grande con la portada difuminada (`softBlur`) y botones grandes; para YouTube muestra `speedRow`.
  - **Velocidad en YouTube:** `setSpeed` → `ytSpeedUI` / `ytTick` tocan los menús del reproductor por accesibilidad (busca en todas las ventanas de la app con `ytRoots`; engranaje → "Velocidad de reproducción" → valor o deslizador). Si falla, guarda `luma-diagnostico.txt` en Descargas. **Sin confirmar que funcione con Morphe.**
  - **Notificaciones:** `item()`.
    - Deslizar corto a la derecha → `optionsRow` (posponer, silenciar, ocultar, ajustes); deslizar largo → descartar.
    - `smartReplies()`: sugerencias de Android, luego `RemoteInput.getChoices`, luego reglas en español.
    - "Borrar todo"/descartar: las que no se pueden borrar se ocultan en Luma (`pendingHide` → pref `hiddenNotifs`).
  - **Sustituir la persiana del sistema:** solo si `systemShadeOpen()`, es decir, una ventana de systemui de más del 60 % de alto y sin bloqueo de pantalla. Así no se abre con los avisos emergentes.
  - `pushEventsWidget()` alimenta el widget "Luma Eventos".
- **EventsWidget.java:** widget fijo de inicio (hasta 3 tarjetas de vidrio con controles de música y velocidad).
- **PanelSettingsActivity.java:** ajustes al estilo ReVanced, con buscador y secciones.
- **NotifListener.java:** historial (`luma_hist`), autolimpieza.
- **ReminderReceiver, PanelWidget, LumaWidget, BrightnessService, MainActivity.**

## Estado (4 dic 2026, tarde — Mac mini)
APK instalado: commit `e1d8085`. Probado en el teléfono por adb:
- OK: abrir el panel deslizando (desde los lados; en el centro, sobre la cámara, Essentials tiene una ventana táctil encima de la franja), Atrás cierra, linterna (usa la cámara que confirma TorchCallback: en este Motorola la "1" dice tener flash y no), Wi‑Fi y Bluetooth automáticos (Bluetooth entra en Preferencias de conexión › Bluetooth con `autoToggleVia`), deslizar corto a la derecha, mantener pulsada una notificación → sus ajustes del sistema.
- Velocidad de YouTube: Morphe NO expone los controles del reproductor a accesibilidad. En vertical, `morpheTick` toca el botón de velocidad de Morphe (x 79 %, y 87 % de `watch_player`) y lee la velocidad real de la sesión hasta acertar; antes de cada toque comprueba que YouTube está al frente. El usuario confirmó que funciona.
- Sin probar aún (e1d8085): Atrás desde ajustes abiertos por Luma vuelve al inicio (FLAG_ACTIVITY_CLEAR_TASK), volver al inicio tras poner la velocidad, tarjeta de música 30 % más baja, widget Luma Eventos 30 % más alto con ✕, barra de brillo que en automático solo cambia el sesgo (el usuario quiere el automático siempre activo), reinicio del servicio de brillo tras actualizar (este sí comprobado).
- Al probar por adb: nunca tocar a ciegas por coordenadas sin comprobar antes qué app está al frente (una vez acabó en el Reloj); y no probar mientras el usuario usa el teléfono.

## Novedades (4 dic, tarde)
- Alarma con YouTube (`LumaAlarm`, `AlarmSetupActivity`, `AlarmRingActivity`): reproductor oficial incrustado sobre el bloqueo, volumen que sube poco a poco; respaldo si no hay internet. Falta confirmar que se abre sola con el teléfono bloqueado.
- «📌 Fijar» (`PinActivity`, PROCESS_TEXT y SEND): notas en el panel y en el widget de inicio.
- Botón «Extra oscuro» y re-enlace automático de Luma Panel tras actualizar: usan WRITE_SECURE_SETTINGS, concedido por adb (`pm grant com.lumacontrol.android android.permission.WRITE_SECURE_SETTINGS`; se pierde si se desinstala). OJO: `reduce_bright_colors_activated` NO se puede leer desde apps (Android 12+, cierra Luma): el estado se guarda en la pref `dimOn`.
- Editar botones en el panel (✏️). Shizuku (`Sh.java`): conmutadores instantáneos si está activo y permitido. Arrancar Shizuku por adb: `adb shell <ruta de pm path moe.shizuku.privileged.api>/lib/arm64/libshizuku.so`.
- Música fuera del panel por defecto (pref `showMedia`); Inicio/Recientes cierran el panel.

## Luma Control aparcada (4 dic, ~14:45)
Último APK instalado: commit `4f00336` («Arreglo de compilación y flecha ⌄ más tolerante»). El usuario dijo «genial todo».
Hecho en esta tanda: panel no se cierra con avisos emergentes (System UI/teclado/toast), ancla de scroll y espera mientras hay dedo, notificaciones nuevas con animación, franja derecha (~100 dp) de cada notificación = flecha ⌄, animaciones Material 3 (entrada en cascada, botones que se hunden), alarma que arranca al 20 % y sube en ≤ 60 s, ahorro de batería por Shizuku.
Pendiente de que el usuario confirme: permiso de Shizuku para Luma, alarma sonando con el teléfono bloqueado, ideas de IA (fijar con hora, detectar pendientes, resumen, respuestas).

## Próximo
1. Probar lo de e1d8085 y las respuestas inteligentes / «Borrar todo» (con permiso del usuario: usan sus notificaciones reales).
2. Propuesto y pendiente de que diga sí: **integrar Shizuku** (`svc wifi/bluetooth/data`, `cmd connectivity airplane-mode`, ubicación, cancelar de verdad los avisos fijos).
3. Otras ideas ya ofrecidas: botones con su estado debajo ("Wi‑Fi · Casa"), aviso de "reactivar Luma Panel" tras actualizar, barra de volumen junto al brillo, historial agrupado por día, abrir todos los botones con dos dedos.
4. Ideas que el usuario rechazó: modos de concentración (Focus) y similares. Volumen solo si lo pide.
