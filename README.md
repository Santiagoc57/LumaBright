# Luma Control 1.0
Aplicación nativa Android (8.0+, objetivo Android 14) para sustituir el ajuste global de brillo con una curva de lux configurable. No usa internet, root, accesibilidad ni superposiciones.

El repositorio incluye además **Luma Clima** (módulo `clima`), una app aparte con widget de reloj, próxima alarma y pronóstico (Open-Meteo, ubicación aproximada).

## Compilar con Android Studio
1. Descomprime el ZIP. Abre la carpeta `LumaControl` como proyecto en Android Studio (JDK 17, SDK Android 34).
2. Si solicita una versión de Gradle, selecciona 8.7 (instalación local). También puedes instalar Gradle 8.7 y ejecutar `gradle wrapper --gradle-version 8.7` para generar el wrapper.
3. Sincroniza y selecciona Build > Build APK(s), o ejecuta `gradle :app:assembleDebug` con Gradle 8.7.
4. El APK de depuración firmado estará en `app/build/outputs/apk/debug/app-debug.apk`. Transfiérelo al teléfono y autoriza instalar desde esa fuente.

## Compilar con GitHub Actions
Crea un repositorio privado vacío y sube todos los archivos de esta carpeta, incluida `.github/workflows/apk.yml`. El workflow compila al hacer push o manualmente en Actions > Compilar APK > Run workflow. Al finalizar correctamente, descarga el artifact Luma-Control-APK y extrae app-debug.apk. No se ha ejecutado este workflow en el entorno de creación.

## Uso
- Abre la app, concede el permiso de modificar ajustes, pulsa Activar control y acepta las notificaciones si quieres ver el botón Detener.
- Elige Automático o Fijo. En automático los lux se filtran y se convierten a porcentaje mediante interpolación logarítmica; el cambio tiene límite de velocidad y banda muerta. En fijo se mantiene el porcentaje seleccionado dentro de los límites configurados.
- Los perfiles, sensibilidad y velocidad se aplican durante el servicio. La lectura de brillo refleja el ajuste global, no una medición de nits.
- Si Motorola interrumpe el servicio, revisa Ajustes > Aplicaciones > Luma Control > Batería > Sin restricciones, si está disponible. No se inicia al arrancar el teléfono; vuelve a activarlo si es necesario.
- Detener restaura el modo y brillo previos cuando Android permite ejecutar la limpieza. Si el sistema mata el proceso abruptamente, usa el botón Recuperar brillo automático de Android o los ajustes del sistema.

## Límites y verificación
El control se refiere al brillo global de Android; una app con brillo de ventana propio, mejoras de video, HDR, o procesamiento de pantalla del fabricante puede ignorarlo. No hay garantía de que se elimine el aumento de brillo localizado en fotos y videos. No requiere root ni intenta alterar funciones privadas del fabricante.
Se comprobará el algoritmo de curva con Java; no se dispone aquí de Android SDK/Gradle ni de teléfono para compilar e instalar. La compilación, permisos y funcionamiento real del servicio requieren verificación en Android. El APK no se incluye en este ZIP.

## Luma Panel
Panel de notificaciones propio (dentro de Luma Control): botones rápidos, brillo de Luma, llamadas y música, y notificaciones separadas en **Nuevas** (desde la última vez que miraste) y **Anteriores**, con pilas por ráfagas y una píldora «en curso».

Agradecimientos: las ideas de Nuevas/Anteriores, pilas, «en curso» y vista previa están inspiradas en [Chronotif](https://github.com/nagarete/chronotif) de nagarete (GPL-3.0). No se copió su código; Luma las implementa desde cero.
